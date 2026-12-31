# Elite Vision licensing server foundation
Node.js internal entitlement signing module; no external packages. Run `node --test licensing-server/issuer.test.mjs` from project root. Supply a protected RSA private key (2048 bits or greater) and a trusted server-side lookup that binds account and installation to confirmed payment and revocation state. Never ship the private key with the app. Account identity must come from verified authentication, not a request body. The signature and payload match LicensePolicy3841. No public endpoint, payment provider, account database, key provisioning, or deployment is included. Playback remains unrestricted. Before launch add authenticated endpoints, transactional device limits, payment webhook verification, rate limits, auditing and key rotation.

Build 3846 adds an internal registration/session module using salted scrypt password hashes, hashed opaque session tokens, 24-hour session expiration, verified-account gating, logout and an authenticated issuer wrapper. Storage is an injected adapter, not a production database. The operator must implement verified email delivery, atomic uniqueness, secure persistent storage, HTTPS endpoints, rate limiting before KDF work, session cleanup, password reset, and payment integration before exposure. No HTTP service is enabled.

Build 3847 adds `openAccountStore(path)` using built-in Node SQLite (Node 22.13+ or 24 LTS). Use a private local directory owned by the service account, persistent volume, encrypted disk and protected backups. Accounts and hashed sessions survive restarts. SQLite enforces unique email and foreign keys; disabling an account atomically deletes its sessions. Schedule `purgeExpired` using trusted server time. `markVerified` is internal only and must be called after actual email ownership verification, which is not implemented. This synchronous adapter targets a single local server; multi-host deployment requires a shared transactional database. No HTTP service, payments or email delivery is enabled.

Build 3848 adds `createAccountApi({accounts,issue})` with loopback-only HTTP registration, login, logout and activation routes. It accepts JSON POST requests, uses bearer tokens for activation, derives the account identity from the session, caps request bodies and concurrent work, and applies a global request budget. This is a development interface, not a public deployment: a trusted HTTPS gateway, per-account/IP distributed abuse controls, verified email delivery, persistent payment entitlements, operational monitoring and Android client integration are still required. Registration deliberately returns a generic response to avoid disclosing existing accounts. No email is sent by this module.

### Build 3849: billing foundation
Open the billing store against an existing operator-owned account database after opening the account store. `record` accepts only trusted, normalized, authoritative billing snapshots, with a unique event ID and strictly increasing per-account revision assigned by the trusted adapter. Duplicate events are idempotent; conflicting duplicates fail; stale revisions cannot overwrite current state. Pass `billing.lookup` to the issuer for entitlement checks. The current model does not limit installation count. No payment provider, checkout, webhook verification, pricing, refund automation, or public endpoint is implemented. Do not expose `record` to clients. A future provider adapter must verify signatures and obtain authoritative state before assigning revisions. Playback remains unrestricted.

### Build 3850: checkout adapter foundation
`createCheckout` authenticates the customer, selects a server-owned price identifier, and accepts only configured HTTPS checkout origins. No prices or provider are selected. `createBillingReceiver` verifies a bounded raw body, timestamp and HMAC for an INTERNAL trusted adapter envelope before passing the authoritative snapshot to the existing transactional billing store. It is not compatible with a native provider webhook without an additional provider-specific verification and reconciliation layer. Keep this receiver private; use separate secrets per environment. No live checkout, public endpoint, payment collection, refund processing or provider integration is enabled. Playback remains unrestricted.

### 3851 account verification and recovery (development)
Inject `deliverChallenge({email,purpose,token})` when creating accounts. No mail provider is configured; without an adapter requests do not issue tokens. The API accepts POST `/v1/request-verification` and `/v1/request-reset` with email, `/v1/verify` with token, and `/v1/reset` with token and new password. Request responses are generic. Tokens are random, stored as hashes, purpose-bound, replaced on reissue and consumed transactionally; verification expires after one hour, reset after 15 minutes. Reset revokes existing sessions. Production requires trusted email delivery, per-account/IP throttling, timing-enumeration mitigation and concurrent login/reset race review; do not deploy this development API publicly yet.

### 3852 mail relay and session race protection
`createEmailDelivery({endpoint,secret})` in `email-delivery.mjs` is an optional adapter for an operator-owned HTTPS relay. Inject it as `deliverChallenge` when constructing accounts. The relay must authenticate the bearer secret, accept the fixed JSON fields `recipient`, `template`, `code`, `expiresMinutes`, and deliver the code to the recipient. Configure the relay URL and secret outside source control. Redirects are forbidden, requests time out, and failures are generic. The relay must not log tokens, must enforce quotas and must not treat acceptance as guaranteed delivery. No relay or mail provider is deployed. SQLite now atomically checks the verified, enabled account and password hash/salt snapshot when inserting a login session, preventing stale credentials from creating sessions after a concurrent reset or disable. Custom storage adapters must implement this conditional insertion and return a boolean. Distributed abuse control, email timing privacy and public deployment remain pending.

