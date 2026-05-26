<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { NAlert, NCard, NDataTable, NGi, NGrid, NSpace, NStatistic } from 'naive-ui';
import {
  listAdminDomains,
  listAdminMemberSessions,
  listAdminProductAccess,
  readAdminSummary,
  readCommercialLicenseStatus
} from '@/service/api';
import { ErrorState } from '@/components/feedback';
import { useOrgStore } from '@/store/modules/org';
import { $t } from '@/locales';
import { formatApiFailure } from '@/utils/api-error';
import AdminLicenseBridge from './modules/AdminLicenseBridge.vue';
import OidcSetupEntry from './modules/OidcSetupEntry.vue';
defineOptions({ name: 'Admin' });
const orgStore = useOrgStore();
const summary = ref<Api.Admin.Summary | null>(null);
const domains = ref<Api.Admin.Domain[]>([]);
const productAccess = ref<Api.Admin.ProductAccess[]>([]);
const sessions = ref<Api.Admin.MemberSession[]>([]);
const commercialLicenseStatus = ref<Api.Billing.CommercialLicenseStatus | null>(null);
const commercialLicenseLoadError = ref('');
const domainColumns = computed(() => [
  { title: $t('page.admin.domains'), key: 'domain' },
  { title: $t('page.notifications.status'), key: 'status' },
  { title: $t('page.drive.updatedAt'), key: 'updatedAt' }
]);
const accessColumns = computed(() => [
  { title: $t('page.admin.members'), key: 'userEmail' },
  { title: $t('page.settings.mailAddressMode'), key: 'role' },
  { title: $t('page.admin.productAccess'), key: 'enabledProductCount' }
]);
const sessionColumns = computed(() => [
  { title: $t('page.admin.sessions'), key: 'memberEmail' },
  { title: $t('page.settings.mailAddressMode'), key: 'role' },
  { title: $t('page.calendar.endAt'), key: 'expiresAt' }
]);

async function loadOrgAdmin() {
  const orgId = orgStore.currentOrgId;

  if (!orgId) {
    return;
  }

  const [summaryResult, domainsResult, accessResult, sessionsResult] = await Promise.all([
    readAdminSummary(orgId),
    listAdminDomains(orgId),
    listAdminProductAccess(orgId),
    listAdminMemberSessions(orgId)
  ]);

  if (!summaryResult.error) summary.value = summaryResult.data;
  if (!domainsResult.error) domains.value = domainsResult.data;
  if (!accessResult.error) productAccess.value = accessResult.data;
  if (!sessionsResult.error) sessions.value = sessionsResult.data;
}

async function loadCommercialLicenseStatus() {
  commercialLicenseLoadError.value = '';
  if (!orgStore.currentOrgId) {
    commercialLicenseStatus.value = null;
    return;
  }

  const { data, error } = await readCommercialLicenseStatus();
  if (!error) commercialLicenseStatus.value = data;
  if (error) {
    commercialLicenseStatus.value = null;
    commercialLicenseLoadError.value = formatApiFailure(error, $t('page.license.loadFailed'));
  }
}

async function loadAdmin() {
  await Promise.all([loadOrgAdmin(), loadCommercialLicenseStatus()]);
}

onMounted(loadAdmin);
</script>

<template>
  <div>
    <NSpace vertical :size="16">
      <ErrorState
        v-if="!orgStore.currentOrgId"
        compact
        :retryable="false"
        :title="$t('page.admin.title')"
        :description="$t('page.accessGate.forbidden.description')"
      />
      <NGrid :x-gap="16" :y-gap="16" responsive="screen" item-responsive>
        <NGi span="24 s:12 m:6">
          <NCard class="card-wrapper">
            <NStatistic :label="$t('page.admin.members')" :value="summary?.memberCount || 0" />
          </NCard>
        </NGi>
        <NGi span="24 s:12 m:6">
          <NCard class="card-wrapper">
            <NStatistic :label="$t('page.admin.domains')" :value="summary?.domainCount || 0" />
          </NCard>
        </NGi>
        <NGi span="24 s:12 m:6">
          <NCard class="card-wrapper">
            <NStatistic :label="$t('page.admin.productAccess')" :value="summary?.enabledProductCount || 0" />
          </NCard>
        </NGi>
        <NGi span="24 s:12 m:6">
          <NCard class="card-wrapper">
            <NStatistic :label="$t('page.settings.security')" :value="summary?.adminCount || 0" />
          </NCard>
        </NGi>
      </NGrid>

      <NGrid :x-gap="16" :y-gap="16" responsive="screen" item-responsive>
        <NGi span="24 m:8">
          <NCard class="card-wrapper" :title="$t('page.admin.domains')">
            <NDataTable :columns="domainColumns" :data="domains" />
          </NCard>
        </NGi>
        <NGi span="24 m:8">
          <NCard class="card-wrapper" :title="$t('page.admin.productAccess')">
            <NDataTable :columns="accessColumns" :data="productAccess" />
          </NCard>
        </NGi>
        <NGi span="24 m:8">
          <NCard class="card-wrapper" :title="$t('page.admin.sessions')">
            <NDataTable :columns="sessionColumns" :data="sessions" />
          </NCard>
        </NGi>
        <NGi span="24">
          <OidcSetupEntry />
        </NGi>
        <NGi span="24">
          <div data-testid="billing-status-a11y-scope">
            <NCard class="card-wrapper">
              <template #header>
                <h3 class="license-card-title">{{ $t('page.license.title') }}</h3>
              </template>
              <NSpace vertical :size="16">
                <NAlert v-if="commercialLicenseLoadError" type="error" :title="$t('page.license.loadFailed')">
                  <div class="api-error-detail">{{ commercialLicenseLoadError }}</div>
                </NAlert>
                <AdminLicenseBridge :status="commercialLicenseStatus" />
              </NSpace>
            </NCard>
          </div>
        </NGi>
      </NGrid>
    </NSpace>
  </div>
</template>

<style scoped>
.api-error-detail {
  white-space: pre-line;
}

.license-card-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.5;
}
</style>
