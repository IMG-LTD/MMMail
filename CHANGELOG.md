# Changelog

## v2.3.0-rc.2 (unreleased)
- Commercial line convergence: collapse OSS billing surface to License-as-the-paid-line. See `docs/superpowers/specs/2026-05-25-v23-commercial-line-convergence-spec.md`.
- **Removed** (forward-only; back up before upgrading):
  - `SuiteBillingController` and the entire `/api/v1/suite/billing/**` + `/api/v1/suite/pricing/**` surface (quote, checkout-draft, payment-methods, subscription-actions, offers, overview, center, invoices).
  - Frontend `/admin/billing/{subscriptions,invoices,payment_methods,offers}` sub-routes; `admin/index.vue` shrinks from 500 to ~160 lines.
  - SQL tables `suite_billing_invoice`, `suite_billing_payment_method`, `suite_billing_subscription_state`, `suite_checkout_draft`, `suite_subscription` (dropped by `V43__drop_retired_suite_billing_tables.sql`).
  - Backend tests `SuiteBillingCenterIntegrationTest`, `SuiteBillingParityIntegrationTest`, `SuitePricingCatalogServiceTest`; frontend contract `v212-admin-billing-workflow-contract.test.mjs`.
  - `data-inventory.yaml` rows for the five retired tables.
- **Kept (commercial surface)**: `CommercialLicenseController`, `BillingReadinessController`, `BillingWebhookController` (external `mmmail-billing-gateway` integration seam; HMAC + idempotency + 5-min window already hardened in v2.3.0-rc.1).
- **Promoted in maturity matrix**: Contacts → GA (was undeclared); Community → BETA (was undeclared); Authenticator → BETA (was Preview); Meet → BETA-gated (was Preview).
- **New contract test** `tests/v23-billing-surface-shrunk-contract.test.mjs` asserts the retired routes/files/tables stay retired and the license/readiness/webhook trio remains.
- Tag pending explicit authorization.