### 3853 device management (opt-in development policy)
Configure `openBillingStore(path,{maxDevices:N})` with an operator-selected integer from 1 to 100, pass its `lookup` to the issuer and pass the same store as `devices` to `createAccountApi`. Without an explicit limit the legacy lookup remains unrestricted and does not register devices. Do not mix unrestricted and restricted issuers against one database in production. Entitlement lookup atomically reserves installation IDs and counts active or offline-reserved slots using SQLite write transactions. The issuer caps signed offline expiry at the reservation expiry. Authenticated POST `/v1/devices` lists only the caller's devices; `/v1/devices/release` accepts `installationId` and releases that caller's device. Released slots stay reserved until the last possible issued offline license expires (up to seven days), preventing immediate slot reuse; an existing owner may reactivate their own device. Active devices remain registered until released. No instant offline revocation is possible. The installation ID is not hardware attestation. Device count and transfer policy are not commercially approved; client UI, server deployment, production abuse controls and end-to-end testing are pending. Playback remains unrestricted.

### 3854 local customer administration
Use `node licensing-server/admin.mjs --db /private/accounts.db list` (or `audit`) on the trusted server under the authorized OS account. Both commands support `--limit` (1–100) and `--after` cursor. For mutations use `disable`, `enable` or `revoke_sessions` with `--id ACCOUNT_ID --actor OPERATOR_LABEL --confirm`. Account state changes, session/challenge revocation and audit insertion are atomic. Listing excludes password digests, salts and tokens. The actor label is operator supplied, not independently authenticated; OS/database permissions are the trust boundary. Audit records are not tamper-evident against a privileged database operator. No public admin endpoint or web dashboard exists. Previously signed offline licenses are not instantly revoked. Deployment, Android integration and payment processing remain pending.

### Private business reporting (3855)
Run `node licensing-server/admin.mjs --db /private/path/accounts.sqlite report` from the project root. This read-only JSON snapshot counts accounts, valid memberships, expiring subscriptions, registered devices and current sessions. Uninitialized billing tables are reported as null. Revenue is unavailable because payment amounts and currencies are not stored. Keep the report private; do not expose this command over the customer API. Counts are not a measure of concurrent playback.

### 3856 graphical business dashboard
Run `node licensing-server/dashboard.mjs --db /private/accounts.sqlite --out /private/report.html` with Node 22 under the authorized operator account. Open the resulting HTML locally in a browser. This is a standalone read-only aggregate snapshot, not a live web service. No scripts, external dependencies, customer identifiers, or network access. It creates a new file only, with owner-only permissions on POSIX; on Windows use a private ACL-protected directory. Generate a fresh filename to refresh. Revenue remains unavailable; no public administration endpoint is added. Protect the report and database with operating-system access controls.

### Revenue ledger (3857)
Trusted internal adapters may call `openRevenueStore(path).record(event)` from `revenue.mjs` only after independently verifying settled payment/refund events. Use stable provider transaction-event identifiers, uppercase three-letter currency codes, positive integer minor-unit amounts, and Unix seconds. The ledger is separate from membership state; no public endpoint writes revenue. Reports show all-time and trailing 30-day gross, refunds and net by currency, without FX conversion. No provider is connected; data completeness and reconciliation are not established. Net here is not profit and excludes fees, tax adjustments and chargebacks. Never seed production reports with test data.

### 3858 private live dashboard
Set `ELITE_OPERATOR_PASSWORD` to a unique random secret of at least 32 characters using a private environment configuration. Run `node licensing-server/live-dashboard.mjs --db /private/accounts.sqlite --port 8787`. Open http://127.0.0.1:8787 and authenticate as `operator`. Refresh to read current aggregate data (two-second cache). `/report.json` is protected by the same authentication. The listener is loopback-only and read-only; for remote access use an authenticated SSH tunnel. Never expose this plain HTTP listener through a public reverse proxy. No public administrator login, write operations, MFA or production deployment is included. Existing CLI handles mutations. Protect the local machine and database; do not reuse a customer password.

