# v2.2 Frontend Convergence Decision

Date: 2026-05-17

## Decision

Decision: retire `frontend-v2` from the mainline and keep only the reintroduction guard.

The selected contracts have moved to root tests and `frontend-admin`. `frontend-admin` is the only product frontend. No new feature, bugfix, dependency bump, style change, or migration shim may recreate `frontend-v2`.

Selected legacy contracts have moved into `tests/v22-legacy-frontend-contract-migration.test.mjs` and the `frontend-admin` public share surface.

## Rationale

- `frontend-admin` already carries the product shell, v2.1.2 contracts, coverage, e2e, bundle, i18n, style discipline and deployment path.
- Selected auth, workspace, public share, settings and command-center contracts now have root or `frontend-admin` coverage.
- Historical route, public share, workspace and visual QA evidence remains available through Git history and archived docs, not as a live source tree.

## Rules

- Runtime, Compose, Helm, image publishing, install docs and release gate remain `frontend-admin` only.
- `frontend-v2` must not be recreated.
- `scripts/validate-legacy-frontend-v2-freeze.sh` blocks new or modified `frontend-v2` files as a reintroduction guard.
- The retired legacy migration signal must not be reintroduced.
- The retired CI legacy migration job must not be reintroduced.
- Historical plans, progress logs, v2.0/v2.1 specs, and old release notes may mention `frontend-v2`; those references are archival evidence only and must not be used as current product gates.

## Exit Criteria

- All selected legacy contracts have equivalents under `frontend-admin/tests` or root `tests`.
- The retired legacy migration signal is removed.
- CI no longer contains the retired legacy migration job.
- `frontend-v2` is deleted from the mainline.
