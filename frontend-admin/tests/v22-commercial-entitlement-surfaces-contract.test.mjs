import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

const readSource = path => readFile(new URL(path, root), 'utf8');

test('v2.2 commercial license API client uses real v2 endpoints', async () => {
  const [billingApi, billingTypes] = await Promise.all([
    readSource('src/service/api/billing.ts'),
    readSource('src/typings/api/billing.d.ts')
  ]);

  assert.match(billingApi, /readCommercialLicenseStatus/);
  assert.match(billingApi, /uploadCommercialLicense/);
  assert.match(billingApi, /uploadCommercialLicenseFile/);
  assert.match(billingApi, /FormData/);
  assert.match(billingApi, /\/api\/v2\/billing\/license\/status/);
  assert.match(billingApi, /\/api\/v2\/billing\/license/);
  assert.match(billingApi, /\/api\/v2\/billing\/license\/file/);
  assert.doesNotMatch(billingApi, /Content-Type['"]?\s*:\s*['"]multipart\/form-data/);
  assert.doesNotMatch(billingApi, /headers:\s*\{[\s\S]*multipart\/form-data/);
  assert.doesNotMatch(billingApi, /\(mock\)|mock.*success|fake.*success/i);

  assert.match(billingTypes, /interface CommercialLicenseStatus/);
  assert.match(billingTypes, /interface CommercialLicenseUploadPayload/);
  assert.match(billingTypes, /type CommercialLicenseState/);
});

test('settings page exposes license status and file upload workflow', async () => {
  const [settingsPage, licensePanel] = await Promise.all([
    readSource('src/views/settings/index.vue'),
    readSource('src/views/settings/modules/LicensePanel.vue')
  ]);

  assert.match(settingsPage, /LicensePanel/);
  assert.match(settingsPage, /EntitlementGate/);
  assert.match(settingsPage, /org-required/);
  assert.match(settingsPage, /:requires="\['admin\.read'\]"/);
  assert.doesNotMatch(settingsPage, /role="BILLING_ADMIN"[\s\S]{0,120}<LicensePanel/);
  assert.match(settingsPage, /fallback="forbidden"/);
  assert.match(licensePanel, /readCommercialLicenseStatus/);
  assert.match(licensePanel, /uploadCommercialLicenseFile/);
  assert.match(licensePanel, /useAuthStore/);
  assert.match(licensePanel, /refreshUserInfo/);
  assert.match(licensePanel, /refreshLicenseStatusAndEntitlements/);
  assert.match(licensePanel, /refreshEntitlementsFailed/);
  assert.match(licensePanel, /NUpload/);
  assert.match(licensePanel, /NUploadDragger/);
  assert.match(licensePanel, /statusMessage/);
  assert.match(licensePanel, /requiredAction/);
  assert.match(licensePanel, /formatApiFailure/);
  assert.match(licensePanel, /page\.license\.uploadFailed/);
  assert.match(licensePanel, /clearLicenseStatus\(\)/);
  assert.doesNotMatch(licensePanel, /type="textarea"/);
  assert.doesNotMatch(licensePanel, /licenseKey/);
  assert.doesNotMatch(licensePanel, /\(mock\)|mock.*success|fake.*success/i);
});

test('admin billing shows external license billing status without payment success copy', async () => {
  const [adminPage, licenseBridge] = await Promise.all([
    readSource('src/views/admin/index.vue'),
    readSource('src/views/admin/modules/AdminLicenseBridge.vue')
  ]);

  assert.match(adminPage, /readCommercialLicenseStatus/);
  assert.match(adminPage, /commercialLicenseStatus/);
  assert.match(adminPage, /AdminLicenseBridge/);
  assert.match(licenseBridge, /openLicenseSettings/);
  assert.match(licenseBridge, /\/settings#license/);
  assert.match(licenseBridge, /stateTagType/);
  assert.match(licenseBridge, /licenseBridgeStatusMessage/);
  assert.match(licenseBridge, /requiredAction/);
  assert.match(licenseBridge, /externalBillingStatus/);
  assert.match(licenseBridge, /expiresAt/);
  assert.match(licenseBridge, /syncedAt/);
  assert.match(licenseBridge, /page\.billing\.publicRepoBoundary/);
  assert.match(licenseBridge, /page\.license\.openSettings/);
  // v2.3.0-rc.2 collapsed the OSS billing surface to the License panel only:
  // the load-error banner now keys on the license loader and the NAlert
  // family surfaces the same error code + trace id path.
  assert.match(adminPage, /commercialLicenseLoadError/);
  assert.match(adminPage, /formatApiFailure/);
  assert.match(adminPage, /page\.license\.loadFailed/);
  assert.match(adminPage, /NAlert/);
  assert.match(adminPage, /page\.license\.title/);
  assert.doesNotMatch(adminPage, /payment.*success|paid.*success|\(mock\)/i);
  assert.doesNotMatch(adminPage, /readSuiteBilling|executeSuiteBilling|createSuiteBilling/);
});

test('commercial surfaces preserve backend error codes and trace ids on screen', async () => {
  const [apiErrorUtil, licensePanel, adminPage] = await Promise.all([
    readSource('src/utils/api-error.ts'),
    readSource('src/views/settings/modules/LicensePanel.vue'),
    readSource('src/views/admin/index.vue')
  ]);

  assert.match(apiErrorUtil, /message/);
  assert.match(apiErrorUtil, /code/);
  assert.match(apiErrorUtil, /traceId/);
  assert.match(apiErrorUtil, /requestId/);
  assert.match(apiErrorUtil, /requiredAction/);
  assert.match(licensePanel, /panelError/);
  // After v2.3.0-rc.2 the admin view exposes license + OIDC trace surfaces
  // via the AdminLicenseBridge and commercialLicenseLoadError pathways.
  assert.match(adminPage, /commercialLicenseLoadError/);
});

test('admin exposes OIDC setup entry through the commercial entitlement gate', async () => {
  const [adminPage, oidcEntry, zhCN, enUS, zhTW, zhCommercial, enCommercial] = await Promise.all([
    readSource('src/views/admin/index.vue'),
    readSource('src/views/admin/modules/OidcSetupEntry.vue'),
    readSource('src/locales/langs/zh-cn.ts'),
    readSource('src/locales/langs/en-us.ts'),
    readSource('src/locales/langs/zh-tw.ts'),
    readSource('src/locales/langs/v22-commercial/zh-cn.ts'),
    readSource('src/locales/langs/v22-commercial/en-us.ts')
  ]);
  const localizedSources = [zhCN + zhCommercial, enUS + enCommercial, zhTW];

  assert.match(adminPage, /OidcSetupEntry/);
  assert.match(oidcEntry, /EntitlementGate/);
  assert.match(oidcEntry, /oidc\.sso/);
  assert.match(oidcEntry, /requiredEdition:\s*'BUSINESS'/);
  assert.match(oidcEntry, /page\.oidc\.configure/);
  assert.doesNotMatch(oidcEntry, /mock.*success|fake.*success|connected.*success/i);

  for (const locale of localizedSources) {
    assert.match(locale, /oidc:\s*{/);
    assert.match(locale, /configure/);
    assert.match(locale, /unavailableTitle/);
  }
});

test('blocked commercial state consumes backend entitlement details and is localized', async () => {
  const [gate, zhCN, enUS, zhTW, zhCommercial, enCommercial] = await Promise.all([
    readSource('src/components/access/EntitlementGate.vue'),
    readSource('src/locales/langs/zh-cn.ts'),
    readSource('src/locales/langs/en-us.ts'),
    readSource('src/locales/langs/zh-tw.ts'),
    readSource('src/locales/langs/v22-commercial/zh-cn.ts'),
    readSource('src/locales/langs/v22-commercial/en-us.ts')
  ]);
  const localizedSources = [zhCN + zhCommercial, enUS + enCommercial, zhTW];

  assert.match(gate, /requiredEdition/);
  assert.match(gate, /currentEdition/);
  assert.match(gate, /upgradeAction/);
  assert.match(gate, /backendEntitlement/);
  assert.match(gate, /primaryActionLabelKey/);
  assert.match(gate, /page\.license\.openSettings/);
  assert.match(gate, /upload-license/);

  for (const locale of localizedSources) {
    assert.match(locale, /license:\s*{/);
    assert.match(locale, /requiredEdition/);
    assert.match(locale, /currentEdition/);
    assert.match(locale, /upgradeAction/);
    assert.match(locale, /externalBillingStatus/);
    assert.match(locale, /openSettings/);
    assert.match(locale, /refreshEntitlementsFailed/);
  }
});

test('commercial browser a11y gate covers auth and entitlement surfaces', async () => {
  const [packageJsonSource, e2eSpec, playwrightConfig, e2eWebServer] = await Promise.all([
    readSource('package.json'),
    readSource('e2e/v22-commercial-a11y.spec.ts'),
    readSource('playwright.config.ts'),
    readSource('scripts/e2e-web-server.sh')
  ]);
  const packageJson = JSON.parse(packageJsonSource);

  assert.match(packageJson.devDependencies['axe-core'], /\d/);
  assert.match(e2eSpec, /axe-core\/axe\.min\.js/);
  assert.match(e2eSpec, /assertNoSevereA11yViolations/);
  assert.match(e2eSpec, /\/login/);
  assert.match(e2eSpec, /\/login\/register/);
  assert.match(e2eSpec, /\/settings/);
  assert.match(e2eSpec, /\/admin\/billing/);
  assert.match(e2eSpec, /oidc\.sso/);
  assert.match(e2eSpec, /requiredEdition:\s*'BUSINESS'/);
  assert.match(e2eSpec, /critical|serious/);
  assert.match(e2eSpec, /api\/v2\/billing\/license\/status/);
  assert.match(playwrightConfig, /scripts\/e2e-web-server\.sh/);
  assert.match(e2eWebServer, /VITE_DEVTOOLS_ENABLED=N/);
});
