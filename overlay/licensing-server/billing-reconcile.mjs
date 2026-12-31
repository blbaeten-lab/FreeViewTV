import {PHASE_COLUMNS,hasMembershipPhase} from './membership-phase.mjs';
import {privateBillingPath} from './private-billing-path.mjs';
import {DatabaseSync} from 'node:sqlite';
import {pathToFileURL} from 'node:url';

// Read-only local audit: compare stored membership with latest trusted event.
// Does not contact a payment provider or repair accounts automatically.
export function reconcileBilling(path,{limit=100}={}) {
 if(!Number.isSafeInteger(limit)||limit<1||limit>1000)throw new Error('Invalid audit limit');
 const db=new DatabaseSync(privateBillingPath(path),{readOnly:true});
 try {
  db.exec('PRAGMA query_only=ON; PRAGMA busy_timeout=5000; BEGIN');
  const modern=hasMembershipPhase(db,'billing_events');if(modern!==hasMembershipPhase(db,'billing_state'))throw Error('Incomplete billing phase schema');
  const phaseDiff=modern?PHASE_COLUMNS.map(k=>` OR s.${k} IS NOT e.${k}`).join(''):'';
  const query=`WITH latest AS (
   SELECT e.* FROM billing_events e JOIN (SELECT accountId,MAX(revision) AS revision FROM billing_events GROUP BY accountId) m
    ON e.accountId=m.accountId AND e.revision=m.revision
  ), issues AS (
   SELECT e.accountId, CASE WHEN s.accountId IS NULL THEN 'MISSING_STATE' WHEN s.revision>e.revision THEN 'STATE_AHEAD_OF_LEDGER' ELSE 'STATE_MISMATCH' END AS issue,
    e.revision AS expectedRevision,s.revision AS actualRevision
   FROM latest e LEFT JOIN billing_state s ON s.accountId=e.accountId
   WHERE s.accountId IS NULL OR s.revision IS NOT e.revision OR s.kind IS NOT e.kind OR s.paidUntil IS NOT e.paidUntil OR s.active IS NOT e.active${phaseDiff}
   UNION ALL
   SELECT s.accountId,'MISSING_EVENT',NULL,s.revision FROM billing_state s LEFT JOIN latest e ON e.accountId=s.accountId WHERE e.accountId IS NULL
  )`;
  const total=db.prepare(query+' SELECT COUNT(*) AS n FROM issues').get().n;
  const issues=db.prepare(query+' SELECT * FROM issues ORDER BY accountId,issue LIMIT ?').all(limit).map(r=>({...r}));
  db.exec('COMMIT');
  return {healthy:total===0,total,issues,truncated:total>issues.length};
 } finally { db.close(); }
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
 try {if(process.argv.length!==3)throw new Error('Usage: node billing-reconcile.mjs DATABASE');const report=reconcileBilling(process.argv[2]);console.log(JSON.stringify(report,null,2));process.exitCode=report.healthy?0:2;}
 catch(error){console.error('Billing audit failed:',error.message);process.exitCode=1;}
}
