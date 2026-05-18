---
name: MMPay P1 Foundation Spec
date: 2026-05-19
spec_version: mmpay-p1-v1.1-post-debate
status: ready / passed-multi-agent-debate
target_repository: git@github.com:IMG-LTD/MMPay.git
target_audience: maintainer / contributor / external auditor
parent_prd: docs/superpowers/specs/2026-05-18-mmpay-product-design.md (v1.1)
based_on:
  - docs/mmpay-open-source-spec.md (mmpay-v0.1)
  - docs/v22-ga-closure-spec.md
  - docs/billing/webhook-signature.md
  - MMPay/docs/architecture/pig-backend-alignment.md
phase: P1 (foundation)
release_target: MMPay v0.3.0 preview tag
debate_resolution_log: §15
---

# MMPay P1 — Foundation Spec (v1.1)

## 0. Goal

Land the foundation that every later phase depends on: pig single-jar trim
(via vendoring), authentication + RBAC + service principal, the audit
`audit_event` HMAC chain (single-writer, server-allocated id, JVM-only
verifier), the brand-neutrality scanner, the `env://` reference resolver
(and the `kms://` parser-only stub), the first-run `/setup` landing
(token-gated), and the locale contract test. Result is a deployable
`v0.3.0` preview that an operator can log in to, configure RBAC users, and
read an empty audit table with a chain heartbeat.

P1 ships **no merchant CRUD, no payment endpoints, no webhook surface, no
provider adapter routing, no license relay**. Those are P2/P3/P4.

## 1. Scope

### 1.1 In Scope (P1)

1. **pig-trim vendoring**: fork `gitee.com/log4j/pig` at the pinned commit
   `28ef625701ebe047984661a61589330b9360d43e`, vendor `pig-auth/src/main/java`
   and `pig-upms-biz/src/main/java` into a new module `mmpay-iam/` under
   `backend/`. Rewrite `pig-common-*` dependencies to either local
   replacements or excluded — no Nacos, Sentinel, Feign, Spring Cloud
   Alibaba, MyBatis-Plus, Spring Cloud Gateway transitive arrives in the
   final jar. P1 acceptance includes `dependency:tree | grep -E
   "(nacos|sentinel|alibaba|gateway-server)"` returning empty.
2. **OAuth2 grants** via Spring Authorization Server (SAS) JDBC tables
   (chosen over the pig-original tables to avoid pulling in pig-common
   security): `password` (interactive admin/ops/finance/auditor),
   `refresh_token`, `client_credentials` (service principals). ROPC `password`
   grant is shipped knowing OAuth 2.1 deprecates it; rationale documented
   in §15 debate (single-tenant self-hosted admin tool; the cost of moving
   to PKCE-only for v1.0.0 outweighs the benefit). Rotation to PKCE is a
   v1.1 candidate.
3. **RBAC**: 4 user roles (`admin`, `ops`, `finance`, `auditor`) + 1 service
   principal kind. Role-permission matrix seeded by Flyway. Service
   principals are issued only via `client_credentials` and bound to at
   most one user role's read+write surface.
4. **First-run `/setup`** (token-gated): served when no admin row exists.
   Requires a one-time token printed to **stdout on first JVM boot** before
   accepting the bootstrap form. The form collects username, password,
   password-confirm, initial locale. Post-submit auto-login is forbidden;
   operator is redirected to `/login`.
5. **Bootstrap admin (env-driven, alternative path)**: optional env vars
   `MMPAY_BOOTSTRAP_ADMIN_USERNAME` + `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH`
   (bcrypt). On first boot **only** when no admin exists, the admin row
   is created (create-if-missing — never upsert). Subsequent restarts log
   `bootstrap_skipped: admin exists` regardless of env values. Both env
   vars are bound through a `@ConfigurationProperties` class with explicit
   `Sanitizer` configuration so they are redacted in
   `/actuator/env`, `/actuator/configprops`, and `/actuator/info`.
6. **`audit_event` table** (§3) with:
   - DB-level enforcement: `mmpay_app_role` granted only `INSERT, SELECT`;
     `UPDATE, DELETE, TRUNCATE` revoked.
   - Single-writer guarantee: every insert acquires
     `pg_advisory_xact_lock(audit_event_chain_lock_id)`; verified by
     `AuditChainSerializationTest` (concurrent N=64 writers, asserts strict
     monotone `id` and no two rows sharing `prev_row_hmac`).
   - Server-side id allocation via `nextval('audit_event_id_seq')` BEFORE
     INSERT; HMAC computed in JVM with the explicit id; row inserted in
     one statement with all fields including `row_hmac`.
   - `actor_kind ∈ {user, service, system}`.
   - Per-`action` allowlist schema registered at module init.
   - `details_json` regex (verbatim from PRD §6.4.3):
     `(?i)(password|secret|key|token|signature|hash|cert|pem|license_payload)`.
