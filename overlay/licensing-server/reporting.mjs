import {hasMembershipPhase} from './membership-phase.mjs';
// Private operator-only aggregate report. Does not expose customer identifiers or secrets.
import {revenueSummary} from './revenue.mjs';
import {DatabaseSync} from 'node:sqlite';
import {lstatSync} from 'node:fs';
export function businessReport(path,{now=Math.floor(Date.now()/1000)}={}){
 if(!Number.isSafeInteger(now)||now<0)throw new Error('Invalid report time');
 if(!lstatSync(path).isFile())throw new Error('Existing regular database required');
 const db=new DatabaseSync(path,{readOnly:true});
 try{
  db.exec('PRAGMA busy_timeout=5000; BEGIN');
  const has=name=>!!db.prepare("SELECT 1 FROM sqlite_master WHERE type='table' AND name=?").get(name);
  const accounts=db.prepare(`SELECT count(*) total, count(CASE WHEN verified=1 AND disabled=0 THEN 1 END) enabledVerified, count(CASE WHEN verified=0 AND disabled=0 THEN 1 END) awaitingVerification, count(CASE WHEN disabled=1 THEN 1 END) disabled FROM accounts`).get();
  const modern=has('billing_state')&&hasMembershipPhase(db,'billing_state');
  const paid=modern?" AND b.phase IN ('LEGACY','PAID')":"";
  const memberships=has('billing_state')?db.prepare(`SELECT count(CASE WHEN b.active=1 AND b.kind='LIFETIME' AND a.verified=1 AND a.disabled=0 THEN 1 END) activeLifetime, count(CASE WHEN b.active=1 AND b.kind='SUBSCRIPTION'${paid} AND b.paidUntil>? AND a.verified=1 AND a.disabled=0 THEN 1 END) activeSubscriptions, count(CASE WHEN b.active=1 AND b.kind='SUBSCRIPTION'${paid} AND b.paidUntil<=? THEN 1 END) expiredSubscriptions, count(CASE WHEN b.active=0${paid} THEN 1 END) inactiveMemberships, count(CASE WHEN b.active=1 AND b.kind='SUBSCRIPTION'${paid} AND b.paidUntil>? AND b.paidUntil<=? AND a.verified=1 AND a.disabled=0 THEN 1 END) expiringWithin30Days FROM billing_state b JOIN accounts a ON a.id=b.accountId`).get(now,now,now,now+2592000):null;
  const trials=modern&&db.prepare("SELECT 1 FROM billing_state WHERE phase IN ('TRIALING','TRIAL_ENDED') LIMIT 1").get()?db.prepare(`SELECT count(CASE WHEN b.phase='TRIALING' AND b.active=1 AND b.trialStartedAt<=? AND b.trialEndsAt>? AND a.verified=1 AND a.disabled=0 THEN 1 END) activeTrials,
  count(CASE WHEN b.phase='TRIALING' AND b.active=1 AND b.autoRenew=0 AND b.trialStartedAt<=? AND b.trialEndsAt>? AND a.verified=1 AND a.disabled=0 THEN 1 END) canceledActiveTrials,
  count(CASE WHEN b.phase='TRIAL_ENDED' OR (b.phase='TRIALING' AND b.trialEndsAt<=?) THEN 1 END) expiredTrials FROM billing_state b JOIN accounts a ON a.id=b.accountId`).get(now,now,now,now,now):null;
  const devices=has('license_devices')?db.prepare('SELECT count(CASE WHEN active=1 THEN 1 END) registered, count(CASE WHEN active=0 AND reservedUntil>? THEN 1 END) releasedReserved FROM license_devices').get(now):null;
  const sessions=db.prepare('SELECT count(*) activeSessions,count(DISTINCT s.accountId) signedInAccounts FROM sessions s JOIN accounts a ON a.id=s.accountId WHERE s.expires>? AND a.verified=1 AND a.disabled=0').get(now);
  const revenue=revenueSummary(db,now);
  db.exec('COMMIT');
  return {asOf:new Date(now*1000).toISOString(),accounts,memberships,...(trials?{trials}:{}),devices,sessions,revenue,revenueNote:revenue===null?'Payment ledger not initialized.':'Recorded payments less refunds; excludes fees, taxes, chargebacks and unrecorded transactions. Not accounting profit.'};
 }finally{db.close();}
}
