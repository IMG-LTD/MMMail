#!/usr/bin/env bash
set -euo pipefail

# Smoke-restore drill: take a fresh backup, restore it into a SCRATCH MySQL
# container, compare a small per-table row-count summary against the live
# database, then tear the scratch container down. Never touches the live
# datasource beyond reading row counts.
#
# Status: standalone helper. CI wire-in is deliberately deferred to a follow-up
# ops minor — this script lets operators run the drill manually so the next CI
# task only needs to add a workflow step around it.
#
# Usage:
#   ./scripts/smoke-restore.sh [.env-file]

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

ENV_FILE="${1:-.env}"
BACKUP_DIR_BASE="${MMMAIL_SMOKE_RESTORE_BACKUP_DIR:-$ROOT_DIR/backups/smoke-restore-$(date +%Y%m%d-%H%M%S)}"
SCRATCH_NAME="${MMMAIL_SMOKE_RESTORE_CONTAINER:-mmmail-smoke-restore-$$}"
TABLE_ALLOWLIST="${MMMAIL_SMOKE_RESTORE_TABLES:-user_account,org_workspace,mail_message,drive_item}"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "env file not found: $ENV_FILE" >&2
  exit 1
fi

if ! command -v docker >/dev/null 2>&1; then
  echo "docker is required for smoke-restore" >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1; then
  echo "docker daemon is unavailable" >&2
  exit 1
fi

source "$ROOT_DIR/scripts/lib/db-common.sh"
load_env_file "$ENV_FILE"
require_datasource_env
parse_mysql_jdbc_url "$SPRING_DATASOURCE_URL"
require_mysql_client_support

cleanup() {
  echo "[smoke-restore] tearing down $SCRATCH_NAME"
  docker rm -f "$SCRATCH_NAME" >/dev/null 2>&1 || true
}
trap cleanup EXIT

echo "[smoke-restore] taking backup -> $BACKUP_DIR_BASE"
bash "$ROOT_DIR/scripts/db-backup.sh" "$ENV_FILE" "$BACKUP_DIR_BASE" >/dev/null

SCRATCH_ROOT_PW="mmmail-smoke-restore-$(date +%s%N)-pw"
echo "[smoke-restore] booting scratch mysql container $SCRATCH_NAME"
docker run --rm -d \
  --name "$SCRATCH_NAME" \
  -e MYSQL_ROOT_PASSWORD="$SCRATCH_ROOT_PW" \
  -e MYSQL_DATABASE="$DB_NAME" \
  -p 0:3306 \
  mysql:8.4 >/dev/null

SCRATCH_PORT="$(docker inspect -f '{{(index (index .NetworkSettings.Ports "3306/tcp") 0).HostPort}}' "$SCRATCH_NAME")"

echo "[smoke-restore] waiting for scratch mysql at host port $SCRATCH_PORT"
for _ in $(seq 1 60); do
  if docker exec "$SCRATCH_NAME" mysqladmin -uroot -p"$SCRATCH_ROOT_PW" ping >/dev/null 2>&1; then
    break
  fi
  sleep 2
done

echo "[smoke-restore] restoring backup into scratch"
docker exec -i "$SCRATCH_NAME" mysql -uroot -p"$SCRATCH_ROOT_PW" "$DB_NAME" < "$BACKUP_DIR_BASE/database.sql"

mismatch_count=0
IFS=',' read -ra TABLES <<<"$TABLE_ALLOWLIST"
for table in "${TABLES[@]}"; do
  live_count="$(mysql_cli -N -B -e "select count(*) from \`${table}\`" 2>/dev/null || echo "missing")"
  scratch_count="$(docker exec "$SCRATCH_NAME" mysql -N -B -uroot -p"$SCRATCH_ROOT_PW" "$DB_NAME" -e "select count(*) from \`${table}\`" 2>/dev/null || echo "missing")"
  if [[ "$live_count" == "$scratch_count" ]]; then
    printf '  ✓ %-30s live=%s scratch=%s\n' "$table" "$live_count" "$scratch_count"
  else
    printf '  ✗ %-30s live=%s scratch=%s\n' "$table" "$live_count" "$scratch_count" >&2
    mismatch_count=$((mismatch_count + 1))
  fi
done

if (( mismatch_count > 0 )); then
  echo "[smoke-restore] FAILED: $mismatch_count table(s) differ between live and restored DB" >&2
  exit 1
fi

echo "[smoke-restore] OK: $BACKUP_DIR_BASE restores into a scratch MySQL with matching row counts on ${#TABLES[@]} tables."
