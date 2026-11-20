<template>
  <div class="page-access-panel">
    <el-tabs v-model="innerTab" class="access-tabs">
      <el-tab-pane label="全部用户与角色" name="users">
        <div class="toolbar">
          <el-input
            v-model="userKeyword"
            clearable
            size="small"
            placeholder="搜索用户名"
            style="width: 200px"
          />
          <el-button native-type="button" :loading="loading" @click="reload">刷新</el-button>
          <span class="toolbar-hint">共 {{ userRows.length }} 人 · 点选左侧用户后右侧勾选角色，自动保存</span>
        </div>

        <div v-loading="loading" class="user-layout">
          <div class="user-list-pane">
            <div class="pane-head">
              <span>全部用户</span>
              <span class="count">{{ filteredUserRows.length }}</span>
            </div>
            <div class="pane-body">
              <el-table
                ref="userTableRef"
                :data="filteredUserRows"
                row-key="username"
                border
                size="small"
                height="100%"
                empty-text="暂无用户"
                :row-class-name="userRowClass"
                @row-click="onUserRowClick"
              >
                <el-table-column prop="username" label="用户" min-width="100" show-overflow-tooltip />
                <el-table-column label="状态" width="72" align="center">
                  <template #default="{ row }">
                    <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
                      {{ row.enabled ? '启用' : '禁用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="角色" min-width="160" show-overflow-tooltip>
                  <template #default="{ row }">
                    <span v-if="row.isManager" class="role-text manager">超级管理员（全部页面）</span>
                    <span v-else-if="row.roleNames.length" class="role-text">{{ row.roleNames.join('、') }}</span>
                    <span v-else class="muted">未分配（默认全员角色）</span>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>

          <div class="user-role-pane">
            <div class="pane-head">
              <span>{{ activeUsername ? `为「${activeUsername}」分配角色` : '请先点选左侧用户' }}</span>
              <span v-if="activeUsername && !activeUserIsManager" class="count">
                <template v-if="savingUser">保存中…</template>
                <template v-else-if="saveHint">{{ saveHint }}</template>
                <template v-else>已选 {{ checkedRoleIds.length }} / {{ roles.length }}</template>
              </span>
            </div>
            <div class="pane-body role-check-body">
              <template v-if="!activeUsername">
                <p class="empty-tip">从左侧表格点选一位用户，在此勾选其可挂载的角色。</p>
              </template>
              <template v-else-if="activeUserIsManager">
                <p class="empty-tip">超级管理员默认可见全部页面，无需再挂角色。</p>
              </template>
              <template v-else>
                <el-checkbox-group v-model="checkedRoleIds" class="role-checks" @change="onRoleChecksChange">
                  <div
                    v-for="r in roles"
                    :key="r.id"
                    class="role-check-item"
                  >
                    <el-checkbox :label="r.id">
                      <span class="role-check-name">{{ roleOptionLabel(r) }}</span>
                      <span class="role-check-meta">{{ (r.pageKeys || []).length }} 个页面 · {{ membersOfRole(r.id).length }} 人</span>
                    </el-checkbox>
                    <button
                      type="button"
                      class="role-view-members"
                      @click.stop.prevent="jumpToRoleMembers(r.id)"
                    >
                      看成员
                    </button>
                  </div>
                </el-checkbox-group>
                <p v-if="!roles.length" class="empty-tip">暂无角色，请先到「角色可见页面」新建。</p>
              </template>
            </div>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="角色可见页面" name="roles">
        <div class="toolbar">
          <el-button native-type="button" @click="openCreateRole">新建角色</el-button>
          <el-button
            native-type="button"
            type="danger"
            plain
            :disabled="!activeRole || activeRole.isSystem"
            @click="removeRole"
          >
            删除当前角色
          </el-button>
          <el-button native-type="button" :loading="loading" @click="reload">刷新</el-button>
          <span class="toolbar-hint">
            左侧点选角色 → 中间配页面 · 右侧看成员。产销汇总请分别授权「普通」或「管理」（管理可看全部并汇总；超管不受限）。
          </span>
        </div>

        <div v-loading="loading" class="roles-layout">
          <div class="role-list-pane">
            <div class="pane-head">
              <span>角色</span>
              <span class="count">{{ roles.length }}</span>
            </div>
            <div class="pane-body role-list-body">
              <button
                v-for="r in roles"
                :key="r.id"
                type="button"
                class="role-list-item"
                :class="{ active: activeRoleId === r.id }"
                @click="selectRole(r.id)"
              >
                <div class="role-list-title">
                  <span>{{ roleOptionLabel(r) }}</span>
                  <el-tag v-if="r.isSystem" size="small" type="info">系统</el-tag>
                </div>
                <div class="role-list-meta">
                  {{ (r.pageKeys || []).length }} 页 · {{ membersOfRole(r.id).length }} 人
                </div>
              </button>
              <p v-if="!roles.length" class="empty-tip">暂无角色，请先新建</p>
            </div>
          </div>

          <div class="split pages-split">
            <div class="pane">
              <div class="pane-head">
                <span>已授权页面</span>
                <span class="count">
                  <template v-if="savingPages">保存中…</template>
                  <template v-else>{{ authorizedPages.length }}</template>
                </span>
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
                  <el-table-column prop="groupName" label="分组" width="88" show-overflow-tooltip />
                  <el-table-column prop="title" label="页面" min-width="100" show-overflow-tooltip />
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
                <span>未授权页面</span>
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
                  <el-table-column prop="groupName" label="分组" width="88" show-overflow-tooltip />
                  <el-table-column prop="title" label="页面" min-width="100" show-overflow-tooltip />
                </el-table>
              </div>
            </div>
          </div>

          <div class="members-pane">
            <div class="pane-head">
              <span>{{ activeRole ? `「${activeRole.roleName}」成员` : '角色成员' }}</span>
              <span class="count">{{ activeRoleMembers.length }}</span>
            </div>
            <div class="pane-body">
              <el-table
                :data="activeRoleMembers"
                border
                size="small"
                height="100%"
                empty-text="暂无成员"
                @row-click="onMemberRowClick"
              >
                <el-table-column prop="username" label="用户" min-width="100" show-overflow-tooltip />
                <el-table-column label="状态" width="72" align="center">
                  <template #default="{ row }">
                    <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
                      {{ row.enabled ? '启用' : '禁用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="来源" width="88" align="center">
                  <template #default="{ row }">
                    <el-tag v-if="row.viaDefault" size="small" type="warning">默认继承</el-tag>
                    <el-tag v-else size="small">已分配</el-tag>
                  </template>
                </el-table-column>
              </el-table>
            </div>
            <p v-if="activeRole?.roleKey === 'default'" class="members-hint">
              「默认」角色：未单独分配角色的用户也会继承其页面权限
            </p>
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="PVA 看全部" name="pvaViewAll">
        <div class="toolbar">
          <el-input
            v-model="viewAllKeyword"
            clearable
            size="small"
            placeholder="搜索用户名"
            style="width: 200px"
          />
          <el-button native-type="button" :loading="viewAllLoading" @click="reloadViewAll">刷新</el-button>
          <span class="toolbar-hint">
            打开的人能看全部项目数据；未打开的人只能看项目清单里 MC 等于自己用户名的项目。
            {{ canEditViewAll ? '不能关掉自己。' : '只有已在名单里的人能改。' }}
          </span>
        </div>
        <div v-loading="viewAllLoading" class="view-all-layout">
          <el-table :data="filteredViewAllRows" border size="small" height="100%" empty-text="暂无用户">
            <el-table-column prop="username" label="用户" min-width="140" show-overflow-tooltip />
            <el-table-column label="看全部" width="120" align="center">
              <template #default="{ row }">
                <el-switch
                  :model-value="row.viewAll"
                  :disabled="!canEditViewAll || row.locked || viewAllSaving"
                  @change="(on) => toggleViewAll(row, on)"
                />
              </template>
            </el-table-column>
            <el-table-column label="数据范围" min-width="180">
              <template #default="{ row }">
                {{ row.viewAll ? '全部项目' : '仅本人 MC' }}
              </template>
            </el-table-column>
          </el-table>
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
import { computed, nextTick, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchAdminUsers, formatApiError, getUsername } from '@fileVaultAuth'
import {
  createPortalRole,
  deletePortalRole,
  listPortalPages,
  listPortalRoles,
  listPortalUserRoles,
  savePortalRolePages,
  savePortalUserRoles
} from '../portalApi'
import { listPvaViewAllUsers, savePvaViewAllUsers } from '../pvaViewAllApi'
import { buildPageMetaMap } from '@/shared/menuConfig'
import { loadMenuConfigForView } from '@/shared/menuConfigDraft'

const loading = ref(false)
const savingPages = ref(false)
const savingUser = ref(false)
const saveHint = ref('')
const creating = ref(false)
const innerTab = ref('users')
const pages = ref([])
const roles = ref([])
const userBindings = ref([])
const allUsers = ref([])
const activeRoleId = ref(null)
const checkedPageKeys = ref([])
const activeUsername = ref('')
const checkedRoleIds = ref([])
const userKeyword = ref('')
const userTableRef = ref(null)
const createVisible = ref(false)
const createForm = ref({ roleKey: '', roleName: '', description: '' })

const leftPageSel = ref([])
const rightPageSel = ref([])
const viewAllNames = ref([])
const viewAllKeyword = ref('')
const viewAllLoading = ref(false)
const viewAllSaving = ref(false)

const currentUsername = computed(() => String(getUsername() || '').trim())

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

const roleById = computed(() => {
  const map = new Map()
  for (const r of roles.value) map.set(r.id, r)
  return map
})

const bindingByUser = computed(() => {
  const map = new Map()
  for (const b of userBindings.value) {
    map.set(String(b.username || ''), b)
  }
  return map
})

/** 全部用户明示：含超管、禁用账号 */
const userRows = computed(() => {
  return allUsers.value
    .filter((u) => u?.username)
    .map((u) => {
      const username = String(u.username)
      const binding = bindingByUser.value.get(username)
      const roleIds = binding ? [...(binding.roleIds || [])] : []
      const roleNames = roleIds
        .map((id) => roleById.value.get(id)?.roleName)
        .filter(Boolean)
      return {
        username,
        enabled: u.enabled !== false,
        isManager: !!u.isManager,
        roleIds,
        roleNames
      }
    })
    .sort((a, b) => {
      if (a.isManager !== b.isManager) return a.isManager ? -1 : 1
      if (a.enabled !== b.enabled) return a.enabled ? -1 : 1
      return a.username.localeCompare(b.username, 'zh')
    })
})

const filteredUserRows = computed(() => {
  const kw = String(userKeyword.value || '').trim().toLowerCase()
  if (!kw) return userRows.value
  return userRows.value.filter((u) => u.username.toLowerCase().includes(kw))
})

const activeUserIsManager = computed(() => {
  const row = userRows.value.find((u) => u.username === activeUsername.value)
  return !!row?.isManager
})

const viewAllNameSet = computed(() => {
  const set = new Set()
  for (const name of viewAllNames.value) {
    const key = String(name || '').trim().toLowerCase()
    if (key) set.add(key)
  }
  return set
})

const viewAllRows = computed(() => {
  const seen = new Set()
  const rows = []
  const push = (username) => {
    const name = String(username || '').trim()
    if (!name) return
    const key = name.toLowerCase()
    if (seen.has(key)) return
    seen.add(key)
    rows.push({
      username: name,
      viewAll: viewAllNameSet.value.has(key),
      locked: key === currentUsername.value.toLowerCase()
    })
  }
  for (const row of userRows.value) push(row.username)
  for (const name of viewAllNames.value) push(name)
  return rows.sort((a, b) => {
    if (a.viewAll !== b.viewAll) return a.viewAll ? -1 : 1
    return a.username.localeCompare(b.username, 'zh')
  })
})

const filteredViewAllRows = computed(() => {
  const kw = String(viewAllKeyword.value || '').trim().toLowerCase()
  if (!kw) return viewAllRows.value
  return viewAllRows.value.filter((u) => u.username.toLowerCase().includes(kw))
})

const canEditViewAll = computed(() => {
  const me = currentUsername.value.toLowerCase()
  return !!me && viewAllNameSet.value.has(me)
})

const pageKeySet = computed(() => new Set(checkedPageKeys.value))

const unauthorizedPages = computed(() =>
  pages.value.filter((p) => !pageKeySet.value.has(p.pageKey))
)

const authorizedPages = computed(() =>
  pages.value.filter((p) => pageKeySet.value.has(p.pageKey))
)

const defaultRoleId = computed(() => {
  const r = roles.value.find((x) => x.roleKey === 'default' || (x.isSystem && x.roleName === '全员默认'))
  return r?.id ?? null
})

/** 拥有某角色的人员（默认角色含「未分配」用户） */
function membersOfRole(roleId) {
  if (roleId == null) return []
  const isDefault = defaultRoleId.value != null && Number(roleId) === Number(defaultRoleId.value)
  return userRows.value
    .filter((u) => {
      if (u.isManager) return false
      const ids = u.roleIds || []
      if (ids.some((id) => Number(id) === Number(roleId))) return true
      if (isDefault && ids.length === 0) return true
      return false
    })
    .map((u) => ({
      ...u,
      viaDefault: isDefault && !(u.roleIds || []).some((id) => Number(id) === Number(roleId))
    }))
}

const activeRoleMembers = computed(() => membersOfRole(activeRoleId.value))

function selectRole(roleId) {
  if (roleId == null) return
  activeRoleId.value = roleId
  onRoleChange()
}

function jumpToRoleMembers(roleId) {
  selectRole(roleId)
  innerTab.value = 'roles'
}

function onMemberRowClick(row) {
  if (!row?.username) return
  innerTab.value = 'users'
  nextTick(() => {
    selectUser(row.username, { syncChecks: true })
    const found = filteredUserRows.value.find((u) => u.username === row.username)
    userTableRef.value?.setCurrentRow?.(found || null)
  })
}

function userRowClass({ row }) {
  if (row?.username === activeUsername.value) return 'is-active-user'
  return ''
}

/** 用 row-click 维护选中；勿用 current-change（data 刷新会传 null 把选中清掉） */
function onUserRowClick(row) {
  if (!row?.username) return
  selectUser(row.username, { syncChecks: true })
}

function selectUser(username, { syncChecks = true } = {}) {
  const name = String(username || '').trim()
  if (!name) return
  activeUsername.value = name
  if (!syncChecks) return
  const row = userRows.value.find((u) => u.username === name)
  if (!row || row.isManager) {
    checkedRoleIds.value = []
    return
  }
  checkedRoleIds.value = [...(row.roleIds || [])]
}

let persistTimer = null

function onRoleChecksChange() {
  if (!activeUsername.value || activeUserIsManager.value) return
  clearTimeout(persistTimer)
  persistTimer = setTimeout(() => {
    persistUserRoles()
  }, 280)
}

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

async function reload() {
  loading.value = true
  try {
    const [pageList, roleList, bindings, users, granted, menuConfig] = await Promise.all([
      listPortalPages(),
      listPortalRoles(),
      listPortalUserRoles(),
      fetchAdminUsers(),
      listPvaViewAllUsers().catch(() => []),
      loadMenuConfigForView().catch(() => null)
    ])
    viewAllNames.value = Array.isArray(granted) ? granted : []
    const pageMeta = buildPageMetaMap(menuConfig)
    pages.value = (Array.isArray(pageList) ? pageList : []).map((p) => {
      const meta = p && pageMeta.get(p.pageKey)
      return meta ? { ...p, title: meta.title, groupName: meta.groupName } : p
    })
    roles.value = Array.isArray(roleList) ? roleList : []
    userBindings.value = Array.isArray(bindings) ? bindings : []
    allUsers.value = Array.isArray(users) ? users : users?.list || []
    if (!activeRoleId.value && roles.value.length) {
      activeRoleId.value = roles.value[0].id
    }
    onRoleChange()
    // 刷新后保持当前用户选中（不要因表格重建丢掉右侧）
    if (activeUsername.value) {
      const stillThere = userRows.value.some((u) => u.username === activeUsername.value)
      if (stillThere) {
        selectUser(activeUsername.value, { syncChecks: true })
        await nextTick()
        const row = filteredUserRows.value.find((u) => u.username === activeUsername.value)
        userTableRef.value?.setCurrentRow?.(row || null)
      } else {
        activeUsername.value = ''
        checkedRoleIds.value = []
      }
    }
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

async function persistPages() {
  if (!activeRoleId.value) return
  const roleId = activeRoleId.value
  const keys = [...checkedPageKeys.value]
  savingPages.value = true
  try {
    await savePortalRolePages(roleId, keys)
    const r = roles.value.find((x) => x.id === roleId)
    if (r) r.pageKeys = keys
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
    onRoleChange()
  } finally {
    savingPages.value = false
  }
}

async function persistUserRoles() {
  if (!activeUsername.value || activeUserIsManager.value) return
  const username = activeUsername.value
  const ids = [...checkedRoleIds.value]
  const seq = (persistUserRoles._seq = (persistUserRoles._seq || 0) + 1)
  savingUser.value = true
  saveHint.value = ''
  try {
    await savePortalUserRoles(username, ids)
    if (seq !== persistUserRoles._seq) return
    const b = userBindings.value.find((x) => x.username === username)
    if (b) b.roleIds = [...ids]
    else userBindings.value.push({ username, roleIds: [...ids] })
    // 保存后只更新左侧角色文案，不重绑右侧勾选、不清空选中
    saveHint.value = '已保存'
    clearTimeout(persistUserRoles._hintTimer)
    persistUserRoles._hintTimer = setTimeout(() => {
      if (saveHint.value === '已保存') saveHint.value = ''
    }, 1200)
  } catch (e) {
    if (seq !== persistUserRoles._seq) return
    ElMessage.error(formatApiError(e, '保存失败'))
    const row = userRows.value.find((u) => u.username === username)
    if (row) checkedRoleIds.value = [...(row.roleIds || [])]
  } finally {
    if (seq === persistUserRoles._seq) savingUser.value = false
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
      innerTab.value = 'roles'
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

async function reloadViewAll() {
  viewAllLoading.value = true
  try {
    const granted = await listPvaViewAllUsers()
    viewAllNames.value = Array.isArray(granted) ? granted : []
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载 PVA 看全部名单失败'))
  } finally {
    viewAllLoading.value = false
  }
}

async function toggleViewAll(row, on) {
  const name = String(row?.username || '').trim()
  if (!name || viewAllSaving.value) return
  if (name.toLowerCase() === currentUsername.value.toLowerCase() && !on) {
    ElMessage.warning('不能把自己从「看全部」里去掉')
    return
  }
  const next = new Set(viewAllNames.value.map((item) => String(item || '').trim()).filter(Boolean))
  if (on) next.add(name)
  else next.delete(name)
  if (currentUsername.value) next.add(currentUsername.value)
  viewAllSaving.value = true
  try {
    const saved = await savePvaViewAllUsers([...next])
    viewAllNames.value = Array.isArray(saved) ? saved : [...next]
    ElMessage.success(on ? `已让「${name}」看全部` : `「${name}」改为仅本人 MC`)
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
    await reloadViewAll()
  } finally {
    viewAllSaving.value = false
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
.toolbar-hint {
  font-size: 12px;
  color: #9a9286;
}
.user-layout {
  display: flex;
  gap: 10px;
  flex: 1;
  min-height: 0;
}
.user-list-pane {
  flex: 1.2;
  min-width: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e6ddd0;
  background: #fffdf8;
  overflow: hidden;
}
.view-all-layout {
  flex: 1;
  min-height: 0;
}
.user-role-pane {
  flex: 1;
  min-width: 240px;
  display: flex;
  flex-direction: column;
  border: 1px solid #e6ddd0;
  background: #fffdf8;
  overflow: hidden;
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
.role-check-body {
  padding: 10px 12px;
  overflow: auto;
}
.role-checks {
  display: flex;
  flex-direction: column;
  gap: 6px;
  width: 100%;
}
.role-check-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 8px 10px;
  border: 1px solid #ebe3d6;
  background: #fff;
}
.role-check-item:hover {
  border-color: #d4c4a8;
  background: #fffaf0;
}
.role-check-item :deep(.el-checkbox) {
  flex: 1;
  width: auto;
  height: auto;
  align-items: flex-start;
  white-space: normal;
  margin-right: 0;
}
.role-view-members {
  flex-shrink: 0;
  border: none;
  background: transparent;
  color: #a67c52;
  font-size: 12px;
  cursor: pointer;
  padding: 2px 4px;
  line-height: 1.4;
}
.role-view-members:hover {
  text-decoration: underline;
}
.roles-layout {
  display: flex;
  gap: 10px;
  flex: 1;
  min-height: 0;
}
.role-list-pane {
  width: 200px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e6ddd0;
  background: #fffdf8;
  overflow: hidden;
}
.role-list-body {
  padding: 8px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.role-list-item {
  text-align: left;
  padding: 10px 10px;
  border: 1px solid #ebe3d6;
  background: #fff;
  cursor: pointer;
  color: #2c2820;
}
.role-list-item:hover {
  border-color: #d4c4a8;
  background: #fffaf0;
}
.role-list-item.active {
  border-color: #b8956a;
  box-shadow: inset 3px 0 0 #b8956a;
  background: rgba(184, 149, 106, 0.1);
}
.role-list-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  font-size: 13px;
  font-weight: 700;
  margin-bottom: 4px;
}
.role-list-meta {
  font-size: 11px;
  color: #9a9286;
}
.pages-split {
  flex: 1.4;
  min-width: 0;
}
.members-pane {
  width: 260px;
  flex-shrink: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #e6ddd0;
  background: #fffdf8;
  overflow: hidden;
}
.members-pane .pane-body {
  flex: 1;
  min-height: 0;
}
.members-pane :deep(.el-table .el-table__row) {
  cursor: pointer;
}
.members-hint {
  margin: 0;
  padding: 8px 10px;
  font-size: 11px;
  color: #9a9286;
  line-height: 1.4;
  border-top: 1px solid #e6ddd0;
  background: #f7f1e6;
  flex-shrink: 0;
}
.role-check-name {
  font-weight: 600;
  color: #2c2820;
  margin-right: 8px;
}
.role-check-meta {
  font-size: 12px;
  color: #9a9286;
}
.empty-tip {
  margin: 24px 8px;
  font-size: 13px;
  color: #9a9286;
  line-height: 1.5;
}
.role-text {
  color: #2c2820;
}
.role-text.manager {
  color: #a67c52;
  font-weight: 600;
}
.muted {
  color: #c4bcb0;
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
.user-list-pane :deep(.el-table .el-table__row) {
  cursor: pointer;
}
.user-list-pane :deep(.el-table .is-active-user > td.el-table__cell) {
  background: rgba(184, 149, 106, 0.18) !important;
}
@media (max-width: 1100px) {
  .roles-layout {
    flex-direction: column;
    overflow: auto;
  }
  .role-list-pane,
  .members-pane {
    width: 100%;
    max-height: 220px;
  }
  .pages-split {
    min-height: 320px;
  }
}
</style>
