import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

function assertLocaleSectionKey(source, section, key) {
  const pageBody = extractLocalTopLevelObjectProperty(source, 'page');
  const sectionBody = extractTopLevelObjectProperty(pageBody, section);

  assert.match(sectionBody, new RegExp(`\\b${key}:\\s*'[^']+'`), `missing locale key page.${section}.${key}`);
}

function assertLocaleSectionKeys(source, section, keys) {
  for (const key of keys) {
    assertLocaleSectionKey(source, section, key);
  }
}

function assertTranslationUses(source, namespace, keys) {
  for (const key of keys) {
    assert.match(source, new RegExp(`\\$t\\('page\\.${namespace}\\.${key}'\\)`));
  }
}

function assertZhTwPageSectionInheritance(source, section) {
  const pageBody = extractLocalTopLevelObjectProperty(source, 'page');
  const inheritsPage = hasTopLevelEntry(pageBody, /^\s*\.\.\.zhCN\.page\b/);
  const hasSection = hasTopLevelEntry(pageBody, new RegExp(`^\\s*${section}:\\s*`));
  const inheritsSection = hasTopLevelEntry(pageBody, new RegExp(`^\\s*${section}:\\s*zhCN\\.page\\.${section}\\b`));

  if (hasSection) {
    assert.ok(inheritsSection, `zh-TW page.${section} must inherit zhCN.page.${section}`);
    return;
  }

  assert.ok(inheritsPage, `missing zh-TW page.${section} inheritance`);
}

function assertSearchModuleOptionI18n(source, routeKeys) {
  const optionsBody = extractConstArrayBody(source, 'MODULE_OPTIONS');
  const mapBody = extractModuleOptionsMapBody(source);

  for (const routeKey of routeKeys) {
    assert.match(optionsBody, new RegExp(`labelKey:\\s*['"\`]${escapeRegExp(routeKey)}['"\`]`));
  }

  assert.match(mapBody, /label:\s*\$t\(\s*item\.labelKey(?:\s*,[^)]*)?\s*\)/);
  assert.match(mapBody, /value:\s*item\.value/);
  assert.match(source, /\bmoduleLabel\b[\s\S]*moduleOptions\.value\.find/);
  assert.doesNotMatch(source, /\bmoduleLabel\b[\s\S]*MODULE_OPTIONS\.find/);
}

function assertOptionValues(source, values) {
  for (const value of values) {
    assert.match(source, new RegExp(`value:\\s*['"\`]${escapeRegExp(value)}['"\`]`));
  }
}

function extractConstArrayBody(source, name) {
  const match = new RegExp(`\\bconst\\s+${name}\\s*=\\s*\\[`).exec(source);

  assert.ok(match, `missing ${name} array`);

  const openIndex = source.indexOf('[', match.index);

  return extractDelimitedBody(source, openIndex, '[', ']');
}

