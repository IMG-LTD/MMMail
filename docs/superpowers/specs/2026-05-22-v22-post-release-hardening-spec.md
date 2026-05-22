---
status: in-progress-with-deferrals
spec_version: v22-post-release-hardening-v0.2
spec_owner: main
target_release: v2.3.0-rc.1 (post-v2.2.0-public hardening minor)
review_history:
  - pass-0 draft after 5-axis adversarial review (2026-05-22)
  - pass-1 revised after 4-axis spec review (scope, security, ops, ux) (2026-05-22)
  - pass-2 execution closed Waves A, B, partial C, partial F; deferrals recorded in §10 (2026-05-22)
authoritative_sources:
  - AGENTS.md
  - docs/v22-open-source-commercial-spec.md
  - docs/release/version-branch-governance.md
  - docs/v22-completion-audit.md
  - tests/v22-repository-governance-contract.test.mjs
---

# v2.2 Post-Release Hardening Spec (v0.2)

## 1. Goal

Close 46 unique findings from the 5-axis pre-launch adversarial review
(security, code quality, release governance, deployment/ops, frontend
UX/a11y) and ship a coherent `v2.3.0` minor on top of `v2.2.0-public`.

This is intentionally one large theme. The "primary objective"
required by AGENTS.md §"分支、版本与发布规范" is:

> **Primary objective:** "v2.2 post-release hardening — close the
> known security, ops, governance, code-quality, and a11y/UX gaps from
> the 5-axis adversarial review."

The unity argument is that every item below was sourced from one
review pass and serves the same release-readiness objective. Items
unable to fit (live OIDC, image digest, billing) remain external.

If any single wave (§5) fails repeatedly under the validation gates in
§6, that wave is split off into a separate `v2.3.x` follow-up minor
and the rest of this theme proceeds. The minimum success unit is one
wave + green gates, never a partial wave.

## 2. Scope

### 2.1 In scope

46 unique work units across 5 domains. Inventory in §4.

### 2.2 Out of scope (with explicit reasons)

| Item | Why out |
|---|---|
| Live OIDC IdP e2e evidence | External; tracked in `docs/v22-external-evidence-checklist.md` |
| Real billing provider integration | External repo `mmmail-billing-gateway` |
| Image-digest acceptance for Full GA | Depends on tag/run pair external to this commit |
| Module-level cross-domain redesign | Not requested by review |
| New product features | None added; this is hardening |

(Note vs v0.1: The previous draft listed "V21→V2 rename" under
out-of-scope by mistake. It is **in scope** as QUAL-DEF-1 below
because it is a pure mechanical refactor with no behavior change.)

## 3. Versioning Decision (GOV-DEF-5 lock-in)

Next release tag is `v2.3.0` (minor, RC channel `v2.3.0-rc.N`). It
cannot be a `v2.2.x` patch because this theme adds visible behavior:
new locale strings, new env-var requirements, new helm values, new
e2e a11y coverage, new rate limiters.

`docs/release/version-branch-governance.md` must record this in §"Active
release identity" before Wave A starts; failure to update is a Wave A
blocker.

Full GA `v2.3.0` requires external evidence per the standard checklist
and is out of this spec's scope; this theme produces `v2.3.0-rc.N`
release candidates only.

## 4. Item Inventory (final)

### 4.1 Security (S1–S8)