### 3859 operator access hardening
Ten consecutive failed dashboard authentication attempts trigger a global 60-second cooldown, shared by both dashboard routes and all loopback clients. Successful authentication before the threshold resets the failure count. A local client can deliberately trigger the cooldown; this is not distributed rate limiting or MFA. Idle connections time out after ten seconds. Keep using a trusted SSH tunnel and never expose this listener publicly. Playback remains unrestricted.

### 3860 private security monitoring
The authenticated loopback dashboard exposes GET `/security.json` with process-lifetime counts of failed/successful authentication, lockouts, blocked requests and invalid hosts. No credential material or customer identifiers are included. Counters reset on restart; this is not persistent audit logging. MFA remains unimplemented. Keep the listener private.

### 3861 persistent operator protection
The private dashboard stores aggregate security counters and the global failure budget in the existing SQLite database. Restarting does not clear an active cooldown. Invalid methods and report failures are counted as well. The dashboard fails closed if the security database is unavailable. Keep the database private and backed up; counters from 3860 were in memory and cannot be recovered. This is not tamper-evident audit logging, MFA or distributed rate limiting. The listener remains loopback-only, and playback remains unrestricted.

### 3862 optional operator MFA (private loopback only)
Set `ELITE_OPERATOR_MFA_SECRET` to a unique randomly generated unpadded uppercase Base32 secret of at least 160 bits, enrolled manually in an authenticator app (TOTP SHA-1, six digits, 30 seconds). Keep it in protected environment configuration, never source control. With this setting the browser presents a password and authenticator-code form; Basic authentication alone no longer grants access. Successful codes cannot be reused, including after server restart, because the last accepted time step is committed transactionally in SQLite. The login creates an in-memory 15-minute session using an HttpOnly SameSite=Strict cookie; restart or sign-out invalidates the session. Existing authenticated sessions remain valid during a new-login cooldown. Login/logout require the exact local Origin. Without the MFA secret, legacy password-only mode remains available. Do not expose this HTTP listener publicly; use a trusted SSH tunnel and a dedicated local browser context. Cookies are not Secure because this development listener uses local HTTP. Production HTTPS, mandatory MFA, enrollment and recovery UI, secret rotation procedures, and independent security review are not included. Playback remains unrestricted.

### 3863 integrated private staging launcher (POSIX)
Run `node licensing-server/staging.mjs` with Node 22.13+ as a dedicated unprivileged service user. Set ELITE_STAGE=private-staging, ELITE_DB to an absolute path inside an owner-only (0700) directory, ELITE_SIGNING_KEY to an absolute owner-only RSA PEM file (0600), ELITE_MAX_DEVICES to an explicitly selected integer 1–100, and optionally ELITE_API_PORT (default 8788). Supply ELITE_MAIL_ENDPOINT and ELITE_MAIL_SECRET together only for a trusted HTTPS relay. Use separate staging keys and databases; never commit secrets. The launcher connects account storage, billing, device reservations, signing and the API, cleans expired sessions every minute and closes resources on shutdown. It binds exclusively to loopback. The private dashboard remains a separate process. Test via an SSH tunnel only. No public production deployment: distributed abuse controls, provider reconciliation, HTTPS gateway, Android activation integration, backup/restore rehearsal and independent security review are still needed. No payment provider is enabled and playback remains unrestricted.

### 3864 verified database backup and recovery
Run under the dedicated service user on POSIX with Node 22.16 or newer. Both parent directories must be owner-only (0700), the source must be owner-only (0600), and the destination must not exist. `node licensing-server/backup.mjs backup /private/accounts.sqlite /private-backups/accounts-2026-12-22.sqlite` creates a consistent SQLite online snapshot including committed WAL data, verifies integrity and foreign keys, and publishes a new owner-only file without overwriting anything. Schedule this command using an OS timer with a unique timestamped destination; scheduling and retention are operator responsibilities. Keep backups on encrypted storage with an independent offsite copy. For recovery run `node licensing-server/backup.mjs restore /private-backups/accounts-2026-12-22.sqlite /private/recovered.sqlite`. Recovery creates a separate verified database and removes customer sessions and verification/reset challenges. Stop both services before changing ELITE_DB or dashboard database configuration. Reconcile payment events, account changes, device reservations and revocations since the snapshot before reopening access: old records and already issued offline licenses cannot be automatically reconciled. Back up signing keys separately under strict access controls. This tool does not encrypt, rotate or upload backups, and never replaces a live database. Rehearse recovery in staging before production.