7. **Reference resolver `env://NAME`** for credential references; v1.0.0
   ships only this scheme. `kms://...` URI parses; if any row references
   `kms://` and `MMPAY_FAIL_OPEN_DEGRADED_UI` is unset, JVM exits with
   structured log `kms_reference_unresolvable exit=78`.
8. **KMS-degraded startup mode** (`MMPAY_FAIL_OPEN_DEGRADED_UI=true`): if
   set, JVM starts even if a `kms://` reference resolution fails;
   credentials marked unavailable; UI shows red `degraded` banner; only
   `admin` may rebind credentials. Default is **fail-closed**; the env
   must be explicitly set.
9. **Brand-neutrality CI scanner** `scripts/governance/brand-neutrality-scan.sh`
   with NFKC Unicode normalization and a YAML allowlist
   `governance/brand-allowlist.yaml`. The scanner runs in `validate-ci.sh`
   AND `validate-local.sh` (pre-merge parity).
10. **Locale-contract test** `tests/locale-contract.test.mjs` asserts
    `MMMail` and `Soybean` strings absent in shipped catalogs and `.vue`
    template literals except inside the integrations allowlist.
11. **Soybean de-scaffold**: complete inventory in §8.
12. **i18n** locales: **`zh-CN`, `en-US`** (parity with PRD §9.1 final
    decision; `zh-TW` deferred to post-v1.0.0). `mmpay-soybean-contract.mjs`
    is renamed to `mmpay-frontend-contract.mjs`.
13. **Accessibility baseline**: `/login`, `/setup`, `/users`, `/audit`,
    `/home` (dashboard) — PRD §9.2 amended to `dashboard, audit, setup,
    users` + `login` pre-auth route to align with what P1 ships. CI
    runs axe-core 4.10 against a pinned Chromium 120 in Playwright;
    "no serious or critical violations" gates the build; the rule
    set is axe-core's WCAG 2.1 AA bundle.

### 1.2 Out of Scope (P1)

- Merchant / channel / payment / refund / reconciliation domain endpoints.
- Outbound and inbound webhook code paths (only ArchUnit module rules
  land in P1 to constrain future PRs).
- License relay module beyond ArchUnit boundaries.
- `kms://` resolver implementations.
- Second-provider adapter.
- HA / multi-replica deploy (chain single-writer is single-instance).
- WCAG audit beyond the five primary pages above.
- `zh-TW` locale.

## 2. Architecture

```
+---------------------------------------------------------------+
|                       mmpay-app (single JVM)                   |
|                                                                |
|  +--------------+  +-----------------+  +------------------+   |
|  | mmpay-iam    |  | RBAC matrix     |  | audit-write      |   |
|  | (vendored    |  | (seeded V010)   |  | (HMAC chain;     |   |
|  |  pig-auth +  |  |                 |  |  advisory lock;  |   |
|  |  pig-upms)   |  |                 |  |  JVM-only HMAC)  |   |
|  +-------+------+  +--------+--------+  +---------+--------+   |
|          |                  |                     |            |
|  +-------v------------------v---------------------v---------+  |
|  |                Spring Security filter chain               |  |
|  +-------+----------------------+----------------------------+  |
|          |                      |                                |
|  +-------v---------+   +--------v----------+                     |
|  | /setup landing  |   | /api/admin/* REST |                     |
|  | (token-gated;   |   | (auth + RBAC)     |                     |
|  | server-rendered)|   |                   |                     |
|  +-----------------+   +-------------------+                     |
|                                                                  |
|  +--------------------+  +--------------------------+            |
|  | reference resolver |  | brand-neutrality scanner |            |
|  | (env:// only)      |  | (CI gate, NFKC, YAML     |            |
|  |                    |  |  allowlist)              |            |
|  +--------------------+  +--------------------------+            |
+------------------------------------------------------------------+
                         |
                         v
+------------------------------------------------------------------+
| Postgres                                                         |
|  - DB role `mmpay_migrate` (Flyway): SUPERUSER on mmpay schema   |
|  - DB role `mmpay_app_role` (runtime): INSERT/SELECT on          |
|    audit_event; UPDATE/DELETE/TRUNCATE revoked                   |
|  - audit_event verify is JVM-only; no SECURITY DEFINER function  |
+------------------------------------------------------------------+
```

## 3. Data Model (Flyway migrations)

### 3.0 Migration topology

To eliminate the cross-module ordering ambiguity flagged in debate, every
module reserves its own **prefixed** migration directory under
`db/migration/<module>/`:

