import { request } from '../request';

export function readCommercialLicenseStatus() {
  return request<Api.Billing.CommercialLicenseStatus>({ url: '/api/v2/billing/license/status' });
}

export function uploadCommercialLicense(data: Api.Billing.CommercialLicenseUploadPayload) {
  return request<Api.Billing.CommercialLicenseStatus>({
    url: '/api/v2/billing/license',
    method: 'post',
    data
  });
}

export function uploadCommercialLicenseFile(file: File) {
  const formData = new FormData();
  formData.append('file', file);

  return request<Api.Billing.CommercialLicenseStatus>({
    url: '/api/v2/billing/license/file',
    method: 'post',
    data: formData
  });
}
