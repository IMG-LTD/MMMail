# Full GA Evidence Closure 实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 让 MMMail 当前公开提交取得 Full GA 所需的真实外部证据，并让 `scripts/validate-v22-external-evidence.sh` 通过。

**架构：** 保持当前 CI/release-gate 绿色作为代码基线，把 Full GA 分成 live OIDC、image digest/release、private billing 三条证据线。每条线只接受真实外部系统证据；缺少权限、仓库或运行环境时记录为真实阻塞，不削弱 verifier。

**技术栈：** Bash、Git/GitHub CLI、GitHub Actions、GHCR、Docker/Keycloak、Spring Boot OIDC endpoints、MMMail evidence templates、现有 `scripts/validate-v22-external-evidence.sh`。

---

## 文件职责

- `docs/superpowers/specs/2026-05-28-full-ga-evidence-closure-design.md`：Full GA 证据闭环设计与边界。
- `docs/superpowers/plans/2026-05-28-full-ga-evidence-closure.md`：本执行计划。
- `docs/commercial/oidc-live-evidence-template.md`：live OIDC 证据字段与 non-evidence 边界。
- `docs/release/image-digest-evidence-template.md`：image digest 证据字段与 non-evidence 边界。
- `docs/billing/private-billing-evidence-template.md`：private billing 证据字段与 non-evidence 边界。
- `docs/v22-completion-audit.md`、`docs/v22-external-evidence-checklist.md`、`docs/v22-open-source-commercial-spec.md`：只在 verifier 接受真实证据后更新完成状态。
- `scripts/validate-v22-external-evidence.sh`：Full GA 真实证据 verifier；不得为了通过而弱化。

## 任务 1：发布证据闭环规格和计划

**文件：**
- 创建：`docs/superpowers/specs/2026-05-28-full-ga-evidence-closure-design.md`
- 创建：`docs/superpowers/plans/2026-05-28-full-ga-evidence-closure.md`

- [ ] **步骤 1：运行规格关联治理测试**

运行：

```bash
node --test tests/v22-repository-governance-contract.test.mjs tests/v22-repository-governance-validation-contract.test.mjs
```

预期：`20` 个测试通过，`fail 0`。

- [ ] **步骤 2：提交计划文件**

运行：

```bash
git status --short --branch
git add -f docs/superpowers/specs/2026-05-28-full-ga-evidence-closure-design.md docs/superpowers/plans/2026-05-28-full-ga-evidence-closure.md
git diff --cached --check
git commit -m "docs(release): specify full ga evidence closure"
```

预期：只提交 Full GA evidence closure 的规格和计划文件。

- [ ] **步骤 3：推送并等待远端 CI**

运行：

```bash
git push origin main
run_id="$(gh run list --repo IMG-LTD/MMMail --branch main --workflow 'MMMail CI' --limit 1 --json databaseId --jq '.[0].databaseId')"
gh run watch "$run_id" --repo IMG-LTD/MMMail --exit-status
```

预期：当前 HEAD 的 `MMMail CI` 通过。如果失败，读取失败 job 日志并按根因修复。

## 任务 2：建立外部证据负向基线

**文件：**
- 读取：`scripts/validate-v22-external-evidence.sh`
- 读取：`docs/v22-external-evidence-checklist.md`

- [ ] **步骤 1：确认当前 SHA 已发布**

运行：

```bash
git status --short --branch
git rev-parse HEAD origin/main
```

预期：工作树干净，`HEAD` 与 `origin/main` 一致。

- [ ] **步骤 2：运行外部 verifier**

运行：

```bash
timeout 120s bash scripts/validate-v22-external-evidence.sh
```

预期：在证据未提供时退出 `1`，列出 OIDC、image digest、private billing、GHCR/package 或私有仓访问缺口。

- [ ] **步骤 3：记录可直接推进与真实阻塞**

不改 verifier。把输出分为：

```text
can-progress: image tag/release evidence, GHCR auth refresh attempt, live OIDC environment discovery
blocked-until-external-state: private billing repository/provider/signing evidence if repo remains inaccessible
```

预期：没有把 template、mock、unit test 或 `none` provider 当作完成证据。

## 任务 3：尝试补齐 GHCR `read:packages` 可见性

**文件：**
- 不修改源码。

- [ ] **步骤 1：确认当前 GitHub token scope**

运行：

```bash
gh auth status
```

预期：输出 token scopes。若不含 `read:packages`，继续步骤 2。

- [ ] **步骤 2：请求增加 `read:packages` scope**

运行：

```bash
timeout 180s gh auth refresh -h github.com -s read:packages
```

预期：若本环境可交互授权，则 scope 增加；若命令要求浏览器/设备码且无法完成，记录为权限阻塞。

- [ ] **步骤 3：验证 GHCR package API**

运行：

```bash
gh api orgs/IMG-LTD/packages/container/mmmail-backend/versions
gh api orgs/IMG-LTD/packages/container/mmmail-frontend-admin/versions
```

预期：两个命令返回非空 JSON。若返回 403 或 read:packages 提示，GHCR evidence 仍阻塞。

