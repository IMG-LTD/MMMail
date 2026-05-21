#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

# shellcheck source=./check-docker-group.sh
source "$ROOT_DIR/scripts/check-docker-group.sh"

COMPOSE_FILE="${MMMAIL_SMOKE_COMPOSE_FILE:-docker-compose.minimal.yml}"
ENV_FILE="${MMMAIL_SMOKE_ENV_FILE:-}"
FRONTEND_PORT="${MMMAIL_SMOKE_FRONTEND_PORT:-13001}"
BACKEND_PORT="${MMMAIL_SMOKE_BACKEND_PORT:-18081}"
MYSQL_PORT="${MMMAIL_SMOKE_MYSQL_PORT:-13316}"
REDIS_PORT="${MMMAIL_SMOKE_REDIS_PORT:-16389}"
NACOS_PORT="${MMMAIL_SMOKE_NACOS_PORT:-18848}"
PROJECT_NAME="${MMMAIL_SMOKE_PROJECT_NAME:-mmmail-smoke}"
MYSQL_CONTAINER_NAME="${MMMAIL_SMOKE_MYSQL_CONTAINER_NAME:-${PROJECT_NAME}-mysql}"
REDIS_CONTAINER_NAME="${MMMAIL_SMOKE_REDIS_CONTAINER_NAME:-${PROJECT_NAME}-redis}"
NACOS_CONTAINER_NAME="${MMMAIL_SMOKE_NACOS_CONTAINER_NAME:-${PROJECT_NAME}-nacos}"
BACKEND_CONTAINER_NAME="${MMMAIL_SMOKE_BACKEND_CONTAINER_NAME:-${PROJECT_NAME}-backend}"
FRONTEND_CONTAINER_NAME="${MMMAIL_SMOKE_FRONTEND_CONTAINER_NAME:-${PROJECT_NAME}-frontend}"
TEMP_ENV=""
LICENSE_SIGNING_KEY_FILE=""
LICENSE_UPLOAD_FILE=""
SMOKE_LICENSE_PUBLIC_KEY=""
SMOKE_BOOTSTRAP_ADMIN_TOKEN="${MMMAIL_SMOKE_BOOTSTRAP_ADMIN_TOKEN:-smoke-bootstrap-token-32-bytes-aa}"

export MMMAIL_MYSQL_CONTAINER_NAME="$MYSQL_CONTAINER_NAME"
export MMMAIL_REDIS_CONTAINER_NAME="$REDIS_CONTAINER_NAME"
export MMMAIL_NACOS_CONTAINER_NAME="$NACOS_CONTAINER_NAME"
export MMMAIL_BACKEND_CONTAINER_NAME="$BACKEND_CONTAINER_NAME"
export MMMAIL_FRONTEND_CONTAINER_NAME="$FRONTEND_CONTAINER_NAME"

cleanup() {
  local rc=$?
  docker compose --project-name "$PROJECT_NAME" --env-file "$active_env" -f "$COMPOSE_FILE" down -v --remove-orphans >/dev/null 2>&1 || true
  if [[ -n "$TEMP_ENV" ]]; then
    rm -f "$TEMP_ENV"
  fi
  if [[ -n "$LICENSE_SIGNING_KEY_FILE" ]]; then
    rm -f "$LICENSE_SIGNING_KEY_FILE"
  fi
  if [[ -n "$LICENSE_UPLOAD_FILE" ]]; then
    rm -f "$LICENSE_UPLOAD_FILE"
  fi
  return "$rc"
}

active_env="${ENV_FILE:-}"
require_docker_access

ensure_reserved_container_names_available() {
  local container_name
  for container_name in $(reserved_container_names); do
    if docker ps -a --format '{{.Names}}' | grep -Fxq "$container_name"; then
      echo "[smoke-docker-compose] reserved container already exists: $container_name" >&2
      exit 1
    fi
  done
}

reserved_container_names() {
  local names=("$MYSQL_CONTAINER_NAME" "$REDIS_CONTAINER_NAME" "$BACKEND_CONTAINER_NAME" "$FRONTEND_CONTAINER_NAME")
  if grep -Eq 'MMMAIL_NACOS_CONTAINER_NAME' "$COMPOSE_FILE"; then
    names+=("$NACOS_CONTAINER_NAME")
  fi
  printf '%s\n' "${names[@]}"
}

create_smoke_license_keypair() {
  LICENSE_SIGNING_KEY_FILE="$(mktemp)"
  SMOKE_LICENSE_PUBLIC_KEY="$(node - "$LICENSE_SIGNING_KEY_FILE" <<'NODE'
const crypto = require('node:crypto');
const fs = require('node:fs');

const [signingKeyFile] = process.argv.slice(2);
const keyPair = crypto.generateKeyPairSync('ed25519');
const signingKey = keyPair[`${'private'}Key`];
fs.writeFileSync(signingKeyFile, signingKey.export({ format: 'pem', type: 'pkcs8' }));
process.stdout.write(keyPair.publicKey.export({ format: 'der', type: 'spki' }).toString('base64'));
NODE
)"
}

