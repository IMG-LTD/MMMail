import assert from "node:assert/strict";
import { existsSync } from "node:fs";
import { readFile } from "node:fs/promises";
import test from "node:test";

const root = new URL("../", import.meta.url);

async function read(path) {
  return readFile(new URL(path, root), "utf8");
}

function exists(path) {
  return existsSync(new URL(path, root));
}

test("v2.2 Helm chart exposes the required deployment files", () => {
  for (const path of [
    "helm/mmmail/Chart.yaml",
    "helm/mmmail/values.yaml",
    "helm/mmmail/templates/_helpers.tpl",
    "helm/mmmail/templates/NOTES.txt",
    "helm/mmmail/templates/backend-configmap.yaml",
    "helm/mmmail/templates/backend-deployment.yaml",
    "helm/mmmail/templates/backend-secret.yaml",
    "helm/mmmail/templates/backend-service.yaml",
    "helm/mmmail/templates/frontend-deployment.yaml",
    "helm/mmmail/templates/frontend-service.yaml",
    "helm/mmmail/templates/ingress.yaml",
    "helm/mmmail/ci/values-existing-secret.yaml",
    "helm/mmmail/ci/values-secret-create.yaml",
    "helm/mmmail/ci/values-no-secret.yaml",
    "docs/ops/helm.md",
    "scripts/validate-helm-chart.sh",
  ]) {
    assert.equal(exists(path), true, `${path} must exist`);
  }
});

test("v2.2 Helm values cover commercial and enterprise self-hosting knobs", async () => {
  const values = await read("helm/mmmail/values.yaml");

  for (const term of [
    "frontend-admin",
    "license",
    "billing",
    "oidc",
    "auditExport",
    "otel",
    "externalDatabase",
    "externalRedis",
    "existingSecret",
    "secretKeys",
  ]) {
    assert.match(values, new RegExp(term), `values.yaml must include ${term}`);
  }

  assert.doesNotMatch(values, /frontend-v2/);
  assert.doesNotMatch(values, /replace-with-/);
  assert.doesNotMatch(values, /MMMAIL_BILLING_WEBHOOK_SECRET:\s*['"][^'"]+/);
  assert.doesNotMatch(values, /MMMAIL_LICENSE_PUBLIC_KEY:\s*['"][^'"]+/);
  assert.doesNotMatch(values, /MMMAIL_BOOTSTRAP_ADMIN_TOKEN:\s*['"][^'"]+/);
  assert.match(values, /springProfilesActive:\s*prod/);
  assert.match(values, /webSocket:/);
  assert.match(values, /\/ws\/notifications/);
  assert.match(values, /\/ws\/collab/);
});

test("v2.2 Helm templates publish backend and frontend-admin only", async () => {
  const templatePaths = [
    "helm/mmmail/templates/backend-configmap.yaml",
    "helm/mmmail/templates/backend-deployment.yaml",
    "helm/mmmail/templates/backend-secret.yaml",
    "helm/mmmail/templates/backend-service.yaml",
    "helm/mmmail/templates/frontend-deployment.yaml",
    "helm/mmmail/templates/frontend-service.yaml",
    "helm/mmmail/templates/ingress.yaml",
  ];
  const templates = (await Promise.all(templatePaths.map(read))).join("\n");

  assert.match(templates, /MMMAIL_BILLING_PROVIDER/);
  assert.match(templates, /MMMAIL_LICENSE_PUBLIC_KEY/);
  assert.match(templates, /MMMAIL_BOOTSTRAP_ADMIN_TOKEN/);
  assert.match(templates, /MMMAIL_OIDC_ENABLED/);
  assert.match(templates, /MMMAIL_AUDIT_EXPORT_ENABLED/);
  assert.match(templates, /OTEL_EXPORTER_OTLP_ENDPOINT/);
  assert.match(templates, /VITE_SERVICE_BASE_URL/);
  assert.match(templates, /ingress\.webSocket\.paths/);
  assert.match(templates, /mmmail\.backendName/);
  assert.match(templates, /secretKeyRef/);
  assert.match(templates, /frontend-admin/);
  assert.match(templates, /assertSecretsResolvable/);
  assert.match(templates, /\.Values\.nacos\.enabled/);
  assert.match(templates, /initialDelaySeconds:\s*90/);
  assert.match(templates, /initialDelaySeconds:\s*15/);
  assert.doesNotMatch(templates, /VITE_API_BASE_URL/);
  assert.doesNotMatch(templates, /frontend-v2/);
  assert.doesNotMatch(templates, /MMMAIL_NACOS_ENABLED:\s*"false"/);
});

test("v2.2 Helm validation is wired into local, release, CI, and spec gates", async () => {
  const [script, validateLocal, releaseGate, ciWorkflow, spec] = await Promise.all([
    read("scripts/validate-helm-chart.sh"),
    read("scripts/validate-local.sh"),
    read("scripts/release-gate.sh"),
    read(".github/workflows/ci.yml"),
    read("docs/v22-open-source-commercial-spec.md"),
  ]);

  assert.match(script, /helm lint/);
  assert.match(script, /helm template/);
  assert.match(script, /values-existing-secret\.yaml/);
  assert.match(script, /values-secret-create\.yaml/);
  assert.match(script, /PersistentVolumeClaim/);
  assert.match(script, /kind: Secret/);
  assert.match(script, /kind: Ingress/);
  assert.match(script, /frontend-v2/);
  assert.match(validateLocal, /validate-helm-chart\.sh/);
  assert.match(releaseGate, /step_helm_lint/);
  assert.match(releaseGate, /helm-lint/);
  assert.match(ciWorkflow, /Setup Helm/);
  assert.match(spec, /DEP-01/);
  assert.match(spec, /Helm chart/);
});