## 任务 4：产生当前提交的 image digest/release 证据

**文件：**
- 可能创建：`docs/release/image-digest-evidence-v2.3.0-rc.1.md`
- 可能修改：GitHub Release notes，不直接改本地 release note 作为通过代理。

- [ ] **步骤 1：确认可安全创建 RC tag**

运行：

```bash
git status --short --branch
git rev-parse HEAD origin/main
gh run list --repo IMG-LTD/MMMail --branch main --workflow 'MMMail CI' --limit 1 --json databaseId,status,conclusion,headSha,url
git ls-remote --tags origin refs/tags/v2.3.0-rc.1
```

预期：工作树干净，当前 SHA 的 CI 为 success，`v2.3.0-rc.1` 不存在。

- [ ] **步骤 2：创建并推送 RC tag**

运行：

```bash
git tag v2.3.0-rc.1
git push origin v2.3.0-rc.1
```

预期：触发 `MMMail Images` 的 tag push workflow。不要创建 Full GA `v2.3.0` tag。

- [ ] **步骤 3：等待 image workflow**

运行：

```bash
run_id="$(gh run list --repo IMG-LTD/MMMail --workflow 'MMMail Images' --event push --limit 1 --json databaseId,headBranch --jq '.[] | select(.headBranch == "v2.3.0-rc.1") | .databaseId' | head -n 1)"
gh run watch "$run_id" --repo IMG-LTD/MMMail --exit-status
gh run view "$run_id" --repo IMG-LTD/MMMail --json status,conclusion,headSha,headBranch,event,url,jobs
```

预期：workflow event 为 `push`，conclusion 为 `success`，headBranch 为 `v2.3.0-rc.1`。

- [ ] **步骤 4：提取 immutable digests**

运行：

```bash
gh run download "$run_id" --repo IMG-LTD/MMMail --dir /tmp/mmmail-images-v230rc1
rg 'ghcr.io/img-ltd/mmmail-(backend|frontend-admin).*sha256:' /tmp/mmmail-images-v230rc1
```

预期：得到 backend 和 frontend-admin 两个 concrete `sha256:` digest。若 artifact 不含日志，使用 `gh run view "$run_id" --log` 搜索同样内容。

- [ ] **步骤 5：创建 GitHub Release notes**

运行：

```bash
gh release create v2.3.0-rc.1 \
  --repo IMG-LTD/MMMail \
  --title "MMMail v2.3.0-rc.1" \
  --notes-file /tmp/mmmail-v230rc1-release-notes.md \
  --prerelease
```

预期：release body 包含 `mmmail-backend`、`mmmail-frontend-admin` 和两个 immutable digest。`/tmp/mmmail-v230rc1-release-notes.md` 必须在命令前由真实 digest 填充。

- [ ] **步骤 6：写入 image evidence 文件**

创建 `docs/release/image-digest-evidence-v2.3.0-rc.1.md`，内容必须包含：

```markdown
# Image Digest Evidence v2.3.0-rc.1

Evidence status: completed-external-evidence

## Evidence Package

- Release tag: v2.3.0-rc.1
- Git commit SHA: ${CURRENT_HEAD_SHA}
- GitHub workflow name: MMMail Images
- GitHub workflow run URL: ${IMAGE_WORKFLOW_RUN_URL}
- GitHub release URL: ${GITHUB_RELEASE_URL}
- Workflow event: push
- Workflow conclusion: success
- Workflow started at: ${IMAGE_WORKFLOW_STARTED_AT}
- Workflow finished at: ${IMAGE_WORKFLOW_FINISHED_AT}
- Registry: ghcr.io
- Backend image name: ghcr.io/img-ltd/mmmail-backend
- Backend immutable digest: ${BACKEND_IMAGE_DIGEST}
- Frontend image name: ghcr.io/img-ltd/mmmail-frontend-admin
- Frontend immutable digest: ${FRONTEND_IMAGE_DIGEST}
- Operator: Codex CLI
```

预期：无 `sha256:*` wildcard，无空字段。

## 任务 5：调查 live Keycloak/OIDC 可执行性

**文件：**
- 读取：`docs/commercial/oidc-sso.md`
- 读取：`docs/commercial/oidc-live-evidence-template.md`
- 读取：`backend/mmmail-server/src/main/java/com/mmmail/server/commercial/oidc/*`

- [ ] **步骤 1：查找现有 live OIDC gate**

运行：

```bash
rg -n 'Keycloak|OIDC|oidc|MMMAIL_OIDC|live OIDC|mmmail.oidc.callback' scripts backend frontend-admin docker-compose*.yml helm .github/workflows docs/commercial
```

预期：确认是否存在可复用 live gate 脚本。若只有 unit/contract tests，不能作为 live evidence。

- [ ] **步骤 2：确认是否有 public HTTPS callback 环境**

运行：

```bash
env | cut -d= -f1 | rg -i 'OIDC|KEYCLOAK|MMMAIL_PUBLIC|PUBLIC_BASE|TUNNEL|CLOUDFLARE|NGROK' || true
ss -ltnp | rg '(:8080|:8443|:9000|:18080|:18443)' || true
```

