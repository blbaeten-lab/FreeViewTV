import {createHash} from 'node:crypto';
const PLANS=Object.freeze(['MONTHLY','YEARLY','LIFETIME']);
const DURATION=Object.freeze({MONTHLY:'month',YEARLY:'year',LIFETIME:'once'});
export class TrialTermsRequired extends Error {}
export function createTrialCatalog(config){
 if(!config||typeof config!=='object'||Array.isArray(config)||Object.keys(config).sort().join(',')!==[...PLANS].sort().join(','))throw Error('Complete trial catalog required');
 const privateOffers=new Map(), ids=new Set();
 for(const plan of PLANS){
  const row=config[plan];
  if(!row||Object.keys(row).sort().join(',')!=='amountMinor,currency,priceId'||!Number.isSafeInteger(row.amountMinor)||row.amountMinor<=0||row.amountMinor>100000000||row.currency!=='USD'||typeof row.priceId!=='string'||! /^[A-Za-z0-9_-]{1,128}$/.test(row.priceId)||ids.has(row.priceId))throw Error('Invalid sandbox trial catalog');
  ids.add(row.priceId);
  const recurring=plan!=='LIFETIME';
  const terms={plan,amountMinor:row.amountMinor,currency:row.currency,billingPeriod:DURATION[plan],trialDays:recurring?14:0,autoRenew:recurring,trialEligibility:recurring?'provider_verified_new_customer_only':'not_applicable'};
  const offerId=createHash('sha256').update(JSON.stringify({...terms,priceId:row.priceId,version:1})).digest('hex');
  const price=new Intl.NumberFormat('en-US',{style:'currency',currency:row.currency}).format(row.amountMinor/100);
  const disclosure=recurring?`Eligible new customers: 14 days free, then ${price} every ${DURATION[plan]} until canceled. Cancel in the hosted billing account before the trial ends to avoid the first charge. Eligibility and exact dates are confirmed at checkout.`:`${price} one-time payment; no trial, subscription, or automatic renewal.`;
  const offer=Object.freeze({...terms,offerId,disclosure});
  privateOffers.set(plan,Object.freeze({priceId:row.priceId,offer}));
 }
 const offers=Object.freeze([...privateOffers.values()].map(v=>v.offer));
 return Object.freeze({offers,verify(plan,offerId,acceptedTerms){
  const value=privateOffers.get(plan);
  if(!value||acceptedTerms!==true||offerId!==value.offer.offerId)throw new TrialTermsRequired('Review and explicitly accept current terms');
  return value;
 }});
}
export function validTrialPlan(plan){return PLANS.includes(plan);}
export function publicReservationPlan(plan){
 if(plan==='SUBSCRIPTION'||plan==='LIFETIME')return plan;
 const match=/^(MONTHLY|YEARLY|LIFETIME):[a-f0-9]{64}$/.exec(plan);
 return match?.[1]??null;
}
export function validateOfferConfirmation(offer,confirmation){
 if(!confirmation||confirmation.offerId!==offer.offerId||confirmation.plan!==offer.plan||confirmation.amountMinor!==offer.amountMinor||confirmation.currency!==offer.currency||confirmation.billingPeriod!==offer.billingPeriod||confirmation.trialDays!==offer.trialDays||confirmation.autoRenew!==offer.autoRenew||confirmation.trialEligibility!==offer.trialEligibility||confirmation.hostedConsentRequired!==true)throw Error('Sandbox relay did not confirm exact trial terms');
}
