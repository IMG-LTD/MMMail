import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

async function read(path) {
  return readFile(new URL(`../${path}`, import.meta.url), 'utf8');
}

test('v2.1.2 browser gates are wired into package scripts and tooling', async () => {
  const packageJson = JSON.parse(await read('package.json'));

  assert.equal(packageJson.scripts['test:e2e'], 'playwright test');
  assert.equal(packageJson.scripts['test:lighthouse'], 'node scripts/run-lighthouse.mjs');
  assert.match(packageJson.devDependencies['@playwright/test'], /\d/);
  assert.match(packageJson.devDependencies.lighthouse, /\d/);
});

test('v2.1.2 browser gates cover auth shell flows and Lighthouse threshold', async () => {
  const [playwrightSpec, lighthouseScript] = await Promise.all([
    read('e2e/v212-auth-shell.spec.ts'),
    read('scripts/run-lighthouse.mjs')
  ]);

  assert.match(playwrightSpec, /fetchLogin/);
  assert.match(playwrightSpec, /fetchRegister/);
  assert.match(playwrightSpec, /api\/v2\/auth\/login/);
  assert.match(playwrightSpec, /api\/v2\/auth\/register/);
  assert.match(lighthouseScript, /MIN_LIGHTHOUSE_SCORE\s*=\s*80/);
  assert.match(lighthouseScript, /score <= MIN_LIGHTHOUSE_SCORE/);
  assert.match(lighthouseScript, /must be greater than/);
  assert.match(lighthouseScript, /preset:\s*'desktop'/);
  assert.match(lighthouseScript, /performance/);
  assert.match(lighthouseScript, /CLEANUP_TIMEOUT_MS/);
  assert.match(lighthouseScript, /Promise\.race/);
  assert.match(lighthouseScript, /process\.exit\(0\)/);
});

test('v2.1.2 e2e auth waits for app idle before direct route hops', async () => {
  const [
    realBackend,
    authShellSpec,
    commercialA11ySpec,
    nprogressPlugin,
    businessOverviewSpec,
    mailFlowSpec,
    meetFlowSpec,
    walletFlowSpec,
    docsCrdtSpec,
    entitlementPaywallSpec
  ] = await Promise.all([
    read('e2e/real-backend.ts'),
    read('e2e/v212-auth-shell.spec.ts'),
    read('e2e/v22-commercial-a11y.spec.ts'),
    read('src/plugins/nprogress.ts'),
    read('e2e/v212-business-overview.spec.ts'),
    read('e2e/v212-mail-flow.spec.ts'),
    read('e2e/v212-meet-flow.spec.ts'),
    read('e2e/v212-wallet-flow.spec.ts'),
    read('e2e/v212-docs-crdt.spec.ts'),
    read('e2e/v212-entitlement-paywall.spec.ts')
  ]);

  assert.match(realBackend, /export async function waitForAppIdle/);
  assert.match(realBackend, /export async function gotoAppRoute/);
  assert.match(realBackend, /locator\('#nprogress'\)\.waitFor\(\{ state: 'hidden'/);
  assert.match(realBackend, /await page\.goto\('\/login'\);\n\s+await waitForAppIdle\(page\);/);
  assert.match(realBackend, /await page\.goto\(route\);\n\s+await waitForAppIdle\(page\);/);
  assert.match(authShellSpec, /await page\.goto\('\/login'\);\n\s+await waitForAppIdle\(page\);/);
  assert.match(authShellSpec, /await page\.goto\('\/login\/register'\);\n\s+await waitForAppIdle\(page\);/);
  assert.match(authShellSpec, /await expect\(page\)\.toHaveURL\(\/\\\/home\$\//);
  assert.match(commercialA11ySpec, /async function gotoAppRoute/);
  assert.match(commercialA11ySpec, /await gotoAppRoute\(page, '\/login\/register'\);/);
  assert.match(commercialA11ySpec, /await waitForAppIdle\(page\);/);
  assert.match(nprogressPlugin, /showSpinner:\s*false/);
  assert.match(nprogressPlugin, /barSelector:\s*'\.bar'/);
  assert.match(nprogressPlugin, /spinnerSelector:\s*'\.spinner'/);
  assert.match(nprogressPlugin, /aria-hidden="true"/);
  assert.doesNotMatch(nprogressPlugin, /role="bar"|role="spinner"/);

  for (const spec of [
    businessOverviewSpec,
    mailFlowSpec,
    meetFlowSpec,
    walletFlowSpec,
    docsCrdtSpec,
    entitlementPaywallSpec
  ]) {
    assert.match(spec, /gotoAppRoute/);
  }
});

test('v2.1.2 password login first screen avoids heavy form component imports', async () => {
  const pwdLogin = await read('src/views/_builtin/login/modules/pwd-login.vue');

  assert.match(pwdLogin, /auth-native-form/);
  assert.doesNotMatch(pwdLogin, /useNaiveForm|useFormRules/);
  assert.doesNotMatch(pwdLogin, /<N(?:Form|FormItem|Input|Button|Checkbox|Divider|Alert)\b/);
});

test('v2.1.2 browser gates are part of CI and validate-local', async () => {
  const [workflow, validateLocal] = await Promise.all([
    read('../.github/workflows/ci.yml'),
    read('../scripts/validate-local.sh')
  ]);

  assert.match(workflow, /pnpm --dir frontend-admin test:e2e/);
  assert.match(workflow, /pnpm --dir frontend-admin test:lighthouse/);
  assert.match(validateLocal, /bash scripts\/run-tests-docker\.sh e2e/);
  assert.doesNotMatch(validateLocal, /pnpm --dir frontend-admin test:e2e/);
  assert.match(validateLocal, /pnpm --dir frontend-admin test:lighthouse/);
});