### 3869 integrated readiness
The lifecycle test uses a temporary SQLite database, locally generated signing keys, loopback HTTP, a captured test email token and synthetic billing events. It checks registration, email verification, activation, signature validity, device reservation after release and restart, entitlement revocation and logout. Expired verification and reset challenges are now deleted in the existing periodic cleanup transaction. This is not live email, payment or Android integration testing. No customer data or real payment is used.

### 3870 deployment preflight
Run `node licensing-server/staging.mjs --check` with the same private staging environment as the launcher. It validates configuration, existing database and SQLite sidecar file permissions, RSA key strength and key readability, without starting a listener or creating a database. Output includes the SHA-256 fingerprint of the public signing key (DER SPKI), port, device limit, and whether a mail adapter is configured; it omits paths and secrets. Existing database and key paths must be distinct. The launcher applies the same file and key checks. The check does not verify mail delivery, database integrity, public HTTPS, or Android trust configuration. Use an operator-owned private directory and never expose the staging listener publicly.

### 3871 private staging health probes
`GET /health/live` returns 200 if the loopback HTTP process responds. `GET /health/ready` returns 200 only when both database connections can read their expected tables and the last session cleanup succeeded; otherwise it returns 503 without internal error details. These routes do not consume the customer request budget. Keep them private at any reverse proxy and apply gateway rate limits. These are lightweight checks, not full integrity checks or external mail/payment availability monitoring.

### Scheduled database backups (3872)
Run a single dedicated backup process as the database owner, with a separate existing owner-only (0700) backup directory:
`ELITE_DB=/absolute/private/accounts.sqlite ELITE_BACKUP_DIR=/absolute/private/backups node --experimental-sqlite backup-schedule.mjs`
Defaults: immediately and every 24 hours; retain 14 successful snapshots. Set `ELITE_BACKUP_RETAIN` (2–365) or `ELITE_BACKUP_INTERVAL_MS` (60000–2147483647). Add `--once` for an external scheduler. Use only a dedicated directory; do not run multiple backup runners against it. Snapshots are plaintext, owner-only, and not offsite; encrypted/offsite copies and restore drills are still required. The existing backup.mjs restore command writes to a fresh destination and clears customer sessions and challenges. Stop the service before switching to a restored database and reconcile billing events since the backup.

### Encrypted backups (3873)
Use a separate owner-only directory and a 32-byte random key file (mode 0600), e.g. `umask 077; openssl rand -out /private/keydir/backup.key 32` (create the private directory first; do not overwrite a deployed key). Keep a securely stored independent copy of the key; losing it prevents recovery. Set `ELITE_BACKUP_KEY_FILE` to its absolute path for the existing scheduled runner. Encrypted `.evbak` archives use AES-256-GCM with a random nonce and authenticated header. Existing plaintext archives are not pruned by encrypted retention. Manual backup: `node licensing-server/encrypted-backup.mjs backup /private/db/accounts.sqlite /private/backups/new.evbak /private/keydir/backup.key`. Recovery: `node licensing-server/encrypted-backup.mjs restore /private/backups/new.evbak /private/recovery/new.sqlite /private/keydir/backup.key`. The destination must not exist; recovery authenticates the archive, verifies SQLite integrity and clears old sessions and account challenges. Temporary plaintext is stored in owner-only directories and removed after normal completion or handled failure; a crash may leave temporary plaintext, so use encrypted storage and inspect abandoned work directories. Offsite replication and key rotation are not automated. Do not replace a live database; follow the existing offline recovery procedure.

### Build 3874 checkout API
`POST /v1/checkout` accepts a bearer session and JSON `{"plan":"SUBSCRIPTION"}` or `{"plan":"LIFETIME"}`. The API only forwards the authenticated token and plan to the optional trusted checkout adapter. The adapter resolves prices server-side and validates the HTTPS destination against configured origins. The default staging service does not inject an adapter, so authenticated requests return 503 until a payment integration is deliberately configured. No charges, entitlement changes, or Android purchase UI are enabled by this endpoint. Provider-specific verification and idempotency must be implemented before production use.

### 3877 membership lifecycle
The membership API adds `status` (NONE, INACTIVE, LIFETIME, UNAVAILABLE, EXPIRED, EXPIRING or ACTIVE), retaining the existing fields. EXPIRING means within 30 days; expiration occurs at the exact paid-through second. An authoritative newer billing snapshot can renew expired membership; duplicate and stale snapshots cannot extend or revoke it. Lifetime has no scheduled expiry but can be explicitly revoked by an authoritative newer snapshot. The Android status display tolerates older servers without the status field. This does not schedule actual charges or send renewal notices; a trusted provider adapter must reconcile authoritative payment state. Playback remains unrestricted.

