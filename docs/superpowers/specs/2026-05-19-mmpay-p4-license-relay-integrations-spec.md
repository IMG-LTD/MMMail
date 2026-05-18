---
name: MMPay P4 License Relay & Integrations Spec
date: 2026-05-19
spec_version: mmpay-p4-v1.1-post-debate
status: ready / passed-multi-agent-debate
target_repository: git@github.com:IMG-LTD/MMPay.git
target_audience: maintainer / contributor / external auditor / IMG-LTD vendor
parent_prd: docs/superpowers/specs/2026-05-18-mmpay-product-design.md (v1.1)
parent_spec_p1: docs/superpowers/specs/2026-05-18-mmpay-p1-foundation-spec.md (v1.1)
parent_spec_p2: docs/superpowers/specs/2026-05-19-mmpay-p2-merchant-channel-spec.md (v1.1)
parent_spec_p3: docs/superpowers/specs/2026-05-19-mmpay-p3-payment-lifecycle-spec.md (v1.1)
based_on:
  - docs/mmpay-open-source-spec.md (governance §11)
  - docs/billing/private-billing-evidence-template.md
  - docs/v22-external-evidence-checklist.md
  - MMPay/backend/mmpay-license-relay/* (existing scaffold)
  - MMPay/scripts/render-e2e-evidence.sh + validate-e2e-evidence.sh (existing)
phase: P4 (license relay + integrations + e2e renderer hardening)
release_target: MMPay v0.6.0 preview tag
depends_on: P1 v0.3.0 + P2 v0.4.0 + P3 v0.5.0
external_dependency: IMG-LTD vendor demo signed license + vendor mTLS CA bundle
debate_resolution_log: §15
---

# MMPay P4 — License Relay + Integrations + E2E Renderer (v1.1)

## 0. Goal

Land the **opaque license-relay forwarder** (vendor → upstream consumer
bytes pipe with hardened defenses), the **data-driven Integrations /
Webhook Upstreams** UI, the **hardened e2e evidence renderer +
validator**, and the **vendor-facing relay contract document**.

After P4 ships, with `MMPAY_LIVE_PROVIDER_CALLS=true`, a real Huifu
sandbox merchant onboarded, AND an IMG-LTD vendor demo signed license
delivered:

- Vendor calls `POST /api/license-relay/v1/forward` (mTLS-gated, rate-
  limited) with an opaque signed-license blob.
- MMPay forwards bytes verbatim through a private HttpClient to the
  upstream's webhook endpoint.
- Audit row `license_relay.forwarded` records target id, byte count,
  payload sha256, http outcome — never payload, never decoded fields.
- Operator inspects relay activity via `/integrations` (data-driven UI).
- `scripts/render-e2e-evidence.sh` + `scripts/validate-e2e-evidence.sh`
  produce the v0.6.0 evidence file (preview-tier; v1.0.0 GA evidence
  is P5).

P4 ships **no GA tag, no image-digest verifier, no consolidated runbook**
— those are P5.

## 1. Scope

### 1.1 In Scope (P4)

1. **License relay forwarder (split architecture per debate M1)**:
   - **Controller** lives in `mmpay-app` (`com.imgltd.mmpay.app.relay.LicenseRelayController`).
     Spring Web handles routing, request parsing, mTLS authentication;
     this module already pulls Spring Boot transitive deps so the
     ArchUnit deny-list does not apply here.
   - **Forwarder** lives in `mmpay-license-relay/` and remains under
     the strict ArchUnit / dep-deny envelope. The controller hands raw
     bytes + target-id + request-id to a public method
     `LicenseRelay.forward(opaqueLicenseBytes, targetId, requestId)`;
     the forwarder owns the private `HttpClient`, payload-sha256
     computation (streaming, single pass), and error mapping.
   - The split is enforced by `LicenseRelayModuleBoundaryArchTest` —
     the `mmpay-license-relay` module may only depend on
     `java.net.http`, `java.nio`, `java.security`, `slf4j-api` (the
     `java.security` addition supports `MessageDigest.getInstance("SHA-256")`
     for streaming sha256 over the payload buffer; explicit allowlist).
2. **Authentication: mTLS on a separate Tomcat connector**:
   - Mechanism: Spring Boot `WebServerFactoryCustomizer<TomcatServletWebServerFactory>`
     registers a second `TomcatConnector` bound to port 9443 (default,
     `MMPAY_RELAY_PORT`) with its own `SSLHostConfig` requiring client
     certificate. Admin connector on 8080/8443 keeps `client-auth=none`.
     `AdminPortDoesNotMountRelayHandlersTest` asserts that a request
     `POST :8080/api/license-relay/v1/forward` returns 404 (not 401).
     Sidecar / external-proxy mTLS termination is supported as an
     **alternate** deployment shape with a `MMPAY_RELAY_TRUST_HEADER=X-Client-Cert`
     env switch documented in `docs/integrations/license-relay-vendor.md`,
     but the default deploy uses the in-JVM connector path.
   - **Cert acceptance**: vendor cert chain MUST validate against
     `MMPAY_VENDOR_MTLS_CA_REF` AND the leaf cert's SAN (or Subject DN
     when SAN absent) MUST match an explicit `MMPAY_VENDOR_MTLS_SAN_ALLOWLIST`
     (comma-separated DNS-name list) OR `MMPAY_VENDOR_MTLS_SUBJECT_PATTERN`
     (regex over RFC2253 DN string). At least one must be configured;
     deployment with both unset refuses to start the relay connector.
   - **Revocation**: deployment-configurable mode
     `MMPAY_VENDOR_MTLS_REVOCATION_MODE ∈ {strict, soft-fail, off}`;
     default `strict` (CRL DP fetch with `Security.setProperty("ocsp.enable","true")`
     plus CRL caching for 24h). `off` mode is permitted but emits a
     red banner on `/integrations/:id` admin view and writes a startup
     log line `relay_revocation_off`.
   - **CA bundle delivery**: `MMPAY_VENDOR_MTLS_CA_REF` accepts both
     `env://CA_PEM` (multi-line PEM literal) AND
     `env-b64://CA_PEM_B64` (base64-encoded PEM, single-line tolerant
     of YAML-stripped newlines). Boot-time validator rejects
     single-line `BEGIN CERTIFICATE...END CERTIFICATE` with
     `urn:mmpay:problem:relay-ca-malformed`.
   - **Inbound rate limit**: per-cert-fingerprint AND per-source-IP
     token bucket via Bucket4j, default 30 RPS / 60 burst per cert,
     10 RPS / 20 burst per IP. 429 emits
     `license_relay.rate_limited` audit row.
   - **CA rotation**: hot-reload via authenticated admin endpoint
     `POST /api/admin/relay/reload-trust` (admin role only). Endpoint
     re-reads `MMPAY_VENDOR_MTLS_CA_REF` and rebuilds the trust store
     in-place; in-flight handshakes complete on the previous trust
     store. Concatenated PEM (old+new) for overlap windows is
     supported; CA bundle parser accepts multiple `BEGIN CERTIFICATE`
     blocks. Restart-only rotation is documented as the fallback in
     `docs/ops/runbook.md` (drafted in P5).
3. **Forwarder defense layers (PRD §6.6 hardened)**:
   - **ArchUnit module rule**: `mmpay-license-relay` may depend only on
     `java.net.http`, `java.nio`, `java.security`, `slf4j-api`. The
     module is package-private internally; only `LicenseRelay.forward`
     is `public`.
   - **Dependency deny-list** via `maven-enforcer-plugin`
     `bannedDependencies`: rejects Jackson, SnakeYAML, protobuf,
     Kotlinx-serialization, moshi, gson, ICU4J, Apache Commons Codec,
     Netty, OkHttp, Apache HttpClient, Spring Web, Spring AOP,
     AspectJ, Reactor, Coroutines.
   - **AOP / proxy guards**: `LicenseRelayAopProxyTest` asserts
     `LicenseRelay` class is not proxied at runtime
     (`AopUtils.isAopProxy(bean) == false`); `BeanPostProcessor` /
     `InitializingBean` / `DestructionAwareBeanPostProcessor` types
     touching `com.imgltd.mmpay.license.*` are rejected by ArchUnit.
   - **JNI / agent guards**: `RelayProcessGuardTest` (executed in P5
     image-digest evidence stage; preview tier asserts the rule via
     ArchUnit on calls to `System.loadLibrary`, `Runtime.load`,
     `Runtime.loadLibrary` from the relay module).
   - **AST scan with type-resolution** (debate M4 fix): scanner uses
     JavaParser symbol-solver to identify any `byte[]`, `ByteBuffer`,
     `InputStream`, or `Path` value reachable from `LicenseRelay.forward`;
     forbids any `logger.<method>(...)` call site whose argument
     expression resolves to one of these types — variable names are
     irrelevant. Also forbids `Files.write`, `Files.writeString`,
     `OutputStream.write` from the forwarder. Negative tests in
     `RelayMutationDetectionTest` cover renamed-variable bypass,
     reflection-loaded Jackson, JNI loader attempt, AOP-aspect
     attempt.
   - **HTTP client isolation**: forwarder owns a private
     `java.net.http.HttpClient` instance; ArchUnit asserts no shared
     HTTP module exists in the dependency closure.
   - **Resolver injection** without crossing the module boundary: the
     `LicenseRelay` constructor accepts a `RelayConfig` value record
     `(byte[] caBundle, String[] sanAllowlist, ...)` populated by
     `mmpay-app` at controller-construction time. The relay module
     does NOT depend on the P1 `env://` resolver class; the controller
     resolves env values and passes plain values inwards.
   - **Governance**: scanner config + scanner script live under
     `governance/relay-static-scan/`; CODEOWNERS gate requires
     `@security-team` review for any change in that directory or to
     `mmpay-license-relay/pom.xml` itself.
4. **Audit shape for relay** (per-action allowlist):
   - `license_relay.forwarded`: `{target_id, byte_count,
     payload_sha256, attempt, http_status, error_class?, request_id,
     vendor_cert_issuer_dn_sha256, synthetic}` where `synthetic ∈
     {true, false}` distinguishes test-button events from vendor
     traffic. **Never** payload bytes, never any decoded field, never
     headers from the payload, never timing details that could leak
     content.
   - `license_relay.failed`: same shape with `attempt` populated and
     `error_class ∈ {mtls_required, mtls_untrusted, mtls_revoked,
     payload_too_large, target_unknown, target_archived,
     ssrf_rejected, dispatch_5xx, dispatch_4xx, dispatch_timeout,
     dispatch_io, redirect_attempted}` — closed enum; raw exception
     class names are rejected by `LicenseRelayAuditShapeTest`.
   - `license_relay.rate_limited`: `{cert_fingerprint_sha256,
     source_ip_hash, bucket_kind, request_id}`.
   - **Vendor identity is NOT logged in the clear**. The audit row
     stores `vendor_cert_issuer_dn_sha256` (HKDF-derived from a
     deployment-pinned salt) and the certificate serial number. Full
     Subject DN (which may carry contact email) is never written.
   - The P1 §3.5 `details_json` regex (verbatim PRD §6.4.3) is
     re-asserted on these schemas at registration time AND a new
     `LicenseRelayAuditFieldEnumTest` enforces the closed `error_class`
     and `bucket_kind` enums.
5. **Integrations / Webhook Upstreams UI** — `/integrations`:
   - Data-driven menu label. Sidebar entry: `Integrations`. Sub-page:
     `Integrations / Webhook Upstreams`. Integration rows are listed
     by operator-typed `name`. The **string "MMMail" appears nowhere
     in P4 source code**: not in route metadata, not in component
     templates, not in seed data, not in test fixtures (test fixtures
     use `upstream-prod`).
   - The slug regex on `webhook_integrations.slug` is
     `^[a-z][a-z0-9-]{2,63}$` with a closed reserved-suffix deny-list
     (`-admin`, `-api`, `-setup`, `-internal`, `-test`, `-evidence`,
     `-relay`). Operators may type any compliant slug; `mmmail-prod`
     is not seeded, not defaulted, not referenced in code or
     allowlist.
   - **Brand-allowlist removal**: the v1.0 P4 draft proposed adding a
     `^mmmail-[a-z0-9-]+$` regex to `governance/brand-allowlist.yaml`
     to permit user-typed `mmmail-` slugs. This is **withdrawn**.
     The brand scanner runs over **source files only**; runtime data
     values fetched from DB are never scanned. Operator-typed slugs
     stored in DB rows therefore do not need an allowlist entry. The
     allowlist YAML file remains, but no `mmmail-` regex is added in
     P4. `BrandAllowlistScopeTest` planted-mutation: insert literal
     `'mmmail-prod'` into `frontend-admin/src/views/integrations/Foo.vue`,
     assert scanner RED.
   - **Operator-typed string XSS**: every render of `name`, `slug`,
     `legacy_alias_label`, `target_url`, `error_class` uses Vue
     interpolation `{{ }}` only. `IntegrationOperatorStringRenderTest`
     AST-scans `frontend-admin/src/views/integrations/**` and forbids
     `v-html`, `innerHTML`, `domPropsInnerHTML`, `RawHTML` against any
     `integration.*` binding.
   - Per-row detail page `/integrations/:id`:
     - Health badge with icon + text + `aria-label` (parity P3 §1.1.8).
     - `target_url` displayed host-only with the path/query masked as
       `[REDACTED]`. Reveal-on-hover is forbidden (no JS reveal). Full
       URL never sent to the rendered DOM.
     - For webhook integrations: link to P3 `/webhook-out/delivery-logs?integration_id=...`.
     - For license relay targets: tab "Relay Activity" with paginated
       table of `license_relay_logs` rows; columns `(request_id,
       target_id, payload_sha256[:16]…, last_attempt, dispatched_at,
       error_class, synthetic_flag_icon)`. Single-row "Re-dispatch"
       button (admin/ops) with confirm dialog (focus trap, ESC, role,
       aria-live). No bulk re-dispatch surface (governance §11).
     - Edit form (admin only): `target_url`, `secret_ref` (env://-only,
       same binding pattern as P2; `NoCredentialTextareaTest` glob
       extended to `views/{merchants,channels,integrations}/**`),
       `legacy_header_alias` toggle (warns if
       `mmpay-webhook-out-legacy-mmmail` module not loaded per P3 §1.1.5).
     - "Test integration" button (admin/ops): synthetic event delivery
       PLUS synthetic relay-test blob with sha256 fixed in
       `governance/relay-test-sha256.txt`; emits
       `integration.test_invoked` AND
       `license_relay.synthetic_forwarded` (NOT `license_relay.forwarded`)
       so the precheck (§1.1.7) excludes synthetic events by action,
       not by sha256 lookup.
6. **Inbound relay receipts**: streamed read with 8 KB cap; reads byte
   8193 sets `response_truncated=true` and stops. Stored only as
   `(http_status, response_sha256, response_size_bytes,
   response_truncated)`. The relay does NOT parse JSON. License-id
   correlation is the upstream's job.
7. **E2E evidence renderer hardening**:
   - Renderer sources real-run facts from a server-side
     `/api/admin/evidence/snapshot` endpoint (admin-only) that emits
     a JSON document containing canonical run facts derived from
     `audit_event` (P1) + `provider_event` (P3) + `delivery_logs`
     (P3) + `license_relay_logs` (P4) **inside a single
     `REPEATABLE READ` transaction**. The snapshot endpoint takes a
     `pg_advisory_lock(evidence_snapshot_singleton)` to prevent
     parallel admin generation.
   - The snapshot endpoint also calls `/api/admin/audit/verify` over
     the snapshot time window; emits `evidence.snapshot_emitted`
     audit row with `payload_sha256` so an external auditor can prove
     which snapshot the evidence file references.
   - Snapshot signature: the response body is signed with
     `MMPAY_EVIDENCE_SIGNING_KEY` (Ed25519). The corresponding public
     key is published in `docs/release/evidence-signing-pubkey.pem`
     and pinned in `validate-e2e-evidence.sh`. Audit HMAC key reuse
     is prohibited; `EvidenceKeySeparationTest` verifies the keys are
     distinct at startup.
   - Validator rejects any of:
     - `Provider environment ∈ {none, mock, fake}`.
     - `License signing key location` containing `file://`, `~`, `./`,
       `localhost`, `127.0.0.1`, `0.0.0.0`, or any RFC1918 IP literal.
     - any field containing `mock`, `self-signed`, `dummy`, `fake`,
       `test-key`, `placeholder`, `replace-with`, `TBD`, `TODO`,
       `FIXME`, `XXX`, plus full-width / Unicode lookalike forms
       (NFKC-normalized comparison).
     - missing `Binding RC tag` link to a valid `v1.0.0-rc.N` ref
       (P5); v0.6.0 preview accepts `Binding RC tag: v0.6.0` with
       explicit warning that v0.6.0 evidence does NOT satisfy MMMail
       GA verifier.
     - any line longer than 200 chars.
     - any line matching `(?i)(api[_-]?key|private[_-]?key|webhook[_-]?secret|merchant[_-]?secret|bearer\s)[=:]`.
     - any non-ASCII character (UTF-8 BOM rejected; full-width ASCII
       rejected).
     - missing or invalid Ed25519 snapshot signature.
   - Renderer + validator gain `--strict` flag; CI uses `--strict`.
   - `LC_ALL=C` exported at the top of every governance script;
     scripts assert availability of `jq`, `grep -E`, `shasum`,
     `openssl`, `python3` and exit 78 if missing.
8. **Pre-evidence safety gate**:
   `scripts/governance/evidence-safety-precheck.sh` runs **before** the
   renderer (single ordering: precheck → snapshot fetch → render →
   validate-strict; any failure aborts). It:
   - asserts `MMPAY_LIVE_PROVIDER_CALLS=true`;
   - asserts the configured Huifu sandbox handle is non-empty and not
     in a deny-list of dummy values;
   - asserts the vendor mTLS CA reference resolves to a non-empty PEM
     containing `BEGIN CERTIFICATE`;
   - calls `/api/admin/audit/verify` over the precheck window; aborts
     on any chain break;
   - asserts at least one `payment_intent.create result=accepted`
     audit row exists in the precheck window
     (configurable via `MMPAY_PRECHECK_WINDOW_HOURS`, default 24);
   - asserts at least one `license_relay.forwarded` (NOT
     `synthetic_forwarded`) audit row exists in window with non-zero
     `byte_count`;
   - asserts no audit row in window has
     `result=rejected, reason=mock_provider_blocked`.
9. **Vendor-facing contract document**:
   `docs/integrations/license-relay-vendor.md` ships in P4 with:
   target hostname, port 9443, mTLS expectations (TLS 1.3, cipher
   list, leaf cert subject DN format and SAN allowlist convention),
   payload encoding (`application/octet-stream`, ≤64 KB), required
   headers (`X-License-Relay-Target-Id`, `X-Request-Id`), retry
   expectations (MMPay retries; vendor MUST NOT retry on 2xx), failure
   semantics (4xx vs 5xx vs dead-letter), sample curl invocation,
   contact for cert-rotation handshakes.
10. **Audit events registered** (in addition to relay):
    `integration.create`, `integration.update`, `integration.archive`,
    `integration.test_invoked`, `evidence.snapshot_emitted`,
    `license_relay.synthetic_forwarded`.
11. **i18n parity** — `zh-CN` + `en-US`. New URN types each have
    localized title + remediation. Vendor-machine error URN types
    (mTLS-related) are exempt from locale parity (machine-readable
    only); `LocaleContractTest` reads a tag `vendor_machine_only=true`
    on those URNs.
12. **WCAG axe-core gate**: cumulative total now
    **P1(5) + P2(4) + P3(9) + P4(3) = 21 routes** plus 4 dialog-open
    states (P3 bulk re-dispatch + P3 cancel + P4 test-integration +
    P4 single-row re-dispatch). CI fails if axe runs against fewer
    than 21 routes or 4 dialogs. `WcagRouteCountAcceptanceTest`
    asserts the manifest.

### 1.2 Out of Scope (P4)

- License signing — governance §11; MMPay never signs, never holds
  vendor private keys.
- Decoding the license payload.
- License lifecycle management (expiry, revocation lists, trust-store
  rotation are upstream-consumer responsibilities). Note: vendor mTLS
  cert revocation IS handled by P4 (§1.1.2).
- MMPay v1.0.0 GA tag itself (P5).
- Image-digest evidence verifier for v1.0.0 (P5).
- Runbook bundle consolidation (P5).
- Per-tenant relay routing beyond the P2 `tenant_id` shim.
- Bulk re-dispatch for license relay (governance §11; per-row only).

## 2. Architecture

```
+--------------------------------------------------------------------+
|                       mmpay-app (P4 additions)                      |
|                                                                     |
|  +----------------------+  +-----------------+  +----------------+  |
|  | LicenseRelayController|  | Integrations    |  | Evidence       |  |
|  | (mTLS termination,    |  | REST (admin)    |  | Snapshot REST  |  |
|  | rate-limit, mTLS      |  | /api/admin/     |  | /api/admin/    |  |
|  | trust hot-reload)     |  | integrations/*  |  | evidence/*     |  |
|  +-----------+----------+   +--------+--------+  +-------+--------+  |
|              |                       |                   |          |
|              | (RelayConfig + bytes) |                   |          |
|              v                       v                   v          |
|  +-----------+--------+      +-------+----------+   +----+-------+  |
|  | mmpay-license-relay|      | service layer    |   | snapshot   |  |
|  | (java.net.http,    |      | (RBAC + audit +  |   | (REPEATABLE|  |
|  |  java.nio,         |      | use-time         |   |  READ +    |  |
|  |  java.security,    |      | fingerprint)     |   |  Ed25519   |  |
|  |  slf4j-api only)   |      |                  |   |  signed)   |  |
|  +-----------+--------+      +-------+----------+   +------------+  |
+--------------|------------------------|-----------------------------+
               v                        v
       Upstream consumer        Provider live calls (P3)
       (https, IP-pinned)
```

## 3. Data Model

### 3.1 New tables

`V040__license_relay_targets.sql` (in `db/migration/relay/`):
```
id VARCHAR(64) PK,
display_name VARCHAR(128) NOT NULL,
target_url VARCHAR(512) NOT NULL,
status VARCHAR(16) NOT NULL CHECK (status IN ('active','suspended','archived')),
tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
created_at TIMESTAMPTZ NOT NULL,
updated_at TIMESTAMPTZ NOT NULL,
version BIGINT NOT NULL DEFAULT 0
```

`V041__license_relay_logs.sql`:
```
id BIGSERIAL PK,
target_id VARCHAR(64) NOT NULL REFERENCES license_relay_targets(id),
request_id VARCHAR(36) NOT NULL,
attempt SMALLINT NOT NULL CHECK (attempt BETWEEN 1 AND 3),
byte_count INTEGER NOT NULL CHECK (byte_count <= 65536),
payload_sha256 CHAR(64) NOT NULL,
http_status SMALLINT,
response_sha256 CHAR(64),
response_size_bytes INTEGER,
response_truncated BOOLEAN NOT NULL DEFAULT false,
error_class VARCHAR(64),  -- closed enum, validated at app layer
synthetic BOOLEAN NOT NULL DEFAULT false,
vendor_cert_issuer_dn_sha256 CHAR(64),
vendor_cert_serial VARCHAR(64),
dead_letter BOOLEAN NOT NULL DEFAULT false,
dispatched_at TIMESTAMPTZ NOT NULL,
tenant_id VARCHAR(64) NOT NULL DEFAULT 'default'
```

Append-only enforcement: P1's `mmpay_app_role` UPDATE/DELETE revoke
extended to `license_relay_logs`.

`V042__webhook_integrations_alter.sql` — extends P3's
`webhook_integrations` with:
- `slug VARCHAR(64) UNIQUE NOT NULL` matching
  `^[a-z][a-z0-9-]{2,63}$`;
- `kind VARCHAR(16) NOT NULL CHECK (kind IN ('webhook','relay'))`
  (P4 separates webhook upstreams from relay targets logically;
  rows referencing a relay target join `license_relay_targets`
  through `relay_target_id`).

### 3.2 Soft-archive trigger

Same `BEFORE UPDATE` pattern as P2/P3: terminal `archived` cannot
transition out.

## 4. REST API

### 4.1 Endpoints

| Method | Path | Port | Auth | Notes |
| --- | --- | --- | --- | --- |
| `POST` | `/api/license-relay/v1/forward` | 9443 | mTLS | body `application/octet-stream` ≤64 KB; required headers `X-License-Relay-Target-Id`, `X-Request-Id` |
| `POST` | `/api/admin/integrations` | 8080 | admin | create (relay or webhook) |
| `PATCH` | `/api/admin/integrations/{id}` | 8080 | admin | P2 envelope semantics |
| `GET` | `/api/admin/integrations` | 8080 | all roles | list |
| `GET` | `/api/admin/integrations/{id}` | 8080 | all roles | detail |
| `POST` | `/api/admin/integrations/{id}/archive` | 8080 | admin | soft-archive |
| `POST` | `/api/admin/integrations/{id}/test` | 8080 | admin/ops | synthetic event |
| `POST` | `/api/admin/license-relay/logs/{id}/redispatch` | 8080 | admin/ops | per-row only; bulk forbidden |
| `POST` | `/api/admin/relay/reload-trust` | 8080 | admin | hot-reload mTLS CA bundle |
| `POST` | `/api/admin/evidence/snapshot` | 8080 | admin | `pg_advisory_lock` single-flight; Ed25519-signed |

### 4.2 Error catalog (RFC 7807; vendor-machine-only marked V)

| Type | Status | Audience | Trigger |
| --- | --- | --- | --- |
| `urn:mmpay:problem:relay-mtls-required` | 401 | V | no client cert |
| `urn:mmpay:problem:relay-mtls-untrusted` | 401 | V | chain validation failed |
| `urn:mmpay:problem:relay-mtls-revoked` | 401 | V | CRL/OCSP revoked |
| `urn:mmpay:problem:relay-mtls-san-mismatch` | 403 | V | SAN/DN allowlist miss |
| `urn:mmpay:problem:relay-payload-too-large` | 413 | V | >64 KB |
| `urn:mmpay:problem:relay-target-unknown` | 404 | V | unknown `X-License-Relay-Target-Id` |
| `urn:mmpay:problem:relay-target-archived` | 409 | V | target archived |
| `urn:mmpay:problem:relay-rate-limited` | 429 | V | bucket exceeded |
| `urn:mmpay:problem:relay-ca-malformed` | 500 | V | startup-only; relay refuses to accept |
| `urn:mmpay:problem:integration-slug-reserved` | 422 | operator | slug matches reserved-suffix deny |
| `urn:mmpay:problem:legacy-mmmail-disabled` | 422 | operator | legacy module not loaded |
| `urn:mmpay:problem:evidence-precheck-failed` | 412 | operator | safety-gate aborted |
| `urn:mmpay:problem:evidence-snapshot-conflict` | 409 | operator | another generation in progress |
| `urn:mmpay:problem:evidence-snapshot-chain-broken` | 412 | operator | audit-verify reported break |

V-marked URNs are vendor-machine errors — `LocaleContractTest` exempts
them from `zh-CN/en-US` parity.

## 5. License Relay Lifecycle

```
vendor                    MMPay                       upstream
 |                          |                            |
 | mTLS handshake           |                            |
 |------------------------->|                            |
 |  client cert             |                            |
 |                          | validate chain, revocation |
 |                          | check SAN/DN allowlist     |
 |                          | rate-limit bucket take     |
 |                          | audit license_relay.start  |
 |                          |                            |
 | POST /forward (bytes)    |                            |
 |------------------------->|                            |
 |                          | streaming sha256           |
 |                          | LicenseRelay.forward(...)  |
 |                          | private HttpClient         |
 |                          |--------------------------->|
 |                          |                            | (verify signature
 |                          |                            |  vendor public key)
 |                          | <--------------------------|
 |                          | bounded read 8KB           |
 |                          | audit license_relay.forwarded
 |                          | (sha256, status, no body)  |
 |  202 Accepted            |                            |
 | <------------------------|                            |
```

Retry on dispatch failure: 1m, 4m, 16m back-off (≈ 21 min total).
Dead-letter row on final failure; ops re-dispatches per-row from UI.

## 6. Frontend Pages

`/integrations` — list with health badges, filter by kind (webhook /
relay) and status. `Create` button (admin only) opens modal with
`{kind, name, slug, target_url, secret_ref, legacy_header_alias?}`
form; client-side slug regex match + reserved-suffix deny.

`/integrations/:id` — detail tabs:
- `Overview`: target_url (host-only), credential ref + fingerprint,
  health badge, last delivery summary.
- `Webhook Activity` (kind=webhook only): link to P3 logs page.
- `Relay Activity` (kind=relay only): paginated `license_relay_logs`
  table; filter by `synthetic`, status, time; per-row re-dispatch
  with confirm dialog.
- `Audit`: filtered audit rows for this integration; auditor read.

WCAG: all integration pages + dialogs meet 2.1 AA per `axe-core 4.10`.

## 7. Tests

P4 adds:
- `LicenseRelayModuleBoundaryArchTest` — dep allowlist enforcement.
- `LicenseRelayDependencyDenyTest` — banned artifacts.
- `LicenseRelayAopProxyTest` — runtime AOP / proxy guard.
- `LicenseRelayLogStaticScanTest` — type-resolved AST forbids
  payload-typed args to logger.
- `RelayMutationDetectionTest` — planted-mutation negative cases.
- `LicenseRelayAuditShapeTest` — closed enums, no payload bytes,
  `synthetic` flag set on test path.
- `RelayMtlsHandshakeTest` — chain valid / untrusted / revoked /
  SAN mismatch; per-cert bucket exceeded.
- `RelayCaHotReloadTest` — `/reload-trust` rebuilds without dropping
  in-flight handshakes.
- `RelayInboundRateLimitTest` — Bucket4j exhaustion → 429 + audit.
- `AdminPortDoesNotMountRelayHandlersTest` — :8080 route 404.
- `RelayCaParserTest` — multi-line PEM + base64 path.
- `RelayPayloadCapTest` — request >64 KB rejected before forwarder
  is called; sha256 streaming over the cap.
- `IntegrationOperatorStringRenderTest` (frontend AST) — no `v-html`
  against `integration.*` bindings.
- `BrandAllowlistScopeTest` — planted `mmmail-prod` literal in `src/`
  goes RED.
- `NoCredentialTextareaTest (extended)` — glob covers
  `views/integrations/**`.
- `WcagRouteCountAcceptanceTest` — manifest enforces 21 routes + 4
  dialogs.
- `EvidenceSnapshotConcurrencyTest` — `pg_advisory_lock` single-
  flight; second request 409s.
- `EvidenceSnapshotChainVerifyTest` — chain break aborts snapshot.
- `EvidenceKeySeparationTest` — Ed25519 evidence key ≠ HMAC audit key.
- `EvidenceValidatorStrictModeTest` — covers all reject patterns.
- `PrecheckScriptOrderingTest` — precheck → snapshot → render →
  validate; any abort short-circuits chain.
- `LegacyHeaderAliasModuleAbsentTest` — toggle on without module
  loaded → 422.
- `LocaleContractTest (extended)` — operator URNs have parity;
  V-tagged URNs do not.

## 8. Observability

Prometheus metrics added in P4:
- `license_relay_forward_attempts_total{outcome, error_class}`
- `license_relay_payload_bytes_total` (counter; raw byte volume)
- `license_relay_inbound_429_total{bucket_kind}`
- `license_relay_dead_letters_total`
- `license_relay_mtls_handshakes_total{outcome}`
- `evidence_snapshot_emit_total{outcome}`
- `evidence_precheck_aborts_total{reason}`

Logs: `relay_revocation_off`, `relay_ca_reload_completed`,
`evidence_snapshot_emitted`, `evidence_precheck_aborted`.

`/actuator/health/relay` and `/actuator/health/evidence` are on the
**internal-authenticated** actuator path only (PRD §9 prior debate
S5 fix).

## 9. Acceptance Criteria

P4 ships when:

1. All §7 tests green; `validate-ci.sh` + `validate-local.sh` green.
2. `release-gate.sh` green on `v0.6.0`.
3. `dependency:tree` for `mmpay-license-relay/` matches the allowlist
   exactly (java.net.http, java.nio, java.security, slf4j-api,
   transitive only what those allow).
4. End-to-end smoke against a sandbox vendor mTLS handshake:
   - real cert chained to a real CA bundle delivered at deploy time;
   - synthetic-blob test path produces `license_relay.synthetic_forwarded`;
   - real (small) signed-license blob produces
     `license_relay.forwarded` + upstream consumer 2xx.
5. `evidence-safety-precheck.sh` green on the smoke run; renderer +
   strict validator green; preview-tier `v0.6.0-image-digest.md`
   committed.
6. `WcagRouteCountAcceptanceTest` asserts axe-core ran on 21 routes
   + 4 dialog-open states.
7. `docs/integrations/license-relay-vendor.md` published; vendor
   acknowledges receipt (ack tracked in `xin.md` checklist; not a
   technical CI gate but required for release).

## 10. Failure Modes

| Scenario | Trigger | Behavior |
| --- | --- | --- |
| Vendor cert untrusted | mTLS handshake | 401 `relay-mtls-untrusted`; audit row; metric `license_relay_mtls_handshakes_total{outcome=untrusted}` |
| Vendor cert revoked | mTLS revocation check | 401 `relay-mtls-revoked` |
| SAN mismatch | post-handshake | 403 `relay-mtls-san-mismatch` |
| Rate bucket empty | request arrival | 429 `relay-rate-limited` + audit |
| Payload >64 KB | request body read | 413 before forwarder invocation |
| Upstream 5xx (3x) | dispatch | dead-letter; ops re-dispatches |
| Upstream redirect | dispatch | rejected by SSRF envelope; logs `redirect_attempted` |
| CA bundle invalid at boot | startup | relay connector refuses; admin connector still up; banner on `/integrations` |
| CA hot-reload during request | `/reload-trust` | in-flight requests complete on previous trust store |
| Snapshot endpoint contention | concurrent admin calls | 409 `evidence-snapshot-conflict` |
| Audit chain break detected | precheck | 412 `evidence-snapshot-chain-broken`; precheck aborts |

## 11. Release & Tagging

- v0.6.0 is a **preview** tag; no full external evidence required.
- Preview-tier `docs/release/preview/v0.6.0-image-digest.md` records
  image digest + workflow run + commit SHA. The full GA template
  authored in P5 is binding for v1.0.0 only.
- Tag policy from P1 §14 inherited.

## 12. Risk Register

| Risk | Owner | Mitigation |
| --- | --- | --- |
| Vendor demo signed license delayed | IMG-LTD vendor | v0.6.0 preview ships with synthetic test path; live evidence binds at v1.0.0-rc.N |
| Vendor mTLS PKI rotation mid-phase | ops | hot-reload via `/reload-trust`; concatenated PEM overlap; full restart documented in P5 runbook |
| ArchUnit deny-list misses a future bypass class | security-team | layered defenses (proxy guard, AST, dep deny, JNI guard, governance CODEOWNERS) |
| Snapshot endpoint exposes audit HMAC oracle | spec author | Ed25519 evidence key separated from HMAC audit key; `EvidenceKeySeparationTest` |
| Operator forges evidence by editing audit rows | spec author | precheck calls audit-verify; chain break aborts evidence; `mmpay_app_role` already revokes UPDATE/DELETE |
| `license_relay_logs` data loss via missing backup | ops | risk acknowledged; full backup-restore drill is P5; v0.6.0 preview accepts the gap explicitly |
| Vendor identity leak via Subject DN | spec author | only issuer-DN sha256 + serial logged; full DN never written |
| Inbound DoS amplification | spec author | per-cert + per-IP Bucket4j; 429 audit |
| Slug regex permits collision with reserved | spec author | reserved-suffix deny-list + UNIQUE column index |
| WCAG count silently regresses | spec author | `WcagRouteCountAcceptanceTest` asserts manifest count |
| Spring AOP / BeanPostProcessor wraps relay | spec author | `LicenseRelayAopProxyTest` runtime check + ArchUnit |

## 13. Per-Phase Sequence (Updated)

P5 (next) — release closure: GA tag `v1.0.0` cadence with `v1.0.0-rc.N`,
single-image digest verifier, runbook bundle (backup-restore drill,
bootstrap-compromise rotation, mTLS CA rotation full restart playbook,
KMS-degraded mode, archived migrations), MMMail verifier flip, GitHub
Release publication.

## 14. Per-Phase Spec Sequence (Refresh)

PRD §14 confirmed. After P4 lands, P5 spec written next.

## 15. Debate Resolution Log

Four adversarial reviews (security, ops/SRE+release, frontend/UX,
implementation engineer) conducted 2026-05-19. **30+ MUST-FIX items**
applied. Highlights:

- **Architecture split (M1)**: controller in `mmpay-app`, forwarder in
  `mmpay-license-relay/`; ArchUnit allow-list extended to include
  `java.security` for streaming sha256.
- **Dual-port mTLS mechanism (M2)**: explicit
  `WebServerFactoryCustomizer` + `TomcatConnector` pattern; sidecar
  alternative documented.
- **CA bundle multi-line (M3)**: both `env://` and `env-b64://`
  schemes; boot-time validator rejects single-line PEM.
- **AST scan rename bypass (M4)**: type-resolved JavaParser walker
  forbids `byte[]/ByteBuffer/InputStream/Path` arguments to logger
  call sites.
- **Resolver injection (M5)**: `RelayConfig` value record passed in
  by controller; relay module does not depend on P1 resolver class.
- **Static synthetic-blob sha256 source (M6)**: `governance/relay-test-sha256.txt`
  committed; `license_relay.synthetic_forwarded` distinct action so
  precheck excludes by action, not by sha256 lookup.
- **Snapshot endpoint key separation (M7)**: Ed25519 evidence key
  separate from HMAC audit key; `EvidenceKeySeparationTest`.
- **Snapshot single-flight (M8)**: `pg_advisory_lock` +
  `REPEATABLE READ` + `evidence.snapshot_emitted` audit.
- **AOP/BeanPostProcessor/JNI guards (M8 cont.)**: explicit ArchUnit
  + runtime tests + dep-deny extensions.
- **mTLS CA rotation runbook (M9)**: hot-reload endpoint
  `/api/admin/relay/reload-trust`; concat PEM overlap.
- **Admin port routing isolation (M10)**: `AdminPortDoesNotMountRelayHandlersTest`.
- **Pre-evidence ordering & locale (M11)**: precheck → snapshot →
  render → validate-strict; `LC_ALL=C` enforced.
- **Backup deferral acknowledged (M12)**: §12 row added; P5 owns drill.
- **Per-row re-dispatch UI surface (M13)**: paginated
  `license_relay_logs` table on Relay Activity tab; per-row button.
- **Inbound rate limit (M14)**: per-cert + per-IP Bucket4j; 429 audit.
- **mTLS SAN/DN allowlist + revocation (M15)**: explicit envs,
  `MMPAY_VENDOR_MTLS_REVOCATION_MODE`.
- **Closed `error_class` enum (M16)**: `LicenseRelayAuditShapeTest`.
- **Vendor identity leak (M17)**: only issuer-DN sha256 + cert serial.
- **Tenant header dropped (M18)**: server-stamped, not client-supplied.
- **Snapshot cross-module read path (M19)**: stays in
  `mmpay-admin-api`; reads via Spring services, signs the merged JSON.
- **WCAG count fix (M20)**: 21 routes + 4 dialogs; `WcagRouteCountAcceptanceTest`.
- **`NoCredentialTextareaTest` extended to integrations (M21)**.
- **Operator-string XSS (M22)**: `IntegrationOperatorStringRenderTest`.
- **Slug regex tightened (M23)**: reserved-suffix deny-list;
  brand-allowlist `^mmmail-...$` regex withdrawn.
- **Test-button bypass (M24)**: `synthetic` flag + distinct action;
  precheck excludes synthetic events.
- **Audit-chain integrity in precheck (M25)**: `audit_chain_verify`
  call before reading rows.
- **Vendor contract doc (M26)**: `docs/integrations/license-relay-vendor.md`
  ships in P4 (was missing).
- **Retry asymmetry rationalized (M27)**: 3 attempts (≈21 min) for
  relay vs P3's 8 attempts (≈4.25h) for webhooks — asymmetry is
  intentional (relay is opaque, vendor SLA is short, fast-fail
  preferred); rationale recorded.
- **Response truncation flag (M28)**: `response_truncated` column;
  read stops at byte 8193.
- **`/actuator/health/relay` auth (M29)**: internal-authenticated
  actuator path only; not on public scrape surface.

Selected SHOULD-FIX deferred to v1.x: WebSocket relay support,
asynchronous snapshot generation for large windows, per-tenant relay
target routing.
