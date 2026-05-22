import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { readFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import test from 'node:test';

const root = new URL('../', import.meta.url);
const repoRoot = fileURLToPath(root);

const LEGACY_BRANCH_ALLOWLIST = new Set([
  'master',
  'feature_0.0.1',
  'release/2.0.0',
  'release/v1.0',
  'release/v1.1',
  'release/v1.2',
  'archive/v2-only-pre-cleanup-20260423'
]);

const LEGACY_TAG_PATTERNS = [
  /^baseline\//,
  /^v\d+\.\d+\.\d+(?:-rc\.\d+)?$/,
  /^v\d+\.\d+\.\d+-public$/,
  /^v\d+\.\d+\.\d+-rc\d+$/,
  /^v\d+\.\d+\.\d+-shipping-clean$/
];

const ACTIVE_BRANCH_PATTERNS = [
  /^main$/,
  /^acceptance\/[a-z0-9._-]+-v\d+\.\d+-[a-z0-9._-]+$/,
  /^release\/\d+\.\d+(?:\.\d+)?$/,
  /^release\/v\d+\.\d+(?:\.\d+)?$/,
  /^fix\/[a-z0-9._-]+$/,
  /^chore\/[a-z0-9._-]+$/,
  /^dependabot\//,
  /^archive\/[a-z0-9._-]+$/
];

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

function gitLines(args) {
  return execFileSync('git', args, { cwd: repoRoot, encoding: 'utf8' })
    .trim()
    .split('\n')
    .filter(Boolean);
}

function listLocalBranches() {
  return gitLines(['for-each-ref', '--format=%(refname:short)', 'refs/heads']);
}

function listTags() {
  return gitLines(['for-each-ref', '--format=%(refname:short)', 'refs/tags']);
}

function isAllowedBranch(branch) {
  if (LEGACY_BRANCH_ALLOWLIST.has(branch)) {
    return true;
  }
  return ACTIVE_BRANCH_PATTERNS.some(pattern => pattern.test(branch));
}

function isAllowedTag(tag) {
  return LEGACY_TAG_PATTERNS.some(pattern => pattern.test(tag));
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

test('local branch inventory matches the policy grammar plus legacy allowlist', () => {
  const branches = listLocalBranches();
  const violations = branches.filter(branch => !isAllowedBranch(branch));
  assert.deepEqual(
    violations,
    [],
    `unexpected local branches: ${violations.join(', ')} (extend legacyBranchAllowlist or rename to match policy grammar)`
  );
});

test('tag inventory only carries version channels named by the policy', () => {
  const tags = listTags();
  const violations = tags.filter(tag => !isAllowedTag(tag));
  assert.deepEqual(
    violations,
    [],
    `unexpected tags: ${violations.join(', ')} (extend LEGACY_TAG_PATTERNS only with documented release channels)`
  );
});
