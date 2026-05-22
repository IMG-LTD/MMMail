# MMMail v2 Mainline 升级说明

**版本**: `v2.2.0-public`
**日期**: `2026-05-21`

## 适用范围
- 适用于当前 `main` / `v2.2.0-public` scoped public release 的数据库 schema 升级。
- 当前默认数据库为 `MySQL 8`。
- 当前默认运行模型为 `frontend-admin Web + 单个 Spring Boot 后端进程 + MySQL / Redis`。

## 升级前提
- 已准备可写 `.env`
- `.env` 已通过：
  - `./scripts/validate-runtime-env.sh .env`
- 目标环境可以访问数据库
- 升级前必须先做备份：
  - `./scripts/db-backup.sh .env`

## 升级流程
1. 查看当前迁移状态：
   - `./scripts/db-upgrade.sh .env info`
2. 校验迁移一致性：
   - `./scripts/db-upgrade.sh .env validate`
3. 执行升级：
   - `./scripts/db-upgrade.sh .env upgrade`
4. 升级后再次检查：
   - `./scripts/db-upgrade.sh .env info`

## 失败处理
### 优先策略：前滚修复
- 若只是单个迁移失败，优先修正迁移问题后重新执行：
  - `./scripts/db-upgrade.sh .env repair`
  - `./scripts/db-upgrade.sh .env upgrade`

### 大库迁移的 timeout 调优
- `./scripts/db-upgrade.sh` 的 `run_cli` 阶段默认无 timeout（`MMMAIL_DB_UPGRADE_TIMEOUT_SECONDS=0`）。
- 对小窗口维护期需要硬性截止时间的场景：
  - `MMMAIL_DB_UPGRADE_TIMEOUT_SECONDS=600 ./scripts/db-upgrade.sh .env upgrade`
- Maven 准备阶段（首次构建依赖）默认 60s 上限；可以通过 `MMMAIL_DB_UPGRADE_PREPARE_TIMEOUT_SECONDS=0` 关闭，或设为更大数字以适配冷启动。
- 若迁移在 timeout 命中后中断：登录数据库执行 `select * from flyway_schema_history where success=0`，识别卡住的版本后运行 `./scripts/db-upgrade.sh .env repair` 清掉失败行，再重试 upgrade。

### 回滚策略：备份恢复
- 当前不支持自动 down migration。
- 若无法前滚修复，使用升级前备份执行完整恢复：
  - `./scripts/db-rollback.sh .env <backup-dir>`

## 当前 schema 基线
- 当前 `v2.2.0-public` 公开基线对应最新 schema 版本 `41`。
- `system_release_metadata.schema_version` 与 `flyway_schema_history` 中的最新成功版本应保持一致。

## 验证方式
- `flyway_schema_history` 中存在最新成功版本
- `system_release_metadata` 的 `schema_version` 为 `41`
- 应用健康检查恢复：
  - `curl -sf http://127.0.0.1:8080/actuator/health`
- 如需补充运维排查，参考：
  - `docs/ops/runbook.md`
  - `docs/architecture/database-migration-strategy.md`
