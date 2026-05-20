import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile, readdir } from 'node:fs/promises';

const root = new URL('../', import.meta.url);
const iconPrefixes = new Set([
  'ant-design',
  'heroicons',
  'icon-park-outline',
  'majesticons',
  'material-symbols',
  'mdi',
  'ph'
]);
const iconLiteralPattern = /\b([a-z0-9-]+:[a-z0-9_.-]+)\b/g;
const invalidRuntimeMdiLiteralPattern = /\bicon\s*:\s*['"`]mdi-[a-z0-9-]+['"`]/;

test('runtime iconify icons are registered offline for release-gate e2e', async () => {
  const [iconifyPlugin, offlineIcons, env, ...sources] = await Promise.all([
    read('src/plugins/iconify.ts'),
    read('src/plugins/iconify-offline-icons.ts'),
    read('.env'),
    ...(await sourceFiles('src')).map(read)
  ]);
  const icons = collectIconLiterals([env, ...sources]);

  assert.match(iconifyPlugin, /addIcon/);
  assert.match(iconifyPlugin, /OFFLINE_ICON_DATA/);
  assert.doesNotMatch(sources.join('\n'), invalidRuntimeMdiLiteralPattern);
  assert.ok(icons.size > 20, 'source icon coverage should include route, shell, and action icons');

  for (const icon of icons) {
    assert.match(offlineIcons, new RegExp(`${escapeRegExp(icon)}['"]?:`), `${icon} must be registered offline`);
  }
});

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

async function sourceFiles(relativeDir) {
  const entries = await readdir(new URL(relativeDir, root), { withFileTypes: true });
  const files = [];
  for (const entry of entries) {
    const child = `${relativeDir}/${entry.name}`;
    if (entry.isDirectory()) files.push(...(await sourceFiles(child)));
    if (entry.isFile() && isSourceFile(child) && child !== 'src/plugins/iconify-offline-icons.ts') files.push(child);
  }
  return files;
}

function isSourceFile(file) {
  return /\.(json|ts|vue)$/.test(file);
}

function collectIconLiterals(sources) {
  const icons = new Set();
  for (const source of sources) {
    for (const match of source.matchAll(iconLiteralPattern)) {
      if (iconPrefixes.has(match[1].split(':')[0])) icons.add(match[1]);
    }
  }
  return icons;
}

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}
