# Version, Branch, And Release Governance

This policy is the local rulebook for agents working in this repository. It is
binding together with `AGENTS.md`.

## Branch Names

Allowed human or agent-created branch patterns:

- `acceptance/<product>-v<major>.<minor>-<purpose>` for release acceptance work.
- `release/<major>.<minor>` for maintained release lines.
- `fix/<scope>-<short-purpose>` for narrow bug fixes.
- `chore/<scope>-<short-purpose>` for maintenance that does not change product behavior.

Legacy release lines preceding `v2.2.0-public` use the historical
grammar `release/v?<major>.<minor>(.<patch>)?` (for example
`release/v1.0`, `release/v1.1`, `release/v1.2`, `release/2.0.0`).
These branches are frozen: no new commits may land on them, but they
are not deleted and the state-aware governance contract test
(`tests/v22-version-branch-governance-contract.test.mjs`) keeps them
on an explicit `legacyBranchAllowlist`.

## Active Release Identity

The current active release line is `v2.3.0-rc.N` (post-`v2.2.0-public`
hardening theme). The next tag in this line will be `v2.3.0-rc.1` once
the user explicitly authorizes the tag operation per the rule below.
Full GA `v2.3.0` requires the external evidence verifier
(`scripts/validate-v22-external-evidence.sh`) to pass for the same
commit; until then only scoped RC releases are produced.

`main` is the integration branch. Agents must not create branches unless the
user explicitly asks for a branch or the current task cannot be completed
safely on the existing branch. Dependabot branches are owned by GitHub
automation and must not be deleted by agents unless the user names the exact
branch.

## Version Names

MMMail versions use SemVer with these release channels:

- `vX.Y.Z-rc.N`: release candidate produced before public release closure.
- `vX.Y.Z-public`: scoped public release when the public self-hosted surface is
  releasable but external full-GA evidence is still incomplete.
- `vX.Y.Z`: Full GA only after the external evidence verifier passes for the
  same public commit, release tag, image digests, OIDC evidence, and private
  billing evidence.

Agents must not create, move, or delete version tags unless the user explicitly
asks for that exact release operation.

## Change Budget Per Version

Every version can have only one primary objective. Related tests,
documentation, migrations, and release metadata are part of that objective.
Unrelated refactors, dependency churn, UI redesigns, and hidden compatibility
paths must be deferred.

Patch 版本不得新增用户可见功能。Patch versions must not add user-visible features. They are limited to
security fixes, production blockers, data-loss fixes, regression fixes, release
metadata correction, and documentation needed to operate the fix.

Minor 版本只能有一个 primary objective。Minor versions may add one primary product capability or one release-readiness
theme. Any visible new capability must include code, tests, documentation, and
validation entry points in the same version.

Major versions are reserved for breaking changes and require an explicit spec,
upgrade path, release notes, and migration instructions before implementation.

## Release Procedure

For every release candidate or public release:

1. Start from the current integration branch and record the branch purpose.
2. Keep the worktree clean before tagging.
3. Update release notes, version metadata, support boundaries, and evidence
   documents for the same commit being released.
4. Run the relevant local gates. Public release candidates require
   `bash scripts/validate-local.sh` and `bash scripts/release-gate.sh`.
5. Run `bash scripts/validate-v22-external-evidence.sh` for Full GA. Full GA requires the external evidence verifier to pass. A failing
   external evidence verifier means only a scoped public release may be
   described, never Full GA.
6. Push the branch and wait for remote CI evidence.
7. Create the tag only after local gates and remote CI match the release scope.
8. Confirm image workflows, immutable digests, and GitHub Release notes for the
   same tag when image publishing is part of the release.

## Remote Branch Cleanup

Agents may delete only branches that are merged into origin/main, are not
protected release lines, and are not automation-owned dependency branches. Use:

```bash
git branch -r --merged origin/main
git push origin --delete <branch>
```

Do not delete remote branches by wildcard. Do not delete `main`, `master`,
`release/*`, `archive/*`, or Dependabot branches unless the user names the
exact branch and accepts the deletion.
