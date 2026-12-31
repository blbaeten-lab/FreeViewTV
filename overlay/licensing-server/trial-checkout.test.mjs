import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createTrialCatalog} from './trial-catalog.mjs';
import {createCheckout} from './checkout.mjs';
import {createCheckoutRelay} from './checkout-relay.mjs';
import {createAccountApi} from './api.mjs';
import {openAccountStore} from './sqlite-store.mjs';
import {mkdtempSync,rmSync,writeFileSync} from 'node:fs';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {generateKeyPairSync} from 'node:crypto';
import {deploymentPreflight,startStaging} from './staging.mjs';

const fixture=()=>({MONTHLY:{priceId:'fake-monthly',amountMinor:123,currency:'USD'},YEARLY:{priceId:'fake-yearly',amountMinor:456,currency:'USD'},LIFETIME:{priceId:'fake-lifetime',amountMinor:789,currency:'USD'}});
const token='a'.repeat(64), accounts={authenticate:async t=>t===token?'account-a':null};
const validMembership={membership:async()=>({active:false,status:'NONE'})};
const offer=c=>c.offers.find(o=>o.plan==='MONTHLY');
const confirmation=o=>({...o,hostedConsentRequired:true});
const request=(o,extra={})=>({plan:o.plan,offerId:o.offerId,acceptedTerms:true,...extra});

test('catalog has exact 14-day auto-renew monthly and yearly, separate one-time lifetime, immutable and no hidden price IDs',()=>{
 const input=fixture(),c=createTrialCatalog(input);
 for(const o of c.offers){
  assert.equal(o.trialDays,o.plan==='LIFETIME'?0:14);assert.equal(o.autoRenew,o.plan!=='LIFETIME');
  assert.match(o.disclosure,o.autoRenew?/14 days free, then.*until canceled/:/one-time payment; no trial/);
  assert.equal(Object.hasOwn(o,'priceId'),false);assert.equal(Object.isFrozen(o),true);
 }
 assert.equal(Object.isFrozen(c.offers),true);
 input.MONTHLY.amountMinor=999;c.verify('MONTHLY',offer(c).offerId,true);
 assert.equal(offer(c).amountMinor,123);
 assert.throws(()=>c.verify('MONTHLY',offer(c).offerId,false));
 assert.throws(()=>c.verify('YEARLY',offer(c).offerId,true));
 const changed=fixture();changed.MONTHLY.amountMinor++;
 assert.throws(()=>createTrialCatalog(changed).verify('MONTHLY',offer(c).offerId,true));
 for(const mutate of [v=>delete v.MONTHLY,v=>v.MONTHLY.priceId=v.YEARLY.priceId,v=>v.MONTHLY.amountMinor=0,v=>v.MONTHLY.currency='EUR',v=>v.MONTHLY.trialDays=30]){const x=fixture();mutate(x);assert.throws(()=>createTrialCatalog(x));}
});

