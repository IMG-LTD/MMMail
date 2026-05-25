---
status: draft
spec_version: v23-commercial-line-convergence-v0.1
spec_owner: main
target_release: v2.3.0-rc.2 (post-v2.2.0-public hardening + commercial line convergence)
review_history:
  - pass-0 draft after 4-axis debate (product, user, dev, test) (2026-05-25)
authoritative_sources:
  - AGENTS.md
  - docs/v22-open-source-commercial-spec.md
  - docs/release/version-branch-governance.md
  - docs/open-source/module-maturity-matrix.md
  - docs/release/v2-support-boundaries.md
  - docs/superpowers/specs/2026-05-22-v22-post-release-hardening-spec.md (v0.2 + §10 deferrals)
---

# v2.3.0-rc.2 Commercial Line Convergence Spec

## 1. Goal

Collapse the OSS-side billing surface to **License-as-the-paid-line**, retire shipped-but-engineless Preview modules, and document the resulting product surface honestly in `module-maturity-matrix.md`. This is one cohesive product-clarity theme that pays four debts at once:

- removes a credibility-tax UI (fake checkout/subscription/payment-method/invoice flows);
- closes the SECOND-pass scope-reviewer finding that "Preview" modules without engines undermine the GA list;
- finally lists Contacts and Community in the maturity matrix (they're shipped already);
- shrinks the legacy oversize allowlist by ~500 LoC (admin/index.vue drops below the soft cap for free, which closes QUAL-DEF-6 deferral without a separate refactor minor).

**Primary objective (per AGENTS.md §"分支、版本与发布规范"):**

> "License-as-the-paid-line: collapse OSS billing UI/API to license verification + entitlement evidence + external-gateway webhook ingress; retire engineless Preview modules; document the resulting product surface."

## 2. Cross-functional Debate Consensus

Four reviewer agents (Product, User, Developer, Tester) reached the following:

| Decision | P | U | D | T | Outcome |
|---|---|---|---|---|---|
| Delete `SuiteBillingController.*` (quote/checkout/payment-methods/subscription-actions/offers) | ✓ | ✓ | ✓ | ✓ | **Delete** |
| Keep `CommercialLicenseController` | ✓ | ✓ | ✓ | ✓ | **Keep** |
| Keep `BillingReadinessController` (re-frame as edition/entitlement readiness) | ✓ | ✓ | ✓ | ✓ | **Keep** |
| Keep `BillingWebhookController` (external gateway ingress) | ✓ | ✓ | ✓ | ✓ | **Keep**; no extra feature flag (HMAC + idempotency already hardened) |
| Delete `WalletController` + `WalletParityController` + service + entities | ✓ | ✓ | ✓ | ✓ | **Delete** |
| Delete `VpnController` + service + entities | ✓ | ✓ | ✓ | ✓ | **Delete** |
| Delete `StandardNotesController` + service | ✓ | ✓ | ✓ | ✓ | **Delete** |
| Delete `SimpleLoginController` + service | ✓ | ✓ | ✓ | ✓ | **Delete** |
| `LumoController` AI shell | P/U: delete; D: keep behind flag; T: same | mixed | mixed | mixed | **Delete** (no downstream wires it; if needed later, re-add behind a real provider contract) |
| Meet (full WebRTC signaling shipped) | PROMOTE TO BETA | hide-by-default | keep | gate flag | **Keep BETA; hide behind `feat.meet.enabled=true` default false** (signaling-only is honest as preview, but the depth justifies BETA label) |
| Authenticator (full TOTP + portability) | PROMOTE TO BETA | keep | keep | keep | **PROMOTE TO BETA**, keep visible by default (it's a real OTP store) |
| Contacts | add to matrix GA | add | add | add | **Add to matrix as GA** |
| Community | add to matrix BETA | add | add | add | **Add to matrix as BETA**, default-on |
| New contract test asserting deleted endpoints stay deleted | ✓ | n/a | ✓ | ✓ (single highest-value) | **Required** (`BackendV22BillingSurfaceShrunkContractTest`) |

## 3. Scope

### 3.1 In scope (v2.3.0-rc.2)

| Group | Items | Files affected (approx) |
|---|---|---|
| Billing UI/API shrink | Delete SuiteBilling layer; trim admin/index.vue to License + Edition + Readiness | ~10 backend + ~5 frontend + 3 docs |
| Preview module retirement | Delete Wallet, VPN, StandardNotes, SimpleLogin, Lumo (controller + service + entities + DTO + mapper + view + route + api client + i18n keys) | ~50 backend + ~20 frontend |
| Meet/Authenticator label correction | Maturity matrix update + Meet hidden behind feature flag default false | 3 docs + 1 capability file |
| Contacts + Community add to matrix | Maturity matrix entries | 1 doc |
| Governance contracts | Update `BackendV22EntitlementEnforcementContractTest` for removed endpoints; add `BackendV22BillingSurfaceShrunkContractTest`; update `v22-repository-governance-contract` allowlist | 2 backend tests + 1 root test |
| Operator docs | install.md gains "what works / what's gated" preamble; helm.md adds NOTES walkthrough; v2-support-boundaries.md splits Preview into "removed" vs "hidden behind flag" | 3 docs |
| ROADMAP/CHANGELOG | New v2.3.0-rc.2 section reflecting the cut | 2 docs |

### 3.2 Out of scope (deferred)

- SCIM 2.0 / SAML 2.0 (was v2.3 direction)
- BYOK / multi-region / SOC2 docs (v2.4+ direction)
- Live OIDC IdP / image-digest / private billing external evidence (all four irreducibly external)
- QUAL-DEF-1 V21→V2 controller rename (mechanical refactor minor; sequenced first in v2.4 deferral list)
- SEC-DEF-1 auth-cookie migration (v2.4.0-auth-cookie)
- SEC-DEF-5 session IP-prefix risk (needs Flyway migration; v2.4.0-session-hardening)

### 3.3 Edge cases

- **MailFeatureIntegrationTest 8661 LoC** — split is desirable but is engineering debt not blocked by this theme. Deferred to `v2.4.0-refactor` minor with the V21→V2 rename.
- **Frontend e2e coverage gap (5/43 routes)** — three new e2e specs (`v22-calendar-share-conflict`, `v22-drive-version-restore`, `v22-admin-license-bridge`) are nice-to-have; pick at most one as proof-of-coverage during this theme to keep the cut atomic.
- **Lumo retention bet (D vs P/U)** — the developer "keep behind flag" argument loses to the product "AI shells age worst" argument because the OSS repo has no AI provider contract. If a real provider lands later, re-add Lumo with that contract in the same PR.

## 4. Item Inventory

### 4.1 Billing Simplification (B1–B6)

| ID | Path | Outcome |
|---|---|---|
| B-DEL-1 | `backend/mmmail-server/src/main/java/com/mmmail/server/controller/SuiteBillingController.java` | Delete the entire controller (`/api/v1/suite/billing/**`, `/api/v1/suite/pricing/**`). |
| B-DEL-2 | `service/SuiteBillingService.java`, `service/SuiteBillingCenterService.java`, `service/SuitePricingCatalogService.java`, + `mapper/SuiteCheckoutDraftMapper.java`, + `entity/SuiteCheckoutDraft.java`, + matching DTO/VO | Delete the entire layer that backs the retired endpoints. |
| B-DEL-3 | `frontend-admin/src/views/admin/index.vue`, `admin/billing-options.ts` | Remove subscriptions/invoices/payment-methods/offers tabs; keep License + Edition + Readiness panel. Verify the file drops below 500 LoC (closes QUAL-DEF-6 deferral). |
| B-DEL-4 | `frontend-admin/src/service/api/billing.ts` | Drop quote/checkout-draft/payment-methods/subscription-actions client functions; keep license endpoints + readiness probe + webhook diagnostics if present. |
| B-DEL-5 | `frontend-admin/src/router/routes/custom-routes.ts` | Remove `admin_billing_subscriptions / invoices / payment_methods / offers` route entries; keep `admin_billing` root (now redirects to License panel). |
| B-DEL-6 | `frontend-admin/src/locales/langs/v22-commercial/{en-us,zh-cn}.ts` + main locale | Remove keys that only addressed the deleted UI; keep license/edition/readiness keys. |
| B-DEL-7 | Flyway forward-only migration | Add new migration that `DROP TABLE IF EXISTS suite_checkout_draft` (and any other tables backing deleted entities). |
| B-KEEP-1 | `CommercialLicenseController` + service + storage | KEEP unchanged. This is the paid-line evidence surface. |
| B-KEEP-2 | `BillingReadinessController` | KEEP; capability payload renamed from "billing readiness" to "edition + entitlement readiness" if the existing field shape allows it. |
| B-KEEP-3 | `BillingWebhookController` + `BillingWebhookVerifier` + `BillingWebhookService` + `BillingWebhookEventRepository` | KEEP unchanged. The external `mmmail-billing-gateway` posts here; HMAC + idempotency + 5-min window are already hardened. |

### 4.2 Preview Module Retirement (P1–P5)

For each: delete controller + service + DTO/VO + entity/mapper + Flyway forward-only `DROP TABLE` migration + frontend view + route + service api client + i18n keys + e2e spec (if any) + capability registry references.

| ID | Module | Backend files | Frontend files | Notes |
|---|---|---|---|---|
| P-DEL-1 | Wallet | `WalletController.java`, `WalletParityController.java`, `service/Wallet*Service.java`, `entity/Wallet*`, `mapper/Wallet*Mapper.java`, DTOs/VOs | `views/wallet/`, `router/routes/custom-routes.ts` wallet_* entries, `service/api/wallet.ts`, `store/modules/wallet/`, locale `page.wallet.*` | Existing `e2e/v212-wallet-flow.spec.ts` is deleted with the module. Existing `tests/v212-wallet-flow-contract.test.mjs` updated. Drop `WalletParityIntegrationTest` and `WalletParityAdvancedIntegrationTest`. |
| P-DEL-2 | VPN | `VpnController.java`, `service/Vpn*Service.java`, entity, mapper, DTOs | `views/vpn/`, `router/routes/custom-routes.ts` vpn_* entries, `service/api/vpn.ts`, locale `page.vpn.*` | `VpnWorkspaceIntegrationTest` deleted. |
| P-DEL-3 | Standard Notes | `StandardNotesController.java`, service, entity, mapper, DTOs | `views/notes/` (note: distinguish from Docs notes), `service/api/standard-notes.ts`, locale `page.standardNotes.*` | If `notes/` view is actually Standard Notes (not Docs), remove. If it's Docs notes, keep. Read `views/notes/index.vue` to disambiguate. |
| P-DEL-4 | SimpleLogin | `SimpleLoginController.java`, service, entity, mapper, DTOs | `views/integrations/simplelogin/`, `service/api/simplelogin.ts`, locale `page.simplelogin.*` | The `integrations/` parent route still has a child generated `integrations_simplelogin`; remove. |
| P-DEL-5 | Lumo AI | `LumoController.java`, service, entity, mapper, DTOs | Not in `views/` based on audit; remove backend only. | No frontend view exists. |
| P-HIDE-1 | Meet | Backend stays; add `feat.meet.enabled` capability flag, default false | `views/meet/` stays; gate route entry behind capability | `e2e/v212-meet-flow.spec.ts` runs only when feat flag is set in test env. |
| P-PROMOTE-1 | Authenticator | Backend stays; default-on | View stays; maturity matrix line moves from Preview to Beta | No file deletion. |

### 4.3 Documentation Updates (D1–D5)

| ID | Path | Outcome |
|---|---|---|
| D-1 | `docs/open-source/module-maturity-matrix.md` | Rewrite the matrix table. Add Contacts (GA), Community (Beta), Meet (Beta, gated), Authenticator (Beta). Remove Wallet/VPN/StandardNotes/SimpleLogin/Lumo rows. |
| D-2 | `README.md` "当前已交付" + "当前不承诺" | Update to reflect: Mail/Calendar/Drive/Pass/Contacts/Community on the visible default; Meet+Authenticator as Beta; explicitly call out that Wallet/VPN/StandardNotes/SimpleLogin/Lumo are NOT shipped. |
| D-3 | `docs/release/v2-support-boundaries.md` | Split Preview row into "removed" and "gated behind feat flag" sections. Cross-link to the `feat.*.enabled` defaults in `.env.example`. |
| D-4 | `docs/ops/install.md` | Add §0 "What works out of the box" + §"Feature flags" listing the gated modules + the new env vars (MMMAIL_AUTH_COOKIE_SECURE_OVERRIDE, MMMAIL_DB_UPGRADE_*, MMMAIL_BACKUP_RETAIN). |
| D-5 | `CHANGELOG.md` | Add v2.3.0-rc.2 section listing the cut + the promotions. |

### 4.4 Test/Contract Updates (T1–T6)

| ID | Path | Outcome |
|---|---|---|
| T-NEW-1 | `tests/v22-billing-surface-shrunk-contract.test.mjs` (new) | Assert that the deleted routes (`/api/v1/suite/billing/**`, `/api/v1/suite/pricing/**`, `/api/v1/wallet/**`, `/api/v1/vpn/**`, `/api/v1/standard-notes/**`, `/api/v1/simplelogin/**`, `/api/v1/lumo/**`) appear NOWHERE in `backend/mmmail-server/src/main/java/com/mmmail/server/controller/`. Source-grep contract. |
| T-UPD-1 | `tests/v22-repository-governance-contract.test.mjs` | Remove references to deleted controllers from oversize allowlist / source-line guard if any. Update `admin/index.vue` line guard if it now falls below 500. |
| T-UPD-2 | `backend/...BackendV22EntitlementEnforcementContractTest` | Remove cases for endpoints that no longer exist; add a "controller bean is not registered" assertion for each deleted controller. |
| T-UPD-3 | `tests/v212-deployment-env-contract.test.mjs` | Add a `featureFlagDefaults` block asserting `feat.meet.enabled` default is `false`. |
| T-DEL-1 | Test files of deleted modules | Delete `WalletParityIntegrationTest`, `WalletParityAdvancedIntegrationTest`, `VpnWorkspaceIntegrationTest`, and matching frontend contract specs (`tests/v212-wallet-*-contract.test.mjs`, etc.). |
| T-FE-1 | `frontend-admin/e2e/v212-wallet-flow.spec.ts`, `v212-meet-flow.spec.ts` | Delete wallet; gate meet by env var (`MM_FEAT_MEET=1` to run). |

## 5. Execution Order

Sequencing matters because some deletions cascade through tests/docs. Five waves:

1. **Wave α — Docs + maturity matrix first.** Rewrite `module-maturity-matrix.md`, `README.md`, `v2-support-boundaries.md`, `CHANGELOG.md`. Land before code so reviewers see the intent.
2. **Wave β — Frontend cut.** Delete views/routes/api/locale for Wallet/VPN/StandardNotes/SimpleLogin + admin billing tabs. Run `pnpm typecheck && pnpm test:unit && pnpm exec eslint .`.
3. **Wave γ — Backend cut.** Delete controllers + services + entities + DTOs + mappers for Wallet/VPN/StandardNotes/SimpleLogin/Lumo + SuiteBilling layer. Add Flyway `V43__drop_retired_module_tables.sql` (forward-only). Run `mvn compile` + ContractTests.
4. **Wave δ — Test & governance updates.** Add `T-NEW-1`, update `T-UPD-1`, `T-UPD-2`, `T-UPD-3`. Delete `T-DEL-1` set.
5. **Wave ε — Feature flag wiring + final validation.** Add `feat.meet.enabled` to `application.yml`/`.env.example`. Run full local validate. Push.

## 6. Validation Gates Per Wave

| Wave | Required gates |
|---|---|
| α | `node --test tests/v22-repository-governance-contract.test.mjs tests/v22-repository-governance-validation-contract.test.mjs tests/v22-version-branch-governance-contract.test.mjs` |
| β | + `pnpm --dir frontend-admin typecheck && pnpm test:unit && pnpm exec eslint . && pnpm exec oxfmt --check && pnpm exec oxlint` |
| γ | + `mvn -f backend/pom.xml -pl mmmail-server -am -DskipTests compile && mvn -Dtest='*ContractTest' test` |
| δ | + new `tests/v22-billing-surface-shrunk-contract.test.mjs` runs green; `node --test tests/*.test.mjs` all green |
| ε | + `bash scripts/validate-local.sh` (governance segment) |

## 7. Risks and Rollback

| Risk | Mitigation |
|---|---|
| Frontend view delete leaves dangling import in store/router | TS strict + `pnpm typecheck` after Wave β |
| Backend service delete leaves dangling autowired bean | `mvn compile` after Wave γ |
| Deleted Flyway-tracked table on a deployed system → upgrade failure | Forward-only migration `V43__drop_retired_module_tables.sql`; document in `docs/ops/upgrade.md` that the v2.3.0-rc.2 upgrade is **one-way** for operators on Wallet/VPN/StandardNotes/SimpleLogin data |
| Existing operator running Wallet on Mock | Release-note: "Wallet/VPN/StandardNotes/SimpleLogin are retired in v2.3.0-rc.2; back up before upgrading if you stored test data" |
| Hidden Meet route breaks existing bookmarks | Route returns `404` when flag is off; e2e cover this |
| Frontend admin/index.vue still over 500 LoC after cut | Asserted in `tests/v22-repository-governance-contract.test.mjs`; if over, the test fires |

Rollback unit = atomic commit. If any wave's validation gate is red, `git revert` and split.

## 8. Acceptance Criteria

1. `backend/.../controller/` no longer contains `WalletController`, `VpnController`, `StandardNotesController`, `SimpleLoginController`, `LumoController`, `WalletParityController`, `SuiteBillingController`.
2. `frontend-admin/src/views/` no longer contains `wallet/`, `vpn/`, `notes/` (if it was Standard Notes), `integrations/simplelogin/`.
3. `frontend-admin/src/router/routes/custom-routes.ts` does not contain the retired route entries.
4. `docs/open-source/module-maturity-matrix.md` contains rows for Contacts, Community, Meet (Beta gated), Authenticator (Beta).
5. `tests/v22-billing-surface-shrunk-contract.test.mjs` exists and is in the root contract suite.
6. `frontend-admin/src/views/admin/index.vue` line count ≤ 500 after billing-tab removal.
7. `CHANGELOG.md` has a `v2.3.0-rc.2 (unreleased)` section listing every removed and promoted item.
8. `bash scripts/validate-local.sh` (governance segment) exits 0.
9. CI 5 jobs green on the head commit.

## 9. Open Decisions (resolved)

| Decision | Resolution |
|---|---|
| Lumo retention | Delete now; re-add only when a real AI provider contract lands |
| Meet visibility | Hide behind `feat.meet.enabled=false` default; promote to Beta in matrix |
| Authenticator visibility | Keep visible default; promote to Beta in matrix |
| Webhook controller | Keep without extra feature flag (HMAC + idempotency already hardened) |
| `notes/` view | Read the file to determine whether it's Standard Notes or Docs notes; delete only if the former |
| Forward-only DB cleanup | Yes; new migration drops retired tables and is documented as one-way |

## 10. Recorded Deferrals (not in this theme)

- QUAL-DEF-1 V21→V2 rename → `v2.4.0-refactor`
- SEC-DEF-1 auth-cookie → `v2.4.0-auth-cookie`
- SEC-DEF-5 session IP-prefix → `v2.4.0-session-hardening`
- UX-DEF-1..10 + NEW-A11Y → `v2.4.0-ux-a11y`
- MailFeatureIntegrationTest 8661 LoC split → `v2.4.0-refactor`
- Frontend e2e expansion (3 candidate specs) → `v2.4.0-ux-a11y`
- SCIM 2.0 / SAML 2.0 / status page / SDK gen → `v2.4.0+` direction work
- GOV-DEF-2 tag operation → pending explicit user authorization, post-CI-green

## 11. Spec Self-Review (pass-1)

- **Placeholder scan:** none.
- **Internal consistency:** §4 inventory matches §5 execution order; §8 acceptance criteria are file-existence/test-existence checks (verifiable).
- **Scope check:** large theme but cohesive (every deletion serves "License-as-paid-line").
- **Ambiguity check:** `notes/` view (Standard Notes vs Docs notes) flagged in §9 to resolve at execution time before deletion.