### Renewal notices (3878)
The private `openRenewalReminders` job previews counts without sending and can deliver notices at 30, 7 and 1 days before subscription expiry. It skips expired, disabled, unverified and lifetime accounts. Successful notices persist per paid-through date and threshold. Use one operator worker and an HTTPS relay that honors `Idempotency-Key` across retries/restarts; the relay must implement the `elite-renewal` template. No automatic sending is enabled. A renewal is not a charge authorization. Configure a provider and verify delivery before scheduling the job; use the existing account settings for membership refresh and recovery.

### 3879 operator renewal job
With Node 22.16+ under the dedicated staging database owner, set ELITE_STAGE=private-staging and ELITE_DB to the existing absolute private database path. Run `node licensing-server/renewal-job.mjs --preview` to see aggregate counts (initializes reminder table if absent). To send, explicitly use `--send` with ELITE_MAIL_ENDPOINT and ELITE_MAIL_SECRET for the trusted HTTPS relay. ELITE_RENEWAL_LIMIT defaults to 100 (1–1000). Exit 0 means successful execution, 1 configuration/job failure, 2 at least one delivery failed. Retry with the same relay idempotency guarantees; use a single external scheduler/worker, not concurrent jobs. No scheduler is installed and no real relay is configured. The job never creates a missing account database, rejects exposed files/symlinks and emits no recipient data. Candidate scanning uses a SQLite iterator and bounds the in-memory send batch. Persistent delivery failures can delay later recipients; monitor exit codes and resolve relay failures.

### 3880 renewal queue fairness
Failed recipients are recorded in a private persistent attempt table before delivery. Unattempted eligible recipients are selected before previously attempted recipients, then oldest attempt first; successful notices remove their attempt entry. A threshold change during processing skips the outdated notice. This avoids one failed recipient blocking the rest of a bounded batch across restarts. Retry scheduling remains operator-controlled; use one worker and a relay with durable idempotency. Attempt records for expired or superseded subscriptions are retained for now.

### Checkout concurrency (3881)
Concurrent requests for the same authenticated account and plan share a single in-flight adapter call. Different account/plan pairs are isolated and the number of pending calls is bounded (default 128). Failed calls release their slot. This is process-local protection only: production adapters still need provider-side durable idempotency, bounded network timeouts, reconciliation, and cross-instance controls. No payment provider is enabled by this change.

### Local billing reconciliation (3882)
Run `node licensing-server/billing-reconcile.mjs /secure/path/accounts.sqlite` from the project root. Exit 0 means the latest internal event snapshots agree with membership state, 2 means inconsistencies were found, and 1 means the audit could not run. The output includes internal account IDs; restrict it to authorized operators. The report is read-only, limited to 100 issue rows by default, and gives the full issue count. Investigate against authoritative payment-provider records before any corrective action. This is not provider reconciliation and does not verify actual payments.

### Operator billing recovery (3883)
Back up the database and verify the trusted event ledger against the payment provider first. Run `node billing-repair.mjs DATABASE` to preview bounded recovery of missing or stale derived membership state. After operator review, use `--apply APPROVAL` with the approval hash returned by the preview. The write transaction rejects changes to the selected evidence or current derived state, or to the batch continuation indicator. Repeat preview and approval for each batch. The hash is a consistency check, not authentication; restrict database access to authorized operators. State newer than the ledger and state without events are left for manual investigation. This tool does not charge customers, verify provider events, or modify the event ledger. Run billing-reconcile.mjs again afterward.

Billing operator tools now require an existing owner-only database and parent directory, including owner-only SQLite sidecars if present. Symbolic paths and hard-linked database files are rejected. Keep the database in a trusted directory; these checks are not a sandbox. `STATE_AHEAD_OF_LEDGER` requires manual investigation and is not automatically repaired.

Build 3886: backup source paths use the same owner-only, non-linked database checks as billing tools; symbolic destination directories are rejected. Repair approvals are bound to the canonical database path and filesystem device/inode, so a copied or replaced database requires a new preview. Keep the database directory private; these checks are not a substitute for provider reconciliation or host security.

Build 3887: encrypted backup keys and archives must be single-link owner-only files on canonical paths. Scheduled backup directories cannot resolve through symlinks; retention skips hard-linked files rather than deleting them. Skipped files can exceed the retention count and require operator review. Use a dedicated private directory; these checks do not protect against a compromised service account.

Build 3888: Scheduled retention excludes the configured key and database paths even when their names match the archive naming scheme. It checks directory identity after snapshot creation and rechecks candidate safety before unlinking. Use a dedicated private backup directory; concurrent external changes are not supported.