- `db/migration/iam/` (mmpay-app, this spec): V100..V199.
- `db/migration/gateway/` (mmpay-gateway-core, P2 onward): V001..V099 (the
  existing V001 stays in place).
- `db/migration/audit/` (mmpay-app, this spec): V200..V299.

Flyway is configured with `flyway.locations=classpath:db/migration/iam,
classpath:db/migration/gateway,classpath:db/migration/audit`. The existing
V001 in mmpay-gateway-core is moved into `db/migration/gateway/V001__...`.

V002–V099 in `gateway/` are **reserved for P2** with no placeholder rows.

### 3.1 Migrations landed in P1

`V100__iam_auth_tables.sql` — Spring Authorization Server JDBC tables
(`oauth2_registered_client`, `oauth2_authorization`,
`oauth2_authorization_consent`) plus pig-trim tables (`sys_user`,
`sys_role`, `sys_user_role`, `sys_permission`, `sys_role_permission`).
`sys_user.kind` constrained to `{user, service}`. `sys_user.password_hash`
nullable (services have no password).

`V101__rbac_seed.sql` — seed data inserts the 4 user roles + matrix from
PRD §2.1. RBAC matrix is the source of truth; checked at boot against an
ArchUnit-style assertion that no `@PreAuthorize` references a role outside
the seeded set.

`V200__audit_event.sql`:
```sql
CREATE SEQUENCE audit_event_id_seq;

CREATE TABLE audit_event (
  id              BIGINT PRIMARY KEY,
  ts              TIMESTAMPTZ NOT NULL,
  actor_kind      VARCHAR(16) NOT NULL CHECK (actor_kind IN ('user','service','system')),
  actor_id        VARCHAR(64),
  action          VARCHAR(64) NOT NULL,
  target_kind     VARCHAR(32) NOT NULL,
  target_id       VARCHAR(128),
  request_id      VARCHAR(64),
  before_hash     CHAR(64),
  after_hash      CHAR(64),
  details_json    JSONB,
  prev_row_hmac   CHAR(64),
  row_hmac        CHAR(64) NOT NULL,
  tenant_id       VARCHAR(32) DEFAULT 'default'
);

CREATE INDEX idx_audit_ts ON audit_event (ts);
CREATE INDEX idx_audit_actor ON audit_event (actor_kind, actor_id);
CREATE INDEX idx_audit_action ON audit_event (action);

-- Reserved for P5 cached anchor (no migration cost later)
ALTER TABLE audit_event ADD COLUMN chain_anchor BOOLEAN DEFAULT FALSE;
CREATE INDEX idx_audit_anchor ON audit_event (chain_anchor) WHERE chain_anchor = TRUE;
```

`V201__audit_role_grants.sql`:
```sql
DO $$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'mmpay_app_role') THEN
    CREATE ROLE mmpay_app_role NOLOGIN;
  END IF;
END$$;

GRANT USAGE ON SEQUENCE audit_event_id_seq TO mmpay_app_role;
GRANT SELECT, INSERT ON audit_event TO mmpay_app_role;
REVOKE UPDATE, DELETE, TRUNCATE ON audit_event FROM mmpay_app_role;
GRANT mmpay_app_role TO mmpay;  -- runtime user inherits the role
```

The runtime DSN connects as user `mmpay` and explicitly `SET ROLE
mmpay_app_role` on every new connection (Hikari `connection-init-sql`).

`V202__audit_chain_lock_key.sql` — defines the advisory-lock key
constant `audit_event_chain_lock_id = 7341`.

### 3.2 Audit HMAC chain — algorithm

Algorithm pseudocode (JVM, never SQL):

```
key = base64Decode(env('MMPAY_AUDIT_HMAC_KEY'))   // ≥32 bytes after decode
assert key.length >= 32 else fail("audit key too short")

inside one DB transaction:
  pg_advisory_xact_lock(audit_event_chain_lock_id)
  prev = SELECT row_hmac FROM audit_event ORDER BY id DESC LIMIT 1   // NULL on first row
  id   = SELECT nextval('audit_event_id_seq')
  ts   = now()                                  // app clock
  payload = canonicalize(id, ts, actor_kind, actor_id, action,
                         target_kind, target_id, request_id,
                         before_hash, after_hash, details_json,
                         prev, tenant_id)
  row_hmac = HMAC_SHA256(key, payload).hex()
  INSERT INTO audit_event (id, ts, …, prev_row_hmac=prev, row_hmac=row_hmac, …)
```

The advisory lock is per-transaction; concurrent inserts serialize, prev
reads always observe the latest committed row.

`details_json` write path runs the regex
`(?i)(password|secret|key|token|signature|hash|cert|pem|license_payload)`
against keys; any match throws `AuditDetailsLeakException` and the audit
write fails closed (request rolls back). Test:
`AuditDetailsRegexParityTest` loads PRD §6.4.3 and this spec §3.2 and
asserts string equality.

