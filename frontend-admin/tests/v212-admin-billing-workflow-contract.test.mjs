import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const root = new URL('../', import.meta.url);

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

test('v2.1.2 admin billing service exposes quote, checkout, payment, and subscription APIs', async () => {
  const service = await read('src/service/api/billing.ts');

  assert.match(service, /createSuiteBillingQuote/);
  assert.match(service, /\/api\/v1\/suite\/billing\/quote/);
  assert.match(service, /createSuiteCheckoutDraft/);
  assert.match(service, /\/api\/v1\/suite\/billing\/checkout-draft/);
  assert.match(service, /addSuiteBillingPaymentMethod/);
  assert.match(service, /\/api\/v1\/suite\/billing\/payment-methods/);
  assert.match(service, /setSuiteBillingDefaultPaymentMethod/);
  assert.match(service, /\/api\/v1\/suite\/billing\/payment-methods\/default/);
  assert.match(service, /executeSuiteBillingSubscriptionAction/);
});

test('v2.1.2 admin billing routes require BILLING_ADMIN role', async () => {
  const routes = await read('src/router/routes/custom-routes.ts');

  for (const routeName of [
    'admin_billing',
    'admin_billing_subscriptions',
    'admin_billing_invoices',
    'admin_billing_payment_methods',
    'admin_billing_offers'
  ]) {
    assert.match(routes, new RegExp(`name: '${routeName}'`));
  }

  assert.match(routes, /path: '\/admin\/billing'/);
  assert.match(routes, /roles: \['BILLING_ADMIN'\]/);
  assert.match(routes, /component: 'layout\.base\$view\.admin'/);
});

test('v2.1.2 admin page binds billing offers, quote preview, draft creation, and payment methods', async () => {
  const page = await read('src/views/admin/index.vue');

  assert.match(page, /listSuitePricingOffers/);
  assert.match(page, /createSuiteBillingQuote/);
  assert.match(page, /createSuiteCheckoutDraft/);
  assert.match(page, /addSuiteBillingPaymentMethod/);
  assert.match(page, /setSuiteBillingDefaultPaymentMethod/);
  assert.match(page, /subscriptionActionDrawerOpen/);
  assert.match(page, /quotePreview/);
  assert.match(page, /paymentMethodModel/);
  assert.match(page, /NDrawer/);
  assert.match(page, /NForm/);
});

test('v2.2 admin billing exposes stale-state clearing and localized action errors', async () => {
  const [page, billingOptions, enCommercial, zhCommercial] = await Promise.all([
    read('src/views/admin/index.vue'),
    read('src/views/admin/billing-options.ts'),
    read('src/locales/langs/v22-commercial/en-us.ts'),
    read('src/locales/langs/v22-commercial/zh-cn.ts')
  ]);

  assert.match(page, /clearBillingData/);
  assert.match(page, /clearCommercialLicenseStatus/);
  assert.match(page, /billingActionError/);
  assert.match(page, /setBillingActionError/);
  assert.match(page, /page\.billing\.actionFailed/);
  assert.match(page, /page\.billing\.noAvailableAction/);
  assert.match(page, /NAlert v-if="billingActionError"/);
  assert.match(page, /AdminLicenseBridge/);
  assert.match(page, /useBillingCycleOptions/);
  assert.match(page, /usePaymentMethodTypeOptions/);
  assert.match(page, /page\.billing\.paymentMethodType/);
  assert.doesNotMatch(page, /\$t\('page\.settings\.mailAddressMode'\)[\s\S]{0,80}methodType/);
  assert.match(billingOptions, /computed/);
  assert.match(billingOptions, /page\.billing\.cycleMonthly/);
  assert.match(billingOptions, /page\.billing\.paymentMethodCard/);

  for (const locale of [enCommercial, zhCommercial]) {
    assert.match(locale, /actionFailed/);
    assert.match(locale, /cycleMonthly/);
    assert.match(locale, /cycleAnnual/);
    assert.match(locale, /paymentMethodType/);
    assert.match(locale, /paymentMethodCard/);
    assert.match(locale, /paymentMethodPaypal/);
    assert.match(locale, /paymentMethodBitcoin/);
    assert.match(locale, /paymentMethodCash/);
    assert.match(locale, /licenseBridgeTitle/);
    assert.match(locale, /publicRepoBoundary/);
    assert.match(locale, /noAvailableAction/);
    assert.match(locale, /licenseBridgeStatusMessage/);
    assert.match(locale, /licenseBridgeRequiredAction/);
  }
});
