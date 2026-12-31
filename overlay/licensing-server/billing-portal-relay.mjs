// Hosted billing portal contract for an operator-owned SANDBOX relay, never handles cards.
export function createBillingPortalRelay({endpoint,secret,allowedOrigin,fetcher=globalThis.fetch,timeoutMs=5000}){
 if(typeof endpoint!=='string'||endpoint.length>4096||/[\u0000-\u0020\u007f\\]/.test(endpoint)||typeof secret!=='string'||! /^[A-Za-z0-9_-]{32,256}$/.test(secret)||!Number.isInteger(timeoutMs)||timeoutMs<100||timeoutMs>10000)throw Error('Invalid billing portal relay configuration');
 const relay=new URL(endpoint),origin=new URL(allowedOrigin);
 if(relay.protocol!=='https:'||relay.username||relay.password||relay.search||relay.hash||origin.protocol!=='https:'||origin.origin!==allowedOrigin||origin.username||origin.password)throw Error('Invalid billing portal relay configuration');
 return async accountId=>{
  try{
   if(typeof accountId!=='string'||!accountId.length||accountId.length>256)throw Error();
   const r=await fetcher(relay.href,{method:'POST',redirect:'error',headers:{Authorization:`Bearer ${secret}`,'Content-Type':'application/json','Cache-Control':'no-store'},body:JSON.stringify({accountId,mode:'sandbox',purpose:'manage_or_cancel_subscription'}),signal:AbortSignal.timeout(timeoutMs)});
   if(!r.ok||!/^application\/json(?:\s*;|$)/i.test(r.headers.get('content-type')??'')){await r.body?.cancel();throw Error();}
   const reader=r.body.getReader();let total=0;const chunks=[];
   try{for(;;){const {done,value}=await reader.read();if(done)break;total+=value.byteLength;if(total>8192)throw Error();chunks.push(Buffer.from(value));}}finally{await reader.cancel();reader.releaseLock();}
   const parsed=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));
   if(parsed?.mode!=='sandbox'||parsed.cancelSubscriptionAvailable!==true||typeof parsed.url!=='string'||parsed.url.length>4096||/[\u0000-\u0020\u007f\\]/.test(parsed.url))throw Error();
   const url=new URL(parsed.url);
   if(url.protocol!=='https:'||url.username||url.password||url.origin!==origin.origin||url.hash)throw Error();
   return {url:url.href};
  }catch{throw Error('Billing portal unavailable');}
 };
}
