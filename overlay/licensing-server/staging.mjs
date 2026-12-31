import {createBillingPortalRelay} from './billing-portal-relay.mjs';
import {createTrialCatalog} from './trial-catalog.mjs';
import {readFileSync,lstatSync,realpathSync,constants,openSync,closeSync,fstatSync} from 'node:fs';
import {createPrivateKey,createPublicKey,createHash} from 'node:crypto';
import {resolve,dirname,isAbsolute} from 'node:path';
import {fileURLToPath} from 'node:url';
import {openAccountStore} from './sqlite-store.mjs';
import {openBillingStore} from './billing.mjs';
import {createAccounts} from './accounts.mjs';
import {createIssuer} from './issuer.mjs';
import {createAccountApi} from './api.mjs';
import {createCheckout,createBillingReceiver} from './checkout.mjs';
import {createCheckoutRelay} from './checkout-relay.mjs';
import {createEmailDelivery} from './email-delivery.mjs';
function privatePath(path, directory=false){
 if(!path||!isAbsolute(path))throw new Error('Absolute private path required');
 if(realpathSync(path)!==resolve(path))throw new Error('Canonical private path required');
 const s=lstatSync(path);if((!directory&&s.nlink!==1)||!(directory?s.isDirectory():s.isFile())||(s.mode&0o077)!==0||(process.getuid&&s.uid!==process.getuid()))throw new Error('Private owner-only path required');
}
export function readConfig(env){
 if(env.ELITE_STAGE!=='private-staging')throw new Error('Explicit private staging opt-in required');
 const db=env.ELITE_DB,key=env.ELITE_SIGNING_KEY;
 if(!db||!isAbsolute(db))throw new Error('Absolute database path required');
 privatePath(dirname(db),true);privatePath(key);
 if(['','-wal','-shm','-journal'].some(suffix=>resolve(db+suffix)===resolve(key)))throw new Error('Database files and signing key must differ');
 for(const suffix of ['','-wal','-shm','-journal']){try{privatePath(db+suffix);}catch(e){if(e.code!=='ENOENT')throw e;}}
 const portText=env.ELITE_API_PORT??"8788",deviceText=env.ELITE_MAX_DEVICES;
 if(!/^\d{1,5}$/.test(portText)||!/^\d{1,3}$/.test(deviceText??""))throw new Error("Invalid port or device limit");
 const port=Number(portText),maxDevices=Number(deviceText);
 if(!Number.isInteger(port)||port<0||port>65535||!Number.isInteger(maxDevices)||maxDevices<1||maxDevices>100)throw new Error('Invalid port or device limit');
 const endpoint=env.ELITE_MAIL_ENDPOINT,secret=env.ELITE_MAIL_SECRET;
 if(Boolean(endpoint)!==Boolean(secret))throw new Error('Incomplete mail configuration');
 const expectedFingerprint=env.ELITE_SIGNING_FINGERPRINT;
 if(expectedFingerprint!==undefined&&!/^[a-f0-9]{64}$/.test(expectedFingerprint))throw new Error("Invalid signing fingerprint");
 const relayFields=['ELITE_CHECKOUT_ENDPOINT','ELITE_CHECKOUT_SECRET','ELITE_CHECKOUT_ORIGIN','ELITE_SUBSCRIPTION_PRICE','ELITE_LIFETIME_PRICE','ELITE_TRIAL_CATALOG'];
 const checkoutConfigured=relayFields.some(k=>env[k]!==undefined)||env.ELITE_CHECKOUT_MODE!==undefined;
 let checkoutConfig;
 if(checkoutConfigured){
  if(env.ELITE_CHECKOUT_MODE!=='sandbox'||['ELITE_CHECKOUT_ENDPOINT','ELITE_CHECKOUT_SECRET','ELITE_CHECKOUT_ORIGIN'].some(k=>!env[k]))throw Error('Explicit complete sandbox checkout configuration required');
  const origin=new URL(env.ELITE_CHECKOUT_ORIGIN);
  if(origin.protocol!=='https:'||origin.origin!==env.ELITE_CHECKOUT_ORIGIN)throw Error('Canonical HTTPS checkout origin required');
  let trialCatalog,prices;
  if(env.ELITE_TRIAL_CATALOG!==undefined){
   if(env.ELITE_SUBSCRIPTION_PRICE!==undefined||env.ELITE_LIFETIME_PRICE!==undefined||typeof env.ELITE_TRIAL_CATALOG!=='string'||env.ELITE_TRIAL_CATALOG.length>4096)throw Error('Use one sandbox catalog only');
   try{trialCatalog=createTrialCatalog(JSON.parse(env.ELITE_TRIAL_CATALOG));}catch{throw Error('Invalid sandbox trial catalog');}
   prices={};
  }else{
   prices={SUBSCRIPTION:env.ELITE_SUBSCRIPTION_PRICE,LIFETIME:env.ELITE_LIFETIME_PRICE};
   if(Object.values(prices).some(v=>typeof v!=='string'||! /^[A-Za-z0-9_-]{1,128}$/.test(v))||prices.SUBSCRIPTION===prices.LIFETIME)throw Error('Invalid checkout catalog');
  }
  checkoutConfig={provider:createCheckoutRelay({endpoint:env.ELITE_CHECKOUT_ENDPOINT,secret:env.ELITE_CHECKOUT_SECRET}),prices,allowedOrigins:[origin.origin],...(trialCatalog?{trialCatalog}:{})};
 }
 const portalFields=['ELITE_BILLING_PORTAL_ENDPOINT','ELITE_BILLING_PORTAL_SECRET','ELITE_BILLING_PORTAL_ORIGIN'];
 let billingPortal;
 if(portalFields.some(k=>env[k]!==undefined)){
  if(!checkoutConfig?.trialCatalog||portalFields.some(k=>!env[k])||env.ELITE_BILLING_PORTAL_SECRET===env.ELITE_CHECKOUT_SECRET||env.ELITE_BILLING_PORTAL_SECRET===env.ELITE_SANDBOX_BILLING_SECRET)throw Error('Complete separate sandbox billing portal configuration required');
  billingPortal=createBillingPortalRelay({endpoint:env.ELITE_BILLING_PORTAL_ENDPOINT,secret:env.ELITE_BILLING_PORTAL_SECRET,allowedOrigin:env.ELITE_BILLING_PORTAL_ORIGIN});
 }
 const billingSecret=env.ELITE_SANDBOX_BILLING_SECRET;
 if(billingSecret!==undefined&&(!checkoutConfig||!/^[a-f0-9]{64}$/.test(billingSecret)||billingSecret===env.ELITE_CHECKOUT_SECRET||env.ELITE_SANDBOX_BILLING_ACK!=='test-data-only'))throw Error('Explicit separate sandbox billing secret and test-data acknowledgement required');
 return {db,key,port,maxDevices,expectedFingerprint,checkoutConfig,billingSecret,billingPortal,deliverChallenge:endpoint?createEmailDelivery({endpoint,secret}):undefined};
}
function readSigningKey(c){
 const fd=openSync(c.key,constants.O_RDONLY|constants.O_NOFOLLOW|constants.O_NONBLOCK);let bytes;
 try{const s=fstatSync(fd);if(!s.isFile()||s.nlink!==1||(s.mode&0o077)!==0||s.size>32768||(process.getuid&&s.uid!==process.getuid()))throw new Error('Invalid key file');bytes=readFileSync(fd);const key=createPrivateKey(bytes);if(key.asymmetricKeyType!=='rsa'||key.asymmetricKeyDetails.modulusLength<2048)throw new Error('Invalid RSA key');if(c.expectedFingerprint!==undefined&&signingFingerprint(key)!==c.expectedFingerprint)throw new Error("Signing fingerprint mismatch");return key;}finally{bytes?.fill(0);closeSync(fd);}
}
function signingFingerprint(key){return createHash("sha256").update(createPublicKey(key).export({type:"spki",format:"der"})).digest("hex");}
export function deploymentPreflight(env=process.env){
 const c=readConfig(env),key=readSigningKey(c);
 const fingerprint=signingFingerprint(key);
 return {mode:'private-staging',listen:'127.0.0.1',port:c.port,maxDevices:c.maxDevices,mailConfigured:!!c.deliverChallenge,signingFingerprint:fingerprint,signingFingerprintPinned:!!c.expectedFingerprint,paymentEnabled:false,sandboxCheckoutConfigured:!!c.checkoutConfig,sandboxBillingConfigured:!!c.billingSecret};
}
export async function startStaging(env=process.env){
 const c=readConfig(env);let store,billing,api,timer;const key=readSigningKey(c);
 try{
 store=openAccountStore(c.db);billing=openBillingStore(c.db,{maxDevices:c.maxDevices});
 const issue=createIssuer({privateKey:key,lookup:billing.lookup.bind(billing)});
 const accounts=createAccounts({store,deliverChallenge:c.deliverChallenge});
 let cleanupHealthy=false;
 const purge=()=>{cleanupHealthy=false;store.purgeExpired(Math.floor(Date.now()/1000));cleanupHealthy=true;};purge();
 api=createAccountApi({accounts,issue,devices:billing,billingReceiver:c.billingSecret?createBillingReceiver({secret:Buffer.from(c.billingSecret,'hex'),billing:{record:event=>{if(event?.mode!=='sandbox')throw Error('Sandbox events only');return billing.record(event);}}}):undefined,checkout:c.checkoutConfig?createCheckout({accounts,...c.checkoutConfig,reuseMs:60000,reservationStore:store}):undefined,trialCatalog:c.checkoutConfig?.trialCatalog,billingPortal:c.billingPortal,checkoutStatus:c.checkoutConfig?(accountId)=>store.checkoutStatus({accountId,now:Date.now()}):undefined,readiness:()=>cleanupHealthy&&store.healthy()&&billing.healthy()});const address=await api.listen(c.port);
 timer=setInterval(()=>{try{purge();}catch{console.error('Session cleanup failed');}},60000);timer.unref();
 let stopped=false;
 return {address,async close(){if(stopped)return;stopped=true;clearInterval(timer);try{await api.close();}finally{try{billing.close();}finally{store.close();}}}};
 }catch(e){clearInterval(timer);if(api)try{await api.close();}catch{};try{billing?.close();}finally{store?.close();}throw e;}
}
if(process.argv[1]&&resolve(process.argv[1])===fileURLToPath(import.meta.url)){
 try{if(process.argv.includes('--check')){console.log(JSON.stringify(deploymentPreflight(),null,2));}else{const app=await startStaging();console.log(`Private staging API: http://127.0.0.1:${app.address.port}`);for(const sig of ['SIGTERM','SIGINT'])process.once(sig,()=>app.close().catch(()=>{process.exitCode=1;}));}}catch{console.error('Private staging startup failed; verify configuration and permissions.');process.exitCode=1;}
}