## v2.3.0-rc.1 (unreleased)
- Post-release hardening theme closing 25 of 46 findings from the 5-axis pre-launch adversarial review (security, code quality, release governance, deployment/ops, frontend UX/a11y). See `docs/superpowers/specs/2026-05-22-v22-post-release-hardening-spec.md` and `docs/v22-completion-audit.md` pass-99.
- Tag pending explicit authorization; rc tags `v2.2.0-rc.1`..`v2.2.0-rc.13` retained on origin as historical evidence chain.
- Behaviour changes:
  - **CORS**: `mmmail.cors-allowed-origins` rejects bare wildcards (`*`, `*://*`, `https://*`, `http://*`) in every profile and additionally rejects non-FQDN wildcards in prod; explicit subdomain patterns like `https://*.partner.com` stay allowed.
  - **Auth cookie**: prod profile asserts `mmmail.auth.cookie.secure=true` when `mmmail.public-base-url` starts with `https://`. Operators behind a TLS-terminating reverse proxy may opt out with `mmmail.auth.cookie.secure-override=true` (startup WARN).
  - **OIDC start**: anonymous `POST /api/v2/auth/oidc/login` is rate-limited per IP via the existing `OIDC_LOGIN_START` filter scope (no new env required).
  - **Public-share rate limit**: `MailPublicController` and `PassPublicController` now apply the shared `PublicShareRateLimiter` (module-scoped Redis prefixes `mmmail:<module>:share-rate`). Throttled requests return stable `RATE_LIMITED` (code 10004). Tunable via the new `mmmail.public-share-rate-limit.{window-seconds,max-requests,redis-key-prefix}` properties (legacy `mmmail.drive.public-share-rate-limit.*` kept as fallback).
  - **install.sh**: when stdin is not a TTY and no mode argument is provided, the installer exits 1 with the usage hint instead of silently picking minimal mode.
  - **Helm chart**: `mmmail.assertSecretsResolvable` fails fast when `secrets.create=false` and `secrets.existingSecret=""`, and also when `secrets.create=true` is set without the four mandatory `stringData` keys. New `nacos.enabled` knob (default false) replaces the previously hardcoded ConfigMap value. Liveness/readiness probes split into slow/fast variants.
  - **CI workflow**: every job declares `timeout-minutes` ceilings (`frontend:30 backend:25 validate:60 docker-test-baseline:45 release-gate:25`).
  - **db scripts**: `db-restore.sh` restores atomically into a staging dir and quarantines the previous data under `<dir>.replaced.<timestamp>`. `db-upgrade.sh` exposes `MMMAIL_DB_UPGRADE_TIMEOUT_SECONDS` (run_cli ceiling, default 0 = unbounded) and `MMMAIL_DB_UPGRADE_PREPARE_TIMEOUT_SECONDS` (build ceiling, default 60s). New `db-rotate-backups.sh` retains the last `MMMAIL_BACKUP_RETAIN=7` backups by directory name; partial backups (missing `manifest.txt`) are skipped, never deleted.
  - **Frontend container**: the runtime CMD now exits 1 immediately if `VITE_SERVICE_BASE_URL` is empty instead of silently shipping a no-API SPA.
  - **Env loader**: `scripts/lib/db-common.sh` and `scripts/validate-runtime-env.sh` reject CRLF endings, accept an `export ` prefix, tolerate a single space around the `=` sign, unwrap single/double quote pairs without evaluating shell metacharacters, and require keys to be valid POSIX env var identifiers. New `tests/v22-env-parser-safety-contract.test.mjs` exercises the rules.
  - **OIDC SSRF guard**: `OidcEndpointPolicy.forbiddenIpv4Literal` rejects multicast (224/4), reserved (240/4), and CGNAT (100.64/10) ranges in addition to the existing private/loopback set.
  - **Observability**: ContactService CSV import logs WARN per skipped row with the redacted email domain (no PII), DriveService parent-folder fallback logs WARN, MailService/MailFilterService label JSON failures log WARN.

## v2.2.0-public
- Scoped public release of the MMMail Free self-host surface bound to commit `f3446b75`. See `docs/release/v2.2.0-public-release-notes.md`.
- Full GA remains blocked on external OIDC live evidence, image-digest binding, and private billing repository per `docs/v22-external-evidence-checklist.md`.

## v2.1.2
- Renamed legacy admin frontend to frontend-admin; moved dev-only artifacts to a local filesystem archive; ingested v2.1.3 closure code into main history.
- Closed v2.1.2 release-gate via v2.1.3 followups (T-1..T-7 + U-1..U-6).
- Promoted docker-backed e2e, oxfmt hard blocking, CI release-gate, and v2.1.4 roadmap ownership.

## v2.0.4
- Added Bash and PowerShell one-click installers for minimal and standard Docker Compose deployment paths.
- Restructured first-time install documentation around one-click, Docker manual, bare-metal manual, and local development paths.
- Added browser-local first-login onboarding with four quick-start steps and a Settings reopen entry.

## v2.0.3
- Preserved the mixed legacy repository state on `archive/v2-only-pre-cleanup-20260423` before simplifying `main`.
- Replaced the last `frontend/` runtime, compose, CI, and validation entrypoints with `frontend-v2`.
- Refreshed install, upgrade, runbook, support-boundary, and release docs for the v2-only mainline.

## v2.0.2
- Closed the remaining frontend route/runtime and backend billing-readiness hardening gaps within the shipped `v2.0.0` boundary.

## v2.0.1
- Promoted frontend-v2 and backend capability hardening regressions into the release gate without changing the shipped top-level product boundary.

## v2.0.0
- Replaced the v1 execution baseline with the MMMail v2 route, contract, and milestone architecture.
- Added extraction-ready backend modules and frontend-v2 shared contracts.
- Promoted release validation so `frontend-v2` now participates in local and CI release gates.
