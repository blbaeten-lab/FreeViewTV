import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {DatabaseSync} from 'node:sqlite';
import {createAccounts} from './accounts.mjs';
import {openAccountStore} from './sqlite-store.mjs';
import {openBillingStore} from './billing.mjs';
import {openGooglePlayPurchasePreview} from './google-play-purchase-preview.mjs';
const packageName='com.freeview.tv',DAY=86400000;
const catalog={MONTHLY:{productId:'fixture_membership',basePlanId:'fixture-month',offerId:'fixture-month-14',trialDays:14,billingPeriod:'P1M'},YEARLY:{productId:'fixture_membership',basePlanId:'fixture-year',offerId:'fixture-year-14',trialDays:14,billingPeriod:'P1Y'},LIFETIME:{productId:'fixture_lifetime',purchaseOptionId:'fixture-once'}};
const oa='fixture_'+'a'.repeat(40),ob='fixture_'+'b'.repeat(40),tok='fixture_abcdefgh1234567890',tok2='fixture_bcdefghi1234567890',tok3='fixture_cdefghij1234567890';
const ord='GPA.1234-5678-9012-34567',ord2=ord+'..1';
const start=Date.UTC(2026,11,1),end=start+14*DAY,paidEnd=Date.UTC(2027,0,15);
const iso=n=>new Date(n).toISOString(),ack='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',pending='ACKNOWLEDGEMENT_STATE_PENDING';
function subscription(plan='MONTHLY',{obf=oa,state='ACTIVE',trial=true,autoRenew=true,expiry=trial?end:paidEnd,order=ord,acknowledgementState=ack}={}){
 const c=catalog[plan],isPending=['PENDING','PENDING_PURCHASE_CANCELED'].includes(state);
 return {kind:'androidpublisher#subscriptionPurchaseV2',regionCode:'US',testPurchase:{},etag:'fixture-etag',subscriptionState:'SUBSCRIPTION_STATE_'+state,externalAccountIdentifiers:{obfuscatedExternalAccountId:obf},acknowledgementState:isPending?pending:acknowledgementState,...(isPending?{}:{startTime:iso(start)}),lineItems:[{productId:c.productId,offerDetails:{basePlanId:c.basePlanId,offerId:c.offerId},autoRenewingPlan:{autoRenewEnabled:autoRenew},...(isPending?{}:{expiryTime:iso(expiry),latestSuccessfulOrderId:order,offerPhase:trial?{freeTrial:{}}:{basePrice:{}}})}]};
}
function lifetime({obf=oa,state='PURCHASED',refundableQuantity=1,consumed=false,order=ord,acknowledgementState=ack}={}){
 return {kind:'androidpublisher#productPurchaseV2',testPurchaseContext:{fopType:'TEST'},obfuscatedExternalAccountId:obf,regionCode:'US',purchaseStateContext:{purchaseState:state},acknowledgementState:state==='PENDING'?pending:acknowledgementState,...(state==='PENDING'?{}:{purchaseCompletionTime:iso(start),orderId:order}),productLineItem:[{productId:catalog.LIFETIME.productId,productOfferDetails:{purchaseOptionId:catalog.LIFETIME.purchaseOptionId,quantity:1,refundableQuantity,consumptionState:consumed?'CONSUMPTION_STATE_CONSUMED':'CONSUMPTION_STATE_YET_TO_BE_CONSUMED'}}]};
}
function setup(){
 const dir=mkdtempSync(join(tmpdir(),'elite-play-preview-')),path=join(dir,'db'),store=openAccountStore(path);
 let now=start+DAY;
 // Real account DB and real session authentication, deterministic synthetic fixture secrets.
 const a='a'.repeat(48),b='b'.repeat(48),other='c'.repeat(48),raw='a'.repeat(64),rawB='b'.repeat(64),rawOther='c'.repeat(64);
 const accounts=createAccounts({store,clock:()=>Math.floor(now/1000)});
 const billing=openBillingStore(path,{clock:()=>Math.floor(now/1000)});
 const options={mode:'mock-only',packageName,catalog,syntheticAccounts:{[a]:oa,[b]:ob},accounts,membershipLookup:id=>billing.membership(id),clock:()=>now};
 let resource=subscription(),override={},calls=0,preview=null;
 function read(){
  const d=new DatabaseSync(path,{readOnly:true});try{return {tokens:d.prepare('SELECT * FROM google_play_mock_restore').all(),orders:d.prepare('SELECT * FROM google_play_mock_order_bindings').all(),billing:d.prepare('SELECT COUNT(*) n FROM billing_events').get().n,devices:d.prepare('SELECT COUNT(*) n FROM license_devices').get().n};}finally{d.close();}
 }
 const verifyMock=async req=>{calls++;assert.deepEqual(Object.keys(req).sort(),['packageName','purchaseToken','resourceType']);assert.equal(req.packageName,packageName);return {mode:'mock-only',packageName:req.packageName,purchaseToken:req.purchaseToken,resourceType:req.resourceType,observedAtMs:now,resource:structuredClone(resource),adverse:{packageName:req.packageName,purchaseToken:req.purchaseToken,complete:true,voidedOrders:[]},...override};};
 return {dir,path,a,b,other,raw,rawB,rawOther,accounts,store,billing,options,verifyMock,read,get calls(){return calls;},get now(){return now;},
 async init(){const {createHash}=await import('node:crypto');for(const [id,email,token] of [[a,'a@example.test',raw],[b,'b@example.test',rawB],[other,'other@example.test',rawOther]]){
  store.insertAccount({id,email,salt:'s',digest:'d'});store.markVerified(id);store.insertSession(createHash('sha256').update(token).digest('hex'),{accountId:id,digest:'d',salt:'s',expires:Math.floor(start/1000)+365*86400*3});
 }this.open();return this;},
 open(extra={}){preview=openGooglePlayPurchasePreview(path,{...options,verifyMock,...extra});},
 restart(extra={}){preview.close();this.open(extra);},
 set(x,ov={}){resource=x;override=ov;},advance(ms){now+=ms;},
 async restore(plan='MONTHLY',purchaseToken=tok,token=raw,p=packageName){return preview.restore({token,plan,purchaseToken,packageName:p});},
 close(){preview?.close();billing.close();store.close();rmSync(dir,{recursive:true,force:true});}};
}
const never=x=>{assert.equal(x.grantsEnabled,false);assert.equal(x.restorePerformed,false);assert.equal(x.acknowledgementPerformed,false);};
async function decision(t,expected,plan='MONTHLY',token=tok){const r=await t.restore(plan,token);assert.equal(r.decision,expected);never(r);assert.equal(t.billing.membership(t.a).status,'NONE');return r;}
test('mock-only config, real authenticated fixture binding, package/product/account/plan/test flag and trusted envelope strict',async()=>{
 const t=await setup().init();try{
  for(const config of [{mode:'live'},{verifyMock:undefined},{packageName:'bad'},{catalog:{...catalog,MONTHLY:{...catalog.MONTHLY,trialDays:7}}},{syntheticAccounts:{[t.a]:oa,[t.b]:oa}}])assert.throws(()=>openGooglePlayPurchasePreview(t.path,{...t.options,verifyMock:t.verifyMock,...config}));
  await assert.rejects(t.restore('MONTHLY',tok,t.rawOther));await assert.rejects(t.restore('MONTHLY',tok,t.raw,'com.evil.tv'));await assert.rejects(t.restore('MONTHLY','real_token',t.raw));assert.equal(t.calls,0);
  for(const x of [
   [{...subscription(),testPurchase:undefined},{}],
   [{...subscription(),externalAccountIdentifiers:{obfuscatedExternalAccountId:ob}},{}],
   [{...subscription(),lineItems:[{...subscription().lineItems[0],productId:'wrong'}]},{}],
   [subscription('YEARLY'),{}],[{...subscription(),linkedPurchaseToken:tok2},{}],
   [subscription(),{packageName:'com.evil.tv'}],[subscription(),{purchaseToken:tok2}],[subscription(),{resourceType:'product'}],
   [subscription(),{mode:'live'}],[subscription(),{observedAtMs:start}],[subscription(),{observedAtMs:t.now+1}],
   [subscription(),{adverse:{packageName,purchaseToken:tok,complete:false,voidedOrders:[]}}],
   [subscription(),{adverse:{packageName,purchaseToken:tok2,complete:true,voidedOrders:[]}}],
   [subscription(),{adverse:{packageName,purchaseToken:tok,complete:true,voidedOrders:['bad-order']}}],
   [subscription('MONTHLY',{expiry:end+DAY}),{}]
  ]){t.set(...x);await assert.rejects(t.restore());assert.equal(t.read().tokens.length,0);}
  t.set(subscription());await decision(t,'MOCK_TRIAL_REVIEW');
  const before=t.calls;t.set(subscription('MONTHLY',{obf:ob}));await assert.rejects(t.restore('MONTHLY',tok,t.rawB));assert.equal(t.calls,before);
  assert.equal(t.read().billing,0);assert.equal(t.read().devices,0);
 }finally{t.close();}
});
test('monthly/yearly trial, provider cancellation/expiry, verified paid review, pending, acknowledgement/hold/grace; never infer grants',async()=>{
 for(const plan of ['MONTHLY','YEARLY']){const t=await setup().init();try{
  t.set(subscription(plan,{state:'PENDING'}));await decision(t,'MOCK_PENDING',plan);
  t.advance(1);t.set(subscription(plan));const trial=await decision(t,'MOCK_TRIAL_REVIEW',plan);assert.equal(trial.reportedTrialEndMs,end);
  t.advance(1);t.set(subscription(plan,{state:'CANCELED',autoRenew:false}));assert.equal((await decision(t,'MOCK_TRIAL_CANCELED_REVIEW',plan)).autoRenew,false);
  t.advance(14*DAY);t.set(subscription(plan,{state:'EXPIRED',autoRenew:false}));await decision(t,'MOCK_EXPIRED',plan);
  assert.equal(t.read().billing,0);assert.equal(t.read().devices,0);
 }finally{t.close();}}
 const t=await setup().init();try{
  t.advance(14*DAY);t.set(subscription('MONTHLY',{trial:false,order:ord2,acknowledgementState:pending}));await decision(t,'MOCK_ACKNOWLEDGEMENT_REQUIRED_REVIEW');
  for(const [state,want,autoRenew] of [['ACTIVE','MOCK_PAID_REVIEW',true],['IN_GRACE_PERIOD','MOCK_GRACE_REVIEW',true],['ON_HOLD','MOCK_PAYMENT_HOLD_REVIEW',true],['PAUSED','MOCK_PAYMENT_HOLD_REVIEW',true],['CANCELED','MOCK_CANCELED_ACCESS_REVIEW',false]]){
   t.advance(1);t.set(subscription('MONTHLY',{state,trial:false,order:ord2,autoRenew}));const r=await decision(t,want);assert.equal(r.reportedTrialEndMs,null);assert.equal(r.reportedExpiryMs,paidEnd);
  }
 }finally{t.close();}
});
test('lifetime separate, nonconsumable, test card, pending and refund/revocation; duplicate restore across restart and no raw token/order retained',async()=>{
 const t=await setup().init();try{
  t.set(lifetime({state:'PENDING'}));await decision(t,'MOCK_PENDING','LIFETIME');
  t.advance(1);t.set(lifetime());let r=await decision(t,'MOCK_LIFETIME_REVIEW','LIFETIME');assert.equal(r.reportedExpiryMs,null);assert.equal(r.reportedTrialEndMs,null);assert.equal(r.mockRevision,2);
  t.restart();r=await decision(t,'MOCK_LIFETIME_REVIEW','LIFETIME');assert.equal(r.status,'unchanged');assert.equal(r.mockRevision,2);
  t.advance(1);t.set(lifetime({refundableQuantity:0}));await decision(t,'MOCK_REVOKED_REVIEW','LIFETIME');
  t.advance(1);t.set(lifetime());await assert.rejects(t.restore('LIFETIME'));
  assert.equal(t.read().tokens.length,1);assert.equal(t.read().orders.length,1);assert.doesNotMatch(JSON.stringify(t.read()),/fixture_abcdefgh1234567890|GPA\.1234|fixture_aaaaaaaa/);
  assert.equal(t.read().tokens[0].decision,'MOCK_REVOKED_REVIEW');assert.equal(t.read().billing,0);
 }finally{t.close();}
 const neg=await setup().init();try{
  for(const v of [{...lifetime(),testPurchaseContext:undefined},{...lifetime(),testPurchaseContext:{fopType:'FOP_TYPE_UNSPECIFIED'}},{...lifetime(),productLineItem:[{...lifetime().productLineItem[0],productOfferDetails:{...lifetime().productLineItem[0].productOfferDetails,quantity:2}}]}]){neg.set(v);await assert.rejects(neg.restore('LIFETIME'));}
  neg.set(lifetime({consumed:true}));await decision(neg,'MOCK_CONSUMED_REVIEW','LIFETIME');
 }finally{neg.close();}
});
test('order history survives renewal; stale conflicting observations and duplicate order across tokens denied; void evidence never grants',async()=>{
 const t=await setup().init();try{
  await decision(t,'MOCK_TRIAL_REVIEW');
  t.advance(14*DAY);t.set(subscription('MONTHLY',{trial:false,order:ord2}));await decision(t,'MOCK_PAID_REVIEW');assert.equal(t.read().orders.length,2);
  t.set(subscription('MONTHLY',{trial:false,order:ord}));await assert.rejects(t.restore('MONTHLY',tok2));assert.equal(t.read().tokens.length,1);
  // Same observed time + conflicting evidence cannot overwrite previous review.
  t.set(subscription('MONTHLY',{trial:false,order:ord2,state:'CANCELED',autoRenew:false}));await assert.rejects(t.restore());
  t.advance(1);t.set(subscription('MONTHLY',{trial:false,order:ord2}),{adverse:{packageName,purchaseToken:tok,complete:true,voidedOrders:[ord]}});await decision(t,'MOCK_REVOKED_REVIEW');
  t.advance(1);t.set(subscription('MONTHLY',{trial:false,order:ord2}));await assert.rejects(t.restore());assert.equal(t.read().tokens[0].decision,'MOCK_REVOKED_REVIEW');
  assert.equal(t.read().billing,0);assert.equal(t.read().devices,0);
 }finally{t.close();}
});
test('verifier failure and session revocation after mock lookup leave no binding or grant; no route or production data',async()=>{
 const t=await setup().init();try{
  t.restart({verifyMock:async()=>{throw Error('mock unavailable');}});await assert.rejects(t.restore());assert.equal(t.read().tokens.length,0);
  t.restart({verifyMock:async request=>{const r=await t.verifyMock(request);await t.accounts.logout(t.raw);return r;}});
  await assert.rejects(t.restore());assert.equal(t.read().tokens.length,0);assert.equal(t.read().billing,0);
 }finally{t.close();}
});
