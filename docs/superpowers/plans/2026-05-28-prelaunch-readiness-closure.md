# 上线前就绪收敛实现计划

> **面向 AI 代理的工作者：** 必需子技能：使用 superpowers:subagent-driven-development（推荐）或 superpowers:executing-plans 逐任务实现此计划。步骤使用复选框（`- [ ]`）语法来跟踪进度。

**目标：** 清除 MMMail 当前上线前所有仓库内阻塞，发布当前 HEAD 到远端并取得真实 CI/release-gate 证据，同时把 Full GA 外部证据阻塞保持显式、可验证、不可伪造。

**架构：** 使用证据优先的流水线：先本地快速门禁，再本地总门禁和 release-gate，再远端发布与 CI 观察，最后运行外部证据 verifier。任何失败都按根因修复，不能通过 skip、mock、silent fallback 或模板证据绕过。

**技术栈：** Bash、Git/GitHub CLI、Docker Compose、Maven、pnpm、Node test runner、frontend-admin、Spring Boot backend、现有 `scripts/validate-*` 与 `scripts/release-gate.sh`。

---

## 文件职责

- `docs/superpowers/specs/2026-05-28-prelaunch-readiness-design.md`：上线前范围、边界和成功定义。
- `docs/superpowers/plans/2026-05-28-prelaunch-readiness-closure.md`：本执行计划。
- `.github/workflows/ci.yml`：远端 CI/release-gate 入口；只有实际失败并定位到 workflow wiring 时才修改。
- `scripts/validate-local.sh`：本地总门禁入口；只有实际失败并定位到脚本缺陷时才修改。
- `scripts/release-gate.sh`：发布候选门禁入口；只有实际失败并定位到脚本缺陷时才修改。
- `scripts/validate-v22-external-evidence.sh`：Full GA 外部证据 verifier；不能为通过而弱化它，只能修正真实 verifier bug。
- 失败对应源码、测试或文档文件：只在门禁输出证明根因后修改。

## 任务 1：建立当前上线证据基线

**文件：**
- 读取：`docs/superpowers/specs/2026-05-28-prelaunch-readiness-design.md`
- 读取：`docs/v22-external-evidence-checklist.md`
- 读取：`docs/v22-completion-audit.md`
- 读取：`scripts/validate-v22-external-evidence.sh`

- [ ] **步骤 1：确认工作树和远端差异**

运行：

```bash
git status --short --branch
git rev-parse HEAD origin/main
git log --oneline origin/main..HEAD
```

预期：工作树干净，`main` ahead，列出尚未发布的提交。

- [ ] **步骤 2：确认 Docker 与 GitHub CLI 能力**

运行：

```bash
bash scripts/check-docker-group.sh
gh auth status
```

预期：Docker access OK；GitHub CLI 可访问 repo。若缺 `read:packages`，记录为 GHCR 证据权限阻塞，不修改源码。

- [ ] **步骤 3：运行外部证据 verifier 作为负向基线**

运行：

```bash
timeout 120s bash scripts/validate-v22-external-evidence.sh
```

预期：在真实外部证据未提供时失败，并列出缺失的 OIDC、image digest、private billing、GHCR 或远端发布证据。

- [ ] **步骤 4：提交基线文档或状态更新**

仅当任务 1 发现规格或计划与当前事实不一致时修改计划或规格，然后运行：

```bash
git diff --check
git add -f docs/superpowers/specs/2026-05-28-prelaunch-readiness-design.md docs/superpowers/plans/2026-05-28-prelaunch-readiness-closure.md
git commit -s -m "docs(release): update prelaunch readiness evidence"
```

预期：无不一致则不提交。

## 任务 2：运行仓库内快速门禁并修复真实失败

**文件：**
- 修改：仅限失败日志指向的源码、测试、脚本或文档。
- 不修改：外部证据 verifier 的完成标准。

- [ ] **步骤 1：运行 root contracts**

运行：

```bash
node --test tests/*.test.mjs
```

