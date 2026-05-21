import zhCN from './zh-cn';

const local: App.I18n.Schema = {
  ...zhCN,
  system: {
    ...zhCN.system,
    title: 'MMMail'
  },
  route: {
    ...zhCN.route,
    login: '登入'
  },
  page: {
    ...zhCN.page,
    login: {
      ...zhCN.page.login,
      common: {
        ...zhCN.page.login.common,
        loginOrRegister: '登入 / 註冊',
        userNamePlaceholder: '請輸入使用者名稱',
        emailPlaceholder: '請輸入電子郵件',
        passwordPlaceholder: '請輸入密碼',
        confirmPasswordPlaceholder: '請再次輸入密碼',
        loginSuccess: '登入成功',
        welcomeBack: '歡迎回來，{userName}！'
      },
      pwdLogin: {
        ...zhCN.page.login.pwdLogin,
        title: '密碼登入',
        rememberMe: '記住我',
        forgetPassword: '忘記密碼？',
        register: '建立帳戶'
      },
      codeLogin: {
        ...zhCN.page.login.codeLogin,
        unavailable: '驗證碼登入暫未接入後端服務，請使用電子郵件密碼登入'
      },
      register: {
        ...zhCN.page.login.register,
        title: '建立帳戶'
      },
      resetPwd: {
        ...zhCN.page.login.resetPwd,
        title: '重設密碼',
        unavailable: '重設密碼暫未接入後端服務，請聯絡管理員處理'
      }
    },
    accessGate: {
      ...zhCN.page.accessGate,
      backendEntitlement: {
        requiredEdition: '所需版本',
        currentEdition: '目前版本',
        upgradeAction: '升級操作'
      }
    },
    mail: zhCN.page.mail,
    calendar: zhCN.page.calendar,
    drive: zhCN.page.drive,
    driveSecureShare: zhCN.page.driveSecureShare,
    publicShare: zhCN.page.publicShare,
    workspace: zhCN.page.workspace,
    settings: zhCN.page.settings,
    license: {
      ...zhCN.page.license,
      title: '授權憑證',
      state: '授權狀態',
      noEdition: '未授權版本',
      features: '已啟用能力',
      externalBillingStatus: '外部計費狀態',
      expiresAt: '到期時間',
      syncedAt: '同步時間',
      licenseFile: '授權檔案',
      licenseFileHint: '拖入 MMMail 授權簽發方匯出的 .license 或 JSON 簽名檔案。',
      licenseFileRequired: '請選擇授權檔案',
      statusMessage: '狀態訊息',
      requiredAction: '所需操作',
      upload: '上傳授權',
      uploadFile: '選擇授權檔案',
      uploadFailed: '授權上傳失敗',
      loadFailed: '授權狀態載入失敗',
      uploadAccepted: '後端已驗證並儲存授權',
      refreshEntitlementsFailed: '授權已儲存，但目前工作階段權益重新整理失敗，請重新登入後再繼續。',
      refresh: '重新整理狀態與權益',
      openSettings: '開啟授權上傳'
    },
    oidc: {
      ...zhCN.page.oidc,
      title: 'OIDC 單一登入',
      configure: '設定 OIDC',
      unavailableTitle: 'OIDC 設定服務尚未接入',
      unavailableDescription: '目前入口只暴露 Business 權益邊界，真實設定介面會在 BUS-01 後端完成後啟用。'
    },
    notifications: zhCN.page.notifications,
    domains: zhCN.page.domains,
    webPush: zhCN.page.webPush,
    docs: zhCN.page.docs,
    sheets: zhCN.page.sheets,
    pass: zhCN.page.pass,
    collaboration: zhCN.page.collaboration,
    commandCenter: zhCN.page.commandCenter,
    admin: zhCN.page.admin,
    contacts: zhCN.page.contacts,
    wallet: zhCN.page.wallet,
    vpn: zhCN.page.vpn,
    meet: zhCN.page.meet,
    authenticator: zhCN.page.authenticator,
    community: zhCN.page.community,
    simpleLogin: zhCN.page.simpleLogin,
    standardNotes: zhCN.page.standardNotes,
    mailFilters: zhCN.page.mailFilters,
    driveVersions: zhCN.page.driveVersions,
    billing: {
      ...zhCN.page.billing,
      loadFailed: '計費狀態載入失敗',
      externalBillingStatus: '外部計費狀態',
      licenseBridgeTitle: '離線授權入口',
      licenseBridgeDescription: '上傳廠商簽發的授權檔案後，後端會離線驗簽並重新整理目前組織權益。',
      licenseBridgeStatusMessage: '授權狀態訊息',
      licenseBridgeRequiredAction: '所需授權操作',
      publicRepoBoundary: '公開倉計費邊界',
      publicRepoBoundaryDescription:
        '此頁面只記錄報價、外部狀態和訂閱操作邊界；真實支付、商戶憑證和 license 簽發私鑰不在 MMMail 公開倉內。',
      noAvailableAction: '目前沒有可執行的訂閱操作。'
    }
  }
};

export default local;
