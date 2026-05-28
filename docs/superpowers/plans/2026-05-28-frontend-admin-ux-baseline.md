# Frontend Admin UX Baseline 实现计划
> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 按已批准规格，让 `frontend-admin` 具备更稳定的 main landmark、显式 home 五态、受 i18n 约束的可见文案，以及防回归合同测试。

**架构：** 保持现有 Vue 3 + Naive UI + UnoCSS + Soybean Admin shell，不做视觉重牌。新增一个轻量 node contract test 先失败，再逐步修改 shell、home、search、contacts、meet、wallet 和 locale 文件让测试、i18n、typecheck 通过。

**技术栈：** Vue 3 SFC、TypeScript、Vue Router、Naive UI、vue-i18n、本仓库 node:test 合同测试、pnpm frontend-admin scripts。

---

## 文件结构

- 创建：`frontend-admin/tests/v23-ux-baseline-contract.test.mjs`
  - 职责：保护 main landmark、home 五态、指定硬编码英文文案清理和三语 locale key。
- 修改：`frontend-admin/src/layouts/modules/global-content/index.vue`
  - 职责：给 routed content 添加稳定 `<main id="main-content" tabindex="-1">` 语义容器，同时保留 route transition、keep-alive、reload、padding和滚动行为。
- 修改：`frontend-admin/src/views/home/index.vue`
  - 职责：接入 `PageStateWrapper`，显式记录 loading/error/empty；API 失败可见且可重试；移除重复 completed statistic。
- 修改：`frontend-admin/src/views/search/index.vue`
  - 职责：模块选项和 facets 标题本地化，保持 API values 和 `q` query deep link 不变。
- 修改：`frontend-admin/src/views/contacts/index.vue`
  - 职责：CSV/duplicates/import 相关可见文案本地化。
- 修改：`frontend-admin/src/views/meet/index.vue`
  - 职责：signals 表单的 From/To/Offer/Answer/ICE 文案本地化。
- 修改：`frontend-admin/src/views/wallet/index.vue`
  - 职责：交易步骤状态文案本地化。
- 修改：`frontend-admin/src/locales/langs/en-us.ts`
  - 职责：新增 `page.search`，扩展 `page.contacts`、`page.meet`、`page.wallet`。
- 修改：`frontend-admin/src/locales/langs/zh-cn.ts`
  - 职责：与英文 locale 同步新增中文 key。
- 修改：`frontend-admin/src/locales/langs/zh-tw.ts`
  - 职责：继续继承 `zh-cn` 的新增 key；仅在必要时覆盖。合同测试确认它通过 spread 继承。

## 任务 1：新增 UX baseline 合同测试

**文件：**
- 创建：`frontend-admin/tests/v23-ux-baseline-contract.test.mjs`
- 测试：`frontend-admin/tests/v23-ux-baseline-contract.test.mjs`

- [ ] **步骤 1：编写失败的测试**

```js
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import test from 'node:test';

const root = new URL('../', import.meta.url);

async function read(relativePath) {
  return readFile(new URL(relativePath, root), 'utf8');
}

function assertLocaleKey(source, key) {
  assert.match(source, new RegExp(`${key}:\\s*'[^']+'`), `missing locale key ${key}`);
}

test('v2.3 frontend admin shell exposes a stable main landmark', async () => {
  const globalContent = await read('src/layouts/modules/global-content/index.vue');

  assert.match(globalContent, /<main\\b[\\s\\S]*id="main-content"/);
  assert.match(globalContent, /tabindex="-1"/);
  assert.match(globalContent, /<component[\\s\\S]*:is="Component"/);
});

