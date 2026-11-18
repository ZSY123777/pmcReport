<template>
  <div class="out-th-roles-panel">
    <el-tabs v-model="activeTab" class="roles-tabs">
      <el-tab-pane label="用户授权" name="users">
        <div class="toolbar">
          <el-input
            v-model="keyword"
            clearable
            size="small"
            placeholder="搜索用户名"
            style="width: 200px"
          />
          <el-button :loading="loading" @click="loadData">刷新</el-button>
          <span class="toolbar-hint">
            共 {{ displayRows.length }} 人 · 超管在权限矩阵里，不在本页选 · 本页角色：PMC / 物料管理员 / 查看
          </span>
        </div>
        <p class="hint">
          本页只配置 PMC、物料管理员、查看。超管就是权限矩阵里的「超管」，不在这里选。未授权用户也会列出，可直接在「角色」列选择后保存。
        </p>
        <el-table
          v-loading="loading || saving"
          :data="filteredRows"
          border
          size="small"
          height="100%"
          empty-text="暂无用户"
          class="role-table"
        >
          <el-table-column prop="username" label="用户" min-width="120" />
          <el-table-column label="账号状态" width="88" align="center">
            <template #default="{ row }">
              <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
                {{ row.enabled ? '启用' : '禁用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="角色" width="180">
            <template #default="{ row }">
              <span v-if="row.lockedSuper" class="manager-text">超管（全部权限）</span>
              <el-select
                v-else
                :model-value="row.roleCode || ''"
                placeholder="未授权"
                clearable
                size="small"
                style="width: 150px"
                :disabled="!row.enabled || saving"
                @change="(val) => onRoleChange(row, val)"
              >
                <el-option
                  v-for="item in OUT_TH_ROLE_OPTIONS"
                  :key="item.value"
                  :label="item.label"
                  :value="item.value"
                />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column prop="grantedBy" label="授权人" width="100">
            <template #default="{ row }">{{ row.lockedSuper ? '—' : row.grantedBy || '—' }}</template>
          </el-table-column>
          <el-table-column label="授权时间" min-width="160">
            <template #default="{ row }">
              {{ row.lockedSuper ? '—' : formatTime(row.createdAt) }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="90" align="center">
            <template #default="{ row }">
              <el-button
                v-if="!row.frameworkSuper && row.roleCode && row.roleCode !== 'super_admin'"
                link
                type="danger"
                size="small"
                :disabled="saving"
                @click="removeUser(row.username)"
              >
                取消
              </el-button>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="角色权限" name="matrix">
        <div class="toolbar">
          <el-button type="primary" :loading="matrixSaving" :disabled="!matrixDirty" @click="saveMatrix">
            保存
          </el-button>
          <el-button :disabled="matrixSaving" @click="resetMatrixToDefaults">恢复默认</el-button>
          <el-button :loading="matrixLoading" @click="loadMatrix">刷新</el-button>
          <span class="toolbar-hint">
            超管可改 · 超管始终全权限 ·
            <template v-if="matrixMeta.updatedBy">
              上次：{{ matrixMeta.updatedBy }} {{ matrixMeta.updatedAt || '' }}
            </template>
            <template v-else>尚未保存过自定义配置时使用默认矩阵</template>
          </span>
        </div>
        <p class="hint">
          勾选即授予对应角色能力；保存后立即影响接口鉴权。已登录用户需刷新页面后菜单才完全同步。角色在外发泰国页面左侧「权限管控」里维护。
        </p>
        <el-table
          v-loading="matrixLoading || matrixSaving"
          :data="catalogRows"
          border
          size="small"
          height="100%"
          empty-text="暂无能力项"
          class="role-table matrix-table"
        >
          <el-table-column prop="label" label="能力" min-width="180" fixed />
          <el-table-column
            v-for="role in matrixRoles"
            :key="role"
            :label="roleLabel(role)"
            min-width="120"
            align="center"
          >
            <template #default="{ row }">
              <el-checkbox
                :model-value="!!draftMatrix?.[role]?.[row.key]"
                :disabled="matrixSaving"
                @change="(val) => setDraftFlag(role, row.key, val)"
              />
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatApiError } from '@fileVaultAuth'
import {
  OUT_TH_ROLE_OPTIONS,
  OUT_TH_ROLE_PERM_ROLE_LABELS,
  addOutThPageAdmin,
  getOutThRolePermissions,
  listOutThPageAdmins,
  listOutThRoleAccounts,
  removeOutThPageAdmin,
  saveOutThRolePermissions
} from '../outThAdminApi'

const activeTab = ref('users')
const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const allUsers = ref([])
const keyword = ref('')

const matrixLoading = ref(false)
const matrixSaving = ref(false)
const catalogRows = ref([])
const matrixRoles = ref(['pmc', 'material_admin', 'viewer'])
const draftMatrix = ref(null)
const savedMatrix = ref(null)
const defaultsMatrix = ref(null)
const matrixMeta = ref({ updatedBy: '', updatedAt: '' })

const grantByUser = computed(() => {
  const map = new Map()
  for (const row of rows.value) {
    const name = String(row?.username || '').trim()
    if (name) map.set(name.toLowerCase(), row)
  }
  return map
})

/** 全部用户明示（含超管、未授权、禁用） */
const displayRows = computed(() => {
  return allUsers.value
    .filter((u) => u?.username)
    .map((u) => {
      const username = String(u.username)
      const grant = grantByUser.value.get(username.toLowerCase())
      const roleCode = grant?.roleCode || grant?.role_code || ''
      return {
        username,
        enabled: u.enabled !== false,
        frameworkSuper: !!u.frameworkSuper,
        lockedSuper: !!u.frameworkSuper || roleCode === 'super_admin',
        roleCode,
        roleLabel:
          grant?.roleLabel ||
          OUT_TH_ROLE_OPTIONS.find((o) => o.value === roleCode)?.label ||
          roleCode ||
          '',
        grantedBy: grant?.grantedBy || '',
        createdAt: grant?.createdAt || ''
      }
    })
    .sort((a, b) => {
      if (a.lockedSuper !== b.lockedSuper) return a.lockedSuper ? -1 : 1
      if (!!a.roleCode !== !!b.roleCode) return a.roleCode ? -1 : 1
      if (a.enabled !== b.enabled) return a.enabled ? -1 : 1
      return a.username.localeCompare(b.username, 'zh')
    })
})

const filteredRows = computed(() => {
  const kw = String(keyword.value || '').trim().toLowerCase()
  if (!kw) return displayRows.value
  return displayRows.value.filter((r) => r.username.toLowerCase().includes(kw))
})

const matrixDirty = computed(() => {
  if (!draftMatrix.value || !savedMatrix.value) return false
  return JSON.stringify(draftMatrix.value) !== JSON.stringify(savedMatrix.value)
})

function roleLabel(role) {
  return OUT_TH_ROLE_PERM_ROLE_LABELS[role] || role
}

function formatTime(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 19)
}

function cloneMatrix(m) {
  return m ? JSON.parse(JSON.stringify(m)) : null
}

function setDraftFlag(role, key, val) {
  if (!draftMatrix.value) draftMatrix.value = {}
  if (!draftMatrix.value[role]) draftMatrix.value[role] = {}
  draftMatrix.value[role][key] = !!val
  // trigger reactivity
  draftMatrix.value = cloneMatrix(draftMatrix.value)
}

async function loadData() {
  loading.value = true
  try {
    const adminsRes = await listOutThPageAdmins()
    rows.value = Array.isArray(adminsRes?.data) ? adminsRes.data : []
  } catch (e) {
    rows.value = []
    ElMessage.error(formatApiError(e, '加载外发泰国授权失败'))
  }
  try {
    const usersRes = await listOutThRoleAccounts()
    allUsers.value = Array.isArray(usersRes) ? usersRes : Array.isArray(usersRes?.data) ? usersRes.data : []
  } catch (e) {
    allUsers.value = []
    ElMessage.error(formatApiError(e, '加载用户列表失败'))
  } finally {
    loading.value = false
  }
}

async function loadMatrix() {
  matrixLoading.value = true
  try {
    const res = await getOutThRolePermissions()
    const data = res?.data || {}
    catalogRows.value = Array.isArray(data.catalog) ? data.catalog : []
    matrixRoles.value = Array.isArray(data.roles) && data.roles.length
      ? data.roles
      : ['pmc', 'material_admin', 'viewer']
    const matrix = data.matrix || data.defaults || {}
    draftMatrix.value = cloneMatrix(matrix)
    savedMatrix.value = cloneMatrix(matrix)
    defaultsMatrix.value = cloneMatrix(data.defaults || matrix)
    matrixMeta.value = {
      updatedBy: data.updatedBy || '',
      updatedAt: data.updatedAt || ''
    }
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载角色权限失败'))
  } finally {
    matrixLoading.value = false
  }
}

function resetMatrixToDefaults() {
  if (!defaultsMatrix.value) {
    ElMessage.warning('暂无默认矩阵')
    return
  }
  draftMatrix.value = cloneMatrix(defaultsMatrix.value)
}

async function saveMatrix() {
  if (!draftMatrix.value || matrixSaving.value) return
  matrixSaving.value = true
  try {
    const res = await saveOutThRolePermissions(draftMatrix.value)
    const data = res?.data || {}
    const matrix = data.matrix || draftMatrix.value
    draftMatrix.value = cloneMatrix(matrix)
    savedMatrix.value = cloneMatrix(matrix)
    if (data.defaults) defaultsMatrix.value = cloneMatrix(data.defaults)
    if (Array.isArray(data.catalog)) catalogRows.value = data.catalog
    matrixMeta.value = {
      updatedBy: data.updatedBy || '',
      updatedAt: data.updatedAt || ''
    }
    ElMessage.success('角色权限已保存；相关用户请刷新页面后生效')
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存角色权限失败'))
  } finally {
    matrixSaving.value = false
  }
}

async function onRoleChange(row, val) {
  if (!row || row.lockedSuper || saving.value) return
  const name = String(row.username || '').trim()
  const roleCode = String(val || '').trim()
  if (!name) return

  if (!roleCode) {
    await removeUser(name, { silentConfirm: false })
    return
  }

  saving.value = true
  try {
    await addOutThPageAdmin(name, roleCode)
    const roleLabelText = OUT_TH_ROLE_OPTIONS.find((item) => item.value === roleCode)?.label || roleCode
    ElMessage.success(`已更新 ${name} 的角色：${roleLabelText}`)
    await loadData()
  } catch (e) {
    ElMessage.error(formatApiError(e, '授权失败'))
    await loadData()
  } finally {
    saving.value = false
  }
}

async function removeUser(username, { silentConfirm } = {}) {
  if (!silentConfirm) {
    try {
      await ElMessageBox.confirm(`确定取消「${username}」的外发泰国管理授权？`, '取消授权', {
        type: 'error',
        confirmButtonText: '确定',
        cancelButtonText: '取消'
      })
    } catch {
      await loadData()
      return
    }
  }
  saving.value = true
  try {
    await removeOutThPageAdmin(username)
    ElMessage.success('已取消授权')
    await loadData()
  } catch (e) {
    ElMessage.error(formatApiError(e, '取消失败'))
    await loadData()
  } finally {
    saving.value = false
  }
}

watch(activeTab, (tab) => {
  if (tab === 'matrix' && !draftMatrix.value && !matrixLoading.value) {
    loadMatrix()
  }
})

onMounted(() => {
  loadData()
})

defineExpose({ loadData, loadMatrix })
</script>

<style scoped>
.out-th-roles-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.roles-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.roles-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}

.roles-tabs :deep(.el-tab-pane) {
  height: 100%;
  display: flex;
  flex-direction: column;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 8px;
  align-items: center;
  flex-shrink: 0;
}

.toolbar-hint {
  font-size: 12px;
  color: #9a9286;
}

.hint {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.45;
  color: #9a9286;
  flex-shrink: 0;
}

.role-table {
  width: 100%;
  flex: 1;
  min-height: 0;
  background: #fffdf8;
}

.manager-text {
  color: #a67c52;
  font-weight: 600;
  font-size: 13px;
}

.muted {
  color: #c4bcb0;
}
</style>
