const assert=require('node:assert/strict');
const {test}=require('node:test');
const fs=require('node:fs');
const path=require('node:path');
const {JSDOM}=require('jsdom');
const web=path.resolve(__dirname,'../FreeViewElite/Web');
const p=require(path.join(web,'membership-preview377.js'));
const plan=(name,id)=>({plan:name,offerId:id.repeat(64),amountMinor:123,currency:'USD',billingPeriod:{MONTHLY:'month',YEARLY:'year',LIFETIME:'once'}[name],trialDays:name==='LIFETIME'?0:14,autoRenew:name!=='LIFETIME',trialEligibility:name==='LIFETIME'?'not_applicable':'provider_verified_new_customer_only'});
const catalog={mode:'sandbox',offers:[plan('MONTHLY','a'),plan('YEARLY','b'),plan('LIFETIME','c')]};
test('strict current sandbox quote and affirmative consent; never checkout/grant',()=>{
 assert.equal(p.validateCatalog(catalog).length,3);
 assert.equal(p.validateOffer(catalog.offers[0]).amountMinor,123);
 assert.match(p.planText('MONTHLY'),/14 days/);assert.match(p.planText('YEARLY'),/every year/);
 assert.match(p.planText('LIFETIME'),/no trial or automatic renewal/);
 for(const name of ['MONTHLY','YEARLY']){assert.match(p.planText(name),/If billed through the App Store, cancel at least 24 hours before the trial ends/);assert.match(p.planText(name),/Exact eligibility, price and dates/);}
 assert.doesNotMatch(p.planText('LIFETIME'),/24 hours|App Store/);
 assert.deepEqual(p.readiness(catalog,'MONTHLY','a'.repeat(64),true),{testTermsValid:true,checkoutEnabled:false,grantAccess:false});
 for(const [c,n,i,a] of [[catalog,'MONTHLY','b'.repeat(64),true],[catalog,'MONTHLY','a'.repeat(64),false],[catalog,'MONTHLY','a'.repeat(64),'true'],[{...catalog,mode:'live'},'MONTHLY','a'.repeat(64),true],[null,'MONTHLY','a'.repeat(64),true],[catalog,'FREE','a'.repeat(64),true]]) {
  assert.deepEqual(p.readiness(c,n,i,a),{testTermsValid:false,checkoutEnabled:false,grantAccess:false});
 }
 for(const patch of [{currency:'EUR'},{amountMinor:1.2},{amountMinor:0},{amountMinor:100000001},{trialDays:7},{autoRenew:false},{offerId:'bogus'},{billingPeriod:'year'},{trialEligibility:'anyone'},{plan:'FREE'}])assert.throws(()=>p.validateOffer({...catalog.offers[0],...patch}));
 assert.throws(()=>p.validateCatalog({...catalog,offers:[catalog.offers[0],catalog.offers[0],catalog.offers[2]]}));
 assert.throws(()=>p.validateCatalog({...catalog,offers:[catalog.offers[0],{...catalog.offers[1],offerId:catalog.offers[0].offerId},catalog.offers[2]]}));
 assert.throws(()=>p.validateOffer({...catalog.offers[2],trialDays:14,autoRenew:true}));
});
test('provider fixture status distinguishes trial end, paid through and revocation; never uses present clock',()=>{
 for(const n of Object.keys(p.fixtures)) assert.equal(p.describe(p.fixtures[n]).grantsEnabled,false,n);
 assert.equal(p.describe(p.fixtures.trial).status,'TRIALING');
 assert.match(p.describe(p.fixtures.trial).trial,/2030-01-15/);assert.equal(p.describe(p.fixtures.trial).paid,'');
 assert.match(p.describe(p.fixtures.canceledTrial).summary,/renewal canceled/i);
 assert.equal(p.describe(p.fixtures.expiredTrial).status,'TRIAL_EXPIRED');
 assert.match(p.describe(p.fixtures.endedTrial).summary,/ended early/);
 assert.match(p.describe(p.fixtures.canceledPaid).paid,/2030-/);assert.equal(p.describe(p.fixtures.canceledPaid).trial,'');
 assert.equal(p.describe(p.fixtures.lifetime).paid,'');
 for(const patch of [{active:false},{trialEndsAt:p.fixtures.trial.trialEndsAt-1},{paidUntil:1},{autoRenew:false},{phase:'PAID'},{kind:'LIFETIME'},{trialStartedAt:'1893456000'}])assert.equal(p.describe({...p.fixtures.trial,...patch}).status,'UNAVAILABLE');
 assert.equal(p.describe({...p.fixtures.canceledTrial,autoRenew:true}).status,'UNAVAILABLE');
 assert.equal(p.describe({...p.fixtures.expiredTrial,active:true}).status,'UNAVAILABLE');
 assert.equal(p.describe({...p.fixtures.paid,paidUntil:-1}).status,'UNAVAILABLE');
 assert.equal(p.describe({...p.fixtures.lifetime,paidUntil:123}).status,'UNAVAILABLE');
 assert.equal(p.describe(null).status,'UNAVAILABLE');
});
function make(url,bridge){
 const dom=new JSDOM(fs.readFileSync(path.join(web,'index.html'),'utf8'),{url,runScripts:'outside-only'});
 const w=dom.window;
 let network=0,bridgeCalls=0;
 w.fetch=()=>{network++;throw Error('network prohibited');};
 w.XMLHttpRequest=function(){network++;throw Error('network prohibited');};
 if(bridge)w.webkit={messageHandlers:{eliteNativePlay:{postMessage(){bridgeCalls++;throw Error('bridge prohibited');}}}};
 // Actual source script runs, not test-only API injection.
 w.eval(fs.readFileSync(path.join(web,'membership-preview377.js'),'utf8'));
 return {dom,w,network:()=>network,bridgeCalls:()=>bridgeCalls};
}
test('actual local WebView DOM mount, demo plan acknowledgement resets and never triggers transport',()=>{
 const {dom,w,network,bridgeCalls}=make('file:///private/FreeViewElite/Web/index.html',true);const d=w.document;const q=id=>d.getElementById(id);
 const change=x=>x.dispatchEvent(new w.Event('change',{bubbles:true}));
 try{
  assert.equal(q('membershipPreview377').hidden,false);assert.equal(q('membershipAck377').checked,false);
  assert.match(q('membershipReadiness377').textContent,/no approved prices/);
  assert.match(q('membershipTerms377').textContent,/If billed through the App Store, cancel at least 24 hours before the trial ends/);
  q('membershipAck377').checked=true;change(q('membershipAck377'));assert.match(q('membershipReadiness377').textContent,/Demo acknowledgement only/);
  q('membershipPlan377').value='YEARLY';change(q('membershipPlan377'));
  assert.equal(q('membershipAck377').checked,false);assert.match(q('membershipTerms377').textContent,/every year/);
  q('membershipPlan377').value='LIFETIME';change(q('membershipPlan377'));assert.match(q('membershipTerms377').textContent,/one-time/);
  q('membershipScenario377').value='canceledTrial';change(q('membershipScenario377'));
  assert.match(q('membershipStatus377').textContent,/SIMULATED TRIAL_CANCELED/);assert.match(q('membershipStatus377').textContent,/Reported trial end/);assert.doesNotMatch(q('membershipStatus377').textContent,/paid-through/);
  q('membershipScenario377').value='canceledPaid';change(q('membershipScenario377'));assert.match(q('membershipStatus377').textContent,/Reported paid-through date/);
  assert.equal(q('membershipPreview377').querySelectorAll('form,a,button,input[type=password],input[type=email]').length,0);
  assert.equal(network(),0);assert.equal(bridgeCalls(),0);
  assert.equal(q('update233').textContent,'Check update');assert.ok(q('urlForm'));assert.ok(q('player'));
 }finally{dom.window.close();}
});
test('browser/PWA and file without native bridge never mount',()=>{
 for(const [url,bridge] of [['https://example.invalid/',true],['file:///private/index.html',false]]) {
  const {dom,w}=make(url,bridge);try{assert.equal(w.document.getElementById('membershipPreview377').hidden,true);}finally{dom.window.close();}
 }
});
