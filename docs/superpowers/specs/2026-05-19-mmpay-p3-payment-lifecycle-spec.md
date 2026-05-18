---
name: MMPay P3 Payment Lifecycle Spec
date: 2026-05-19
spec_version: mmpay-p3-v1.1-post-debate
status: ready / passed-multi-agent-debate
target_repository: git@github.com:IMG-LTD/MMPay.git
target_audience: maintainer / contributor / external auditor
parent_prd: docs/superpowers/specs/2026-05-18-mmpay-product-design.md (v1.1)
parent_spec_p1: docs/superpowers/specs/2026-05-18-mmpay-p1-foundation-spec.md (v1.1)
parent_spec_p2: docs/superpowers/specs/2026-05-19-mmpay-p2-merchant-channel-spec.md (v1.1)
based_on:
  - docs/mmpay-open-source-spec.md (mmpay-v0.1, governance §11)
  - docs/billing/webhook-signature.md
  - MMPay/backend/mmpay-webhook-out/* (existing scaffold)
  - MMPay/backend/mmpay-adapter-huifu/* (existing scaffold)
phase: P3 (payment lifecycle)
release_target: MMPay v0.5.0 preview tag
depends_on: P1 v0.3.0 + P2 v0.4.0
debate_resolution_log: §16
---

# MMPay P3 — Payment Lifecycle Spec (v1.1)

## 0. Goal

Land payment-intent lifecycle, transactions, refunds, daily reconciliation,
outbound webhook delivery (signed, retried, dead-lettered, bulk
re-dispatchable, SSRF-hardened), inbound provider callback acceptance
(via `AbstractProviderCallbackContractTest`), and the lazy
fingerprint-mismatch detector at credential-use boundaries.

After P3 ships, with `MMPAY_LIVE_PROVIDER_CALLS=true` and a real Huifu
sandbox merchant onboarded:

- An `ops` user creates a sandbox payment-intent against a configured
  Huifu channel; the request reaches Huifu sandbox; the callback returns;
  the transaction lands; an outbound webhook is signed and delivered.
- Refunds (full and partial, with running-total enforcement) work
  end-to-end against sandbox.
- Daily reconciliation runs as a singleton-elected scheduled job; finance
  acks.
- 24h upstream outage stuck-events can be re-dispatched in bulk under
  rate-limit + single-flight per integration.

P3 ships **no license relay (P4), no Integrations / Webhook Upstreams
configuration UI beyond outbound-delivery monitor, no full GA evidence**.

## 1. Scope

### 1.1 In Scope (P3)

1. **Payment-intent lifecycle**: create, query, cancel (cancel allowed
   only when provider declares `ProviderCapability.CANCEL_BEFORE_PAY`
   and `status = pending`).
2. **Transaction record**: derived from provider events; immutable.
3. **Refund**: create (with upper-bound enforcement, currency match,
   intent state guard), query, cancel (`pending` only).
4. **Reconciliation**: per-provider daily summary table, ack workflow,
   outcome enum `{ok, silent, failed}`, singleton scheduled-job election
   via `pg_advisory_lock(reconciliation_singleton)`.
5. **Outbound webhook delivery** (SSRF-hardened):
   - signed `X-MMPay-Signature: t=<unix>,v1=<hex>` header (PRD §6.5.1
     NEW default) with `t=` claim part of the HMAC input.
   - per-integration `legacy_header_alias` lets the MMMail integration
     ALSO receive `X-MMMail-Billing-Signature: v1=<hex>` computed over
     the **MMMail-spec signing input** (`signatureVersion / eventId /
     orgId / plan / status / occurredAt`). The MMMail integration
     therefore carries both a default-shape signature and a legacy
     MMMail-shape signature; receivers verify whichever they understand.
     `orgId / plan / status` come from the upstream's integration
     metadata join, NOT from a payment-intent field, and the static
     5-field gate (§5.4) inspects only the **default** serializer; the
     MMMail-legacy serializer is wrapped in a separate module
     `mmpay-webhook-out-legacy-mmmail` whose presence is opt-in per
     deployment and explicitly excluded from the default jar.
     A separate `urn:mmpay:problem:legacy-mmmail-disabled` is returned
     when an integration sets `legacy_header_alias` without the legacy
     module loaded.
   - SSRF defenses: `target_url` must be `https://` only; reject
     RFC1918 / loopback / link-local / metadata-IP / IPv6 ULA; one-shot
     DNS resolution per attempt with re-validation of resolved IP;
     max-redirects=0; default connect=2s / read=10s / total=15s;
     max response body 64KB; per-deployment optional CIDR allow-list.
   - 8-attempt back-off (1m, 2m, 4m, 8m, 16m, 32m, 64m, 128m) with
     ±20% jitter; dead-letter on final failure (~4.25h drain). Spec
     intentionally widens PRD §8 draft 8-attempt ≈2h schedule;
     amendment recorded in PRD §13 as a P3 acceptance condition.
   - Bulk re-dispatch (`POST /api/admin/webhook-out/bulk-redispatch`):
     time range + filter; new `delivery_log` rows attempt=1; bulk
     **cancels in-flight back-off rows** for matched events
     (single dispatch cycle per fact); single-flight per integration
     via `pg_advisory_lock(bulk_redispatch_<integration_id>)`;
     rate-limited at default 10 RPS per integration with explicit
     override; max 10000 events per call; tenant-scoped to caller's
     tenant.
6. **Inbound provider callback** with `AbstractProviderCallbackContractTest`:
   eight required cases (§6.1); idempotent on
   `(provider_code, provider_event_id)`. Adapter signature compare uses
   one of an explicit allowlist: `MessageDigest.isEqual`,
   `Signature.verify()` (JCA delegated constant-time, used by Huifu RSA),
   `BouncyCastle Arrays.constantTimeAreEqual`, `Guava HashCode.equals`.
   Static AST scan rejects `String.equals`, `String.equalsIgnoreCase`,
   `String.compareTo`, `Arrays.equals` over signature bytes/hex.
7. **Lazy fingerprint-mismatch detector** (deferred from P2): only at
   *credential-use* boundary, i.e., immediately before adapter HTTP
   client receives material. Mismatch returns
   `urn:mmpay:problem:fingerprint-rebind-required` AND emits
   `credential_ref.mismatch_detected` audit. Read paths still do NOT
   re-resolve.
8. **Webhook-out monitor UI** — `/webhook-out` page (admin/ops/finance/
   auditor read; admin/ops write):
   - integration list with health badge (icon + text + `aria-label`,
     not color-only); per-integration delivery log; cursor pagination;
     filters (status, time range, payment-intent id, integration_id).
   - single-row re-dispatch button (admin/ops); confirm dialog with
     focus trap + ESC + `role=dialog` + `aria-labelledby` + `aria-live`
     progress region.
   - bulk re-dispatch dialog (admin/ops): preview count, estimated
     drain time (count / RPS), client-side max-events gate at 10000,
     a11y as above.
9. **Provider live-call gate**: single startup-time env
   `MMPAY_LIVE_PROVIDER_CALLS=true|false`. **Default `false`** in P3
   preview tag; when `false`, every provider HTTP client is replaced by
   a stub returning `urn:mmpay:problem:provider-live-disabled` 503.
   When `true`, stub registry empty; routes hit real adapters.
   - UI banner on `/payments` and create form: yellow banner "Live
     provider calls disabled — payment-intent creation will return
     503" when stub mode active. Form `Create` button stays clickable
     (per ops request — ops want to test 503 handling) but a confirm
     dialog warns first.
10. **i18n parity** — `zh-CN` + `en-US`. Locale-contract test asserts
    every new problem-URN type has both locales + remediation hint
    (parity with P2 §4.4).
11. **Audit events** — registered with `result=accepted|rejected` shapes:
    `payment_intent.create`, `payment_intent.cancel`, `payment_intent.state_inconsistent`,
    `transaction.observed`, `refund.create`, `refund.cancel`,
    `reconciliation.run`, `reconciliation.ack`,
    `webhook_out.delivery_attempt`, `webhook_out.delivery_dead_letter`,
    `webhook_out.bulk_redispatch`, `webhook_out.integration_create`,
    `webhook_out.integration_update`,
    `webhook_in.callback_accepted`, `webhook_in.callback_rejected`,
    `credential_ref.mismatch_detected`.

### 1.2 Out of Scope (P3)

- License relay code (P4).
- MMMail integration UI page (P4).
- Multi-provider live testing (only Huifu sandbox).
- e2e evidence renderer (P4 / P5).
- Hosted checkout UI; MMPay never owns end-customer surface.
- Encrypted-at-rest column-level encryption beyond default RDS encryption.
- Per-provider live-call gate (single global toggle for v1.0.0; per-provider
  is v1.x debate).
- HA replica scheduling design (singleton election covers v1.0.0; HA is v2.x).

## 2. Architecture

```
+-------------------------------------------------------------------+
|                        mmpay-app (P3 additions)                    |
|                                                                    |
|  +-----------------+  +------------------+  +-----------------+    |
|  | Payment-Intent  |  | Refund REST      |  | Reconciliation  |    |
|  | REST            |  |                  |  | (cron + ack)    |    |
|  +--------+--------+  +---------+--------+  +--------+--------+    |
|           |                     |                    |             |
|  +--------v---------------------v--------------------v--------+    |
|  |  PaymentService / RefundService / ReconService             |    |
|  |  (RBAC + audit + idempotency + use-time fingerprint)       |    |
|  |  (row-level lock SELECT FOR UPDATE on intent state)        |    |
|  +--+-----------------+-----------------+----------------+----+    |
|     |                 |                 |                |         |
|  +--v-------+  +------v------+  +-------v------+  +------v-----+   |
|  | adapter  |  | webhook-out |  | webhook-in   |  | live-call  |   |
|  | (Huifu)  |  | (SSRF-safe, |  | acceptor     |  | gate stub  |   |
|  |          |  |  retry+DL,  |  | (HMAC/RSA,   |  |            |   |
|  |          |  |  bulk)      |  |  rate-lim)   |  |            |   |
|  +----+-----+  +------+------+  +------+-------+  +------------+   |
+-------|---------------|----------------|---------------------------+
        v               v                v
  Huifu sandbox   Upstream consumers   Provider callbacks
                  (HTTPS, IP-pinned)   (HTTPS public route)
```

## 3. Data Model

Migration topology continues P1 + P2 (`db/migration/gateway/`).
**Existing V001 stays untouched per P2 strategy.** P3 ships additive
ALTERs and new tables.

### 3.1 ALTERs on existing P0 scaffold

`V020__payment_intents_alter.sql`:
- `ALTER TABLE payment_intents ADD COLUMN merchant_id VARCHAR(64)`
- `ADD COLUMN channel_id VARCHAR(64)`
- `ADD COLUMN provider_order_id VARCHAR(128)`
- `ADD COLUMN tenant_id VARCHAR(64) NOT NULL DEFAULT 'default'`
- `ADD COLUMN updated_at TIMESTAMPTZ`
- `ADD COLUMN version BIGINT NOT NULL DEFAULT 0` (optimistic lock)
- Migrate `created_at TIMESTAMP → TIMESTAMPTZ` with explicit
  `USING created_at AT TIME ZONE 'UTC'` clause.
- Backfill: existing rows are CI/dev fixtures only (P0 scaffold has no
  production data; P2 §11 acceptance pinned v0.4.0 as the **first
  upgrade-supported tag**, so backfill is best-effort + documented).
- Add status check: extend enum to
  `{pending, submitted, succeeded, failed, cancelled, refunded, partially_refunded}`.
- FK guards added in V027 (deferred to avoid forward FK to columns
  about to be created).

`V021__transactions_alter.sql`:
- `ADD COLUMN provider_event_id VARCHAR(128)`
- `ADD COLUMN tenant_id VARCHAR(64) NOT NULL DEFAULT 'default'`
- TIMESTAMP→TIMESTAMPTZ with `USING ... AT TIME ZONE 'UTC'`.

`V022__refunds_alter.sql`:
- `ADD COLUMN payment_intent_id VARCHAR(64)` (NEW canonical FK; refunds
  re-key off intent, not transaction; existing `transaction_id` retained
  but deprecated and nullable).
- `ADD COLUMN merchant_id VARCHAR(64)`
- `ADD COLUMN currency VARCHAR(8)` (refund currency must equal intent
  currency; CHECK enforced in V027).
- `ADD COLUMN tenant_id VARCHAR(64) NOT NULL DEFAULT 'default'`
- `ADD COLUMN version BIGINT NOT NULL DEFAULT 0`.

### 3.2 New tables

`V023__provider_events.sql` — append-only callback ledger:
```
id BIGSERIAL PK,
provider_code VARCHAR(32) NOT NULL,
provider_event_id VARCHAR(128) NOT NULL,
payment_intent_id VARCHAR(64),
raw_signature_sha256 CHAR(64) NOT NULL,  -- NOT raw hex; sha256 of hex
accepted_at TIMESTAMPTZ NOT NULL,
duplicate_count INT NOT NULL DEFAULT 0,  -- updated atomically via INSERT ... ON CONFLICT DO UPDATE
tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
UNIQUE (provider_code, provider_event_id)
```
Note: `provider_event` is **NOT** append-only in the strict P1 sense;
duplicate counting requires UPDATE on conflict. This is documented as a
deliberate exception to P1 §3 append-only rule, narrowly justified for
duplicate counting. App role retains UPDATE on this table only;
`audit_event` table append-only constraint is unchanged.

`V024__webhook_integrations.sql`:
```
id VARCHAR(64) PK,
display_name VARCHAR(128) NOT NULL,
target_url VARCHAR(2048) NOT NULL,
secret_ref VARCHAR(256) NOT NULL,             -- env://NAME
secret_fingerprint CHAR(8) NOT NULL,
legacy_header_alias VARCHAR(128) NULL,
legacy_module_required BOOLEAN NOT NULL DEFAULT FALSE,
status VARCHAR(16) NOT NULL DEFAULT 'active'
  CHECK (status IN ('active', 'suspended', 'archived')),
tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
created_at TIMESTAMPTZ NOT NULL,
updated_at TIMESTAMPTZ NOT NULL,
CONSTRAINT target_url_https CHECK (target_url ~ '^https://[A-Za-z0-9.-]+'),
CONSTRAINT secret_ref_env CHECK (secret_ref ~ '^env://[A-Z][A-Z0-9_]{2,127}$')
```

`V025__delivery_logs.sql` — append-only:
```
id BIGSERIAL PK,
integration_id VARCHAR(64) NOT NULL,
payment_intent_id VARCHAR(64) NOT NULL,
event_id UUID NOT NULL,                  -- stable per-fact; bulk redispatch reuses
attempt INT NOT NULL,
scheduled_at TIMESTAMPTZ NOT NULL,
dispatched_at TIMESTAMPTZ,
response_status INT,
response_body_sha256 CHAR(64),
next_retry_at TIMESTAMPTZ,
dead_letter BOOLEAN NOT NULL DEFAULT FALSE,
bulk_redispatch_batch_id UUID,
tenant_id VARCHAR(64) NOT NULL DEFAULT 'default'
```
DB role: `INSERT, SELECT` only; `UPDATE / DELETE` revoked.

`V026__reconciliation_runs.sql`:
```
id BIGSERIAL PK,
run_date DATE NOT NULL,
provider_code VARCHAR(32) NOT NULL,
channel_id VARCHAR(64) NOT NULL,
ingest_count BIGINT NOT NULL,
matched_count BIGINT NOT NULL,
unmatched_count BIGINT NOT NULL,
outcome VARCHAR(16) NOT NULL CHECK (outcome IN ('ok','silent','failed')),
ack_status VARCHAR(16) NOT NULL DEFAULT 'pending'
  CHECK (ack_status IN ('pending','acked','disputed')),
ack_at TIMESTAMPTZ,
ack_actor VARCHAR(64),
tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
UNIQUE (run_date, provider_code, channel_id, tenant_id)
```

`V027__cross_table_constraints.sql`:
- FK `payment_intents (channel_id) → channels (id)`.
- FK `payment_intents (merchant_id) → merchants (id)`.
- FK `refunds (payment_intent_id) → payment_intents (id) ON DELETE RESTRICT`.
- CHECK on refunds: `currency = (SELECT currency FROM payment_intents
  WHERE id = refunds.payment_intent_id)` — implemented via trigger
  (Postgres CHECK can't reference other tables).
- Trigger on `refunds`: BEFORE INSERT/UPDATE checking
  `SUM(amount_minor) ≤ payment_intents.amount_minor` for non-cancelled
  refunds of the same intent.

### 3.3 State machine (NORMATIVE)

Payment-intent transitions:

| From | To | Trigger |
| --- | --- | --- |
| `pending` | `submitted` | provider create returns ack |
| `pending` | `cancelled` | operator cancel (CAPABILITY required) |
| `submitted` | `succeeded` | callback success |
| `submitted` | `failed` | callback failure |
| `succeeded` | `partially_refunded` | refund created < total |
| `succeeded` | `refunded` | refund created == total |
| `partially_refunded` | `partially_refunded` | additional partial |
| `partially_refunded` | `refunded` | sum reaches total |

**Settlement-terminal** states (`succeeded`, `partially_refunded`) accept
refund-driven transitions.
**Fully terminal** states (`failed`, `cancelled`, `refunded`) reject all
further transitions; enforced by BEFORE UPDATE trigger.

Refund transitions: `pending → submitted → {succeeded, failed,
cancelled}` only; the trigger rejects out-of-fully-terminal moves.

### 3.4 Cancel-vs-Callback Race

Resolution rule (NORMATIVE):

1. Cancel acquires `SELECT ... FOR UPDATE` on the intent row, checks
   `status = pending`, and writes `cancelled` + bumps `version`.
2. Callback acquires the same lock; if `status != pending` (i.e.,
   already `cancelled`), the callback writes a `payment_intent.state_inconsistent`
   audit event AND queues a reconciliation alert; provider funds (if
   any captured) are auto-refunded by reconciliation in the next cycle.
3. Loser path emits an audit row with `result=rejected, reason=race_lost`.

This guarantees deterministic state with operator-side audit trail.

### 3.5 Indexes

- `payment_intents (channel_id, created_at DESC)`
- `payment_intents (merchant_id, status, tenant_id)`
- `transactions (payment_intent_id)`
- `refunds (payment_intent_id, status)`
- `delivery_logs (integration_id, dead_letter, scheduled_at)`
- `delivery_logs (payment_intent_id, event_id)`
- `delivery_logs (next_retry_at)` partial WHERE `next_retry_at IS NOT NULL`
- `provider_events (payment_intent_id)`

## 4. REST API

### 4.1 Endpoints

| Method | Path | Role | Notes |
| --- | --- | --- | --- |
| `POST` | `/api/admin/payment-intents` | admin/ops | Idempotency-Key required; body: `(channel_id, amount_minor, currency, order_ref, return_url?)` |
| `GET` | `/api/admin/payment-intents` | all roles | filters; cursor pagination |
| `GET` | `/api/admin/payment-intents/{id}` | all roles | detail incl. audit-trail-snippet |
| `POST` | `/api/admin/payment-intents/{id}/cancel` | admin/ops | confirm dialog client-side |
| `POST` | `/api/admin/refunds` | admin/ops | Idempotency-Key required; body: `(payment_intent_id, amount_minor)` |
| `GET` | `/api/admin/refunds` | all roles | cursor pagination |
| `GET` | `/api/admin/refunds/{id}` | all roles | |
| `POST` | `/api/admin/refunds/{id}/cancel` | admin/ops | only `status=pending` |
| `GET` | `/api/admin/reconciliation/runs` | all roles | filter by date range, channel |
| `POST` | `/api/admin/reconciliation/runs/{id}/ack` | admin/finance | |
| `POST` | `/api/admin/webhook-out/integrations` | admin | full CRUD; PATCH semantics inherit P2 § (Set / Unbind) |
| `GET / PATCH / DELETE` | `/api/admin/webhook-out/integrations/{id}` | admin | |
| `POST` | `/api/admin/webhook-out/bulk-redispatch` | admin/ops | tenant-scoped; single-flight; max 10000 |
| `POST` | `/api/admin/webhook-out/delivery-logs/{id}/redispatch` | admin/ops | clears prior in-flight back-off |
| `GET` | `/api/admin/webhook-out/delivery-logs` | all roles | |
| `POST` | `/webhook-in/{provider_code}` | provider | `permitAll`; rate-limited 100 RPS/IP; body cap 256KB |

### 4.2 Error catalog (RFC 7807)

| Type | Status | Trigger |
| --- | --- | --- |
| `urn:mmpay:problem:provider-live-disabled` | 503 | `MMPAY_LIVE_PROVIDER_CALLS=false` |
| `urn:mmpay:problem:provider-cancel-unsupported` | 422 | adapter lacks `CANCEL_BEFORE_PAY` |
| `urn:mmpay:problem:state-transition-illegal` | 409 | trigger rejected transition |
| `urn:mmpay:problem:idempotency-replay-divergent` | 409 | same Idempotency-Key, different body |
| `urn:mmpay:problem:fingerprint-rebind-required` | 409 | use-time fingerprint mismatch |
| `urn:mmpay:problem:refund-exceeds-intent` | 422 | sum + amount > intent.amount |
| `urn:mmpay:problem:refund-currency-mismatch` | 422 | |
| `urn:mmpay:problem:refund-on-non-succeeded` | 409 | intent status not in `{succeeded, partially_refunded}` |
| `urn:mmpay:problem:bulk-redispatch-too-large` | 422 | > 10000 events |
| `urn:mmpay:problem:bulk-redispatch-in-flight` | 409 | single-flight lock held |
| `urn:mmpay:problem:target-url-rejected` | 422 | SSRF validator failed |
| `urn:mmpay:problem:legacy-mmmail-disabled` | 422 | `legacy_header_alias` set without legacy module |
| `urn:mmpay:problem:provider-callback-signature-invalid` | 401 | inbound HMAC/RSA failed |
| `urn:mmpay:problem:provider-callback-stale` | 401 | timestamp > ±5min |

Frontend translates every type to localized title + remediation
(`LocaleContractTest` extended).

## 5. Outbound Webhook

### 5.1 Signing

Default header: `X-MMPay-Signature: t=<unix-seconds>,v1=<hex-hmac-sha256>`.

Signing input (canonical, newline-joined):
```
v1
<unix-seconds>
<eventId>
<paymentIntentId>
<status>
<occurredAt>
<canonical-json-body-sha256-hex>
```
The body sha256 is included so amount/currency/payload tampering breaks
the signature. Receivers must reject `t` skew >5 minutes.

Optional `legacy_header_alias` (e.g., `X-MMMail-Billing-Signature`)
emits an additional header signed with the **MMMail-spec input** per
`docs/billing/webhook-signature.md`:
```
v1 / eventId / orgId / plan / status / occurredAt
```
This module is opt-in and lives in `mmpay-webhook-out-legacy-mmmail`,
excluded from the default jar; deployments needing it set
`MMPAY_LEGACY_MMMAIL_ENABLED=true` and provide `orgId/plan` in the
integration's metadata. The static 5-field gate (§5.4) inspects only
the default serializer; the legacy module is governance-allowlisted.

### 5.2 Retry schedule

Attempts: 1m, 2m, 4m, 8m, 16m, 32m, 64m, 128m (±20% jitter).
Total drain ≈ 4.25h. Spec amends PRD §8 draft 8-attempt ≈2h schedule;
amendment recorded in PRD's open-questions list.

Recovery rate-limit on bulk re-dispatch defaults to 10 RPS per
integration; operator may override per request.

### 5.3 Single-row redispatch

`POST .../delivery-logs/{id}/redispatch` (admin/ops):
- cancels any in-flight back-off rows for the same `event_id`;
- writes a new row attempt=1 with the same `event_id` (so the
  receiver-side eventId dedup still works);
- audits `webhook_out.delivery_attempt` with `mode=manual_redispatch`.

### 5.4 Five-field rejection

Static gate (P1 §9): repo-wide regex over any class implementing
`OutboundWebhookSerializer` (excluded: `mmpay-webhook-out-legacy-mmmail`,
governance-allowlisted with CODEOWNERS gate).

**Dynamic gate** (NEW, governance §11.4 compliance):
`OutboundWebhookSerializerForbiddenFieldsRuntimeTest` instantiates each
registered serializer (default + any non-allowlisted), feeds a polluted
payload containing `edition / seats / features / issuedAt / expiresAt`,
asserts the produced JSON contains none of these five field names.

### 5.5 SSRF defenses

- `target_url` validator (URL syntax, scheme `https://` only,
  hostname IDN-normalized, IP literal blocked).
- One-shot DNS resolution per attempt; resolved IP must NOT be in
  `{10/8, 172.16/12, 192.168/16, 127/8, 169.254/16, fd00::/8, ::1, fe80::/10}`
  unless an explicit `MMPAY_WEBHOOK_OUT_ALLOW_PRIVATE=true` is set
  (off by default; recorded in audit on each delivery if on).
- Resolved IP pinned through the connection so the server cannot
  rebind mid-redirect.
- `max-redirects=0`.
- Connect=2s, read=10s, total=15s, response body=64KB.
- Optional CIDR allow-list `MMPAY_WEBHOOK_OUT_CIDR_ALLOWLIST=...`.

## 6. Inbound Webhook (Provider Callback)

### 6.1 `AbstractProviderCallbackContractTest` — eight cases (NORMATIVE)

1. `missing_key_fail_closed` — provider config has no signing key →
   adapter returns 401 + audit `webhook_in.callback_rejected`.
2. `wrong_signature_rejected` — 401 + audit.
3. `replay_idempotent` — same `provider_event_id` returns same
   2xx body; single audit-accepted row for first delivery; subsequent
   are counted on `provider_events.duplicate_count`.
4. `stale_timestamp_rejected` — server-clock skew >5min → 401 + audit.
5. `body_tamper_rejected` — signature bytes correct but body modified
   → 401 + audit.
6. `constant_time_compare_enforced` — static AST scan asserts the
   adapter's verify path uses one of the allowlist (§1.1.6).
7. `content_type_tamper_rejected` — `Content-Type` header swapped does
   not bypass canonicalization.
8. `replay_window_global` — provider's signed-timestamp older than
   window even if `provider_event_id` is new → 401 + audit (defends
   against very-old replay before the table existed).

Each adapter ships a JUnit 5 abstract-class extension; `mmpay-app`
discovery enforces every adapter class extends it via ArchUnit rule.

### 6.2 Idempotency

`(provider_code, provider_event_id)` UNIQUE on `provider_events`.
`INSERT ... ON CONFLICT DO UPDATE SET duplicate_count = duplicate_count + 1`
in a single SQL statement provides atomic loser-path read of
`accepted_at` from RETURNING. The "winner's body" issue is resolved by
the adapter computing the response body deterministically from
`provider_event_id` (no per-call randomness); concurrent first-deliveries
both compute the same body.

### 6.3 Security

- Endpoint `permitAll` in Spring Security filter chain, but in a
  dedicated chain `WebhookInSecurityConfig` whose only members are
  `/webhook-in/**`.
- Rate limit 100 RPS/IP with bucket4j (or equivalent); 429 on excess.
- Body size cap 256KB (Spring's `spring.servlet.multipart.max-request-size`
  not enough; HTTP request size cap via Tomcat `maxPostSize`).
- `raw_signature_sha256` stored, NOT raw signature hex (so a DB read
  cannot replay against an attacker verifier).

## 7. Reconciliation

- Daily scheduled at 02:30 UTC (env `MMPAY_RECON_CRON` overrides).
- **Singleton election**: every JVM contends on
  `pg_advisory_lock(reconciliation_singleton)`; only the holder
  performs the run.
- For each `(provider_code, channel_id)` pair, the run pulls the
  provider's settlement records for the prior day, joins against
  `payment_intents.provider_order_id`, computes
  `(ingest, matched, unmatched)`, writes a `reconciliation_runs` row
  with `outcome ∈ {ok, silent, failed}`:
  - `ok` — non-zero ingest, non-zero matched, no unreconciled.
  - `silent` — zero ingest (legitimate quiet day OR channel down;
    must be acknowledged manually within 48h).
  - `failed` — provider call errored; row written with zero counts +
    `outcome=failed` + audit `reconciliation.run` rejected.
- Empty days produce a row (outcome=`silent`); absence of a row past
  03:00 UTC fires a Prometheus alert (NOT just operator UX).
- Auto-refund of cancel-vs-callback inconsistencies happens here:
  detected via `payment_intent.state_inconsistent` audit rows since
  last run.
- Finance may `ack`; auditor may read.

## 8. Lazy Fingerprint-Mismatch (Use-Time)

Detector lives in `CredentialBinder.useAt(boundary)`. Boundaries:
- adapter HTTP client construction (immediately before headers built),
- inbound callback verifier instantiation (immediately before verify).

Read paths (list / detail GETs) do NOT re-resolve.
Mismatch produces 409 + audit `credential_ref.mismatch_detected`.

## 9. Frontend Pages

axe-core gate scope (cumulative): P1 5 + P2 4 + P3 9 = **18 routes**
plus dialog-open states for cancel-confirm, bulk-redispatch dialog,
refund-confirm. Regression on any route fails build.

P3 routes:
1. `/payments` (list)
2. `/payments/:id` (detail incl. audit trail snippet, refund inline)
3. `/refunds` (list)
4. `/refunds/:id` (detail)
5. `/refunds/new?payment_intent_id=...` (new; deep-link required)
6. `/reconciliation` (list)
7. `/reconciliation/:id` (detail + ack)
8. `/webhook-out` (integration health monitor)
9. `/webhook-out/delivery-logs/:id` (per-row detail)

### 9.1 a11y contract

- Status badges (payment status, webhook health, reconciliation outcome)
  render icon + text + `aria-label="<role> <state>"`. `role` examples:
  "payment status", "webhook health", "reconciliation outcome". Color
  is decoration only.
- Confirm dialogs (cancel intent, cancel refund, single redispatch,
  bulk redispatch): `role="dialog"`, `aria-labelledby`, focus trap,
  ESC closes, return-focus on close. Bulk dialog has `aria-live="polite"`
  progress region.
- Money rendering: locale-aware via `Intl.NumberFormat(locale, {
  style: 'currency', currency })`; minor units derived from ISO 4217
  table bundled in `@mmpay/iso4217-minor-units` (vendored).
  `MoneyFormatContractTest` covers CNY (2dp), JPY (0dp), BHD (3dp).

### 9.2 RBAC visibility + route guard

- Write buttons hidden for non-admin/ops. Direct URL access by
  ops/finance/auditor on a write route renders `_builtin/403`.
- Bulk redispatch and integration CRUD are admin-only; ops sees
  `Re-dispatch this row` button on `/webhook-out/delivery-logs/:id`
  but not bulk dialog.

### 9.3 Brand-neutrality

Integration `display_name` is operator-supplied; can be the literal
`"MMMail"`. Per PRD §3.1, this is explicitly allowlisted in
`governance/brand-allowlist.yaml` under
`runtime_data.webhook_integration_display_name`.

The default jar contains no string `MMMail`; it appears only when an
operator names their integration that way. Brand scanner ignores
runtime data via the allowlist.

## 10. Observability

Prometheus metrics (P3 additions):

- `payment_intent_status_total{status}`
- `refund_status_total{status}`
- `transaction_observed_total{provider_code}`
- `reconciliation_run_total{outcome}`
- `webhook_out_attempts_total{integration_id, outcome}`
- `webhook_out_dead_letter_total{integration_id}`
- `webhook_out_oldest_dead_letter_age_seconds{integration_id}`
- `webhook_in_received_total{provider_code, outcome}`
- `webhook_in_duplicate_total{provider_code}`
- `bulk_redispatch_events_total{integration_id}`
- `provider_live_disabled_total`
- `credential_mismatch_total`

Health endpoints `/actuator/health/webhook-out` and
`/actuator/health/webhook-in` are placed under an authenticated
actuator path (admin-only); public `/actuator/health` returns a single
boolean liveness signal.

Structured log events: `webhook_out_target_url_rejected`,
`webhook_out_dns_private_ip_rejected`, `webhook_out_dispatch_failed`,
`reconciliation_run_started`, `reconciliation_singleton_lost`,
`provider_callback_rejected`.

## 11. Acceptance Criteria

- Migrations V020..V027 apply on a fresh PG 15 DB AND a v0.4.0 upgraded
  DB without manual intervention. Backfill verified by
  `MigrationUpgradePathTest` running both fresh + upgraded fixtures.
- `AbstractProviderCallbackContractTest` extension assertion passes
  for Huifu adapter; eight cases green.
- `OutboundWebhookSerializerForbiddenFieldsRuntimeTest` green.
- `SsrfTargetUrlValidatorTest` covers ≥30 cases (RFC1918, loopback,
  IPv6 ULA, IDN homograph, redirect chain).
- `RefundUpperBoundTest` covers concurrent refunds racing past the
  trigger.
- `CancelVsCallbackRaceTest` deterministic resolution.
- `RecoveryRateLimitTest` validates per-integration RPS.
- `BulkRedispatchSingleFlightTest` validates advisory-lock contention.
- axe-core gate covers 18 routes + 3 dialog states; zero serious
  violations.
- `MoneyFormatContractTest` green for CNY / JPY / BHD.
- `LocaleContractTest` extended to cover all P3 problem-URN types
  (zh-CN + en-US, with remediation hint).
- `validate-local.sh` and `validate-ci.sh` green; `release-gate.sh`
  green for `v0.5.0`.
- Live-mode smoke evidence file `docs/release/preview/v0.5.0-live-mode-smoke.md`
  produced from a one-shot `MMPAY_LIVE_PROVIDER_CALLS=true` run against
  Huifu sandbox **when sandbox merchant is onboarded**; absence is
  documented as a deferred condition (per `docs/xin.md` twin-track).

## 12. Failure Modes

| Scenario | Surface | Behavior |
| --- | --- | --- |
| Live calls disabled, ops creates intent | `/payments` | 503 + audit; UI banner |
| Cancel races callback succeeded | back-end | cancel wins; callback audits `state_inconsistent`; recon auto-refund next cycle |
| Refund > intent | API | 422 + audit |
| Bulk redispatch single-flight collision | API | 409 + audit |
| target_url resolves to private IP | bind / dispatch | 422 reject + audit |
| Provider callback signature invalid | inbound | 401 + audit; metric increments |
| Reconciliation cron loses singleton lock mid-run | log | `reconciliation_singleton_lost`; no row; alert from absence of row |
| Backup-restore at v0.5.0 | runbook | P5 spec owns full reseat; v0.5.0 chain remains linear |
| MMPAY_LIVE_PROVIDER_CALLS env tampered post-boot | startup-only check | env read once at boot; runtime bean cached; no /actuator/env exposure |

## 13. Release & Tagging

- v0.5.0 is a preview tag; `MMPAY_LIVE_PROVIDER_CALLS=false` by default.
- Preview-tier digest evidence at
  `docs/release/preview/v0.5.0-image-digest.md`.
- Live-mode smoke evidence at
  `docs/release/preview/v0.5.0-live-mode-smoke.md` produced when sandbox
  merchant is available; otherwise deferred.

## 14. Risk Register

| Risk | Owner | Trigger | Mitigation |
| --- | --- | --- | --- |
| Huifu sandbox onboarding delayed | business + eng | week 0 | twin-track; spec works locally with stub; live evidence deferred |
| MMMail integration legacy module mis-config | eng | post-deploy | startup check + 422 on `legacy_header_alias` if module absent |
| Outbound DNS-rebind | sec | runtime | one-shot resolution + IP pinning |
| Refund overflow | finance | runtime | trigger-level enforcement |
| Reconciliation singleton flap | ops | cron tick | Prometheus alert on missing row past 03:00 |
| Webhook-out 24h+ outage | ops | upstream | bulk redispatch + recovery rate-limit + drain time UX |

## 15. Per-Phase Sequence (Updated)

P4 (next) — license relay opaque forwarder + Integrations / Webhook
Upstreams configuration UI (data-driven menu, MMMail allowlisted) + e2e
evidence renderer hardening.

## 16. Debate Resolution Log

Four adversarial reviews conducted 2026-05-19 (security, ops/SRE/
payments-domain, implementation engineer, frontend/UX). 28 MUST-FIX
items received; all applied to P3 v1.1. Highlights:

- **SSRF defenses added** — https-only, IP literal denylist, one-shot
  DNS + IP pin, max-redirects=0, body cap, optional CIDR allowlist
  (§5.5).
- **Signing input expanded** — body sha256 included; `t=` claim in
  header part of HMAC input (§5.1).
- **MMMail wire-compat reconciled** — separate opt-in module
  `mmpay-webhook-out-legacy-mmmail` signs over the MMMail spec's
  input; not in default jar; CODEOWNERS-gated.
- **Refund upper-bound + currency match** — DB trigger (§3.2 V027).
- **Cancel-vs-callback race** — deterministic SELECT FOR UPDATE
  resolution; auto-refund via reconciliation; `state_inconsistent`
  audit row (§3.4).
- **Reconciliation singleton election** — `pg_advisory_lock` (§7).
- **`AbstractProviderCallbackContractTest`** — exactly 8 cases
  enumerated; signature-compare allowlist explicit (§6.1).
- **State machine** — normative transition table; settlement-terminal
  vs fully-terminal distinction (§3.3).
- **Migration ALTER fixes** — explicit `USING ... AT TIME ZONE 'UTC'`;
  `version` column for optimistic lock; FKs in V027 to avoid forward
  references (§3.1, §3.2).
- **Refund re-keyed** to `payment_intent_id`; existing
  `transaction_id` retained as deprecated nullable; Java record evolves
  with deprecated-component documentation (§3.1).
- **`/webhook-in/{provider_code}`** — dedicated `permitAll` security
  chain; rate limit; body cap (§6.3).
- **Provider event raw signature** — store sha256, not raw hex
  (§3.2 V023).
- **`provider_events` UPDATE exception** — narrowly scoped for
  duplicate counting; DB role retains UPDATE on this one table; P1
  audit append-only unchanged (§3.2 V023).
- **Bulk redispatch** — single-flight per integration via
  `pg_advisory_lock`; cancels in-flight back-off; rate-limited;
  tenant-scoped (§1.1.5).
- **Single-row redispatch** — clears in-flight back-off; reuses
  `event_id` for receiver-side dedup (§5.3).
- **Live-call gate UI signalling** — yellow banner; confirm dialog
  before failing create (§1.1.9).
- **Money formatting** — `Intl.NumberFormat` + ISO 4217 minor-units
  table; `MoneyFormatContractTest` for CNY / JPY / BHD (§9.1).
- **a11y on dialogs** — focus trap + ESC + role + aria-live; estimated
  drain-time + client-side max gate (§9.1).
- **axe-core scope** — explicit 18 routes + 3 dialog states; cumulative
  cross-phase enforcement (§9).
- **Locale parity** — every new problem-URN type asserted in both
  locales with remediation hint (§4.2).
- **Health actuator** — moved under authenticated path (§10).
- **Five-field dynamic gate** — runtime serializer test added to
  governance §11.4 enforcement (§5.4).
- **Brand-neutrality runtime allowlist** — operator-supplied
  integration display_name allowlisted (§9.3).
- **Refund list page added** — fixes orphaned GET endpoint (§9, §11).
- **State `archived` removed** — replaced by status-enum; archived
  flag was redundant given soft-archive via status (§3.1).
- **Deferred items** — per-provider live-call gate, HA replica
  scheduling, encrypted-at-rest for raw signatures: all to v1.x.

Selected SHOULD-FIX deferred to v1.1 / future:
- Signed body via JCS (RFC 8785) — current sha256-of-canonical-JSON is
  sufficient for v1.0.0; full canonicalization is a v1.x task.
- Outbound thread-pool isolation by integration — current single-pool
  with backpressure metrics is sufficient.
- Per-integration secret rotation API — covered by P2 PATCH semantics.

