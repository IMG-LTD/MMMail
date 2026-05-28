#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
FRONTEND_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
ROOT_DIR="$(cd "$FRONTEND_DIR/.." && pwd)"
HOST="${MMMAIL_E2E_HOST:-127.0.0.1}"
PORT="${MMMAIL_E2E_PORT:-19527}"
BACKEND_PORT="${MMMAIL_E2E_BACKEND_PORT:-18080}"
API_BASE_URL="${MMMAIL_E2E_API_BASE_URL:-http://127.0.0.1:${BACKEND_PORT}}"

cleanup() {
  node scripts/normalize-generated-types.mjs
}

trap cleanup EXIT
trap 'exit 143' INT TERM

cd "$FRONTEND_DIR"
if [[ "${MMMAIL_E2E_SKIP_DOCKER_SETUP:-0}" != "1" ]]; then
  bash "$ROOT_DIR/scripts/run-tests-docker.sh" e2e --setup-only
fi

VITE_DEVTOOLS_ENABLED=N VITE_SERVICE_BASE_URL="$API_BASE_URL" pnpm build:test
VITE_SERVICE_BASE_URL="$API_BASE_URL" pnpm preview --host "$HOST" --port "$PORT"
