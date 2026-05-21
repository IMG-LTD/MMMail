import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

test('local agent rules require governed branch, version, release, and change budgets', async () => {
  const [agents, policy] = await Promise.all([
    read('AGENTS.md'),
    read('docs/release/version-branch-governance.md')
  ]);

  assert.match(agents, /docs\/release\/version-branch-governance\.md/);
  assert.match(agents, /未经用户明确要求.*不得创建.*分支/);
  assert.match(agents, /未经用户明确要求.*不得创建.*tag/);
  assert.match(agents, /每个版本只能有一个 primary objective/);
  assert.match(agents, /不得删除.*Dependabot.*分支/);

  assert.match(policy, /acceptance\/<product>-v<major>\.<minor>-<purpose>/);
  assert.match(policy, /release\/<major>\.<minor>/);
  assert.match(policy, /vX\.Y\.Z-rc\.N/);
  assert.match(policy, /vX\.Y\.Z-public/);
  assert.match(policy, /vX\.Y\.Z\b/);
  assert.match(policy, /Patch.*不得新增用户可见功能/);
  assert.match(policy, /Minor.*一个 primary objective/);
  assert.match(policy, /Full GA.*external evidence verifier/);
  assert.match(policy, /git push origin --delete <branch>/);
  assert.match(policy, /merged into origin\/main/);
  assert.doesNotMatch(policy, /git push origin --delete --all/);
});
