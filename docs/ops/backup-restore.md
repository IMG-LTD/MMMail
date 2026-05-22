# MMMail v2 Mainline 备份与恢复

**版本**: `v2.2.0-public`
**日期**: `2026-05-21`

## 备份范围
- MySQL 业务库：`database.sql`
- Drive 持久化目录：`drive-data.tar.gz`
- 备份元数据：`manifest.txt`

## 前提
- `.env` 中必须包含：
  - `SPRING_DATASOURCE_URL`
  - `SPRING_DATASOURCE_USERNAME`
  - `SPRING_DATASOURCE_PASSWORD`
  - `MMMAIL_DRIVE_STORAGE_ROOT`
- 若宿主机未安装 `mysql` / `mysqldump`，脚本会尝试使用 Docker 容器客户端。

## 创建备份
- 默认输出到 `backups/<timestamp>`：
  - `./scripts/db-backup.sh .env`
- 指定输出目录：
  - `./scripts/db-backup.sh .env ./backups/pre-upgrade`

## 恢复
- 完整恢复数据库与 Drive 数据：
  - `./scripts/db-restore.sh .env ./backups/pre-upgrade`
- 恢复脚本会原子化替换 Drive 目录：先将归档解压到临时 staging 路径，校验 tar 完整性，把现有目录改名为 `<drive>.replaced.<timestamp>` 作为隔离备份，然后将新内容 mv 进位。验证成功后再手动删除 `<drive>.replaced.*`。

## 备份轮转
- 默认在 `backups/` 下使用时间戳目录名（如 `20260521-120000`）。
- 使用 `./scripts/db-rotate-backups.sh ./backups` 按目录名字典序保留最新 `MMMAIL_BACKUP_RETAIN`（默认 `7`）个备份。
- 缺失 `manifest.txt` 的目录会被视为部分备份并跳过，不会被删除；运维需手动检查后处理。

## 恢复演练（Restore drill）
- `./scripts/smoke-restore.sh .env` 会：(1) 取一份新备份；(2) 启动一个临时 `mysql:8.4` docker 容器；(3) 把备份恢复进临时库；(4) 比较关键表（`MMMAIL_SMOKE_RESTORE_TABLES` 控制白名单，默认 `user_account,org_workspace,mail_message,drive_item`）的行数与生产库一致；(5) 自动销毁临时容器。
- 任何一次行数不一致都会以非零退出码失败。
- 该脚本目前作为运维手动演练入口，CI 集成留到后续 ops minor。

## 回滚
- 升级失败时使用：
  - `./scripts/db-rollback.sh .env ./backups/pre-upgrade`

## 恢复后验证
- 检查备份 manifest 中的 schema 版本：
  - `cat ./backups/pre-upgrade/manifest.txt`
- 当前公开基线的最新 schema 版本为 `41`
- 检查数据库对象恢复：
  - `./scripts/db-upgrade.sh .env info`
- 检查 Drive 文件恢复：
  - 对比 `MMMAIL_DRIVE_STORAGE_ROOT` 中关键文件
- 如需补充运维排查，参考：
  - `docs/ops/runbook.md`
  - `docs/architecture/database-migration-strategy.md`
