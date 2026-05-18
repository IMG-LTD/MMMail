---
name: MMPay P2 Merchant & Channel Spec
date: 2026-05-19
spec_version: mmpay-p2-v1.1-post-debate
status: ready / passed-multi-agent-debate
target_repository: git@github.com:IMG-LTD/MMPay.git
target_audience: maintainer / contributor / external auditor
parent_prd: docs/superpowers/specs/2026-05-18-mmpay-product-design.md (v1.1)
parent_spec: docs/superpowers/specs/2026-05-18-mmpay-p1-foundation-spec.md (v1.1)
based_on:
  - docs/mmpay-open-source-spec.md (mmpay-v0.1)
  - MMPay/backend/mmpay-gateway-core/src/main/resources/db/migration/V001__create_payment_core.sql
phase: P2 (merchant + channel + credential binding)
release_target: MMPay v0.4.0 preview tag
depends_on: P1 v0.3.0 (auth, RBAC, audit, env:// resolver, /setup, brand scanner)
debate_resolution_log: §15
---

# MMPay P2 — Merchant + Channel + Credential Binding Spec (v1.1)

## 0. Goal

Land merchant CRUD, channel CRUD bound to a provider adapter (Huifu only),
and credential-reference binding with fingerprint surfacing. After P2:

- An `admin` can create merchants, attach Huifu channels, bind a credential
  reference (`env://NAME`); UI renders the reference path + 8-hex
  fingerprint.
- `ops / finance / auditor` can read.
- Every write emits an `audit_event` row; every rejected write also emits
  an audit row with `result=rejected`.
- No payment endpoints, no webhook out, no provider live calls. P3.

## 1. Scope

### 1.1 In Scope (P2)

1. **Merchant entity** — read-write CRUD via `/api/admin/merchants`. Soft
   delete only.
2. **Channel entity** — read-write CRUD via
   `/api/admin/merchants/{id}/channels` and
   `/api/admin/channels/{id}`. Provider code from a small static enum
   (P2: `huifu` only). Soft delete only.
3. **Credential reference binding** — Merchant and Channel both carry a
   `credential_ref` column populated with an `env://NAME` URI (validated
   against the regex `^env://[A-Z][A-Z0-9_]{2,127}$` at API AND DB
   layers).
4. **Fingerprint surfacing** — at bind-time the resolver materializes the
   referenced bytes once, computes
   `sha256(material).hex().substring(0, 8)`, persists the fingerprint
   with the binding row, then discards the `byte[]` copy. The honest
   wording: P1 §5.1 returns `String` from `System.getenv`; the bind path
   computes the digest and discards the local copy without logging. The
   string remains in JVM heap until GC. We do NOT claim cryptographic
   zeroization; auditor-facing language is "credential bytes are not
   logged, serialized, or written to `audit_event.details_json`".
5. **Provider SPI registry** — `mmpay-adapter-spi` exposes a
   `ProviderRegistry`; P2 registers `huifu`.
6. **Listing & pagination** — opaque cursor `(created_at_micros, id)`
   base64-encoded with explicit timezone (UTC); default `limit=50`,
   max `200`. Tie-breaker: `id` ASC at equal timestamps.
7. **Validation** — every input field is range-bounded; HTML-safe
   encoding on render; reserved provider codes (`none`, `mock`, `dummy`)
   rejected at API AND DB CHECK constraint.
8. **Frontend pages** — `/merchants`, `/merchants/:id`,
   `/merchants/:id/channels/new`, `/channels/:id`. RBAC-gated visibility
   AND route guard. axe-core gate covers the **union** of P1's five
   pages plus P2's four pages = nine pages total. Regression on any
   P1 page fails the build.
9. **Audit events** — `merchant.create`, `merchant.update`,
   `merchant.delete`, `channel.create`, `channel.update`,
   `channel.delete`, `credential_ref.bind`, `credential_ref.unbind`.
   Each registers a per-action schema. Each emit has both `result=accepted`
   and `result=rejected` shapes (rejected paths always emit one audit
   row).
10. **i18n parity** — `zh-CN`, `en-US`. Locale-contract test extended.
    All P2 strings declared as i18n keys; empty-state CTA key
    `page.merchants.empty.cta`.
11. **Idempotency** — POST endpoints accept `Idempotency-Key` header
    (UUIDv4); replay returns the original 201/422 with the same body
    for 24h.
12. **Tenant filter enforcement** — every query appends
    `WHERE tenant_id = :request_tenant`; inbound `tenant_id` rejected on
    POST/PATCH bodies.
13. **Frontend response-envelope adapter** — a parallel request instance
    for `/api/admin/*` consumes `application/problem+json` and threads
    `type/title/detail` into `showErrorMsg`. The soybean-style
    `code/msg` envelope path is preserved for legacy admin endpoints.

### 1.2 Out of Scope (P2)

- Payment-intent / transaction / refund endpoints.
- Webhook out / in code paths.
- Live provider connectivity tests (P3 with sandbox tunnel).
- Second provider adapter.
- `kms://` resolver implementation.
- Bulk import / CSV upload of merchants.
- Channel-level rate limits or per-channel feature flags.
- Lazy fingerprint mismatch detection on read paths (deferred to P3
  alongside the first credential-consuming code path; P2 only computes
  fingerprint at bind-time and at explicit "verify binding" admin
  action).
- Post-restore audit chain reseat (deferred to P5 release closure spec
  with a separate attestation-key design; P1's linear chain semantics
  are unchanged in P2).

## 2. Architecture

```
+-----------------------------------------------------------------+
|                     mmpay-app (P2 additions)                     |
|                                                                  |
|  +------------------+  +-------------------+  +---------------+  |
|  | Merchant REST    |  | Channel REST      |  | Verify Binding|  |
|  | /api/admin/      |  | /api/admin/       |  | (admin-only,  |  |
|  | merchants        |  | merchants/{id}/   |  |  on-demand)   |  |
|  |                  |  | channels          |  |               |  |
|  +--------+---------+  +---------+---------+  +-------+-------+  |
|           |                      |                    |          |
|  +--------v----------------------v--------------------v-------+  |
|  |  Domain services + DTO mappers (allowlist FAIL_ON_UNKNOWN)|  |
|  +--------+----------------------+--------------------+-------+  |
|           |                      |                    |          |
|  +--------v---------+  +---------v---------+  +-------v-------+  |
|  | merchants table  |  | channels table    |  | env:// resolve|  |
|  | (V100 ALTER)     |  | (V101 ALTER)      |  | (P1)          |  |
|  +------------------+  +-------------------+  +---------------+  |
|                                                                  |
|  +--------------------+   +-----------------------------+        |
|  | ProviderRegistry   |   | AuditWriter (P1)            |        |
|  | (huifu only)       |   |                             |        |
|  +--------------------+   +-----------------------------+        |
+------------------------------------------------------------------+
```

## 3. Data Model (Flyway migrations) — additive-only strategy

P2 does **not** rename or replace `V001__create_payment_core.sql`. Replacing
applied migrations breaks Flyway's checksum on every existing v0.3.0
deployment. P2 ships **additive ALTERs** under a new module-prefixed path
`db/migration/gateway/V100..V199` (the path P1 §3.0 reserved for gateway
migrations). The original `V001` becomes the canonical creation point.

### 3.1 V100 — extend `merchants` with binding columns

```sql
-- db/migration/gateway/V100__merchants_extend_binding.sql
ALTER TABLE merchants
  ADD COLUMN credential_ref VARCHAR(256) NULL,
  ADD COLUMN credential_fingerprint VARCHAR(8) NULL,
  ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'active'
    CHECK (status IN ('active', 'suspended', 'archived')),
  ADD COLUMN tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
  ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  ADD CONSTRAINT credential_ref_envonly
    CHECK (credential_ref IS NULL
           OR credential_ref ~ '^env://[A-Z][A-Z0-9_]{2,127}$');

-- Backfill: legacy `credential_handle` → bind to `env://__LEGACY__` placeholder
-- so the NOT NULL constraint can be added in V102 once admins re-bind.
UPDATE merchants
   SET credential_ref = 'env://LEGACY_PLACEHOLDER',
       credential_fingerprint = '00000000'
 WHERE credential_ref IS NULL;

CREATE INDEX merchants_tenant_status_idx
  ON merchants (tenant_id, status);
```

`credential_handle` (legacy column from `V001`) remains in place; P3 will
drop it in `V200__gateway_drop_legacy_handle.sql` once payment lifecycle
operates against `credential_ref` only.

### 3.2 V101 — extend `channels` with binding columns

```sql
-- db/migration/gateway/V101__channels_extend_binding.sql
ALTER TABLE channels
  ADD COLUMN credential_ref VARCHAR(256) NULL,
  ADD COLUMN credential_fingerprint VARCHAR(8) NULL,
  ADD COLUMN status VARCHAR(16) NOT NULL DEFAULT 'active'
    CHECK (status IN ('active', 'suspended', 'archived')),
  ADD COLUMN tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
  ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  ADD COLUMN updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  ADD CONSTRAINT channels_credential_ref_envonly
    CHECK (credential_ref IS NULL
           OR credential_ref ~ '^env://[A-Z][A-Z0-9_]{2,127}$'),
  ADD CONSTRAINT channels_provider_code_not_reserved
    CHECK (provider_code NOT IN ('none', 'mock', 'dummy'));

UPDATE channels
   SET credential_ref = 'env://LEGACY_PLACEHOLDER',
       credential_fingerprint = '00000000'
 WHERE credential_ref IS NULL;

CREATE INDEX channels_merchant_status_idx
  ON channels (merchant_id, status);
CREATE INDEX channels_provider_status_idx
  ON channels (provider_code, status);
```

### 3.3 V102 — archive-state terminality trigger

```sql
-- db/migration/gateway/V102__archive_terminal_trigger.sql
CREATE OR REPLACE FUNCTION reject_archive_resurrection()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
  IF OLD.status = 'archived' AND NEW.status <> 'archived' THEN
    RAISE EXCEPTION 'archived row is terminal: id=%', OLD.id
      USING ERRCODE = '23514';
  END IF;
  RETURN NEW;
END $$;

CREATE TRIGGER merchants_archive_terminal
  BEFORE UPDATE ON merchants
  FOR EACH ROW EXECUTE FUNCTION reject_archive_resurrection();

CREATE TRIGGER channels_archive_terminal
  BEFORE UPDATE ON channels
  FOR EACH ROW EXECUTE FUNCTION reject_archive_resurrection();
```

### 3.4 V103 — partial unique on active id (allow archived id reuse)

```sql
-- db/migration/gateway/V103__partial_unique_active_id.sql
-- merchants/channels still have PRIMARY KEY (id) — but the soft-delete
-- model needs a partial unique on (id) WHERE status<>'archived' so that
-- an admin can recreate an archived id without colliding. Implementation:
-- add a synthetic surrogate uuid PK and demote `id` to a unique-on-active
-- business key.
ALTER TABLE merchants ADD COLUMN row_uid UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE merchants DROP CONSTRAINT merchants_pkey;
ALTER TABLE merchants ADD PRIMARY KEY (row_uid);
CREATE UNIQUE INDEX merchants_id_active_uniq
  ON merchants (id) WHERE status <> 'archived';

ALTER TABLE channels ADD COLUMN row_uid UUID NOT NULL DEFAULT gen_random_uuid();
ALTER TABLE channels DROP CONSTRAINT channels_pkey;
ALTER TABLE channels ADD PRIMARY KEY (row_uid);
CREATE UNIQUE INDEX channels_id_active_uniq
  ON channels (id) WHERE status <> 'archived';
```

### 3.5 Soft-delete semantics

`merchant.delete` / `channel.delete` set `status='archived'`. The DB
trigger (V102) blocks resurrection. The partial unique index (V103)
allows a fresh row to reuse the business `id` after the previous one is
archived.

## 4. REST API

### 4.1 Endpoints

| Method | Path | Role | Body |
| --- | --- | --- | --- |
| `POST` | `/api/admin/merchants` | admin | `MerchantCreate` |
| `GET` | `/api/admin/merchants` | admin/ops/finance/auditor | — |
| `GET` | `/api/admin/merchants/{id}` | admin/ops/finance/auditor | — |
| `PATCH` | `/api/admin/merchants/{id}` | admin | `MerchantPatch` |
| `DELETE` | `/api/admin/merchants/{id}` | admin | — (soft-archive) |
| `POST` | `/api/admin/merchants/{id}/channels` | admin | `ChannelCreate` |
| `GET` | `/api/admin/merchants/{id}/channels` | admin/ops/finance/auditor | — |
| `GET` | `/api/admin/channels/{id}` | admin/ops/finance/auditor | — |
| `PATCH` | `/api/admin/channels/{id}` | admin | `ChannelPatch` |
| `DELETE` | `/api/admin/channels/{id}` | admin | — (soft-archive) |
| `POST` | `/api/admin/merchants/{id}/verify-binding` | admin | — (on-demand re-resolve + fingerprint compare) |
| `POST` | `/api/admin/channels/{id}/verify-binding` | admin | — (same) |

POST endpoints accept `Idempotency-Key` header; replay returns original
response (status, body) for 24h. List GETs: `limit, cursor, status`
query params.

### 4.2 Request shapes (allowlist DTOs, FAIL_ON_UNKNOWN_PROPERTIES=true)

```java
record MerchantCreate(
  @Pattern("[a-z0-9_-]{3,64}") String id,
  @Size(min=1, max=128) String displayName,
  @Pattern("^env://[A-Z][A-Z0-9_]{2,127}$") String credentialRef
) {}

record MerchantPatch(
  @Size(min=1, max=128) Optional<String> displayName,
  Optional<MerchantStatus> status,                   // active|suspended only
  Optional<CredentialRefPatch> credentialRef         // sealed: Set|Unbind
) {}

sealed interface CredentialRefPatch permits Set, Unbind {}
record Set(@Pattern(...) String value) {}
record Unbind() {}
```

PATCH semantics: field omitted = unchanged. `credentialRef` field with
`{type: "Unbind"}` triggers `credential_ref.unbind` audit.
`{type: "Set", value: "env://..."}` triggers `credential_ref.bind`. Body
is JSON Merge Patch (RFC 7396) shape, but field-level the deserializer
treats absence as unchanged and an explicit object as the operation.

### 4.3 Response shapes

`Merchant` and `Channel` responses **never** include resolved credential
bytes:

```json
{
  "id": "m_acme",
  "display_name": "Acme",
  "credential_ref": "env://ACME_MERCHANT_KEY",
  "credential_fingerprint": "a1b2c3d4",
  "status": "active",
  "created_at": "2026-05-19T08:00:00Z",
  "updated_at": "2026-05-19T08:00:00Z"
}
```

Cursor field on list responses:
```json
{
  "items": [...],
  "next_cursor": "eyJjcmVhdGVkX2F0X3VzIjoxNzE2MTAwMDAwMDAwMDAwLCJpZCI6Im1fYWNtZSJ9",
  "has_more": true
}
```

### 4.4 Error shape (RFC 7807 application/problem+json)

| Type | Status | Trigger |
| --- | --- | --- |
| `urn:mmpay:problem:credential-ref-invalid` | 422 | URI scheme not env://; or env name unset; or kms:// |
| `urn:mmpay:problem:provider-code-unknown` | 422 | code not in registry |
| `urn:mmpay:problem:provider-code-reserved` | 422 | `none / mock / dummy` |
| `urn:mmpay:problem:archived-target` | 409 | patch on archived merchant/channel |
| `urn:mmpay:problem:fk-archived-merchant` | 409 | new channel under archived merchant |
| `urn:mmpay:problem:idempotency-key-replay-mismatch` | 409 | same Idempotency-Key with different body |
| `urn:mmpay:problem:fingerprint-rebind-required` | 409 | only emitted by `/verify-binding` and at write-path use; never on read |
| `urn:mmpay:problem:tenant-id-rejected` | 422 | inbound POST/PATCH carries `tenant_id` |
| `urn:mmpay:problem:archived-id-reuse-collision` | 409 | new POST id collides with an active row of the same id |
| `urn:mmpay:problem:patch-mass-assignment-rejected` | 422 | unknown field in PATCH body |

The frontend `/api/admin/*` request instance maps each `type` to a
localized title + remediation hint (zh-CN + en-US); `LocaleContractTest`
asserts every URN has both locale entries.

## 5. Credential Binding Lifecycle

1. `POST /merchants` with `credential_ref=env://NAME`:
   - validate URI via P1 resolver;
   - resolve bytes (String per P1 §5.1);
   - reject empty / whitespace;
   - compute fingerprint; persist row; discard local String reference;
   - emit `credential_ref.bind` audit (result=accepted, new_fingerprint).
2. `PATCH /merchants/{id}` with `credentialRef: {type: "Set", ...}`:
   - new resolution + fingerprint;
   - emit `credential_ref.bind` audit
     (old_fingerprint, new_fingerprint, result=accepted).
3. `PATCH` with `credentialRef: {type: "Unbind"}`:
   - clear `credential_ref` and `credential_fingerprint`;
   - emit `credential_ref.unbind` audit (old_fingerprint).
4. `POST /verify-binding` (admin only): re-resolve; compute fingerprint;
   compare with persisted; if mismatch, emit
   `credential_ref.bind verify-result=stale` audit and return
   `urn:mmpay:problem:fingerprint-rebind-required`. Read paths never
   re-resolve.
5. Failed binds (validation, env-unset, scheme-invalid, kms-no-resolver,
   value-too-large) emit
   `credential_ref.bind result=rejected reason=<enum>` audit.

## 6. Frontend Pages

### 6.1 Routes

- `/merchants` — list + status filter; CTA `Create merchant` (admin
  only); ops sees empty-state with text "No merchants yet — contact
  your admin" instead of CTA.
- `/merchants/:id` — detail; channels list inline; archive button
  (admin); verify-binding button (admin).
- `/merchants/:id/channels/new` — channel create form (admin); ops/
  finance/auditor route guard redirects to `/merchants/:id`.
- `/channels/:id` — channel detail; archive button + verify-binding
  (admin only).

Route guards: `RbacRouteGuardTest` asserts non-admin attempting
`/merchants/:id/channels/new` is redirected to `/merchants/:id` with no
form render and no server 403.

### 6.2 Empty state

When `count(merchants) == 0` AND role=admin: single CTA card *"Create
your first merchant"* with i18n key `page.merchants.empty.cta`. When
role≠admin: read-only message *"No merchants yet — contact your admin"*
with key `page.merchants.empty.readonly`.

### 6.3 Credential field UI

Form input:
- Type: text input.
- Placeholder: i18n key `form.credentialRef.placeholder`
  (`env://YOUR_REFERENCE_NAME`).
- Validation regex (client + server): `^env://[A-Z][A-Z0-9_]{2,127}$`.
- Helper text from the provider descriptor: surfaces
  `requiredEnvKeys` if present (huifu adapter contributes).
- On submit success: form replaces the entered URI with a read-only
  badge: icon + text `env://NAME` + fingerprint chip with
  `aria-label="credential fingerprint a1b2c3d4"`. Status is conveyed
  by icon + text, never by color alone (PRD §9.2).
- The form NEVER offers a "paste raw key" alternative. AST static test
  `NoCredentialTextareaTest` asserts no `<textarea>` or
  `<input type="file">` exists in `views/merchants/**` or
  `views/channels/**`.

### 6.4 RBAC visibility & route guard

Server enforces RBAC unconditionally. UI hides write buttons for
non-admin and route-guards write routes to graceful redirects
(never a server 403 hit). `_builtin/403` is reserved for hard
unauthorized cases (e.g., expired session).

### 6.5 Locale parity

All P2 strings declared via `$t()`. zh-CN + en-US parity enforced by
extended `LocaleContractTest`. Brand-neutrality scanner re-runs on
post-`gen-route` artefacts (per P1 §8.5 hook).

### 6.6 axe-core gate

The `AccessibilityAxeTest` runs against the **union** of P1's five
pages (`/login`, `/setup`, `/users`, `/audit`, `/home`) and P2's four
pages (`/merchants`, `/merchants/:id`, `/merchants/:id/channels/new`,
`/channels/:id`) — nine pages total. Regression on any P1 page fails
the build.

## 7. Audit Events

P2 registers eight `action` schemas in the per-action allowlist
(P1 §3.5). Each schema includes `result ∈ {accepted, rejected}` and a
closed `reason` enum for rejected paths.

Schemas (`details_json` shape):

```
merchant.create:        {id, display_name, result, reason?}
merchant.update:        {id, changed_fields, result, reason?}
merchant.delete:        {id, result, reason?}
channel.create:         {id, merchant_id, provider_code, result, reason?}
channel.update:         {id, changed_fields, result, reason?}
channel.delete:         {id, result, reason?}
credential_ref.bind:    {entity_kind, entity_id, old_fingerprint?, new_fingerprint?, result, reason?, verify_result?}
credential_ref.unbind:  {entity_kind, entity_id, old_fingerprint, result, reason?}
```

`reason` enum (rejected): `env_unset`, `kms_no_resolver`, `empty_bytes`,
`whitespace_only`, `scheme_invalid`, `value_too_large`,
`provider_code_unknown`, `provider_code_reserved`, `archived_target`,
`fk_archived_merchant`, `tenant_id_rejected`, `mass_assignment_rejected`,
`idempotency_replay_mismatch`, `archived_id_reuse_collision`. Every 4xx
from P2's REST surface produces exactly one audit row;
`AuditEmissionParityContractTest` enumerates every error path and
asserts a corresponding audit row exists.

The PRD §6.4.3 forbidden-key regex
`(?i)(password|secret|key|token|signature|hash|cert|pem|license_payload)`
is unanchored; `credential_fingerprint`, `old_fingerprint`,
`new_fingerprint`, `display_name`, `merchant_id`, `provider_code`,
`changed_fields`, `entity_id`, `entity_kind`, `verify_result`, `result`,
`reason` all clear the regex. Parity asserted by
`AuditDetailsRegexParityTest` (P1 §3.5).

## 8. Provider Registry

```java
public interface ProviderDescriptor {
  String code();                       // "huifu"
  String displayName();
  Set<String> requiredEnvKeys();       // for UX hint only
}
```

`ProviderRegistry` is a Spring bean; adapters contribute via
`@Bean ProviderDescriptor huifuDescriptor()`. P2 registers `huifu` only.
The huifu adapter's `requiredEnvKeys` returns the canonical Huifu
sandbox env names (documented in `MMPay/docs/providers/huifu.md`); the
form surfaces these as helper text.

Static guard: any `ProviderDescriptor` whose `code()` returns `none`,
`mock`, or `dummy` is rejected at registry-init with a fail-fast error.

## 9. Failure Modes (Operator-Facing)

| Scenario | UI / API | Behavior |
| --- | --- | --- |
| Env target unset | bind | 422 `credential-ref-invalid` + audit `bind result=rejected reason=env_unset` |
| `kms://` URI submitted | bind | 422 `credential-ref-invalid` + audit `reason=kms_no_resolver` |
| Reserved provider code | channel create | 422 `provider-code-reserved` + audit `reason=provider_code_reserved` |
| PATCH on archived | patch | 409 `archived-target` + audit `reason=archived_target` |
| New channel under archived merchant | channel create | 409 `fk-archived-merchant` + audit `reason=fk_archived_merchant` |
| Idempotency replay with diff body | POST | 409 `idempotency-key-replay-mismatch` + audit |
| Verify-binding mismatch | verify-binding | 409 `fingerprint-rebind-required` + audit `verify_result=stale` |
| Inbound `tenant_id` in body | POST/PATCH | 422 `tenant-id-rejected` + audit `reason=tenant_id_rejected` |
| Active id collision | POST | 409 `archived-id-reuse-collision` + audit |
| Mass-assignment unknown field | POST/PATCH | 422 `patch-mass-assignment-rejected` + audit |

## 10. Test Inventory

Unit + integration + contract tests under `mmpay-app/src/test/java`
(integration uses Testcontainers Postgres 15):

1. `MerchantCrudContractTest` — happy paths + each error mapping.
2. `ChannelCrudContractTest` — same coverage.
3. `RbacEnforcementContractTest` — every endpoint × every role.
4. `RbacRouteGuardTest` — frontend Playwright; non-admin write-route
   redirects.
5. `PatchMassAssignmentRejectionTest` — unknown fields and reserved
   columns.
6. `ArchiveTerminalDbTriggerTest` — direct UPDATE to revive archived row
   raises 23514.
7. `PartialUniqueIdReuseTest` — archive id, recreate id, success.
8. `ProviderRegistryRejectsReservedTest` — fail-fast for none/mock/dummy.
9. `CredentialFingerprintBindTest` — bytes resolved → fingerprint
   persisted → local copy not retained in any introspectable bean
   reference.
10. `VerifyBindingMismatchTest` — change env value, call verify-binding,
    receive 409 + audit row.
11. `IdempotencyReplayTest` — same key + same body returns cached
    response; same key + diff body 409.
12. `TenantFilterEnforcementTest` — fixture inserts non-default tenant;
    API returns zero rows; POST body with `tenant_id` is rejected.
13. `CursorPaginationStabilityTest` — pages stable across deletes; tie-
    breaker correct at equal `created_at`.
14. `FlywayMigrationParityTest` — fresh DB applies V001..V103 cleanly;
    upgrade-from-v0.3.0 fixture also applies cleanly with no checksum
    error.
15. `AuditEmissionParityContractTest` — every error mapping in §9 emits
    exactly one audit row with the registered schema.
16. `AuditDetailsRegexParityTest` (re-run from P1) — confirms P2's new
    keys clear the forbidden regex.
17. `LocaleContractTest` (extended) — every new key has both
    zh-CN + en-US entries; brand scanner clean across catalogs.
18. `AccessibilityAxeTest` (extended) — nine-page union; no serious or
    critical violations on Chromium 120 axe-core 4.10.
19. `Rfc7807ProblemMappingFrontendTest` — every URN type maps to a
    localized title + remediation hint; falls back to a generic mapping
    if the type is unknown (graceful, never silent).
20. `NoCredentialTextareaTest` — AST scan over
    `views/{merchants,channels}/**` asserts no `<textarea>` or
    `<input type="file">`.

## 11. Acceptance Criteria

- All 20 tests in §10 green.
- `validate-ci.sh` and `validate-local.sh` (whichever ships in the MMPay
  repo) green; `release-gate.sh` green for `v0.4.0`.
- `bash scripts/governance/brand-neutrality-scan.sh` clean (NFKC
  normalization).
- `dependency:tree | grep -E "(nacos|sentinel|alibaba|gateway-server)"`
  remains empty (P1 acceptance preserved).
- Migrations V100..V103 apply cleanly on (a) fresh PG 15, (b)
  upgrade-from-v0.3.0 fixture (CI fixture: pre-applied V001 + new
  V100..V103).
- axe-core gate covers the nine-page union; zero serious/critical
  violations.
- Manually: an admin can create a merchant, attach a Huifu channel,
  bind `env://`, see fingerprint badge, archive both. ops user
  observes the same with no write buttons and no route hit-503.

## 12. Release & Tagging

- `v0.4.0` preview tag from `main` HEAD only; CODEOWNERS gate on
  `refs/tags/v0.*`; MMPay Images workflow `if` guard skips evidence on
  non-`v1.*` tags.
- Preview-tier digest evidence file
  `docs/release/preview/v0.4.0-image-digest.md` records image digest +
  workflow run URL + commit SHA.
- v0.3.0 → v0.4.0 upgrade: documented in
  `MMPay/docs/ops/upgrade.md` as additive Flyway migrations
  V100..V103 with no manual `flyway repair` required.

## 13. Risk Register

| Risk | Mitigation |
| --- | --- |
| Operator binds `env://NAME` while NAME is unset | Bind path returns 422 with audit row |
| Env value rotated under unchanged URI | `/verify-binding` admin action exposes mismatch; read paths unaffected (no false 409 storm) |
| Future PR adds raw-key textarea | `NoCredentialTextareaTest` AST scan |
| Future PR widens DB CHECK | `DbCredentialRefRegexParityTest` asserts DB regex string-equals API regex |
| Future PR introduces second tenant_id default | `TenantFilterEnforcementTest` |
| Future PR weakens PATCH allowlist | `PatchMassAssignmentRejectionTest` |
| Concurrent bind on same id | DB partial unique on active id (V103) |
| Resurrection via UPDATE | DB trigger (V102) |
| Brand leak via component generation | post-`gen-route` brand scanner re-run (P1 §8.5) |
| RFC 7807 collision with existing soybean envelope | parallel `/api/admin/*` request instance + `Rfc7807ProblemMappingFrontendTest` |
| Fingerprint mismatch storms on read | read paths do not re-resolve; only `/verify-binding` does |

## 14. Per-Phase Sequence (Updated)

P3 (next) — payment-intent + transaction + refund + reconciliation +
webhook out (with bulk re-dispatch + AbstractProviderCallbackContractTest)
+ first credential consumer that triggers lazy-bind detection + drop
legacy `credential_handle` column (`V200__gateway_drop_legacy_handle.sql`).

## 15. Debate Resolution Log

Four adversarial reviews conducted 2026-05-19 (security, ops/SRE +
data-migrations, implementation engineer, frontend/UX). 21 MUST-FIX
items received; all applied to P2 v1.1. Highlights:

- **V001 not replaced** — additive migrations V100..V103 only; no
  Flyway checksum break on upgrade (§3).
- **Lazy fingerprint detector** — moved off read paths; only
  `/verify-binding` admin action computes mismatch in P2; full lazy
  detection deferred to P3 (§5, §1.2).
- **Segmented chain reseat** — removed from P2; deferred to P5 with
  separate attestation-key design (§1.2).
- **PATCH mass assignment** — explicit DTO with FAIL_ON_UNKNOWN
  +`PatchMassAssignmentRejectionTest` + `urn:mmpay:problem:patch-mass-
  assignment-rejected` (§4.2, §10).
- **Archive terminality** — DB trigger V102 enforces (§3.3).
- **Active-id reuse** — partial unique on `(id) WHERE status<>archived`
  (V103); explicit problem URN on collision (§3.4, §4.4).
- **DB CHECK regex parity** — V100/V101 use exact regex matching API
  validator; `DbCredentialRefRegexParityTest` (§3.1, §13).
- **Tenant filter** — every query filters on `tenant_id`; inbound
  `tenant_id` rejected; `TenantFilterEnforcementTest` (§1.1.12, §10).
- **Idempotency-Key** — POST endpoints accept it; replay returns
  original 24h; `IdempotencyReplayTest` (§1.1.11, §10).
- **Audit shape for failed bind** — extended schema with
  `result/reason`; rejected path always emits one audit row;
  `AuditEmissionParityContractTest` (§7, §10).
- **Byte zeroization** — honest wording: bytes are not logged or
  serialized; cryptographic zeroization removed from claim (§1.1.4).
- **RFC 7807 vs soybean envelope** — parallel `/api/admin/*` request
  instance; `Rfc7807ProblemMappingFrontendTest` (§1.1.13, §10).
- **WCAG nine-page union** — explicit; regression on any P1 page
  fails the build (§1.1.8, §6.6).
- **Fingerprint badge a11y** — icon + text + aria-label normative
  contract (§6.3).
- **PATCH unbind semantics** — `CredentialRefPatch` sealed with
  `Set | Unbind`; field omission = unchanged (§4.2).
- **RBAC route guard** — non-admin write routes redirect gracefully
  (§6.4); `RbacRouteGuardTest` (§10).
- **Empty state per role** — admin sees CTA; non-admin sees read-only
  message (§6.2).
- **i18n keys** — all P2 strings via `$t()`; URN-to-locale parity
  required by `LocaleContractTest` (§4.4, §6.5).
- **post-gen-route brand scan** — re-run hook preserved from P1 (§6.5).
- **Cursor encoding** — explicit UTC microseconds + id tie-break (§1.1.6).
- **Provider helper text** — `requiredEnvKeys` surfaced in form (§6.3,
  §8).
- **NoCredentialTextareaTest** — AST scan over views (§6.3, §10).

Selected SHOULD-FIX deferred to v1.1: graceful "stale fingerprint"
non-blocking flag on list endpoints (revisit in P3); per-channel rate
limits; bulk import.