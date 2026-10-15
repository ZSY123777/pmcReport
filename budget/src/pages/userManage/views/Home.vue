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
          <h2 class="um-main-title">用户管理</h2>
          <p class="um-main-desc">三个模块：账号 · 外发泰国权限 · 权限管理；产销汇总在「角色可见页面」分普通/管理</p>
        </header>

        <div v-if="forbidden" class="um-panel um-forbidden">
          <p>{{ forbiddenMsg }}</p>
        </div>

        <template v-else>
          <nav v-if="moduleTabs.length" class="um-modules" aria-label="管理模块">
            <button
              v-for="tab in moduleTabs"
              :key="tab.key"
              type="button"
              class="um-module-btn"
              :class="{ active: activeTab === tab.key }"
              @click="switchTab(tab.key)"
            >
              <span class="um-module-title">{{ tab.title }}</span>
              <span class="um-module-desc">{{ tab.desc }}</span>
            </button>
          </nav>

          <div class="um-panel">
            <AccountsPanel v-if="activeTab === 'accounts' && canManageAccounts" />
            <OutThRolesPanel v-else-if="activeTab === 'outTH' && canGrantOutTh" />
            <PageAccessPanel v-else-if="activeTab === 'pageAccess' && canManagePageAccess" />
            <div v-else class="um-forbidden inner">
              <p>当前账号没有任何可管理的权限模块</p>
            </div>
          </div>
        </template>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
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
const router = useRouter()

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
    desc: '全部用户 · 新增改密启禁用'
  },
  outTH: {
    title: '外发泰国权限',
    desc: '全部用户 · 台账角色'
  },
  pageAccess: {
    title: '权限管理',
    desc: '角色、可见页面、PVA 看全部'
  }
}

const moduleTabs = computed(() => {
  const tabs = []
  if (canManageAccounts.value) tabs.push({ key: 'accounts', ...TAB_META.accounts })
  if (canGrantOutTh.value) tabs.push({ key: 'outTH', ...TAB_META.outTH })
  if (canManagePageAccess.value) tabs.push({ key: 'pageAccess', ...TAB_META.pageAccess })
  return tabs
})

const availableTabs = computed(() => moduleTabs.value.map((t) => t.key))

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

function switchTab(key) {
  if (!availableTabs.value.includes(key) || key === activeTab.value) return
  activeTab.value = key
  router.replace({ query: { ...route.query, tab: key } })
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

.um-modules {
  flex-shrink: 0;
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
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
