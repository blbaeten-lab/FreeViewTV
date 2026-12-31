import {validateOfferConfirmation} from './trial-catalog.mjs';
import {createHmac,timingSafeEqual,randomUUID} from 'node:crypto';
// Trusted adapter contract, NOT a payment provider's native webhook format.
// A future adapter must verify native events and reconcile authoritative provider state.
export class CheckoutInProgress extends Error {}
export function createCheckout({accounts,provider,prices,allowedOrigins,maxPending=128,reuseMs=0,maxRecent=4096,clock=Date.now,reservationStore,trialCatalog}) {
 const catalog=new Map(Object.entries(prices)); const origins=new Set(allowedOrigins);
 if(!Number.isInteger(maxPending)||maxPending<1||maxPending>10000)throw new Error('Invalid checkout capacity');
 if(!Number.isInteger(reuseMs)||reuseMs<0||reuseMs>300000||!Number.isInteger(maxRecent)||maxRecent<1||maxRecent>100000)throw new Error('Invalid checkout reuse configuration');
 if(reservationStore&&reuseMs<30000)throw Error("Persistent checkout requires at least 30 seconds");
 const pending=new Map(),recent=new Map();
 function destination(value){
  if(typeof value!=='string'||value.length>4096||/[\u0000-\u0020\u007f\\]/.test(value))throw Error('Invalid checkout destination');
  const url=new URL(value);if(url.protocol!=='https:'||url.username||url.password||!origins.has(url.origin))throw Error('Invalid checkout destination');return url;
 }
 return async ({token,plan,offerId,acceptedTerms})=>{
  const accountId=await accounts.authenticate(token); if(!accountId)return null;
  const trial=trialCatalog?.verify(plan,offerId,acceptedTerms);
  const priceId=trial?.priceId??catalog.get(plan); if((!trial&&!['SUBSCRIPTION','LIFETIME'].includes(plan))||typeof priceId!=='string'||!priceId)throw new Error('Unknown plan');
  const reservationPlan=trial?`${plan}:${trial.offer.offerId}`:plan;
  const key=accountId;
  const existing=pending.get(key);
  if(existing){
   if(existing.plan!==reservationPlan)throw new CheckoutInProgress("Checkout busy with another plan");
   const result=await existing.task;
   if(await accounts.authenticate(token)!==accountId)return null;
   return {...result};
  }
  const now=clock();
  if(!Number.isSafeInteger(now)||now<0)throw new Error('Invalid checkout clock');
  for(const [id,entry] of recent)if(now>=entry.until||now<entry.created)recent.delete(id);
  const prior=recent.get(key);
  if(prior){if(prior.plan!==reservationPlan)throw new CheckoutInProgress('Checkout busy with another plan');if(await accounts.authenticate(token)!==accountId)return null;return {...prior.result};}
  if(reuseMs&&recent.size+pending.size>=maxRecent)throw new Error('Checkout temporarily busy');
  if(pending.size>=maxPending)throw new Error('Checkout temporarily busy');
  const reservation=randomUUID();
  if(reservationStore){
   if(now>Number.MAX_SAFE_INTEGER-reuseMs)throw Error('Invalid checkout clock');
   const claim=reservationStore.reserveCheckout({accountId,plan:reservationPlan,reservation,now,until:now+reuseMs,maxRecent});
   if(!claim.acquired){
    if(claim.plan!==reservationPlan||!claim.url||now<claim.created)throw new CheckoutInProgress('Checkout busy');
    const saved=destination(claim.url);
    if(await accounts.authenticate(token)!==accountId)return null;return {url:saved.href};
   }
  }
  const task=Promise.resolve().then(async()=>{
   const result=await provider.createSession({accountId,plan,priceId,...(trial?{trialOffer:trial.offer}:{}),...(reservationStore?{requestId:reservation}:{})});
   if(trial)validateOfferConfirmation(trial.offer,result?.confirmation);
   const url=destination(result?.url);
   const resultUrl={url:url.href};
   if(reservationStore){const completed=clock();if(!Number.isSafeInteger(completed)||completed<now||completed>Number.MAX_SAFE_INTEGER-reuseMs||!reservationStore.completeCheckout({accountId,reservation,url:url.href,now:completed,until:completed+reuseMs}))throw Error("Checkout reservation expired");}
   else if(reuseMs){const created=clock();if(!Number.isSafeInteger(created)||created<now||created>Number.MAX_SAFE_INTEGER-reuseMs)throw new Error('Invalid checkout clock');recent.set(key,{plan:reservationPlan,result:resultUrl,created,until:created+reuseMs});}
   return {...resultUrl};
  });
  pending.set(key,{plan:reservationPlan,task});
  try{const result=await task;if(await accounts.authenticate(token)!==accountId)return null;return {...result};}finally{if(pending.get(key)?.task===task)pending.delete(key);}
 };
}
// Internal adapter envelope: HMAC SHA256 over timestamp + '.' + raw bytes.
export function createBillingReceiver({secret,billing,clock=()=>Math.floor(Date.now()/1000)}) {
 if(!Buffer.isBuffer(secret)||secret.length<32)throw new Error('Invalid signing secret');
 const key=Buffer.from(secret);
 return ({raw,timestamp,signature})=>{
  const now=clock();
  if(!Number.isSafeInteger(now)||now<=0||!Buffer.isBuffer(raw)||raw.length>16384||typeof timestamp!=='string'||!/^[0-9]{1,12}$/.test(timestamp)||Math.abs(now-Number(timestamp))>300||typeof signature!=='string'||!/^[a-f0-9]{64}$/.test(signature))throw new Error('Invalid envelope');
  const expected=createHmac('sha256',key).update(timestamp+'.').update(raw).digest();
  if(!timingSafeEqual(expected,Buffer.from(signature,'hex')))throw new Error('Invalid signature');
  const event=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(raw));
  return billing.record(event);
 };
}
