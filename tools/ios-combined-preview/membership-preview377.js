/* Private, offline iPhone membership readiness preview. No account, checkout,
   payment transport, StoreKit, bridge messages, storage, or entitlement grants. */
(function () {
  'use strict';
  const PLANS = Object.freeze(['MONTHLY','YEARLY','LIFETIME']);
  const PERIOD = Object.freeze({MONTHLY:'month',YEARLY:'year',LIFETIME:'once'});
  const DAY = 86400;
  const TRIAL = 14 * DAY;
  const MAX_DATE = 253402300799;
  const recurring = plan => plan === 'MONTHLY' || plan === 'YEARLY';
  const validTime = n => Number.isSafeInteger(n) && n > 0 && n <= MAX_DATE;

  function planText(plan) {
    if (!PLANS.includes(plan)) throw Error('Unknown plan');
    if (recurring(plan)) return 'Eligible new customers: 14 days of full-feature trial access. A payment method and explicit consent would be required at signup. After the trial, billing repeats every ' + PERIOD[plan] + ' unless canceled by the billing platform’s deadline. If billed through the App Store, cancel at least 24 hours before the trial ends to avoid renewal. Exact eligibility, price and dates must be confirmed by the approved purchase platform.';
    return 'Lifetime is a separate one-time purchase with no trial or automatic renewal. Exact price and purchase terms must be approved.';
  }
  // Contract parity with the frozen sandbox catalog. This validates local test
  // objects only; the native preview never receives remote offers or submits them.
  function validateOffer(o) {
    if (!o || typeof o !== 'object' || !PLANS.includes(o.plan) ||
        typeof o.offerId !== 'string' || !/^[a-f0-9]{64}$/.test(o.offerId) ||
        !Number.isSafeInteger(o.amountMinor) || o.amountMinor <= 0 || o.amountMinor > 100000000 ||
        o.currency !== 'USD' || o.billingPeriod !== PERIOD[o.plan] ||
        o.trialDays !== (recurring(o.plan) ? 14 : 0) ||
        o.autoRenew !== recurring(o.plan) ||
        o.trialEligibility !== (recurring(o.plan) ? 'provider_verified_new_customer_only' : 'not_applicable')) {
      throw Error('Invalid sandbox quote');
    }
    return Object.freeze({plan:o.plan,offerId:o.offerId,amountMinor:o.amountMinor,currency:o.currency,
      billingPeriod:o.billingPeriod,trialDays:o.trialDays,autoRenew:o.autoRenew,trialEligibility:o.trialEligibility});
  }
  function validateCatalog(c) {
    if (!c || c.mode !== 'sandbox' || !Array.isArray(c.offers) || c.offers.length !== 3)
      throw Error('Sandbox catalog required');
    const offers=c.offers.map(validateOffer);
    if (new Set(offers.map(x=>x.plan)).size!==3 || new Set(offers.map(x=>x.offerId)).size!==3) throw Error('Duplicate quote');
    return Object.freeze(offers);
  }
  function readiness(c, plan, currentOfferId, accepted) {
    try {
      const quote=validateCatalog(c).find(x=>x.plan===plan);
      if (!quote || quote.offerId!==currentOfferId || accepted!==true)
        return Object.freeze({testTermsValid:false,checkoutEnabled:false,grantAccess:false});
      return Object.freeze({testTermsValid:true,checkoutEnabled:false,grantAccess:false});
    } catch (_) { return Object.freeze({testTermsValid:false,checkoutEnabled:false,grantAccess:false}); }
  }
  function utc(n) {
    return validTime(n) ? new Date(n*1000).toISOString().slice(0,16).replace('T',' ')+' UTC' : '';
  }
  // Display a mock provider-authoritative snapshot only. No Date.now(),
  // time-derived activation/expiry, or membership entitlement logic.
  function describe(snapshot) {
    const unknown=Object.freeze({status:'UNAVAILABLE',summary:'No verified membership status in this preview.',trial:'',paid:'',grantsEnabled:false});
    if(!snapshot || typeof snapshot!=='object' || typeof snapshot.active!=='boolean')return unknown;
    const s=snapshot.status;
    const activeStatuses=['TRIALING','TRIAL_CANCELED','ACTIVE','EXPIRING','CANCELED','LIFETIME'];
    const inactiveStatuses=['NONE','INACTIVE','TRIAL_ENDED','TRIAL_EXPIRED','EXPIRED','UNAVAILABLE'];
    if ((!activeStatuses.includes(s)&&!inactiveStatuses.includes(s))||snapshot.active!==activeStatuses.includes(s))return unknown;
    const trial=['TRIALING','TRIAL_CANCELED','TRIAL_ENDED','TRIAL_EXPIRED'].includes(s);
    let trialDate='',paidDate='';
    if(trial) {
      if(snapshot.kind!=='SUBSCRIPTION'||snapshot.paidUntil!==0||!validTime(snapshot.trialStartedAt)||!validTime(snapshot.trialEndsAt)||snapshot.trialEndsAt-snapshot.trialStartedAt!==TRIAL||typeof snapshot.autoRenew!=='boolean')return unknown;
      if(s==='TRIALING'&&(snapshot.phase!=='TRIALING'||!snapshot.autoRenew))return unknown;
      if(s==='TRIAL_CANCELED'&&(snapshot.phase!=='TRIALING'||snapshot.autoRenew))return unknown;
      if(s==='TRIAL_ENDED'&&(snapshot.phase!=='TRIAL_ENDED'||snapshot.autoRenew))return unknown;
      if(s==='TRIAL_EXPIRED'&&!['TRIALING','TRIAL_ENDED'].includes(snapshot.phase))return unknown;
      trialDate='Reported trial end: '+utc(snapshot.trialEndsAt);
    } else if (['ACTIVE','EXPIRING','CANCELED','EXPIRED'].includes(s)) {
      if(snapshot.kind!=='SUBSCRIPTION'||!validTime(snapshot.paidUntil)||!['PAID',undefined].includes(snapshot.phase))return unknown;
      if(s==='CANCELED'&&(snapshot.phase!=='PAID'||snapshot.autoRenew!==false))return unknown;
      paidDate='Reported paid-through date: '+utc(snapshot.paidUntil);
    } else if (s==='LIFETIME'&&(snapshot.kind!=='LIFETIME'||snapshot.paidUntil!==0))return unknown;
    else if(s==='NONE'&&(snapshot.kind!=='NONE'||snapshot.paidUntil!==0))return unknown;
    const words={
      NONE:'No membership recorded.',
      INACTIVE:'Provider reports membership inactive or revoked.',
      TRIALING:'Provider reports an active trial with automatic renewal enabled.',
      TRIAL_CANCELED:'Provider reports renewal canceled. Trial access remains through the reported trial end.',
      TRIAL_ENDED:'Provider reports the trial ended early.',
      TRIAL_EXPIRED:'Trial expired. Paid renewal has not been confirmed.',
      ACTIVE:'Subscription active. The paid-through date is not a guarantee of renewal.',
      EXPIRING:'Subscription is approaching expiration; check provider renewal.',
      CANCELED:'Automatic renewal canceled. Access remains through the reported paid-through date.',
      EXPIRED:'Subscription expired; renewal not confirmed.',
      LIFETIME:'Lifetime membership. No subscription expiration.',
      UNAVAILABLE:'Membership status unavailable; check again when connected.'
    };
    return Object.freeze({status:s,summary:words[s],trial:trialDate,paid:paidDate,grantsEnabled:false});
  }
  // Deliberately fictional dates, not derived from the current device clock.
  const START=1893456000, END=START+TRIAL, PAID=1896134400;
  const trial=(status,active,autoRenew,phase='TRIALING')=>Object.freeze({kind:'SUBSCRIPTION',status,active,phase,paidUntil:0,trialStartedAt:START,trialEndsAt:END,autoRenew});
  const paid=(status,active,autoRenew)=>Object.freeze({kind:'SUBSCRIPTION',status,active,phase:'PAID',paidUntil:PAID,autoRenew});
  const fixtures=Object.freeze({
    none:Object.freeze({kind:'NONE',status:'NONE',active:false,paidUntil:0}),
    trial:trial('TRIALING',true,true), canceledTrial:trial('TRIAL_CANCELED',true,false),
    endedTrial:trial('TRIAL_ENDED',false,false,'TRIAL_ENDED'), expiredTrial:trial('TRIAL_EXPIRED',false,false),
    paid:paid('ACTIVE',true,true), expiring:paid('EXPIRING',true,true), canceledPaid:paid('CANCELED',true,false),
    expiredPaid:paid('EXPIRED',false,false), lifetime:Object.freeze({kind:'LIFETIME',status:'LIFETIME',active:true,paidUntil:0}),
    inactive:Object.freeze({kind:'SUBSCRIPTION',status:'INACTIVE',active:false,paidUntil:0}),
    unavailable:Object.freeze({kind:'NONE',status:'UNAVAILABLE',active:false,paidUntil:0})
  });
  function mount(doc,loc,bridge) {
    const root=doc.getElementById('membershipPreview377');
    // Only bundled private WKWebView file UI. No browser/PWA exposure or query/storage opt-in.
    if (!root || !loc || loc.protocol!=='file:' || !bridge || !bridge.messageHandlers || !bridge.messageHandlers.eliteNativePlay) return false;
    const el=id=>root.querySelector('#'+id);
    const plan=el('membershipPlan377'),terms=el('membershipTerms377'),ack=el('membershipAck377'),notice=el('membershipReadiness377');
    const scenario=el('membershipScenario377'),status=el('membershipStatus377');
    if(!plan||!terms||!ack||!notice||!scenario||!status)return false;
    function renderPlan() {
      ack.checked=false;
      terms.textContent=planText(plan.value);
      notice.textContent='Checkout unavailable: no approved prices or Apple purchase configuration. This is not consent to a charge.';
    }
    function renderStatus(){
      const d=describe(fixtures[scenario.value]);
      status.textContent=['SIMULATED '+d.status,d.summary,d.trial,d.paid,'No membership access granted.'].filter(Boolean).join('\n');
    }
    plan.value='MONTHLY';scenario.value='none';
    plan.addEventListener('change',renderPlan);scenario.addEventListener('change',renderStatus);
    ack.addEventListener('change',()=>{notice.textContent=ack.checked?'Demo acknowledgement only. Checkout remains unavailable; no payment, actual consent or account change.':'Checkout unavailable: no approved prices or Apple purchase configuration. This is not consent to a charge.';});
    // Clear simulated consent whenever the panel closes or a different plan is chosen.
    root.addEventListener('toggle',()=>{if(!root.open)renderPlan();});
    renderPlan();renderStatus();root.hidden=false;return true;
  }
  const api=Object.freeze({planText,validateOffer,validateCatalog,readiness,describe,fixtures,mount});
  if (typeof module!=='undefined' && module.exports) module.exports=api;
  else mount(document,location,typeof window==='object'?window.webkit:null);
})();
