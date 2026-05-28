import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

async function read(path) {
  return readFile(new URL(path, root), 'utf8');
}

function countMatches(source, pattern) {
  return [...source.matchAll(pattern)].length;
}

test('v2.1.3 U-1 keeps only documented info-only NAlert usages in closure views', async () => {
  const [admin, calendar, share] = await Promise.all([
    read('frontend-admin/src/views/admin/index.vue'),
    read('frontend-admin/src/views/calendar/index.vue'),
    read('frontend-admin/src/views/share/index.vue')
  ]);
  const combined = `${admin}\n${calendar}\n${share}`;

  assert.match(admin, /import \{ ErrorState \} from '@\/components\/feedback'/);
  assert.match(admin, /<ErrorState[\s\S]+v-if="!orgStore\.currentOrgId"/);
  // Admin shrank from 4 to 1 info-only NAlert after v2.3.0-rc.2 collapsed the
  // SuiteBilling UI; calendar + share each still own 1 info-only banner per
  // v213-closure-spec-v1.1 §2.1. Total: 2 info-only matches across closure views.
  assert.equal(countMatches(combined, /<NAlert(?![^>]*type="error")/g), 2);
  assert.equal(countMatches(combined, /info-only, see v213-closure-spec-v1\.1 §2\.1/g), 2);
});

test('v2.1.3 U-2 makes oxfmt a hard release gate for the product frontend', async () => {
  const [releaseGate, frontendPackage] = await Promise.all([
    read('scripts/release-gate.sh'),
    read('frontend-admin/package.json')
  ]);
  const packageJson = JSON.parse(frontendPackage);

  assert.equal(packageJson.scripts.fmt, 'oxfmt');
  assert.match(packageJson.devDependencies.oxfmt, /\^0\.49\.0/);
  assert.doesNotMatch(releaseGate, /MMMAIL_RELEASE_GATE_FMT_STRICT|WARN: oxfmt drift|warn-only/);
  assert.doesNotMatch(releaseGate, /pnpm --dir frontend-v2 exec oxfmt --check/);
  assert.match(releaseGate, /pnpm --dir frontend-admin exec oxfmt --check/);
});

