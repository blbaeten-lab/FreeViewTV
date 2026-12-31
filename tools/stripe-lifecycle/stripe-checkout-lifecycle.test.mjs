import test from 'node:test';
import assert from 'node:assert/strict';
import {mkdtempSync,rmSync} from 'node:fs';
import {join} from 'node:path';
import {tmpdir} from 'node:os';
import {createHmac} from 'node:crypto';
import {openAccountStore} from './sqlite-store.mjs';
import {openBillingStore} from './billing.mjs';
import {createAccountApi} from './api.mjs';
import {createCheckout} from './checkout.mjs';
import {createStripeSandbox,STRIPE_API_VERSION} from './stripe-sandbox.mjs';
import {createStripeVerifier,createStripeWebhookReceiver,openStripeWebhookInbox,STRIPE_WEBHOOK_PATH} from './stripe-webhook.mjs';
import {createStripeFinancialPreview} from './stripe-financial-preview.mjs';
import {openStripeReconciliationFence,createStripeMockReconciliationRunner} from './stripe-reconciliation-fence.mjs';
// Deliberately fictional amounts and IDs; not merchant prices or card data.
// No transport may use global fetch except loopback HTTP to the actual application API.
const catalog={MONTHLY:{priceId:'price_Month',amountMinor:731,currency:'USD'},YEARLY:{priceId:'price_Year',amountMinor:8321,currency:'USD'},LIFETIME:{priceId:'price_Life',amountMinor:9541,currency:'USD'}};
const token='a'.repeat(64),secret='whsec_abcdefghijklmnopqrstuvwxyz',key='sk_test_abcdefghijklmnopqrstuvwxyz';
const sessionId='cs_test_Lifecycle',account='acct_test',customer='cus_Test';
const trialStart=Date.UTC(2026,10,17)/1000,anchor=Date.UTC(2026,11,1)/1000,day=86400;
const fakeAuth={authenticate:async t=>t===token?account:null};
async function setup(plan){
 const dir=mkdtempSync(join(tmpdir(),'stripe-lifecycle-')),path=join(dir,'db');
 let now=trialStart,session=null,events=new Map(),calls=[],status='trialing',scheduled=false,renewal='none',hostedConsent=false,zeroInvoice=true,cardAttached=false,portalOpened=false;
 const accounts=openAccountStore(path),billing=openBillingStore(path,{clock:()=>now}),inbox=openStripeWebhookInbox(path);
 accounts.insertAccount({id:account,email:'synthetic@example.test',salt:'s',digest:'d'});accounts.markVerified(account);
 const recurring=plan!=='LIFETIME',amount=catalog[plan].amountMinor,priceId=catalog[plan].priceId,period=plan==='YEARLY'?'year':'month',end=Date.UTC(2027,plan==='YEARLY'?11:0,1)/1000;
 const base=(id,object,extra={})=>({id,object,livemode:false,...extra});
 const price=base(priceId,'price',{active:true,currency:'usd',unit_amount:amount,billing_scheme:'per_unit',custom_unit_amount:null,transform_quantity:null,tiers_mode:null,type:recurring?'recurring':'one_time',recurring:recurring?{interval:period,interval_count:1,usage_type:'licensed'}:null});
 const list=(url,data=[])=>({object:'list',url,has_more:false,data});
 const metadata=()=>session.metadata;
 const invoice=(id,zero)=>base(id,'invoice',{customer,currency:'usd',parent:{type:'subscription_details',subscription_details:{subscription:'sub_Test'}},collection_method:'charge_automatically',billing_reason:zero?'subscription_create':'subscription_cycle',status:zero||renewal==='paid'?'paid':'open',total:zero?0:amount,subtotal:zero?0:amount,amount_due:zero?0:amount,amount_paid:zero?0:renewal==='paid'?amount:0,amount_remaining:zero||renewal==='paid'?0:amount,amount_overpaid:0,amount_shipping:0,post_payment_credit_notes_amount:0,pre_payment_credit_notes_amount:0,discounts:[],total_discount_amounts:[],total_taxes:[],status_transitions:{paid_at:zero?trialStart:renewal==='paid'?anchor:null}});
 const invoiceLine=zero=>base(zero?'il_Zero':'il_Renewal','line_item',{currency:'usd',quantity:1,amount:zero?0:amount,parent:{type:'subscription_item_details',subscription_item_details:{subscription:'sub_Test',subscription_item:'si_Test',proration:false}},pricing:{type:'price_details',price_details:{price:priceId}},period:{start:zero?trialStart:anchor,end:zero?anchor:end},discount_amounts:[],taxes:[]});
 const fetcher=async(url,init)=>{
  const u=new URL(url),p=u.pathname,b=init.body&&Object.fromEntries(new URLSearchParams(init.body));calls.push([p,init.method,b]);assert.equal(u.origin,'https://api.stripe.com');assert.equal(init.headers.Authorization,'Bearer '+key);assert.equal(init.headers['Stripe-Version'],STRIPE_API_VERSION);assert.equal(init.redirect,'error');
  let result;
  if(p==='/v1/customers/'+customer)result=base(customer,'customer',{metadata:{elite_account_id:account,elite_trial_eligible:'true'},balance:0,delinquent:false,discount:null});
  else if(p==='/v1/prices/'+priceId)result=price;
  else if(p==='/v1/billing_portal/configurations/bpc_Test')result=base('bpc_Test','billing_portal.configuration',{active:true,features:{subscription_cancel:{enabled:true,mode:'at_period_end',proration_behavior:'none'},subscription_update:{enabled:false}}});
  else if(p==='/v1/billing_portal/sessions'&&b){assert.equal(b.customer,customer);assert.equal(b.configuration,'bpc_Test');portalOpened=true;result=base('bps_Test','billing_portal.session',{customer,configuration:b.configuration,return_url:b.return_url,url:'https://billing.stripe.com/p/session?secret=test_fixture'});}
  else if(p==='/v1/checkout/sessions'&&b){
   assert.equal(session,null);assert.equal(b.customer,customer);assert.equal(b.client_reference_id,account);assert.equal(b['line_items[0][price]'],priceId);assert.equal(b['payment_method_types[0]'],'card');assert.equal(b['consent_collection[terms_of_service]'],'required');assert.ok(init.headers['Idempotency-Key']);
   assert.equal(b.mode,recurring?'subscription':'payment');assert.equal(b['subscription_data[trial_period_days]'],recurring?'14':undefined);assert.equal(b.payment_method_collection,recurring?'always':undefined);assert.equal(b['subscription_data[trial_settings][end_behavior][missing_payment_method]'],recurring?'cancel':undefined);
   session=base(sessionId,'checkout.session',{customer,client_reference_id:account,mode:b.mode,status:'open',currency:'usd',amount_total:recurring?0:amount,ui_mode:b.ui_mode,consent_collection:{terms_of_service:'required'},custom_text:{submit:{message:b['custom_text[submit][message]']}},metadata:{elite_account_id:account,elite_plan:plan,elite_offer_id:b['metadata[elite_offer_id]']},payment_method_collection:'always',success_url:b.success_url,cancel_url:b.cancel_url,url:'https://checkout.stripe.com/c/pay/'+sessionId+'#opaque',subscription:null,payment_intent:null,payment_status:'unpaid'});result=session;
  }else if(['/v1/subscriptions','/v1/checkout/sessions','/v1/payment_intents'].includes(p))result=list(p,session?[{id:sessionId}]:[]);
  else if(p.startsWith('/v1/events/'))result=events.get(p.split('/').at(-1));
  else if(p==='/v1/checkout/sessions/'+sessionId){result={...session,consent:{terms_of_service:hostedConsent?'accepted':null}};}
  else if(p.endsWith('/line_items'))result=list(p,[{object:'item',quantity:1,price}]);
  else if(p==='/v1/subscriptions/sub_Test')result=base('sub_Test','subscription',{metadata:metadata(),customer,currency:'usd',collection_method:'charge_automatically',status,cancel_at_period_end:scheduled,cancel_at:scheduled?(now<anchor?anchor:end):null,trial_start:trialStart,trial_end:anchor,billing_cycle_anchor:anchor,default_payment_method:cardAttached?'pm_Test':null,items:{has_more:false,data:[{id:'si_Test',quantity:1,price}]}});
  else if(p==='/v1/invoices'){assert.equal(u.searchParams.get('subscription'),'sub_Test');result=list(p,[...(zeroInvoice?[{id:'in_Zero'}]:[]),...(renewal!=='none'?[{id:'in_Renewal'}]:[])]);}
  else if(/^\/v1\/invoices\/in_(Zero|Renewal)$/.test(p))result=invoice(p.split('/').at(-1),p.endsWith('Zero'));
  else if(p.endsWith('/lines'))result=list(p,[invoiceLine(p.includes('in_Zero'))]);
  else if(p==='/v1/invoice_payments')result=list(p,u.searchParams.get('invoice')==='in_Zero'?[]:[base('inpay_Test','invoice_payment',{invoice:'in_Renewal',currency:'usd',amount_requested:amount,amount_paid:renewal==='paid'?amount:null,status:renewal==='paid'?'paid':'open',payment:{type:'payment_intent',payment_intent:'pi_Test'},status_transitions:{paid_at:renewal==='paid'?anchor:null}})]);
  else if(p==='/v1/payment_intents/pi_Test')result=base('pi_Test','payment_intent',{metadata:metadata(),customer,currency:'usd',amount,amount_received:renewal==='paid'?amount:0,amount_capturable:0,status:renewal==='paid'?'succeeded':'requires_payment_method',latest_charge:renewal==='paid'?'ch_Test':null});
  else if(p==='/v1/charges/ch_Test')result=base('ch_Test','charge',{customer,currency:'usd',payment_intent:'pi_Test',status:'succeeded',amount,amount_captured:amount,amount_refunded:0,refunded:false,disputed:false,paid:true,captured:true,failure_code:null,payment_method_details:{type:'card'}});
  else if(['/v1/refunds','/v1/disputes'].includes(p))result=list(p);
  else assert.fail('Unrecognized synthetic request '+p);
  assert.ok(result,'missing mock resource '+p);return Response.json(result);
 };
 const adapter=createStripeSandbox({mode:'test-data-only',secret:key,catalog,customers:{[account]:customer},portalConfiguration:'bpc_Test',returnOrigin:'https://client.example.test',successUrl:'https://client.example.test/success',cancelUrl:'https://client.example.test/cancel',managementReturnUrl:'https://client.example.test/account',fetcher});
 const checkout=createCheckout({accounts:fakeAuth,provider:adapter.provider,prices:{},allowedOrigins:adapter.allowedOrigins,trialCatalog:adapter.trialCatalog,requireStripeBinding:true,reuseMs:60000,reservationStore:accounts,clock:()=>now*1000});
 const api=createAccountApi({accounts:fakeAuth,issue:()=>assert.fail('never issue'),devices:billing,checkout,checkoutStatus:id=>accounts.checkoutStatus({accountId:id,now:now*1000}),trialCatalog:adapter.trialCatalog,billingPortal:adapter.billingPortal,stripeWebhookReceiver:createStripeWebhookReceiver({verify:createStripeVerifier({mode:'test-data-only',secret,clock:()=>now}),inbox}),clock:()=>now*1000,requestsPerMinute:100});
 const {port}=await api.listen(),root='http://127.0.0.1:'+port;
 const call=async(path,body,t=token)=>fetch(root+'/v1/'+path,{method:'POST',headers:{'Content-Type':'application/json',Authorization:'Bearer '+t},body:JSON.stringify(body)});
 let fences=openStripeReconciliationFence(path,{mode:'mock-only',clock:()=>now*1000});
 const preview=createStripeFinancialPreview({mode:'mock-only',secret:key,inbox,bindingLookup:id=>accounts.stripeBindingBySession(id),accountLookup:id=>accounts.findId(id),membershipLookup:id=>billing.membership(id),clock:()=>now*1000,fetcher});
 let counter=0;
 async function receipt(type,objectType,id,{created=now,sign=true,eventId='evt_'+ ++counter}={}){
  const event=base(eventId,'event',{type,api_version:STRIPE_API_VERSION,created,data:{object:base(id,objectType,{status:'paid'})}});
  const raw=Buffer.from(JSON.stringify(event,null,2)),signature='t='+now+',v1='+(sign?createHmac('sha256',secret).update(now+'.').update(raw).digest('hex'):'0'.repeat(64));
  events.set(eventId,event);
  const response=await fetch(root+STRIPE_WEBHOOK_PATH,{method:'POST',headers:{'Content-Type':'application/json','Stripe-Signature':signature},body:raw});
  return {eventId,code:response.status,body:await response.json()};
 }
 async function evaluate(eventId,decision,revision){
  const result=await createStripeMockReconciliationRunner({fences,preview})({eventId,sessionId});
  assert.deepEqual(result,{status:'completed',mockRevision:revision,decision,grantsEnabled:false});assert.equal(billing.membership(account).status,'NONE');assert.equal(billing.membership(account).active,false);
  return fences.get(eventId);
 }
 async function start(){
  assert.equal((await call('checkout-offers',{},'b'.repeat(64))).status,401);const listed=await (await call('checkout-offers',{})).json();const offer=listed.offers.find(x=>x.plan===plan);
  assert.equal(offer.trialDays,recurring?14:0);assert.equal(offer.autoRenew,recurring);assert.equal(offer.amountMinor,amount);
  assert.equal((await call('checkout',{plan,offerId:offer.offerId,acceptedTerms:false})).status,400);
  assert.equal(calls.length,0);assert.equal((await call('checkout',{plan,offerId:offer.offerId,acceptedTerms:true})).status,200);
  assert.equal(accounts.stripeBindingBySession(sessionId).offerId,offer.offerId);
  assert.equal((await (await call('purchase-status',{})).json()).status,'LINK_ISSUED');
  assert.equal(billing.membership(account).active,false);
 }
 return {start,call,receipt,evaluate,preview,run:eventId=>createStripeMockReconciliationRunner({fences,preview})({eventId,sessionId}),setTime:n=>now=n,
  complete({consent=true}={}){hostedConsent=consent;cardAttached=true;session={...session,status:'complete',payment_status:'paid',subscription:recurring?'sub_Test':null,payment_intent:recurring?null:'pi_Test'};if(!recurring)renewal='paid';},
  setRenewal(p){assert.ok(cardAttached&&!scheduled&&now>=anchor);renewal=p;status=p==='paid'?'active':'past_due';},
  cancel(){assert.equal(portalOpened,true);scheduled=true;},
  expire(){assert.ok(scheduled&&now>=(renewal==='paid'?end:anchor));status='canceled';},
  omitZeroInvoice(){zeroInvoice=false;},get calls(){return calls;},get end(){return end;},restart(){fences.close();fences=openStripeReconciliationFence(path,{mode:'mock-only',clock:()=>now*1000});},async close(){await api.close();fences.close();inbox.close();billing.close();accounts.close();rmSync(dir,{recursive:true,force:true});}};
}
const sub=(t,other={})=>t.receipt('customer.subscription.updated','subscription','sub_Test',other);
const hosted=(t,other={})=>t.receipt('checkout.session.completed','checkout.session',sessionId,other);
const invoice=(t,paid)=>t.receipt(paid?'invoice.paid':'invoice.payment_failed','invoice','in_Renewal');
async function portal(t){assert.equal((await t.call('manage-billing',{},'b'.repeat(64))).status,401);const r=await t.call('manage-billing',{});assert.deepEqual(await r.json(),{url:'https://billing.stripe.com/p/session?secret=test_fixture'});}
test('one real HTTP+adapter+durable mock lifecycle: trial consent, portal cancellation before renewal, expiry and out-of-order replay',async()=>{
 const t=await setup('MONTHLY');try{
  await t.start();t.complete();const first=await hosted(t);assert.equal(first.code,200);assert.equal(first.body.status,'queued');await t.evaluate(first.eventId,'MOCK_TRIALING',1);
  assert.equal((await t.receipt('checkout.session.completed','checkout.session',sessionId,{eventId:first.eventId})).body.status,'duplicate');
  t.setTime(trialStart+7*day);await portal(t);t.cancel();await t.evaluate((await sub(t)).eventId,'MOCK_TRIAL_CANCELED',2);
  t.setTime(anchor);t.expire();await t.evaluate((await t.receipt('customer.subscription.deleted','subscription','sub_Test')).eventId,'MOCK_CANCELED_REVOKE_REVIEW',3);
  await t.evaluate((await hosted(t,{created:trialStart})).eventId,'MOCK_CANCELED_REVOKE_REVIEW',4);
  t.restart();assert.deepEqual(await t.run(first.eventId),{status:'duplicate',mockRevision:1});
 }finally{await t.close();}
});
test('monthly/yearly auto-renew mock with zero-dollar paid trial invoice retained, failed invoice then successful retry, post-trial cancellation paid-through and expiry',async()=>{
 for(const plan of ['MONTHLY','YEARLY']){
  const t=await setup(plan);try{
   await t.start();t.complete();await t.evaluate((await hosted(t)).eventId,'MOCK_TRIALING',1);
   t.setTime(anchor+1);t.setRenewal('failed');await t.evaluate((await invoice(t,false)).eventId,'MOCK_PAYMENT_FAILED_REVIEW',2);
   t.setRenewal('paid');const paid=await invoice(t,true),row=await t.evaluate(paid.eventId,'MOCK_PAID_SUBSCRIPTION',3);assert.equal(row.coveredStart,anchor);assert.equal(row.coveredEnd,t.end);
   await portal(t);t.cancel();const canceled=await t.evaluate((await sub(t)).eventId,'MOCK_PAID_CANCELED',4);assert.equal(canceled.coveredEnd,t.end);
   t.setTime(t.end);t.expire();await t.evaluate((await sub(t)).eventId,'MOCK_CANCELED_REVOKE_REVIEW',5);
   await t.evaluate((await hosted(t,{created:trialStart})).eventId,'MOCK_CANCELED_REVOKE_REVIEW',6);
  }finally{await t.close();}
 }
});
test('separate lifetime checkout crosses actual adapter; forged HTTP receipt and missing zero trial invoice cannot classify or grant',async()=>{
 const life=await setup('LIFETIME');try{
  await life.start();life.complete();const fake=await hosted(life,{sign:false});assert.equal(fake.code,400);await assert.rejects(life.run(fake.eventId));
  await life.evaluate((await hosted(life)).eventId,'MOCK_LIFETIME_PAID',1);
 }finally{await life.close();}
 const trial=await setup('MONTHLY');try{
  await trial.start();trial.complete();trial.omitZeroInvoice();const receipt=await hosted(trial);assert.equal(receipt.code,200);await assert.rejects(trial.run(receipt.eventId));
 }finally{await trial.close();}
 const consent=await setup('MONTHLY');try{
  await consent.start();consent.complete({consent:false});await consent.evaluate((await hosted(consent)).eventId,'REVIEW_REQUIRED',1);
 }finally{await consent.close();}
});
