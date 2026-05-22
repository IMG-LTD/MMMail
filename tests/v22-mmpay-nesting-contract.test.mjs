import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

async function read(path) {
  return readFile(new URL(path, root), 'utf8');
}

function exists(path) {
  return existsSync(new URL(path, root));
}

test('v2.2 keeps MMPay as a sibling repository instead of a MMMail subtree', async () => {
  const [agents, gitIgnore, backendPom, compose, minimalCompose] = await Promise.all([
    read('AGENTS.md'),
    read('.gitignore'),
    read('backend/pom.xml'),
    read('docker-compose.yml'),
    read('docker-compose.minimal.yml')
  ]);
  const gitmodules = exists('.gitmodules') ? await read('.gitmodules') : '';

  assert.match(gitIgnore, /^MMPay\/$/m);
  assert.equal(exists('MMPay'), false, 'MMMail/MMPay must not exist');
  assert.equal(exists('external/MMPay'), false, 'MMMail/external/MMPay must not exist');
  assert.doesNotMatch(gitmodules, /MMPay|mmpay/i);
  assert.doesNotMatch(backendPom, /MMPay|mmpay/i);
  assert.doesNotMatch(`${compose}\n${minimalCompose}`, /\.\.\/MMPay|\.\.\/mmpay/i);
  assert.match(agents, /MMPay.*同级/);
  assert.match(agents, /不允许新增 `MMMail\/MMPay`/);
  assert.match(agents, /不得误嵌到 MMMail 工作树内/);
});
