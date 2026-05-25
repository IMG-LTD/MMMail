declare namespace Api {
  namespace Billing {
    type CommercialLicenseState = 'MISSING' | 'ACTIVE' | 'EXPIRED' | 'INVALID';

    interface CommercialLicenseUploadPayload {
      licenseKey: string;
    }

    interface CommercialLicenseStatus {
      orgId: string;
      state: CommercialLicenseState;
      edition: string;
      features: string[];
      externalBillingStatus: string;
      expiresAt?: string;
      syncedAt?: string;
      requiredAction?: string;
      message?: string;
    }
  }
}
