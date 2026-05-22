import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import test from 'node:test';

const root = fileURLToPath(new URL('../', import.meta.url));
const HARNESS = `
source "${root}/scripts/lib/db-common.sh"
load_env_file "$1"
`;

function runHarness(envContent) {
  const dir = mkdtempSync(join(tmpdir(), 'mmmail-env-safety-'));
  const envPath = join(dir, '.env');
  writeFileSync(envPath, envContent);
  try {
    const output = execFileSync(
      'bash',
      ['-c', HARNESS + '\nprintf "MMMAIL_TEST_VALUE=%s\\n" "${MMMAIL_TEST_VALUE:-<unset>}"', '--', envPath],
      { encoding: 'utf8' }
    );
    return { ok: true, output };
  } catch (error) {
    return { ok: false, output: String(error.stderr || error.stdout || error.message) };
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
}

test('env loader keeps literal shell metacharacters in values', () => {
  const result = runHarness('MMMAIL_TEST_VALUE=replace-with-$RANDOM-not-evaluated\n');
  assert.equal(result.ok, true, result.output);
  assert.match(result.output, /MMMAIL_TEST_VALUE=replace-with-\$RANDOM-not-evaluated/);
});

test('env loader keeps literal command substitution intact', () => {
  const result = runHarness('MMMAIL_TEST_VALUE=do-not-$(rm -rf /tmp/never)-run\n');
  assert.equal(result.ok, true, result.output);
  assert.match(result.output, /MMMAIL_TEST_VALUE=do-not-\$\(rm -rf \/tmp\/never\)-run/);
});

test('env loader rejects CRLF line endings', () => {
  const result = runHarness('MMMAIL_TEST_VALUE=hello\r\nOTHER=ok\n');
  assert.equal(result.ok, false);
  assert.match(result.output, /has CRLF/);
});

test('env loader strips an export prefix', () => {
  const result = runHarness('export MMMAIL_TEST_VALUE=exported-ok\n');
  assert.equal(result.ok, true, result.output);
  assert.match(result.output, /MMMAIL_TEST_VALUE=exported-ok/);
});

test('env loader unwraps a surrounding double-quote pair without evaluation', () => {
  const result = runHarness('MMMAIL_TEST_VALUE="quoted-value-with-$DOLLAR"\n');
  assert.equal(result.ok, true, result.output);
  assert.match(result.output, /MMMAIL_TEST_VALUE=quoted-value-with-\$DOLLAR/);
});

test('env loader unwraps a surrounding single-quote pair without evaluation', () => {
  const result = runHarness("MMMAIL_TEST_VALUE='single-quoted-$value'\n");
  assert.equal(result.ok, true, result.output);
  assert.match(result.output, /MMMAIL_TEST_VALUE=single-quoted-\$value/);
});

test('env loader tolerates a single space around the equals sign', () => {
  const result = runHarness('MMMAIL_TEST_VALUE = padded-with-spaces\n');
  assert.equal(result.ok, true, result.output);
  assert.match(result.output, /MMMAIL_TEST_VALUE=padded-with-spaces/);
});

test('env loader rejects keys that are not valid identifiers', () => {
  const result = runHarness('1NVALID-KEY=oops\n');
  assert.equal(result.ok, false);
  assert.match(result.output, /invalid env variable name/);
});
