import {test} from 'node:test';import assert from 'node:assert/strict';
import {mkdtempSync,rmSync} from 'node:fs';import {tmpdir} from 'node:os';import {join} from 'node:path';
import {createHmac,generateKeyPairSync} from 'node:crypto';import {DatabaseSync} from 'node:sqlite';
import {openAccountStore} from './sqlite-store.mjs';import {openBillingStore} from './billing.mjs';import {createIssuer} from './issuer.mjs';
import {createBillingReceiver} from './checkout.mjs';import {createAccountApi} from './api.mjs';import {reconcileBilling} from './billing-reconcile.mjs';import {repairBilling} from './billing-repair.mjs';import {businessReport} from './reporting.mjs';import {openRenewalReminders} from './renewal-reminders.mjs';

test('verified sandbox trial/cancellation/renewal, expiry without local autocharge, replay protection, and migration-safe existing DB',async()=>{
 const dir=mkdtempSync(join(tmpdir(),'elite-phase-')),path=join(dir,'db');const accounts=openAccountStore(path);
 let billing,api,now=1800000000;
 const start=now,end=start+14*86400,token='a'.repeat(64),installation='b'.repeat(64),secret=Buffer.alloc(32,7);
 try{
  for(const id of ['old','customer']){accounts.insertAccount({id,email:id+'@example.test',salt:'s',digest:'d'});accounts.markVerified(id);}
  const old=new DatabaseSync(path);
  old.exec(`CREATE TABLE billing_events(id TEXT PRIMARY KEY,accountId TEXT NOT NULL REFERENCES accounts(id),revision INTEGER NOT NULL,kind TEXT NOT NULL,paidUntil INTEGER NOT NULL,active INTEGER NOT NULL,UNIQUE(accountId,revision));
  CREATE TABLE billing_state(accountId TEXT PRIMARY KEY REFERENCES accounts(id),revision INTEGER NOT NULL,kind TEXT NOT NULL,paidUntil INTEGER NOT NULL,active INTEGER NOT NULL);
  INSERT INTO billing_events VALUES('old','old',1,'LIFETIME',0,1);
  INSERT INTO billing_state VALUES('old',1,'LIFETIME',0,1)`);
  old.close();
  billing=openBillingStore(path,{clock:()=>now,maxDevices:2});
  assert.deepEqual(billing.membership('old'),{kind:'LIFETIME',active:true,paidUntil:0,maxDevices:2,status:'LIFETIME'});
  const receiver=createBillingReceiver({secret,clock:()=>now,billing:{record:e=>{if(e.mode!=='sandbox')throw Error('Sandbox only');return billing.record(e);}}});
  const {privateKey}=generateKeyPairSync('rsa',{modulusLength:2048});const issue=createIssuer({privateKey,clock:()=>now,lookup:(...a)=>billing.lookup(...a)});
  api=createAccountApi({accounts:{authenticate:async t=>t===token?'customer':null},issue,devices:billing,billingReceiver:receiver,checkoutStatus:()=>({status:'NO_RECENT_CHECKOUT'}),checkout:()=>({url:'https://pay.example'})});
  const {port}=await api.listen();const call=(route,body,headers={})=>fetch(`http://127.0.0.1:${port}/${route}`,{method:'POST',headers:{'Content-Type':'application/json',Authorization:`Bearer ${token}`,...headers},body:JSON.stringify(body)});
  const event=(e,bad=false)=>{const body=JSON.stringify(e),timestamp=String(now);return call('internal/sandbox-billing',e,{'x-billing-timestamp':timestamp,'x-billing-signature':bad?'0'.repeat(64):createHmac('sha256',secret).update(timestamp+'.').update(body).digest('hex')});};
  const trial={mode:'sandbox',id:'first',accountId:'customer',revision:1,kind:'SUBSCRIPTION',active:true,paidUntil:0,phase:'TRIALING',trialStartedAt:start,trialEndsAt:end,autoRenew:true};
  assert.equal((await call('v1/activate',{installationId:installation})).status,403);
  assert.equal((await event(trial,true)).status,400);assert.equal((await event({...trial,mode:'live'})).status,400);
  assert.equal((await event({...trial,trialEndsAt:end+1})).status,400);
  assert.equal((await event({...trial,trialStartedAt:start+1,trialEndsAt:end+1})).status,400);
  assert.deepEqual(await (await event(trial)).json(),{status:'applied'});
  assert.deepEqual(await (await event(trial)).json(),{status:'unchanged'});
  let member=await (await call('v1/membership',{})).json();assert.equal(member.status,'TRIALING');assert.equal(member.paidUntil,0);assert.equal(member.trialEndsAt,end);assert.equal(member.autoRenew,true);
  assert.equal((await call('v1/checkout',{plan:'LIFETIME'})).status,409);
  let license=await (await call('v1/activate',{installationId:installation})).json();assert.equal(Number(license.payload.split(':')[6]),end);
  const canceled={...trial,id:'cancel',revision:2,autoRenew:false};
  assert.deepEqual(await (await event(canceled)).json(),{status:'applied'});
  member=await (await call('v1/membership',{})).json();assert.equal(member.status,'TRIAL_CANCELED');assert.equal(member.active,true);assert.equal(member.autoRenew,false);
  assert.equal(businessReport(path,{now}).memberships.expiredSubscriptions,0);assert.equal(businessReport(path,{now}).trials.canceledActiveTrials,1);
  assert.equal((await event({...trial,id:'reset',revision:3,trialStartedAt:start+60,trialEndsAt:end+60})).status,400);
  now=end-1;assert.equal((await call('v1/activate',{installationId:installation})).status,200);
  now=end;assert.equal((await call('v1/activate',{installationId:installation})).status,403);assert.equal((await (await call('v1/membership',{})).json()).status,'TRIAL_EXPIRED');
  const renewed={...trial,id:'paid',revision:3,phase:'PAID',autoRenew:true,paidUntil:now+2592000};
  assert.equal((await event(renewed)).status,200);member=await (await call('v1/membership',{})).json();assert.equal(member.phase,'PAID');assert.equal(member.paidUntil,renewed.paidUntil);
  assert.equal((await event({...canceled,id:'stale',revision:2})).status,400); // duplicate account revision rejected
  const paidCanceled={...renewed,id:'paid-cancel',revision:4,autoRenew:false};assert.equal((await event(paidCanceled)).status,200);
  member=await (await call('v1/membership',{})).json();assert.equal(member.status,'CANCELED');assert.equal(member.active,true);
  const reminders=openRenewalReminders(path,{clock:()=>now});try{assert.deepEqual(reminders.preview(),{30:0,7:0,1:0});}finally{reminders.close();}
  const db=new DatabaseSync(path);db.exec("UPDATE billing_state SET autoRenew=1 WHERE accountId='customer'");db.close();
  assert.equal(reconcileBilling(path).total,1);const plan=repairBilling(path);assert.equal(repairBilling(path,{apply:true,approval:plan.approval}).repaired,1);assert.equal(billing.membership('customer').status,'CANCELED');
  now=renewed.paidUntil;assert.equal(billing.membership('customer').active,false);
 }finally{await api?.close();billing?.close();accounts.close();rmSync(dir,{recursive:true,force:true});}
});

