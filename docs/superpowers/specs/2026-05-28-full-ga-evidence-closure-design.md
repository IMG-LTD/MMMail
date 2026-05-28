# Full GA Evidence Closure Design

Date: 2026-05-28
Status: Approved by delegated user authorization
Owner: Codex

## Context

The current repository HEAD is `82307527fbea257afbfe7e1bf0ab062d3de486ae` on `origin/main`.
The remote `MMMail CI` run `26567703945` completed successfully for that
commit, including `frontend`, `backend`, Docker baseline, `validate`, and the
final `release-gate`. The release-gate log reports `22 passed, 0 skipped`.

The remaining Full GA blocker is not ordinary CI. The explicit verifier
`bash scripts/validate-v22-external-evidence.sh` still fails because the live
external evidence package is incomplete:

- BUS-01 live Keycloak/OIDC SSO evidence is missing.
- OBS-01 live `mmmail.oidc.callback` trace evidence is missing.
- GATE-01 live Keycloak/OIDC gate evidence is missing.
- DEP-02 current-HEAD image digest, GHCR, and same-tag release-note evidence is
  missing.
- Private billing repository, real payment provider, and license-signing
  evidence is missing.
- The current GitHub CLI token cannot verify GHCR package versions because it
  lacks `read:packages`.

## Objective

Complete every remaining pre-launch item that can truthfully affect Full GA
readiness. Completion means the external evidence verifier passes for one
consistent public MMMail commit, release tag, image digest set, OIDC evidence
package, and private billing evidence package.

## Options Considered

### Option A: Evidence-first closure by independent tracks

Split the work into three evidence tracks: live OIDC, image digest/release, and
private billing. Finish repository-controlled and environment-controlled work
where real systems are available. Treat unavailable real credentials, GHCR
scope, or private repository access as explicit blockers rather than replacing
them with local mocks or documentation-only success.

This is the recommended option because it preserves the repository's no silent
fallback/no fake success policy while still making all possible progress.

### Option B: Mark scoped release ready and defer external evidence

Keep CI green and document that Full GA remains blocked. This is accurate for a
scoped release candidate but does not satisfy the user's objective to complete
all launch-impacting work.

### Option C: Loosen the external verifier

Relax `scripts/validate-v22-external-evidence.sh` so that repository tests or
templates can stand in for live OIDC, GHCR, image digest, and billing evidence.
This is rejected because it would create fake launch readiness.

## Chosen Design

Use Option A.

The work is split into three independent tracks with one integration checkpoint.

## Track 1: Live OIDC Evidence

Goal: produce a completed OIDC evidence package accepted by
`MMMAIL_OIDC_LIVE_EVIDENCE_FILE`.

The accepted run must use a real Keycloak or approved OIDC IdP. A local unit
test, mocked token response, or screenshot-only record is not evidence. If a real
Keycloak container can be driven end to end, the run must cover login start,
IdP login, callback success, MMMail session issuance, token refresh, logout, and
one callback failure path. The evidence must include `mmmail.oidc.callback`
success and error trace/log correlation.

## Track 2: Image Digest And Release Evidence

Goal: produce a completed image digest evidence package accepted by
`MMMAIL_IMAGE_DIGEST_EVIDENCE_FILE`.

The accepted run must be a tag-triggered `MMMail Images` workflow with event
`push` and conclusion `success`. The backend and frontend-admin immutable
digests must be recorded as concrete `sha256:` values. The GitHub Release for
the same tag must include both image names and both immutable digests. The tag
must point to the same public commit used by the OIDC and billing evidence.

Because `docs/release/version-branch-governance.md` requires explicit tag
authorization and the user has delegated required actions to the recommended
path, the release tag operation is allowed only after the exact commit has green
CI and release-gate evidence.

## Track 3: Private Billing Evidence

Goal: produce a completed private billing evidence package accepted by
`MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE`.

The accepted evidence must come from the independent private billing repository
and a real payment provider sandbox or live environment. It must show provider
adapter use, webhook delivery, customer portal boundary, invoice/refund
lifecycle, license signing with a private key outside the public repository, and
idempotent replay behavior. The public repository must not generate mock paid
state, `none` provider success, or license-signing fake evidence.

If the private billing repository or provider credentials are not accessible
from the current environment, this track is a real external blocker.

## Integration Checkpoint

After all three evidence files exist, run:

```bash
MMMAIL_OIDC_LIVE_EVIDENCE_FILE=<oidc-evidence.md> \
MMMAIL_IMAGE_DIGEST_EVIDENCE_FILE=<image-evidence.md> \
MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE=<billing-evidence.md> \
bash scripts/validate-v22-external-evidence.sh
```

Only a zero exit code proves Full GA readiness. A green `release-gate` without a
green external evidence verifier proves scoped release readiness only.

## Boundaries

- Do not add fallback success paths, fake billing paid state, mock license
  signing, or silent OIDC degradation.
- Do not mark `docs/v22-completion-audit.md`,
  `docs/v22-external-evidence-checklist.md`, or
  `docs/v22-open-source-commercial-spec.md` complete until the verifier accepts
  real evidence.
- Do not create or move a Full GA tag unless all evidence can bind to that same
  commit.
- Do not write secrets, provider credentials, tokens, private keys, or raw
  customer data into source files.

## Verification Strategy

Evidence commands:

- `gh run view 26567703945 --repo IMG-LTD/MMMail --json conclusion,headSha,jobs`
- `bash scripts/validate-v22-external-evidence.sh`
- Tag workflow verification through `gh run list --repo IMG-LTD/MMMail --workflow "MMMail Images" --event push --status success`
- GHCR package checks through `gh api orgs/IMG-LTD/packages/container/mmmail-backend/versions` and `gh api orgs/IMG-LTD/packages/container/mmmail-frontend-admin/versions`
- Private billing repository check through `gh repo view IMG-LTD/mmmail-billing-gateway --json name,owner,visibility,isPrivate,defaultBranchRef,url`

## Completion Rule

The goal is complete only when `scripts/validate-v22-external-evidence.sh`
passes with real completed evidence files and the repository documents are
updated to remove incomplete markers. If any real external dependency remains
unavailable, the work continues where possible and the blocker remains explicit.