Build 3889: private staging startup and preflight reject hard-linked database/key files, symbolic ancestor paths and signing key collisions with SQLite sidecars. Keep all paths under trusted private directories. This does not enable public deployment or live payments.

### Build 3890: signing identity pin
Set `ELITE_SIGNING_FINGERPRINT` to the independently verified lowercase SHA-256 SPKI fingerprint of the intended signing key. Both staging startup and `--check` reject mismatches before opening the database. Existing deployments without the optional pin remain supported; configure it before launch. Port and device limits accept decimal digits only. Payment remains disabled in staging.

### Build 3891: account recovery delivery controls
Verification and password-reset requests reserve a challenge atomically in SQLite, with a 60-second resend cooldown per account and purpose. Concurrent server connections share the same reservation. A failed mail relay delivery still consumes the cooldown; retry after 60 seconds. A successful resend replaces the prior token; account eligibility is rechecked when reserving. This complements, but does not replace, gateway-level abuse controls. No live mail provider or payment integration was tested.

### Build 3892: recovery eligibility
Invalid or expired reset tokens are rejected before scrypt; eligibility is rechecked atomically when consumed. Disabling an account revokes outstanding challenges; already verified accounts cannot consume stale verification tokens.

### 3893 signup verification
A newly created account automatically requests a verification email through the configured relay. Duplicate registrations never trigger a fresh message. Responses remain generic even when delivery fails; explicit resend remains available after the existing cooldown. This does not configure a live relay or remove the need for gateway abuse controls and timing-enumeration mitigation.

### Customer session revocation (3894)
POST /v1/logout-all with a valid Bearer token and JSON object revokes all sessions belonging to the authenticated customer, including the requesting session. Expired or revoked tokens return 401. This does not revoke already-issued offline licenses. Android UI integration is pending.

Build 3895: Android Account & License includes Sign out all online sessions (requires configured HTTPS account service and fresh credentials). Existing offline licenses and device registrations are not revoked.

Build 3896: authenticated POST /v1/account-summary returns membership and registered devices from one SQLite read transaction. Device release retains the existing status field and adds a boolean released result. Older clients remain compatible; updated Android clients fall back to the separate read endpoints on HTTP 404 only.

### Build 3900: opt-in sandbox checkout relay
Private staging can now connect to an operator-owned HTTPS sandbox relay. Configure all of `ELITE_CHECKOUT_MODE=sandbox`, `ELITE_CHECKOUT_ENDPOINT`, `ELITE_CHECKOUT_SECRET` (32–256 URL-safe characters), `ELITE_CHECKOUT_ORIGIN` (canonical HTTPS origin, no trailing slash), `ELITE_SUBSCRIPTION_PRICE`, and `ELITE_LIFETIME_PRICE` (distinct sandbox catalog IDs). Without these settings checkout remains disabled; partial or live-mode configuration fails startup. The relay receives authenticated account ID, server-selected plan and price ID, and `mode: sandbox`, and must return JSON `{"url":"https://configured-origin/..."}`. The operator must ensure that the remote relay uses test-mode provider credentials; the local mode field does not prove remote sandbox behavior. The existing checkout adapter validates the destination. Responses are bounded, redirects prohibited, and errors generic. Preflight reports sandbox configuration without secrets, not remote connectivity. No provider is selected, no native webhook is integrated, and no live payments or automatic entitlements are enabled. Verify the relay and payment provider sandbox before public deployment.

### 3901 sandbox billing receiver
Use a dedicated disposable test database and test signing key. Never expose `/internal/sandbox-billing` through a public gateway. Optional `ELITE_SANDBOX_BILLING_SECRET` is a separate random 32-byte key encoded as 64 hex characters; `ELITE_SANDBOX_BILLING_ACK=test-data-only` and complete sandbox checkout configuration are required. POST raw JSON with `mode: "sandbox"` plus the existing billing snapshot fields; sign the exact bytes using HMAC-SHA256 over timestamp + '.' + raw bytes, supplying `x-billing-timestamp` and `x-billing-signature` headers. Only a trusted adapter may send snapshots after independently verifying provider state and account mapping. No native provider adapter is included. Duplicate or stale events return unchanged. This is not production payment processing.

### Build 3902 subscription lifecycle verification
Signed internal billing snapshots are regression-tested for renewal, stale revisions, duplicate events, exact expiration, reactivation, and revocation. The receiver rejects invalid server clocks before signature processing. Native provider reconciliation is still required.

