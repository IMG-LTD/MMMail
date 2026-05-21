# MMMail v2.2 Edition + License Spec

**Status**: current for `v2.2.0-public` scoped public release
**Date**: `2026-05-21`

This spec fixes the public repository boundary for edition resolution, offline license upload, and anti-tamper checks. It complements `docs/commercial/edition-entitlement-surface.md`; that file lists the current endpoint surface, while this file describes the license contract and verification path.

## 1. Scope

- The public repository verifies licenses and enforces entitlements at the server boundary.
- The public repository does not sign licenses, store signing material, process real payments, or grant paid success from `provider=none`.
- The external license issuer owns customer identity checks, payment evidence, signing operations, key custody, and revocation or reissue policy.
- Frontend gates are UX hints only. `CommercialAuthorizationGate`, `FeatureGate`, and backend controllers are the security boundary.

## 2. Runtime Flow

1. MMMail starts with the built-in vendor license public key as the default trust root.
2. The customer obtains an offline license file from the issuer.
3. The admin uploads the file through the settings license panel or directly calls `POST /api/v2/billing/license/file`.
4. The backend parses the signed license, verifies the Ed25519 signature, checks `orgId`, expiry, product, edition, and feature claims, then persists only the accepted license state.
5. Every protected request resolves edition with verified active license first and trusted webhook subscription state second; the workspace row only proves the organization exists and never grants paid features.

The JSON endpoint `POST /api/v2/billing/license` accepts the same signed license key as a request body. The multipart endpoint is preferred for self-hosted offline operations because it keeps the operator workflow explicit and auditable.

## 3. License Key Contract

The signed license uses `header.payload.signature` with base64url segments.

Header requirements:

- `alg`: `EdDSA`
- `typ`: `MMMail-License`

Payload requirements:

- `licenseId`: stable issuer identifier
- `product`: `MMMail`
- `orgId`: target organization ID
- `edition`: `PRO` or `BUSINESS`
- `seats`: positive seat count from the issuer policy
- `features`: feature codes from the server registry
- `issuedAt`: ISO-8601 instant
- `expiresAt`: ISO-8601 instant

The signature covers the exact `header.payload` bytes. Any changed claim, changed organization, changed feature list, or changed expiry must invalidate the signature.

## 4. Verification Boundary

The verifier must reject:

- malformed base64url or missing segments
- unsupported header `alg` or `typ`
- invalid Ed25519 signature
- local public key override requested without `MMMAIL_LICENSE_PUBLIC_KEY`
- public key that cannot verify Ed25519
- non-`MMMail` product claim
- `orgId` mismatch
- expired license
- unknown feature code
- invalid claim shape

An installed license is not trusted just because it is stored in the database. It must be re-verified before granting a paid edition. If verification fails, the server must return an explicit failure reason instead of falling back to paid success.

## 5. Edition Precedence

Edition resolution is deterministic:

1. verified active license first
2. trusted subscription state second
3. organization existence fallback to `FREE`

Subscription state grants paid edition only when it comes from the webhook provider and has a paid status. `provider=none` never grants paid success. This keeps local demo and self-hosted defaults from becoming a hidden paid bypass.

## 6. Offline Operation

Offline license activation requires no live payment provider callback. The self-hosted operator only needs:

- an authenticated organization admin session
- active organization membership with management permission
- built-in vendor trust root, or `MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE=true` with `MMMAIL_LICENSE_PUBLIC_KEY` for local smoke tests
- a signed `.license`, JSON, or text file containing the license key

The signing private key remains with the external issuer and must not be placed in source templates, Docker images, Helm values, Compose files, or customer runtime env files.

## 7. Anti-Tamper Controls

The public runtime raises the cost of license tampering through:

- Ed25519 signature verification over all grant claims
- organization binding through `orgId`
- product binding through `product=MMMail`
- expiry checks using server time
- feature registry validation
- server-side entitlement enforcement on protected APIs
- explicit denial when a stored license cannot be verified
- no paid state from `provider=none`
- no paid fallback from `org_workspace.edition`
- production default ignores runtime replacement of the vendor public key

These controls do not replace issuer-side key custody, customer vetting, payment evidence, or revocation policy. Those remain outside this repository.

## 8. Validation

Required local checks for license changes:

```bash
node --test tests/v22-commercial-boundaries-contract.test.mjs
timeout 60s mvn -f backend/pom.xml -pl mmmail-server -am -Dtest=BackendV22LicenseVerifierContractTest,BackendV22LicenseManagementApiContractTest,BackendV22EditionCoreContractTest,BackendV22EntitlementEnforcementContractTest -Dsurefire.failIfNoSpecifiedTests=false test
bash scripts/smoke-docker-compose.sh
```

Release candidates must continue to run `bash scripts/release-gate.sh`, which includes compose smoke, license upload smoke, commercial boundary contracts, and legacy frontend reintroduction guards.
