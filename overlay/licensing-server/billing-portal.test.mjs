import {test} from 'node:test';import assert from 'node:assert/strict';
import {createBillingPortalRelay} from './billing-portal-relay.mjs';import {createAccountApi} from './api.mjs';
const token='a'.repeat(64);
test('hosted portal sandbox relay confirms cancellation support and exact allowlisted HTTPS origin',async()=>{
 let response={mode:'sandbox',cancelSubscriptionAvailable:true,url:'https://pay.example/manage'},observed;
 const relay=createBillingPortalRelay({endpoint:'https://relay.example/manage',allowedOrigin:'https://pay.example',secret:'x'.repeat(32),fetcher:async(url,options)=>{observed={url,options};return new Response(JSON.stringify(response),{headers:{'Content-Type':'application/json'}});}});
 assert.deepEqual(await relay('customer-account'),{url:'https://pay.example/manage'});
 assert.deepEqual(JSON.parse(observed.options.body),{accountId:'customer-account',mode:'sandbox',purpose:'manage_or_cancel_subscription'});
 assert.equal(observed.options.redirect,'error');
 const valid=response;
 for(const mutation of [{mode:'live'},{cancelSubscriptionAvailable:false},{url:'https://evil.example/manage'},{url:'https://x@pay.example/manage'},{url:'https://pay.example/manage#evil'}]){
  response={...valid,...mutation};await assert.rejects(relay('customer-account'),/Billing portal unavailable/);
 }
});
test('manage billing API uses authenticated account, refuses body account selection and withholds link after revocation',async()=>{
 let active=true,count=0,revoke=false;
 const accounts={authenticate:async t=>active&&t===token?'account-a':null};
 const api=createAccountApi({accounts,issue:()=>null,billingPortal:async id=>{count++;assert.equal(id,'account-a');if(revoke)active=false;return {url:'https://pay.example/manage'};}});
 const {port}=await api.listen();const call=(body,t=token)=>fetch(`http://127.0.0.1:${port}/v1/manage-billing`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${t}`},body:JSON.stringify(body)});
 try{
  assert.equal((await call({},'b'.repeat(64))).status,401);assert.equal((await call({accountId:'victim'})).status,400);assert.equal(count,0);
  assert.deepEqual(await (await call({})).json(),{url:'https://pay.example/manage'});
  revoke=true;assert.equal((await call({})).status,401);assert.equal(count,2);
 }finally{await api.close();}
});

test('staging portal requires complete distinct sandbox trial configuration and never contacts a merchant during preflight',async()=>{
 const {mkdtempSync,rmSync,writeFileSync}=await import('node:fs');const {tmpdir}=await import('node:os');const {join}=await import('node:path');const {generateKeyPairSync}=await import('node:crypto');const {deploymentPreflight}=await import('./staging.mjs');
 const dir=mkdtempSync(join(tmpdir(),'elite-portal-stage-'));
 try{
  const key=join(dir,'key'),db=join(dir,'db');const {privateKey}=generateKeyPairSync('rsa',{modulusLength:2048});writeFileSync(key,privateKey.export({type:'pkcs8',format:'pem'}),{mode:0o600});
  const env={ELITE_STAGE:'private-staging',ELITE_DB:db,ELITE_SIGNING_KEY:key,ELITE_MAX_DEVICES:'2',ELITE_CHECKOUT_MODE:'sandbox',ELITE_CHECKOUT_ENDPOINT:'https://relay.example/create',ELITE_CHECKOUT_SECRET:'x'.repeat(32),ELITE_CHECKOUT_ORIGIN:'https://pay.example',ELITE_TRIAL_CATALOG:JSON.stringify({MONTHLY:{priceId:'m',amountMinor:101,currency:'USD'},YEARLY:{priceId:'y',amountMinor:102,currency:'USD'},LIFETIME:{priceId:'l',amountMinor:103,currency:'USD'}})};
  const portal={ELITE_BILLING_PORTAL_ENDPOINT:'https://relay.example/manage',ELITE_BILLING_PORTAL_SECRET:'y'.repeat(32),ELITE_BILLING_PORTAL_ORIGIN:'https://pay.example'};
  assert.equal(deploymentPreflight({...env,...portal}).paymentEnabled,false);
  for(const invalid of [{ELITE_CHECKOUT_MODE:'live'},{ELITE_BILLING_PORTAL_SECRET:env.ELITE_CHECKOUT_SECRET},{ELITE_BILLING_PORTAL_ORIGIN:'https://pay.example/path'},{ELITE_BILLING_PORTAL_ENDPOINT:undefined}])assert.throws(()=>deploymentPreflight({...env,...portal,...invalid}));
  assert.throws(()=>deploymentPreflight({...env,...portal,ELITE_TRIAL_CATALOG:undefined,ELITE_SUBSCRIPTION_PRICE:'legacy1',ELITE_LIFETIME_PRICE:'legacy2'}));
 }finally{rmSync(dir,{recursive:true,force:true});}
});
