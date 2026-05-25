# Module Maturity Matrix

**版本**: `v2-mainline` (post-v2.3.0-rc.2 commercial line convergence)
**日期**: `2026-05-25`

| 模块 | 路由 / 入口 | 成熟度 | 默认导航 | 当前说明 |
|---|---|---|---|---|
| Auth / Session / MFA | `/login` `/register` `/security` | `GA` | 否 | 已纳入安全、认证和组织范围回归。 |
| Mail | `/inbox` | `GA` | 是 | 主路径稳定，保留公开邮件分享与附件访问链路。 |
| Calendar | `/calendar` | `GA` | 是 | 维持稳定日程、邀请与可用性工作流。 |
| Drive | `/drive` | `GA` | 是 | 维持共享、下载、公开分享与恢复路径。 |
| Contacts | `/contacts` | `GA` | 是 | CRUD、CSV 导入、去重；服务 Mail/Calendar 等核心域。 |
| Suite Shell | `/suite` | `GA` | 是 | 统一工作区壳层与产品入口。 |
| Organizations / Business shell | `/business` `/organizations` | `GA` | 是 | 组织、租户、治理与管理员入口；Business OIDC live IdP 证据仍按外部验收补齐。 |
| Settings / Security / System Health | `/settings` `/security` | `GA` | 是 | 包含 system health、安全姿态与设置面板。 |
| License (paid line) | `/admin/billing` (license panel) | `GA` | 否 | v2.3.0-rc.2 起 OSS 仅保留 license 校验、edition/entitlement readiness、与外部 `mmmail-billing-gateway` 的 webhook 入口；不再承诺自助计费 UI。 |
| Docs | `/docs` | `BETA` | 是 | 保留轻协作工作区，不作为正式发布阻塞。 |
| Sheets | `/sheets` | `BETA` | 是 | 保留轻协作表格工作区，不作为正式发布阻塞。 |
| Pass | `/pass` | `BETA` | 是 | 默认导航可见，但仍按 Beta 口径维护。 |
| Authenticator (TOTP) | `/security/authenticator` | `BETA` | 是 | 完整 TOTP CRUD + portability 已落地；v2.3.0-rc.2 由 Preview 升至 Beta。 |
| Community | `/community` | `BETA` | 是 | 帖子/举报已落地；moderation 工作流仍按 Beta 节奏推进。 |
| Meet | `/meet` (`feat.meet.enabled` 默认 false) | `BETA-gated` | 否 | WebRTC signaling + guest 已落地；缺少真实 media gateway，因此 v2.3.0-rc.2 起默认隐藏在功能开关后。 |
| Collaboration | `/collaboration` | `PREVIEW` | 否 | 聚合预览面，不进入正式发布承诺。 |
| Command Center | `/command-center` | `PREVIEW` | 否 | 聚合预览面，不进入正式发布承诺。 |
| Notifications | `/notifications` | `PREVIEW` | 否 | 聚合预览面，不进入正式发布承诺。 |

## v2.3.0-rc.2 商业线收敛去除项

下列 OSS 端点在 v2.3.0-rc.2 起不再承诺（详见 `docs/superpowers/specs/2026-05-25-v23-commercial-line-convergence-spec.md`）：

- `SuiteBillingController` (`/api/v1/suite/billing/**`, `/api/v1/suite/pricing/**`) — quote / checkout-draft / payment-methods / subscription-actions / offers / overview / center / invoices 全部移除；真实结算路径由独立仓库 `mmmail-billing-gateway` 承载。
- `SuiteCheckoutDraft / SuiteBillingInvoice / SuiteBillingPaymentMethod / SuiteBillingSubscriptionState / SuiteSubscription` 表通过 `V43__drop_retired_suite_billing_tables.sql` 一次性删除。
- 管理后台 `/admin/billing/{subscriptions,invoices,payment_methods,offers}` 子路由全部回归到单一 License 面板。

保留：

- `CommercialLicenseController` — license 文件上传 / 状态读取。
- `BillingReadinessController` — edition/entitlement readiness 探针。
- `BillingWebhookController` — 来自外部 `mmmail-billing-gateway` 的 HMAC 签名 webhook 入口（沿用既有 idempotency + 5 分钟窗口防滥用）。

## v2.4.0+ retiring candidates (recorded, not in v2.3.0-rc.2)

`Wallet / VPN / Standard Notes / SimpleLogin / Lumo` 仍在 main 上以 PREVIEW 壳层存在，但深度耦合于 `SuiteInsightService` 跨产品 insight 聚合。v2.4.0-product-pruning 主题将统一拆除（参见 spec §10）。

## 管理规则
- `GA`：正式承诺能力，必须进入 release gate。
- `BETA`：可见、可用，但不自动成为正式发布阻塞面；BETA-gated 表示功能默认隐藏在 `feat.*.enabled=false` 之后，由 operator 显式启用。
- `PREVIEW`：默认不承诺稳定性，只保留方向验证与试验入口。
