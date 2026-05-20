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
PROJECT_NAME="${MMMAIL_SMOKE_PROJECT_NAME:-mmmail-smoke}"
TEMP_ENV=""

cleanup() {
  local rc=$?
  docker compose --project-name "$PROJECT_NAME" --env-file "$active_env" -f "$COMPOSE_FILE" down -v --remove-orphans >/dev/null 2>&1 || true
  if [[ -n "$TEMP_ENV" ]]; then
    rm -f "$TEMP_ENV"
  fi
  return "$rc"
}

active_env="${ENV_FILE:-}"
require_docker_access

ensure_reserved_container_names_available() {
  local container_name
  for container_name in mmmail-mysql mmmail-redis mmmail-backend mmmail-frontend; do
    if docker ps -a --format '{{.Names}}' | grep -Fxq "$container_name"; then
      echo "[smoke-docker-compose] reserved container already exists: $container_name" >&2
      exit 1
    fi
  done
}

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
    -e "s|VITE_SERVICE_BASE_URL=http://localhost:8080|VITE_SERVICE_BASE_URL=http://localhost:$BACKEND_PORT|g" \
    -e "s|MMMAIL_PUBLIC_BASE_URL=http://localhost:3001|MMMAIL_PUBLIC_BASE_URL=http://localhost:$FRONTEND_PORT|g" \
    -e "s|MMMAIL_CORS_ALLOWED_ORIGINS=.*|MMMAIL_CORS_ALLOWED_ORIGINS=http://localhost:$FRONTEND_PORT,http://127.0.0.1:$FRONTEND_PORT|g" \
    "$active_env"
fi

compose() {
  docker compose --project-name "$PROJECT_NAME" --env-file "$active_env" -f "$COMPOSE_FILE" "$@"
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
  compose logs --tail=120 backend frontend >&2 || true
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

assert_auth_register() {
  local email="smoke-$(date +%s)-$RANDOM@mmmail.local"
  local payload
  local response
  payload="$(node -e '
const [email, key, value] = process.argv.slice(1);
console.log(JSON.stringify({ email, [key]: value, displayName: "Smoke User" }));
' "$email" "password" "Password_123")"
  response="$(curl -fsS \
    -H 'content-type: application/json' \
    -d "$payload" \
    "http://127.0.0.1:$BACKEND_PORT/api/v2/auth/register")"
  node -e "
const body = JSON.parse(process.argv[1]);
if (body.code !== 0 || !body.data?.accessToken) {
  throw new Error('register smoke did not return an access token');
}
" "$response"
}

trap cleanup EXIT

echo "[smoke-docker-compose] starting $COMPOSE_FILE with project $PROJECT_NAME"
ensure_reserved_container_names_available
compose down -v --remove-orphans >/dev/null 2>&1 || true
compose up -d --wait --build

wait_http "http://127.0.0.1:$BACKEND_PORT/actuator/health" "backend health"
wait_http "http://127.0.0.1:$FRONTEND_PORT/" "frontend"
assert_contains "http://127.0.0.1:$FRONTEND_PORT/mmmail-runtime-config.js" "http://localhost:$BACKEND_PORT" "frontend runtime config"
assert_auth_register

echo "[smoke-docker-compose] compose image stack smoke passed"