### 3.3 Audit chain verification

Verification runs **only inside the JVM**. There is no SQL
`audit_chain_verify` function. The endpoint `/api/admin/audit/verify`
(role: `admin` or `auditor`) replays rows in id order, recomputes
`row_hmac`, and returns `{from_id, to_id, ok, first_break_id?}`. Reads
`MMPAY_AUDIT_HMAC_KEY` from the JVM process env only.

`audit_event` heartbeat row: on every successful JVM startup, a single
`system.start` audit event is emitted with `actor_kind='system'` and
`details_json={"version": "<git-sha>"}`. This disambiguates an empty
audit table (broken pipeline) from a quiet system (latest event is a
recent `system.start`).

### 3.4 Audit append-only enforcement

Three layers:

1. **Code**: `AuditWriter` is the only writer; `AuditWriter.emit(...)` is
   the only public API. `AuditAppendOnlyTest` greps source for any
   `UPDATE audit_event` or `DELETE FROM audit_event` and fails the build
   on any match (including in migrations).
2. **DB-level**: `V201` revokes UPDATE/DELETE/TRUNCATE.
3. **Runtime**: `AuditRoleEnforcementContractTest` connects with the
   runtime DSN, attempts `UPDATE audit_event SET ts = now() WHERE id = 1`
   and asserts SQL state `42501` (insufficient privilege).

### 3.5 Audit details_json forbidden-key regex

Verbatim from PRD §6.4.3:
`(?i)(password|secret|key|token|signature|hash|cert|pem|license_payload)`.

Stored as the constant `AuditDetails.FORBIDDEN_KEY_REGEX`. Mutation tests
plant `apiKey`, `content_hash`, `tls_cert`, `pem_block`, `license_payload`
and assert all are rejected.

## 4. Authentication & Authorization

### 4.1 Grants

- `password` (ROPC) for interactive humans. Documented as deprecated by
  OAuth 2.1; rotation to PKCE flagged for v1.1 (§15 debate).
- `refresh_token`.
- `client_credentials` for service principals.

### 4.2 Tokens

- Access token: opaque (DB-backed), lifetime 30m. Opaque chosen over JWT
  to keep revocation immediate (PRD §6 implicit decision; debate §15).
- Refresh token: opaque, lifetime 7d, rotation on use.
- Service principal token: same opaque scheme; no refresh; lifetime 1h.

### 4.3 Service principal

`POST /api/admin/service-principals` (admin-only) creates a row in
`sys_user` with `kind='service'`, generates a `client_id` + `client_secret`,
and binds the principal to one user role's surface. Secret returned once;
fingerprint stored in `sys_user`. Audit event:
`iam.service-principal.create`.

### 4.4 `/actuator` exposure

- `health`, `info` exposed unauthenticated (info is heavily filtered).
- `env`, `configprops`, `metrics` require `admin` role.
- `Sanitizer` configured with explicit closed allowlist. Names matching
  `(?i)(password|secret|key|token|signature|cert|pem|hmac)` are redacted.
  `BootstrapHashSanitizationTest` and `AuditKeySanitizationTest` assert
  `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH`, `MMPAY_AUDIT_HMAC_KEY`, every
  `env://NAME` discovered at boot, and `MMPAY_OAUTH_*` patterns are
  redacted from all three actuator endpoints.

## 5. Reference Resolver

### 5.1 Schemes

- `env://NAME` — resolved as `System.getenv("NAME")`. NAME validated
  against `^[A-Z][A-Z0-9_]*$`. Trim trailing whitespace; reject empty
  values. Reject values >64 KiB.
- `kms://<scheme>/<path>` — parses; resolution always fails with
  `kms_no_resolver_registered` in v1.0.0. The URI shape is reserved.

### 5.2 Failure modes

- Reference unresolvable + `MMPAY_FAIL_OPEN_DEGRADED_UI=false` (default):
  JVM exits with code 78, structured log
  `kms_reference_unresolvable name=<reference> reason=<...>`.
- Reference unresolvable + `MMPAY_FAIL_OPEN_DEGRADED_UI=true`: JVM
  starts; UI banner red; affected credentials `unavailable`; only
  `admin` may rebind references.

## 6. /actuator hardening — see §4.4.

## 7. /setup landing

### 7.1 Lifecycle

- Served when `count(sys_user WHERE role='admin' AND kind='user') = 0`.
- Returns `404` thereafter.
- Server-rendered (Thymeleaf) — sidesteps SPA bundle needs and simplifies
  CSRF mitigation (no JS dependency on bootstrap).
