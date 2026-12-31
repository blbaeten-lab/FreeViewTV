import {PHASE_COLUMNS,hasMembershipPhase,validateMembershipPhase} from './membership-phase.mjs';
import {privateBillingPath} from './private-billing-path.mjs';
import {DatabaseSync} from 'node:sqlite';
import {createHash} from 'node:crypto';
import {statSync} from 'node:fs';
import {pathToFileURL} from 'node:url';
// Explicit operator recovery of derived state, never of missing payment evidence.
export function repairBilling(path,{apply=false,limit=100,approval=null}={}){
 if(typeof apply!=='boolean'||!Number.isSafeInteger(limit)||limit<1||limit>1000)throw new Error('Invalid repair options');
 if(apply&&(typeof approval!=='string'||! /^[a-f0-9]{64}$/.test(approval)))throw new Error('Preview approval required');
 const canonical=privateBillingPath(path);
 const identity=statSync(canonical,{bigint:true});
 const db=new DatabaseSync(canonical,{readOnly:!apply});
 try{
  db.exec('PRAGMA foreign_keys=ON; PRAGMA busy_timeout=5000; '+(apply?'BEGIN IMMEDIATE':'BEGIN'));
  const modern=hasMembershipPhase(db,'billing_events');if(modern!==hasMembershipPhase(db,'billing_state'))throw Error('Incomplete billing phase schema');
  const phaseDiff=modern?PHASE_COLUMNS.map(k=>` OR s.${k} IS NOT e.${k}`).join(''):'';
  const phaseSelect=modern?PHASE_COLUMNS.map(k=>`,e.${k},s.${k} AS old_${k}`).join(''):'';
  const rows=db.prepare(`SELECT e.accountId,e.revision,e.kind,e.paidUntil,e.active,s.revision AS oldRevision,s.kind AS oldKind,s.paidUntil AS oldPaidUntil,s.active AS oldActive${phaseSelect} FROM billing_events e
  JOIN accounts a ON a.id=e.accountId LEFT JOIN billing_state s ON s.accountId=e.accountId
  WHERE e.revision=(SELECT MAX(revision) FROM billing_events WHERE accountId=e.accountId)
  AND (s.accountId IS NULL OR (s.revision<=e.revision AND (s.revision IS NOT e.revision OR s.kind IS NOT e.kind OR s.paidUntil IS NOT e.paidUntil OR s.active IS NOT e.active${phaseDiff})))
  ORDER BY e.accountId LIMIT ?`).all(limit+1);
  const selected=rows.slice(0,limit);
  for(const r of selected){if(!Number.isSafeInteger(r.revision)||r.revision<1||!['LIFETIME','SUBSCRIPTION'].includes(r.kind)||![0,1].includes(r.active)||!Number.isSafeInteger(r.paidUntil)||r.paidUntil<0||r.paidUntil>999999999999||(r.kind==='LIFETIME'&&r.paidUntil!==0)||(r.kind==='SUBSCRIPTION'&&r.active&&r.paidUntil===0&&(!modern||r.phase==='LEGACY')))throw new Error('Invalid stored billing event; manual review required');if(modern)validateMembershipPhase({...r,active:!!r.active},{stored:true});}
  const fingerprint=createHash('sha256').update(JSON.stringify({database:canonical,device:String(identity.dev),inode:String(identity.ino),limit,rows:selected,more:rows.length>limit})).digest('hex');
  if(apply&&approval!==fingerprint)throw new Error('Repair preview changed; review a fresh preview');
  if(apply){
   const extra=modern?','+PHASE_COLUMNS.join(','):'',placeholders=modern?',?,?,?,?':'',updates=modern?PHASE_COLUMNS.map(k=>`,${k}=excluded.${k}`).join(''):'';
   const upsert=db.prepare(`INSERT INTO billing_state(accountId,revision,kind,paidUntil,active${extra}) VALUES(?,?,?,?,?${placeholders}) ON CONFLICT(accountId) DO UPDATE SET revision=excluded.revision,kind=excluded.kind,paidUntil=excluded.paidUntil,active=excluded.active${updates}`);
   for(const r of selected)upsert.run(r.accountId,r.revision,r.kind,r.paidUntil,r.active,...(modern?PHASE_COLUMNS.map(k=>r[k]):[]));
  }
  db.exec('COMMIT');return {mode:apply?'apply':'preview',eligible:selected.length,repaired:apply?selected.length:0,more:rows.length>limit,approval:fingerprint,accountIds:selected.map(r=>r.accountId)};
 }finally{db.close();}
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){try{const [path,flag,approval,...extra]=process.argv.slice(2);if(!path||extra.length||(flag&&flag!=='--apply')||(flag&&!approval)||(!flag&&approval))throw new Error('Usage: node billing-repair.mjs DATABASE [--apply APPROVAL]');console.log(JSON.stringify(repairBilling(path,{apply:flag==='--apply',approval}),null,2));}catch(e){console.error('Billing repair failed:',e.message);process.exitCode=1;}}
