// Mock Google Play Android Publisher contract and durable review-only restore binding.
// No network, SDK credentials, routes, acknowledgement/consumption, grants or billing writes.
import {DatabaseSync} from 'node:sqlite';
import {createHash} from 'node:crypto';
import {privateBillingPath} from './private-billing-path.mjs';
const MODE='mock-only',PLAN=['MONTHLY','YEARLY','LIFETIME'];
const idPattern=/^[a-z0-9][a-z0-9._-]{0,127}$/;
const packagePattern=/^[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*){1,10}$/;
const accountPattern=/^[a-f0-9]{48}$/;
const tokenPattern=/^fixture_[A-Za-z0-9_-]{10,200}$/; // Explicitly synthetic tokens only, not actual Play tokens.
const orderPattern=/^GPA\.\d{4}-\d{4}-\d{4}-\d{5}(?:\.\.\d{1,10})?$/;
const acked='ACKNOWLEDGEMENT_STATE_ACKNOWLEDGED',ackPending='ACKNOWLEDGEMENT_STATE_PENDING';
const subscriptionStates=new Set(['SUBSCRIPTION_STATE_PENDING','SUBSCRIPTION_STATE_ACTIVE','SUBSCRIPTION_STATE_PAUSED','SUBSCRIPTION_STATE_IN_GRACE_PERIOD','SUBSCRIPTION_STATE_ON_HOLD','SUBSCRIPTION_STATE_CANCELED','SUBSCRIPTION_STATE_EXPIRED','SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED']);
const deny=()=>{throw Error('Google Play mock verification unavailable or inconsistent');};
const obj=v=>v!==null&&typeof v==='object'&&!Array.isArray(v);
const exact=(o,keys)=>obj(o)&&Object.keys(o).sort().join(',')===[...keys].sort().join(',');
const absent=v=>v===undefined||v===null;
const sha=x=>createHash('sha256').update(x).digest('hex');
const isId=x=>typeof x==='string'&&idPattern.test(x);
const epoch=x=>Number.isSafeInteger(x)&&x>0&&x<=253402300799000;
const blank=x=>obj(x)&&Object.keys(x).length===0;
const knownAck=x=>x===acked||x===ackPending;
function timestamp(x){
 // Deliberately narrow fixture profile: canonical UTC ISO timestamps, 0 or 3 fractional digits.
 // Real Play's 6/9 digit timestamp variants need a reviewed parser before production.
 if(typeof x!=='string'||!/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{3})?Z$/.test(x))deny();
 const ms=Date.parse(x);if(!epoch(ms)||!(new Date(ms).toISOString()===x||new Date(ms).toISOString().replace('.000Z','Z')===x))deny();return ms;
}
function parseCatalog(c){
 if(!exact(c,PLAN))deny();
 const map=new Map();
 for(const plan of PLAN){
  const x=c[plan];
  if(plan==='LIFETIME'){
   if(!exact(x,['productId','purchaseOptionId'])||!isId(x.productId)||!isId(x.purchaseOptionId))deny();
  }else{
   if(!exact(x,['productId','basePlanId','offerId','trialDays','billingPeriod'])||![x.productId,x.basePlanId,x.offerId].every(isId)||x.trialDays!==14||x.billingPeriod!==(plan==='MONTHLY'?'P1M':'P1Y'))deny();
  }
  map.set(plan,Object.freeze({...x}));
 }
 const month=map.get('MONTHLY'),year=map.get('YEARLY'),life=map.get('LIFETIME');
 if(month.productId!==year.productId||month.basePlanId===year.basePlanId||life.productId===month.productId)deny();
 return map;
}
function normalizeSubscription(resource,offer,obfuscated,now){
 if(!obj(resource)||resource.kind!=='androidpublisher#subscriptionPurchaseV2'||!blank(resource.testPurchase)||!subscriptionStates.has(resource.subscriptionState)||!knownAck(resource.acknowledgementState)||resource.externalAccountIdentifiers?.obfuscatedExternalAccountId!==obfuscated||typeof resource.etag!=='string'||resource.etag.length<1||resource.etag.length>256||!Array.isArray(resource.lineItems)||resource.lineItems.length!==1)deny();
 // Linked/replaced/out-of-app purchases need an independently verified token graph. Never make an unbound transfer.
 if(!absent(resource.linkedPurchaseToken)||!absent(resource.outOfAppPurchaseContext)||!absent(resource.subscribeWithGoogleInfo))deny();
 const line=resource.lineItems[0],state=resource.subscriptionState;
 if(!obj(line)||line.productId!==offer.productId||line.offerDetails?.basePlanId!==offer.basePlanId||(!absent(line.offerDetails?.offerId)&&line.offerDetails.offerId!==offer.offerId)||!obj(line.autoRenewingPlan)||typeof line.autoRenewingPlan.autoRenewEnabled!=='boolean'||!absent(line.prepaidPlan)||!absent(line.autoRenewingPlan.installmentDetails)||!absent(line.deferredItemReplacement)||!absent(line.deferredItemRemoval)||!absent(line.itemReplacement)||!absent(line.signupPromotion))deny();
 const order=absent(line.latestSuccessfulOrderId)?null:line.latestSuccessfulOrderId;
 if(order!==null&&(typeof order!=='string'||!orderPattern.test(order)))deny();
 const out={providerState:state,decision:'MOCK_REVIEW_REQUIRED',providerExpiryMs:null,trialEndMs:null,autoRenew:line.autoRenewingPlan.autoRenewEnabled,order,acknowledgementState:resource.acknowledgementState};
 if(['SUBSCRIPTION_STATE_PENDING','SUBSCRIPTION_STATE_PENDING_PURCHASE_CANCELED'].includes(state)){
  if(order!==null||!absent(resource.startTime)||!absent(line.expiryTime)||resource.acknowledgementState!==ackPending)deny();
  out.decision=state==='SUBSCRIPTION_STATE_PENDING'?'MOCK_PENDING':'MOCK_CANCELED_REVIEW';return out;
 }
 const start=timestamp(resource.startTime),expiry=timestamp(line.expiryTime);
 if(start>now||expiry<start||order===null)deny();
 const phase=line.offerPhase;
 if(!obj(phase)||Object.keys(phase).length!==1||(!blank(phase.freeTrial)&&!blank(phase.basePrice)))deny(); // Unsupported promo/proration stays unavailable.
 const trial=blank(phase.freeTrial);
 if(trial&&(line.offerDetails.offerId!==offer.offerId||expiry-start!==14*86400000))deny();
 out.providerExpiryMs=expiry;
 if(trial)out.trialEndMs=expiry;
 if(state==='SUBSCRIPTION_STATE_EXPIRED'||expiry<=now){out.decision='MOCK_EXPIRED';return out;}
 if(state==='SUBSCRIPTION_STATE_ON_HOLD'||state==='SUBSCRIPTION_STATE_PAUSED'){out.decision='MOCK_PAYMENT_HOLD_REVIEW';return out;}
 if(state==='SUBSCRIPTION_STATE_IN_GRACE_PERIOD'){out.decision='MOCK_GRACE_REVIEW';return out;}
 if(state==='SUBSCRIPTION_STATE_ACTIVE'&&!out.autoRenew||state==='SUBSCRIPTION_STATE_CANCELED'&&out.autoRenew)deny();
 if(resource.acknowledgementState!==acked){out.decision='MOCK_ACKNOWLEDGEMENT_REQUIRED_REVIEW';return out;}
 if(trial)out.decision=state==='SUBSCRIPTION_STATE_CANCELED'?'MOCK_TRIAL_CANCELED_REVIEW':'MOCK_TRIAL_REVIEW';
 else out.decision=state==='SUBSCRIPTION_STATE_CANCELED'?'MOCK_CANCELED_ACCESS_REVIEW':'MOCK_PAID_REVIEW';
 return out;
}
function normalizeLifetime(resource,offer,obfuscated,now){
 if(!obj(resource)||resource.kind!=='androidpublisher#productPurchaseV2'||resource.testPurchaseContext?.fopType!=='TEST'||resource.obfuscatedExternalAccountId!==obfuscated||!knownAck(resource.acknowledgementState)||!Array.isArray(resource.productLineItem)||resource.productLineItem.length!==1)deny();
 const item=resource.productLineItem[0],details=item?.productOfferDetails,state=resource.purchaseStateContext?.purchaseState;
 if(item?.productId!==offer.productId||details?.purchaseOptionId!==offer.purchaseOptionId||!absent(details.offerId)||!absent(details.rentOfferDetails)||!absent(details.preorderOfferDetails)||details.quantity!==1||![0,1].includes(details.refundableQuantity)||!['CONSUMPTION_STATE_YET_TO_BE_CONSUMED','CONSUMPTION_STATE_CONSUMED'].includes(details.consumptionState)||!['PENDING','PURCHASED','CANCELLED'].includes(state))deny();
 const order=absent(resource.orderId)?null:resource.orderId;
 if(order!==null&&(typeof order!=='string'||!orderPattern.test(order)))deny();
 const out={providerState:state,decision:'MOCK_REVIEW_REQUIRED',providerExpiryMs:null,trialEndMs:null,autoRenew:false,order,acknowledgementState:resource.acknowledgementState};
 if(state==='PENDING'){
  if(!absent(resource.purchaseCompletionTime)||resource.acknowledgementState!==ackPending)deny();out.decision='MOCK_PENDING';return out;
 }
 if(state==='CANCELLED'||details.refundableQuantity===0){out.decision='MOCK_REVOKED_REVIEW';return out;}
 if(timestamp(resource.purchaseCompletionTime)>now||order===null)deny();
 if(details.consumptionState!=='CONSUMPTION_STATE_YET_TO_BE_CONSUMED'){out.decision='MOCK_CONSUMED_REVIEW';return out;}
 out.decision=resource.acknowledgementState===acked?'MOCK_LIFETIME_REVIEW':'MOCK_ACKNOWLEDGEMENT_REQUIRED_REVIEW';return out;
}
// The injected verifier envelope is OUR synthetic transport boundary, not a Google API response.
// Package/token are request path bindings; Google resources do not echo them.
// adverse.complete only means the mock fixture's check is complete; real voided-list history is limited.
function normalizeEnvelope(envelope,request,offer,obfuscated,started,finished){
 if(!exact(envelope,['mode','packageName','purchaseToken','resourceType','observedAtMs','resource','adverse'])||envelope.mode!==MODE||envelope.packageName!==request.packageName||envelope.purchaseToken!==request.purchaseToken||envelope.resourceType!==request.resourceType||!epoch(envelope.observedAtMs)||envelope.observedAtMs<started||envelope.observedAtMs>finished)deny();
 const n=request.resourceType==='subscription'?normalizeSubscription(envelope.resource,offer,obfuscated,finished):normalizeLifetime(envelope.resource,offer,obfuscated,finished);
 const a=envelope.adverse;
 if(!exact(a,['packageName','purchaseToken','complete','voidedOrders'])||a.packageName!==request.packageName||a.purchaseToken!==request.purchaseToken||a.complete!==true||!Array.isArray(a.voidedOrders)||a.voidedOrders.length>100)deny();
 const seen=new Set();
 for(const order of a.voidedOrders){if(typeof order!=='string'||!orderPattern.test(order)||seen.has(order))deny();seen.add(order);}
 // Conservative review if any linked historical order is voided. Never treat a finite absence as proof against refunds.
 if(seen.size)n.decision='MOCK_REVOKED_REVIEW';
 return Object.freeze({...n,observedAtMs:envelope.observedAtMs});
}
export function openGooglePlayPurchasePreview(path,{mode,packageName,catalog,syntheticAccounts,accounts,membershipLookup,verifyMock,clock=Date.now}={}){
 if(mode!==MODE||typeof packageName!=='string'||!packagePattern.test(packageName)||typeof accounts?.authenticate!=='function'||typeof membershipLookup!=='function'||typeof verifyMock!=='function'||!obj(syntheticAccounts)||Object.keys(syntheticAccounts).length<1||Object.keys(syntheticAccounts).length>32)deny();
 const offers=parseCatalog(catalog),allowed=new Map(Object.entries(syntheticAccounts)),identifiers=new Set();
 for(const [account,obf] of allowed){if(!accountPattern.test(account)||typeof obf!=='string'||!/^fixture_[a-f0-9]{32,56}$/.test(obf)||identifiers.has(obf))deny();identifiers.add(obf);}
 const db=new DatabaseSync(privateBillingPath(path));
 try{
  db.exec('PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000;');
  const fixture=db.prepare('SELECT id,email FROM accounts WHERE id=?');
  for(const id of allowed.keys())if(!/^[^\s@]+@example\.test$/i.test(fixture.get(id)?.email??''))deny();
  db.exec(`CREATE TABLE IF NOT EXISTS google_play_mock_restore(
   tokenHash TEXT PRIMARY KEY,accountId TEXT NOT NULL REFERENCES accounts(id),packageName TEXT NOT NULL,plan TEXT NOT NULL,
   productId TEXT NOT NULL,obfuscatedHash TEXT NOT NULL,observedAtMs INTEGER NOT NULL,revision INTEGER NOT NULL,
   evidenceHash TEXT NOT NULL,decision TEXT NOT NULL,providerState TEXT NOT NULL,providerExpiryMs INTEGER,trialEndMs INTEGER,autoRenew INTEGER NOT NULL,
   orderHash TEXT UNIQUE,acknowledgementState TEXT NOT NULL);
   CREATE TABLE IF NOT EXISTS google_play_mock_order_bindings(orderHash TEXT PRIMARY KEY,tokenHash TEXT NOT NULL REFERENCES google_play_mock_restore(tokenHash));`);
  const get=db.prepare('SELECT * FROM google_play_mock_restore WHERE tokenHash=?');
  const orderOwner=db.prepare('SELECT tokenHash FROM google_play_mock_order_bindings WHERE orderHash=?');
  const bindOrder=db.prepare('INSERT OR IGNORE INTO google_play_mock_order_bindings(orderHash,tokenHash) VALUES(?,?)');
  const identity=db.prepare('SELECT a.id,a.email FROM sessions s JOIN accounts a ON a.id=s.accountId WHERE s.hash=? AND s.expires>? AND a.verified=1 AND a.disabled=0');
  function auth(token,t){if(typeof token!=='string'||!/^[a-f0-9]{64}$/.test(token))deny();const row=identity.get(sha(token),Math.floor(t/1000));if(!row||!allowed.has(row.id)||! /^[^\s@]+@example\.test$/i.test(row.email))deny();return row.id;}
  function now(){const t=clock();if(!epoch(t))deny();return t;}
  function transaction(fn){db.exec('BEGIN IMMEDIATE');try{const r=fn();db.exec('COMMIT');return r;}catch(e){db.exec('ROLLBACK');throw e;}}
  function bound(row,id,plan,offer,obfuscated){if(row&&(row.accountId!==id||row.packageName!==packageName||row.plan!==plan||row.productId!==offer.productId||row.obfuscatedHash!==sha(obfuscated)))deny();}
  async function restore({token,plan,purchaseToken,packageName:claimedPackage}={}){
   try{
    const started=now(),id=auth(token,started);
    if(await accounts.authenticate(token)!==id||claimedPackage!==packageName||!offers.has(plan)||typeof purchaseToken!=='string'||!tokenPattern.test(purchaseToken))deny();
    const offer=offers.get(plan),obfuscated=allowed.get(id),tokenHash=sha(purchaseToken);
    bound(get.get(tokenHash),id,plan,offer,obfuscated);
    const request=Object.freeze({packageName,purchaseToken,resourceType:plan==='LIFETIME'?'product':'subscription'});
    const reply=await verifyMock(request);const member=await membershipLookup(id);
    const finished=now(),n=normalizeEnvelope(reply,request,offer,obfuscated,started,finished);
    if(!member||typeof member.status!=='string'||typeof member.active!=='boolean'||await accounts.authenticate(token)!==id)deny();
    const evidence={providerState:n.providerState,decision:n.decision,providerExpiryMs:n.providerExpiryMs,trialEndMs:n.trialEndMs,autoRenew:n.autoRenew,orderHash:n.order===null?null:sha(n.order),acknowledgementState:n.acknowledgementState};
    const fingerprint=sha(JSON.stringify(evidence));
    return transaction(()=>{
     const current=now();if(current<finished||auth(token,current)!==id)deny();
     if(n.providerExpiryMs!==null&&n.providerExpiryMs>finished&&n.providerExpiryMs<=current)deny(); // Re-query on a boundary crossed before stored review.

     const prior=get.get(tokenHash);bound(prior,id,plan,offer,obfuscated);
     if(prior&&n.observedAtMs<prior.observedAtMs||prior&&n.observedAtMs===prior.observedAtMs&&fingerprint!==prior.evidenceHash)deny();
     // A token with a voided order is never reclassified positively without a separate reviewed reconciliation protocol.
     if(prior?.decision==='MOCK_REVOKED_REVIEW'&&n.decision!=='MOCK_REVOKED_REVIEW')deny();
     if(evidence.orderHash!==null){const existingOrder=orderOwner.get(evidence.orderHash);if(existingOrder&&existingOrder.tokenHash!==tokenHash)deny();}
     const same=prior?.evidenceHash===fingerprint,revision=same?prior.revision:(prior?.revision??0)+1;
     if(!Number.isSafeInteger(revision))deny();
     db.prepare(`INSERT INTO google_play_mock_restore VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
       ON CONFLICT(tokenHash) DO UPDATE SET observedAtMs=excluded.observedAtMs,revision=excluded.revision,evidenceHash=excluded.evidenceHash,decision=excluded.decision,
       providerState=excluded.providerState,providerExpiryMs=excluded.providerExpiryMs,trialEndMs=excluded.trialEndMs,autoRenew=excluded.autoRenew,orderHash=excluded.orderHash,acknowledgementState=excluded.acknowledgementState`).run(tokenHash,id,packageName,plan,offer.productId,sha(obfuscated),n.observedAtMs,revision,fingerprint,n.decision,n.providerState,n.providerExpiryMs,n.trialEndMs,Number(n.autoRenew),evidence.orderHash,n.acknowledgementState);
     if(evidence.orderHash!==null)bindOrder.run(evidence.orderHash,tokenHash);
     return Object.freeze({mode:MODE,status:same?'unchanged':'recorded',mockRevision:revision,plan,decision:n.decision,providerState:n.providerState,reportedExpiryMs:n.providerExpiryMs,reportedTrialEndMs:n.trialEndMs,autoRenew:n.autoRenew,localMembershipStatus:member.status,grantsEnabled:false,restorePerformed:false,acknowledgementPerformed:false});
    });
   }catch{deny();}
  }
  return Object.freeze({restore,close:()=>db.close()});
 }catch(e){db.close();throw e;}
}