test('provider-ended trial is inactive immediately and never grants paid entitlement merely because time passed',()=>{
 const dir=mkdtempSync(join(tmpdir(),'elite-trial-ended-')),path=join(dir,'db'),accounts=openAccountStore(path);let now=1800000000;const start=now,end=start+14*86400;const b=openBillingStore(path,{clock:()=>now});
 try{
  accounts.insertAccount({id:'a',email:'a@example.test',salt:'s',digest:'d'});accounts.markVerified('a');
  const event={mode:'sandbox',id:'trial',accountId:'a',revision:1,kind:'SUBSCRIPTION',paidUntil:0,active:true,phase:'TRIALING',trialStartedAt:start,trialEndsAt:end,autoRenew:true};
  b.record(event);assert.ok(b.lookup('a','d'));now+=60;
  b.record({...event,id:'ended',revision:2,phase:'TRIAL_ENDED',active:false,autoRenew:false});
  assert.equal(b.membership('a').status,'TRIAL_ENDED');assert.equal(b.lookup('a','d'),null);
  assert.throws(()=>b.record({mode:'sandbox',id:'legacy',accountId:'a',revision:3,kind:'SUBSCRIPTION',paidUntil:end+100,active:true}),/Explicit provider membership phase/);
  now=end+1;assert.equal(b.membership('a').status,'TRIAL_EXPIRED');assert.equal(b.lookup('a','d'),null);
 }finally{b.close();accounts.close();rmSync(dir,{recursive:true,force:true});}
});
