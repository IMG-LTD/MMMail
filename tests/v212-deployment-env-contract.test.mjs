import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const root = new URL("../", import.meta.url);

const deploymentEnvVars = [
  "MMMAIL_SECURITY_MAIL_SEND_RATE_LIMIT_WINDOW_SECONDS",
  "MMMAIL_SECURITY_MAIL_SEND_RATE_LIMIT_MAX_EVENTS",
  "MMMAIL_SECURITY_WEB_PUSH_TEST_RATE_LIMIT_WINDOW_SECONDS",
  "MMMAIL_SECURITY_WEB_PUSH_TEST_RATE_LIMIT_MAX_EVENTS",
  "MMMAIL_SECURITY_COMMAND_RUN_RATE_LIMIT_WINDOW_SECONDS",
  "MMMAIL_SECURITY_COMMAND_RUN_RATE_LIMIT_MAX_EVENTS",
  "MMMAIL_BILLING_PROVIDER",
  "MMMAIL_OIDC_ENABLED",
  "MMMAIL_OIDC_CALLBACK_PATH",
  "MMMAIL_OIDC_CLIENT_SECRET",
  "MMMAIL_WEBSOCKET_AFFINITY_COOKIE_NAME",
  "MMMAIL_WEBSOCKET_AFFINITY_NODE_ID",
  "MMMAIL_WEBSOCKET_AFFINITY_COOKIE_SECURE",
  "MMMAIL_WEBSOCKET_AFFINITY_COOKIE_MAX_AGE_SECONDS",
  "MMMAIL_WEBSOCKET_SESSION_MAX_IDLE_MS",
  "MMMAIL_WEBSOCKET_CONNECTION_MAX_ACTIVE",
  "MMMAIL_WEBSOCKET_CONNECTION_RETRY_AFTER_MS",
  "MMMAIL_WEBSOCKET_SUBSCRIPTION_MAX_CHANNELS_PER_SESSION",
  "MMMAIL_WEBSOCKET_SUBSCRIPTION_RETRY_AFTER_MS",
  "MMMAIL_WEBSOCKET_RATE_LIMIT_WINDOW_SECONDS",
  "MMMAIL_WEBSOCKET_RATE_LIMIT_MAX_MESSAGES_PER_WINDOW",
  "MMMAIL_WEBSOCKET_RATE_LIMIT_RETRY_AFTER_MS",
  "MMMAIL_MAIL_EXTERNAL_ACCOUNT_SECRET",
  "MMMAIL_WEB_PUSH_VAPID_SUBJECT",
  "MMMAIL_WEB_PUSH_VAPID_PUBLIC_KEY",
  "MMMAIL_WEB_PUSH_VAPID_PRIVATE_KEY",
  "MMMAIL_BILLING_WEBHOOK_SECRET",
  "MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE",
  "MMMAIL_LICENSE_PUBLIC_KEY",
  "MMMAIL_BOOTSTRAP_ADMIN_TOKEN",
  "MMMAIL_FEATURE_FLAGS_WATCH_INTERVAL_MS",
];

const devSeedEnvVars = [
  "MMMAIL_DEV_SEED_ENABLED",
  "MMMAIL_DEV_SEED_WALLET",
  "MMMAIL_DEV_SEED_MEET",
  "MMMAIL_DEV_SEED_COMMUNITY",
  "MMMAIL_DEV_SEED_SEARCH_INDEX",
  "MMMAIL_DEV_SEED_DOMAIN",
  "MMMAIL_DEV_SEED_WEBPUSH",
];

const composeContainerEnvVars = [
  "MMMAIL_MYSQL_CONTAINER_NAME",
  "MMMAIL_REDIS_CONTAINER_NAME",
  "MMMAIL_NACOS_CONTAINER_NAME",
  "MMMAIL_BACKEND_CONTAINER_NAME",
  "MMMAIL_FRONTEND_CONTAINER_NAME",
];

