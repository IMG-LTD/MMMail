# MMPay Evidence Flip Contract (Companion Stub)

Status: stub-pre-MMPay-GA

This file is the MMMail-side companion to the MMPay
`docs/integrations/upstream-evidence-flip-contract.md` contract. It is
committed BEFORE the MMPay v1.0.0 GA tag exists so that the contract
shape is frozen at a reproducible MMMail commit. The verifier-flip PR
that activates the four assertions below is a separate commit that
lands AFTER MMPay v1.0.0 GA is tagged, within 30 days of GA, and only
on MMMail v2.3+ branches. MMMail v2.2.x maintenance branches do not
receive the flip.

## Pin file

The MMPay GA commit SHA, MMPay GA tag, and binding-sign vendor key
fingerprint are pinned in `governance/mmpay-binding.yaml` of this
repository. That pin file is created by the verifier-flip PR
post-MMPay-GA and is updated only via a CODEOWNERS-gated PR.

## Cross-repo read mechanism

MMMail CI fetches MMPay file content via:

```text
gh api repos/IMG-LTD/MMPay/contents/<path>?ref=<MMPay v1.0.0 GA SHA>
```

The fetched content is re-validated by the MMMail verifier; trust on
fetch alone is not accepted.

## Observable assertions

The MMMail verifier asserts the following against MMPay content
fetched at the pinned MMPay v1.0.0 GA SHA:

1. `MMPay/docs/release/v1.0.0-image-digest-evidence.md` exists at
   the pinned SHA with `Evidence status: completed-external-evidence`
   AND `Tag: v1.0.0`.
2. `MMPay/docs/release/v1.0.0-e2e-evidence.md` exists at the pinned
   SHA with `Provider environment: sandbox-with-real-money` or
   `Provider environment: live`.
3. `MMPay/docs/release/backup-restore-drill-evidence.md` exists at
   the pinned SHA with a drill date within 90 days of the MMPay
   `Tag` date.
4. `MMPay/docs/release/vendor-binding/v1.0.0-BINDING_OK.asc` exists
   at the pinned SHA and validates as a detached PGP signature whose
   primary fingerprint matches `vendor_key_fingerprint` in
   `governance/mmpay-binding.yaml`.

## Deadlines and freezes

- MMMail companion stub commits BEFORE MMPay v1.0.0 GA (this file).
- MMMail verifier-flip PR lands within 30 days of MMPay v1.0.0 GA.
- Missing the deadline opens an MMMail-side tracking issue and
  freezes MMMail v2.3 release planning until resolved.

## Mirror

This document mirrors the contract content in MMPay's
`docs/integrations/upstream-evidence-flip-contract.md`. Any change to
the contract shape must update both files in lockstep through
coordinated PRs in the two repositories.