- `UNIQUE INDEX uniq_admin_user ON sys_user (role) WHERE role='admin' AND
  kind='user'` enforces single-admin-on-bootstrap at the DB layer.

### 7.2 Token gate

- On first JVM boot, if no admin row exists AND no
  `MMPAY_BOOTSTRAP_ADMIN_*` env is set, the JVM generates a 32-byte random
  token, prints to **stdout** with the line
  `mmpay-setup-token: <token>` (visible in `docker logs`), and rejects
  any `/setup` POST without `X-Setup-Token: <token>` header.
- Operator copies the token from logs and submits it with the form.
- After successful bootstrap the token is invalidated (memory wipe + DB
  flag).
- If `MMPAY_BOOTSTRAP_ADMIN_*` env is set, `/setup` returns 404 from
  the start (env-driven path takes precedence).

### 7.3 UX

- Form fields: `username` (3–64 chars, `^[a-z][a-z0-9._-]{2,63}$`),
  `password` (8–128 chars, `MMPay-Password-Policy.v1`), `password
  confirm`, `initial_locale` (zh-CN | en-US, default by Accept-Language).
- Password-strength meter is client-side hint only.
- Post-submit: redirect to `/login`. **No auto-login.**
- `audit_event` row emitted with `actor_kind='system'`,
  `action='iam.bootstrap.complete'`, `target_kind='user'`,
  `target_id=<new-admin-id>`.

### 7.4 Race protection

- Single-flight: bootstrap controller acquires `pg_advisory_xact_lock`
  on key `iam_bootstrap_lock_id = 7340` for the duration of the POST.
- Rate limit: 5 POSTs per IP per minute, in-memory bucket; exhaustion
  returns 429.

### 7.5 Failure modes

| Failure | Operator sees |
| --- | --- |
| Token mismatch | 401 + log; no audit row (the request never enters AuditWriter) |
| Form validation | 400 + structured field errors |
| DB lock contention | 503 + retry-after 5s |
| Flyway migration mid-run | 503 + maintenance page until migrations complete |

## 8. Soybean De-scaffold Inventory (Complete)

Every entry is a P1 task. Brand-neutrality scanner asserts these in
addition to the locale catalog scan.

### 8.1 Source files modified

| Path | Action |
| --- | --- |
| `frontend-admin/src/views/home/index.vue` | Replace with neutral dashboard |
| `frontend-admin/src/views/home/modules/header-banner.vue` | Replace banner; drop `soybean.jpg` reference |
| `frontend-admin/src/views/home/modules/project-news.vue` | Delete file (entire module gone) |
| `frontend-admin/src/views/home/modules/*.vue` | Audit each; replace any soybean copy |
| `frontend-admin/src/views/_builtin/login/modules/pwd-login.vue` | Remove default `userName: 'Soybean'` |
| `frontend-admin/src/components/custom/soybean-avatar.vue` | Rename to `default-avatar.vue`; replace asset |
| `frontend-admin/src/layouts/modules/global-footer/index.vue` | Replace footer text; remove `MMPay Admin · UI based on soybean-admin` line |
| `frontend-admin/src/layouts/modules/theme-drawer/.../watermark-settings.vue` | Replace `placeholder="SoybeanAdmin"` with `placeholder="MMPay"` |
| `frontend-admin/src/locales/langs/en-us.ts` | Strip soybean copy in lines 109, 302–306 |
| `frontend-admin/src/locales/langs/zh-cn.ts` | Strip soybean copy in lines 98, 298–302 |

### 8.2 Asset files removed

- `frontend-admin/src/assets/imgs/soybean.jpg` — deleted; replace with
  neutral `default-avatar.svg`.

### 8.3 Theme preset rename

- `frontend-admin/src/theme/preset/azir.json` → `frontend-admin/src/theme/preset/preset-a.json`.
- Preset key in `theme-store` updated.

### 8.4 Workspace metadata

- `frontend-admin/package.json`: replace `name`, `description`,
  `keywords`, `author`, `homepage`, `bugs.url`, `repository.url`,
  `website` with MMPay-owned values. Existing dependency packages whose
  npm name is `@soybeanjs/*` are **allowlisted** in
  `governance/brand-allowlist.yaml` under the `npm-package-name` category
  with an audit comment; their import sites use them by package name and
  do not produce default-screen text.
- `frontend-admin/.env`: replace `VITE_APP_DESC` value to `MMPay
  payment operations console`.
- `frontend-admin/README.md`: rewrite first three paragraphs; UPSTREAM
  reference stays in `UPSTREAM.md` only.
- `frontend-admin/scripts/mmpay-soybean-contract.mjs` →
  `frontend-admin/scripts/mmpay-frontend-contract.mjs`.

### 8.5 Auto-generated artefacts

