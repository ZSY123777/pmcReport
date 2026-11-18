<template>
  <FileVaultAuthShell
    class="um-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="账号管理"
    login-title="账号管理登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="um-root">
      <div v-if="!authenticated" class="um-placeholder" />

      <template v-else>
        <div v-if="forbidden" class="um-panel um-forbidden">
          <p>{{ forbiddenMsg }}</p>
        </div>
        <div v-else class="um-panel">
          <AccountsPanel />
        </div>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  FileVaultAuthShell,
  isManager
} from '@fileVaultAuth'
import {
  AccountsPanel,
  fetchMyVisiblePages
} from '@userManage'

const route = useRoute()

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const forbidden = ref(false)
const forbiddenMsg = ref('')

function redirectLegacy() {
  const q = String(route.query.tab || '').trim()
  const embed = window.location.search.includes('embed=1') ? '?embed=1' : ''
  if (q === 'outTH' || q === 'outth' || q === 'out-th') {
    window.location.replace('/outTH/' + embed)
    return true
  }
  if (q === 'pageAccess' || q === 'pages' || q === 'page-access' || q === 'rbac') {
    window.location.replace('/accessMatrix/' + embed)
    return true
  }
  return false
}

async function refreshPermissions() {
  if (redirectLegacy()) return
  const mgr = !!(authIsManager.value || isManager())
  let keys = []
  try {
    const vis = await fetchMyVisiblePages(authUsername.value)
    keys = Array.isArray(vis?.pageKeys) ? vis.pageKeys.map(String) : []
  } catch {
    keys = []
  }
  const ok = mgr || keys.includes('userManage')
  forbidden.value = !ok
  forbiddenMsg.value = ok ? '' : '无权访问账号管理，请先在权限矩阵勾选「账号管理」'
}

async function onAuthReady() {
  await refreshPermissions()
}

watch(
  () => route.query.tab,
  () => {
    refreshPermissions()
  }
)

onMounted(() => {
  if (authenticated.value) {
    refreshPermissions()
  }
})
</script>

<style scoped>
.um-root {
  --um-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --um-paper: #f5f0e6;
  --um-surface: #fffdf8;
  --um-text: #2c2820;
  --um-text-secondary: #6b6458;
  --um-text-tertiary: #9a9286;
  --um-primary: #b8956a;
  --um-primary-strong: #a67c52;
  --um-primary-soft: rgba(184, 149, 106, 0.14);
  --um-border: #e6ddd0;

  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  font-family: var(--um-font);
  font-size: 14px;
  color: var(--um-text);
  background: var(--um-paper);
  padding: 10px 14px 14px;
  box-sizing: border-box;
}

.um-placeholder {
  flex: 1;
}

.um-main-header {
  flex-shrink: 0;
  margin-bottom: 10px;
}

.um-main-title {
  margin: 0;
  font-size: 18px;
  font-weight: 800;
  color: var(--um-text);
  line-height: 1.3;
}

.um-main-desc {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--um-text-tertiary);
}

.um-modules {
  flex-shrink: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  margin-bottom: 10px;
}

.um-module-btn {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  padding: 10px 12px;
  border: 1px solid var(--um-border);
  background: var(--um-surface);
  color: var(--um-text);
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s, background 0.15s, box-shadow 0.15s;
}

.um-module-btn:hover {
  border-color: #d4c4a8;
  background: #fffaf0;
}

.um-module-btn.active {
  border-color: var(--um-primary);
  background: var(--um-primary-soft);
  box-shadow: inset 3px 0 0 var(--um-primary);
}

.um-module-title {
  font-size: 14px;
  font-weight: 700;
  line-height: 1.3;
}

.um-module-desc {
  font-size: 11px;
  color: var(--um-text-tertiary);
  line-height: 1.35;
}

.um-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: var(--um-surface);
  border: 1px solid var(--um-border);
  padding: 12px 14px;
  overflow: hidden;
}

.um-forbidden {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 14px;
  padding: 40px 20px;
  color: var(--um-text-secondary);
  font-size: 14px;
}

.um-forbidden.inner {
  border: none;
  padding: 24px 0;
}

.um-panel :deep(.accounts-panel),
.um-panel :deep(.out-th-roles-panel),
.um-panel :deep(.page-access-panel) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.um-panel :deep(.el-button--primary) {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
}

.um-panel :deep(.el-table) {
  --el-table-header-bg-color: #f7f1e6;
  --el-table-border-color: #e6ddd0;
  --el-table-row-hover-bg-color: rgba(184, 149, 106, 0.08);
}

.um-panel :deep(.el-table th.el-table__cell) {
  color: var(--um-text);
  font-weight: 700;
}

.um-panel :deep(.el-select .el-input__wrapper.is-focus),
.um-panel :deep(.el-input__wrapper.is-focus) {
  box-shadow: 0 0 0 1px var(--um-primary) inset;
}

@media (max-width: 900px) {
  .um-modules {
    grid-template-columns: 1fr;
  }
}
</style>
