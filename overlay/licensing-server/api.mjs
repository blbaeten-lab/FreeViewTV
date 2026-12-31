import {TrialTermsRequired,validTrialPlan,publicReservationPlan} from './trial-catalog.mjs';
import {createServer} from 'node:http';
import {CheckoutInProgress} from './checkout.mjs';
import {authenticatedIssuer} from './accounts.mjs';
// Membership states must be internally consistent before purchase decisions.
const validMembership = member => member && (member.active === true
  ? ['LIFETIME','ACTIVE','EXPIRING','CANCELED','TRIALING','TRIAL_CANCELED'].includes(member.status)
  : member.active === false && ['NONE','INACTIVE','EXPIRED','TRIAL_EXPIRED','TRIAL_ENDED'].includes(member.status));
// Loopback service only; production requires a trusted HTTPS gateway and shared abuse controls.
export function createAccountApi({accounts,issue,devices,checkout,checkoutStatus,trialCatalog,billingPortal,billingReceiver,readiness,maxConcurrent=4,requestsPerMinute=30,clock=Date.now}){
  const activate=authenticatedIssuer(accounts,issue);
  let windowStart=clock(), used=0, active=0;
  const server=createServer({requestTimeout:10000,headersTimeout:5000,maxHeaderSize:8192},async(req,res)=>{
    const send=(status,body)=>{if(!res.destroyed&&!res.writableEnded){res.writeHead(status,{'Content-Type':'application/json','Cache-Control':'no-store','X-Content-Type-Options':'nosniff'});res.end(JSON.stringify(body));}};
    if(req.url==='/health/live'||req.url==='/health/ready'){
      if(req.method!=='GET')return send(405,{error:'method'});
      if(req.url==='/health/live')return send(200,{status:'alive'});
      try{if(readiness?.()===true)return send(200,{status:'ready'});}catch{/* Never expose internal failures. */}
      return send(503,{status:'unavailable'});
    }
    const now=clock();if(now-windowStart>=60000){windowStart=now;used=0;}
    if(++used>requestsPerMinute||active>=maxConcurrent){res.setHeader('Retry-After','60');res.setHeader('Connection','close');return send(429,{error:'try_later'});}
    if(req.method!=='POST')return send(405,{error:'method'});
    const path=req.url;
    const billingPath=path==='/internal/sandbox-billing';
    if(billingPath&&!billingReceiver)return send(404,{error:'not_found'});
    if(!billingPath&&!['/v1/register','/v1/login','/v1/logout','/v1/logout-all','/v1/activate','/v1/request-verification','/v1/verify','/v1/request-reset','/v1/reset','/v1/devices','/v1/devices/release','/v1/membership','/v1/account-summary','/v1/checkout','/v1/purchase-status','/v1/checkout-offers','/v1/manage-billing'].includes(path))return send(404,{error:'not_found'});
    if(req.headers['content-type']?.split(';')[0].trim().toLowerCase()!=='application/json')return send(415,{error:'content_type'});
    active++;
    try{
      let size=0;const chunks=[];
      for await(const chunk of req){size+=chunk.length;if(size>(billingPath?16384:4096)){res.setHeader('Connection','close');send(413,{error:'too_large'});return;}chunks.push(chunk);}
      if(billingPath){
        try{const applied=billingReceiver({raw:Buffer.concat(chunks),timestamp:req.headers['x-billing-timestamp'],signature:req.headers['x-billing-signature']});return send(200,{status:applied?'applied':'unchanged'});}catch{return send(400,{error:'billing_event_rejected'});}
      }
      let body;try{body=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(Buffer.concat(chunks)));}catch{return send(400,{error:'invalid_json'});}
      if(!body||typeof body!=='object'||Array.isArray(body))return send(400,{error:'invalid_body'});
      const token=/^Bearer ([a-f0-9]{64})$/.exec(req.headers.authorization||'')?.[1];
      if(path==='/v1/register'){
        const created=await accounts.register(body.email,body.password);
        // Only a newly inserted account triggers mail; existing accounts use explicit resend.
        if(created===true){try{await accounts.requestChallenge(body.email,'verify');}catch{/* Generic response; explicit resend remains available. */}}
        return send(202,{status:'verification_required'});
      }
      if(path==='/v1/request-verification'||path==='/v1/request-reset'){
        try{await accounts.requestChallenge(body.email,path.endsWith('reset')?'reset':'verify');}catch{/* Do not disclose account existence or delivery failures. */}
        return send(202,{status:'request_received'});
      }
      if(path==='/v1/verify'||path==='/v1/reset'){
        const ok=await accounts.completeChallenge(body.token,path.endsWith('reset')?'reset':'verify',body.password);
        return ok?send(200,{status:'completed'}):send(400,{error:'invalid_or_expired_request'});
      }
      if(path==='/v1/login'){const session=await accounts.login(body.email,body.password);return session?send(200,{token:session}):send(401,{error:'invalid_credentials'});}
      if(!token)return send(401,{error:'unauthorized'});
      if(path==='/v1/logout'){await accounts.logout(token);return send(200,{status:'signed_out'});}
      if(path==='/v1/logout-all'){
        if(typeof accounts.logoutAll!=='function')return send(503,{error:'service_unavailable'});
        return await accounts.logoutAll(token)?send(200,{status:'signed_out_all'}):send(401,{error:'unauthorized'});
      }
      if(path==='/v1/manage-billing'){
        if(Object.keys(body).length!==0)return send(400,{error:'invalid_body'});
        const accountId=await accounts.authenticate(token);if(!accountId)return send(401,{error:'unauthorized'});
        if(!billingPortal)return send(503,{error:'billing_portal_unavailable'});
        const result=await billingPortal(accountId);
        if(await accounts.authenticate(token)!==accountId)return send(401,{error:'unauthorized'});
        if(!result||typeof result.url!=='string')return send(503,{error:'billing_portal_unavailable'});
        return send(200,result);
      }
      if(path==='/v1/checkout-offers'){
        const accountId=await accounts.authenticate(token);if(!accountId)return send(401,{error:'unauthorized'});
        if(!trialCatalog||!checkout)return send(503,{error:'checkout_unavailable'});
        return send(200,{mode:'sandbox',offers:trialCatalog.offers});
      }
      if(path==='/v1/purchase-status'){
        const accountId=await accounts.authenticate(token);if(!accountId)return send(401,{error:'unauthorized'});
        if(typeof devices?.membership!=='function'||typeof checkoutStatus!=='function')return send(503,{error:'service_unavailable'});
        const membership=await devices.membership(accountId);
        if(!validMembership(membership))return send(503,{error:'membership_unavailable'});
        const status=membership.active?null:await checkoutStatus(accountId);
        if(await accounts.authenticate(token)!==accountId)return send(401,{error:'unauthorized'});
        if(membership.active)return send(200,{status:'MEMBERSHIP_ACTIVE',membership});
        if(!status||!['NO_RECENT_CHECKOUT','PREPARING','LINK_ISSUED'].includes(status.status))return send(503,{error:'service_unavailable'});
        if(status.status==='NO_RECENT_CHECKOUT')return send(200,{status:status.status,membership});
        if(!publicReservationPlan(status.plan)||!Number.isSafeInteger(status.reservationUntil)||status.reservationUntil<=0)return send(503,{error:'service_unavailable'});
        return send(200,{status:status.status,plan:publicReservationPlan(status.plan),reservationUntil:status.reservationUntil,membership});
      }
      if(path==='/v1/checkout'){
        const accountId=await accounts.authenticate(token);if(!accountId)return send(401,{error:'unauthorized'});
        if(!(trialCatalog?validTrialPlan(body.plan):['SUBSCRIPTION','LIFETIME'].includes(body.plan)))return send(400,{error:'invalid_plan'});
        if(!checkout)return send(503,{error:'checkout_unavailable'});
        if(trialCatalog){try{trialCatalog.verify(body.plan,body.offerId,body.acceptedTerms);}catch(error){if(error instanceof TrialTermsRequired)return send(400,{error:'current_trial_terms_required'});throw error;}}
        // Existing paid access must be restored, not purchased again through this flow.
        if(typeof devices?.membership!=='function')return send(503,{error:'membership_unavailable'});
        {const member=await devices.membership(accountId);
          if(!validMembership(member))return send(503,{error:'membership_unavailable'});
          if(member.active)return send(409,{error:'membership_already_active'});
        }
        let result;
        try{result=await checkout({token,plan:body.plan,...(trialCatalog?{offerId:body.offerId,acceptedTerms:body.acceptedTerms}:{})});}catch(error){if(error instanceof TrialTermsRequired)return send(400,{error:'current_trial_terms_required'});if(error instanceof CheckoutInProgress)return send(409,{error:'checkout_in_progress'});throw error;}
        if(!result)return send(401,{error:'unauthorized'});
        const latest=await devices.membership(accountId);
        if(await accounts.authenticate(token)!==accountId)return send(401,{error:'unauthorized'});
        if(!validMembership(latest))return send(503,{error:'membership_unavailable'});
        if(latest.active)return send(409,{error:'membership_already_active'});
        return send(200,result);
      }
      if(path==='/v1/devices'||path==='/v1/devices/release'||path==='/v1/membership'||path==='/v1/account-summary'){
        if(!devices)return send(404,{error:'not_found'});
        const accountId=await accounts.authenticate(token);if(!accountId)return send(401,{error:'unauthorized'});
        if(path==='/v1/account-summary'){if(typeof devices.snapshot!=='function')return send(404,{error:'not_found'});return send(200,await devices.snapshot(accountId));}
        if(path==='/v1/membership')return send(200,await devices.membership(accountId));
        if(path==='/v1/devices')return send(200,{devices:await devices.listDevices(accountId)});
        if(typeof body.installationId!=='string'||!/^[a-f0-9]{64}$/.test(body.installationId))return send(400,{error:'invalid_installation'});
        const released=await devices.releaseDevice(accountId,body.installationId);return send(200,{status:'request_processed',released:released===true});
      }
      if(typeof body.installationId!=='string'||!/^[a-f0-9]{64}$/.test(body.installationId))return send(400,{error:'invalid_installation'});
      const license=await activate({token,installationId:body.installationId});
      return license?send(200,license):send(403,{error:'activation_denied'});
    }catch{return send(500,{error:'service_unavailable'});}finally{active--;}
  });
  server.maxConnections=64;server.setTimeout(10000,s=>s.destroy());
  return {listen:(port=0)=>new Promise((resolve,reject)=>{server.once('error',reject);server.listen(port,'127.0.0.1',()=>{server.removeListener('error',reject);resolve(server.address());});}),close:()=>new Promise((resolve,reject)=>server.close(e=>e?reject(e):resolve()))};
}
