-- DESCRIPTION: Drop retired SuiteBilling tables (v2.3.0-rc.2 commercial line convergence).
-- ROLLBACK: This migration is forward-only. Operators relying on the OSS subscription/
--   checkout/payment-method/invoice surfaces must migrate to the external mmmail-billing-gateway
--   before applying. If manually reversing in a non-production clone, restore
--   system_release_metadata.schema_version to 42 after recreating the dropped tables.
--   See docs/superpowers/specs/2026-05-25-v23-commercial-line-convergence-spec.md §4.1
--   and docs/ops/upgrade.md §"v2.3.0-rc.2 one-way data drop".
-- NOTE: suite_subscription is intentionally preserved -- it is the generic subscription-state
--   table consumed by Meet / Suite / SuiteInsight / SuiteController, not part of the SuiteBilling
--   surface. Only the SuiteBilling-specific tables (invoice / payment_method / subscription_state
--   / checkout_draft) are dropped here.
drop table if exists suite_billing_invoice;
drop table if exists suite_billing_payment_method;
drop table if exists suite_billing_subscription_state;
drop table if exists suite_checkout_draft;

update system_release_metadata
set schema_version = '43',
    updated_at = current_timestamp
where id = 1;
