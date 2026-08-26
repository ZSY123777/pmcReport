<template>
  <div class="page-access-panel">
    <el-tabs v-model="innerTab" class="access-tabs">
      <el-tab-pane label="角色页面" name="roles">
        <div class="toolbar">
          <el-select
            v-model="activeRoleId"
            filterable
            placeholder="角色"
            style="width: 240px"
            @change="onRoleChange"
          >
            <el-option
              v-for="r in roles"
              :key="r.id"
              :label="roleOptionLabel(r)"
              :value="r.id"
            />
          </el-select>
          <el-button native-type="button" @click="openCreateRole">新建角色</el-button>
          <el-button
            native-type="button"
            type="danger"
            plain
            :disabled="!activeRole || activeRole.isSystem"
            @click="removeRole"
          >
            删除
          </el-button>
          <el-button native-type="button" :loading="loading" @click="reload">刷新</el-button>
        </div>

        <div v-loading="loading || savingPages" class="split">
          <div class="pane">
            <div class="pane-head">
              <span>已授权</span>
              <span class="count">{{ authorizedPages.length }}</span>
            </div>
            <div class="pane-body">
              <el-table
                :data="authorizedPages"
                border
                size="small"
                height="100%"
                empty-text="无"
                @selection-change="(rows) => (leftPageSel = rows)"
                @row-dblclick="(row) => revokePages([row])"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column prop="groupName" label="分组" width="100" show-overflow-tooltip />
                <el-table-column prop="title" label="页面" min-width="120" show-overflow-tooltip />
              </el-table>
            </div>
          </div>

          <div class="split-actions">
            <el-button
              native-type="button"
              :disabled="!leftPageSel.length || savingPages"
              @click="revokePages(leftPageSel)"
            >
              →
            </el-button>
            <el-button
              native-type="button"
              type="primary"
              :disabled="!rightPageSel.length || savingPages"
              @click="grantPages(rightPageSel)"
            >
              ←
            </el-button>
          </div>

          <div class="pane">
            <div class="pane-head">
              <span>未授权</span>
              <span class="count">{{ unauthorizedPages.length }}</span>
            </div>
            <div class="pane-body">
              <el-table
                :data="unauthorizedPages"
                border
                size="small"
                height="100%"
                empty-text="无"
                @selection-change="(rows) => (rightPageSel = rows)"
                @row-dblclick="(row) => grantPages([row])"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column prop="groupName" label="分组" width="100" show-overflow-tooltip />
                <el-table-column prop="title" label="页面" min-width="120" show-overflow-tooltip />
              </el-table>
            </div>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="用户角色" name="users">
        <div class="toolbar">
          <el-select
            v-model="activeUsername"
            filterable
            clearable
            placeholder="用户"
            style="width: 200px"
            @change="onUserChange"
          >
            <el-option
              v-for="u in candidateUsers"
              :key="u.username"
              :label="u.username"
              :value="u.username"
            />
          </el-select>
          <el-button native-type="button" :loading="loading" @click="reload">刷新</el-button>
        </div>

        <div v-loading="loading || savingUser" class="split">
          <div class="pane">
            <div class="pane-head">
              <span>已分配</span>
              <span class="count">{{ authorizedRoles.length }}</span>
            </div>
            <div class="pane-body">
              <el-table
                :data="authorizedRoles"
                border
                size="small"
                height="100%"
                empty-text="空=全员默认"
                @selection-change="(rows) => (leftRoleSel = rows)"
                @row-dblclick="(row) => revokeRoles([row])"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column prop="roleName" label="角色" min-width="120" show-overflow-tooltip />
                <el-table-column label="页面数" width="72" align="center">
                  <template #default="{ row }">{{ (row.pageKeys || []).length }}</template>
                </el-table-column>
              </el-table>
            </div>
          </div>

          <div class="split-actions">
            <el-button
              native-type="button"
              :disabled="!leftRoleSel.length || !activeUsername || savingUser"
              @click="revokeRoles(leftRoleSel)"
            >
              →
            </el-button>
            <el-button
              native-type="button"
              type="primary"
              :disabled="!rightRoleSel.length || !activeUsername || savingUser"
              @click="grantRoles(rightRoleSel)"
            >
              ←
            </el-button>
          </div>

          <div class="pane">
            <div class="pane-head">
              <span>未分配</span>
              <span class="count">{{ unauthorizedRoles.length }}</span>
            </div>
            <div class="pane-body">
              <el-table
                :data="unauthorizedRoles"
                border
                size="small"
                height="100%"
                empty-text="无"
                @selection-change="(rows) => (rightRoleSel = rows)"
                @row-dblclick="(row) => grantRoles([row])"
              >
                <el-table-column type="selection" width="40" />
                <el-table-column prop="roleName" label="角色" min-width="120" show-overflow-tooltip />
                <el-table-column label="页面数" width="72" align="center">
                  <template #default="{ row }">{{ (row.pageKeys || []).length }}</template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="createVisible" title="新建角色" width="400px" destroy-on-close append-to-body>
      <el-form label-width="64px" @submit.prevent="submitCreate">
        <el-form-item label="名称">
          <el-input
            v-model="createForm.roleName"
            placeholder="如：基础角色"
            maxlength="64"
          />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="createForm.description" type="textarea" :rows="2" placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button native-type="button" @click="createVisible = false">取消</el-button>
        <el-button native-type="button" type="primary" :loading="creating" @click="submitCreate">
          创建
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchAdminUsers, formatApiError } from '@fileVaultAuth'
import {
  createPortalRole,
  deletePortalRole,
  listPortalPages,
  listPortalRoles,
  listPortalUserRoles,
  savePortalRolePages,
  savePortalUserRoles
} from '../portalApi'

