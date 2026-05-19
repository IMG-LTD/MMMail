---
name: MMPay P5 Release Closure Spec
date: 2026-05-19
spec_version: mmpay-p5-v1.1-post-debate
status: ready / passed-multi-agent-debate
target_repository: git@github.com:IMG-LTD/MMPay.git
target_audience: maintainer / contributor / external auditor / IMG-LTD vendor / MMMail repo
parent_prd: docs/superpowers/specs/2026-05-18-mmpay-product-design.md (v1.1)
parent_spec_p1: docs/superpowers/specs/2026-05-18-mmpay-p1-foundation-spec.md (v1.1)
parent_spec_p2: docs/superpowers/specs/2026-05-19-mmpay-p2-merchant-channel-spec.md (v1.1)
parent_spec_p3: docs/superpowers/specs/2026-05-19-mmpay-p3-payment-lifecycle-spec.md (v1.1)
parent_spec_p4: docs/superpowers/specs/2026-05-19-mmpay-p4-license-relay-integrations-spec.md (v1.1)
based_on:
  - docs/v22-ga-closure-spec.md (precedent for GA closure semantics)
  - docs/v22-external-evidence-checklist.md (precedent for "completed-external-evidence")
  - docs/release/image-digest-evidence-template.md
  - docs/release/v2.0.0-release-notes.md (release-note shape precedent)
  - docs/mmpay-open-source-spec.md (governance §11)
phase: P5 (release closure → MMPay v1.0.0 GA)
release_target: MMPay v1.0.0-rc.1 → v1.0.0-rc.N → v1.0.0 GA
depends_on: P1 v0.3.0 + P2 v0.4.0 + P3 v0.5.0 + P4 v0.6.0
external_dependency: IMG-LTD vendor demo signed license + Huifu sandbox merchant + vendor PGP signing key
debate_resolution_log: §15
---

# MMPay P5 — Release Closure Spec (v1.0.0 GA, v1.1)

## 0. Goal

Close MMPay to v1.0.0 GA with full external evidence. P5 ships:

- **rc cadence governance**: `v1.0.0-rc.N` tag policy with **fresh-rc
  per change** semantics (no force-tag, no re-tag of an existing rc
  tag); change-class table; rc → GA promotion flow.
- **Image-digest evidence template + verifier** with cosign / SLSA
  provenance signature verification (not just registry HEAD probe),
  TLS-pinned registry client, and registry-side tag-immutability
  query.
- **Backup-restore drill** with Ed25519-signed drill evidence.
- **Audit-chain segment-restart attestation**: a P2-deferred runtime
  feature whose code lands in P5 (acknowledged as the only domain
  code change in P5; bound to one module touch).
- **Bootstrap-compromise rotation runbook** (split MMPay-actionable
  vs vendor-actionable triggers).
- **Degraded-startup runbook**.
- **Consolidated `docs/ops/runbook.md`**.
- **MMMail-side verifier flip contract** (with a pinned MMMail-repo
  companion stub committed at the same time).
