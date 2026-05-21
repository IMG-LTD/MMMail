export const v22CommercialPageLocale = {
  accessGate: {
    backendEntitlement: {
      requiredEdition: 'Required edition',
      currentEdition: 'Current edition',
      upgradeAction: 'Upgrade action'
    }
  },
  publicShare: {
    title: 'Public share',
    password: 'Access password',
    passwordHint: 'Password hint',
    localKeyNotice: 'The key is only used locally in this browser and is never sent with API requests.',
    download: 'Download file',
    encrypted: 'End-to-end encrypted'
  },
  license: {
    title: 'License',
    state: 'License state',
    noEdition: 'Unlicensed edition',
    features: 'Enabled features',
    externalBillingStatus: 'External billing status',
    expiresAt: 'Expires at',
    syncedAt: 'Synced at',
    licenseFile: 'License file',
    licenseFileHint: 'Drop a signed .license or JSON file exported by the MMMail license issuer.',
    licenseFileRequired: 'Select a license file',
    statusMessage: 'Status message',
    requiredAction: 'Required action',
    upload: 'Upload license',
    uploadFile: 'Choose license file',
    uploadFailed: 'License upload failed',
    loadFailed: 'License status failed to load',
    uploadAccepted: 'The backend verified and saved the license',
    refreshEntitlementsFailed:
      'The license was saved, but this session could not refresh entitlements. Sign in again before continuing.',
    refresh: 'Refresh status and entitlements',
    openSettings: 'Open license upload'
  },
  oidc: {
    title: 'OIDC single sign-on',
    configure: 'Configure OIDC',
    unavailableTitle: 'OIDC configuration service is not connected',
    unavailableDescription:
      'This entry only exposes the Business entitlement boundary until the BUS-01 backend is shipped.'
  },
  billing: {
    title: 'Billing',
    plan: 'Current plan',
    subscriptions: 'Subscriptions',
    invoices: 'Invoices',
    paymentMethods: 'Payment methods',
    offers: 'Offers',
    invoice: 'Invoice',
    offer: 'Offer',
    quote: 'Quote preview',
    checkoutDraft: 'Draft',
    billingCycle: 'Billing cycle',
    cycleMonthly: 'Monthly',
    cycleAnnual: 'Annual',
    seatCount: 'Seats',
    defaultPayment: 'Default payment method',
    paymentMethodType: 'Payment method type',
    paymentMethodCard: 'Card',
    paymentMethodPaypal: 'PayPal',
    paymentMethodBitcoin: 'Bitcoin',
    paymentMethodCash: 'Cash',
    total: 'Total',
    runAction: 'Run subscription action',
    addPaymentMethod: 'Add payment method',
    createQuote: 'Create quote',
    createDraft: 'Create draft',
    actionFailed: 'Billing action failed',
    loadFailed: 'Billing data failed to load',
    externalBillingStatus: 'External billing status',
    licenseBridgeTitle: 'Offline license entry',
    licenseBridgeDescription:
      'Upload a vendor-issued license file so the backend can verify it offline and refresh this organization.',
    licenseBridgeStatusMessage: 'License status message',
    licenseBridgeRequiredAction: 'Required license action',
    publicRepoBoundary: 'Public repository billing boundary',
    publicRepoBoundaryDescription:
      'This page records quotes, external state, and subscription action boundaries. Live payment, merchant credentials, and license signing private keys are outside the public MMMail repository.',
    noAvailableAction: 'There is no available subscription action right now.'
  }
};