`src/router/elegant/{transform,routes,imports}.ts` and
`src/typings/{components,elegant-router}.d.ts` regenerate on every
`gen-route`. P1 ships a post-`gen-route` hook
(`scripts/strip-upstream-comments.mjs`) that runs before stage and
strips the `https://github.com/soybeanjs/...` comment URLs and the
`SoybeanAvatar` typing reference. The hook is part of `gen-route`'s
package.json entry. The `default-avatar.vue` rename feeds the typing
regeneration so the brand-neutral name is the auto-generated one.

### 8.6 Scanner allowlist

`governance/brand-allowlist.yaml`:

```yaml
literal_categories:
  workspace_dep_names:
    pattern: '@soybeanjs/.*'
    paths:
      - frontend-admin/package.json
      - frontend-admin/pnpm-lock.yaml
      - frontend-admin/uno.config.ts
      - frontend-admin/eslint.config.js
    rationale: workspace dep package names; not default-screen text
  attribution_files:
    paths:
      - LICENSE
      - NOTICE
      - frontend-admin/UPSTREAM.md
    rationale: required attribution artifacts
  ci_artifacts:
    paths:
      - .github/workflows/**/*.yml
    pattern: 'IMG-LTD/MMMail'
    rationale: GitHub org/repo URLs are not brand-text
  generated_typings:
    paths:
      - frontend-admin/src/typings/components.d.ts
      - frontend-admin/src/typings/elegant-router.d.ts
      - frontend-admin/src/router/elegant/*.ts
    rationale: regenerated by gen-route; post-process strips brand URLs
```

The scanner NFKC-normalizes input before grep so full-width
`ＭＭmail` and `Soyｂean` are caught.

## 9. ArchUnit Module Boundaries

P1 lands the rules even though P3/P4 modules are stubs:

- `mmpay-license-relay`: may depend only on `java.net.http`, `java.nio`,
  `slf4j-api`. Forbidden artifacts (deny-list): Jackson, SnakeYAML,
  protobuf, Gson. Forbidden calls: `MessageDigest.update(payload)`,
  `new String(payload, ...)`, `Files.write(*, payload, ...)`,
  reflection on payload bytes. Logger calls must not receive the payload.
- `mmpay-webhook-out`: any class implementing `OutboundWebhookSerializer`
  in any module is repo-wide grep-gated for the literals `edition`,
  `seats`, `features`, `issuedAt`, `expiresAt`. Gate lives in
  `governance/webhook-out-five-field-scan.sh` with CODEOWNERS reviewer
  required for changes. Static gate lands in P1 even though serializer
  classes don't yet exist (the gate is a no-op with assertion that no
  class implements the interface; gates flip on as P3 lands code).

## 10. Test Inventory

Integration / contract tests added in P1:

| Test | Asserts |
| --- | --- |
| `IamRoleSeedTest` | RBAC matrix in V101 = PRD §2.1 |
| `ServicePrincipalGrantTest` | `client_credentials` issues opaque token; secret returned once; fingerprint stored |
| `BootstrapCreateIfMissingTest` | env-driven path creates only when no admin exists; second boot is no-op |
| `BootstrapHashSanitizationTest` | hash redacted in env/configprops/info |
| `AuditKeySanitizationTest` | `MMPAY_AUDIT_HMAC_KEY` redacted in all actuator endpoints |
| `AuditAppendOnlyTest` | no UPDATE/DELETE on audit_event in src or migrations |
| `AuditRoleEnforcementContractTest` | runtime DSN cannot UPDATE/DELETE; SQLState 42501 |
| `AuditDetailsRegexParityTest` | spec regex == PRD regex (string equality) |
| `AuditChainSerializationTest` | N=64 concurrent writers produce strict monotone id and unique prev_row_hmac |
| `AuditChainHmacForgeryTest` | flipping any byte in any stored row breaks chain verify |
| `AuditChainHeartbeatTest` | every JVM start emits one `system.start` row |
| `EnvResolverValidationTest` | name regex, empty value, oversize value, missing var |
| `KmsParseFailFastTest` | `kms://` reference + default mode → exit 78 |
| `KmsParseDegradedModeTest` | `kms://` + degraded mode → JVM up + UI banner |
| `BrandNeutralityScannerTest` | NFKC catches `ＭＭmail`; allowlist exempts known paths |
| `LocaleContractTest` | catalogs and `.vue` template literals free of forbidden brand strings |
| `AccessibilityAxeTest` | `/login`, `/setup`, `/users`, `/audit`, `/home` zero serious/critical |
| `SetupRouteLifecycleTest` | 200 with token / 401 without / 404 after admin exists |
| `SetupRequiresFirstBootTokenTest` | POST without token rejected |
| `SetupSingleFlightTest` | concurrent POSTs serialize via advisory lock; only one admin row |
| `SetupRateLimitTest` | 6th POST/min/IP returns 429 |
| `PigTrimDependencyHygieneTest` | `dependency:tree` excludes nacos/sentinel/alibaba/gateway-server/feign |
| `MigrationModulePrefixTest` | every migration lives under `db/migration/{iam,gateway,audit}/` |

