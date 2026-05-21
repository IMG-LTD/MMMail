# MMMail v2 Mainline 运维 Runbook

**版本**: `v2.2.0-public`
**日期**: `2026-05-21`

## 1. 入口清单
- 健康检查：`GET /actuator/health`
- Prometheus 导出：`GET /actuator/prometheus`
- 设置页：`/settings`
- 系统健康 API：`GET /api/v2/system/health`
- API 文档：
  - `GET /v3/api-docs`
  - `/swagger-ui.html`
- 本地门禁：`bash scripts/validate-local.sh`
- CI 门禁：`.github/workflows/ci.yml`

## 2. 核心检查
### 服务存活
- Backend：
  - `curl -sf http://127.0.0.1:8080/actuator/health`
- Frontend：
  - 访问 `http://127.0.0.1:3001`
- 系统健康：
  - 调用 `curl -sf http://127.0.0.1:8080/api/v2/system/health`
- Support boundaries：
  - 打开 `docs/release/v2-support-boundaries.md`
  - 确认 `GA / Beta / Preview` 说明与当前公开基线一致
- Module maturity：
  - 对照 `docs/open-source/module-maturity-matrix.md`

### 当前主线运行面
- `Mail / Calendar / Drive / Business / Organizations / Security / Settings` 为正式主线检查面
- `Pass / Docs / Sheets` 为默认可见但按 `Beta` 口径维护
- `Collaboration / Command Center / Notifications / Labs` 为 `Preview`
- `frontend-admin` 是产品前端；`frontend-v2` 只作为 frozen legacy reference

### 本地门禁环境
- `bash scripts/validate-local.sh` 会显式执行：
  - `frontend-admin` v2.1.2 contract / coverage / e2e / bundle / i18n / style gates
  - backend fast regression / migration / security gates
- legacy frontend selected contracts 已迁入 root tests / `frontend-admin`；`validate-local` 只保留 `scripts/validate-legacy-frontend-v2-freeze.sh` 阻断 `frontend-v2` 新增或修改文件。
- `main` 不再把 legacy `frontend-v2` 作为产品发布门禁或运行入口。

### 日志
- 后端日志为结构化 JSON，包含：
  - `requestId`
  - `event`
  - `module`
  - `userId`
  - `sessionId`
- 排查请求链时，优先按 `requestId` 聚合：
  - `docker compose logs backend | rg '"requestId":"'`

### 指标
- 导出 Prometheus 文本：
  - `curl -s -H "Authorization: Bearer <admin-access-token>" http://127.0.0.1:8080/actuator/prometheus`
- 关键指标：
  - `mmmail_api_requests_total`
  - `mmmail_api_requests_failed_total`
  - `mmmail_errors_events_total`
  - `mmmail_jobs_executions_total`

## 3. 常见故障排查
### 系统健康页显示 `DOWN` 或 `DEGRADED`
- 先看 `components` 区块中哪个组件异常。
- `redis=DOWN`：
  - 检查 `SPRING_REDIS_HOST`、`SPRING_REDIS_PORT`、`SPRING_REDIS_PASSWORD`
- `db=DOWN`：
  - 先执行 `./scripts/db-upgrade.sh .env info`
  - 再检查 `SPRING_DATASOURCE_*` 配置和 MySQL 连接性

### `/actuator/prometheus` 返回 `403`
- 该接口仅管理员可访问。
- 先重新登录管理员，再确认请求带 `Authorization: Bearer <token>`。

### Swagger UI 或 OpenAPI 无法打开
- 先确认后端容器健康：
  - `curl -sf http://127.0.0.1:8080/actuator/health`
- 再检查部署时的 API origin 与反向代理路径是否一致。

### Frontend 页面可打开但 API 异常
- 先检查 `VITE_SERVICE_BASE_URL`。
- 再看 `docker compose logs backend`。
- 最后确认浏览器请求是否命中当前 `main` 的后端环境。

### OIDC SSO 被停用或回调失败
- 全局开关：`MMMAIL_OIDC_ENABLED=false` 会让后端拒绝 OIDC login start、callback 和启用状态的组织 OIDC 配置保存。
- 若要启用 SSO，先设置 `MMMAIL_OIDC_ENABLED=true`，再确认组织级 `org_oidc_config.enabled=true`。
- issuer、callback 和 post-login redirect 必须是 public HTTPS URL，localhost、loopback 和私网地址会被拒绝。
- IdP 返回的 `id_token` 必须包含 `email_verified=true`；缺失或为 `false` 会被拒绝。
- 如果回调失败，按 `requestId` 查询 `mmmail.oidc.callback` trace 和后端错误日志。
- live Keycloak / OIDC 验收仍需要按 `docs/commercial/oidc-live-evidence-template.md` 归档。

### 离线 License 上传失败
- 确认当前组织上下文已选中，操作者是该组织管理员。
- 生产默认使用内置 vendor trust root；仅本地 smoke / dev override 时确认 `MMMAIL_LICENSE_ALLOW_LOCAL_PUBLIC_KEY_OVERRIDE=true` 且 `MMMAIL_LICENSE_PUBLIC_KEY` 为 Ed25519 X.509 public key 的 base64 DER 或 PEM 内容。
- 使用 API 直接复查状态：
  - `curl -sf -H "Authorization: Bearer <admin-access-token>" -H "X-MMMAIL-ORG-ID: <org-id>" http://127.0.0.1:8080/api/v2/billing/license/status`
- 使用 multipart 上传授权文件：
  - `curl -sf -H "Authorization: Bearer <admin-access-token>" -H "X-MMMAIL-ORG-ID: <org-id>" -F "file=@customer.license;type=application/json" http://127.0.0.1:8080/api/v2/billing/license/file`
- 常见失败原因：
  - `PUBLIC_KEY_INVALID`：本地 override 公钥缺失或不是 Ed25519 公钥。
  - `SIGNATURE_INVALID`：授权内容被改动，或签发公钥与运行环境公钥不匹配。
  - `ORG_MISMATCH`：license 中的 `orgId` 与请求组织不一致。
  - `EXPIRED`：license 已过期，需要重新签发。
- `MMMAIL_BILLING_PROVIDER=none` 不会授予付费状态；离线授权必须通过签名 license 文件验签后才会生效。

### Public share 页面异常
- Mail：`/share/mail/{token}`
- Drive：`/share/drive/{token}`
- Pass：`/share/pass/{token}`
- 若返回 `403` 或 `404`：
  - 检查反向代理是否放行 `/api/v1/public/**`
  - 检查安全配置与公开路由映射是否仍保持公开访问

## 4. 升级 / 回滚 / 恢复
- 升级前：
  - `./scripts/db-backup.sh .env`
  - `./scripts/db-upgrade.sh .env info`
- 执行升级：
  - `./scripts/db-upgrade.sh .env upgrade`
- 前滚修复：
  - `./scripts/db-upgrade.sh .env repair`
  - `./scripts/db-upgrade.sh .env upgrade`
- 恢复：
  - `./scripts/db-restore.sh .env <backup-dir>`
- 回滚：
  - `./scripts/db-rollback.sh .env <backup-dir>`

## 5. 发布前运维检查
- 本地：
  - `bash scripts/validate-local.sh`
- 手动确认：
  - 管理员可打开 `/settings`
  - `GET /api/v2/system/health` 返回正常
  - `/actuator/prometheus` 可导出核心指标
  - `docs/release/v2-support-boundaries.md` 与当前公开基线一致
  - 公开基线与 `docs/open-source/module-maturity-matrix.md` 一致
