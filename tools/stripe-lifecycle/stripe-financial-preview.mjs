// Read-only mock evidence for the narrow fixed-price USD card test checkout product.
// No entitlement mutation, no live provider, no inference from event payload/period alone.
import {STRIPE_API_VERSION} from './stripe-sandbox.mjs';
import {stripeEventIdentity} from './stripe-webhook.mjs';
const API='https://api.stripe.com',fail=()=>{throw Error('Stripe financial graph unavailable or inconsistent');};
const id=(v,p)=>typeof v==='string'&&v.startsWith(p)&&v.length>p.length&&/^[A-Za-z0-9_]{1,200}$/.test(v);
const integer=v=>Number.isSafeInteger(v)&&v>=0;
const blank=v=>Array.isArray(v)&&v.length===0;
function exact(o,type,identifier,{refund=false}={}){
 // Refund objects in the pinned API do not expose livemode by default; they are linked
 // back to a test-only PaymentIntent and Charge. Reject explicit non-test flag.
 if(!o||o.object!==type||o.id!==identifier||o.deleted===true||(refund?o.livemode!==undefined&&o.livemode!==false:o.livemode!==false))fail();return o;
}
function list(value,path,limit){
 if(!value||value.object!=='list'||value.url!==path||value.has_more!==false||!Array.isArray(value.data)||value.data.length>limit)fail();return value.data;
}
function priceMatches(price,b){
 exact(price,'price',b.priceId);
 if(price.currency!=='usd'||price.unit_amount!==b.amountMinor||price.billing_scheme!=='per_unit'||price.custom_unit_amount!==null||price.transform_quantity!==null||price.tiers_mode!==null)fail();
 if(b.plan==='LIFETIME'){if(price.type!=='one_time'||price.recurring!==null)fail();}
 else if(price.type!=='recurring'||price.recurring?.interval!==b.billingPeriod||price.recurring.interval_count!==1||price.recurring.usage_type!=='licensed')fail();
}
function metadataMatches(o,b){if(o.metadata?.elite_account_id!==b.accountId||o.metadata?.elite_offer_id!==b.offerId||o.metadata?.elite_plan!==b.plan)fail();}
function fullInterval(start,end,anchor,period){
 if(!integer(start)||!integer(end)||!integer(anchor)||anchor===0||start<anchor||end<=start)return false;
 const [s,e,a]=[start,end,anchor].map(x=>new Date(x*1000));
 if([s,e,a].some(x=>!Number.isFinite(x.getTime())))return false;
 const months=(e.getUTCFullYear()-s.getUTCFullYear())*12+e.getUTCMonth()-s.getUTCMonth();
 const anchored=d=>d.getUTCDate()===Math.min(a.getUTCDate(),new Date(Date.UTC(d.getUTCFullYear(),d.getUTCMonth()+1,0)).getUTCDate())&&d.getUTCHours()===a.getUTCHours()&&d.getUTCMinutes()===a.getUTCMinutes()&&d.getUTCSeconds()===a.getUTCSeconds();
 return months===(period==='month'?1:period==='year'?12:0)&&anchored(s)&&anchored(e)&&(period!=='year'||s.getUTCMonth()===a.getUTCMonth());
}
export function createStripeFinancialPreview({mode,secret,inbox,bindingLookup,accountLookup,membershipLookup,fetcher,clock=Date.now,timeoutMs=10000,maxInvoices=24}){
 if(mode!=='mock-only'||typeof secret!=='string'||!/^(?:sk_test_|rk_test_)[A-Za-z0-9]{16,256}$/.test(secret)||![inbox?.get,bindingLookup,accountLookup,membershipLookup,fetcher].every(x=>typeof x==='function')||!Number.isInteger(maxInvoices)||maxInvoices<1||maxInvoices>100||!Number.isInteger(timeoutMs)||timeoutMs<100||timeoutMs>10000)fail();
 return async function preview(eventId,sessionId){
  try{
   if(!id(eventId,'evt_')||!id(sessionId,'cs_test_'))fail();
   const receipt=inbox.get(eventId),b=await bindingLookup(sessionId);
   if(!receipt||!b||b.mode!=='sandbox'||b.sessionId!==sessionId||!id(b.customerId,'cus_')||!id(b.priceId,'price_')||!integer(b.amountMinor)||b.amountMinor===0||b.currency!=='USD'||!['MONTHLY','YEARLY','LIFETIME'].includes(b.plan))fail();
   const localAccount=await accountLookup(b.accountId);
   if(!localAccount||localAccount.id!==b.accountId||localAccount.verified!==true||localAccount.disabled!==false)fail();
   const signal=AbortSignal.timeout(timeoutMs),seen=new Set(),adverse=[];
   async function get(path,query){
    const url=new URL(path,API);if(url.origin!==API)fail();if(query)url.search=new URLSearchParams(query).toString();
    const response=await fetcher(url.href,{method:'GET',redirect:'error',headers:{Authorization:'Bearer '+secret,'Stripe-Version':STRIPE_API_VERSION,Accept:'application/json','Cache-Control':'no-store'},signal});
    if(!response.ok||response.redirected||!/^application\/json(?:\s*;|$)/i.test(response.headers.get('content-type')??'')){await response.body?.cancel();fail();}
    const reader=response.body.getReader(),chunks=[];let total=0;
    try{for(;;){const {done,value}=await reader.read();if(done)break;total+=value.byteLength;if(total>262144)fail();chunks.push(Buffer.from(value));}}finally{await reader.cancel();reader.releaseLock();}
    const obj=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));if(!obj||typeof obj!=='object'||Array.isArray(obj)||obj.livemode===true)fail();return obj;
   }
   const event=stripeEventIdentity(await get('/v1/events/'+eventId));
   if(!event.interesting||['id','type','created','apiVersion','objectType','objectId'].some(k=>event[k]!==receipt[k]))fail();
   const session=exact(await get('/v1/checkout/sessions/'+sessionId),'checkout.session',sessionId);
   const customer=exact(await get('/v1/customers/'+b.customerId),'customer',b.customerId);
   if(customer.metadata?.elite_account_id!==b.accountId||session.customer!==b.customerId||session.client_reference_id!==b.accountId||session.currency!=='usd'||session.mode!==(b.plan==='LIFETIME'?'payment':'subscription')||session.payment_method_collection!=='always')fail();
   metadataMatches(session,b);seen.add(session.id);seen.add(customer.id);
   const consent=session.status==='complete'&&session.consent_collection?.terms_of_service==='required'&&session.consent?.terms_of_service==='accepted';
   const lp='/v1/checkout/sessions/'+sessionId+'/line_items';
   const line=list(await get(lp,{limit:'2'}),lp,2);
   if(line.length!==1||line[0].object!=='item'||line[0].quantity!==1)fail();
   priceMatches(line[0].price,b);
   const observedAtMs=clock();if(!Number.isSafeInteger(observedAtMs)||observedAtMs<=0)fail();const now=Math.floor(observedAtMs/1000);
   const payments=new Set();
   async function paymentGraph(paymentId,{lifetime=false}={}){
    if(!id(paymentId,'pi_')||payments.has(paymentId))fail();payments.add(paymentId);seen.add(paymentId);
    const p=exact(await get('/v1/payment_intents/'+paymentId),'payment_intent',paymentId);
    if(p.customer!==b.customerId||p.currency!=='usd'||p.amount!==b.amountMinor||!integer(p.amount_received)||p.amount_received>b.amountMinor)fail();
    if(lifetime)metadataMatches(p,b);
    if(p.status!=='succeeded'){
     if(!['requires_payment_method','requires_action','requires_confirmation','processing','requires_capture','canceled'].includes(p.status)||p.amount_received!==0)fail();
     // A failed/processing attempt is not a paid interval. Current charge, if any, must not claim capture.
     if(p.latest_charge!==null){
      if(!id(p.latest_charge,'ch_'))fail();const c=exact(await get('/v1/charges/'+p.latest_charge),'charge',p.latest_charge);seen.add(c.id);
      if(c.customer!==b.customerId||c.payment_intent!==p.id||c.currency!=='usd'||c.amount!==b.amountMinor||c.amount_captured!==0||c.paid!==false||c.captured!==false)fail();
     }
     return 'UNPAID';
    }
    if(p.amount_received!==b.amountMinor||p.amount_capturable!==0||!id(p.latest_charge,'ch_'))fail();
    const c=exact(await get('/v1/charges/'+p.latest_charge),'charge',p.latest_charge);seen.add(c.id);
    if(c.payment_intent!==p.id||c.customer!==b.customerId||c.currency!=='usd'||c.amount!==b.amountMinor||c.amount_captured!==b.amountMinor||c.status!=='succeeded'||c.paid!==true||c.captured!==true||!integer(c.amount_refunded)||c.amount_refunded>b.amountMinor||typeof c.refunded!=='boolean'||typeof c.disputed!=='boolean'||c.failure_code!==null||c.payment_method_details?.type!=='card')fail();
    const [refunds,disputes]=await Promise.all([
     get('/v1/refunds',{charge:c.id,limit:'100'}).then(x=>list(x,'/v1/refunds',100)),
     get('/v1/disputes',{charge:c.id,limit:'100'}).then(x=>list(x,'/v1/disputes',100))]);
    let refunded=0,pending=false;
    for(const stub of refunds){
     if(!id(stub.id,'re_')||seen.has(stub.id))fail();seen.add(stub.id);
     const r=exact(await get('/v1/refunds/'+stub.id),'refund',stub.id,{refund:true});
     if(r.charge!==c.id||r.payment_intent!==p.id||r.currency!=='usd'||(r.customer!=null&&r.customer!==b.customerId)||!integer(r.amount)||r.amount===0||r.amount>b.amountMinor||!['succeeded','pending','requires_action','failed','canceled'].includes(r.status))fail();
     if(r.status==='succeeded')refunded+=r.amount;else if(['pending','requires_action'].includes(r.status))pending=true;
    }
    // Stripe amount_refunded may include an in-progress refund; do not classify it as settled.
    if(refunded>b.amountMinor||(!pending&&refunded!==c.amount_refunded)||(!pending&&c.refunded!==(refunded===b.amountMinor)))fail();
    for(const stub of disputes){
     if(!id(stub.id,'du_')||seen.has(stub.id))fail();seen.add(stub.id);
     const d=exact(await get('/v1/disputes/'+stub.id),'dispute',stub.id);
     if(d.charge!==c.id||(d.payment_intent!=null&&d.payment_intent!==p.id)||d.currency!=='usd'||!integer(d.amount)||d.amount===0||d.amount>b.amountMinor||typeof d.status!=='string')fail();
     // Even a closed/won dispute is operator review; do not automatically reinstate.
     adverse.push(d.status==='lost'?'MOCK_DISPUTE_LOST_REVOKE_REVIEW':'MOCK_DISPUTE_HOLD_REVIEW');
    }
    if(c.disputed&&!disputes.length)fail();
    if(refunded===b.amountMinor)adverse.push('MOCK_FULL_REFUND_REVOKE_REVIEW');
    else if(refunded>0)adverse.push('MOCK_PARTIAL_REFUND_HOLD_REVIEW');
    if(pending)adverse.push('MOCK_PENDING_REFUND_HOLD_REVIEW');
    return 'PAID';
   }
   let decision='REVIEW_REQUIRED',coveredStart=null,coveredEnd=null,providerStatus=session.status,trialStart=null,trialEnd=null,providerCancelAtPeriodEnd=null;
   if(b.plan==='LIFETIME'){
    if(session.subscription!==null||session.amount_total!==b.amountMinor)fail();
    if(id(session.payment_intent,'pi_')){
     const state=await paymentGraph(session.payment_intent,{lifetime:true});
     if(state==='PAID'&&consent&&session.payment_status==='paid')decision='MOCK_LIFETIME_PAID';
     else decision='MOCK_PAYMENT_FAILED_REVIEW';
    }
   }else{
    if(!id(session.subscription,'sub_')||session.amount_total!==0||!['no_payment_required','paid'].includes(session.payment_status))fail();
    const sub=exact(await get('/v1/subscriptions/'+session.subscription),'subscription',session.subscription);seen.add(sub.id);
    metadataMatches(sub,b);
    if(sub.customer!==b.customerId||sub.currency!=='usd'||sub.collection_method!=='charge_automatically'||!sub.items||sub.items.has_more!==false||!Array.isArray(sub.items.data)||sub.items.data.length!==1||sub.items.data[0].quantity!==1||!id(sub.items.data[0].id,'si_')||typeof sub.cancel_at_period_end!=='boolean'||!['trialing','active','canceled','incomplete','incomplete_expired','past_due','unpaid','paused'].includes(sub.status))fail();
    priceMatches(sub.items.data[0].price,b);providerStatus=sub.status;providerCancelAtPeriodEnd=sub.cancel_at_period_end;
    if(!integer(sub.trial_start)||!integer(sub.trial_end)||sub.trial_start===0||sub.trial_end-sub.trial_start!==14*86400||sub.trial_start>now||sub.billing_cycle_anchor!==sub.trial_end)fail();
    trialStart=sub.trial_start;trialEnd=sub.trial_end;
    const invoices=list(await get('/v1/invoices',{customer:b.customerId,subscription:sub.id,limit:String(maxInvoices)}),'/v1/invoices',maxInvoices);
    let paidPeriods=[],paymentFailed=false,zeroTrialPaid=false;
    for(const stub of invoices){
     if(!id(stub.id,'in_')||seen.has(stub.id))fail();seen.add(stub.id);
     const invoice=exact(await get('/v1/invoices/'+stub.id),'invoice',stub.id);
     if(invoice.customer!==b.customerId||invoice.currency!=='usd'||invoice.parent?.type!=='subscription_details'||invoice.parent.subscription_details?.subscription!==sub.id||invoice.collection_method!=='charge_automatically'||!['draft','open','paid','void','uncollectible'].includes(invoice.status))fail();
     const path='/v1/invoices/'+invoice.id+'/lines';
     const lines=list(await get(path,{limit:'2'}),path,2);
     if(lines.length!==1)fail();const l=lines[0];
     if(l.object!=='line_item'||l.livemode!==false||l.currency!=='usd'||l.quantity!==1||l.parent?.type!=='subscription_item_details'||l.parent.subscription_item_details?.subscription!==sub.id||l.parent.subscription_item_details?.subscription_item!==sub.items.data[0].id||l.parent.subscription_item_details?.proration!==false||l.pricing?.type!=='price_details'||l.pricing.price_details?.price!==b.priceId)fail();
     const start=l.period?.start,end=l.period?.end;
     const zeroTrial=invoice.total===0&&l.amount===0&&start===trialStart&&end===trialEnd;
     if(!zeroTrial){
      if(l.amount!==b.amountMinor||!fullInterval(start,end,trialEnd,b.billingPeriod)||invoice.total!==b.amountMinor||invoice.subtotal!==b.amountMinor||invoice.amount_due!==b.amountMinor||invoice.amount_shipping!==0||invoice.amount_overpaid!==0||invoice.post_payment_credit_notes_amount!==0||invoice.pre_payment_credit_notes_amount!==0||!blank(invoice.discounts)||!blank(invoice.total_discount_amounts)||!blank(invoice.total_taxes)||!blank(l.discount_amounts)||!blank(l.taxes)||!['subscription_cycle','subscription_create'].includes(invoice.billing_reason))fail();
     }
     const invoicePayments=list(await get('/v1/invoice_payments',{invoice:invoice.id,limit:'2'}),'/v1/invoice_payments',2);
     if(zeroTrial){if(invoice.amount_paid!==0||invoice.amount_due!==0||invoicePayments.length!==0)fail();if(invoice.status==='paid'&&invoice.amount_remaining===0)zeroTrialPaid=true;continue;}
     // Only a single exact Stripe PaymentIntent invoice allocation, never external/multi/partial funding.
     if(invoicePayments.length!==1){if(invoice.status==='paid'||invoicePayments.length>1)fail();paymentFailed=true;continue;}
     const allocation=invoicePayments[0];
     if(!id(allocation.id,'inpay_')||allocation.object!=='invoice_payment'||allocation.livemode!==false||allocation.invoice!==invoice.id||allocation.currency!=='usd'||allocation.amount_requested!==b.amountMinor||allocation.payment?.type!=='payment_intent'||!id(allocation.payment.payment_intent,'pi_'))fail();
     const state=await paymentGraph(allocation.payment.payment_intent);
     if(invoice.status==='paid'){
      if(invoice.amount_paid!==b.amountMinor||invoice.amount_remaining!==0||allocation.status!=='paid'||allocation.amount_paid!==b.amountMinor||state!=='PAID'||!integer(invoice.status_transitions?.paid_at)||invoice.status_transitions.paid_at===0||invoice.status_transitions.paid_at>now||!integer(allocation.status_transitions?.paid_at)||allocation.status_transitions.paid_at===0||allocation.status_transitions.paid_at>now)fail();
      paidPeriods.push({start,end});
     }else{
      if(state==='PAID'||allocation.status==='paid'||allocation.amount_paid!=null&&allocation.amount_paid!==0||invoice.amount_paid!==0)fail();
      paymentFailed=true;
     }
    }
    // Stripe marks a completed free-trial Checkout Session paid when its zero-dollar invoice is processed.
    // Verify that exact zero invoice before accepting that status; it never constitutes a paid interval.
    if(session.payment_status==='paid'&&!zeroTrialPaid)fail();
    paidPeriods.sort((a,b)=>a.start-b.start);
    if(paidPeriods.some((v,i)=>i>0&&paidPeriods[i-1].end>v.start))fail();
    const covered=paidPeriods.find(p=>p.start<=now&&now<p.end);
    if(covered&&consent&&['active','past_due'].includes(sub.status)){
     coveredStart=covered.start;coveredEnd=covered.end;decision=sub.cancel_at_period_end?'MOCK_PAID_CANCELED':'MOCK_PAID_SUBSCRIPTION';
     if(sub.cancel_at!=null){if(!integer(sub.cancel_at)||sub.cancel_at<=now){decision='MOCK_CANCELED_REVOKE_REVIEW';coveredStart=null;coveredEnd=null;}else coveredEnd=Math.min(coveredEnd,sub.cancel_at);}
    }else if(sub.status==='canceled')decision='MOCK_CANCELED_REVOKE_REVIEW';
    else if(sub.status==='trialing'&&consent&&now<trialEnd)decision=sub.cancel_at_period_end?'MOCK_TRIAL_CANCELED':'MOCK_TRIALING';
    else if(paymentFailed||['past_due','unpaid','incomplete','incomplete_expired','paused'].includes(sub.status))decision='MOCK_PAYMENT_FAILED_REVIEW';
    else if(now>=trialEnd)decision='MOCK_EXPIRED_REVIEW';
   }
   // Every signed event must be demonstrably related to this specific issued session graph.
   // Never route a refund, charge or invoice by customer alone.
   if(!seen.has(event.objectId))fail();
   const priority=['MOCK_DISPUTE_LOST_REVOKE_REVIEW','MOCK_FULL_REFUND_REVOKE_REVIEW','MOCK_DISPUTE_HOLD_REVIEW','MOCK_PARTIAL_REFUND_HOLD_REVIEW','MOCK_PENDING_REFUND_HOLD_REVIEW'];
   const hold=priority.find(d=>adverse.includes(d));
   if(hold){decision=hold;coveredStart=null;coveredEnd=null;}
   const local=await membershipLookup(b.accountId);if(!local||typeof local.active!=='boolean'||typeof local.status!=='string')fail();
   const endedAt=clock();if(!Number.isSafeInteger(endedAt)||endedAt<observedAtMs)fail();
   if(coveredEnd!==null&&coveredEnd<=Math.floor(endedAt/1000)){decision='MOCK_EXPIRED_REVIEW';coveredStart=null;coveredEnd=null;}
   return Object.freeze({eventId,sessionId,accountId:b.accountId,customerId:b.customerId,offerId:b.offerId,priceId:b.priceId,plan:b.plan,
    objectType:event.objectType,objectId:event.objectId,bindingConfirmed:true,consentConfirmed:consent,observedAtMs:endedAt,
    providerStatus,providerCancelAtPeriodEnd,trialStart,trialEnd,trialWindowVerified:trialStart!==null,coveredStart,coveredEnd,
    financialGraphConfirmed:true,financialDecision:decision,localStatus:local.status,state:'REVIEW_REQUIRED',grantsEnabled:false});
  }catch{fail();}
 };
}