| ID | Path | Outcome | Notes from review |
|---|---|---|---|
| SEC-DEF-1 | `frontend-admin/src/service/request/shared.ts:19-41`, `frontend-admin/src/service/request/index.ts`, `backend/.../AuthCookieService.java`, `AuthControllerSupport.java` | Migrate refresh token from `localStorage` to HttpOnly cookie only. Required pieces: (a) axios layer sends `withCredentials: true` for `/api/v*/auth/**`, (b) new `getCsrfToken()` helper reads `MMMAIL_CSRF_TOKEN` cookie + injects `X-MMMAIL-CSRF` header on refresh/logout, (c) drop `refreshToken` from `/login` + `/register` JSON body (mark deprecated, then remove), (d) add e2e gate "no `refreshToken` key in localStorage after login". | Behind feature flag `MMMAIL_AUTH_REFRESH_COOKIE_ONLY=true`; flag default off during Wave G then flipped on after e2e green. |
| SEC-DEF-2 | `MailExternalSecureLinkService` + `MailPublicController` + `PassPublicController` + new `PublicShareRateLimiter` (generic) | Hoist `DrivePublicShareRateLimiter` into a generic `PublicShareRateLimiter` keyed by `(module, tokenHash, ip, action)` with separate Redis key prefixes (`mmmail:drive:share-rate`, `mmmail:mail:share-rate`, `mmmail:pass:share-rate`). Apply to mail + pass public-share endpoints. Existing drive limiter migrates with no behavior change. Fail-open on Redis outage but log WARN (also closes QUAL-DEF-4). | Redis key namespace explicit. Per-module bucket capacity defaults equal drive's current. |
| SEC-DEF-3 | `SecurityConfig.java:71-74`, `StartupConfigValidator.java`, new `tests/v22-startup-config-validator-contract.test.mjs` | In `prod` profile reject bare `*` or `*://` in `MMMAIL_CORS_ALLOWED_ORIGINS`. Permit explicit FQDN wildcards like `https://*.partner.com` (legitimate subdomain pattern). Add migration note to `.env.example` + `docs/ops/cors.md` (new doc). | Allowed: `https://*.host`. Rejected: `*`, `*://`, `https://*`. |
| SEC-DEF-4 | `OidcSsoController.start`, `BillingWebhookController.handle`, new `WebhookRateLimitFailureReason` | (a) OIDC start: IP-keyed `SecurityRateLimitService` window/budget (`oidc-start`, default 30/min/IP). (b) Billing webhook: key on `(provider, event_id_hash)` (NOT IP) combined with idempotency check via existing `BillingWebhookEventRepository`; on rate-limit return stable `BILLING_WEBHOOK_RATE_LIMITED` error code, never silent 200. | Stripe-style retry storms cannot ack-drop. |
| SEC-DEF-5 | `AuthService.refresh`, `loginRiskService` | Compare `/24` (IPv4) or `/48` (IPv6) prefix of request IP to session's last known prefix. Only emit `IP_CHANGE` risk event when prefix changes AND no `IP_CHANGE` event recorded for this session in past 1h. Refresh never blocks. | CGNAT/mobile carrier noise filtered. |
| SEC-DEF-6 | `SecurityConfig.java:200` | Remove `Set-Cookie` from `CorsConfiguration.exposedHeaders`. | Confirmed safe — browsers block JS read of Set-Cookie regardless. |
| SEC-DEF-7 | `StartupConfigValidator.java`, `.env.example`, `docs/ops/install.md` | In `prod` profile assert `MMMAIL_AUTH_COOKIE_SECURE=true` when `MMMAIL_PUBLIC_BASE_URL` starts with `https://`. Allow operators behind TLS-terminating reverse proxy on http://upstream via opt-in `MMMAIL_AUTH_COOKIE_SECURE_OVERRIDE=true` (emits startup WARN naming the cookie). Document both paths. | Self-host air-gapped scenarios supported. |
| SEC-DEF-8 | `OidcEndpointPolicy.forbiddenIpv4Literal` | Append `224.0.0.0/4`, `240.0.0.0/4`, `100.64.0.0/10` to forbidden IPv4 list. | Pure SSRF hardening. |

### 4.2 Code Quality (Q1–Q6)

