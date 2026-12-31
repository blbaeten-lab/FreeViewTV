import {validTrialPlan,validateOfferConfirmation} from './trial-catalog.mjs';
// Operator-owned sandbox relay; never handles card details or grants entitlements.
export function createCheckoutRelay({endpoint,secret,fetcher=globalThis.fetch,timeoutMs=5000}) {
 if(typeof endpoint!=='string'||endpoint.length>4096||/[\u0000-\u0020\u007f\\]/.test(endpoint))throw Error('Invalid checkout relay configuration');
 const url=new URL(endpoint);
 if(url.protocol!=='https:'||url.username||url.password||url.search||url.hash||! /^[A-Za-z0-9_-]{32,256}$/.test(secret??'')||!Number.isInteger(timeoutMs)||timeoutMs<100||timeoutMs>10000)throw Error('Invalid checkout relay configuration');
 return {async createSession({accountId,plan,priceId,requestId,trialOffer}){
  try{
   if(typeof accountId!=='string'||!accountId.length||accountId.length>256||!(trialOffer?validTrialPlan(plan):['SUBSCRIPTION','LIFETIME'].includes(plan))||typeof priceId!=='string'||! /^[A-Za-z0-9_-]{1,128}$/.test(priceId))throw Error();
   if(requestId!==undefined&&!/^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/.test(requestId))throw Error();
   const response=await fetcher(url.href,{method:'POST',redirect:'error',headers:{Authorization:`Bearer ${secret}`,'Content-Type':'application/json','Cache-Control':'no-store',...(requestId?{'Idempotency-Key':requestId}:{})},body:JSON.stringify({accountId,plan,priceId,mode:'sandbox',...(trialOffer?{trialOffer}: {})}),signal:AbortSignal.timeout(timeoutMs)});
   if(!response.ok||!/^application\/json(?:\s*;|$)/i.test(response.headers.get('content-type')??'')){await response.body?.cancel();throw Error();}
   const reader=response.body.getReader();const chunks=[];let total=0;
   try{while(true){const {done,value}=await reader.read();if(done)break;total+=value.byteLength;if(total>8192)throw Error();chunks.push(Buffer.from(value));}}finally{await reader.cancel();reader.releaseLock();}
   const result=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));if(typeof result?.url!=='string'||result.url.length>4096||/[\u0000-\u0020\u007f\\]/.test(result.url))throw Error();const destination=new URL(result.url);if(destination.protocol!=='https:'||destination.username||destination.password)throw Error();if(trialOffer)validateOfferConfirmation(trialOffer,result.confirmation);return {url:destination.href,...(trialOffer?{confirmation:result.confirmation}:{})};
  }catch{throw Error('Checkout relay unavailable');}
 }};
}
