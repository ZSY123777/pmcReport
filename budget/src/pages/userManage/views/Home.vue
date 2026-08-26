<template>
  <FileVaultAuthShell
    class="um-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="用户管理"
    login-title="用户管理登录"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="um-root">
      <div v-if="!authenticated" class="um-placeholder" />

      <template v-else>
        <header class="um-main-header">
          <h2 class="um-main-title">{{ currentMeta.title }}</h2>
          <p class="um-main-desc">{{ currentMeta.desc }}</p>
        </header>

        <div v-if="forbidden" class="um-panel um-forbidden">
          <p>{{ forbiddenMsg }}</p>
        </div>

        <div v-else class="um-panel">
          <AccountsPanel v-if="activeTab === 'accounts' && canManageAccounts" />
          <OutThRolesPanel v-else-if="activeTab === 'outTH' && canGrantOutTh" />
          <PageAccessPanel v-else-if="activeTab === 'pageAccess' && canManagePageAccess" />
          <div v-else class="um-forbidden inner">
            <p>当前账号没有任何可管理的权限模块</p>
          </div>
        </div>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import {
  FileVaultAuthShell,
  isManager
} from '@fileVaultAuth'
import {
  AccountsPanel,
  OutThRolesPanel,
  PageAccessPanel
} from '@userManage'

const route = useRoute()

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const forbidden = ref(false)
const forbiddenMsg = ref('')
const canManageAccounts = ref(false)
const canGrantOutTh = ref(false)
const canManagePageAccess = ref(false)
const activeTab = ref('accounts')
const permReady = ref(false)

const TAB_META = {
  accounts: {
    title: '账号管理',
    desc: '全局账号：新增、改名、改密、启禁用'
  },
  outTH: {
    title: '外发泰国权限',
    desc: 'OutTH 台账角色授权（超级管理员 / PMC / 物料管理员 / 查看）'
  },
  pageAccess: {
    title: '权限管理',
    desc: '左已授权 · 右未授权，调整后自动保存'
  }
}

const availableTabs = computed(() => {
  const tabs = []
  if (canManageAccounts.value) tabs.push('accounts')
  if (canGrantOutTh.value) tabs.push('outTH')
  if (canManagePageAccess.value) tabs.push('pageAccess')
  return tabs
})

const currentMeta = computed(() => {
  return TAB_META[activeTab.value] || {
    title: '用户管理',
    desc: '统一管理账号与各业务模块权限'
  }
})

function readTabFromQuery() {
  const q = String(route.query.tab || '').trim()
  if (q === 'outTH' || q === 'outth' || q === 'out-th') return 'outTH'
  if (q === 'pageAccess' || q === 'pages' || q === 'page-access' || q === 'rbac') return 'pageAccess'
  if (q === 'accounts' || q === 'account' || q === 'users') return 'accounts'
  return ''
}

function syncTab() {
  const tabs = availableTabs.value
  if (!tabs.length) return
  const fromQuery = readTabFromQuery()
  if (fromQuery && tabs.includes(fromQuery)) {
    activeTab.value = fromQuery
  } else if (!tabs.includes(activeTab.value)) {
    activeTab.value = tabs[0]
  }
}

async function refreshPermissions() {
  const ok = !!(authIsManager.value || isManager())
  canManageAccounts.value = ok
  canGrantOutTh.value = ok
  canManagePageAccess.value = ok
  if (!ok) {
    forbidden.value = true
    forbiddenMsg.value = '无权访问，仅超级管理员可进入'
  } else {
    forbidden.value = false
  }
  permReady.value = true
  await nextTick()
  syncTab()
}

async function onAuthReady() {
  await refreshPermissions()
}

watch(
  () => route.query.tab,
  () => {
    if (permReady.value) syncTab()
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
</style>