- **Post-v1.0.0 deprecation policy** (with a "sole-adapter never
  deprecates" precondition).
- **External evidence collection** for v1.0.0 GA.

P5 ships **one new piece of runtime code**: the `audit_chain_verify`
JVM endpoint extension that conditionally accepts properly-attested
segment breaks (P2-deferred, lands here). All other P5 deliverables
are documents, scripts, and governance gates.

## 1. Scope

### 1.1 In Scope (P5)

1. **rc cadence governance** (`docs/release/rc-cadence.md`):
   - Tag policy: `v1.0.0-rc.N` tagged from `main` HEAD only;
     CODEOWNERS gate on `refs/tags/v1.0.0-rc.*`. **Fresh-rc per
     change**: any change after rc-N (including evidence-file
     metadata, vendor PGP rotation, runbook prose) bumps to rc-(N+1)
     on a new commit. No `git tag --force` is ever permitted on any
     `v1.*` tag, including rc tags. The rc-(N+1) commit may be a
     no-op chore commit (`docs/release/rc-N-evidence-refresh`) when
     only the evidence file changes.
   - rc-(N+1) change-class table: `defect-bound-to-MUSTFIX` /
     `evidence-pipeline` / `runbook-prose` / `vendor-contract-prose`
     / `cve-only-dep-bump` / `evidence-refresh-no-op`. **No new
     feature, no schema migration, no governance scope change.**
   - rc → GA: promotion requires rc-N image-digest evidence + e2e
     evidence + backup-restore drill evidence + vendor PGP-signed
     `BINDING_OK` artifact.
   - GA tag is `v1.0.0`. Force-tag, tag-delete, tag-rewrite are
     forbidden across all `v1.*` tags. Enforcement is split:
     **GitHub Repository Ruleset** on `refs/tags/v1.*` for the
     canonical repo (configured during P5 with a checked-in
     `governance/github-rulesets/v1-tags.json`); `receive.denyDeletes
     = true / receive.denyNonFastForwards = true` documented in the
     install runbook for self-hosted mirrors. `TagImmutabilityTest`
     queries the GitHub Rulesets API (`gh api repos/.../rulesets`)
     and asserts the v1-tags ruleset is enabled with the expected
     bypass actor list (empty).
   - **v0.x defect handling** (debate D1): if v0.6.x ships with a
     defect after the P4 tag and before v1.0.0-rc.1, the path is
     `v0.6.0 → v0.6.x.dot release → v1.0.0-rc.1` with the fix
     present in both. v0.x dot releases are permitted; the
     no-skipping rule applies only to the GA stream
     (`v0.x → v1.0.0-rc → v1.0.0`).
2. **Image-digest evidence template + verifier**:
   - Template `docs/release/image-digest-evidence-template.md`:
     YAML frontmatter with `tag`, `commit_sha`, `workflow_run_url`,
     `registry_host`, image digests for `mmpay-app`,
     `mmpay-frontend-admin`, `mmpay-app-debug-symbols`, optional
     `mmpay-webhook-out-legacy-mmmail`, `compose_digest`,
     `build_attestation: {type: cosign | slsa-provenance, hash}`,
     `signing_key_fingerprint`, `signed_by`, `builder_identity`.
   - Verifier `scripts/governance/verify-image-digest-evidence.sh`:
     - Strict YAML frontmatter parse; reject extra keys.
     - Every digest matches `^sha256:[0-9a-f]{64}$`.
     - `commit_sha` matches workflow run head SHA via
       `gh run view --json headSha`.
     - **Manifest signature verification**: pull cosign / SLSA
       attestation against pinned signing keys in
       `governance/cosign-keys.yaml`; HEAD probe is a fallback for
       offline mode only.
     - **Registry tag-immutability query**: where the registry
       supports it (Harbor `/api/v2.0/projects/{id}/configurations`,
       ECR `image-tag-mutability`, Quay `tag_expiration_s`), assert
       `MUTABLE` is OFF. Registries without the API surface (e.g.,
       generic OCI-spec-only) require the install runbook to pin
       immutability via repository configuration; verifier emits a
       warning recorded in evidence file's `registry_immutability_proof`
       field.
     - **TLS-pinned client**: registry hostname's TLS leaf SPKI
       fingerprint pinned in `governance/registry-tls-pins.yaml`;
       verifier rejects on mismatch. Pin rotation requires CODEOWNERS
       review.
     - Reject mock/dummy/fake/test/replace-with/TBD/TODO/FIXME/XXX,
       full-width ASCII, BOM, lines >200 chars, RFC1918 / loopback
       IPs in `registry_host`.
   - `compose_digest` justification: captures the deploy-time wiring
     (ports, env-passthrough, volume mounts) not encoded in image
     digests; rejecting an evidence file whose compose digest does
     not match the committed `deploy/docker-compose.yml` at the
     tagged SHA prevents "works on my docker-compose" regressions.
3. **Backup-restore drill** (`docs/ops/backup-restore-drill.md`):
   - Backed up: Postgres `pg_basebackup` + WAL archive (S3 OR
     filesystem-based archive — operator's choice; install runbook
     documents both); audit HMAC key + restore attestation key (each
     via vendor envelope encryption; ≥2 sealed copies geographically
     separated); vendor mTLS CA bundle; evidence-signing key
     (`MMPAY_EVIDENCE_SIGNING_KEY`, P4 §7 — NOT a "seed"; the P5
     v1.0 draft mistakenly named it `MMPAY_EVIDENCE_SNAPSHOT_SEED`,
     corrected here to align with P4 §7 canonical name).
   - Drill procedure runs in clean env: restore Postgres, re-import
     audit key, restore CA bundle, **call `/api/admin/audit/verify`
     via the JVM REST endpoint** (P1 §3.3 — there is no SQL
     `audit_chain_verify` function; P5 v1.0 draft accidentally
     reverted that decision and is corrected here). Drill helper CLI
     `scripts/governance/audit-chain-verify-cli.sh` wraps the REST
     call.
   - Drill RTO: **8 hours** (revised from v1.0 draft's 4 hours after
     debate; chain verify on a v1.0.0 GA-sized DB is the dominant
     cost).
   - Drill evidence file: Ed25519-signed by
     `MMPAY_EVIDENCE_SIGNING_KEY` from the restore environment plus
     PGP counter-signature by an operator key registered in
     `governance/operator-keys.yaml`. `DrillEvidenceSignatureRequiredTest`
     enforces both signatures.
   - **Stale-drill rule**: a drill older than 90 days at the
     candidate v1.0.0-rc.N commit date does not satisfy GA
     promotion. The MMPay backup-restore-drill runbook surfaces
     this so operators do not assume a v0.6.0-era drill counts six
     months later.
4. **Audit-chain segment-restart attestation** (P2-deferred runtime
   feature, lands here as the **single domain-code change** in P5):
   - **Module touch**: `mmpay-audit-verifier/` (new module under
     `backend/`) hosts the verifier extension. The existing audit
     writer (P1 §3) is unchanged except for an extension-point
     consumer for `system.restore.complete` rows.
   - **Env contract** (single canonical name):
     `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY` is the only restore
     attestation key env name. References to
     `MMPAY_AUDIT_RESTORE_KEY` in the v1.0 draft are wrong and
     corrected throughout.
   - **Boot mode**: `MMPAY_RESTORE_MODE=true` is required to write
     a `system.restore.complete` row. Boot-time invariants:
     - if `MMPAY_RESTORE_MODE != true` AND
       `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY` is present, JVM exits
       78 with `restore-key-leaked-into-steady-state` log line and
       a startup audit row attempt is rejected;
     - if `MMPAY_RESTORE_MODE = true` AND
       `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY` is absent, JVM exits
       78 with `restore-mode-misconfig`.
   - **Attestation HMAC input** binds: `prev_segment_terminal_row_hmac`
     ‖ `backup_file_sha256` ‖ `snapshot_timestamp` ‖
     `restore_nonce` (`restore_nonce` is a fresh 32-byte value
     committed under `governance/restore-nonces/<UUID>.txt` BEFORE
     the restore boot; consumed once; the verifier rejects
     attestation rows whose `restore_nonce` is absent from
     `governance/restore-nonces/` or already consumed by an earlier
     accepted row).
   - **`prev_row_hmac` semantics at segment break**: the
     `system.restore.complete` row carries `prev_row_hmac =
     prev_segment_terminal_row_hmac`. The next legitimate audit row
     after `system.restore.complete` carries `prev_row_hmac =
     row_hmac(system.restore.complete row)` computed under the NEW
     audit HMAC key. The verifier therefore tracks
     `(segment_id, key_fingerprint)` and replays each segment under
     its own key. `audit_chain_verify` returns
     `{ok, last_id_per_segment, segment_count, segment_breaks}`.
   - **Operator-key signature requirement**: the
     `system.restore.complete` row's attestation must additionally
     carry an operator PGP detached signature over the same input
     (`attestation_pgp_sig`); the verifier validates against
     `governance/operator-keys.yaml`. This means a runtime-shell
     attacker with both env keys still cannot forge an accepted
     segment break without the offline operator key.
   - **Restore attestation key loss recovery**: 2-of-3 Shamir-split
     across operator escrow shards (`governance/shamir-policy.md`).
     Loss of >1 shard triggers a key-rotation procedure documented
     in §6; the rotation procedure itself emits its own
     `system.attestation_key_rotated` row attested under the OLD
     key plus operator PGP, then a fresh segment under the NEW key.
   - **Tests**: `RestoreReseatForgeryTest` (no attestation rejected),
     `AttestedSegmentBreakOutsideRestoreBootRejectedTest` (env keys
     present in steady-state rejected at boot),
     `RestoreNonceReplayRejectedTest` (already-consumed nonce
     rejected), `AttestationPgpSignatureRequiredTest`.
5. **Bootstrap-compromise rotation runbook** (`docs/ops/bootstrap-compromise-rotation.md`):
   - Triggers split into **MMPay-actionable** vs **vendor-coordinate**:
     - MMPay-actionable: leaked
       `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH`, leaked
       `MMPAY_AUDIT_HMAC_KEY`, leaked
       `MMPAY_EVIDENCE_SIGNING_KEY`, leaked
       `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY`, suspected `audit_event`
       chain forgery, suspected `mmpay_app_role` privilege escalation.
     - Vendor-coordinate (MMPay cannot rotate alone; runbook
       describes containment + handoff): leaked vendor mTLS leaf
       cert (vendor revokes; MMPay updates revocation feed and
       rejects until vendor rotation completes), leaked vendor mTLS
       CA private key (vendor full PKI re-issuance; MMPay refuses
       relay until new CA bundle imported), leaked vendor PGP
       signing key (vendor distributes new fingerprint; MMPay
       updates `governance/vendor-keys.yaml` under CODEOWNERS).
   - Each trigger has explicit step list with observable success
     criteria.
   - Communications template + stakeholder list.
6. **Degraded-startup runbook** (`docs/ops/degraded-startup.md`):
   - When `MMPAY_FAIL_OPEN_DEGRADED_UI=true`, JVM starts with
     `kms://` references unresolved.
   - DO NOT list: refunds, bulk re-dispatch,
     `/api/admin/evidence/snapshot`, `/api/license-relay/v1/forward`
     (relay connector refuses to bind in degraded mode — fail
     closed for vendor traffic).
   - `/api/admin/audit/verify` IS allowed in degraded mode (forensic
     reads must remain available; verify endpoint is read-only and
     does not depend on unresolved credentials).
   - Audit row `system.degraded_mode_entered` /
     `system.degraded_mode_exited` (the latter requires admin
     action via `POST /api/admin/system/clear-degraded`).
7. **Consolidated `docs/ops/runbook.md`**: index document linking to
   per-topic runbooks (install, upgrade, backup, restore, key
   rotation, mTLS rotation, audit-chain verify, evidence
   generation, deprecation, support boundary). Index style mirrors
   `docs/v22-completion-audit.md` table.
8. **MMMail-side verifier flip contract**:
   - **MMPay side**: file lives at
     `docs/integrations/upstream-evidence-flip-contract.md` (renamed
     from `mmmail-verifier-flip-contract.md` to keep the literal
     `mmmail` out of source paths; the upstream consumer is named
     in operator-managed config rather than committed source).
   - **MMMail side**: a companion stub
     `docs/integrations/mmpay-evidence-flip-contract.md` is
     committed in MMMail at the same time as MMPay v1.0.0 GA, with
     the same canonicalized contract content and the MMPay v1.0.0
     GA commit SHA pinned. Either file diverging from the other
     fails the cross-repo contract test.
   - Contract specifies the **observable assertions**, not the
     implementation language: four file-presence + frontmatter-status
     + content-pattern checks. The MMMail PR can implement them in
     bash, TypeScript, or Go without breaking the contract.
   - Cross-repo read mechanism: MMMail's CI job runs
     `gh api repos/IMG-LTD/MMPay/contents/docs/release/v1.0.0-image-digest-evidence.md?ref=<MMPay v1.0.0 GA SHA>`
     to fetch evidence content; the SHA is pinned in MMMail's
     `governance/mmpay-binding.yaml`. The fetched content is
     re-validated by the MMMail verifier (does not blindly trust the
     fetch).
   - **Timing**: MMMail companion stub commits **before** MMPay
     v1.0.0 GA (frozen contract shape). The MMMail verifier-flip PR
     that activates the assertions lands **after** MMPay v1.0.0 GA
     is tagged. MMMail's v2.2.x maintenance branch does NOT receive
     the flip; only v2.3+ requires the MMPay binding. Deadline: the
     MMMail flip PR must land within 30 days of MMPay v1.0.0 GA;
     missing the deadline opens an MMMail-side tracking issue and
     freezes MMMail v2.3 release planning until resolved.
9. **Post-v1.0.0 deprecation policy** (`docs/governance/deprecation-policy.md`):
   - License-relay protocol versioning: `/v1/forward` URL is stable
     across the v1.x line; v2.x may introduce `/v2/forward` with
     parallel endpoint and parallel audit shape during overlap.
     "Forever-immutable" was an over-promise in the v1.0 draft and
     is corrected to "stable across v1.x; deprecated only when v2.x
     ships with parallel endpoint and ≥1-year overlap window."
   - Audit-chain key rotation: forbidden in steady-state. Segment
     restart with attestation (§4) is the only mechanism, reserved
     for incident response.
   - **Schema deprecation cycle**: a column is `DEPRECATED` for
     **at least one minor release** before being dropped. v1.x is
     patch-only; the first eligible minor release for drops is
     v1.1.0. Schema changes flagged in v1.0.0 cannot drop until
     v1.2.0 at the earliest (one minor cycle of overlap). v1.x
     patch-only rule excludes deprecation-driven drops; new minors
     re-open feature scope.
   - **Sole-adapter never deprecates**: "no provider adapter may
     enter deprecation while it is the sole live adapter; deprecation
     notice requires ≥1 alternate adapter at GA-equivalent maturity
     already merged." Huifu cannot enter deprecation in v1.x.
10. **External evidence collection** for v1.0.0 GA:
    - `docs/release/v1.0.0-image-digest-evidence.md`
    - `docs/release/v1.0.0-e2e-evidence.md` —
      **`Provider environment: sandbox-with-real-money` accepted**
      (debate D2 — bar lowered from "live" to align with
      `mmpay-open-source-spec.md` §11.4); operator may opt for
      `live` if real Huifu live merchant is onboarded by GA, but
      `sandbox-with-real-money` is the documented minimum bar. The
      validator rejects `none / mock / fake / sandbox-without-real-money`.
    - `docs/release/backup-restore-drill-evidence.md` (Ed25519 +
      PGP signed)
    - `docs/release/vendor-binding/v1.0.0-BINDING_OK.asc` (vendor
      PGP-signed; content schema below)
    - `docs/release/v1.0.0-release-notes.md`
11. **Vendor PGP `BINDING_OK` content schema**:
    - Canonical content (deterministic JSON, sorted keys):
      `{tag, commit_sha, image_digest_evidence_sha256,
      e2e_evidence_sha256, drill_evidence_sha256,
      vendor_key_fingerprint, signed_at}`. Detached PGP signature
      over the canonical bytes. Verifier re-computes the canonical
      bytes from on-disk evidence files and asserts the signature
      validates over the recomputed bytes.
    - **Vendor key validation**: signing key MUST NOT be expired at
      `signed_at`; signing key MUST NOT be revoked per vendor's
      revocation feed (URL pinned in `governance/vendor-keys.yaml`);
      sub-keys are accepted only with a cross-signature from the
      primary key registered in the YAML.
    - **Vendor SLA**: `governance/vendor-keys.yaml` carries
      `signing_sla_business_days: <N>` (vendor commits to sign
      within N business days of evidence handoff). If vendor misses
      the SLA, a documented escalation path engages; absent vendor
      cooperation, MMPay v1.0.0 cannot be tagged. This is recorded
      in §13 risk register row "Vendor PGP refuses or delays
      indefinitely → GA tag blocked indefinitely; no internal-only
      bypass exists."

### 1.2 Out of Scope (P5)

- New feature work beyond the closure surface and the §4
  audit-chain segment-restart attestation extension.
- New schema migrations.
- New problem-URN types beyond
  `urn:mmpay:problem:degraded-mode-blocked` (already named in §6)
  and `urn:mmpay:problem:restore-mode-blocked` (vendor relay during
  degraded boot).
- HA replication / multi-instance scheduling.
- Per-tenant relay routing.
- Hardware-backed mTLS via PKCS#11 (deferred to v1.x).
- Provider adapters beyond Huifu.

## 2. Architecture

P5 surface is **documents + scripts + governance gates + one
domain-code module touch (audit-chain segment-restart verifier)**.
No new REST endpoints. The single new endpoint behavior is the
existing `/api/admin/audit/verify` returning per-segment results.
The single new POST endpoint is
`/api/admin/system/clear-degraded` (admin-only) which clears
degraded mode after manual rebind.

```
+-----------------------------------------------------------------+
|                    MMPay v1.0.0 surface                          |
|                                                                  |
|  P1: pig-trim + RBAC + audit-chain + env:// resolver + setup     |
|  P2: merchant + channel + credential binding                     |
|  P3: payment lifecycle + webhooks + reconciliation               |
|  P4: license relay + integrations + e2e renderer                 |
|  P5: rc cadence + image-digest + drill + runbook + verifier flip |
|      + audit-chain segment-restart attestation (P2-deferred)     |
|                                                                  |
|  Frozen at v1.0.0; v1.x is patch-only; v1.1+ is minor-feature.   |
+-----------------------------------------------------------------+
```

## 3. RC Cadence Mechanics

### 3.1 Tag policy

- `v1.0.0-rc.1` = first GA candidate. Tag created from `main` HEAD
  only.
- rc-(N+1) ALWAYS = new tag name on a new commit; never a re-tag of
  rc-N. Allowed change classes:
  `defect-bound-to-MUSTFIX | evidence-pipeline | runbook-prose |
   vendor-contract-prose | cve-only-dep-bump | evidence-refresh-no-op`.
- `evidence-refresh-no-op` is a chore commit that updates only
  `docs/release/*-evidence.md` files; the rc gate validates this by
  diff and rejects any non-evidence file change in such a commit.
- Forbidden between rc-N and v1.0.0: new features, schema
  migrations, governance scope changes, dep upgrades except CVE
  fixes (logged in §15 with CVE id + scanner output).
- The rc gate `scripts/release-gate.sh --rc` enforces change-class
  by diffing against the previous rc tag.

### 3.2 rc → GA promotion

GA tag `v1.0.0` created only when ALL of the following exist on
the rc-N commit:

1. `docs/release/v1.0.0-image-digest-evidence.md` with
   `Evidence status: completed-external-evidence`,
   `Tag: v1.0.0-rc.N`, cosign / SLSA verified.
2. `docs/release/v1.0.0-e2e-evidence.md` with
   `Provider environment ∈ {sandbox-with-real-money, live}`,
   within last 14 days; renderer + validator strict-mode pass.
3. `docs/release/backup-restore-drill-evidence.md` Ed25519 +
   operator PGP signed; drill date within 90 days; chain verify
   `ok=true` per segment.
4. `docs/release/vendor-binding/v1.0.0-BINDING_OK.asc` with
   canonical content (§1.1.11); vendor PGP signature valid; vendor
   key not expired, not revoked.
5. `docs/release/v1.0.0-release-notes.md` linking to all above.

Promotion gate `scripts/release-gate.sh --ga` asserts each.

### 3.3 GA tag immutability

- `v1.0.0` is a production tag; force-push, delete, or rewrite
  forbidden.
- GitHub enforcement: `governance/github-rulesets/v1-tags.json`
  imported via `gh api repos/.../rulesets`; bypass actor list
  empty. `TagImmutabilityTest` queries the live ruleset and
  asserts.
- Self-hosted enforcement: `receive.denyDeletes=true
  receive.denyNonFastForwards=true` documented in install runbook.
- Registry tag immutability verified by
  `verify-image-digest-evidence.sh` querying the registry's
  immutability API where supported (Harbor, ECR, Quay) and
  recording proof in evidence frontmatter.

## 4. Audit-Chain Segment-Restart Verifier (Domain-Code Change)

This is the **only domain code added in P5**. The single module
touched is the new `mmpay-audit-verifier/` module. The audit writer
in P1 §3 is unchanged.

The verifier endpoint `/api/admin/audit/verify` returns:

```json
{
  "ok": true,
  "segment_count": 2,
  "segments": [
    {"segment_id": 0, "first_id": 1, "last_id": 124501,
     "key_fingerprint": "a1b2c3d4", "ok": true},
    {"segment_id": 1, "first_id": 124502, "last_id": 248995,
     "key_fingerprint": "e5f6g7h8", "ok": true,
     "restore_complete_row_id": 124502,
     "restore_nonce": "...", "attestation_pgp_sig_valid": true}
  ],
  "segment_breaks": [{"at_row_id": 124502, "validated": true}]
}
```

Verifier accepts a `prev_row_hmac` discontinuity ONLY when:
- the discontinuity is on a `system.restore.complete` row;
- the row's `details_json` carries
  `(prev_segment_terminal_row_hmac, backup_file_sha256,
  snapshot_timestamp, restore_nonce, attestation_hmac,
  attestation_pgp_sig)`;
- `attestation_hmac = HMAC(restore_attestation_key,
  prev_segment_terminal_row_hmac ‖ backup_file_sha256 ‖
  snapshot_timestamp ‖ restore_nonce)`;
- `restore_nonce` is present on disk under
  `governance/restore-nonces/` AND has not been consumed by an
  earlier accepted segment break;
- `attestation_pgp_sig` is a valid detached signature by an
  operator key registered in `governance/operator-keys.yaml`,
  over the same input.

If any check fails, the verifier returns `ok=false` with the
failing segment id and the failing assertion code.

## 5. Backup-Restore Drill (Procedure)

### 5.1 Step list

1. Operator acquires latest `pg_basebackup` + WAL archive.
2. Operator restores into clean PG 15 instance.
3. Operator imports audit HMAC key + restore attestation key from
   sealed escrow; both keys present in env.
4. Operator commits a fresh `restore_nonce` to
   `governance/restore-nonces/<UUID>.txt` on the rc-N branch.
5. Boot JVM with `MMPAY_RESTORE_MODE=true` and both keys; JVM
   writes `system.restore.complete` row.
6. Operator unsets `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY`; restarts
   JVM; boot succeeds (steady-state invariant green).
7. Run `bash scripts/governance/audit-chain-verify-cli.sh
   --from 1 --to last_id`; asserts `ok=true` per segment.
8. Run synthetic e2e against restored stack via
   `scripts/render-e2e-evidence.sh`.
9. Render drill evidence, sign Ed25519 + operator PGP.

### 5.2 RTO

8 hours from snapshot ingest (step 1 complete) to drill evidence
emit. Audit chain verify is the dominant cost on a v1.0.0 GA-sized
DB.

### 5.3 Stale-drill rule

A drill older than 90 days at the candidate v1.0.0-rc.N commit
date does NOT satisfy GA promotion. Backup-restore-drill runbook
surfaces this prominently.

## 6. Bootstrap-Compromise Rotation Runbook

### 6.1 Triggers (split)

| Trigger | Class | Action |
| --- | --- | --- |
| Leaked `MMPAY_BOOTSTRAP_ADMIN_PASSWORD_HASH` | MMPay-actionable | Re-bootstrap; rotate hash; emit `iam.bootstrap.rotated`. |
| Leaked `MMPAY_AUDIT_HMAC_KEY` | MMPay-actionable | Restore drill; segment restart with attestation. |
| Leaked `MMPAY_EVIDENCE_SIGNING_KEY` | MMPay-actionable | Mint new key; re-sign last 90d evidence; rotate `governance/cosign-keys.yaml`. |
| Leaked `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY` | MMPay-actionable | Mint new attestation key; emit `system.attestation_key_rotated` row attested under OLD key + operator PGP; reseal escrow. |
| Suspected `audit_event` chain forgery | MMPay-actionable | Run verify; if fail, snapshot + segment restart. |
| Suspected `mmpay_app_role` privilege escalation | MMPay-actionable | Revoke role; rotate DB credentials; segment restart. |
| Leaked vendor mTLS leaf cert | Vendor-coordinate | Reject relay until vendor revokes + rotates; update revocation feed. |
| Leaked vendor mTLS CA private key | Vendor-coordinate | Refuse relay until new CA bundle imported. |
| Leaked vendor PGP signing key | Vendor-coordinate | Update `governance/vendor-keys.yaml` under CODEOWNERS; invalidate all `BINDING_OK` artifacts signed by the leaked key. |

### 6.2 Per-trigger step lists

(Authored in `docs/ops/bootstrap-compromise-rotation.md`. Each step
has explicit observable success criterion: metric, log line, or
audit row.)

## 7. Degraded-Startup Runbook

(Authored in `docs/ops/degraded-startup.md`.)

DO NOT in degraded mode:
- refunds, bulk re-dispatch, evidence snapshot, license-relay
  forward (relay connector refuses to bind).

ALLOWED in degraded mode:
- `/api/admin/audit/verify` (read-only forensic).
- `/credentials` admin UI for rebind.
- `POST /api/admin/system/clear-degraded` (admin-only) after
  rebind complete; emits `system.degraded_mode_exited` audit row.

## 8. Consolidated `docs/ops/runbook.md`

Index document linking to: install, upgrade, backup, restore, key
rotation, mTLS rotation, audit-chain verify, evidence generation,
deprecation, support boundary. Style mirrors
`docs/v22-completion-audit.md` table.

## 9. MMMail-Side Verifier Flip Contract

### 9.1 Files

- MMPay: `docs/integrations/upstream-evidence-flip-contract.md`
  (renamed from `mmmail-verifier-flip-contract.md` for brand
  scope).
- MMMail: `docs/integrations/mmpay-evidence-flip-contract.md`
  (committed before MMPay v1.0.0 GA tag exists, with the same
  canonicalized contract content + MMPay-v1.0.0-GA-SHA pin).

### 9.2 Observable assertions

The contract is implementation-language-agnostic. MMMail's verifier
asserts:

1. `MMPay/docs/release/v1.0.0-image-digest-evidence.md` exists at
   pinned SHA with `Evidence status: completed-external-evidence`
   AND `Tag: v1.0.0`.
2. `MMPay/docs/release/v1.0.0-e2e-evidence.md` exists at pinned
   SHA with `Provider environment ∈ {sandbox-with-real-money, live}`.
3. `MMPay/docs/release/backup-restore-drill-evidence.md` exists at
   pinned SHA with `Drill date` within 90 days of `Tag` date.
4. `MMPay/docs/release/vendor-binding/v1.0.0-BINDING_OK.asc`
   exists at pinned SHA with valid PGP signature against vendor
   key fingerprint pinned in MMMail's
   `governance/mmpay-binding.yaml`.

### 9.3 Cross-repo read mechanism

MMMail CI fetches MMPay file content via `gh api
repos/IMG-LTD/MMPay/contents/<path>?ref=<MMPay v1.0.0 GA SHA>`.
Fetched content is re-validated by the MMMail verifier (no
trust-on-fetch). The pinned SHA lives in MMMail
`governance/mmpay-binding.yaml` and is updated only via a
CODEOWNERS-gated PR.

### 9.4 Timing

- MMMail companion stub commits BEFORE MMPay v1.0.0 GA (frozen
  contract shape).
- MMMail verifier-flip PR (activates assertions) lands AFTER
  MMPay v1.0.0 GA tag exists.
- Deadline: within 30 days of MMPay v1.0.0 GA. Missing the deadline
  opens MMMail tracking issue; MMMail v2.3 release planning
  freezes until resolved.
- MMMail v2.2.x maintenance branch does NOT receive the flip.

## 10. Tests (P5-only additions)

| Test | Type | Coverage |
| --- | --- | --- |
| `RcCadenceChangeClassTest` | bash | rc-(N+1) commit diff fits an allowed class |
| `RcCadenceFastForwardTest` | bash | rc-(N+1) reachable from rc-N (no force) |
| `TagImmutabilityTest` | bash | GitHub Rulesets API returns enabled v1-tags ruleset, empty bypass actors |
| `ImageDigestEvidenceVerifierTest` | bash | template + verifier round-trip; cosign/SLSA verify; TLS pin enforced; registry immutability queried |
| `BackupRestoreDrillEvidenceTest` | bash + JVM | drill RTO ≤ 8h on fixture DB; Ed25519 + PGP signatures both required |
| `RestoreReseatForgeryTest` | JVM | runtime-role insertion of `system.restore.complete` without attestation rejected |
| `AttestedSegmentBreakOutsideRestoreBootRejectedTest` | JVM | env keys present in steady-state → boot exits 78 |
| `RestoreNonceReplayRejectedTest` | JVM | already-consumed nonce → verifier rejects |
| `AttestationPgpSignatureRequiredTest` | JVM | attestation HMAC valid but PGP sig missing → rejected |
| `AuditChainVerifyAcceptsAttestedSegmentTest` | JVM | full positive path: properly attested segment break passes verify |
| `RestoreKeyMustBeAbsentInSteadyStateTest` | JVM | steady-state boot with `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY` set → exit 78 |
| `DegradedModeBlocksWriteTest` | JVM | refund / bulk re-dispatch / evidence snapshot / relay forward all rejected in degraded mode |
| `DegradedModeAllowsAuditVerifyReadTest` | JVM | `/api/admin/audit/verify` allowed in degraded mode |
| `VendorPgpRequiredForGaTest` | bash | unsigned `BINDING_OK` rejected by `release-gate.sh --ga` |
| `VendorKeyExpiredOrRevokedRejectedTest` | bash | expired or revoked vendor key → rejected |
| `VendorBindingCanonicalContentTest` | bash | binding content schema enforced; signature recomputed over canonical bytes |
| `VendorKeysYamlSchemaTest` | bash | schema, expiry, rotation overlap policy enforced |
| `MmmailFlipContractStubExistsTest` | bash | MMMail companion stub committed at GA-pin SHA |
| `MmmailFlipDeadlineWatchTest` | scheduled | open issue + freeze if PR missing 30 days post-GA |
| `RegistryTlsPinTest` | bash | registry HTTPS leaf SPKI fingerprint matches pin |
| `SoleAdapterDeprecationBlockedTest` | bash | deprecation policy refuses to deprecate Huifu while sole adapter |

Total new tests: ~21 (revised from v1.0 draft's 12 after debate
expanded coverage). Runtime budget: ≤ 8 min in CI (revised from
v1.0 draft's 3 min) with shared Spring test context for JVM tests.

## 11. Acceptance Criteria

For v1.0.0 GA:

- All P1–P4 acceptance criteria green at the rc-N commit.
- §10 tests green.
- All evidence files (§1.1.10) present with valid signatures.
- Vendor PGP `BINDING_OK` valid; vendor key not expired, not revoked.
- `release-gate.sh --rc` and `--ga` both green.
- MMMail companion stub committed BEFORE GA tag.
- `governance/vendor-keys.yaml`, `governance/operator-keys.yaml`,
  `governance/cosign-keys.yaml`, `governance/registry-tls-pins.yaml`,
  `governance/restore-nonces/`, `governance/shamir-policy.md`,
  `governance/github-rulesets/v1-tags.json` all present.
- `docs/ops/runbook.md` index complete with all per-topic runbooks
  authored.

## 12. Failure Modes (Operator-Facing)

| Mode | Surface | Behavior |
| --- | --- | --- |
| `MMPAY_RESTORE_MODE=true` set in normal boot | startup | exit 78; `restore-mode-misconfig` |
| `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY` set in steady-state | startup | exit 78; `restore-key-leaked-into-steady-state` |
| Tag force-push attempted on `v1.*` | git server (GitHub Ruleset or self-hosted hook) | rejected |
| Vendor PGP signature absent on `BINDING_OK` | release-gate.sh --ga | rejected |
| Vendor PGP signature stale (>30 days before tag) | release-gate.sh --ga | rejected |
| Vendor PGP key expired or revoked | release-gate.sh --ga | rejected |
| `MMPAY_FAIL_OPEN_DEGRADED_UI=true` AND request to relay/refund/bulk/snapshot | route handler | 503 `urn:mmpay:problem:degraded-mode-blocked` |
| Segment break without attestation | audit verify | `ok=false`; `assertion=attestation_required` |
| Segment break with consumed nonce | audit verify | `ok=false`; `assertion=nonce_replay` |
| Drill evidence missing operator PGP counter-signature | drill verifier | rejected |
| Drill older than 90 days | release-gate.sh --ga | rejected |
| Registry tag-immutability OFF | release-gate.sh --ga | rejected (registries with API surface) / WARNING (without) |
| Registry TLS pin mismatch | release-gate.sh --ga | rejected |

## 13. Risk Register

| Risk | Mitigation |
| --- | --- |
| Vendor PGP refuses or delays indefinitely | Documented SLA in `governance/vendor-keys.yaml`; absent vendor cooperation, MMPay v1.0.0 cannot be tagged; **no internal-only bypass exists**. |
| Restore attestation key lost (>1 Shamir shard) | `governance/shamir-policy.md` rotation procedure; emits `system.attestation_key_rotated` under OLD key + operator PGP. |
| Vendor key swapped adversarially in `governance/vendor-keys.yaml` | Out-of-band fingerprint mirror in MMMail's `MMMAIL_VENDOR_TRUSTED_PUBLIC_KEY`; commit-signing required on the YAML; CODEOWNER + vendor signoff. |
| MMMail flip PR never lands | 30-day deadline; MMMail v2.3 freeze on miss. |
| Image registry tag-immutability not enabled | Verifier queries registry API (Harbor/ECR/Quay); install runbook makes immutability a precondition; warning recorded for registries without API surface. |
| Audit chain segment-restart procedure produces unverifiable chain | Documented as last-resort; positive-path test asserts attested chain verifies; restore drill exercises the path quarterly. |
| Sole-adapter (Huifu) provider forces extension delay | Sole-adapter never deprecates; v1.0.0 ships with Huifu only; second adapter is a v1.1.0+ feature. |
| Backup retention insufficient at v1.0.0 GA time | 90-day stale-drill rule surfaced in runbook; operators warned a v0.6.0-era drill does not satisfy GA. |
| `governance/restore-nonces/` filesystem corruption | Nonces are append-only, committed in repo, recoverable from git history. |

## 14. Per-Phase Sequence (Final)

- P1 v0.3.0 — pig-trim, RBAC, audit chain, env://, /setup
- P2 v0.4.0 — merchant + channel + credential binding
- P3 v0.5.0 — payment lifecycle + webhooks + reconciliation
- P4 v0.6.0 — license relay + integrations + e2e renderer
- P5 v1.0.0-rc.N → v1.0.0 — release closure

## 15. Debate Resolution Log

Four adversarial reviews conducted 2026-05-19 (ops/SRE & release,
security & key management, governance & cross-repo, implementation
engineer). 32 MUST-FIX items received; all applied to P5 v1.1.
Highlights:

- **rc cadence force-tag contradiction resolved**: no `git tag
  --force` ever; rc-(N+1) is always a fresh tag on a new commit
  (may be `evidence-refresh-no-op` chore commit).
- **Tag immutability enforcement split**: GitHub Repository
  Rulesets for canonical repo (`governance/github-rulesets/`);
  `receive.deny*` for self-hosted mirrors; `TagImmutabilityTest`
  queries Rulesets API.
- **Audit verifier corrected to JVM REST**: P1 §3.3 explicitly
  forbids a SQL `audit_chain_verify` function; v1.0 draft
  reverted that decision and is corrected. Drill helper CLI wraps
  REST.
- **Drill RTO revised to 8h** (from 4h): chain verify on v1.0.0
  GA-sized DB is the dominant cost; 4h was unrealistic.
- **Restore attestation hardened**: `MMPAY_RESTORE_MODE`
  required; restore_nonce committed in repo before boot, single-
  use; operator PGP detached signature in addition to HMAC; boot
  invariants forbid attestation key in steady-state env.
- **Single canonical env name**: `MMPAY_AUDIT_RESTORE_ATTESTATION_KEY`
  everywhere; `MMPAY_AUDIT_RESTORE_KEY` references corrected.
- **`prev_row_hmac` semantics specified**: segment break row
  carries `prev_row_hmac = prev_segment_terminal_row_hmac`; next
  row's `prev_row_hmac` references the segment-break row under
  new key.
- **Restore attestation key loss recovery**: 2-of-3 Shamir per
  `governance/shamir-policy.md`.
- **Audit-chain segment-restart attestation acknowledged as P5
  domain code**: §0 / §2 corrected to call it out as the single
  domain-code change in P5; lands in new `mmpay-audit-verifier/`
  module; bound to the P2 deferral.
- **Evidence-signing key naming corrected**: P4 §7 canonical name
  `MMPAY_EVIDENCE_SIGNING_KEY` (Ed25519) used throughout;
  `MMPAY_EVIDENCE_SNAPSHOT_SEED` was a v1.0 draft mis-name.
- **Vendor PGP gate hardened**: signing key not expired, not
  revoked; sub-keys with cross-signature; `BINDING_OK` canonical
  content schema; vendor SLA + escalation path; NO internal-only
  bypass.
- **Vendor key file integrity anchored**: out-of-band mirror in
  MMMail's `MMMAIL_VENDOR_TRUSTED_PUBLIC_KEY`; commit-signing
  required; CODEOWNER + vendor signoff on
  `governance/vendor-keys.yaml`.
- **`governance/vendor-keys.yaml` schema specified**: fingerprint,
  key_id, valid_from, valid_to, rotation_window_days,
  public_key_path, signed_by_root, revocation_feed_url,
  signing_sla_business_days, sub_keys[].
- **Image-digest verifier hardened**: cosign / SLSA signature
  verification required (not just HEAD probe); registry TLS pin;
  registry tag-immutability API query.
- **Sole-adapter never deprecates**: explicit precondition in
  deprecation policy.
- **License-relay protocol "forever-immutable" corrected**:
  stable across v1.x; deprecation only with v2.x parallel
  endpoint + ≥1-year overlap.
- **Schema deprecation cycle clarified**: at least one minor
  release; v1.x patch-only excludes deprecation drops.
- **MMMail flip contract relocated**: file renamed to
  `upstream-evidence-flip-contract.md` to keep `mmmail` literal
  out of source paths; MMMail companion stub committed before GA;
  MMMail flip PR after GA with 30-day deadline.
- **Cross-repo read mechanism specified**: `gh api
  repos/IMG-LTD/MMPay/contents/...?ref=<SHA>` with re-validation
  on the MMMail side.
- **Provider environment bar lowered to `sandbox-with-real-money`**:
  PRD §3.1 / governance §11.4 alignment; `live` accepted as upgrade.
- **v0.x defect path documented**: dot releases permitted on the
  preview stream; no-skipping rule applies only to GA stream.
- **Bootstrap-compromise triggers split** MMPay-actionable vs
  vendor-coordinate.
- **Degraded-mode posture clarified**: relay connector refuses to
  bind; audit verify allowed; `clear-degraded` admin endpoint.
- **Test count revised** to ~21 with 8-min CI runtime budget.
- **Compose digest justification recorded**: captures deploy-time
  wiring not in image digests.
- **`vendor-binding/*.asc` allowlisted** in secret scanner;
  CODEOWNERS rule for the directory.

Selected SHOULD-FIX deferred to v1.x: hardware-backed mTLS via
PKCS#11; full SBOM gating in `governance/sbom-policy.md`;
threshold-signed `BINDING_OK` (multi-vendor); evidence-content
encryption at rest.