const requiredComposeEnvVars = [
  "SPRING_DATASOURCE_USERNAME",
  "SPRING_DATASOURCE_PASSWORD",
  "MYSQL_ROOT_PASSWORD",
  "SPRING_DATASOURCE_DRIVER",
  "SPRING_REDIS_PORT",
  "SPRING_REDIS_PASSWORD",
  "SPRING_REDIS_DATABASE",
  "SPRING_REDIS_TIMEOUT",
  "MMMAIL_JWT_SECRET",
  "MMMAIL_BOOTSTRAP_ADMIN_TOKEN",
  "MMMAIL_AUTH_CSRF_COOKIE_NAME",
  "MMMAIL_AUTH_REFRESH_COOKIE_NAME",
  "VITE_SERVICE_BASE_URL",
];

async function readText(path) {
  return readFile(new URL(path, root), "utf8");
}

function assertContainsEvery(source, vars, label) {
  for (const envVar of vars) {
    assert.ok(source.includes(envVar), `${label} missing ${envVar}`);
  }
}

test("v2.1.2 deployment env templates expose all new backend runtime knobs", async () => {
  const [rootEnv, backendEnv] = await Promise.all([
    readText(".env.example"),
    readText("config/backend.env.example"),
  ]);

  assertContainsEvery(rootEnv, deploymentEnvVars, ".env.example");
  assertContainsEvery(rootEnv, devSeedEnvVars, ".env.example");
  assertContainsEvery(rootEnv, composeContainerEnvVars, ".env.example");
  assertContainsEvery(backendEnv, deploymentEnvVars, "config/backend.env.example");
  assertContainsEvery(backendEnv, devSeedEnvVars, "config/backend.env.example");
});

test("v2.1.2 compose files pass production runtime knobs through to backend", async () => {
  const [compose, minimalCompose] = await Promise.all([
    readText("docker-compose.yml"),
    readText("docker-compose.minimal.yml"),
  ]);

  assertContainsEvery(compose, deploymentEnvVars, "docker-compose.yml");
  assertContainsEvery(minimalCompose, deploymentEnvVars, "docker-compose.minimal.yml");
  assert.match(compose, /SPRING_PROFILES_ACTIVE: \$\{SPRING_PROFILES_ACTIVE:-local\}/);
  assert.match(minimalCompose, /SPRING_PROFILES_ACTIVE: \$\{SPRING_PROFILES_ACTIVE:-local\}/);
  assert.match(
    compose,
    /MMMAIL_PUBLIC_BASE_URL: \$\{MMMAIL_PUBLIC_BASE_URL:-http:\/\/localhost:3001\}/,
  );
  assert.match(
    minimalCompose,
    /MMMAIL_PUBLIC_BASE_URL: \$\{MMMAIL_PUBLIC_BASE_URL:-http:\/\/localhost:3001\}/,
  );
  assert.match(
    compose,
    /MMMAIL_CORS_ALLOWED_ORIGINS: \$\{MMMAIL_CORS_ALLOWED_ORIGINS:-http:\/\/localhost:3001,http:\/\/127\.0\.0\.1:3001\}/,
  );
  assert.match(
    minimalCompose,
    /MMMAIL_CORS_ALLOWED_ORIGINS: \$\{MMMAIL_CORS_ALLOWED_ORIGINS:-http:\/\/localhost:3001,http:\/\/127\.0\.0\.1:3001\}/,
  );
  assert.match(compose, /container_name: \$\{MMMAIL_NACOS_CONTAINER_NAME:-mmmail-nacos\}/);
  assert.match(compose, /container_name: \$\{MMMAIL_BACKEND_CONTAINER_NAME:-mmmail-backend\}/);
  assert.match(minimalCompose, /container_name: \$\{MMMAIL_BACKEND_CONTAINER_NAME:-mmmail-backend\}/);
});