function extractModuleOptionsMapBody(source) {
  const match = /\bmoduleOptions\b[\s\S]*?MODULE_OPTIONS\.map\(\s*item\s*=>\s*\(?\s*\{/.exec(source);

  assert.ok(match, 'moduleOptions must be generated from MODULE_OPTIONS.map(item => ({ ... }))');

  const openIndex = match.index + match[0].lastIndexOf('{');

  return extractObjectBody(source, openIndex);
}

function extractLocalTopLevelObjectProperty(source, property) {
  return extractTopLevelObjectProperty(extractLocalObjectBody(source), property);
}

function extractLocalObjectBody(source) {
  const match = /const\s+local\b[^=]*=\s*\{/.exec(source);

  assert.ok(match, 'missing locale const local object');

  const openIndex = match.index + match[0].lastIndexOf('{');

  return extractObjectBody(source, openIndex);
}

function extractTopLevelObjectProperty(source, property) {
  const openIndex = findTopLevelObjectOpenIndex(source, property);

  assert.notEqual(openIndex, -1, `missing locale section ${property}`);

  return extractObjectBody(source, openIndex);
}

function findTopLevelObjectOpenIndex(source, property) {
  const pattern = new RegExp(`^\\s*${property}:\\s*\\{`);
  const match = findTopLevelMatch(source, pattern);

  return match ? match.index + match.text.lastIndexOf('{') : -1;
}

function hasTopLevelEntry(source, pattern) {
  return Boolean(findTopLevelMatch(source, pattern));
}

function findTopLevelMatch(source, pattern) {
  let depth = 0;
  let quote = '';
  let escaped = false;

  for (let index = 0; index < source.length; index += 1) {
    const char = source[index];

    if (quote) {
      ({ quote, escaped } = nextQuoteState(char, quote, escaped));
      continue;
    }

    if (char === "'" || char === '"' || char === '`') quote = char;
    else if (char === '{') depth += 1;
    else if (char === '}') depth -= 1;
    else if (depth === 0) {
      const match = pattern.exec(source.slice(index));
      if (match) return { index, text: match[0] };
    }
  }

  return null;
}

function extractObjectBody(source, openIndex) {
  return extractDelimitedBody(source, openIndex, '{', '}');
}

function extractDelimitedBody(source, openIndex, openChar, closeChar) {
  let depth = 0;
  let quote = '';
  let escaped = false;

  for (let index = openIndex; index < source.length; index += 1) {
    const char = source[index];

    if (quote) {
      ({ quote, escaped } = nextQuoteState(char, quote, escaped));
      continue;
    }

    if (char === "'" || char === '"' || char === '`') {
      quote = char;
    } else if (char === openChar) {
      depth += 1;
    } else if (char === closeChar) {
      depth -= 1;
      if (depth === 0) {
        return source.slice(openIndex + 1, index);
      }
    }
  }

  assert.fail(`unclosed ${openChar}${closeChar} block`);
}

function nextQuoteState(char, quote, escaped) {
  if (escaped) return { quote, escaped: false };
  if (char === '\\') return { quote, escaped: true };
  if (char === quote) return { quote: '', escaped: false };

  return { quote, escaped: false };
}

function escapeRegExp(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

test('v2.3 frontend admin shell exposes a stable main landmark', async () => {
  const [globalContent, login, share] = await Promise.all([
    read('src/layouts/modules/global-content/index.vue'),
    read('src/views/_builtin/login/index.vue'),
    read('src/views/share/index.vue')
  ]);

  assert.match(
    globalContent,
    /<main\b(?=[^>]*\bid="main-content")(?=[^>]*\btabindex="-1")[^>]*>(?:(?!<\/main>)[\s\S])*<component\b(?=[^>]*:is="Component")[^>]*(?:\/>|>)(?:(?!<\/main>)[\s\S])*<\/main>/
  );
  assert.match(globalContent, /<Transition\b[^>]*>\s*<KeepAlive\b[^>]*>\s*<component\b(?=[^>]*:is="Component")/);
  assert.match(globalContent, /<\/KeepAlive>\s*<\/Transition>/);
  assert.doesNotMatch(login, /<\/?main\b/);
  assert.doesNotMatch(share, /<\/?main\b/);
});

test('v2.3 workspace home uses the shared five-state wrapper', async () => {
  const home = await read('src/views/home/index.vue');

  assert.match(
    home,
    /<PageStateWrapper\b(?=[^>]*:loading="loading")(?=[^>]*:error="error")(?=[^>]*:empty="isEmpty")(?=[^>]*@retry="loadWorkspace")[^>]*>(?:(?!<\/PageStateWrapper>)[\s\S])*<NSpace\b(?:(?!<\/PageStateWrapper>)[\s\S])*<\/PageStateWrapper>/
  );
  for (const resultName of ['summaryResult', 'activityResult', 'tasksResult']) {
    assert.doesNotMatch(home, new RegExp(`if\\s*\\(\\s*!\\s*${resultName}\\.error\\s*\\)\\s*\\{?`));
    assert.doesNotMatch(home, new RegExp(`if\\s*\\(\\s*${resultName}\\.error\\s*===\\s*false\\s*\\)\\s*\\{?`));
  }
  assert.match(
    home,
    /const\s+firstError\s*=\s*summaryResult\.error\s*\|\|\s*activityResult\.error\s*\|\|\s*tasksResult\.error/
  );
  assert.match(
    home,
    /if\s*\(\s*firstError\s*\)\s*\{[\s\S]*error\.value\s*=\s*firstError[\s\S]*summary\.value\s*=\s*null[\s\S]*activity\.value\s*=\s*\[\][\s\S]*tasks\.value\s*=\s*\[\][\s\S]*loading\.value\s*=\s*false[\s\S]*return[\s\S]*\}/
  );
  assert.match(home, /const\s*\{\s*error:\s*taskError\s*\}\s*=\s*await\s+patchWorkspaceTask/);
  assert.match(
    home,
    /if\s*\(\s*taskError\s*\)\s*\{[\s\S]*window\.\$message\?\.error\(\$t\('page\.workspace\.taskUpdateFailed'\)\)[\s\S]*return[\s\S]*\}/
  );
});

test('v2.3 targeted visible labels are routed through i18n', async () => {
  const [search, contacts, meet, wallet] = await Promise.all([
    read('src/views/search/index.vue'),
    read('src/views/contacts/index.vue'),
    read('src/views/meet/index.vue'),
    read('src/views/wallet/index.vue')
  ]);

  for (const label of ['Mail', 'Docs', 'Sheets', 'Drive', 'Contacts', 'Notes', 'Community']) {
    assert.doesNotMatch(search, new RegExp(`label:\\s*'${label}'`));
  }
  assertSearchModuleOptionI18n(search, [
    'route.mail',
    'route.docs',
    'route.sheets',
    'route.drive',
    'route.contacts',
    'route.notes',
    'route.community'
  ]);
  assertOptionValues(search, ['mail', 'doc', 'sheet', 'drive', 'contact', 'note', 'community']);
  assert.match(search, /:options="moduleOptions"/);
  assert.doesNotMatch(search, /:options="MODULE_OPTIONS"/);
  assert.doesNotMatch(search, /title="Facets"/);
  assert.match(search, /\$t\('page\.search\.facets'\)/);
  assert.doesNotMatch(
    contacts,
    /title="Duplicates"|title="CSV"|label="Merge duplicates"|label="CSV content"|>\s*Import\s*<|>\s*CSV\s*</
  );
  assertTranslationUses(contacts, 'contacts', [
    'csv',
    'duplicates',
    'mergeDuplicates',
    'csvContent',
    'import',
    'favoriteOn',
    'favoriteOff',
    'duplicateSignature',
    'duplicateCount',
    'merge'
  ]);
  assert.doesNotMatch(meet, /label="From"|label="To"|>\s*Offer\s*<|>\s*Answer\s*<|>\s*ICE\s*</);
  assertTranslationUses(meet, 'meet', [
    'signalFrom',
    'signalTo',
    'signalOffer',
    'signalAnswer',
    'signalIce',
    'privateAccess',
    'publicAccess',
    'sequence'
  ]);
  assertOptionValues(meet, ['PRIVATE', 'PUBLIC']);
  assert.doesNotMatch(wallet, /title="PENDING"|title="SIGNED"|title="BROADCASTED"|title="CONFIRMED"/);
  assertTranslationUses(wallet, 'wallet', ['txPending', 'txSigned', 'txBroadcasted', 'txConfirmed']);
});

test('v2.3 UX baseline locale keys are present in shipped locales', async () => {
  const [enUS, zhCN, zhTW] = await Promise.all([
    read('src/locales/langs/en-us.ts'),
    read('src/locales/langs/zh-cn.ts'),
    read('src/locales/langs/zh-tw.ts')
  ]);

  for (const source of [enUS, zhCN]) {
    assertLocaleSectionKeys(source, 'search', ['facets']);
    assertLocaleSectionKeys(source, 'contacts', [
      'csv',
      'duplicates',
      'mergeDuplicates',
      'csvContent',
      'import',
      'favoriteOn',
      'favoriteOff',
      'duplicateSignature',
      'duplicateCount',
      'merge'
    ]);
    assertLocaleSectionKeys(source, 'meet', [
      'signalFrom',
      'signalTo',
      'signalOffer',
      'signalAnswer',
      'signalIce',
      'privateAccess',
      'publicAccess',
      'sequence'
    ]);
    assertLocaleSectionKeys(source, 'wallet', ['txPending', 'txSigned', 'txBroadcasted', 'txConfirmed']);
  }
  for (const section of ['search', 'contacts', 'wallet', 'meet']) {
    assertZhTwPageSectionInheritance(zhTW, section);
  }
});