test('v2.3 workspace home uses the shared five-state wrapper', async () => {
  const home = await read('src/views/home/index.vue');

  assert.match(home, /PageStateWrapper/);
  assert.match(home, /const error = ref<unknown>\\(null\\)/);
  assert.match(home, /const isEmpty = computed/);
  assert.match(home, /@retry="loadWorkspace"/);
  assert.doesNotMatch(home, /if \\(!summaryResult\\.error\\)\\s*\\{[\\s\\S]*if \\(!activityResult\\.error\\)/);
});

test('v2.3 targeted visible labels are routed through i18n', async () => {
  const [search, contacts, meet, wallet] = await Promise.all([
    read('src/views/search/index.vue'),
    read('src/views/contacts/index.vue'),
    read('src/views/meet/index.vue'),
    read('src/views/wallet/index.vue')
  ]);

  assert.doesNotMatch(search, /label:\\s*'Mail'|title="Facets"/);
  assert.match(search, /\\$t\\('page\\.search\\.facets'\\)/);
  assert.doesNotMatch(contacts, /title="Duplicates"|label="Merge duplicates"|label="CSV content"|>Import</);
  assert.match(contacts, /\\$t\\('page\\.contacts\\.duplicates'\\)/);
  assert.doesNotMatch(meet, /label="From"|label="To"|>Offer<|>Answer<|>ICE</);
  assert.match(meet, /\\$t\\('page\\.meet\\.signalOffer'\\)/);
  assert.doesNotMatch(wallet, /title="PENDING"|title="SIGNED"|title="BROADCASTED"|title="CONFIRMED"/);
  assert.match(wallet, /\\$t\\('page\\.wallet\\.txPending'\\)/);
});

test('v2.3 UX baseline locale keys are present in shipped locales', async () => {
  const [enUS, zhCN, zhTW] = await Promise.all([
    read('src/locales/langs/en-us.ts'),
    read('src/locales/langs/zh-cn.ts'),
    read('src/locales/langs/zh-tw.ts')
  ]);

  for (const source of [enUS, zhCN]) {
    for (const key of ['facets', 'duplicates', 'csv', 'signalOffer', 'txPending']) {
      assertLocaleKey(source, key);
    }
  }
  assert.match(zhTW, /contacts:\\s*zhCN\\.page\\.contacts/);
  assert.match(zhTW, /wallet:\\s*zhCN\\.page\\.wallet/);
  assert.match(zhTW, /meet:\\s*zhCN\\.page\\.meet/);
});
```

- [ ] **步骤 2：运行测试验证失败**

运行：

```bash
node --test frontend-admin/tests/v23-ux-baseline-contract.test.mjs
```

预期：FAIL。至少应看到 main landmark、`PageStateWrapper`、硬编码 label 或 locale key 相关断言失败。

- [ ] **步骤 3：Commit**

不 commit。红灯测试需要和生产代码同属一个语义切片，避免主线留下预期失败提交。

## 任务 2：实现 shell main landmark

**文件：**
- 修改：`frontend-admin/src/layouts/modules/global-content/index.vue`
- 测试：`frontend-admin/tests/v23-ux-baseline-contract.test.mjs`

- [ ] **步骤 1：修改 `GlobalContent` 模板**

把现有 `<component ... />` 包在 main landmark 中：

```vue
<main id="main-content" tabindex="-1" class="flex-grow bg-layout outline-none">
  <component
    :is="Component"
    v-if="appStore.reloadFlag"
    :key="tabStore.getTabIdByRoute(route)"
    :class="{ 'p-16px': showPadding }"
    class="min-h-full bg-layout transition-300"
  />
</main>
```

保留现有 `<RouterView>`、`<Transition>`、`<KeepAlive>`、`resetScroll()` 和事件钩子。

- [ ] **步骤 2：运行 targeted contract**

运行：

```bash
node --test frontend-admin/tests/v23-ux-baseline-contract.test.mjs
```

预期：main landmark 相关断言通过，home/i18n 相关断言仍失败。

## 任务 3：实现 home 五态和重复内容清理

**文件：**
- 修改：`frontend-admin/src/views/home/index.vue`
- 测试：`frontend-admin/tests/v23-ux-baseline-contract.test.mjs`

- [ ] **步骤 1：导入 `PageStateWrapper`**

在 imports 中加入：

```ts
import { PageStateWrapper } from '@/components/feedback';
```

- [ ] **步骤 2：添加 error 和 empty 状态**

在现有 refs 后添加：

```ts
const error = ref<unknown>(null);

const isEmpty = computed(() => {
  return (
    !summary.value &&
    activity.value.length === 0 &&
    tasks.value.length === 0
  );
});
```

- [ ] **步骤 3：重写 `loadWorkspace()` 的失败路径**

用一个显式失败分支替换三个独立 `if (!result.error)`：

```ts
async function loadWorkspace() {
  loading.value = true;
  error.value = null;
  const [summaryResult, activityResult, tasksResult] = await Promise.all([
    readWorkspaceSummary(),
    listWorkspaceActivity(),
    listWorkspaceTasks()
  ]);

  const firstError = summaryResult.error || activityResult.error || tasksResult.error;
  if (firstError) {
    error.value = firstError;
    summary.value = null;
    activity.value = [];
    tasks.value = [];
    loading.value = false;
    return;
  }

  summary.value = summaryResult.data;
  activity.value = activityResult.data;
  tasks.value = tasksResult.data;
  loading.value = false;
}
```

- [ ] **步骤 4：显式处理 task toggle 失败**

更新 `toggleTask()`：

```ts
async function toggleTask(task: Api.Workspace.Task, completed: boolean) {
  const { error: taskError } = await patchWorkspaceTask(task.id, { completed });

  if (taskError) {
    window.$message?.error($t('page.workspace.taskUpdateFailed'));
    return;
  }

  await loadWorkspace();
}
```

- [ ] **步骤 5：用 `PageStateWrapper` 包装页面内容**

模板根节点变为：

```vue
<PageStateWrapper :loading="loading" :error="error" :empty="isEmpty" loading-mode="skeleton" @retry="loadWorkspace">
  <NSpace vertical :size="16">
    ...
  </NSpace>
</PageStateWrapper>
```

同时确保 tasks card 中只保留一个：

```vue
<NStatistic :label="$t('page.workspace.completed')" :value="completedTasks" />
```

- [ ] **步骤 6：运行 targeted contract**

运行：

```bash
node --test frontend-admin/tests/v23-ux-baseline-contract.test.mjs
```

预期：home 五态相关断言通过，i18n label 相关断言仍失败。

## 任务 4：本地化 search/contacts/meet/wallet 的目标文案

**文件：**
- 修改：`frontend-admin/src/views/search/index.vue`
- 修改：`frontend-admin/src/views/contacts/index.vue`
- 修改：`frontend-admin/src/views/meet/index.vue`
- 修改：`frontend-admin/src/views/wallet/index.vue`
- 修改：`frontend-admin/src/locales/langs/en-us.ts`
- 修改：`frontend-admin/src/locales/langs/zh-cn.ts`
- 测试：`frontend-admin/tests/v23-ux-baseline-contract.test.mjs`

- [ ] **步骤 1：扩展英文 locale**

在 `page.workspace`、`page.search`、`page.contacts`、`page.wallet`、`page.meet` 中加入或扩展：

```ts
workspace: {
  ...,
  taskUpdateFailed: 'Task update failed'
},
search: { facets: 'Facets' },
contacts: {
  ...,
  csv: 'CSV',
  duplicates: 'Duplicates',
  mergeDuplicates: 'Merge duplicates',
  csvContent: 'CSV content',
  import: 'Import'
},
wallet: {
  ...,
  txPending: 'Pending',
  txSigned: 'Signed',
  txBroadcasted: 'Broadcasted',
  txConfirmed: 'Confirmed'
},
meet: {
  ...,
signalFrom: 'From',
signalTo: 'To',
signalOffer: 'Offer',
signalAnswer: 'Answer',
signalIce: 'ICE'
}
```

- [ ] **步骤 2：扩展简体中文 locale**

在 `page.workspace`、`page.search`、`page.contacts`、`page.wallet`、`page.meet` 中加入或扩展：

```ts
workspace: {
  ...,
  taskUpdateFailed: '任务更新失败'
},
search: { facets: '筛选维度' },
contacts: {
  ...,
  csv: 'CSV',
  duplicates: '重复联系人',
  mergeDuplicates: '合并重复项',
  csvContent: 'CSV 内容',
  import: '导入'
},
wallet: {
  ...,
  txPending: '待处理',
  txSigned: '已签名',
  txBroadcasted: '已广播',
  txConfirmed: '已确认'
},
meet: {
  ...,
signalFrom: '发送方',
signalTo: '接收方',
signalOffer: 'Offer',
signalAnswer: 'Answer',
signalIce: 'ICE'
}
```

- [ ] **步骤 3：本地化 search module options**

把 `MODULE_OPTIONS` 改成 stable value + key：

```ts
const MODULE_OPTIONS = [
  { labelKey: 'route.mail', value: 'mail' },
  { labelKey: 'route.docs', value: 'doc' },
  { labelKey: 'route.sheets', value: 'sheet' },
  { labelKey: 'route.drive', value: 'drive' },
  { labelKey: 'route.contacts', value: 'contact' },
  { labelKey: 'route.notes', value: 'note' },
  { labelKey: 'route.community', value: 'community' }
] as const;

const moduleOptions = computed(() =>
  MODULE_OPTIONS.map(item => ({
    label: $t(item.labelKey as App.I18n.I18nKey),
    value: item.value
  }))
);
```

模板中：

```vue
:options="moduleOptions"
```

facets card title：

```vue
<NCard class="card-wrapper mt-16px" :title="$t('page.search.facets')">
```

tag label：

```vue
{{ moduleLabel(item.value) }} {{ moduleCount(item.value) }}
```

- [ ] **步骤 4：本地化 contacts labels**

替换模板中的硬编码：

```vue
<NButton @click="runExportContacts">{{ $t('page.contacts.csv') }}</NButton>
<NCard class="card-wrapper mt-16px" :title="$t('page.contacts.duplicates')">
<NCard class="card-wrapper" :title="$t('page.contacts.csv')">
<NFormItem path="mergeDuplicates" :label="$t('page.contacts.mergeDuplicates')">
<NFormItem path="content" :label="$t('page.contacts.csvContent')">
<NButton type="primary" @click="submitImportCsv">{{ $t('page.contacts.import') }}</NButton>
```

- [ ] **步骤 5：本地化 meet signal labels**

替换 signals card 中的硬编码：

```vue
<NFormItem path="fromParticipantId" :label="$t('page.meet.signalFrom')">
<NFormItem path="toParticipantId" :label="$t('page.meet.signalTo')">
<NButton @click="sendSignal('offer')">{{ $t('page.meet.signalOffer') }}</NButton>
<NButton @click="sendSignal('answer')">{{ $t('page.meet.signalAnswer') }}</NButton>
<NButton @click="sendSignal('ice')">{{ $t('page.meet.signalIce') }}</NButton>
```

- [ ] **步骤 6：本地化 wallet transaction steps**

替换 transaction detail steps：

```vue
<NStep :title="$t('page.wallet.txPending')" />
<NStep :title="$t('page.wallet.txSigned')" />
<NStep :title="$t('page.wallet.txBroadcasted')" />
<NStep :title="$t('page.wallet.txConfirmed')" />
```

- [ ] **步骤 7：运行 targeted contract**

运行：

```bash
node --test frontend-admin/tests/v23-ux-baseline-contract.test.mjs
```

预期：全部 PASS。

## 任务 5：全量前端验证和提交

**文件：**
- 修改：以上所有实现文件
- 测试：前端 typecheck、i18n、style discipline、合同测试

- [ ] **步骤 1：运行前端静态检查**

运行：

```bash
pnpm --dir frontend-admin check:i18n
pnpm --dir frontend-admin check:style-discipline
pnpm --dir frontend-admin typecheck
```

预期：三条命令均 PASS；i18n 输出 `i18n key checks passed`，style 输出 `Style discipline checks passed.`，typecheck 无 Vue/TypeScript 错误。

- [ ] **步骤 2：运行合同测试**

运行：

```bash
node --test frontend-admin/tests/v23-ux-baseline-contract.test.mjs frontend-admin/tests/v212-i18n-key-gate-contract.test.mjs frontend-admin/tests/v212-browser-gates-contract.test.mjs
```

预期：PASS。

- [ ] **步骤 3：查看工作树**

运行：

```bash
git status --short --branch
```

预期：只出现本计划相关文件改动；不要纳入无关文件。

- [ ] **步骤 4：Commit**

运行：

```bash
git add frontend-admin/tests/v23-ux-baseline-contract.test.mjs \
  frontend-admin/src/layouts/modules/global-content/index.vue \
  frontend-admin/src/views/home/index.vue \
  frontend-admin/src/views/search/index.vue \
  frontend-admin/src/views/contacts/index.vue \
  frontend-admin/src/views/meet/index.vue \
  frontend-admin/src/views/wallet/index.vue \
  frontend-admin/src/locales/langs/en-us.ts \
  frontend-admin/src/locales/langs/zh-cn.ts
git diff --cached --check
git diff --cached --stat
git commit -s -m "fix(frontend-admin): harden UX baseline states"
```

预期：提交成功，pre-commit 钩子通过。

## 规格覆盖自检
- §3.1 Shell Semantics：任务 1、任务 2 覆盖。
- §3.2 Workspace Home Five-State Behavior：任务 1、任务 3 覆盖。
- §3.3 Visible Text Localization：任务 1、任务 4 覆盖。
- §3.4 Search Interaction Cleanup：任务 4 覆盖，保留 `q` query 和 API values。
- §3.5 Targeted Verification：任务 1、任务 5 覆盖。
- §4 Out Of Scope：计划不触碰 `frontend-v2`、不新增路由模块、不改视觉主题、不引入 fallback success。
- §8 Testing And Validation：任务 5 覆盖。