const loading = ref(false)
const savingPages = ref(false)
const savingUser = ref(false)
const creating = ref(false)
const innerTab = ref('roles')
const pages = ref([])
const roles = ref([])
const userBindings = ref([])
const allUsers = ref([])
const activeRoleId = ref(null)
const checkedPageKeys = ref([])
const activeUsername = ref('')
const checkedRoleIds = ref([])
const createVisible = ref(false)
const createForm = ref({ roleKey: '', roleName: '', description: '' })

const leftPageSel = ref([])
const rightPageSel = ref([])
const leftRoleSel = ref([])
const rightRoleSel = ref([])

const activeRole = computed(() => roles.value.find((r) => r.id === activeRoleId.value) || null)

const roleNameCount = computed(() => {
  const map = new Map()
  for (const r of roles.value) {
    const n = String(r.roleName || '')
    map.set(n, (map.get(n) || 0) + 1)
  }
  return map
})

function roleOptionLabel(r) {
  const name = r.isSystem ? `${r.roleName}（系统）` : r.roleName
  if ((roleNameCount.value.get(String(r.roleName || '')) || 0) > 1) {
    return `${name} · #${r.id}`
  }
  return name
}

const pageKeySet = computed(() => new Set(checkedPageKeys.value))

const unauthorizedPages = computed(() =>
  pages.value.filter((p) => !pageKeySet.value.has(p.pageKey))
)

const authorizedPages = computed(() =>
  pages.value.filter((p) => pageKeySet.value.has(p.pageKey))
)

const roleIdSet = computed(() => new Set(checkedRoleIds.value))

const unauthorizedRoles = computed(() =>
  roles.value.filter((r) => !roleIdSet.value.has(r.id))
)

const authorizedRoles = computed(() =>
  roles.value.filter((r) => roleIdSet.value.has(r.id))
)

const candidateUsers = computed(() =>
  allUsers.value.filter((u) => u.enabled && !u.isManager && u.username)
)

async function grantPages(rows) {
  if (!activeRoleId.value || savingPages.value) return
  const next = new Set(checkedPageKeys.value)
  for (const row of rows || []) {
    if (row?.pageKey) next.add(row.pageKey)
  }
  checkedPageKeys.value = [...next]
  rightPageSel.value = []
  await persistPages()
}

async function revokePages(rows) {
  if (!activeRoleId.value || savingPages.value) return
  const drop = new Set((rows || []).map((r) => r.pageKey).filter(Boolean))
  checkedPageKeys.value = checkedPageKeys.value.filter((k) => !drop.has(k))
  leftPageSel.value = []
  await persistPages()
}

async function grantRoles(rows) {
  if (!activeUsername.value || savingUser.value) return
  const next = new Set(checkedRoleIds.value)
  for (const row of rows || []) {
    if (row?.id != null) next.add(row.id)
  }
  checkedRoleIds.value = [...next]
  rightRoleSel.value = []
  await persistUserRoles()
}

async function revokeRoles(rows) {
  if (!activeUsername.value || savingUser.value) return
  const drop = new Set((rows || []).map((r) => r.id))
  checkedRoleIds.value = checkedRoleIds.value.filter((id) => !drop.has(id))
  leftRoleSel.value = []
  await persistUserRoles()
}