预期：若没有 public HTTPS callback 或 approved IdP 元数据，则不能生成 accepted OIDC evidence。

- [ ] **步骤 3：只在真实环境存在时执行 live flow**

前置条件：存在真实 Keycloak/OIDC provider、public HTTPS MMMail callback、client secret、test user 和 Business entitlement/license。

运行实际 gate 命令时必须记录：

```text
login start response
Keycloak login event
callback success response
authenticated MMMail API response
token refresh response
logout response
callback error response
mmmail.oidc.callback success/error trace IDs
```

预期：每项均有 commit、timestamp、provider、request/trace correlation。若前置条件不存在，停止本任务并保留真实阻塞。

- [ ] **步骤 4：写入 OIDC evidence 文件**

仅在步骤 3 真实通过后创建 evidence 文件，必须包含：

```markdown
Evidence status: completed-external-evidence
- Backend commit SHA: ${CURRENT_HEAD_SHA}
- Frontend commit SHA: ${CURRENT_HEAD_SHA}
- Keycloak or OIDC provider name: ${OIDC_PROVIDER_NAME}
- Provider version: ${OIDC_PROVIDER_VERSION}
- Registered callback URL: ${OIDC_PUBLIC_CALLBACK_URL}
- Run finished at: ${OIDC_RUN_FINISHED_AT}
```

并包含字符串 `mmmail.oidc.callback`。

## 任务 6：调查 private billing evidence

**文件：**
- 读取：`docs/billing/private-billing-evidence-template.md`
- 读取：`docs/commercial/pricing-boundaries.md`
- 读取：`scripts/validate-v22-external-evidence.sh`

- [ ] **步骤 1：验证私有仓访问**

运行：

```bash
gh repo view IMG-LTD/mmmail-billing-gateway --json name,owner,visibility,isPrivate,defaultBranchRef,url
```

预期：返回 repository metadata。若 404/GraphQL cannot resolve，则当前环境无法完成 private billing evidence。

- [ ] **步骤 2：验证 billing evidence 文件输入**

运行：

```bash
test -n "${MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE:-}" && test -f "$MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE"
```

预期：存在真实 evidence 文件。若不存在，不能伪造。

- [ ] **步骤 3：只在真实私有仓和 provider evidence 存在时验收**

运行：

```bash
rg -n 'Evidence status: completed-external-evidence|License signing|Payment provider|Provider environment|Billing repository commit SHA|Public MMMail repository commit SHA' "$MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE"
```

预期：字段齐全，来自真实 private billing gateway/provider run。

## 任务 7：运行 Full GA verifier 并同步完成状态

**文件：**
- 修改：`docs/v22-completion-audit.md`
- 修改：`docs/v22-external-evidence-checklist.md`
- 修改：`docs/v22-open-source-commercial-spec.md`
- 读取：三个 evidence 文件。

- [ ] **步骤 1：运行 verifier**

运行：

```bash
MMMAIL_OIDC_LIVE_EVIDENCE_FILE="$MMMAIL_OIDC_LIVE_EVIDENCE_FILE" \
MMMAIL_IMAGE_DIGEST_EVIDENCE_FILE="docs/release/image-digest-evidence-v2.3.0-rc.1.md" \
MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE="$MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE" \
bash scripts/validate-v22-external-evidence.sh
```

预期：输出 `v2.2 external evidence markers are complete`，退出码 `0`。

- [ ] **步骤 2：同步完成状态文档**

只有步骤 1 通过后，更新：

```text
docs/v22-completion-audit.md: audit_status
docs/v22-external-evidence-checklist.md: status and completed evidence rows
docs/v22-open-source-commercial-spec.md: BUS-01, OBS-01, DEP-02, GATE-01 and billing status
```

预期：不再包含当前 incomplete markers。

- [ ] **步骤 3：运行治理与外部 verifier**

运行：

```bash
node --test tests/v22-repository-governance-contract.test.mjs tests/v22-repository-governance-validation-contract.test.mjs
MMMAIL_OIDC_LIVE_EVIDENCE_FILE="$MMMAIL_OIDC_LIVE_EVIDENCE_FILE" \
MMMAIL_IMAGE_DIGEST_EVIDENCE_FILE="docs/release/image-digest-evidence-v2.3.0-rc.1.md" \
MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE="$MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE" \
bash scripts/validate-v22-external-evidence.sh
```

预期：全部通过。

- [ ] **步骤 4：提交完成状态**

运行：

```bash
git status --short --branch
git add docs/v22-completion-audit.md docs/v22-external-evidence-checklist.md docs/v22-open-source-commercial-spec.md docs/release/image-digest-evidence-v2.3.0-rc.1.md "$MMMAIL_OIDC_LIVE_EVIDENCE_FILE" "$MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE"
git diff --cached --check
git commit -m "docs(release): complete full ga external evidence"
```

预期：只提交真实 evidence 和完成状态文档。