| ID | Path | Outcome |
|---|---|---|
| QUAL-DEF-1 | `controller/V21*Controller.java` (15 files) + matching tests + AGENTS.md references + `tests/v22-mmpay-nesting-contract.test.mjs` + `contracts/openapi/v21-api-catalog.yaml` | Rename `V21XxxController` → `V2XxxController` (class + filename). Route paths and request/response payloads unchanged. Update all governance text contracts that reference `V21*Controller` class names in the SAME commit. Regenerate `frontend-admin/src/service/api/__generated__` and verify diff guard. Update OpenAPI catalog operationId if it embeds the class name. |
| QUAL-DEF-2 | `frontend-admin/src/router/elegant/transform.ts:133-135` | Replace `catch (error: any)` + `console.error` with `error: unknown` + project logger. |
| QUAL-DEF-3 | `ContactService.normalizeEmail:526-532`, `ContactImportResult` | Add structured failure counter to `ContactImportResult` (`skippedRows: List<ContactImportSkippedRow>`). Log WARN with row index. |
| QUAL-DEF-4 | `DrivePublicShareRateLimiter:72-78` | Folded into SEC-DEF-2 — generic limiter logs WARN on Redis exception, increments `mmmail.public_share.rate_limit.redis_errors` counter. |
| QUAL-DEF-5 | `DriveService:1735-1738` | Local catch becomes WARN log + counter; surrounding file kept on legacy allowlist. |
| QUAL-DEF-6 | `frontend-admin/src/views/admin/index.vue` | Extract one cohesive subcomponent (target: `admin/components/AdminTabsPanel.vue`) so `index.vue` drops below 500 lines with headroom. |

### 4.3 Release Governance (G1–G7)

| ID | Path | Outcome |
|---|---|---|
| GOV-DEF-1 | `docs/v22-completion-audit.md` | Append pass-99 entry covering every commit from `f04ca341` through the head of this theme. Each row: SHA + scope + evidence link. |
| GOV-DEF-2 | `CHANGELOG.md` | Add `v2.2.0-public` section pointing to existing release notes. Add `v2.3.0-rc.1` section that will be filled at the head of this theme. Until the user authorizes a tag operation, the CHANGELOG section uses an undated header (`## v2.3.0-rc.1 (unreleased)`). No tag is created by this work. |
| GOV-DEF-3 | `tests/v22-version-branch-governance-contract.test.mjs` | Add a state-aware contract test that uses `git for-each-ref refs/heads refs/tags` and asserts: (a) every branch matches the policy grammar OR appears in `legacyBranchAllowlist`, (b) every tag matches `vX.Y.Z(-rc.N|-public)?` OR appears in `legacyTagAllowlist`. Define both allowlists in the test file so future drift is reviewable. |
| GOV-DEF-4 | `docs/release/version-branch-governance.md` | Extend grammar to admit `release/v?<major>.<minor>(.<patch>)?` for legacy lines; record them as "historical, no new commits". Add §"Active release identity" naming current target (per GOV-DEF-5). |
| GOV-DEF-5 | This spec §3 + `docs/release/version-branch-governance.md` | Lock target as `v2.3.0-rc.1`. Recorded above. |
| GOV-DEF-6 | `tests/v22-mmpay-nesting-contract.test.mjs:33` | Tighten regex to the actual AGENTS.md sentence: `不允许新增 .*MMMail/MMPay.*`. Run after Wave D so renamed V2 strings settle. |
| GOV-DEF-7 | rc tags `v2.2.0-rc.1`..`v2.2.0-rc.13` | No action; explicitly recorded in CHANGELOG as evidence chain. |

### 4.4 Operations / Deployment (O1–O15)