create_smoke_license_keypair
export MMMAIL_LICENSE_PUBLIC_KEY="$SMOKE_LICENSE_PUBLIC_KEY"
export MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE=true
export MMMAIL_BOOTSTRAP_ADMIN_TOKEN="$SMOKE_BOOTSTRAP_ADMIN_TOKEN"

if [[ -z "$active_env" ]]; then
  TEMP_ENV="$(mktemp)"
  active_env="$TEMP_ENV"
  cp .env.example "$active_env"
  sed -i \
    -e 's|replace-with-32-plus-char-random-secret|smoke-jwt-secret-32-bytes-minimum-aa|g' \
    -e 's|replace-with-db-password|mmmail_smoke_password|g' \
    -e 's|replace-with-mysql-root-password|root_smoke_password|g' \
    -e 's|replace-with-redis-password|redis_smoke_password|g' \
    -e 's|SPRING_PROFILES_ACTIVE=local|SPRING_PROFILES_ACTIVE=local,dev|g' \
    -e "s|MMMAIL_FRONTEND_HOST_PORT=3001|MMMAIL_FRONTEND_HOST_PORT=$FRONTEND_PORT|g" \
    -e "s|MMMAIL_BACKEND_HOST_PORT=8080|MMMAIL_BACKEND_HOST_PORT=$BACKEND_PORT|g" \
    -e "s|MMMAIL_MYSQL_HOST_PORT=3306|MMMAIL_MYSQL_HOST_PORT=$MYSQL_PORT|g" \
    -e "s|MMMAIL_REDIS_HOST_PORT=6379|MMMAIL_REDIS_HOST_PORT=$REDIS_PORT|g" \
    -e "s|MMMAIL_NACOS_HOST_PORT=8848|MMMAIL_NACOS_HOST_PORT=$NACOS_PORT|g" \
    -e "s|VITE_SERVICE_BASE_URL=http://localhost:8080|VITE_SERVICE_BASE_URL=http://localhost:$BACKEND_PORT|g" \
    -e "s|MMMAIL_PUBLIC_BASE_URL=http://localhost:3001|MMMAIL_PUBLIC_BASE_URL=http://localhost:$FRONTEND_PORT|g" \
    -e "s|MMMAIL_CORS_ALLOWED_ORIGINS=.*|MMMAIL_CORS_ALLOWED_ORIGINS=http://localhost:$FRONTEND_PORT,http://127.0.0.1:$FRONTEND_PORT|g" \
    -e "s|MMMAIL_BILLING_PROVIDER=.*|MMMAIL_BILLING_PROVIDER=none|g" \
    -e "s|MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE=.*|MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE=true|g" \
    -e "s|MMMAIL_LICENSE_PUBLIC_KEY=.*|MMMAIL_LICENSE_PUBLIC_KEY=$SMOKE_LICENSE_PUBLIC_KEY|g" \
    -e "s|MMMAIL_BOOTSTRAP_ADMIN_TOKEN=.*|MMMAIL_BOOTSTRAP_ADMIN_TOKEN=$SMOKE_BOOTSTRAP_ADMIN_TOKEN|g" \
    "$active_env"
fi

compose() {
  docker compose --project-name "$PROJECT_NAME" --env-file "$active_env" -f "$COMPOSE_FILE" "$@"
}

print_compose_logs() {
  compose logs --tail=160 backend frontend mysql redis >&2 || true
}

wait_http() {
  local url="$1" label="$2"
  for _ in $(seq 1 90); do
    if curl -fsS "$url" >/dev/null 2>&1; then
      echo "[smoke-docker-compose] $label ready"
      return 0
    fi
    sleep 2
  done
  echo "[smoke-docker-compose] $label did not become ready: $url" >&2
  print_compose_logs
  exit 1
}

assert_contains() {
  local url="$1" expected="$2" label="$3"
  local body
  body="$(curl -fsS "$url")"
  if [[ "$body" != *"$expected"* ]]; then
    echo "[smoke-docker-compose] $label did not contain expected text: $expected" >&2
    exit 1
  fi
}

write_smoke_license_file() {
  local org_id="$1"
  LICENSE_UPLOAD_FILE="$(mktemp)"
  node - "$LICENSE_SIGNING_KEY_FILE" "$LICENSE_UPLOAD_FILE" "$org_id" <<'NODE'
const crypto = require('node:crypto');
const fs = require('node:fs');

const [signingKeyFile, uploadFile, orgIdText] = process.argv.slice(2);
if (!/^\d+$/.test(orgIdText)) {
  throw new Error('org id must be unsigned decimal digits');
}
const signingKey = crypto.createPrivateKey(fs.readFileSync(signingKeyFile, 'utf8'));
const now = Date.now();
const header = { alg: 'EdDSA', typ: 'MMMail-License' };
const claimPairs = [
  `"licenseId":${JSON.stringify(`compose-smoke-${orgIdText}-${now}`)}`,
  '"product":"MMMail"',
  `"orgId":${orgIdText}`,
  '"edition":"PRO"',
  '"seats":12',
  '"features":["license.management","billing.admin"]',
  `"issuedAt":${JSON.stringify(new Date(now - 60_000).toISOString())}`,
  `"expiresAt":${JSON.stringify(new Date(now + 86_400_000).toISOString())}`
];
const payloadJson = `{${claimPairs.join(',')}}`;
const encodeText = value => Buffer.from(value).toString('base64url');
const signingInput = `${encodeText(JSON.stringify(header))}.${encodeText(payloadJson)}`;
const signature = crypto.sign(null, Buffer.from(signingInput), signingKey).toString('base64url');
fs.writeFileSync(uploadFile, JSON.stringify({ licenseKey: `${signingInput}.${signature}` }));
NODE
}