All tests live under `backend/<module>/src/test` (Java) or
`frontend-admin/tests` (Node) or `tests/` (root governance).

## 11. Acceptance Criteria

P1 acceptance is a single command sequence run on a clean checkout:

1. `bash scripts/validate-local.sh` passes (includes brand-neutrality
   scanner; pre-merge parity with CI).
2. `mvn -f backend/pom.xml -DskipTests=false verify` passes — all tests
   in §10 green.
3. `pnpm --filter mmpay-frontend-admin run test` passes — locale
   contract, axe-core, scanner, frontend tests green.
4. `docker compose -f deploy/docker-compose.yml up --build -d` starts
   without manual intervention. The compose file is regenerated to
   include `MMPAY_AUDIT_HMAC_KEY` (auto-generated on first up via
   `scripts/dev-gen-audit-key.sh` if absent in `.env.dev`),
   `MMPAY_FAIL_OPEN_DEGRADED_UI=false`, and the `mmpay_app_role` is
   created via `deploy/postgres/init/01-create-role.sql`.
5. `curl -fsS http://localhost:8080/actuator/health` returns 200.
6. `docker logs mmpay | grep mmpay-setup-token` returns the
   one-time token.
7. Operator hits `http://localhost:8080/setup`, posts with token,
   creates admin, redirected to `/login`. Logs in. Lands on
   `/home`. `/audit` shows ≥ 1 `system.start` event +
   `iam.bootstrap.complete`.
8. `curl /api/admin/audit/verify?from=1&to=last` (admin token) returns
   `{ok: true}`.
9. `git tag -a v0.3.0 -m "MMPay v0.3.0 P1 preview"` (CODEOWNERS gate
   on tag ref; tag pushable only from `main` HEAD by an admin). The
   `MMPay Images` workflow runs and produces an image with digest;
   `docs/release/preview/v0.3.0-image-digest.md` records the digest
   (preview tier, not full evidence).

## 12. Failure Modes (Operator-Facing)

| Failure | Surface | Behavior |
| --- | --- | --- |
| Login attempt before `/setup` complete | `/login` | redirects to `/setup` if reachable; 503 maintenance otherwise |
| Bootstrap env vars set but invalid hash | startup | JVM exit 78; log `bootstrap_hash_invalid` |
| Bootstrap env vars unset, `/setup` token lost | startup | operator restarts container; new token printed |
| Audit insert fails (DB role wrong) | request path | request rolls back; `audit_role_violation` log; 500 to caller; metric `audit_insert_failures_total` increments |
| Audit chain key missing | startup | JVM exit 78; log `audit_key_missing` |
| Audit chain key too short | startup | JVM exit 78; log `audit_key_too_short` |
| KMS reference present, default fail-closed | startup | JVM exit 78; log `kms_reference_unresolvable` |
| KMS reference present, degraded mode | startup | JVM up; UI red banner; admin can rebind |
| Audit chain verify failure | UI / API | banner: "audit chain integrity break detected at row N"; contact maintainer |

## 13. Observability

Prometheus metrics added in P1:

- `audit_insert_total{actor_kind, action}`
- `audit_insert_failures_total{reason}`
- `audit_chain_breaks_total` (incremented by background verifier on
  scheduled run; P1 ships a daily verify job that sets this gauge)
- `bootstrap_attempts_total{outcome}`
- `setup_landing_views_total`
- `setup_token_mismatch_total`
- `oauth_token_issue_total{grant_type}`

Structured log events: `bootstrap_skipped`, `bootstrap_completed`,
`audit_key_missing`, `kms_reference_unresolvable`,
`audit_chain_break_detected`, `mmpay_setup_token`.

## 14. Release & Tagging

- v0.3.0 is a **preview** tag; no full external evidence required.
- Preview-tier digest evidence file
  `docs/release/preview/v0.3.0-image-digest.md` records image digest
  + workflow run URL + commit SHA. This is a lightweight precursor to
  the GA template; the GA template `docs/release/mmpay-image-digest-evidence-template.md`
  authored in P5 is the binding template.
- Tag policy: `v0.x.0` previews push from `main` HEAD only; CODEOWNERS
  gate on `refs/tags/v0.*`. The MMPay Images workflow has an `if` guard
  to skip evidence-gating for non-`v1.*` tags.

## 15. Debate Resolution Log

