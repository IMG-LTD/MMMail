import { computed } from 'vue';
import { $t } from '@/locales';

export function useBillingCycleOptions() {
  return computed(() => [
    { label: $t('page.billing.cycleMonthly'), value: 'MONTHLY' },
    { label: $t('page.billing.cycleAnnual'), value: 'ANNUAL' }
  ]);
}

export function usePaymentMethodTypeOptions() {
  return computed(() => [
    { label: $t('page.billing.paymentMethodCard'), value: 'CARD' },
    { label: $t('page.billing.paymentMethodPaypal'), value: 'PAYPAL' },
    { label: $t('page.billing.paymentMethodBitcoin'), value: 'BITCOIN' },
    { label: $t('page.billing.paymentMethodCash'), value: 'CASH' }
  ]);
}
