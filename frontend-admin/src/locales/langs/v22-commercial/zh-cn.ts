export const v22CommercialPageLocale = {
  accessGate: {
    backendEntitlement: {
      requiredEdition: '所需版本',
      currentEdition: '当前版本',
      upgradeAction: '升级操作'
    }
  },
  publicShare: {
    title: '公开分享',
    password: '访问密码',
    passwordHint: '密码提示',
    localKeyNotice: '密钥只在浏览器本地使用，不会随 API 请求发送到服务器。',
    download: '下载文件',
    encrypted: '端到端加密'
  },
  license: {
    title: '许可证',
    state: '许可证状态',
    noEdition: '未授权版本',
    features: '已启用能力',
    externalBillingStatus: '外部计费状态',
    expiresAt: '到期时间',
    syncedAt: '同步时间',
    licenseFile: '许可证文件',
    licenseFileHint: '拖入 MMMail 授权签发方导出的 .license 或 JSON 签名文件。',
    licenseFileRequired: '请选择许可证文件',
    statusMessage: '状态消息',
    requiredAction: '所需操作',
    upload: '上传许可证',
    uploadFile: '选择许可证文件',
    uploadFailed: '许可证上传失败',
    loadFailed: '许可证状态加载失败',
    uploadAccepted: '许可证已由后端验证并保存',
    refreshEntitlementsFailed: '许可证已保存，但当前会话权限刷新失败，请重新登录后再继续。',
    refresh: '刷新状态和权益',
    openSettings: '打开授权上传'
  },
  oidc: {
    title: 'OIDC 单点登录',
    configure: '配置 OIDC',
    unavailableTitle: 'OIDC 配置服务尚未接入',
    unavailableDescription: '当前入口只暴露 Business 权益边界，真实配置接口将在 BUS-01 后端完成后启用。'
  },
  billing: {
    title: '计费',
    plan: '当前套餐',
    subscriptions: '订阅',
    invoices: '发票',
    paymentMethods: '支付方式',
    offers: '套餐定价',
    invoice: '发票',
    offer: '套餐',
    quote: '报价预览',
    checkoutDraft: '草稿',
    billingCycle: '计费周期',
    cycleMonthly: '月付',
    cycleAnnual: '年付',
    seatCount: '席位数',
    defaultPayment: '默认支付方式',
    paymentMethodType: '支付方式类型',
    paymentMethodCard: '银行卡',
    paymentMethodPaypal: 'PayPal',
    paymentMethodBitcoin: 'Bitcoin',
    paymentMethodCash: '现金',
    total: '总额',
    runAction: '执行订阅操作',
    addPaymentMethod: '添加支付方式',
    createQuote: '生成报价',
    createDraft: '创建草稿',
    actionFailed: '计费操作失败',
    loadFailed: '计费状态加载失败',
    externalBillingStatus: '外部计费状态',
    licenseBridgeTitle: '离线授权入口',
    licenseBridgeDescription: '上传厂商签发的授权文件后，后端会离线验签并刷新当前组织权益。',
    licenseBridgeStatusMessage: '授权状态消息',
    licenseBridgeRequiredAction: '所需授权操作',
    publicRepoBoundary: '公开仓计费边界',
    publicRepoBoundaryDescription:
      '此页面只记录报价、外部状态和订阅操作边界；真实支付、商户凭证和 license 签发私钥不在 MMMail 公开仓内。',
    noAvailableAction: '当前没有可执行的订阅操作。'
  }
};