register_smoke_user() {
  local email="$1"
  local payload
  local response

  payload="$(node -e '
const [email, key, value] = process.argv.slice(1);
console.log(JSON.stringify({ email, [key]: value, displayName: "Smoke User" }));
' "$email" "password" "Password_123")"
  response="$(curl -fsS \
    -H 'content-type: application/json' \
    -H "X-MMMail-Bootstrap-Token: $SMOKE_BOOTSTRAP_ADMIN_TOKEN" \
    -d "$payload" \
    "http://127.0.0.1:$BACKEND_PORT/api/v2/auth/register")"
  node -e "
const body = JSON.parse(process.argv[1]);
if (body.code !== 0 || !body.data?.accessToken) {
  throw new Error('register smoke did not return an access token');
}
process.stdout.write(body.data.accessToken);
" "$response"
}

create_smoke_org() {
  local access_token="$1"
  local org_name="$2"
  local org_response
  local payload
  payload="$(node -e '
const [name] = process.argv.slice(1);
console.log(JSON.stringify({ name }));
' "$org_name")"
  org_response="$(curl -fsS \
    -H 'content-type: application/json' \
    -H "Authorization: Bearer $access_token" \
    -d "$payload" \
    "http://127.0.0.1:$BACKEND_PORT/api/v1/orgs")"
  node -e "
const body = JSON.parse(process.argv[1]);
if (body.code !== 0 || !body.data?.id) {
  throw new Error('org smoke did not return an org id');
}
process.stdout.write(String(body.data.id));
" "$org_response"
}

assert_initial_license_missing() {
  local access_token="$1"
  local org_id="$2"
  local status_response
  status_response="$(curl -fsS \
    -H "Authorization: Bearer $access_token" \
    -H "X-MMMAIL-ORG-ID: $org_id" \
    "http://127.0.0.1:$BACKEND_PORT/api/v2/billing/license/status")"
  node -e "
const body = JSON.parse(process.argv[1]);
if (body.code !== 0 || body.data?.state !== 'MISSING') {
  throw new Error('license status smoke did not start from MISSING');
}
" "$status_response"
}

upload_smoke_license() {
  local access_token="$1"
  local org_id="$2"
  local upload_response
  write_smoke_license_file "$org_id"
  upload_response="$(curl -fsS \
    -H "Authorization: Bearer $access_token" \
    -H "X-MMMAIL-ORG-ID: $org_id" \
    -F "file=@$LICENSE_UPLOAD_FILE;type=application/json" \
    "http://127.0.0.1:$BACKEND_PORT/api/v2/billing/license/file")"
  node -e "
const body = JSON.parse(process.argv[1]);
if (body.code !== 0 || body.data?.state !== 'ACTIVE' || body.data?.edition !== 'PRO') {
  throw new Error('license file upload smoke did not activate PRO license');
}
const features = body.data?.features || [];
if (!features.includes('license.management') || !features.includes('billing.admin')) {
  throw new Error('license file upload smoke missed expected features');
}
" "$upload_response"
}

assert_auth_and_license_upload() {
  local email="smoke-$(date +%s)-$RANDOM@mmmail.local"
  local org_name="Smoke Org $(date +%s)-$RANDOM"
  local access_token
  local org_id

  access_token="$(register_smoke_user "$email")"
  org_id="$(create_smoke_org "$access_token" "$org_name")"
  assert_initial_license_missing "$access_token" "$org_id"
  upload_smoke_license "$access_token" "$org_id"
}

trap cleanup EXIT

echo "[smoke-docker-compose] starting $COMPOSE_FILE with project $PROJECT_NAME"
compose down -v --remove-orphans >/dev/null 2>&1 || true
ensure_reserved_container_names_available
if ! compose up -d --wait --build; then
  print_compose_logs
  exit 1
fi

wait_http "http://127.0.0.1:$BACKEND_PORT/actuator/health" "backend health"
wait_http "http://127.0.0.1:$FRONTEND_PORT/" "frontend"
assert_contains "http://127.0.0.1:$FRONTEND_PORT/mmmail-runtime-config.js" "http://localhost:$BACKEND_PORT" "frontend runtime config"
assert_auth_and_license_upload

echo "[smoke-docker-compose] compose image stack smoke passed"
