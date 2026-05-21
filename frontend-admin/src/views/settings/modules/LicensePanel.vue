<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import type { UploadCustomRequestOptions } from 'naive-ui';
import {
  NAlert,
  NButton,
  NCard,
  NDescriptions,
  NDescriptionsItem,
  NSpace,
  NTag,
  NUpload,
  NUploadDragger
} from 'naive-ui';
import { readCommercialLicenseStatus, uploadCommercialLicenseFile } from '@/service/api';
import { $t } from '@/locales';
import { formatApiFailure } from '@/utils/api-error';
import { useAuthStore } from '@/store/modules/auth';

defineOptions({
  name: 'SettingsLicensePanel'
});

type LicenseTagType = 'default' | 'error' | 'info' | 'success' | 'warning';

const licenseStatus = ref<Api.Billing.CommercialLicenseStatus | null>(null);
const loading = ref(false);
const uploading = ref(false);
const panelError = ref('');
const authStore = useAuthStore();

const currentState = computed(() => licenseStatus.value?.state || 'MISSING');
const currentEdition = computed(() => licenseStatus.value?.edition || $t('page.license.noEdition'));
const currentFeatures = computed(() => licenseStatus.value?.features.join(', ') || $t('common.noData'));
const externalBillingStatus = computed(() => licenseStatus.value?.externalBillingStatus || $t('common.noData'));
const expiresAt = computed(() => licenseStatus.value?.expiresAt || $t('common.noData'));
const syncedAt = computed(() => licenseStatus.value?.syncedAt || $t('common.noData'));
const statusMessage = computed(() => licenseStatus.value?.message || $t('common.noData'));
const requiredAction = computed(() => licenseStatus.value?.requiredAction || $t('common.noData'));

const stateTagType = computed<LicenseTagType>(() => {
  if (currentState.value === 'ACTIVE') return 'success';
  if (currentState.value === 'EXPIRED') return 'warning';
  if (currentState.value === 'INVALID') return 'error';
  return 'default';
});

function clearLicenseStatus() {
  licenseStatus.value = null;
}

async function loadLicenseStatus() {
  loading.value = true;
  panelError.value = '';
  try {
    const { data, error } = await readCommercialLicenseStatus();
    if (!error) {
      licenseStatus.value = data;
      return;
    }
    clearLicenseStatus();
    panelError.value = formatApiFailure(error, $t('page.license.loadFailed'));
  } finally {
    loading.value = false;
  }
}

async function submitLicenseFile(options: UploadCustomRequestOptions) {
  const file = options.file.file;
  if (!file) {
    panelError.value = $t('page.license.licenseFileRequired');
    options.onError();
    return;
  }

  uploading.value = true;
  panelError.value = '';
  try {
    const { data, error } = await uploadCommercialLicenseFile(file);
    if (!error) {
      licenseStatus.value = data;
      if (!(await authStore.refreshUserInfo())) {
        panelError.value = $t('page.license.refreshEntitlementsFailed');
        options.onError();
        return;
      }
      options.onFinish();
      window.$message?.success($t('page.license.uploadAccepted'));
      return;
    }
    clearLicenseStatus();
    panelError.value = formatApiFailure(error, $t('page.license.uploadFailed'));
    options.onError();
  } finally {
    uploading.value = false;
  }
}

async function refreshLicenseStatusAndEntitlements() {
  await loadLicenseStatus();
  if (panelError.value) {
    return;
  }
  if (!(await authStore.refreshUserInfo())) {
    panelError.value = $t('page.license.refreshEntitlementsFailed');
  }
}

onMounted(loadLicenseStatus);
</script>

<template>
  <NCard class="card-wrapper license-panel" :title="$t('page.license.title')">
    <NSpace data-testid="license-a11y-scope" vertical :size="16">
      <NDescriptions :column="1" bordered size="small">
        <NDescriptionsItem :label="$t('page.license.state')">
          <NSpace align="center">
            <NTag :type="stateTagType">{{ currentState }}</NTag>
            <span>{{ currentEdition }}</span>
          </NSpace>
        </NDescriptionsItem>
        <NDescriptionsItem :label="$t('page.license.features')">
          {{ currentFeatures }}
        </NDescriptionsItem>
        <NDescriptionsItem :label="$t('page.license.externalBillingStatus')">
          {{ externalBillingStatus }}
        </NDescriptionsItem>
        <NDescriptionsItem :label="$t('page.license.expiresAt')">
          {{ expiresAt }}
        </NDescriptionsItem>
        <NDescriptionsItem :label="$t('page.license.syncedAt')">
          {{ syncedAt }}
        </NDescriptionsItem>
        <NDescriptionsItem :label="$t('page.license.statusMessage')">
          {{ statusMessage }}
        </NDescriptionsItem>
        <NDescriptionsItem :label="$t('page.license.requiredAction')">
          {{ requiredAction }}
        </NDescriptionsItem>
      </NDescriptions>

      <NAlert v-if="panelError" type="error" :title="$t('common.error')">
        {{ panelError }}
      </NAlert>

      <NUpload
        :custom-request="submitLicenseFile"
        :disabled="uploading"
        :max="1"
        :show-file-list="false"
        accept=".license,.json,.txt,application/json,text/plain"
      >
        <NUploadDragger>
          <div class="license-upload-title">{{ $t('page.license.uploadFile') }}</div>
          <div class="license-upload-hint">{{ $t('page.license.licenseFileHint') }}</div>
          <NButton class="license-upload-button" type="primary" :loading="uploading" :disabled="uploading">
            {{ $t('page.license.upload') }}
          </NButton>
        </NUploadDragger>
      </NUpload>

      <NSpace>
        <NButton :loading="loading" @click="refreshLicenseStatusAndEntitlements">
          {{ $t('page.license.refresh') }}
        </NButton>
      </NSpace>
    </NSpace>
  </NCard>
</template>

<style scoped>
.license-panel :deep(.n-descriptions-table-content) {
  word-break: break-word;
}

.license-upload-title {
  color: var(--n-text-color-1);
  font-size: 14px;
  font-weight: 600;
}

.license-upload-hint {
  color: var(--n-text-color-3);
  font-size: 12px;
  line-height: 1.5;
  margin-top: 6px;
}

.license-upload-button {
  margin-top: 12px;
}
</style>
