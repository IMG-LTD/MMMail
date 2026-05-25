-- DESCRIPTION: Drop retired SuiteBilling tables (v2.3.0-rc.2 commercial line convergence).
-- ROLLBACK: This migration is forward-only. Operators relying on the OSS subscription/
--   checkout/payment-method/invoice surfaces must migrate to the external mmmail-billing-gateway
--   before applying. See docs/superpowers/specs/2026-05-25-v23-commercial-line-convergence-spec.md §4.1
--   and docs/ops/upgrade.md §"v2.3.0-rc.2 one-way data drop".
drop table if exists suite_billing_invoice;
drop table if exists suite_billing_payment_method;
drop table if exists suite_billing_subscription_state;
drop table if exists suite_checkout_draft;
drop table if exists suite_subscription;
