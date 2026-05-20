#!/usr/bin/env bash
set -euo pipefail

HOST="${MMMAIL_E2E_HOST:-127.0.0.1}"
PORT="${MMMAIL_E2E_PORT:-19527}"
BACKEND_PORT="${MMMAIL_E2E_BACKEND_PORT:-18080}"
API_BASE_URL="${MMMAIL_E2E_API_BASE_URL:-http://127.0.0.1:${BACKEND_PORT}}"

cleanup() {
  node scripts/normalize-generated-types.mjs
}

trap cleanup EXIT
trap 'exit 143' INT TERM

VITE_DEVTOOLS_ENABLED=N VITE_SERVICE_BASE_URL="$API_BASE_URL" pnpm build:test
VITE_SERVICE_BASE_URL="$API_BASE_URL" pnpm preview --host "$HOST" --port "$PORT"
