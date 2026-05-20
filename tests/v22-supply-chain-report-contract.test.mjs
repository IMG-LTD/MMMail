import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { readFile, rm } from "node:fs/promises";
import { tmpdir } from "node:os";
import { join } from "node:path";
import test from "node:test";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";

const root = new URL("../", import.meta.url);
const rootPath = fileURLToPath(root);
const execFileAsync = promisify(execFile);

async function read(path) {
  return readFile(new URL(path, root), "utf8");
}

test("v2.2 supply chain SBOM and license report are generated and gated", async () => {
  const [script, releaseGate, validateLocal, ciWorkflow] = await Promise.all([
    read("scripts/generate-sbom-license-report.mjs"),
    read("scripts/release-gate.sh"),
    read("scripts/validate-local.sh"),
    read(".github/workflows/ci.yml"),
  ]);

  assert.match(script, /CycloneDX/);
  assert.match(script, /dependency-license-report\.json/);
  assert.match(releaseGate, /step_sbom_license/);
  assert.match(releaseGate, /sbom-license/);
  assert.match(validateLocal, /generate-sbom-license-report\.mjs/);
  assert.match(ciWorkflow, /Generate SBOM and dependency license report/);
  assert.match(ciWorkflow, /actions\/upload-artifact@v7/);
});

test("v2.2 supply chain report script writes CycloneDX and dependency license artifacts", async () => {
  const reportDir = join(tmpdir(), `mmmail-supply-chain-contract-${process.pid}`);

  try {
    await execFileAsync("node", ["scripts/generate-sbom-license-report.mjs"], {
      cwd: rootPath,
      maxBuffer: 10 * 1024 * 1024,
      env: { ...process.env, MMMAIL_SUPPLY_CHAIN_REPORT_DIR: reportDir },
    });
    const [sbom, licenseReport] = await Promise.all([
      readFile(join(reportDir, "mmmail-sbom.cdx.json"), "utf8"),
      readFile(join(reportDir, "dependency-license-report.json"), "utf8"),
    ]);
    const parsedSbom = JSON.parse(sbom);
    const parsedLicenseReport = JSON.parse(licenseReport);

    assert.equal(parsedSbom.bomFormat, "CycloneDX");
    assert.equal(parsedSbom.specVersion, "1.5");
    assert.ok(
      parsedSbom.components.some((component) => component.name === "mmmail-frontend-admin"),
    );
    assert.ok(parsedLicenseReport.components.length > 0);
  } finally {
    await rm(reportDir, { recursive: true, force: true });
  }
});
