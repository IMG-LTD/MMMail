#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="${MMMAIL_ENV_FILE:-$ROOT_DIR/.env}"
REQUESTED_MODE="${1:-}"

print_usage() {
  printf '%s\n' "Usage: scripts/install.sh [minimal|standard]"
  printf '%s\n' "Set MMMAIL_ENV_FILE=/path/to/.env to use a custom env file."
}

validate_argument_count() {
  if (($# > 1)); then
    print_usage >&2
    exit 1
  fi
}

validate_requested_mode() {
  case "$REQUESTED_MODE" in
    minimal|standard|'')
      ;;
    -h|--help)
      print_usage
      exit 0
      ;;
    *)
      printf '%s\n' "Unknown install mode: $REQUESTED_MODE" >&2
      print_usage >&2
      exit 1
      ;;
  esac
}

has_command() {
  command -v "$1" >/dev/null 2>&1
}

require_command() {
  if ! has_command "$1"; then
    printf '%s\n' "Missing required command: $1" >&2
    exit 1
  fi
}

resolve_env_file_path() {
  case "$ENV_FILE" in
    /*)
      ;;
    *)
      ENV_FILE="$(pwd -P)/$ENV_FILE"
      ;;
  esac
}

read_env_value() {
  local key="$1"
  local line
  local value
  line="$(grep -E "^${key}=" "$ENV_FILE" | tail -n 1 || true)"
  value="${line#*=}"
  value="${value%$'\r'}"
  printf '%s' "$value"
}

require_env_value() {
  local key="$1"
  local value
  value="$(read_env_value "$key")"

  if [[ -z "$value" ]]; then
    printf '%s\n' "$key is missing in $ENV_FILE" >&2
    exit 1
  fi

  if [[ "$value" == replace-with-* ]]; then
    printf '%s\n' "$key still uses placeholder value in $ENV_FILE" >&2
    exit 1
  fi
}

require_env_boolean_equals() {
  local key="$1"
  local expected="$2"
  local value
  value="$(read_env_value "$key")"
  value="$(printf '%s' "$value" | tr '[:upper:]' '[:lower:]')"

  if [[ "$value" != "$expected" ]]; then
    printf '%s\n' "$key must be $expected for this install mode (current: ${value:-missing})" >&2
    exit 1
  fi
}

require_jwt_secret_source() {
  local secret
  local secret_file
  secret="$(read_env_value MMMAIL_JWT_SECRET)"
  secret_file="$(read_env_value MMMAIL_JWT_SECRET_FILE)"

  if [[ -n "$secret" && "$secret" != replace-with-* ]]; then
    return
  fi
  if [[ -n "$secret_file" && "$secret_file" != replace-with-* ]]; then
    return
  fi

  printf '%s\n' "MMMAIL_JWT_SECRET or MMMAIL_JWT_SECRET_FILE is required in $ENV_FILE" >&2
  exit 1
}

ensure_env_file() {
  if [[ -f "$ENV_FILE" ]]; then
    return
  fi

  cp "$ROOT_DIR/.env.example" "$ENV_FILE"
  printf '%s\n' "Created $ENV_FILE from .env.example."
  printf '%s\n' "Edit $ENV_FILE and replace required secrets before running this installer again."
  exit 1
}

select_mode() {
  if [[ "$REQUESTED_MODE" == "minimal" || "$REQUESTED_MODE" == "standard" ]]; then
    printf '%s' "$REQUESTED_MODE"
    return
  fi

  if [[ -t 0 ]]; then
    printf '%s' "Choose install mode [minimal/standard] (minimal): " >&2
    read -r selected_mode
    selected_mode="${selected_mode:-minimal}"
  else
    printf '%s\n' "Install mode is required when stdin is not a TTY." >&2
    printf '%s\n' "Re-run with: bash scripts/install.sh minimal|standard" >&2
    exit 1
  fi

  case "$selected_mode" in
    minimal|standard)
      printf '%s' "$selected_mode"
      ;;
    *)
      printf '%s\n' "Unknown install mode: $selected_mode" >&2
      exit 1
      ;;
  esac
}

check_env_for_mode() {
  local mode="$1"

  require_env_value MMMAIL_AUTH_CSRF_COOKIE_NAME
  require_jwt_secret_source
  require_env_value SPRING_DATASOURCE_USERNAME
  require_env_value SPRING_DATASOURCE_PASSWORD
  require_env_value SPRING_REDIS_PASSWORD
  require_env_value MYSQL_ROOT_PASSWORD
  require_env_value MMMAIL_BOOTSTRAP_ADMIN_TOKEN

  if [[ "$mode" == "minimal" ]]; then
    # Requires MMMAIL_NACOS_ENABLED=false
    require_env_boolean_equals MMMAIL_NACOS_ENABLED false
  else
    # Requires MMMAIL_NACOS_ENABLED=true
    require_env_boolean_equals MMMAIL_NACOS_ENABLED true
    require_env_value NACOS_USERNAME
    require_env_value NACOS_PASSWORD
    require_env_value NACOS_AUTH_TOKEN
    require_env_value NACOS_AUTH_IDENTITY_KEY
    require_env_value NACOS_AUTH_IDENTITY_VALUE
  fi
}

run_compose() {
  local mode="$1"

  cd "$ROOT_DIR"

  if [[ "$mode" == "minimal" ]]; then
    docker compose --env-file "$ENV_FILE" -f docker-compose.minimal.yml up -d --build
  else
    docker compose --env-file "$ENV_FILE" up -d --build
  fi
}

print_success() {
  local mode="$1"

  printf '\n%s\n' "MMMail $mode mode is starting."
  printf '%s\n' "Frontend: http://127.0.0.1:3001"
  printf '%s\n' "Backend health: http://127.0.0.1:8080/actuator/health"
  printf '%s\n' "System health API: http://127.0.0.1:8080/api/v2/system/health"
  printf '%s\n' "Settings UI: http://127.0.0.1:3001/settings"
  printf '%s\n' "Env file: $ENV_FILE"
  printf '%s\n' "Migration status: ./scripts/db-upgrade.sh $ENV_FILE info"
}

main() {
  validate_argument_count "$@"
  validate_requested_mode
  resolve_env_file_path

  local mode
  mode="$(select_mode)"

  ensure_env_file
  require_command docker
  docker compose version >/dev/null

  check_env_for_mode "$mode"
  bash "$ROOT_DIR/scripts/validate-runtime-env.sh" "$ENV_FILE"
  run_compose "$mode"
  print_success "$mode"
}

main "$@"