test('v2.1.3 U-3 turns docker-backed e2e placeholders into runnable specs', async () => {
  const specPaths = [
    'frontend-admin/e2e/v212-business-overview.spec.ts',
    'frontend-admin/e2e/v212-mail-flow.spec.ts',
    'frontend-admin/e2e/v212-wallet-flow.spec.ts',
    'frontend-admin/e2e/v212-meet-flow.spec.ts',
    'frontend-admin/e2e/v212-entitlement-paywall.spec.ts',
    'frontend-admin/e2e/v212-docs-crdt.spec.ts'
  ];
  const [playwrightConfig, e2eWebServer, dockerRunner, validateLocal, ...specs] = await Promise.all([
    read('frontend-admin/playwright.config.ts'),
    read('frontend-admin/scripts/e2e-web-server.sh'),
    read('scripts/run-tests-docker.sh'),
    read('scripts/validate-local.sh'),
    ...specPaths.map(read)
  ]);

  assert.doesNotMatch(playwrightConfig, /globalSetup:/);
  assert.match(playwrightConfig, /globalTeardown:\s*'\.\/e2e\/global-teardown\.ts'/);
  assert.match(playwrightConfig, /workers:\s*1/);
  assert.match(playwrightConfig, /scripts\/e2e-web-server\.sh/);
  assert.match(e2eWebServer, /MMMAIL_E2E_SKIP_DOCKER_SETUP/);
  assert.match(e2eWebServer, /run-tests-docker\.sh" e2e --setup-only/);
  assert.match(e2eWebServer, /pnpm build:test/);
  assert.match(e2eWebServer, /pnpm preview --host "\$HOST" --port "\$PORT"/);
  assert.match(e2eWebServer, /normalize-generated-types\.mjs/);
  assert.ok(
    e2eWebServer.indexOf('run-tests-docker.sh" e2e --setup-only') <
      e2eWebServer.indexOf('pnpm preview --host "$HOST" --port "$PORT"')
  );
  assert.match(dockerRunner, /--setup-only/);
  assert.match(dockerRunner, /--teardown-only/);
  assert.match(validateLocal, /bash scripts\/run-tests-docker\.sh e2e/);
  assert.doesNotMatch(validateLocal, /pnpm --dir frontend-admin test:e2e/);

  specs.forEach((source, index) => {
    assert.doesNotMatch(source, /test\.skip|describe\.skip|TODO|placeholder/, specPaths[index]);
    assert.match(source, /test\(/, specPaths[index]);
  });
});

test('v2.1.3 docker backend tests use the MySQL driver with the MySQL test URL', async () => {
  const dockerRunner = await read('scripts/run-tests-docker.sh');

  assert.match(dockerRunner, /MMMAIL_TEST_MYSQL_HOST_PORT/);
  assert.match(dockerRunner, /MMMAIL_TEST_REDIS_HOST_PORT/);
  assert.match(dockerRunner, /MMMAIL_MYSQL_HOST_PORT:-13306/);
  assert.match(dockerRunner, /MMMAIL_REDIS_HOST_PORT:-16379/);
  assert.match(dockerRunner, /-Dspring\.datasource\.url="jdbc:mysql:\/\/127\.0\.0\.1:\$\{MYSQL_HOST_PORT\}\/mmmail/);
  assert.match(dockerRunner, /-Dspring\.datasource\.driver-class-name=com\.mysql\.cj\.jdbc\.Driver/);
  assert.match(dockerRunner, /spring\.flyway\.placeholders\[mmmail\.baseline\.seed-data\.enabled\]=true/);
  assert.match(dockerRunner, /MMMAIL_BASELINE_SEED_DATA_ENABLED="\$\{MMMAIL_BASELINE_SEED_DATA_ENABLED:-true\}"/);
  assert.match(dockerRunner, /-Dspring\.redis\.port="\$REDIS_HOST_PORT"/);
  assert.match(dockerRunner, /-Dspring\.flyway\.enabled=true/);
  assert.match(dockerRunner, /-Dspring\.sql\.init\.mode=never/);
  assert.match(dockerRunner, /-DskipTests\s+.*-Djacoco\.skip=true\s+.*install/s);
  assert.match(dockerRunner, /start_infra\(\) \{[\s\S]+compose down -v --remove-orphans/);
});

test('v2.1.3 backup restore keeps stdin attached when using dockerized mysql client', async () => {
  const dbCommon = await read('scripts/lib/db-common.sh');

  assert.match(dbCommon, /docker run --rm -i --network host[\s\S]+mysql -h "\$DB_HOST"/);
});

test('v2.1.3 U-4 wires CI to docker e2e and the unified release gate', async () => {
  const workflow = await read('.github/workflows/ci.yml');

  assert.match(workflow, /docker-test-baseline:[\s\S]+bash scripts\/run-tests-docker\.sh e2e/);
  assert.match(workflow, /release-gate:[\s\S]+needs: \[frontend, backend, validate, docker-test-baseline\]/);
  assert.match(workflow, /release-gate:[\s\S]+bash scripts\/release-gate\.sh/);
  assert.doesNotMatch(workflow, /bash scripts\/release-gate\.sh --skip/);
  assert.doesNotMatch(workflow, /legacy-frontend-migration/);
  assert.doesNotMatch(workflow, /validate-legacy-frontend-v2\.sh/);
});

test('v2.1.3 U-5 and U-6 close documentation and roadmap ownership', async () => {
  const [progress, changelog, v1Spec, v11Spec] = await Promise.all([
    read('docs/v212-progress-report.md'),
    read('CHANGELOG.md'),
    read('docs/v213-closure-spec.md'),
    read('docs/v213-closure-spec-v1.1.md')
  ]);
  const roadmapPath = new URL('docs/v214-roadmap.md', root);
  assert.ok(existsSync(roadmapPath), 'docs/v214-roadmap.md must exist');
  const roadmap = await read('docs/v214-roadmap.md');

  assert.match(progress, /## 8\. v2\.1\.3 收尾完成（2026-05-16）/);
  assert.match(progress, /T-1[\s\S]+T-7[\s\S]+U-1[\s\S]+U-6/);
  assert.match(changelog, /Closed v2\.1\.2 release-gate via v2\.1\.3 followups \(T-1\.\.T-7 \+ U-1\.\.U-6\)/);
  assert.match(v1Spec, /status: superseded-by: v213-closure-spec-v1\.1\.md/);
  assert.match(v11Spec, /status: implemented/);
  assert.match(roadmap, /18\.4\.3 Sheets\/看板 CRDT 接入/);
  assert.match(roadmap, /富文本 Tiptap/);
  assert.match(roadmap, /全仓 NEmpty\/NSpin 替换/);
});