Four adversarial reviews conducted 2026-05-18 (frontend/UX, security,
ops/SRE, implementation engineer). 22 MUST-FIX items received; all
applied to P1 v1.1. Highlights:

- **Pig-trim path locked** to forking + vendoring at pinned commit
  (§1.1.1). Rewrote ingestion plan with explicit dep-tree exclusion gate.
- **OAuth2 picker locked** to Spring Authorization Server JDBC tables
  (§4.1, §4.2). ROPC `password` grant rationale documented; PKCE
  flagged as v1.1 candidate.
- **Token shape locked** to opaque (DB-backed) for revocation immediacy.
- **Migration topology** restructured to module-prefixed paths
  (`db/migration/{iam,gateway,audit}/`) with V100..V199 / V001..V099 /
  V200..V299 ranges (§3.0). Existing V001 moves into `gateway/`.
- **Audit chain id allocation** — explicit `nextval` BEFORE INSERT;
  `BIGSERIAL` removed; `DEFAULT now()` removed from `ts`; HMAC computed
  in JVM (§3.1, §3.2).
- **Audit chain concurrency** — single-writer via
  `pg_advisory_xact_lock(audit_event_chain_lock_id)`;
  `AuditChainSerializationTest` added (§3.2, §10).
- **Audit verifier location** — JVM-only; the SQL `audit_chain_verify`
  function dropped in favor of `/api/admin/audit/verify` endpoint to
  avoid SECURITY DEFINER + key-storage trap (§3.3).
- **Audit chain heartbeat** — `system.start` row on every JVM boot
  (§3.3). Disambiguates empty-vs-broken for auditor.
- **Audit append-only** — three-layer enforcement (code grep + DB revoke
  + runtime DSN test); `AuditRoleEnforcementContractTest` added (§3.4).
- **Audit details_json regex** — verbatim from PRD §6.4.3; parity test
  added (§3.5).
- **Bootstrap admin** — create-if-missing only; never upsert (§1.1.5).
- **Bootstrap admin redaction** — Sanitizer allowlist enumerated;
  `BootstrapHashSanitizationTest` + `AuditKeySanitizationTest` added (§4.4).
- **/setup token gate** — out-of-band token printed on first boot; POST
  requires `X-Setup-Token`; rate limit 5/min/IP; advisory-lock single-
  flight; UNIQUE INDEX on admin row (§7).
- **/setup UX** — server-rendered Thymeleaf; no auto-login post-submit;
  initial locale field; explicit locale by Accept-Language (§7.3).
- **/setup audit emission** — bootstrap completion emits
  `iam.bootstrap.complete` with `actor_kind='system'` (§7.3).
- **`/actuator` redaction allowlist** — closed; explicit name patterns
  redacted; non-admin cannot reach `env` (§4.4).
- **Reference resolver** — `env://` scheme strict validation; `kms://`
  parses but fails fast unless degraded mode (§5).
- **Five-field static gate** — repo-wide for any `OutboundWebhookSerializer`
  implementer; CODEOWNERS-gated; lands in P1 even before P3 code (§9).
- **Soybean de-scaffold** — full inventory (10 files modified, 1 asset
  deleted, 1 preset renamed, workspace metadata + .env + README +
  scripts rewritten + auto-generated artefacts post-processed) (§8).
- **Brand-neutrality scanner** — NFKC normalization + YAML allowlist;
  runs in pre-merge AND CI (§8.6).
- **Locale shipped** — aligned to PRD §9.1: `zh-CN + en-US` only;
  `zh-TW` deferred. P1 §1.1.12 rewritten.
- **WCAG pages aligned** — five pages: `dashboard, audit, setup, users,
  login`; PRD §9.2 amendment noted (§1.1.13). axe-core 4.10 + Chromium
  120 pinned via Playwright.
- **docker-compose** regenerated to include `MMPAY_AUDIT_HMAC_KEY`,
  degraded-mode env, role-creation init script (§11.4).
- **mmpay_app_role bootstrap** — explicit role creation in postgres init
  scripts; runtime `SET ROLE` on every connection (§3.1, §11.4).
- **Audit HMAC key lifecycle** — entropy ≥256 bits; backed up alongside
  DB dump in P5 backup-restore drill; loss is permanent forensic loss
  (§3.2, PRD §9.4 cross-link).
- **v0.3.0 preview tag policy** — tag from `main` only; CODEOWNERS
  gate on `refs/tags/v0.*`; workflow `if` guard skips evidence on
  non-`v1.*` tags (§14).
- **Auto-generated typings** — post-`gen-route` strip script runs
  in package.json hook (§8.5).

Selected SHOULD-FIX deferred to v1.1: PKCE migration, key rotation tooling
(would break chain by design — accepted), HA replication design.