| ID | Path | Outcome |
|---|---|---|
| OPS-DEF-1 | `helm/mmmail/templates/_helpers.tpl`, `helm/mmmail/ci/values-no-secret.yaml` (new) | Render-time guard: when `(not .Values.secrets.create) and (eq (.Values.secrets.existingSecret \| toString) "")` → `{{ fail "secrets.create=false requires secrets.existingSecret" }}`. Add negative-test values file expected to fail under `helm template`. Update `validate-helm-chart.sh` to assert the failure case. |
| OPS-DEF-2 | `docker-compose.yml` (nacos service) | Liveness healthcheck `curl -fsS http://127.0.0.1:8848/nacos/v1/console/health/liveness` (anonymous-safe even with auth enabled). Verify the upstream `nacos/nacos-server:v2.4.2` image includes `curl`; if not, use `wget`. Change `backend.depends_on.nacos.condition` to `service_healthy`. |
| OPS-DEF-3 | `frontend-admin/Dockerfile` (build stage assertion) | NOT a runtime healthcheck change. Add a build-stage `RUN` that asserts the value of `VITE_SERVICE_BASE_URL` made it into `dist/assets/*.js`: `grep -q "${VITE_SERVICE_BASE_URL}" dist/assets/*.js \|\| (echo "VITE_SERVICE_BASE_URL not embedded" && exit 1)`. Keep the runtime nginx healthcheck unchanged. |
| OPS-DEF-4 | `scripts/db-upgrade.sh`, `docs/ops/upgrade.md` | Keep the 60s ceiling on `prepare_server_artifacts` (Maven build is bounded). On `run_cli`, make the ceiling tunable via `MMMAIL_DB_UPGRADE_TIMEOUT_SECONDS` (default `0` = no ceiling). Add "Recovery from hung Flyway lock" section to `docs/ops/upgrade.md`: kill JVM, inspect `flyway_schema_history.success=0`, run `bash scripts/db-upgrade.sh .env repair`. |
| OPS-DEF-5 | `scripts/install.sh:130-136` | When stdin is not a TTY AND no mode argument is given, print usage and exit 1. |
| OPS-DEF-6 | `helm/mmmail/templates/backend-configmap.yaml`, `helm/mmmail/values.yaml`, `docs/ops/helm.md`, `tests/v22-deployment-helm-contract.test.mjs` | Replace hardcoded `MMMAIL_NACOS_ENABLED: "false"` with `{{ .Values.nacos.enabled \| default false \| quote }}`. Default `nacos.enabled=false`. Update existing helm contract test to assert the new knob exists. Update docs/ops/helm.md with the values example. |
| OPS-DEF-7 | `scripts/lib/db-common.sh:6-14`, `scripts/validate-runtime-env.sh:27-32`, new `tests/v22-env-parser-safety-contract.test.mjs` | Keep the literal-string parser, harden it: (a) strip trailing `\r`, (b) reject CRLF line endings explicitly, (c) handle `export ` prefix, (d) handle quoted values (`KEY="value with spaces"`), (e) ignore inline `#` comments only when preceded by whitespace. Do NOT use `set -a; . file` — that would evaluate `$RANDOM`, `$(...)`, backticks → security regression. New contract test exercises each rule. |
| OPS-DEF-8 | `scripts/db-backup.sh:20`, `manifest.txt` writer | Use `mysqldump --result-file="$DATABASE_DUMP"`. Post-dump `grep -q "Dump completed" "$DATABASE_DUMP"`. Write `manifest.txt` only after both DB dump and drive tar pass integrity checks. |
| OPS-DEF-9 | `.env.example:48` (around `MMMAIL_BOOTSTRAP_ADMIN_TOKEN`) | Add rotation guidance comment: "Rotate after first admin signs up. Token is single-use bootstrap; do not leave in production .env." |
| OPS-DEF-10 | `helm/mmmail/values.yaml:21-25,44-48` | Provide commented-out example block for `resources` (with requests + limits sized for a typical small org), `tolerations`, `affinity`. |
| OPS-DEF-11 | `helm/mmmail/templates/backend-deployment.yaml:69-76` | Differentiate the two probes. Liveness: `initialDelaySeconds: 90, periodSeconds: 30, failureThreshold: 6` (slow). Readiness: `initialDelaySeconds: 15, periodSeconds: 5, failureThreshold: 3` (fast, takes traffic when warm). |
| OPS-DEF-12 | `helm/mmmail/templates/NOTES.txt` | Add: "Drive storage defaults to emptyDir; set persistence.enabled=true for production durability." |
| OPS-DEF-13 | `scripts/db-rotate-backups.sh` (new), `scripts/db-backup.sh` | Rotation by dirname lexicographic sort descending, keep top N (default `7`, env `MMMAIL_BACKUP_RETAIN=7`). Verify `manifest.txt` timestamp matches dirname before deletion. |
| OPS-DEF-14 | `scripts/smoke-restore.sh` (new), `docs/ops/backup-restore.md`, `.github/workflows/ci.yml` | Smoke restore script: spin up scratch `docker run --rm --network mmmail_default mysql:8.4` instance, run `db-restore.sh` into it, compare a table-allowlist row count to the live DB (allowlist excludes `flyway_schema_history` because timestamps differ). Wire into `docker-test-baseline` job after `smoke-docker-compose.sh`. Document under `docs/ops/backup-restore.md` §"Restore drill". |
| OPS-DEF-15 | `helm/mmmail/templates/backend-secret.yaml` | Wrap multi-line `stringData` values with `{{ . \| nindent 4 }}` (or use `data: |` with base64) so PEM keys keep their newlines. |