预期：全部通过。失败时读取具体 test 名称和断言，定位根因后修复。

- [ ] **步骤 2：运行安全门禁**

运行：

```bash
bash scripts/validate-security.sh
```

预期：通过。若发现真实 secret 写入源码，移除源码 secret 并改用环境变量或示例占位符。

- [ ] **步骤 3：运行前端 typecheck**

运行：

```bash
pnpm --dir frontend-admin typecheck
```

预期：通过。失败时修复类型根因，不使用 `any` 或跳过检查作为绕行。

- [ ] **步骤 4：运行后端编译**

运行：

```bash
mvn -f backend/pom.xml -pl mmmail-server -am -DskipTests compile
```

预期：通过。失败时修复编译根因。

- [ ] **步骤 5：提交快速门禁修复**

仅当步骤 1-4 产生代码或文档修复时运行：

```bash
git status --short --branch
git diff --name-only
git diff --cached --check
git commit -s -m "fix(release): clear prelaunch quick gates"
```

预期：没有修复则不提交。若有修复，先用 `git diff --name-only` 列出文件，再仅暂存失败根因对应的具体路径。

## 任务 3：运行完整本地上线门禁并修复真实失败

**文件：**
- 修改：门禁失败指向的最小文件集合。
- 读取：`/tmp` 或 `MMMAIL_RELEASE_GATE_LOG_DIR` 下的验证日志。

- [ ] **步骤 1：运行本地总门禁**

运行：

```bash
sg docker -c 'bash scripts/validate-local.sh'
```

预期：所有默认本地门禁通过，不使用 skip。失败时读取脚本输出和相关 `/tmp/mmmail-*.log`。

- [ ] **步骤 2：运行发布候选门禁**

运行：

```bash
sg docker -c 'bash scripts/release-gate.sh'
```

预期：22 步全部通过，最终 clean diff 和 clean status 通过。

- [ ] **步骤 3：修复门禁失败**

对每个失败执行：

```bash
git status --short --branch
```

然后只修改失败根因相关文件。禁止使用 release readiness skip flags。修复后重跑失败步骤对应的最小命令，再重跑 `scripts/release-gate.sh`。

- [ ] **步骤 4：提交完整门禁修复**

仅当步骤 1-3 产生修复时运行：

```bash
git diff --name-only
git diff --cached --check
git commit -s -m "fix(release): clear local release gates"
```

预期：没有修复则不提交。若有修复，先用 `git diff --name-only` 列出文件，再仅暂存失败根因对应的具体路径。

## 任务 4：发布当前 HEAD 到远端并等待 CI

**文件：**
- 不修改文件，除非远端 CI 失败日志证明需要修复。

- [ ] **步骤 1：推送 main**

前置条件：任务 3 的 release-gate 已通过。

运行：

```bash
git status --short --branch
git push origin main
```

预期：当前 HEAD 出现在 `origin/main`。

- [ ] **步骤 2：确认远端可见当前 HEAD**

运行：

```bash
git fetch origin main
git rev-parse HEAD origin/main
gh api repos/IMG-LTD/MMMail/commits/$(git rev-parse HEAD)/check-runs
```

预期：`HEAD` 与 `origin/main` 一致，GitHub 能识别该 SHA。

- [ ] **步骤 3：等待 MMMail CI 完成**

运行：

```bash
gh run list --repo IMG-LTD/MMMail --branch main --limit 5 --json databaseId,workflowName,status,conclusion,headSha,url
```

如果最新 `MMMail CI` 仍在运行，等待并查看：

```bash
run_id="$(gh run list --repo IMG-LTD/MMMail --branch main --workflow 'MMMail CI' --limit 1 --json databaseId --jq '.[0].databaseId')"
gh run watch "$run_id" --repo IMG-LTD/MMMail --exit-status
```

预期：当前 HEAD 的 `MMMail CI` 完成且 success。

- [ ] **步骤 4：修复远端 CI 失败**

若 CI 失败，运行：

