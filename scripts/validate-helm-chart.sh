#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
CHART_DIR="$ROOT_DIR/helm/mmmail"
EXISTING_SECRET_VALUES="$CHART_DIR/ci/values-existing-secret.yaml"
MANAGED_RUNTIME_VALUES="$CHART_DIR/ci/values-secret-create.yaml"
NO_SECRET_VALUES="$CHART_DIR/ci/values-no-secret.yaml"

if ! command -v helm >/dev/null 2>&1; then
  echo "helm is required for DEP-01 validation. Install Helm 3 before running this gate." >&2
  exit 1
fi

default_rendered="$(mktemp)"
existing_secret_rendered="$(mktemp)"
managed_runtime_rendered="$(mktemp)"
no_secret_output="$(mktemp)"
trap 'rm -f "$default_rendered" "$existing_secret_rendered" "$managed_runtime_rendered" "$no_secret_output"' EXIT

assert_contains() {
  local file="$1" expected="$2"
  if ! grep -Fq "$expected" "$file"; then
    echo "helm render missing expected text: $expected" >&2
    exit 1
  fi
}

assert_not_contains() {
  local file="$1" unexpected="$2"
  if grep -Fq "$unexpected" "$file"; then
    echo "helm render contains forbidden text: $unexpected" >&2
    exit 1
  fi
}

helm lint "$CHART_DIR" -f "$MANAGED_RUNTIME_VALUES"
helm template mmmail "$CHART_DIR" -f "$MANAGED_RUNTIME_VALUES" >"$default_rendered"
helm template mmmail-existing "$CHART_DIR" -f "$EXISTING_SECRET_VALUES" >"$existing_secret_rendered"
helm template mmmail-managed "$CHART_DIR" -f "$MANAGED_RUNTIME_VALUES" >"$managed_runtime_rendered"

# Negative case: the chart must fail fast when no secret is resolvable.
if helm template mmmail-no-secret "$CHART_DIR" -f "$NO_SECRET_VALUES" >"$no_secret_output" 2>&1; then
  echo "helm template should have failed with values-no-secret.yaml but rendered successfully" >&2
  exit 1
fi
if ! grep -q 'requires values.secrets.existingSecret to name a pre-provisioned secret' "$no_secret_output"; then
  echo "helm template negative render did not surface the expected assertSecretsResolvable error" >&2
  cat "$no_secret_output" >&2
  exit 1
fi

assert_contains "$default_rendered" 'app.kubernetes.io/component: backend'
assert_contains "$default_rendered" 'app.kubernetes.io/component: frontend-admin'
assert_contains "$default_rendered" 'kind: Deployment'
assert_contains "$default_rendered" 'livenessProbe:'
assert_contains "$default_rendered" 'readinessProbe:'
assert_contains "$default_rendered" 'secretKeyRef:'
assert_contains "$existing_secret_rendered" 'name: mmmail-runtime-existing'
assert_not_contains "$existing_secret_rendered" 'kind: Secret'
assert_contains "$managed_runtime_rendered" 'kind: Secret'
assert_contains "$managed_runtime_rendered" 'kind: PersistentVolumeClaim'
assert_contains "$managed_runtime_rendered" 'kind: Ingress'
assert_contains "$managed_runtime_rendered" 'path: "/api"'
assert_contains "$managed_runtime_rendered" 'path: "/ws/notifications"'
assert_contains "$managed_runtime_rendered" 'path: "/ws/collab"'

assert_not_contains "$default_rendered" 'frontend-v2'
assert_not_contains "$existing_secret_rendered" 'frontend-v2'
assert_not_contains "$managed_runtime_rendered" 'frontend-v2'