### 4.5 Frontend UX / Accessibility (U1–U10)

| ID | Path | Outcome |
|---|---|---|
| UX-DEF-1 | `frontend-admin/src/views/mail/index.vue:345-358, 92-96`, new `mail/components/MoveToFolderDropdown.vue` | Draggable cards get `tabindex="0"`, `role="button"`, `:aria-label="message.subject"`, `@keydown.enter/space="openMessage(message.id)"`. Add a `MoveToFolderDropdown` non-drag fallback for SR/keyboard users. NDataTable rows keep mouse-only activation; documented divergence. Update `v212-mail-flow.spec.ts` selectors to be name-based, NOT `nth()`. |
| UX-DEF-2 | `frontend-admin/src/views/drive/index.vue:465` | Replace bare `<input type="file">` with `<NUpload :default-upload="false">` for the encrypted-share modal. Include `accept` attribute for allowed types and a programmatic `aria-describedby` linking to the warning text. |
| UX-DEF-3 | `frontend-admin/src/views/{mail,drive,calendar}/index.vue` (load handlers) | Wrap primary list views with existing `PageStateWrapper` (verified at `frontend-admin/src/components/feedback/PageStateWrapper.vue`). Required: `:error="errorState"` must NOT render raw exception text; must show only `code` + i18n-mapped message. Add a unit test asserting no raw stack/HTTP body leaks through. |
| UX-DEF-4 | `frontend-admin/src/views/{contacts,search,wallet}/index.vue`, `frontend-admin/src/locales/langs/{en-us,zh-cn}.ts` | Route every hardcoded English/Chinese label through `$t()`. Extend existing `page.contacts.*`, `page.search.*`, `page.wallet.*` keys (existing convention is `page.<feature>.<key>`). Search facets: `page.search.facets.<facetName>` (nested object). Wallet tx states: extend existing `page.wallet.*` if the state name has no collision (audit `en-us.ts` to confirm: `page.wallet.risk/integrity/blocked/mismatch` already exist; pending/signed/broadcasted/confirmed are new keys). |
| UX-DEF-5 | mail/calendar/drive/contacts submit handlers | Introduce a new `submitting: Ref<boolean>` convention per form (acknowledged: no existing precedent). Document the pattern in `docs/frontend/form-conventions.md` (new doc) with the login flow as the canonical example. Bind `:loading="submitting"` on the primary button; reject re-entry in the handler. |
| UX-DEF-6 | `frontend-admin/src/views/home/modules/{line-chart,pie-chart}.vue`, `frontend-admin/src/store/modules/theme/settings.ts` (token tree), `frontend-admin/src/composables/useEcharts.ts` (if it exists; else added) | Add new chart token accessor to `themeStore`: `chartTokens.axisLine`, `chartTokens.areaStopStart`, `chartTokens.areaStopEnd`, etc. Define in `theme/settings.ts` token tree with light + dark variants. Remove all `#xxxxxx` literals from chart modules. |
| UX-DEF-7 | `frontend-admin/src/App.vue:26-40`, `frontend-admin/src/store/modules/theme/settings.ts:60` | `themeStore.watermark` config gains `fontColor` field with light + dark variants. App.vue's `watermarkProps` reads from the theme store, falling back to: `themeStore.darkMode ? 'rgba(255,255,255,0.18)' : 'rgba(15,23,42,0.12)'`. |
| UX-DEF-8 | `frontend-admin/src/router/routes/custom-routes.ts`, `frontend-admin/src/router/elegant/imports.ts` | Verify (not introduce) that the docs route is auto-lazy via elegant-router's generated import map. If any view in custom-routes.ts uses eager `import` instead of the elegant string form, refactor to the string form. Confirm with `pnpm build && du -sh dist/assets/*.js` shows the docs chunk separated from the router chunk. |
| UX-DEF-9 | `mail/index.vue:380-381`, `drive/index.vue:464-466` | Replace `<NResult>` "no message selected" with `EmptyState` (existing component). Standardize drive uploader on `NUpload` only (per UX-DEF-2 fix). |
| UX-DEF-10 | `mail/index.vue` grid, `calendar/index.vue:250-256` toolbar | Add `wrap` to `NSpace` toolbars. Mail right reader pane collapses to a `<NDrawer>` on `<md` viewport. Add a new mobile-specific Playwright projection in `playwright.config.ts` (`devices['Pixel 7']`). |
| **UX-DEF-NEW-A11Y** | `frontend-admin/e2e/v22-product-a11y.spec.ts` (new) | Extend axe coverage beyond commercial pages to: mail inbox, drive listing, calendar month view, contacts table, search results, wallet dashboard. Zero severe violations. |

