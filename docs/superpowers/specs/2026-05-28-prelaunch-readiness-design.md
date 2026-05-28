# 上线前就绪设计

Date: 2026-05-28
Status: Approved by delegated user authorization
Owner: Codex

## Context

The current local `main` is ahead of `origin/main` by three commits:

- `441101c6 docs(frontend-admin): specify UX baseline hardening`
- `e97f4eef docs(frontend-admin): plan UX baseline hardening`
- `639e655a fix(frontend-admin): harden UX baseline checks`

The local working tree is clean. Docker access is available. GitHub CLI is authenticated for repo access, but the current token does not include `read:packages`, so GHCR package visibility cannot be verified.

The current remote `origin/main` CI baseline is not green. Run `26435802635` for commit `cbdecfdb3e42565b71bc4c0231aa1d129582b2c2` failed in the `validate` job, with `release-gate` skipped. The current local HEAD is not visible on the remote and has no remote CI, tag, release, image digest evidence, or PR.

`bash scripts/validate-v22-external-evidence.sh` currently fails as designed while Full GA evidence is incomplete. The failure list includes missing live OIDC evidence, current-HEAD image digest evidence, private billing evidence, unpublished current implementation, GHCR package visibility permission, and private billing repository access.

## Success Definition

上线前工作完成 means the repository can truthfully claim one of these states:

1. **RC-ready scoped release candidate**: current commit is published remotely, local and remote required gates pass, release-gate passes, and all remaining Full GA blockers are explicitly tracked as external evidence blockers.
2. **Full GA-ready release**: all RC-ready criteria pass, plus live OIDC, OIDC trace, tag image digest, GHCR visibility, GitHub release note, and private billing evidence are complete and `scripts/validate-v22-external-evidence.sh` passes.

The default target for this work is Full GA-ready, but completion cannot be claimed by mocks, placeholders, skipped gates, silent fallbacks, or template evidence.

## Options Considered

### Option A: Evidence-first RC hardening, then Full GA evidence closure

First clear all repository-controlled blockers: publish the current commit, run full local gates, fix any real failures, push to remote, wait for remote CI and release-gate, then run the external evidence verifier and close only the evidence that is real. External evidence that requires credentials or systems remains visibly blocked until the required access exists.

This is the recommended option because it maximizes real progress without weakening the repository's no-fake-success policy.

### Option B: Publish current commit immediately, then react to CI

Push local commits first and rely on remote CI to expose failures. This is faster for remote visibility, but it risks publishing avoidable local gate failures and creates noisy CI history.

### Option C: Defer release until all external Full GA systems exist

Do not push or run release-candidate work until live OIDC, GHCR access, and private billing are all available. This is strict but stalls repository-controlled progress.

## Chosen Design

Use Option A.

The work is split into five checkpoints:

1. **Local gate checkpoint**
   Run the smallest high-signal checks first, then full `scripts/validate-local.sh`, then full `scripts/release-gate.sh`. Any failure is debugged at the root cause. No skip flags are allowed for release readiness.

2. **Remote publication checkpoint**
   Push the current `main` commits to `origin/main` only after local release-gate passes. Confirm GitHub can see the exact HEAD and that CI starts for that SHA.

3. **Remote CI checkpoint**
   Wait for `MMMail CI` on the pushed HEAD. Inspect failing jobs and logs, fix root causes locally, re-run matching local gates, commit, and push again until remote CI is green.

4. **Release artifact checkpoint**
   For RC/scoped release readiness, confirm image workflow contracts and release documentation remain accurate. For Full GA readiness, create a release tag only after green CI and only if real image digest evidence can be produced from the tag-triggered workflow and recorded in release notes.

5. **External evidence checkpoint**
   Run `scripts/validate-v22-external-evidence.sh` with real evidence files. Evidence must bind to the same Public MMMail commit and visible origin tag. Missing `read:packages`, live OIDC, or private billing access is treated as a real blocker, not as a code failure.

## Boundaries

- Do not introduce fallback success paths, fake payment success, mock license completion, placeholder OIDC evidence, or synthetic image digests.
- Do not mark BUS-01, OBS-01, DEP-02, GATE-01, private billing, or Full GA as done unless verifier evidence proves it.
- Do not use `--skip`, `--only`, `MMMAIL_SKIP_BACKEND`, or `MMMAIL_SKIP_E2E` for release readiness.
- Do not create tags or releases until the current commit has green required gates.
- Do not change secrets or request secret values in source files. If new credentials are needed, document the missing scope and continue with all work that does not require that credential.

## Verification Strategy

Required command evidence:

- `node --test tests/*.test.mjs`
- `bash scripts/validate-security.sh`
- `pnpm --dir frontend-admin typecheck`
- `mvn -f backend/pom.xml -pl mmmail-server -am -DskipTests compile`
- `sg docker -c 'bash scripts/validate-local.sh'`
- `sg docker -c 'bash scripts/release-gate.sh'`
- `bash scripts/validate-v22-external-evidence.sh` with completed real evidence files

Required remote evidence:

- Current HEAD visible on `origin/main` or `origin/release/*`
- `MMMail CI` green for the exact HEAD
- Release-gate job green for the exact HEAD
- Tag-triggered image workflow success for the exact release tag when producing image evidence
- GHCR backend and frontend package versions visible with `read:packages`
- Private billing repository accessible and evidence file completed

## Completion Rule

This effort is complete only when every repository-controlled gate is green and every Full GA external evidence item is either verified complete by the external verifier or explicitly remains a real external blocker with no fake replacement. If any blocker remains, the final state must say what is RC-ready and what still prevents Full GA.
