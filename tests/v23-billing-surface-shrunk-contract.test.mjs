import assert from 'node:assert/strict';
import { readdir, readFile, stat } from 'node:fs/promises';
import test from 'node:test';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = new URL('../', import.meta.url);
const controllerDir = fileURLToPath(new URL('backend/mmmail-server/src/main/java/com/mmmail/server/controller/', root));

async function readControllers() {
  const entries = await readdir(controllerDir);
  const sources = [];
  for (const name of entries) {
    if (!name.endsWith('.java')) continue;
    const path = join(controllerDir, name);
    const stats = await stat(path);
    if (!stats.isFile()) continue;
    sources.push({ name, content: await readFile(path, 'utf8') });
  }
  return sources;
}

const RETIRED_ROUTE_FRAGMENTS = [
  '/api/v1/suite/billing/overview',
  '/api/v1/suite/billing/center',
  '/api/v1/suite/billing/quote',
  '/api/v1/suite/billing/checkout-draft',
  '/api/v1/suite/billing/payment-methods',
  '/api/v1/suite/billing/subscription-actions',
  '/api/v1/suite/pricing/offers'
];

const RETIRED_CONTROLLER_FILES = [
  'SuiteBillingController.java'
];

test('v2.3.0-rc.2 retired SuiteBilling controller is absent from the controller directory', async () => {
  const sources = await readControllers();
  const names = sources.map(item => item.name);
  for (const file of RETIRED_CONTROLLER_FILES) {
    assert.ok(!names.includes(file), `${file} must no longer exist; the SuiteBilling layer was retired by v2.3.0-rc.2`);
  }
});

test('v2.3.0-rc.2 retired SuiteBilling routes do not appear in any surviving controller', async () => {
  const sources = await readControllers();
  for (const fragment of RETIRED_ROUTE_FRAGMENTS) {
    const offenders = sources.filter(item => item.content.includes(fragment));
    assert.deepEqual(
      offenders.map(item => item.name),
      [],
      `Retired billing route fragment "${fragment}" reappeared in: ${offenders.map(item => item.name).join(', ')}`
    );
  }
});

test('v2.3.0-rc.2 license + readiness + webhook controllers stay as the only OSS commercial surface', async () => {
  const sources = await readControllers();
  const names = sources.map(item => item.name);
  for (const file of ['CommercialLicenseController.java', 'BillingReadinessController.java', 'BillingWebhookController.java']) {
    assert.ok(names.includes(file), `${file} must remain after v2.3.0-rc.2; license + readiness + webhook are the surviving OSS billing surface`);
  }
});

test('v2.3.0-rc.2 retired SuiteBilling SQL tables are dropped by a forward-only migration', async () => {
  const migration = await readFile(new URL('backend/mmmail-server/src/main/resources/db/migration/V43__drop_retired_suite_billing_tables.sql', root), 'utf8');
  for (const table of ['suite_billing_invoice', 'suite_billing_payment_method', 'suite_billing_subscription_state', 'suite_checkout_draft']) {
    assert.match(migration, new RegExp(`drop table if exists ${table};`));
  }
  // suite_subscription is intentionally PRESERVED -- it is the generic subscription
  // state consumed by Meet/Suite/SuiteInsight/SuiteController, not part of the
  // SuiteBilling surface this theme retired.
  assert.doesNotMatch(migration, /drop table if exists suite_subscription;/);
  assert.match(migration, /-- DESCRIPTION:/);
  assert.match(migration, /-- ROLLBACK:/);
});

test('v2.3.0-rc.2 retired SuiteBilling tables are removed from the data-inventory and schema baseline', async () => {
  const [schema, inventory] = await Promise.all([
    readFile(new URL('backend/mmmail-server/src/main/resources/schema.sql', root), 'utf8'),
    readFile(new URL('docs/compliance/data-inventory.yaml', root), 'utf8')
  ]);
  for (const table of ['suite_billing_invoice', 'suite_billing_payment_method', 'suite_billing_subscription_state', 'suite_checkout_draft']) {
    assert.doesNotMatch(schema, new RegExp(`create table if not exists ${table}\\b`),
      `${table} must be absent from schema.sql baseline; v2.3.0-rc.2 dropped it`);
    assert.doesNotMatch(inventory, new RegExp(`^  ${table}:`, 'm'),
      `${table} must be absent from docs/compliance/data-inventory.yaml; v2.3.0-rc.2 retired the surface`);
  }
  // suite_subscription is preserved (general-purpose subscription state, not SuiteBilling).
  assert.match(schema, /create table if not exists suite_subscription\b/);
  assert.match(inventory, /^  suite_subscription:/m);
});