### Checkout protection (3905)
Private staging rejects checkout for existing active memberships and when membership status is unavailable. Customers should restore existing access. Active-plan upgrades and early renewals require a separate future workflow. This does not replace provider-side idempotency or payment reconciliation.

### Build 3906: concurrent plan protection
One in-flight checkout creation per account per server process; identical plans share the request, different plans receive HTTP 409 checkout_in_progress. Missing membership data returns 503. This is not a durable checkout reservation: sequential requests, other server instances and previously issued links still need provider-side protection and reconciliation.

Build 3907: sandbox staging reuses a successful checkout URL for the same authenticated account and plan for 60 seconds and rejects competing plans during that window. Capacity is bounded and failures are not cached. This is process-local, not durable payment idempotency; relay/provider must still enforce authoritative session expiration and duplicate-payment protection.

### Build 3908: persistent sandbox checkout
The private staging checkout now stores short-lived reservations and validated checkout URLs in the account SQLite database. Processes sharing that database reuse completed links and reject conflicting or in-flight requests. Failed calls retain the reservation until expiry (60 seconds). Keep the database private; checkout URLs are sensitive. Do not treat this as provider-level idempotency or protection after the reservation expires.

### Checkout reservation correlation (3909)
Persistent sandbox checkout calls send the server-generated reservation UUID as `Idempotency-Key` to the operator relay. The relay must enforce provider-level idempotency and reconcile ambiguous outcomes. The UUID changes for a new reservation after expiry; this is not permanent duplicate-charge prevention.

Build 3910: sandbox relay rejects non-HTTPS, credential-bearing and control-character checkout URLs. Concurrent checkout callers receive independent result objects. Origin allowlisting remains enforced by checkout; provider idempotency enforcement is still required.

### Purchase status (3912)
Authenticated POST `/v1/purchase-status` with `{}` reports `MEMBERSHIP_ACTIVE`, `PREPARING`, `LINK_ISSUED`, or `NO_RECENT_CHECKOUT`, plus membership and (when applicable) plan and reservation expiry in epoch milliseconds. It never returns the checkout URL or creates a checkout. A link being issued is not evidence of payment, and no recent checkout is not evidence that payment failed. Only trusted billing events can activate membership. This is a sandbox backend endpoint; Android UI integration and native provider reconciliation are not yet implemented.

Build 3919: checkout and purchase status reject unknown or contradictory membership states. Only NONE, INACTIVE and EXPIRED with active=false may proceed to checkout.

### Build 3920
Checkout authorization is rechecked after the payment relay returns, and signed billing envelopes require valid UTF-8. Issued links are not revoked at the provider by this change; live payment integration remains disabled.
Build 3968 — final milestone 7 of 10: commercial readiness
- Fail closed for lifetime and subscription entitlements when the server clock is invalid or outside the signed-license range.
- Avoid entitlement lookups when the issuer clock is invalid; reject signing if clock moves backward during lookup.
- Validate account ID, plan and price identifiers before contacting the sandbox checkout relay.
- Three new regression tests. All 105 commercial server tests pass; Java source syntax/duplicate preflight: 406 files, zero errors.
- Existing playback unchanged. No actual provider integration, live payments, APK compilation or device testing performed. Full standalone Java regression not rerun.

### Private sandbox 14-day renewal trial (not live payments)

An optional trusted operator catalog replaces the legacy generic sandbox checkout
catalog, without enabling real billing. Keep all existing private staging and sandbox
relay controls. Set `ELITE_TRIAL_CATALOG` to JSON with exactly three keys:
`MONTHLY`, `YEARLY`, and `LIFETIME`. Each has exactly `priceId` (the
sandbox provider price identifier), `amountMinor` (positive integer minor units),
and `currency` (currently USD). These values are deployment configuration, not
final retail price recommendations. Do not set the legacy
`ELITE_SUBSCRIPTION_PRICE` or `ELITE_LIFETIME_PRICE` simultaneously. Partial
configuration, a non-sandbox mode, or duplicate price IDs are rejected. Preflight
still reports paymentEnabled=false. No card data is accepted or stored.

- Authenticated POST `/v1/checkout-offers` with `{}` returns the trusted
  catalog's public terms, explicit price, 14-day trial for eligible new monthly
  and yearly customers, automatic-renewal disclosure, cancellation instruction,
  and current content-bound `offerId`. Lifetime is a one-time payment with no
  trial and no renewal. These are offers; a customer's eligibility and exact
  dates must be confirmed by hosted checkout.
