import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const root = new URL("../", import.meta.url);

async function read(relativePath) {
  return readFile(new URL(relativePath, root), "utf8");
}

test("v2.2 docker smoke covers minimal and standard compose stacks", async () => {
  const [releaseGate, validateLocal, ciWorkflow] = await Promise.all([
    read("scripts/release-gate.sh"),
    read("scripts/validate-local.sh"),
    read(".github/workflows/ci.yml")
  ]);

  for (const source of [releaseGate, validateLocal, ciWorkflow]) {
    assert.match(source, /MMMAIL_SMOKE_COMPOSE_FILE=docker-compose\.yml/);
    assert.match(source, /MMMAIL_SMOKE_PROJECT_NAME=mmmail-smoke-standard/);
    assert.match(source, /MMMAIL_SMOKE_NACOS_PORT=18849/);
  }

  assert.match(releaseGate, /compose-image-smoke-minimal/);
  assert.match(releaseGate, /compose-image-smoke-standard/);
  assert.match(validateLocal, /compose image smoke \(minimal\)/);
  assert.match(validateLocal, /compose image smoke \(standard\)/);
  assert.match(ciWorkflow, /Run minimal compose image smoke/);
  assert.match(ciWorkflow, /Run standard compose image smoke/);
});