test('real HTTP route authenticates offers and checkout, requires current explicit consent, ignores caller prices and refuses old subscription endpoint bypass',async()=>{
 const c=createTrialCatalog(fixture()),o=offer(c),calls=[];
 const checkout=createCheckout({accounts,prices:{},trialCatalog:c,allowedOrigins:['https://pay.example'],provider:{createSession:async d=>{calls.push(d);return {url:'https://pay.example/month',confirmation:confirmation(d.trialOffer)};}}});
 const api=createAccountApi({accounts,issue:()=>null,devices:validMembership,checkout,trialCatalog:c});const {port}=await api.listen();
 const call=(path,body,t=token)=>fetch(`http://127.0.0.1:${port}/v1/${path}`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${t}`},body:JSON.stringify(body)});
 try{
  assert.equal((await call('checkout-offers',{},'b'.repeat(64))).status,401);
  assert.deepEqual(await (await call('checkout-offers',{})).json(),{mode:'sandbox',offers:c.offers});
  for(const body of [request(o,{acceptedTerms:false}),request(o,{acceptedTerms:'true'}),request(o,{offerId:'0'.repeat(64)}),{plan:'SUBSCRIPTION'},request(o,{plan:'YEARLY'})])assert.equal((await call('checkout',body)).status,400);
  assert.equal(calls.length,0);
  assert.deepEqual(await (await call('checkout',request(o,{priceId:'fake-cheap',amountMinor:0,trialDays:90}))).json(),{url:'https://pay.example/month'});
  assert.equal(calls.length,1);assert.equal(calls[0].priceId,'fake-monthly');assert.equal(calls[0].trialOffer.trialDays,14);
 }finally{await api.close();}
});

test('hosted sandbox relay requires exact offer and hosted consent confirmation; live charges are never requested',async()=>{
 const c=createTrialCatalog(fixture()),o=offer(c);let mismatch=false,observed;
 const relay=createCheckoutRelay({endpoint:'https://relay.example/create',secret:'x'.repeat(32),fetcher:async (_url,options)=>{
  observed=JSON.parse(options.body);const current=observed.trialOffer;
  return new Response(JSON.stringify({url:'https://pay.example/month',confirmation:{...confirmation(current),trialDays:mismatch?0:current.trialDays}}),{headers:{'Content-Type':'application/json'}});
 }});
 const checkout=createCheckout({accounts,prices:{},trialCatalog:c,allowedOrigins:['https://pay.example'],provider:relay});
 assert.deepEqual(await checkout({token,...request(o)}),{url:'https://pay.example/month'});
 assert.equal(observed.mode,'sandbox');assert.equal(observed.trialOffer.trialEligibility,'provider_verified_new_customer_only');assert.equal(observed.trialOffer.autoRenew,true);
 mismatch=true;await assert.rejects(checkout({token,...request(o)}),/Checkout relay unavailable/);
});

test('persistent reservation reuse is offer-specific; stale terms after restart never return old checkout',async()=>{
 const dir=mkdtempSync(join(tmpdir(),'elite-trial-')),store=openAccountStore(join(dir,'account.db'));
 store.insertAccount({id:'account-a',email:'a@example.test',salt:'a',digest:'a'});
 let count=0;
 const config=c=>({accounts,prices:{},trialCatalog:c,allowedOrigins:['https://pay.example'],reuseMs:60000,reservationStore:store,clock:()=>1000,provider:{createSession:async d=>{count++;return {url:'https://pay.example/month',confirmation:confirmation(d.trialOffer)};}}});
 try{
  const c=createTrialCatalog(fixture()),o=offer(c);
  for(let i=0;i<2;i++)assert.deepEqual(await createCheckout(config(c))({token,...request(o)}),{url:'https://pay.example/month'});
  assert.equal(count,1);const status=store.checkoutStatus({accountId:'account-a',now:1000});
  assert.match(status.plan,/^MONTHLY:[a-f0-9]{64}$/);
  const next=fixture();next.MONTHLY.amountMinor++;
  const c2=createTrialCatalog(next);
  await assert.rejects(createCheckout(config(c2))({token,...request(offer(c2))}),/Checkout busy/);
  assert.equal(count,1);
 }finally{store.close();rmSync(dir,{recursive:true,force:true});}
});

test('private staging explicitly opts into one sandbox trial catalog; rejects live, partial, and ambiguous configuration',async()=>{
 const dir=mkdtempSync(join(tmpdir(),'elite-trial-stage-'));
 try{
  const db=join(dir,'db'),key=join(dir,'key');const {privateKey}=generateKeyPairSync('rsa',{modulusLength:2048});writeFileSync(key,privateKey.export({type:'pkcs8',format:'pem'}),{mode:0o600});
  const config={ELITE_STAGE:'private-staging',ELITE_DB:db,ELITE_SIGNING_KEY:key,ELITE_API_PORT:'0',ELITE_MAX_DEVICES:'2',ELITE_CHECKOUT_ENDPOINT:'https://relay.example/create',ELITE_CHECKOUT_SECRET:'x'.repeat(32),ELITE_CHECKOUT_ORIGIN:'https://pay.example',ELITE_CHECKOUT_MODE:'sandbox',ELITE_TRIAL_CATALOG:JSON.stringify(fixture())};
  assert.equal(deploymentPreflight(config).paymentEnabled,false);
  assert.equal(deploymentPreflight(config).sandboxCheckoutConfigured,true);
  for(const bad of [{ELITE_CHECKOUT_MODE:'live'},{ELITE_CHECKOUT_SECRET:undefined},{ELITE_TRIAL_CATALOG:'{}'},{ELITE_SUBSCRIPTION_PRICE:'legacy'},{ELITE_LIFETIME_PRICE:'legacy'}])assert.throws(()=>deploymentPreflight({...config,...bad}));
  const app=await startStaging(config);try{
   const r=await fetch(`http://127.0.0.1:${app.address.port}/v1/checkout-offers`,{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'});
   assert.equal(r.status,401);
  }finally{await app.close();}
 }finally{rmSync(dir,{recursive:true,force:true});}
});
