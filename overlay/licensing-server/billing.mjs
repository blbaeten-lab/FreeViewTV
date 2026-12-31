import {PHASE_COLUMNS,hasMembershipPhase,validateMembershipPhase} from './membership-phase.mjs';
import {DatabaseSync} from 'node:sqlite';
// Internal trusted billing adapter only. Never accept these records from a customer HTTP request.
export function openBillingStore(path,{clock=()=>Math.floor(Date.now()/1000),maxDevices=null}={}){
 if(maxDevices!==null&&(!Number.isInteger(maxDevices)||maxDevices<1||maxDevices>100))throw new Error("Invalid device limit");
 const db=new DatabaseSync(path); db.exec(`PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000;
 CREATE TABLE IF NOT EXISTS billing_events(id TEXT PRIMARY KEY, accountId TEXT NOT NULL REFERENCES accounts(id), revision INTEGER NOT NULL, kind TEXT NOT NULL, paidUntil INTEGER NOT NULL, active INTEGER NOT NULL, UNIQUE(accountId,revision));
 CREATE TABLE IF NOT EXISTS billing_state(accountId TEXT PRIMARY KEY REFERENCES accounts(id), revision INTEGER NOT NULL, kind TEXT NOT NULL, paidUntil INTEGER NOT NULL, active INTEGER NOT NULL);
 CREATE TABLE IF NOT EXISTS license_devices(installationId TEXT PRIMARY KEY, accountId TEXT NOT NULL REFERENCES accounts(id), active INTEGER NOT NULL CHECK(active IN(0,1)), reservedUntil INTEGER NOT NULL);
 CREATE INDEX IF NOT EXISTS license_devices_account ON license_devices(accountId,active,reservedUntil);`);
 // Existing database rows remain LEGACY; migrations are transactional.
 db.exec('BEGIN IMMEDIATE');
 try{
  for(const table of ['billing_events','billing_state'])if(!hasMembershipPhase(db,table)){
   db.exec(`ALTER TABLE ${table} ADD COLUMN phase TEXT NOT NULL DEFAULT 'LEGACY'; ALTER TABLE ${table} ADD COLUMN trialStartedAt INTEGER NOT NULL DEFAULT 0; ALTER TABLE ${table} ADD COLUMN trialEndsAt INTEGER NOT NULL DEFAULT 0; ALTER TABLE ${table} ADD COLUMN autoRenew INTEGER;`);
  }
  db.exec('COMMIT');
 }catch(err){db.exec('ROLLBACK');db.close();throw err;}
 const event=db.prepare('SELECT * FROM billing_events WHERE id=?');
 const insert=db.prepare('INSERT INTO billing_events(id,accountId,revision,kind,paidUntil,active,phase,trialStartedAt,trialEndsAt,autoRenew) VALUES(?,?,?,?,?,?,?,?,?,?)');
 const upsert=db.prepare('INSERT INTO billing_state(accountId,revision,kind,paidUntil,active,phase,trialStartedAt,trialEndsAt,autoRenew) VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(accountId) DO UPDATE SET revision=excluded.revision,kind=excluded.kind,paidUntil=excluded.paidUntil,active=excluded.active,phase=excluded.phase,trialStartedAt=excluded.trialStartedAt,trialEndsAt=excluded.trialEndsAt,autoRenew=excluded.autoRenew WHERE excluded.revision>billing_state.revision');
 // A subscription expires at the exact paid-through boundary; lifetime has no paid-through date.
 const activeStates=['LIFETIME','ACTIVE','EXPIRING','CANCELED','TRIALING','TRIAL_CANCELED'];
 const status=(r,now)=>{
  if(!r)return 'NONE';
  if(r.phase==='TRIAL_ENDED')return Number.isSafeInteger(now)&&now>=r.trialEndsAt?'TRIAL_EXPIRED':'TRIAL_ENDED';
  if(!r.active)return 'INACTIVE';
  if(!Number.isSafeInteger(now)||now<=0||now>999999395199)return 'UNAVAILABLE';
  if(r.phase==='TRIALING'){
   if(now<r.trialStartedAt)return 'UNAVAILABLE';
   if(now>=r.trialEndsAt)return 'TRIAL_EXPIRED';
   return r.autoRenew===1?'TRIALING':'TRIAL_CANCELED';
  }
  if(r.kind==='LIFETIME')return 'LIFETIME';
  if(r.paidUntil<=now)return 'EXPIRED';
  if(r.phase==='PAID'&&r.autoRenew===0)return 'CANCELED';
  return r.paidUntil-now<=30*86400?'EXPIRING':'ACTIVE';
 };
 const lookup=db.prepare('SELECT b.* FROM billing_state b JOIN accounts a ON a.id=b.accountId WHERE b.accountId=? AND a.verified=1 AND a.disabled=0');
 const memberAt=(accountId,now)=>{const r=lookup.get(accountId),state=status(r,now);return {kind:r?.kind??'NONE',active:activeStates.includes(state),paidUntil:r?.paidUntil??0,maxDevices,status:state,...(r&&r.phase!=='LEGACY'?{phase:r.phase,trialStartedAt:r.trialStartedAt,trialEndsAt:r.trialEndsAt,autoRenew:r.autoRenew===1}: {})};};
 const currentPhase=db.prepare('SELECT * FROM billing_state WHERE accountId=?');
 const originalTrial=db.prepare("SELECT trialStartedAt,trialEndsAt FROM billing_events WHERE accountId=? AND phase IN ('TRIALING','TRIAL_ENDED') LIMIT 1");
 const deviceAt=(accountId,now)=>db.prepare('SELECT installationId,active,reservedUntil FROM license_devices WHERE accountId=? AND (active=1 OR reservedUntil>?) ORDER BY installationId').all(accountId,now).map(r=>({...r,active:r.active===1}));
 return {
  snapshot(accountId){db.exec('BEGIN');try{const now=clock(),result={membership:memberAt(accountId,now),devices:deviceAt(accountId,now)};db.exec('COMMIT');return result;}catch(e){db.exec('ROLLBACK');throw e;}},
  record(e){
   if(!e||typeof e.id!=='string'||!e.id.length||e.id.length>200||typeof e.accountId!=='string'||!e.accountId.length||!Number.isSafeInteger(e.revision)||e.revision<1||!['SUBSCRIPTION','LIFETIME'].includes(e.kind)||typeof e.active!=='boolean'||!Number.isSafeInteger(e.paidUntil)||e.paidUntil<0||e.paidUntil>999999999999||(e.kind==='LIFETIME'&&e.paidUntil!==0))throw new Error('Invalid billing snapshot');
   const phase=validateMembershipPhase(e);
   if(phase.trialStartedAt){const observed=clock();if(!Number.isSafeInteger(observed)||observed<phase.trialStartedAt)throw Error("Provider-confirmed trial cannot start in the future");}
   if(phase.phase==='LEGACY'&&e.kind==='SUBSCRIPTION'&&e.active&&e.paidUntil===0)throw Error('Invalid billing snapshot');
   const fields=PHASE_COLUMNS.map(k=>phase[k]);
   const a=Number(e.active); db.exec('BEGIN IMMEDIATE');try{
    const old=event.get(e.id); if(old){if(old.accountId!==e.accountId||old.revision!==e.revision||old.kind!==e.kind||old.paidUntil!==e.paidUntil||old.active!==a)throw new Error('Conflicting event');db.exec('COMMIT');return false;}
    const current=currentPhase.get(e.accountId),priorTrial=originalTrial.get(e.accountId);
    if(phase.trialStartedAt&&priorTrial&&(priorTrial.trialStartedAt!==phase.trialStartedAt||priorTrial.trialEndsAt!==phase.trialEndsAt))throw Error('Trial duration cannot reset');
    if(current&&e.revision>current.revision&&current.phase!=='LEGACY'){
     if(phase.phase==='LEGACY')throw Error('Explicit provider membership phase required');
     if(current.phase==='PAID'&&phase.phase!=='PAID')throw Error('Paid membership cannot reset to trial');
    }
    insert.run(e.id,e.accountId,e.revision,e.kind,e.paidUntil,a,...fields);const changed=upsert.run(e.accountId,e.revision,e.kind,e.paidUntil,a,...fields).changes;db.exec('COMMIT');return changed===1;
   }catch(err){db.exec('ROLLBACK');throw err;}
  },
  lookup(accountId,installationId){
   const now=clock();
   if(maxDevices!==null&&(!/^[a-f0-9]{64}$/.test(installationId)||typeof installationId!=='string'||!Number.isSafeInteger(now)||now<=0||now>999999395199))return null;
   db.exec('BEGIN IMMEDIATE');try{
    const r=lookup.get(accountId);
    let result=null;
    if(activeStates.includes(status(r,now))){
     const accessUntil=r.phase==='TRIALING'?r.trialEndsAt:r.paidUntil;
     let allowed=true,licenseUntil;
     if(maxDevices!==null){
      const old=db.prepare('SELECT * FROM license_devices WHERE installationId=?').get(installationId);
      const owned=old?.accountId===accountId;
      const occupies=owned&&(old.active===1||old.reservedUntil>now);
      const count=db.prepare('SELECT count(*) AS n FROM license_devices WHERE accountId=? AND (active=1 OR reservedUntil>?)').get(accountId,now).n;
      allowed=(!old||owned||(old.active===0&&old.reservedUntil<=now))&&(occupies||count<maxDevices);
      if(allowed){
       const until=r.kind==='SUBSCRIPTION'?Math.min(now+604800,accessUntil):now+604800;
       licenseUntil=until;
       db.prepare('INSERT INTO license_devices VALUES(?,?,1,?) ON CONFLICT(installationId) DO UPDATE SET accountId=excluded.accountId,active=1,reservedUntil=MAX(license_devices.reservedUntil,excluded.reservedUntil)').run(installationId,accountId,until);
      }
     }
     if(allowed)result={accountId,installationId,kind:r.kind,paidUntil:accessUntil,active:true,revoked:false,...(licenseUntil===undefined?{}:{licenseUntil})};
    }
    db.exec('COMMIT');return result;
   }catch(e){db.exec('ROLLBACK');throw e;}
  },
  membership(accountId){return memberAt(accountId,clock());},
  listDevices(accountId){return deviceAt(accountId,clock());},
  releaseDevice(accountId,installationId){return db.prepare('UPDATE license_devices SET active=0 WHERE accountId=? AND installationId=? AND active=1').run(accountId,installationId).changes===1;},
  healthy:()=>{db.prepare('SELECT 1 FROM billing_state LIMIT 1').get();return true;},
  close(){db.close();}
 };
}