test("v2.2 compose fresh deploys fail fast when required secrets are missing", async () => {
  const [compose, minimalCompose] = await Promise.all([
    readText("docker-compose.yml"),
    readText("docker-compose.minimal.yml"),
  ]);

  for (const envVar of requiredComposeEnvVars) {
    const requiredPattern = new RegExp(`\\$\\{${envVar}:\\?`);
    assert.match(compose, requiredPattern, `docker-compose.yml must require ${envVar}`);
    assert.match(minimalCompose, requiredPattern, `docker-compose.minimal.yml must require ${envVar}`);
  }
});

test("v2.2 docker test runner provides explicit compose test defaults", async () => {
  const script = await readText("scripts/run-tests-docker.sh");

  assert.match(script, /export_compose_test_defaults/);
  assert.match(script, /env_file_value/);
  for (const envVar of requiredComposeEnvVars) {
    assert.match(script, new RegExp(`export_test_default ${envVar}\\b`));
  }
  for (const envVar of [
    "NACOS_USERNAME",
    "NACOS_PASSWORD",
    "NACOS_AUTH_TOKEN",
    "NACOS_AUTH_IDENTITY_KEY",
    "NACOS_AUTH_IDENTITY_VALUE",
  ]) {
    assert.match(script, new RegExp(`export_test_default ${envVar}\\b`));
  }
});