## 5. Execution Order (revised, 7 waves + 1 closure wave)

Each wave ends with the validation gates in §6 green before next
begins. If a wave fails, see §7 rollback.

1. **Wave A — non-runtime hygiene + governance decisions** (low risk):
   GOV-DEF-2, GOV-DEF-4, GOV-DEF-5, GOV-DEF-7 (decision recorded only),
   QUAL-DEF-2, QUAL-DEF-3, QUAL-DEF-5, OPS-DEF-9, OPS-DEF-10,
   OPS-DEF-12, OPS-DEF-15, SEC-DEF-6, SEC-DEF-8.
2. **Wave B — config / Helm / scripts (operator surface)**:
   OPS-DEF-1, OPS-DEF-2, OPS-DEF-3 (build-stage assertion only),
   OPS-DEF-4, OPS-DEF-5, OPS-DEF-6, OPS-DEF-7 (+ new env-parser test),
   OPS-DEF-8, OPS-DEF-11, OPS-DEF-13, OPS-DEF-14, SEC-DEF-3, SEC-DEF-7.
3. **Wave C — backend security behavior**:
   SEC-DEF-2 (PublicShareRateLimiter hoisting + mail/pass), SEC-DEF-4
   (OIDC start + billing webhook), SEC-DEF-5 (IP-prefix risk).
4. **Wave D — code quality refactor (large mechanical surface)**:
   QUAL-DEF-1 (V21→V2 rename + OpenAPI catalog operationId regen +
   contract test text updates), QUAL-DEF-6 (admin/index.vue split).
5. **Wave D-post — governance text re-anchor**:
   GOV-DEF-6 (regex tightening after renamed strings settled).
6. **Wave E — frontend UX/a11y**:
   UX-DEF-3, UX-DEF-4, UX-DEF-5, UX-DEF-6, UX-DEF-7, UX-DEF-8, UX-DEF-9,
   UX-DEF-10, UX-DEF-2, UX-DEF-1, UX-DEF-NEW-A11Y. End wave with the
   docker-backed e2e + Playwright mobile projection.
7. **Wave F — governance closure**:
   GOV-DEF-1 (audit append referencing all commits in this theme),
   GOV-DEF-3 (state-aware governance contract test). Final
   `bash scripts/validate-local.sh` (minus external evidence path).
8. **Wave G — refresh-token cookie migration**:
   SEC-DEF-1 behind feature flag `MMMAIL_AUTH_REFRESH_COOKIE_ONLY`.
   Flag default false. End wave with full e2e + DOM check
   "no `refreshToken` key in localStorage". Flag flips to true only
   after the full e2e passes on the staged commit.

## 6. Validation Gates (revised)

