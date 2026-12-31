// Provider-authoritative sandbox membership metadata; no local trial grants.
// Legacy events missing all four fields continue to use their original schema.
export const PHASE_COLUMNS=['phase','trialStartedAt','trialEndsAt','autoRenew'];
const max=999999999999;
export function validateMembershipPhase(e,{stored=false}={}){
 const present=PHASE_COLUMNS.some(k=>e[k]!==undefined);
 const phase=present?e.phase:'LEGACY';
 if(phase==='LEGACY'){
  if(present&&(!stored||e.trialStartedAt!==0||e.trialEndsAt!==0||e.autoRenew!==null))throw Error('Invalid legacy phase');
  return {phase:'LEGACY',trialStartedAt:0,trialEndsAt:0,autoRenew:null};
 }
 if(!stored&&e.mode!=='sandbox')throw Error('Trial snapshots are sandbox only');
 const renew=stored?(e.autoRenew===1?true:e.autoRenew===0?false:null):e.autoRenew;
 if(typeof renew!=='boolean'||(stored&&![0,1].includes(e.autoRenew)))throw Error('Explicit renewal state required');
 if(!Number.isSafeInteger(e.trialStartedAt)||!Number.isSafeInteger(e.trialEndsAt)||e.trialStartedAt<0||e.trialEndsAt<0||e.trialEndsAt>max)throw Error('Invalid trial window');
 const hasWindow=e.trialStartedAt>0&&e.trialEndsAt-e.trialStartedAt===14*86400;
 const noWindow=e.trialStartedAt===0&&e.trialEndsAt===0;
 if(!hasWindow&&!noWindow)throw Error('Invalid 14-day trial window');
 if(phase==='TRIALING'||phase==='TRIAL_ENDED'){
  if(e.kind!=='SUBSCRIPTION'||e.paidUntil!==0||!hasWindow||(phase==='TRIALING'?e.active!==true:e.active!==false||renew))throw Error('Invalid trial status');
 }else if(phase==='PAID'){
  if(e.kind==='LIFETIME'&&(!noWindow||renew)||e.kind==='SUBSCRIPTION'&&e.active&&e.paidUntil===0)throw Error('Invalid paid status');
  if(e.active===false&&renew)throw Error('Inactive paid membership cannot renew');
 }else throw Error('Unknown membership phase');
 return {phase,trialStartedAt:e.trialStartedAt,trialEndsAt:e.trialEndsAt,autoRenew:Number(renew)};
}
export function hasMembershipPhase(db,table){
 if(!['billing_state','billing_events'].includes(table))throw Error('Invalid table');
 const cols=new Set(db.prepare(`PRAGMA table_info(${table})`).all().map(r=>r.name));
 const count=PHASE_COLUMNS.filter(k=>cols.has(k)).length;
 if(count!==0&&count!==PHASE_COLUMNS.length)throw Error('Incomplete membership schema');
 return count===PHASE_COLUMNS.length;
}
