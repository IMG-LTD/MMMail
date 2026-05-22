import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

test('StartupConfigValidator rejects bare CORS wildcards in any profile', async () => {
  const source = await read('backend/mmmail-server/src/main/java/com/mmmail/server/config/StartupConfigValidator.java');

  assert.match(source, /private void validateCorsAllowedOrigins\(/);
  assert.match(source, /private static boolean isBareWildcard\(/);
  assert.match(source, /\"\*\"\.equals\(origin\)/);
  assert.match(source, /\"\*:\/\/\*\"\.equals\(origin\)/);
  assert.match(source, /origin\.startsWith\("\*:\/\/"\)/);
  assert.match(source, /\"https:\/\/\*\"\.equals\(origin\)/);
  assert.match(source, /\"http:\/\/\*\"\.equals\(origin\)/);
  assert.match(source, /cannot contain bare wildcard/);
});

test('StartupConfigValidator only accepts fully-qualified subdomain wildcards in prod', async () => {
  const source = await read('backend/mmmail-server/src/main/java/com/mmmail/server/config/StartupConfigValidator.java');

  assert.match(source, /private static boolean isFqdnSubdomainWildcard\(/);
  assert.match(source, /origin\.startsWith\("https:\/\/\*\."\)/);
  assert.match(source, /origin\.startsWith\("http:\/\/\*\."\)/);
  assert.match(source, /is not a fully-qualified subdomain wildcard/);
  assert.match(source, /reject in prod profile to prevent subdomain takeover/);
});

test('StartupConfigValidator requires Secure auth cookie in prod over https', async () => {
  const source = await read('backend/mmmail-server/src/main/java/com/mmmail/server/config/StartupConfigValidator.java');

  assert.match(source, /private void validateProdCookieSecurity\(/);
  assert.match(source, /mmmail\.auth\.cookie\.secure/);
  assert.match(source, /mmmail\.public-base-url/);
  assert.match(source, /authCookieSecureOverride/);
  assert.match(source, /Use this only behind a TLS-terminating reverse proxy/);
});

test('StartupConfigValidator covers the v2.2 hardening security knobs', async () => {
  const source = await read('backend/mmmail-server/src/main/java/com/mmmail/server/config/StartupConfigValidator.java');

  // Confirm the validator references each prod knob the hardening theme added
  // so a future re-ordering or accidental removal trips this contract.
  assert.match(source, /mmmail\.auth\.cookie\.secure-override/);
  assert.match(source, /\$\{mmmail\.public-base-url:\}/);
  assert.match(source, /validateProdCookieSecurity\(prodProfile, errors\);/);
});