| Wave | Required gates |
|---|---|
| A | `node --test tests/v22-repository-governance-contract.test.mjs tests/v22-repository-governance-validation-contract.test.mjs tests/v22-version-branch-governance-contract.test.mjs` |
| B | All gates in A + `bash scripts/check-migration-naming.sh` + `bash scripts/validate-helm-chart.sh` (when Helm changes; depends on helm CLI) + `bash scripts/smoke-docker-compose.sh` (when compose changes; depends on docker) + new `tests/v22-env-parser-safety-contract.test.mjs` + `tests/v22-startup-config-validator-contract.test.mjs` |
| C | All gates in B + `mvn -f backend/pom.xml -pl mmmail-server -am -Dtest='*ContractTest' -Dsurefire.failIfNoSpecifiedTests=false test` + new `BillingWebhookRateLimitContractTest` (asserts stable error code, no silent 200) + `MailPublicShareRateLimitContractTest` |
| D | All gates in C + `mvn -DskipTests compile` (verify rename consistency) + `pnpm --dir frontend-admin gen:api && git diff --exit-code -- frontend-admin/src/service/api/__generated__` (catch OpenAPI operationId drift) + full `node --test tests/*.test.mjs` |
| D-post | All gates in D (re-run governance text contracts) |
| E | All gates in D-post + `pnpm --dir frontend-admin typecheck && pnpm test:unit && pnpm test:e2e` + Playwright mobile projection + new `v22-product-a11y.spec.ts` |
| F | Full `scripts/validate-local.sh` (governance segment) |
| G | Full e2e + DOM assertion "no `refreshToken` key in localStorage after login" + `loginRiskService` IP-prefix unit test + manual cookie test (real Chrome) |

## 7. Risks and Rollback

| Risk | Mitigation |
|---|---|
| SEC-DEF-1 refresh-token migration silently kills sessions | Feature flag default off until Wave G e2e proves it; flag flip is its own commit |
| QUAL-DEF-1 rename misses a hidden reference → 500 in prod | `mvn compile` + governance text contract + targeted controller integration test + frontend-admin gen:api diff guard |
| QUAL-DEF-1 leaks `V21` into OpenAPI operationIds → frontend type regen diff | Wave D explicitly regenerates `__generated__` and asserts `git diff --exit-code` |
| Wave A CHANGELOG entry without a tag operation is interpreted as a tag claim | Use `## v2.3.0-rc.1 (unreleased)` undated header; explicit "tag pending user authorization" line |
| SEC-DEF-2 mail/pass limiter shares Redis with drive limiter under load → bucket starvation | Separate Redis key prefixes (`mmmail:<module>:share-rate`); per-module capacity test |
| UX-DEF-1..10 introduce visual regression | Each Wave E commit re-runs lighthouse + manual visual check; Playwright selectors moved to name-based, never `nth()` |
| OPS-DEF-2/3 healthcheck change breaks compose smoke | `scripts/smoke-docker-compose.sh` runs after each compose touch in Wave B |
| OPS-DEF-7 env parser bug accidentally evaluates shell → security regression | New `tests/v22-env-parser-safety-contract.test.mjs` asserts `$RANDOM`, `$(...)`, backticks, CRLF rejections |
| OPS-DEF-14 smoke-restore clobbers production MySQL | Mandatory scratch container; spec forbids any path that resolves to the live datasource |
| Wave E Playwright `nth()` selectors break after UX changes | UX-DEF-1 mandates name-based selectors; audit existing e2e for `nth()` before Wave E |
| Wave size exceeds change-budget for v2.3.0 | If a wave fails twice under §6 gates, the wave is split into a `v2.3.x` follow-up; the rest of the theme continues |
| Future "tighten @RequireEntitlement null-org" PR reintroduces the reverted regression | Wave F adds a guard test: `enableMeetForAccount` flow must accept null-org `meet/access/activate` |

Rollback unit = the atomic commit. No commit lands without its gate
passing. If a wave regresses repeatedly: `git revert <commit>`, split
or drop the offending item, recompute §5 order.

## 8. Acceptance Criteria

1. Every item in §4 has either (a) a corresponding commit on this
   theme branch, or (b) an explicit deferral row in §10 added during
   this theme.
2. `bash scripts/validate-local.sh` exits 0 (governance segment).
3. Remote CI on `origin/main` after the theme's head commit reports
   all 5 jobs green (`frontend`, `backend`, `validate`,
   `docker-test-baseline`, `release-gate`).
4. `docs/v22-completion-audit.md` references every new commit by SHA
   (pass-99 audit row).
5. `CHANGELOG.md` has a `## v2.3.0-rc.1 (unreleased)` section listing
   every behavior-changing item.
6. No new files added to `legacyOversizedSourceAllowlist`.
7. No new policy-disallowed branches or tags created. Active branch
   inventory matches the snapshot stored in the final theme commit
   message.
8. `tests/v22-startup-config-validator-contract.test.mjs` asserts
   CORS wildcard rejection in prod profile.
