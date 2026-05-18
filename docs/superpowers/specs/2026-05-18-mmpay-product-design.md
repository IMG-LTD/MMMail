---
name: MMPay Product Design (PRD)
date: 2026-05-18
spec_version: mmpay-prd-v1.1-post-debate
status: ready / passed-multi-agent-debate
target_repository: git@github.com:IMG-LTD/MMPay.git
target_audience: maintainer / contributor / MMMail integrator / external auditor
based_on:
  - docs/mmpay-open-source-spec.md (mmpay-v0.1)
  - docs/v22-ga-closure-spec.md (ga-v3.0)
  - docs/v22-external-evidence-checklist.md
  - docs/v22-open-source-commercial-spec.md (oss-comm-v1.97)
  - docs/billing/private-billing-evidence-template.md
  - docs/billing/webhook-signature.md
  - docs/commercial/pricing-boundaries.md
  - docs/xin.md (execution playbook)
locked_decisions:
  positioning: B-revised (MMMail-first gateway with universal SPI; second upstream is post-v1.0.0)
  user_persona: B (small team, 1 eng + 1 ops/finance)
  ui_neutrality: A-strict (UI brand-neutral; integrations menu data-driven; no `Soybean`/`MMMail` strings outside narrowly-scoped allowlist)
  backend_foundation: B (pig single-jar trim — auth/upms reused, gateway/register dropped)
  tenancy: A-with-tenant-id-shim (single tenant; schemas carry nullable `tenant_id` defaulted to a constant for forward-migration safety)
  acceptance: B (v2.2 full GA double-green + MMPay v1.0.0 GA tag)
  external_dependency_mode: B (twin-track: 80% local, evidence requires real creds)
  audit: B-strong (append-only stream + DB-level revoke UPDATE/DELETE + per-row HMAC chain + per-action allowlist schema)
  credentials: B-strict (env var primary; kms:// parses but v1.0.0 ships only env:// resolver; UI shows reference + fingerprint only; webhook-out HMAC secrets follow same rule; user passwords are explicitly carved out)
  release: B-cadenced (P1..P4 → v0.x.0 previews; P5 → v1.0.0-rc.N {N defined} → v1.0.0)
debate_resolution_log: §15
---

# MMPay Product Design (PRD)

This PRD covers the full product arc for `IMG-LTD/MMPay` from current
`v0.2.0` scaffold to `v1.0.0` GA, organized as five phases (P1–P5). It is the
product-level companion to `docs/mmpay-open-source-spec.md`. Each phase will
later receive its own implementation spec.

## 0. Summary

MMPay is a self-hosted, open-source payment gateway. It is positioned as a
*MMMail-first gateway with a universal SPI*: MMMail is the v1.0.0 upstream of
record, and the SPI / contract tests / governance are already shaped so a
second upstream consumer can land in v1.x without breaking changes. MMPay does
not hold any merchant secret material and does not issue any upstream
product's license. The admin UI is fully brand-neutral; MMMail appears only
inside `Integrations / Webhook Upstreams`, which is data-driven.

- **What:** Self-hosted payment gateway. Stack: Spring Boot + pig (trimmed
  single-jar) + soybean-admin (brand-de-scaffolded).
- **Who:** Small team (one engineer + one ops/finance), single tenant, multiple
  merchants, multiple channels.
- **Won't do in v1.0.0:** Sign upstream licenses (governance §11), hold key
  material, brand the UI to MMMail, ship a second provider beyond Huifu, ship
  a `kms://` resolver implementation (URI parses but fails fast), ship
  multi-tenant runtime (the `tenant_id` column exists for migration safety
  only).
- **Done when:** MMMail repo `scripts/validate-v22-external-evidence.sh`
  exits `0` with marker `v2.2 external evidence markers are complete`,
  **and** MMPay repo `scripts/validate-e2e-evidence.sh` passes,
  **and** MMPay `scripts/validate-image-digest-evidence.sh` (new in P5)
  passes, **and** MMPay `v1.0.0` GA tag with image-digest evidence is
  published.

## 1. Vision and Non-Goals

### 1.1 Vision

A small operations team can stand up MMPay on their own infrastructure, attach
their own real provider credentials by reference (env var only in v1.0.0),
configure merchants and channels, accept real money, surface real refunds,
emit signed webhooks to upstreams, and produce reproducible external evidence
sufficient for a release audit. They never paste a private key into the UI.
Default UI surfaces never carry the substring `MMMail` or `Soybean`.

### 1.2 Non-Goals (v1.0.0)

- Not a checkout product. MMPay does not host hosted-payment-page templates,
  does not own end-customer accounts, does not produce invoices.
- Not a billing product. Subscription-state, plan, edition, seats, and
  features all live upstream. MMPay only emits `payment-fact` events.
- Not a license issuer. License signing is an IMG-LTD vendor process.
- Not multi-tenant at runtime. One MMPay deployment serves one organization.
  (Schema reserves nullable `tenant_id` for forward-migration safety only;
  see §6.7.)
- Not multi-front-end. The bundled UI is the only first-party UI surface.
  Programmatic access is via the REST admin API authenticated as a service
  principal (§2.1).
- No second-provider rollout in v1.0.0. The adapter SPI ships with
  `AbstractProviderCallbackContractTest` (§6.5); shipping a second adapter is
  v1.x.
- No `kms://` resolver implementation in v1.0.0. The URI parses; resolution
  fails fast with a clear log line; landing a resolver is v1.1.0.

## 2. Users and Scenarios

### 2.1 Roles

The shipped RBAC ships **four user roles + one service principal kind** in
v1.0.0:

| Role / kind     | Reads                                   | Writes                                     |
| --------------- | --------------------------------------- | ------------------------------------------ |
| `admin`         | everything                              | merchants, channels, integrations, RBAC    |
| `ops`           | merchants, payments, refunds, audit     | refund actions, webhook re-dispatch, retry |
| `finance`       | payments, refunds, reconciliation, audit | reconciliation acknowledgement only        |
| `auditor`       | audit, payments (read-only)             | nothing                                    |
| `service` (kind)| at most one user-role's surface         | rotated via `client_credentials` only      |

Service principals are issued only via `client_credentials` grant. They appear
in audit with `actor_kind = service` and a stable `client_id`. They cannot be
assigned `admin` (RBAC change is human-only). There is no `merchant`
self-service role; merchants are configured by `admin` or `ops` on behalf of
business agreements.

### 2.2 Hero Scenarios

| Scenario | Persona | What happens |
| --- | --- | --- |
| First-day setup | engineer | Boots MMPay via docker-compose, follows the **first-run wizard** (§5.0) to set bootstrap credentials, lands on a guided dashboard that prompts "Create your first merchant", configures one merchant + one Huifu channel by referencing env-injected credentials. |
| First sandbox payment | engineer | Triggers a sandbox payment-intent via REST, watches the payment list update, sees outbound webhook delivery to a configured upstream. |
| First refund | ops | Opens a paid payment in the UI, issues a partial refund, sees status transition and webhook re-delivery. |
| Daily reconciliation | finance | Opens reconciliation view for yesterday, acknowledges the report. |
| Webhook outage triage | ops | Sees red badge on outbound webhook, opens delivery log, manually re-dispatches a failed delivery; for a 24h+ upstream outage uses the **bulk re-dispatch panel** (§6.5) with rate-limit. |
| External audit window | auditor | Reads `audit_event` table via UI, filters by actor / target / time range, exports a CSV with PII redacted at export-time per §6.4.3 redaction policy. |

## 3. Design Principles

1. **Brand neutrality (enforced).** Default navigation, default dashboard,
   default settings, default login page, default footer, default theme
   presets, default watermark placeholders, and **all locale catalogs**
   contain no occurrence of `MMMail` or `Soybean`. The only exception is the
   `Integrations / Webhook Upstreams` section, where each upstream's display
   name is data-driven from the `integration` row's `display_name` column;
   the literal `mmmail` may appear only inside that row's data and inside
   `LICENSE` / `NOTICE` / `UPSTREAM.md`. Enforced by
   `scripts/governance/brand-neutrality-scan.sh` in CI (P1 acceptance).
2. **No-secret-in-repo, no-secret-in-UI (extended).** Credentials enter only
   via env var (v1.0.0) or, in v1.1.0+, a registered `kms://` resolver. UI
   displays the reference path and a fingerprint (defined in §6.3). The UI
   form for credentials never accepts a raw key. This rule covers: provider
   credentials, outbound-webhook HMAC secrets, license-relay vendor auth
   tokens, and any secret introduced by future adapters. **Carve-out:** user
   account passwords are credentials of the UI itself, not of integrations,
   and are accepted by the user-management form. They are stored as bcrypt
   hashes and never written to `audit_event.details_json` (§6.4).
3. **No upstream business knowledge (statically enforced).** MMPay never
   reads or writes `edition / seats / features / issuedAt / expiresAt`. The
   outbound webhook contract test enforces dynamic rejection of these five
   fields. **Paired static gate:** repo-wide source scan rejects these five
   tokens anywhere under `mmpay-webhook-out/` and any class implementing
   `OutboundWebhookSerializer`. Both gates are P1 governance contracts.
4. **License relay is opaque (layered defense).** `mmpay-license-relay`
   forwards bytes vendor → upstream. It does not deserialize, log payloads,
   persist payloads, classify content, or share its HTTP client with any
   other module. Defenses (§6.6): (a) ArchUnit module rule restricting
   dependencies, (b) module dependency deny-list (no Jackson / SnakeYAML /
   protobuf), (c) private `HttpClient` instance, (d) static AST scanner over
   forbidden call shapes, (e) negative tests asserting the scanner catches
   planted leak mutations, (f) governance scanner config under
   `governance/` with CODEOWNERS gating changes.
5. **Evidence requires reality.** Any path that produces an evidence file
   (image digest, e2e renderer, OIDC live, private-billing) requires real
   external dependencies. Mock providers, self-signed licenses, and `none`
   provider configurations are statically rejected at evidence build time.
   Vendor reference fields (`License signing key location`, etc.) are
   pattern-validated to reject known-local shapes (`file://`, `~`, `./`,
   `localhost`, `127.0.0.1`).
6. **Audit is a first-class subsystem (DB-enforced).** Every operator write,
   payment state transition, webhook in/out delivery decision, and license
   relay forwarding appends an immutable audit event. The
   `mmpay_audit_event` table:
   (a) is created with `REVOKE UPDATE, DELETE` on the application's DB role,
   (b) carries a per-row `prev_row_hash` HMAC chain seeded by a
   deployment-scoped key (`MMPAY_AUDIT_HMAC_KEY`),
   (c) accepts `details_json` only against a per-action registered allowlist
   schema. CI lint blocks any new audit emit that references an unregistered
   action or a forbidden key name (`password|secret|key|token|signature|hash|cert|pem|license_payload`).
7. **Operate before extending.** No second provider, no second resolver, no
   multi-tenant runtime in v1.0.0. The SPI is documented and contract-tested;
   new adapters land in subsequent minor releases.

## 4. System Composition

```
+-------------------------------------------------------------+
|  MMPay (single JVM + bundled admin UI in one container)     |
|                                                             |
|  +-----------+  +-------------+  +-----------+              |
|  |  Auth     |  |  Admin API  |  |  Audit    |              |
|  |  (pig     |  |  (REST)     |  |  (append- |              |
|  |   trim)   |  |             |  |   only +  |              |
|  |           |  |             |  |   HMAC    |              |
|  |           |  |             |  |   chain)  |              |
|  +-----+-----+  +------+------+  +-----+-----+              |
|        |               |               |                    |
|  +-----v---------------v---------------v----+               |
|  |          Gateway Core (domain)           |               |
|  |  Merchant / Channel / PaymentIntent /    |               |
|  |  Transaction / Refund / Reconciliation   |               |
|  +-----+----------+--------------+----------+               |
|        |          |              |                          |
|  +-----v---+  +---v-----+  +-----v---------+                |
|  | Adapter |  | Webhook |  | License Relay |                |
|  | Huifu   |  | Out/In  |  | (opaque pipe, |                |
|  |         |  |         |  |  isolated     |                |
|  |         |  |         |  |  HTTP client) |                |
|  +---------+  +---------+  +---------------+                |
+-------------------------------------------------------------+
                |              |               |
                v              v               v
         +-------------+  +-----------+  +--------------------+
         | Huifu APIs  |  | Upstreams |  | Vendor License     |
         | (live/sand) |  | (webhook  |  | Issuer (private,   |
         |             |  |  consumers|  |  out of repo)      |
         +-------------+  +-----------+  +--------------------+
```

### 4.1 Subsystems

1. **Auth & RBAC** — pig auth + upms, trimmed. OAuth2 password / refresh /
   client_credentials. Single-jar deployment. No Nacos, no pig-gateway, no
   pig-register.
2. **Gateway Core** — domain model + state machines.
3. **Adapter layer** — SPI module + Huifu adapter +
   `AbstractProviderCallbackContractTest` base class (§6.5).
4. **Webhook out/in** — Out: signed delivery to configured upstreams with
   retry, dead-letter, audit, **and bulk re-dispatch** with rate limit. In:
   signed receive from providers (Huifu callback) with idempotency,
   timing-safe signature verification, replay rejection, and audit on every
   decision.
5. **License relay** — Opaque byte forwarder; vendor → upstream consumer.
   Defenses described in Principle 4 and §6.6.
6. **Audit** — append-only event stream with DB-level revoke + HMAC chain
   (§6.4).
7. **Admin UI** — soybean-admin scaffold, brand-de-scaffolded (§3.1) with
   data-driven Integrations menu.

## 5. Phase Roadmap

### 5.0 Cross-phase: First-Run Experience

Every phase landing must keep the first-run path usable:

- Empty-state copy on every section (`No merchants yet — Create your first
  merchant`) with a single primary CTA aligned to the persona's next step.
- Bootstrap landing page (`/setup`) when `MMPAY_BOOTSTRAP_ADMIN_USERNAME` /
  `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH` are unset, instead of a 500.
- Onboarding stepper visible to a freshly-bootstrapped admin until their
  first merchant + first channel + first integration are created.

### P1 — Foundation (target tag `v0.3.0`)

- pig auth + upms trim into single JAR.
- Four user roles + one service principal kind.
- `mmpay_audit_event` table + DB-level UPDATE/DELETE revoke + HMAC chain.
- Bootstrap admin via env var (create-if-missing only; subsequent boots do
  not upsert; see §6.1).
- Brand-neutrality scanner in CI.
- KMS reference URI parser (`env://NAME` resolves; `kms://...` parses but
  fails fast with a logged "no resolver registered for scheme" line).
- First-run experience scaffold (§5.0).
- i18n locale-contract test (§9.1).

**Acceptance:** P1 spec contract tests pass; brand-neutrality scanner clean;
audit chain verifier reports `chain ok`; first-run wizard renders on a fresh
DB; v0.3.0 image built; no evidence file required at this phase.

### P2 — Merchants and Channels (target tag `v0.4.0`)

- Merchant CRUD; channel CRUD; provider credential reference binding (env://
  in v1.0.0).
- Fingerprint display (§6.3) + reference path display; raw values never
  accepted by UI.
- Audit emits on create / update / disable.

**Acceptance:** P2 spec contract tests; create-merchant and create-channel
flows usable end-to-end via UI by an `admin`; v0.4.0 image built.

### P3 — Payment Lifecycle (target tag `v0.5.0`)

- Payment-intent + refund + reconciliation domain services + REST.
- Webhook out (with retry, dead-letter, **bulk re-dispatch + rate limit**).
- Webhook in (with `AbstractProviderCallbackContractTest`).
- Reconciliation acknowledgement workflow.

**Acceptance:** P3 spec contract tests; sandbox payment lifecycle visible
end-to-end in UI; webhook out/in evidenced against a local listener; v0.5.0
image built.

### P4 — License Relay & MMMail Integration (target tag `v0.6.0`)

- License relay opaque forwarder with layered defenses (§6.6).
- `Integrations / Webhook Upstreams` page; an entry whose `display_name` is
  `mmmail` is the first row.
- e2e evidence renderer / validator hardened (§10.4).

**Acceptance:** P4 spec contract tests; vendor-signed demo license relay
round-trip on a real signed payload (no mock); v0.6.0 image built.

### P5 — Operations Closure & Trustworthy Release

- v1.0.0 release-candidate cadence (§5.1).
- Image digest evidence template tailored to MMPay single-image
  (`docs/release/mmpay-image-digest-evidence-template.md`).
- `scripts/validate-image-digest-evidence.sh` consumes that template and
  matches `sha256:[0-9a-f]{64}`.
- Backup / restore drill content (§9.4).
- Bootstrap-admin compromise runbook (§9.5).
- KMS-down degraded-startup mode (§9.6).

**Acceptance:** §10 terminal gates.

### 5.1 Release-Candidate Cadence (P5)

- v1.0.0-rc.1 ships when all P1–P4 acceptance is green and §10 gates 1, 2 are
  satisfied.
- Each subsequent rc is permitted only on a documented blocker: failing gate,
  vendor-delivery delay, or auditor finding. Each rc references the previous
  rc's blocker.
- A botched rc is *not* deleted (immutable digest); a follow-up rc supersedes
  it. The "binding" rc for MMMail's evidence is the rc explicitly named in
  the MMPay e2e evidence file under `Binding RC tag:`.
- v1.0.0 is promoted from the last green rc by re-tagging that rc's commit
  as `v1.0.0`. No commits land between binding-rc and v1.0.0.

## 6. Cross-Phase Contracts

### 6.1 Auth & RBAC

- pig OAuth2 schema reused; `oauth_client_details`, `sys_user`, `sys_role`,
  `sys_user_role`, `sys_role_menu` retained.
- Bootstrap admin: `MMPAY_BOOTSTRAP_ADMIN_USERNAME` +
  `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH` (bcrypt). On first boot **and only
  if no admin row exists**, the admin is created. Subsequent boots do **not**
  re-upsert. If either env var is unset on a fresh DB, the JVM serves a
  `/setup` landing page (no API access; structured log line emits).
- The bootstrap hash env var is registered as a sanitized key in
  `/actuator/env` and is forbidden from `audit_event.details_json` by the
  audit allowlist gate (§6.4).
- Subsequent admin password rotation goes through the authenticated admin
  API and emits `audit_event(action=rbac.user.rotate-password, ...)`.
- Service principals: `client_credentials` only; cannot hold `admin`; appear
  with `actor_kind = service` in audit.
- Recommended bootstrap path documented in §9.5 is a *one-time-token bootstrap
  script* that interactively prompts for username + password, generates the
  bcrypt hash, writes it to a host file or k8s secret, and is then deleted.

### 6.2 Multi-Merchant Multi-Channel (with tenant_id shim)

- Domain entities: `Merchant` 1—* `Channel`. `Channel` references one
  `Provider` (huifu).
- Schemas carry `tenant_id BIGINT NULL` defaulted to constant `1` for v1.0.0.
  No UI surface consumes `tenant_id`. Constant is documented; future
  multi-tenant migration is additive (column already present).
- Channel binding to a provider credential is by reference URI, not value.

### 6.3 Credentials & KMS Reference

- Reference URI scheme:
  - `env://NAME` — resolved at use-time from process env.
  - `kms://<scheme>/<path>` — parses; v1.0.0 has no registered resolver and
    fails fast at startup with log line `kms-resolver-not-registered`.
- Fingerprint definition (single source of truth):
  > `fingerprint = first 8 lowercase hex chars of sha256(material_bytes)`
  Used in UI and audit `details_json` consistently.
- UI shows `reference_uri` + `fingerprint`; never displays raw bytes.
- The reference URI parser rejects shell metacharacters, path traversal
  (`..`), and any URI with non-allowlisted scheme.

### 6.4 Audit Stream

#### 6.4.1 Schema

```
mmpay_audit_event(
  id BIGINT PK,
  ts TIMESTAMPTZ NOT NULL,
  actor_kind TEXT NOT NULL CHECK (actor_kind IN ('user','service','system')),
  actor_id TEXT NOT NULL,
  action TEXT NOT NULL,                  -- e.g. 'merchant.create'
  target_type TEXT,
  target_id TEXT,
  request_id TEXT,
  before_hash TEXT,                      -- HMAC-SHA256
  after_hash TEXT,                       -- HMAC-SHA256
  details_json JSONB,                    -- per-action allowlisted schema
  prev_row_hash TEXT NOT NULL,           -- HMAC chain
  row_hash TEXT NOT NULL,                -- HMAC of (id || ... || prev_row_hash)
  tenant_id BIGINT
);
```

#### 6.4.2 DB-level enforcement

- `REVOKE UPDATE, DELETE ON mmpay_audit_event FROM mmpay_app;` migration
  ships in P1.
- `mmpay_audit_chain_verify()` SQL function ships in P1; P5 runbook calls it
  during backup-restore drill.

#### 6.4.3 details_json policy

- Per-action allowlist schema registered at module init.
- CI lint scans audit emit sites for keys matching
  `(password|secret|key|token|signature|hash|cert|pem|license_payload)` and
  fails build.
- `before_hash` / `after_hash` are `HMAC-SHA256(MMPAY_AUDIT_HMAC_KEY,
  canonical_json)`.
- CSV export performs a second-pass redaction over `details_json`: PII
  fields (`email`, `phone`, `merchant_legal_name`) are masked
  (`first_char + ***`); numeric fields (`amount_minor`, `currency`) pass
  through; reference URIs pass through; fingerprints pass through. Mask
  policy is registered alongside the per-action schema.

### 6.5 Webhook Out/In

#### 6.5.1 Outbound

- Header name: **`X-MMPay-Signature: v1=<hex>`** (vendor-neutral default).
- Per-integration `legacy_header_alias` field on the `integration` row
  permits an additional aliased header (e.g., `X-MMMail-Billing-Signature`).
  When set, both headers are emitted; recipients accept either.
- MMMail's integration row in v1.0.0 sets `legacy_header_alias =
  X-MMMail-Billing-Signature` for compatibility with
  `docs/billing/webhook-signature.md`.
- Retry: exp jitter back-off, max 8 attempts, with **bulk re-dispatch panel**
  for `ops`:
  - Filter by `integration`, `delivery_status=dead_letter`, `created_at`
    range.
  - Bulk dispatch is rate-limited (`MMPAY_WEBHOOK_BULK_DISPATCH_RPS`,
    default `5`).
  - Audit emits one event per re-dispatch.
- HMAC secret follows §6.3 reference rule (env://).

#### 6.5.2 Inbound

- Per-provider adapter must extend `AbstractProviderCallbackContractTest`,
  which asserts:
  1. Missing-key → fail-closed (no silent allow).
  2. Wrong-signature → 401 + `audit(action='callback.signature.reject')`.
  3. Replay (same `provider_event_id`) → idempotent state, single audit.
  4. Stale-timestamp → reject (configurable window, default 5 min).
  5. Body-tamper → reject.
  6. Timing-safe compare (`MessageDigest.isEqual` or equivalent;
     enforced by ArchUnit ban on `String.equals` for `signature` vars).
- CI gate: no adapter ships without extending this base class.

#### 6.5.3 Five-field rejection (governance)

- Dynamic test rejects `edition / seats / features / issuedAt / expiresAt`
  from outbound payload.
- **Static gate** (paired): repo-wide regex scan over
  `mmpay-webhook-out/**` and any class implementing
  `OutboundWebhookSerializer` rejects the five tokens. Both gates run in CI;
  removing either is a CODEOWNERS-blocked change under
  `governance/CODEOWNERS`.

### 6.6 License Relay (governance §11.4 alignment)

- Single module `mmpay-license-relay` with isolated `HttpClient`.
- ArchUnit rule: module may depend only on `java.net.http`, `java.nio`,
  `java.util.concurrent`, `slf4j-api`. No other module's HTTP client may be
  reused.
- Dependency deny-list (Maven enforcer rule): no transitive Jackson,
  SnakeYAML, protobuf, gson, MOXy.
- AST scanner forbids: any logger call whose argument expression includes
  `payload`, `MessageDigest.update(payload)`, `new String(payload, ...)`,
  `Files.write(*, payload, *)`, `payload.toString()`. Scanner config under
  `governance/relay-ast-scan/`; CODEOWNERS blocks edits without a
  security-team reviewer.
- Negative tests: planted-mutation tests (`relay-leak-mutation-tests/`) that
  introduce a deliberate leak path and assert the scanner / ArchUnit /
  enforcer catches it.
- Audit on relay: `audit_event(action='relay.forward.{ok|fail}',
  details_json={vendor_ref_uri, content_length, content_hash_first8})`. No
  payload bytes ever touch logs or DB.
- Vendor authentication: mTLS or signed bearer token, configured by
  reference URI per §6.3. No raw token accepted by UI. Concrete mechanism
  decided in P4 spec.

### 6.7 Tenant_id Forward-Migration Shim

- All payment-domain tables and `audit_event` carry `tenant_id BIGINT NULL`.
- Migration `Vxxx__add_tenant_id_shim.sql` defaults all rows to
  `tenant_id = 1`.
- No UI surface and no REST endpoint reads or writes `tenant_id` in v1.0.0.
- This is a non-binding hint to v2.x multi-tenant migration; v1.0.0 ignores
  the column.

## 7. Data Flow

### 7.1 Payment happy path

```
upstream -> POST /api/v2/payment-intents
         -> auth (RBAC=ops or service)
         -> gateway-core: validate merchant+channel, persist PaymentIntent (PENDING)
         -> adapter-huifu: prepare signed request (env-resolved key)
         -> adapter-huifu: HTTP -> huifu live/sandbox
         -> store provider response
         -> audit(action='payment-intent.create', actor_kind=...)
         -> respond
```

### 7.2 Provider callback

```
huifu -> POST /api/callbacks/huifu
      -> verify signature (timing-safe, fail-closed if key unset)
      -> if invalid: 401 + audit(action='callback.signature.reject')
      -> idempotency check on provider_event_id (replay → single audit)
      -> stale-timestamp check (default 5 min window)
      -> persist Transaction; transition PaymentIntent
      -> audit(action='callback.accept')
      -> webhook-out: enqueue delivery to configured upstreams
      -> respond 200
```

### 7.3 Outbound webhook

```
queue -> attempt #1 (HMAC-signed; X-MMPay-Signature plus optional alias)
      -> upstream 2xx? success: delivery_log, audit(deliver.ok)
      -> upstream non-2xx? scheduler back-off (exp jitter)
         -> attempt #2..#N (max=8) -> final failure -> dead_letter
      -> ops manual single-row re-dispatch -> new delivery_log row, attempt=1
      -> ops bulk re-dispatch (rate-limited) -> emits one audit per row
```

### 7.4 License relay

```
vendor -> POST /api/license-relay (mTLS or signed bearer)
       -> opaque bytes received (no parse)
       -> isolated HttpClient -> upstream consumer URL
       -> success: audit(relay.forward.ok, details={vendor_ref_uri,
                          content_length, content_hash_first8})
       -> failure: audit(relay.forward.fail, details={...same shape...,
                          err_code})
       -> respond
```

## 8. Failure & Recovery

| Scenario | Detection | Response |
| --- | --- | --- |
| Provider down (huifu) | adapter timeout / 5xx | mark PaymentIntent `provider_unreachable`; UI shows banner; webhook-out unaffected for unrelated payments |
| Provider callback signature mismatch | inbound endpoint | 401; audit `callback.signature.reject`; no state mutation |
| Webhook upstream 4xx/5xx | delivery scheduler | retry with jitter; dead-letter after 8; **bulk re-dispatch** UI when upstream recovers |
| 24h+ upstream outage | ops dashboard red badge | bulk re-dispatch panel; rate limit prevents reconnect-DDoS |
| KMS / env reference unresolvable at runtime | adapter call | fail the operation; audit reason; UI banner with reference path; no fallback |
| KMS / env reference unresolvable at startup | startup probe | **degraded-startup mode** (§9.6): JVM stays up, UI loads `/setup` for `admin` only; no payment APIs accept traffic; clear log + UI banner |
| Bootstrap admin env vars unset on fresh DB | startup probe | `/setup` landing; payments / refunds / webhooks all closed |
| Bootstrap admin compromised (hash leaked) | external | runbook §9.5: rotate via authenticated API; new hash gated on existing-admin login; old session revoked |
| License-relay vendor unreachable | relay module | 503 to vendor caller; audit `relay.forward.fail`; no payload disclosure |
| Audit chain corrupt | `mmpay_audit_chain_verify()` | alert; backup restore drill (§9.4) |

Backups: PostgreSQL nightly logical dump + WAL archival; Redis idempotency-store
included in nightly snapshot; both restored together to reconstruct in-flight
payment state. Drill content defined in §9.4.

## 9. Quality Attributes

### 9.1 i18n

- v1.0.0 ships `zh-CN` + `en-US`. `zh-TW` is post-v1.0.0.
- All user-visible strings use `$t(...)`; raw Chinese / English in templates
  is rejected by `tests/locale-contract.test.mjs` (P1 acceptance).
- Locale catalogs are part of the brand-neutrality scanner (§3.1): no
  occurrence of `MMMail` or `Soybean` in any locale message catalog outside
  the data-driven Integrations row.

### 9.2 Accessibility

- Targets WCAG 2.1 AA for the four shipped pages: `dashboard`, `payments`,
  `audit`, `setup`. Manual a11y review in P5; not a CI gate.
- Keyboard navigation for all primary actions (create-merchant,
  create-channel, refund, ack-reconciliation, bulk-redispatch).
- Color tokens chosen so red/green status badges have non-color
  affordances (icon + text).

### 9.3 Observability

- `/actuator/health` (liveness + readiness).
- Prometheus metrics: payment-intent counters by status, webhook-out attempt
  counters, callback signature reject counter, audit-chain length, KMS
  resolver latency.
- Structured logs (JSON); request_id propagated across audit + logs.

### 9.4 Backup-Restore Drill (P5 acceptance content)

- DB nightly logical dump + WAL archival; restore to a clean DB; run
  `mmpay_audit_chain_verify()`; assert `chain ok`.
- Redis snapshot restored alongside; replay last 24h of provider callbacks
  must be a no-op (idempotency).
- SLO: restore-to-ready ≤ 30 min on the documented sample dataset.
- Acceptance: drill executed and recorded in `docs/ops/backup-restore.md`
  with a real timestamp and operator name.

### 9.5 Bootstrap Admin Compromise Runbook (P5 acceptance content)

- Detection: `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH` exposed externally.
- Response sequence:
  1. Confirm there is at least one other reachable `admin` session.
  2. Rotate via authenticated admin API; new hash takes effect immediately;
     old sessions revoked.
  3. If no other admin session exists, bring up a maintenance container with
     `MMPAY_MAINTENANCE_RESET=true` and the new hash; the maintenance image
     re-creates the admin if and only if the existing admin's last-login
     `> 30d` AND the maintenance flag is set; otherwise refuses.
  4. Post-incident: rotate `MMPAY_AUDIT_HMAC_KEY`? **No** — rotating breaks
     the chain; instead, document the incident in the audit table as a
     `system` actor entry.

### 9.6 KMS-Down Degraded-Startup Mode

- Trigger: a credential reference fails to resolve at startup probe.
- Behavior: JVM stays up; UI loads `/setup` and `/audit` for `admin` only;
  payment / refund / webhook APIs return `503 service-credentials-unresolved`
  with an audit entry; the UI banner names the failing reference URI and
  fingerprint.
- Escape: admin updates the channel's `credential_reference` to a new
  reference URI through the authenticated UI; on next callback the
  resolver retries.
- This mode never accepts a raw key as recovery input.

## 10. Acceptance Gates

### 10.1 MMMail repo

`scripts/validate-v22-external-evidence.sh` exits `0` with marker
`v2.2 external evidence markers are complete`. The verifier additions for
the MMPay handover (P4 spec) read:

- `Public MMPay GA tag: v1.0.0`
- `Public MMPay GA commit SHA: <40-char hex>`
- `Public MMPay backend image digest: sha256:<digest>`

These three fields do not extend the same-SHA equivalence class for MMMail
internal evidence; they are *cross-repo* references, not equality
constraints.

### 10.2 MMMail-side same-commit binding (clarification)

- MMMail's internal same-commit binding (OIDC live ↔ image digest ↔
  private-billing) is unchanged.
- MMPay e2e evidence references its own MMPay GA commit SHA; equality with
  MMMail SHA is not required and never enforced.

### 10.3 MMPay repo

- `MMPay Images` workflow has a successful run for the GA commit.
- `docs/release/mmpay-image-digest-evidence.md` exists, derived from
  `docs/release/mmpay-image-digest-evidence-template.md` (single-image
  template authored in P5; not a copy of MMMail's template).
- `scripts/validate-image-digest-evidence.sh` matches `sha256:[0-9a-f]{64}`
  for `mmpay-app`, run URL is reachable, commit SHA matches the GA tag.
- `scripts/validate-e2e-evidence.sh` passes.
- `scripts/governance/brand-neutrality-scan.sh` passes.

### 10.4 MMPay e2e evidence renderer

- `scripts/render-e2e-evidence.sh` reads operator-asserted markers (provider
  env, vendor reference, signed-license file path) and writes
  `docs/release/e2e-evidence.md`.
- `scripts/validate-e2e-evidence.sh` rejects any of:
  - `provider_environment ∈ {none, mock}`.
  - `License signing key location` containing `file://`, `~`, `./`,
    `localhost`, `127.0.0.1`.
  - any field containing the substring `mock`, `self-signed`, `dummy`.
  - missing `Binding RC tag` link to a valid `v1.0.0-rc.N` ref.

### 10.5 Tags & Releases

- `v1.0.0` GA tag pushed.
- `MMPay Images` workflow run on GA tag is referenced in image-digest
  evidence.
- GitHub Release page published with notes pointing to all three evidence
  files (e2e, image digest, brand-neutrality scanner output).

## 11. Risk & External Dependency Matrix

| Risk | Owner | Trigger | Mitigation |
| --- | --- | --- | --- |
| Huifu sandbox merchant onboarding delayed | business + eng | week 0 | Twin-track per `xin.md`; local 80% continues |
| Vendor demo signed license delayed | IMG-LTD vendor | weeks 0–2 | P4 e2e evidence is the only blocker; P1–P3 unaffected |
| pig auth/upms trim larger than estimated | eng | P1 | scope-cut: defer non-essential pig screens; ship trimmed login + RBAC table only |
| Image digest evidence template drift from MMMail | eng | P5 | MMPay owns its single-image template |
| Auditor-reviewer challenge on chain integrity | eng | P5 | DB-level revoke + HMAC chain + verify SQL function |
| Single-vendor (Huifu) outage in v1.0.0 | ops | post-GA | second adapter in v1.x; runbook flags this as a single-vendor risk acknowledged in v1.0.0 release notes |
| Operator regrets single-tenant assumption | product | post-GA | `tenant_id` shim (§6.7) keeps migration additive |
| Botched RC creates permanent immutable digest | release | P5 | rc cadence policy (§5.1); binding RC named in evidence |
| Brand neutrality regression by future PR | repo governance | ongoing | `brand-neutrality-scan.sh` in CI + governance/CODEOWNERS gate |

## 12. Relation to Existing Documents

- `docs/mmpay-open-source-spec.md` (mmpay-v0.1) — this PRD operationalizes
  §2, §3, §6, §11 into phased deliverables. §11 governance (license relay
  boundary, five-field rejection, no-license-issuance) is preserved and
  hardened.
- `docs/v22-ga-closure-spec.md` — this PRD's §10 is the MMPay-side mirror
  of MMMail's verifier expectations. Header neutrality (§6.5.1) is a
  divergence the GA closure spec must accept; alias compatibility preserves
  the on-the-wire MMMail header.
- `docs/v22-external-evidence-checklist.md` — MMPay GA tag + image digest
  + e2e evidence are the three new external markers MMMail's verifier
  consumes (§10.1).
- `docs/billing/webhook-signature.md` — header alias compatibility is the
  vehicle. The MMMail repo's signature.md does not need to change.
- `docs/xin.md` — twin-track execution map; this PRD inherits its weekly
  unlock order.

## 13. Open Questions Punted (Documented)

1. Second adapter (Stripe / Alipay / WeChat Pay) — out of v1.0.0; SPI
   shape revisited in v1.1 spec.
2. `kms://` resolver implementation — out of v1.0.0; v1.1.0 first concrete
   resolver TBD (`aws-ssm`, `vault`, or `gcp-sm`).
3. WCAG 2.1 AA full audit (manual review, not CI gate) deferred to v1.x.
4. Multi-tenant runtime — `tenant_id` shim only; runtime in v2.x.
5. Five preview tags vs. fewer — kept as five for auditable cadence; can
   be revisited in v1.x retrospective.

## 14. Per-Phase Spec Sequence

After this PRD lands, specs are written in this order, each going through
the same multi-agent debate cycle:

1. `2026-05-18-mmpay-p1-foundation-spec.md` — pig trim, RBAC including
   service principal, audit table with HMAC chain, brand-neutrality
   scanner, KMS reference parser (env:// only), first-run wizard,
   locale-contract test. **First spec drafted in this delivery.**
2. `2026-06-XX-mmpay-p2-merchant-channel-spec.md` — merchant + channel
   CRUD, provider credential reference binding.
3. `2026-06-XX-mmpay-p3-payment-lifecycle-spec.md` — payment-intent +
   refund + reconciliation + webhook out (with bulk re-dispatch) + webhook
   in (with `AbstractProviderCallbackContractTest`).
4. `2026-07-XX-mmpay-p4-license-relay-integration-spec.md` — opaque
   forwarder + Integrations menu (data-driven) + e2e renderer hardening.
5. `2026-07-XX-mmpay-p5-release-closure-spec.md` — single-image digest
   template, rc cadence, backup-restore drill, bootstrap-compromise
   runbook, degraded-startup mode, MMMail verifier flip.

Each spec ships with: data model deltas, REST contract, UI route map,
contract test list, evidence requirements, rollback procedure, and a
debate-resolution log.

## 15. Debate Resolution Log

Four adversarial reviews conducted 2026-05-18 (frontend/UX, security,
ops/SRE, product strategy). Twenty-three MUST-FIX items received; all
applied to PRD v1.1. Selected SHOULD-FIX items applied; remainder filed in
§13. Highlights:

- Header neutralized to `X-MMPay-Signature` with per-integration
  `legacy_header_alias`; MMMail compatibility preserved (§6.5.1).
- Fingerprint locked to first 8 lowercase hex of SHA-256 (§6.3).
- Bootstrap admin changed from upsert to create-if-missing; rotation
  routed through authenticated API (§6.1, §9.5).
- Audit hardened: DB-level UPDATE/DELETE revoke + HMAC chain +
  per-action allowlist (§6.4).
- License-relay layered defense: ArchUnit + dependency deny-list +
  isolated HTTP client + AST scanner + planted-mutation tests (§6.6).
- Five-field rejection paired with static repo-wide grep gate (§6.5.3).
- Provider callback abstract contract test base class (§6.5.2).
- Service principal added as fifth RBAC kind (§2.1).
- `kms://` parses but no resolver implementation in v1.0.0 (§6.3).
- `tenant_id` shim added for forward-migration safety (§6.7).
- MMPay-specific image digest template + verifier (§10.3).
- v1.0.0-rc.N cadence defined (§5.1); binding-rc rule for evidence.
- Bulk re-dispatch + rate limit for 24h+ upstream outage (§6.5.1).
- KMS-down degraded-startup mode (§9.6).
- Backup-restore drill content defined (§9.4).
- Bootstrap-admin compromise runbook (§9.5).
- i18n locale-contract test + brand-neutrality scanner across catalogs
  (§3.1, §9.1).
- WCAG 2.1 AA target on four primary pages (§9.2).
- Brand neutrality enforced via CI scanner (§3.1).
- First-run wizard / `/setup` landing replaces 500 on unset bootstrap
  (§5.0, §6.1).
- Cross-repo same-commit binding clarified (§10.1, §10.2).
- License relay vendor auth: must follow §6.3 reference rule (§6.6).
- Five-field static gate location: governance/ + CODEOWNERS guarded
  (§6.5.3).