test("v2.1.2 fresh deploys do not create known default credentials", async () => {
  const [migration, quickstartOrgSeed, authService, installZh, installEn, applicationConfig, testSchema] = await Promise.all([
    readText("backend/mmmail-server/src/main/java/db/migration/V2__baseline_seed_data.java"),
    readText(
      "backend/mmmail-server/src/main/resources/db/migration/V41__quickstart_org_access_seed.sql",
    ),
    readText("backend/mmmail-server/src/main/java/com/mmmail/server/service/AuthService.java"),
    readText("docs/ops/install.md"),
    readText("docs/ops/install.en.md"),
    readText("backend/mmmail-server/src/main/resources/application.yml"),
    readText("backend/mmmail-server/src/main/resources/schema.sql"),
  ]);

  assert.match(migration, /MMMAIL_BASELINE_SEED_DATA_ENABLED/);
  assert.match(migration, /mmmail\.baseline\.seed-data\.enabled/);
  assert.match(migration, /seedDataEnabled/);
  assert.doesNotMatch(
    migration,
    /SqlScriptMigrationSupport\.execute\(context\.getConnection\(\), "data\.sql"\)/,
  );
  assert.match(quickstartOrgSeed, /where exists \(/);
  assert.match(quickstartOrgSeed, /email = 'admin@mmmail\.local'/);
  assert.match(authService, /adminBootstrapService\.shouldCreateFirstAdmin\(bootstrapToken\)/);
  assert.match(authService, /registrationRole/);
  assert.match(authService, /\? ROLE_ADMIN : ROLE_USER/);
  assert.match(
    await readText("backend/mmmail-server/src/main/java/com/mmmail/server/service/AdminBootstrapService.java"),
    /select lock_name from app_bootstrap_lock where lock_name = \? for update/,
  );
  assert.match(
    await readText("backend/mmmail-server/src/main/resources/db/migration/V42__admin_bootstrap_lock.sql"),
    /create table if not exists app_bootstrap_lock/,
  );
  assert.match(applicationConfig, /admin-token: \$\{MMMAIL_BOOTSTRAP_ADMIN_TOKEN:/);
  assert.match(testSchema, /create table if not exists app_bootstrap_lock/);
  assert.match(
    await readText("backend/mmmail-server/src/main/java/com/mmmail/server/controller/AuthControllerSupport.java"),
    /X-MMMail-Bootstrap-Token/,
  );
  assert.doesNotMatch(installZh, /admin@mmmail\.local/);
  assert.doesNotMatch(installEn, /admin@mmmail\.local/);
});

test("v2.1.2 prod runtime rejects placeholder secrets and does not append localhost CORS", async () => {
  const [startup, security, notifications, collab] = await Promise.all([
    readText(
      "backend/mmmail-server/src/main/java/com/mmmail/server/config/StartupConfigValidator.java",
    ),
    readText("backend/mmmail-server/src/main/java/com/mmmail/server/config/SecurityConfig.java"),
    readText(
      "backend/mmmail-server/src/main/java/com/mmmail/server/config/NotificationWebSocketConfig.java",
    ),
    readText(
      "backend/mmmail-server/src/main/java/com/mmmail/server/config/CollabWebSocketConfig.java",
    ),
  ]);

  assert.match(startup, /FORBIDDEN_PREFIXES = List\.of\("replace-with-"\)/);
  assert.match(startup, /mmmail\.billing\.webhook\.secret/);
  assert.match(startup, /mmmail\.license\.public-key/);
  assert.match(startup, /mmmail\.bootstrap\.admin-token/);
  for (const source of [security, notifications, collab]) {
    assert.match(source, /Environment/);
    assert.match(source, /if \(!isProdProfile\(\)\)/);
    assert.match(source, /http:\/\/localhost:\*/);
    assert.match(source, /http:\/\/127\.0\.0\.1:\*/);
  }
});

test("v2.1.2 compose image smoke is wired into release validation", async () => {
  const [script, validateLocal, releaseGate, workflow] = await Promise.all([
    readText("scripts/smoke-docker-compose.sh"),
    readText("scripts/validate-local.sh"),
    readText("scripts/release-gate.sh"),
    readText(".github/workflows/ci.yml"),
  ]);

  assert.match(script, /docker compose --project-name "\$PROJECT_NAME"/);
  assert.match(script, /MMMAIL_SMOKE_COMPOSE_FILE/);
  assert.match(script, /MMMAIL_SMOKE_NACOS_PORT/);
  assert.match(script, /MMMAIL_SMOKE_NACOS_CONTAINER_NAME/);
  assert.match(script, /\$\{PROJECT_NAME\}-nacos/);
  assert.match(script, /compose up -d --wait --build/);
  assert.match(script, /ensure_reserved_container_names_available/);
  assert.match(script, /MMMAIL_CORS_ALLOWED_ORIGINS=http:\/\/localhost:\$FRONTEND_PORT/);
  assert.match(script, /\/actuator\/health/);
  assert.match(script, /mmmail-runtime-config\.js/);
  assert.match(script, /\/api\/v2\/auth\/register/);
  assert.match(script, /\/api\/v2\/billing\/license\/status/);
  assert.match(script, /\/api\/v2\/billing\/license\/file/);
  assert.match(script, /MMMAIL_LICENSE_PUBLIC_KEY/);
  assert.match(script, /X-MMMail-Bootstrap-Token/);
  assert.match(script, /MMMAIL_BOOTSTRAP_ADMIN_TOKEN/);
  assert.match(script, /org id must be unsigned decimal digits/);
  assert.match(script, /`"orgId":\$\{orgIdText\}`/);
  assert.doesNotMatch(script, /Number\(orgIdText\)/);
  assert.match(validateLocal, /smoke-docker-compose\.sh/);
  assert.match(releaseGate, /compose-image-smoke/);
  assert.match(workflow, /Run minimal compose image smoke/);
  assert.match(workflow, /Run standard compose image smoke/);
});

test("deployment runbook documents current public baseline and runtime env groups", async () => {
  const runbook = await readText("docs/deployment-runbook.md");

  assert.match(runbook, /^# MMMail v2 Deployment Runbook/m);
  assert.match(runbook, /v2\.2\.0-public scoped release/);
  assertContainsEvery(runbook, deploymentEnvVars, "docs/deployment-runbook.md");
  assertContainsEvery(runbook, devSeedEnvVars, "docs/deployment-runbook.md");
});

test("v2.1.2 WebSocket load runbook requires Prometheus credentials to outlive the test", async () => {
  const runbook = await readText("docs/deployment-runbook.md");

  assert.match(runbook, /管理员 token 有效期必须覆盖完整 `WS_DURATION_MS`/);
  assert.match(runbook, /`MMMAIL_JWT_EXPIRE_MINUTES=60`/);
});