```bash
run_id="$(gh run list --repo IMG-LTD/MMMail --branch main --workflow 'MMMail CI' --limit 1 --json databaseId --jq '.[0].databaseId')"
gh run view "$run_id" --repo IMG-LTD/MMMail --json status,conclusion,jobs,url,headSha,headBranch,event,displayTitle
failed_job_id="$(gh run view "$run_id" --repo IMG-LTD/MMMail --json jobs --jq '.jobs[] | select(.conclusion == "failure") | .databaseId' | head -n 1)"
gh run view "$run_id" --repo IMG-LTD/MMMail --job "$failed_job_id" --log
```

修复真实根因，重跑对应本地验证，提交并再次推送。

## 任务 5：外部证据 verifier 收口

**文件：**
- 读取：`docs/commercial/oidc-live-evidence-template.md`
- 读取：`docs/release/image-digest-evidence-template.md`
- 读取：`docs/billing/private-billing-evidence-template.md`
- 修改：仅当真实 evidence 文件已提供且状态需要同步时，修改相关 docs/spec/audit 文件。

- [ ] **步骤 1：确认当前凭据是否足以验证 GHCR**

运行：

```bash
gh auth status
gh api orgs/IMG-LTD/packages/container/mmmail-backend/versions
gh api orgs/IMG-LTD/packages/container/mmmail-frontend-admin/versions
```

预期：如果缺 `read:packages`，记录为权限阻塞。不要把 403 当作 package 不存在。

- [ ] **步骤 2：运行 external verifier**

若三份真实 evidence 文件已存在，设置环境变量后运行：

```bash
: "${MMMAIL_OIDC_LIVE_EVIDENCE_FILE:?set real OIDC evidence file path}"
: "${MMMAIL_IMAGE_DIGEST_EVIDENCE_FILE:?set real image digest evidence file path}"
: "${MMMAIL_PRIVATE_BILLING_EVIDENCE_FILE:?set real private billing evidence file path}"
bash scripts/validate-v22-external-evidence.sh
```

若 evidence 文件不存在，运行：

```bash
bash scripts/validate-v22-external-evidence.sh
```

预期：无真实外部证据时失败并列出缺口；真实证据完整时通过。

- [ ] **步骤 3：同步完成态文档**

仅当步骤 2 通过时，更新：

- `docs/v22-completion-audit.md`
- `docs/v22-external-evidence-checklist.md`
- `docs/v22-open-source-commercial-spec.md`

预期：状态只从 partial/pending 改为 done/completed when verifier output proves it。

- [ ] **步骤 4：提交证据状态同步**

仅当步骤 3 有真实状态更新时运行：

```bash
git add docs/v22-completion-audit.md docs/v22-external-evidence-checklist.md docs/v22-open-source-commercial-spec.md
git diff --cached --check
git commit -s -m "docs(release): record completed external evidence"
```

预期：verifier 未通过则不提交完成态文档。

## 任务 6：最终上线就绪审计

**文件：**
- 读取：所有任务输出和 Git/GitHub 状态。

- [ ] **步骤 1：核对本地状态**

运行：

```bash
git status --short --branch
git log --oneline --decorate -10
```

预期：工作树干净；分支状态与最终发布策略一致。

- [ ] **步骤 2：核对远端状态**

运行：

```bash
git fetch origin main
git rev-parse HEAD origin/main
gh run list --repo IMG-LTD/MMMail --branch main --limit 5 --json databaseId,workflowName,status,conclusion,headSha,url
```

预期：远端 CI 覆盖当前 HEAD 并成功。

- [ ] **步骤 3：核对 Full GA 状态**

运行：

```bash
bash scripts/validate-v22-external-evidence.sh
```

预期：如果失败，最终报告必须列出 Full GA 仍阻塞的真实缺口；如果通过，才能声明 Full GA-ready。

- [ ] **步骤 4：完成审计结论**

输出必须区分：

- RC-ready scoped release candidate 是否成立
- Full GA-ready 是否成立
- 仍需外部系统或权限的项目

禁止在 verifier 失败时宣称 Full GA 完成。