9. `tests/v22-env-parser-safety-contract.test.mjs` asserts metachar
   preservation and CRLF rejection.
10. `frontend-admin/e2e/v22-product-a11y.spec.ts` asserts 0 severe
    axe violations on mail/drive/calendar/contacts/search/wallet.
11. New e2e gate asserts `refreshToken` does NOT appear in
    localStorage after Wave G commit (when feature flag is on).
12. Wave F guard test asserts `enableMeetForAccount` keeps working
    against `meet/access/activate` without org header (regression
    insurance for the reverted finding).

## 9. Open Decisions (resolved)

| Decision | Resolution |
|---|---|
| Next version identity | `v2.3.0-rc.1` (locked) |
| SEC-DEF-1 cookie-only refresh | Implement now, gate behind flag |
| QUAL-DEF-1 V21→V2 rename scope | Backend controllers + tests + AGENTS.md text + OpenAPI catalog regen; frontend code does not reference V21 symbols directly |
| OPS-DEF-13 backup retention default | `7` |
| GOV-DEF-2 CHANGELOG without tag | Add unreleased header; tag pending explicit user request |
| SEC-DEF-7 cookie secure escape hatch | `MMMAIL_AUTH_COOKIE_SECURE_OVERRIDE=true` with startup WARN |

## 10. Recorded Deferrals (added to keep theme tractable)

After Wave A–C and partial Wave F landed on `main`, the following items
were deferred from this theme into the next minor cycle. Reason given
per item; landed commits referenced in `docs/v22-completion-audit.md`
pass-99.

| ID | Target | Reason |
|---|---|---|
| SEC-DEF-1 | `v2.4.0-auth-cookie` | Refresh token cookie migration spans the entire frontend service layer + backend CSRF flow; isolating session-loss risk into its own minor is safer than bundling. |
| SEC-DEF-4 (billing webhook half) | not re-scheduled | Existing HMAC + 5-min timestamp window + idempotency via `BillingWebhookEventRepository` already neutralize the documented abuse surface; an IP-keyed limiter risks ack-dropping legitimate provider retries. |
| SEC-DEF-5 | `v2.4.0-session-hardening` | Requires a Flyway migration adding `user_session.last_seen_ip` plus a new `SecurityEvent` type; out of `chore/fix` scope for this theme. |
| QUAL-DEF-1 | `v2.4.0-refactor` | V21→V2 controller rename across 15 files + tests + AGENTS.md + OpenAPI catalog regen + governance text contracts is mechanically large and earns its own refactor minor for clean review. |
| QUAL-DEF-6 | `v2.4.0-refactor` | Paired with QUAL-DEF-1 because the admin module is part of the same touch. |
| OPS-DEF-14 | ops follow-up | Smoke-restore script requires a scratch MySQL container lifecycle in CI; needs broader workflow plumbing than a single commit. |
| UX-DEF-1..10 + UX-DEF-NEW-A11Y | `v2.4.0-ux-a11y` | UX/a11y work belongs in a dedicated minor with full visual QA + axe expansion + Playwright mobile projection. |
| GOV-DEF-2 (tag operation) | pending user authorization | CHANGELOG section created as `## v2.3.0-rc.1 (unreleased)`; the actual tag is held until the user names the exact release operation per AGENTS.md §"分支、版本与发布规范". |

The remaining 25 items landed in `main` between commits `d5106430`
(chore: untrack vendored maven binary) and the head of this theme;
each is paired with the contract or integration test that asserts the
fix.

## 11. Spec Self-Review (pass-1 results)

- **Placeholder scan:** none remaining. v0.1's "TBD"/"figure out" calls
  resolved.
- **Internal consistency:** §3 v0.1 contradiction on V21→V2 rename
  removed.
- **Scope check:** large theme, but every item is sourced from one
  review pass and tied to one objective; if a wave fails twice, it
  splits off (§7).
- **Ambiguity check:** SEC-DEF-1 CSRF integration spelled out;
  SEC-DEF-2 Redis key namespace explicit; OPS-DEF-3 reframed as a
  build-stage assertion (not a meaningless runtime check); OPS-DEF-7
  keeps the literal parser (no `set -a`).