async function reload() {
  loading.value = true
  try {
    const [pageList, roleList, bindings, users] = await Promise.all([
      listPortalPages(),
      listPortalRoles(),
      listPortalUserRoles(),
      fetchAdminUsers()
    ])
    pages.value = Array.isArray(pageList) ? pageList : []
    roles.value = Array.isArray(roleList) ? roleList : []
    userBindings.value = Array.isArray(bindings) ? bindings : []
    allUsers.value = Array.isArray(users) ? users : users?.list || []
    if (!activeRoleId.value && roles.value.length) {
      activeRoleId.value = roles.value[0].id
    }
    onRoleChange()
    if (activeUsername.value) onUserChange()
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    loading.value = false
  }
}

function onRoleChange() {
  const r = activeRole.value
  checkedPageKeys.value = r ? [...(r.pageKeys || [])] : []
  leftPageSel.value = []
  rightPageSel.value = []
}

function onUserChange() {
  const b = userBindings.value.find((x) => x.username === activeUsername.value)
  checkedRoleIds.value = b ? [...(b.roleIds || [])] : []
  leftRoleSel.value = []
  rightRoleSel.value = []
}

async function persistPages() {
  if (!activeRoleId.value) return
  const roleId = activeRoleId.value
  const keys = [...checkedPageKeys.value]
  savingPages.value = true
  try {
    await savePortalRolePages(roleId, keys)
    const r = roles.value.find((x) => x.id === roleId)
    if (r) r.pageKeys = keys
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
    onRoleChange()
  } finally {
    savingPages.value = false
  }
}

async function persistUserRoles() {
  if (!activeUsername.value) return
  const username = activeUsername.value
  const ids = [...checkedRoleIds.value]
  savingUser.value = true
  try {
    await savePortalUserRoles(username, ids)
    const b = userBindings.value.find((x) => x.username === username)
    if (b) b.roleIds = ids
    else userBindings.value.push({ username, roleIds: ids })
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
    onUserChange()
  } finally {
    savingUser.value = false
  }
}

function openCreateRole() {
  createForm.value = { roleKey: '', roleName: '', description: '' }
  createVisible.value = true
}

/** 系统自动生成角色标识（用户只填名称） */
function buildRoleKey() {
  const t = Date.now().toString(36)
  const r = Math.random().toString(36).slice(2, 6)
  return `role_${t}_${r}`
}

async function submitCreate() {
  if (creating.value) return
  const name = String(createForm.value.roleName || '').trim()
  if (!name) {
    ElMessage.warning('请填写名称')
    return
  }
  creating.value = true
  try {
    const created = await createPortalRole({
      roleKey: buildRoleKey(),
      roleName: name,
      description: createForm.value.description
    })
    ElMessage.success('已创建')
    createVisible.value = false
    await reload()
    if (created?.id) {
      activeRoleId.value = created.id
      onRoleChange()
    }
  } catch (e) {
    ElMessage.error(formatApiError(e, '创建失败'))
  } finally {
    creating.value = false
  }
}

async function removeRole() {
  const role = activeRole.value
  if (!role) {
    ElMessage.warning('请先选择要删除的角色')
    return
  }
  if (role.isSystem) {
    ElMessage.warning('系统角色不可删除')
    return
  }
  try {
    await ElMessageBox.confirm(`确定删除角色「${role.roleName}」？`, '确认删除', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deletePortalRole(role.id)
    ElMessage.success(`已删除「${role.roleName}」`)
    activeRoleId.value = null
    await reload()
  } catch (e) {
    ElMessage.error(formatApiError(e, '删除失败'))
  }
}

onMounted(reload)

defineExpose({ reload })
</script>

<style scoped>
.page-access-panel {
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
.access-tabs {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}
.access-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.access-tabs :deep(.el-tab-pane) {
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
  align-items: center;
  flex-shrink: 0;
}
.split {
  display: flex;
  gap: 10px;
  align-items: stretch;
  flex: 1;
  min-height: 0;
}
.pane {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e6ddd0;
  background: #fffdf8;
  overflow: hidden;
}
.pane-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 8px 10px;
  font-size: 13px;
  font-weight: 600;
  color: #2c2820;
  border-bottom: 1px solid #e6ddd0;
  background: #f7f1e6;
  flex-shrink: 0;
}
.count {
  font-weight: 500;
  font-size: 12px;
  color: #9a9286;
}
.pane-body {
  flex: 1;
  min-height: 0;
}
.split-actions {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 8px;
  flex-shrink: 0;
}
.split-actions .el-button {
  margin: 0;
  min-width: 40px;
}
</style>