- Display the exact offer and collect affirmative consent before POSTing
  `/v1/checkout` with `{plan,offerId,acceptedTerms:true}`. The server selects
  the price, rejects absent/stale terms and wrong plans, and will not let old
  generic subscription requests bypass the new configuration. Active members
  still restore membership instead of purchasing again.
- The operator-owned sandbox relay receives `trialOffer` alongside the account,
  plan, trusted price ID, sandbox mode, and request idempotency key. Before
  returning a link, it must match the provider's configured price and terms
  and confirm that its hosted page requires affirmative consent and displays
  price, trial end date, conversion and cancellation. Its JSON response must
  include the existing `url` plus `confirmation` echoing the exact offerId,
  plan, amountMinor, currency, billingPeriod, trialDays, autoRenew,
  trialEligibility, and hostedConsentRequired=true. Mismatches are refused.
  For recurring trials, the provider must verify new-customer eligibility;
  if ineligible, refuse this offer rather than silently charge without a trial.
  The hosted page must provide straightforward cancellation before the first
  charge and clear continuing renewal terms.
- Durable reservation identity includes the offerId, so a changed price cannot
  reuse an old hosted link. Purchase status reports the public plan label only.
  The quote identifier is neither payment authorization nor a receipt.
- The relay remains a sandbox contract, not a working production provider
  integration. Creating a link or accepting terms cannot issue a license.
  Actual trial access, renewal, cancellation, refund, and device restoration
  need authoritative provider-confirmed state and trusted event handling.
  Verify hosted eligibility, consent, exact renewal dates, cancellation,
  and webhook replay/duplicate handling using test-mode provider credentials
  before production. Never reuse this staging configuration for live charges.

#### Optional sandbox cancellation and management portal

For trial-mode private staging only, optionally configure all three of
`ELITE_BILLING_PORTAL_ENDPOINT`, `ELITE_BILLING_PORTAL_SECRET`, and
`ELITE_BILLING_PORTAL_ORIGIN` (canonical HTTPS origin). The portal secret must
be separate from checkout and billing event secrets. Authenticated POST
`/v1/manage-billing` with `{}` requests a hosted account-specific portal.
The relay receives the server-authenticated account ID, sandbox mode, and
purpose `manage_or_cancel_subscription`. It must verify the provider account
mapping and provide a portal with an easy way to cancel; respond with
`{"mode":"sandbox","cancelSubscriptionAvailable":true,"url":"https://configured-origin/..."}`.
Untrusted origins, absent cancellation capability, and live mode are refused.
The link itself does not revoke membership or prove cancellation. Only the
provider-confirmed cancellation event may update entitlement state; sandbox
provider integration remains required before setting up a live merchant.

#### Authoritative sandbox trial membership phase

The trusted sandbox billing adapter may send additional snapshot fields
`phase`, `trialStartedAt`, `trialEndsAt` (epoch seconds), and boolean
`autoRenew`. They are accepted only for sandbox events, not customer
requests. A verified HMAC event with `phase:"TRIALING"`, subscription kind,
`active:true`, `paidUntil:0`, a provider-confirmed start not in the future,
and exactly 14 days between start and end grants access only until that
provider-specified end. No local clock or checkout link activates a trial;
the clock can only expire existing access. Trial dates cannot be reset by
a later snapshot. The server distinguishes TRIALING, TRIAL_CANCELED
(autoRenew:false with access until original end), and TRIAL_EXPIRED/TRIAL_ENDED
(no access). Explicit `phase:"TRIAL_ENDED"`, inactive and autoRenew:false,
ends access immediately. A signed subsequent `phase:"PAID"` snapshot
with actual paidUntil is required after renewal; paid subscriptions canceled
for next renewal remain accessible through their verified paid-through time
and report CANCELED. Expiry never creates a payment or entitlement.

Trial membership status reports paidUntil=0, trialStartedAt, trialEndsAt,
autoRenew and phase separately. The existing signed installation license
protocol retains compatibility by using the trial end exclusively as its
access bound (not as evidence of payment); local refresh remains bounded by
seven days and the entitlement end. Existing LEGACY rows remain unchanged
through transactional migration of both ledger and state. Explicit phase
state cannot be overwritten by newer legacy events; stale and replayed
snapshots remain protected. Local repair/reconciliation includes the phase
fields. Reports distinguish trial counts from paid subscriptions and renewal
reminders exclude explicitly canceled paid subscriptions.

The provider adapter must independently verify the actual trial, renewal,
cancellation and account mapping before signing these snapshots. This remains
test-only; no native provider, merchant, or live payment activation is included.
