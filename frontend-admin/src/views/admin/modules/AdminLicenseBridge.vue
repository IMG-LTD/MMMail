<script setup lang="ts">
import { computed } from 'vue';
import { useRouter } from 'vue-router';
import { NAlert, NButton, NSpace, NTag } from 'naive-ui';
import { $t } from '@/locales';

defineOptions({ name: 'AdminLicenseBridge' });

type LicenseState = Api.Billing.CommercialLicenseState | 'MISSING';
type AlertType = 'success' | 'warning' | 'error' | 'info';
type TagType = 'success' | 'warning' | 'error' | 'default';

const props = defineProps<{
  status: Api.Billing.CommercialLicenseStatus | null;
}>();

const router = useRouter();

const stateText = computed<LicenseState>(() => props.status?.state || 'MISSING');
const editionText = computed(() => props.status?.edition || $t('page.license.noEdition'));
const stateTagType = computed<TagType>(() => {
  if (stateText.value === 'ACTIVE') return 'success';
  if (stateText.value === 'EXPIRED') return 'warning';
  if (stateText.value === 'INVALID') return 'error';
  return 'default';
});
const alertType = computed<AlertType>(() => {
  if (stateText.value === 'ACTIVE') return 'success';
  if (stateText.value === 'INVALID') return 'error';
  if (stateText.value === 'EXPIRED') return 'warning';
  return 'info';
});
const statusRows = computed(() =>
  [
    {
      key: 'message',
      labelKey: 'page.billing.licenseBridgeStatusMessage' as App.I18n.I18nKey,
      value: props.status?.message || ''
    },
    {
      key: 'requiredAction',
      labelKey: 'page.billing.licenseBridgeRequiredAction' as App.I18n.I18nKey,
      value: props.status?.requiredAction || ''
    },
    {
      key: 'externalBillingStatus',
      labelKey: 'page.license.externalBillingStatus' as App.I18n.I18nKey,
      value: props.status?.externalBillingStatus || ''
    },
    {
      key: 'expiresAt',
      labelKey: 'page.license.expiresAt' as App.I18n.I18nKey,
      value: props.status?.expiresAt || ''
    },
    {
      key: 'syncedAt',
      labelKey: 'page.license.syncedAt' as App.I18n.I18nKey,
      value: props.status?.syncedAt || ''
    }
  ].filter(row => row.value)
);

function openLicenseSettings() {
  router.push('/settings#license');
}
</script>

<template>
  <NSpace vertical :size="12">
    <NAlert :type="alertType" :title="$t('page.billing.licenseBridgeTitle')">
      <NSpace vertical :size="12">
        <NSpace align="center" :wrap="true">
          <span>{{ $t('page.billing.licenseBridgeDescription') }}</span>
          <NTag :type="stateTagType">{{ stateText }}</NTag>
          <span>{{ editionText }}</span>
        </NSpace>
        <dl v-if="statusRows.length" class="admin-license-bridge__details">
          <div v-for="row in statusRows" :key="row.key" class="admin-license-bridge__detail-row">
            <dt>{{ $t(row.labelKey) }}</dt>
            <dd>{{ row.value }}</dd>
          </div>
        </dl>
        <NSpace justify="end">
          <NButton type="primary" secondary @click="openLicenseSettings">
            {{ $t('page.license.openSettings') }}
          </NButton>
        </NSpace>
      </NSpace>
    </NAlert>
    <NAlert type="warning" :title="$t('page.billing.publicRepoBoundary')">
      {{ $t('page.billing.publicRepoBoundaryDescription') }}
    </NAlert>
  </NSpace>
</template>

<style scoped>
.admin-license-bridge__details {
  display: grid;
  gap: 8px;
  margin: 0;
}

.admin-license-bridge__detail-row {
  display: grid;
  grid-template-columns: minmax(128px, 0.32fr) 1fr;
  gap: 12px;
}

.admin-license-bridge__detail-row dt {
  color: var(--n-text-color-3, #6b7280);
}

.admin-license-bridge__detail-row dd {
  min-width: 0;
  margin: 0;
  word-break: break-word;
}
</style>
