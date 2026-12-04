<template>
  <div class="access-matrix-panel">
    <el-tabs v-model="innerTab" class="am-tabs">
      <el-tab-pane label="角色菜单" name="roleMenu">
        <div class="am-toolbar">
          <el-button size="small" @click="openCreateRole">新建角色</el-button>
          <el-button
            size="small"
            type="danger"
            plain
            :disabled="!selectedRole || selectedRole.isSystem"
            @click="removeSelectedRole"
          >
            删除
          </el-button>
          <el-button
            size="small"
            :loading="loading"
            :disabled="savingRoleMenu"
            @click="reloadWithConfirm"
          >
            刷新
          </el-button>
          <el-button
            size="small"
            type="primary"
            :disabled="!roleMenuDirty || savingRoleMenu"
            :loading="savingRoleMenu"
            @click="saveRoleMenu"
          >
            保存
          </el-button>
          <el-button size="small" plain :disabled="!roleMenuDirty || savingRoleMenu" @click="discardRoleMenu">
            还原
          </el-button>
          <span v-if="roleMenuDirty" class="am-dirty">未保存</span>
          <span v-else-if="selectedRole" class="am-sel">{{ roleLabel(selectedRole) }}</span>
        </div>
        <div v-loading="loading" class="am-matrix-wrap">
          <el-table
            :data="roles"
            border
            size="small"
            height="100%"
            row-key="id"
            class="am-matrix-table"
            :row-class-name="roleRowClass"
            @row-click="(row) => (selectedRoleId = row.id)"
          >
            <el-table-column
              prop="roleName"
              label="角色"
              fixed
              min-width="120"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="am-row-head">{{ roleLabel(row) }}</span>
                <el-tag v-if="row.isSystem" size="small" type="info" class="am-sys-tag">系统</el-tag>
              </template>
            </el-table-column>
            <el-table-column
              v-for="g in pageGroups"
              :key="'rm-' + g.name"
              :label="g.name"
              align="center"
              class-name="am-l1-group"
            >
              <el-table-column
                v-for="p in g.items"
                :key="'rm-p-' + p.colId"
                :label="p.title || p.pageKey"
                min-width="88"
                align="center"
              >
                <template #default="{ row }">
                  <el-checkbox
                    :model-value="roleHasPage(row, p.pageKey)"
                    :disabled="savingRoleMenu"
                    @change="(on) => onToggleRolePage(row, p.pageKey, on)"
                    @click.stop
                  />
                </template>
              </el-table-column>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="角色组" name="roleGroup">
        <RoleGroupPanel v-if="innerTab === 'roleGroup'" />
      </el-tab-pane>

      <el-tab-pane label="人员菜单" name="userMenu">
        <div class="am-toolbar">
          <el-input
            v-model="userKeyword"
            clearable
            size="small"
            placeholder="搜索用户"
            style="width: 160px"
          />
          <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
        </div>
        <div v-loading="loading" class="am-matrix-wrap">
          <el-table
            :data="filteredUserRows"
            border
            size="small"
            height="100%"
            row-key="username"
            class="am-matrix-table am-readonly"
          >
            <el-table-column
              prop="username"
              label="人员"
              fixed
              min-width="110"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="am-row-head">{{ row.username }}</span>
                <el-tag v-if="row.isManager" size="small" type="warning" class="am-sys-tag">超管</el-tag>
              </template>
            </el-table-column>
            <el-table-column
              v-for="g in pageGroups"
              :key="'um-' + g.name"
              :label="g.name"
              align="center"
              class-name="am-l1-group"
            >
              <el-table-column
                v-for="p in g.items"
                :key="'um-p-' + p.colId"
                :label="p.title || p.pageKey"
                min-width="88"
                align="center"
              >
                <template #default="{ row }">
                  <el-checkbox
                    :model-value="userHasPage(row, p.pageKey)"
                    disabled
                  />
                </template>
              </el-table-column>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="人员角色" name="userRole">
        <div class="am-toolbar">
          <el-input
            v-model="userKeyword"
            clearable
            size="small"
            placeholder="搜索用户"
            style="width: 160px"
          />
          <el-button
            size="small"
            :loading="loading"
            :disabled="savingUserRoles"
            @click="reloadWithConfirm"
          >
            刷新
          </el-button>
          <el-button
            size="small"
            type="primary"
            :disabled="!userRoleDirty || savingUserRoles"
            :loading="savingUserRoles"
            @click="saveUserRoles"
          >
            保存
          </el-button>
          <el-button size="small" plain :disabled="!userRoleDirty || savingUserRoles" @click="discardUserRoles">
            还原
          </el-button>
          <span v-if="userRoleDirty" class="am-dirty">未保存</span>
        </div>
        <div v-loading="loading" class="am-matrix-wrap">
          <el-table
            :data="filteredUserRows"
            border
            size="small"
            height="100%"
            row-key="username"
            class="am-matrix-table"
            :row-class-name="({ row }) => (row.isManager ? 'is-manager-row' : '')"
          >
            <el-table-column
              prop="username"
              label="人员"
              fixed
              min-width="110"
              show-overflow-tooltip
            >
              <template #default="{ row }">
                <span class="am-row-head">{{ row.username }}</span>
                <el-tag v-if="row.isManager" size="small" type="warning" class="am-sys-tag">超管</el-tag>
              </template>
            </el-table-column>
            <el-table-column
              v-for="r in roles"
              :key="'ur-' + r.id"
              :label="roleLabel(r)"
              min-width="88"
              align="center"
            >
              <template #default="{ row }">
                <el-checkbox
                  v-if="!row.isManager"
                  :model-value="userHasRole(row, r.id)"
                  :disabled="savingUserRoles"
                  @change="(on) => onToggleUserRole(row, r.id, on)"
                />
                <span v-else class="am-na">—</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>

      <el-tab-pane label="PVA" name="pva">
        <div class="am-toolbar">
          <el-input
            v-model="viewAllKeyword"
            clearable
            size="small"
            placeholder="搜索用户"
            style="width: 160px"
          />
          <el-button size="small" :loading="viewAllLoading" @click="reloadViewAllWithConfirm">刷新</el-button>
          <el-button
            size="small"
            type="primary"
            :disabled="!viewAllDirty"
            :loading="viewAllSaving"
            @click="saveViewAll"
          >
            保存
          </el-button>
          <el-button size="small" plain :disabled="!viewAllDirty || viewAllSaving" @click="discardViewAll">
            还原
          </el-button>
          <span v-if="viewAllDirty" class="am-dirty">未保存</span>
        </div>
        <div v-loading="viewAllLoading" class="am-matrix-wrap">
          <el-table :data="filteredViewAllRows" border size="small" height="100%" class="am-matrix-table">
            <el-table-column prop="username" label="人员" min-width="140" show-overflow-tooltip />
            <el-table-column label="看全部" width="100" align="center">
              <template #default="{ row }">
                <el-switch
                  :model-value="row.viewAll"
                  :disabled="!canEditViewAll || row.locked || viewAllSaving"
                  @change="(on) => toggleViewAll(row, on)"
                />
              </template>
            </el-table-column>
            <el-table-column label="范围" min-width="120">
              <template #default="{ row }">
                {{ row.viewAll ? '全部项目' : '仅本人 MC' }}
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="createVisible" title="新建角色" width="380px" destroy-on-close append-to-body>
      <el-form label-width="56px" @submit.prevent="submitCreate">
        <el-form-item label="名称">
          <el-input v-model="createForm.roleName" maxlength="64" placeholder="角色名称" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="createForm.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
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
import RoleGroupPanel from './RoleGroupPanel.vue'
import { buildMatrixPageColumns } from '@/shared/menuConfig'
import { loadMenuConfigForView } from '@/shared/menuConfigDraft'

const loading = ref(false)
const creating = ref(false)
const innerTab = ref('roleMenu')
const pages = ref([])
const roles = ref([])
const userBindings = ref([])
const allUsers = ref([])
const selectedRoleId = ref(null)
const savingRoleMenu = ref(false)
const savingUserRoles = ref(false)
const userKeyword = ref('')
const createVisible = ref(false)
const createForm = ref({ roleName: '', description: '' })
const viewAllNames = ref([])
const viewAllKeyword = ref('')
const viewAllLoading = ref(false)
const viewAllSaving = ref(false)
/** 已落库快照：勾选只改本地，点保存才提交 */
const baselineRolePages = ref(new Map())
const baselineUserRoles = ref(new Map())
const baselineViewAll = ref([])

const currentUsername = computed(() => String(getUsername() || '').trim())
const selectedRole = computed(() => roles.value.find((r) => r.id === selectedRoleId.value) || null)

const roleNameCount = computed(() => {
  const map = new Map()
  for (const r of roles.value) {
    const n = String(r.roleName || '')
    map.set(n, (map.get(n) || 0) + 1)
  }
  return map
})

function roleLabel(r) {
  if (!r) return ''
  const name = r.isSystem ? `${r.roleName}` : r.roleName
  if ((roleNameCount.value.get(String(r.roleName || '')) || 0) > 1) {
    return `${name} #${r.id}`
  }
  return name
}

const pageGroups = computed(() => {
  const map = new Map()
  for (const p of pages.value) {
    const g = String(p.groupName || '其他').trim() || '其他'
    if (!map.has(g)) map.set(g, [])
    map.get(g).push(p)
  }
  return [...map.entries()].map(([name, items]) => ({ name, items }))
})

const roleById = computed(() => {
  const map = new Map()
  for (const r of roles.value) map.set(r.id, r)
  return map
})

const bindingByUser = computed(() => {
  const map = new Map()
  for (const b of userBindings.value) map.set(String(b.username || ''), b)
  return map
})

const defaultRole = computed(() =>
  roles.value.find((x) => x.roleKey === 'default' || (x.isSystem && x.roleName === '全员默认')) || null
)

const userRows = computed(() =>
  allUsers.value
    .filter((u) => u?.username)
    .map((u) => {
      const username = String(u.username)
      const binding = bindingByUser.value.get(username)
      const roleIds = binding ? [...(binding.roleIds || [])] : []
      return {
        username,
        enabled: u.enabled !== false,
        isManager: !!u.isManager,
        roleIds
      }
    })
    .sort((a, b) => {
      if (a.isManager !== b.isManager) return a.isManager ? -1 : 1
      if (a.enabled !== b.enabled) return a.enabled ? -1 : 1
      return a.username.localeCompare(b.username, 'zh')
    })
)

const filteredUserRows = computed(() => {
  const kw = String(userKeyword.value || '').trim().toLowerCase()
  if (!kw) return userRows.value
  return userRows.value.filter((u) => u.username.toLowerCase().includes(kw))
})

function roleHasPage(role, pageKey) {
  return (role?.pageKeys || []).includes(pageKey)
}

function userHasRole(user, roleId) {
  return (user?.roleIds || []).some((id) => Number(id) === Number(roleId))
}

function userHasPage(user, pageKey) {
  if (!user) return false
  if (user.isManager) return true
  const ids = user.roleIds || []
  if (!ids.length) {
    return (defaultRole.value?.pageKeys || []).includes(pageKey)
  }
  return ids.some((id) => (roleById.value.get(id)?.pageKeys || []).includes(pageKey))
}

function roleRowClass({ row }) {
  return row?.id === selectedRoleId.value ? 'is-selected-role' : ''
}

function sortedKeys(list) {
  return [...(list || [])].map(String).sort()
}

function sortedIds(list) {
  return [...(list || [])].map(Number).filter((n) => !Number.isNaN(n)).sort((a, b) => a - b)
}

/** 角色 id 统一成 number，避免 Map 用 1 / "1" 两套键导致保存后仍判脏 */
function roleIdKey(id) {
  const n = Number(id)
  return Number.isFinite(n) ? n : id
}

function sameKeyList(a, b) {
  const aa = sortedKeys(a)
  const bb = sortedKeys(b)
  if (aa.length !== bb.length) return false
  return aa.every((v, i) => v === bb[i])
}

function sameIdList(a, b) {
  const aa = sortedIds(a)
  const bb = sortedIds(b)
  if (aa.length !== bb.length) return false
  return aa.every((v, i) => v === bb[i])
}

function captureBaselines() {
  const roleMap = new Map()
  for (const r of roles.value) {
    roleMap.set(roleIdKey(r.id), sortedKeys(r.pageKeys))
  }
  baselineRolePages.value = roleMap
  const bindMap = new Map()
  for (const b of userBindings.value) {
    const u = String(b.username || '')
    if (!u) continue
    bindMap.set(u, sortedIds(b.roleIds))
  }
  baselineUserRoles.value = bindMap
  baselineViewAll.value = sortedKeys(viewAllNames.value)
}

const roleMenuDirty = computed(() =>
  roles.value.some((r) => !sameKeyList(r.pageKeys, baselineRolePages.value.get(roleIdKey(r.id)) || []))
)

const userRoleDirty = computed(() => {
  // 只比较矩阵里能改的人。账号已删除、改名留下的旧用户名，或超管不在名单里时，
  // 库里残留的角色绑定不是这次编辑，不能当成未保存。
  const users = userRows.value.filter((u) => !u.isManager)
  return users.some((u) => !sameIdList(u.roleIds, baselineUserRoles.value.get(u.username) || []))
})

const viewAllDirty = computed(() => !sameKeyList(viewAllNames.value, baselineViewAll.value))

const anyDirty = computed(() => roleMenuDirty.value || userRoleDirty.value || viewAllDirty.value)

function onToggleRolePage(role, pageKey, on) {
  if (!role?.id || savingRoleMenu.value) return
  const has = (role.pageKeys || []).includes(pageKey)
  const want = on === true || on === 1 || on === 'true'
  if (has === want) return
  const next = new Set(role.pageKeys || [])
  if (want) next.add(pageKey)
  else next.delete(pageKey)
  role.pageKeys = [...next]
}

function onToggleUserRole(user, roleId, on) {
  if (!user?.username || user.isManager || savingUserRoles.value) return
  const id = Number(roleId)
  const has = (user.roleIds || []).some((item) => Number(item) === id)
  const want = on === true || on === 1 || on === 'true'
  if (has === want) return
  const next = new Set((user.roleIds || []).map(Number))
  if (want) next.add(id)
  else next.delete(id)
  const ids = [...next]
  user.roleIds = ids
  const b = userBindings.value.find((x) => x.username === user.username)
  if (b) b.roleIds = [...ids]
  else userBindings.value.push({ username: user.username, roleIds: [...ids] })
}

async function saveRoleMenu() {
  if (!roleMenuDirty.value || savingRoleMenu.value) return
  const dirtyRoles = roles.value.filter(
    (r) => !sameKeyList(r.pageKeys, baselineRolePages.value.get(roleIdKey(r.id)) || [])
  )
  if (!dirtyRoles.length) return
  savingRoleMenu.value = true
  const wantedByRole = new Map()
  try {
    for (const role of dirtyRoles) {
      wantedByRole.set(roleIdKey(role.id), new Set(role.pageKeys || []))
      await savePortalRolePages(role.id, [...(role.pageKeys || [])])
    }
    // 以服务端回读为准，避免未知 pageKey 被后台静默丢弃后前端仍显示已勾选
    const roleList = await listPortalRoles()
    roles.value = Array.isArray(roleList) ? roleList : roles.value
    const droppedKeys = []
    for (const role of roles.value) {
      const want = wantedByRole.get(roleIdKey(role.id))
      if (!want?.size) continue
      const got = new Set(role.pageKeys || [])
      for (const k of want) {
        if (!got.has(k)) droppedKeys.push(k)
      }
    }
    captureBaselines()
    if (droppedKeys.length) {
      ElMessage.warning(
        `部分页面未落库（pageKey 未在 poi-api 白名单）：${[...new Set(droppedKeys)].join('、')}。请升级并重启 poi-service 后重试。`
      )
      return
    }
    if (roleMenuDirty.value) {
      ElMessage.warning('已请求保存，但仍有未同步项，请再点保存或查看是否有失败提示')
      return
    }
    ElMessage.success(`已保存 ${dirtyRoles.length} 个角色`)
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
  } finally {
    savingRoleMenu.value = false
  }
}

function discardRoleMenu() {
  for (const role of roles.value) {
    const base = baselineRolePages.value.get(roleIdKey(role.id))
    role.pageKeys = base ? [...base] : []
  }
}

async function saveUserRoles() {
  if (!userRoleDirty.value || savingUserRoles.value) return
  const dirtyUsers = userRows.value.filter(
    (u) => !u.isManager && !sameIdList(u.roleIds, baselineUserRoles.value.get(u.username) || [])
  )
  if (!dirtyUsers.length) return
  savingUserRoles.value = true
  try {
    for (const user of dirtyUsers) {
      await savePortalUserRoles(user.username, [...(user.roleIds || [])])
      baselineUserRoles.value.set(user.username, sortedIds(user.roleIds))
    }
    baselineUserRoles.value = new Map(baselineUserRoles.value)
    ElMessage.success(`已保存 ${dirtyUsers.length} 人`)
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
  } finally {
    savingUserRoles.value = false
  }
}

function discardUserRoles() {
  for (const b of userBindings.value) {
    const base = baselineUserRoles.value.get(String(b.username || ''))
    b.roleIds = base ? [...base] : []
  }
  // 恢复基线有、当前绑定列表缺失的用户
  for (const [username, ids] of baselineUserRoles.value) {
    if (!userBindings.value.some((x) => x.username === username)) {
      userBindings.value.push({ username, roleIds: [...ids] })
    }
  }
}

async function confirmDiscardIfDirty(scopeDirty) {
  if (!scopeDirty) return true
  try {
    await ElMessageBox.confirm('有未保存的修改，确定放弃？', '确认', {
      type: 'warning',
      confirmButtonText: '放弃',
      cancelButtonText: '取消'
    })
    return true
  } catch {
    return false
  }
}

async function reloadWithConfirm() {
  if (savingRoleMenu.value || savingUserRoles.value) {
    ElMessage.warning('正在保存，请等保存完成后再刷新')
    return
  }
  if (!(await confirmDiscardIfDirty(anyDirty.value))) return
  await reload()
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
    // 列顺序 / 分组名跟侧栏菜单；多入口同 pageKey（账号管理+外发泰国权限）合并成一列显示
    pages.value = buildMatrixPageColumns(menuConfig, Array.isArray(pageList) ? pageList : [])
    roles.value = Array.isArray(roleList) ? roleList : []
    userBindings.value = Array.isArray(bindings) ? bindings : []
    allUsers.value = Array.isArray(users) ? users : users?.list || []
    if (!selectedRoleId.value && roles.value.length) {
      selectedRoleId.value = roles.value[0].id
    } else if (selectedRoleId.value && !roles.value.some((r) => r.id === selectedRoleId.value)) {
      selectedRoleId.value = roles.value[0]?.id ?? null
    }
    captureBaselines()
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    loading.value = false
  }
}

function openCreateRole() {
  createForm.value = { roleName: '', description: '' }
  createVisible.value = true
}

function buildRoleKey() {
  return `role_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`
}

async function submitCreate() {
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
    createVisible.value = false
    await reload()
    if (created?.id) selectedRoleId.value = created.id
    innerTab.value = 'roleMenu'
  } catch (e) {
    ElMessage.error(formatApiError(e, '创建失败'))
  } finally {
    creating.value = false
  }
}

async function removeSelectedRole() {
  const role = selectedRole.value
  if (!role) return
  if (role.isSystem) {
    ElMessage.warning('系统角色不可删除')
    return
  }
  if (!(await confirmDiscardIfDirty(anyDirty.value))) return
  try {
    await ElMessageBox.confirm(`删除角色「${role.roleName}」？`, '确认', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await deletePortalRole(role.id)
    selectedRoleId.value = null
    await reload()
  } catch (e) {
    ElMessage.error(formatApiError(e, '删除失败'))
  }
}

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

async function reloadViewAllWithConfirm() {
  if (!(await confirmDiscardIfDirty(viewAllDirty.value))) return
  await reloadViewAll()
}

async function reloadViewAll() {
  viewAllLoading.value = true
  try {
    const granted = await listPvaViewAllUsers()
    viewAllNames.value = Array.isArray(granted) ? granted : []
    baselineViewAll.value = sortedKeys(viewAllNames.value)
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    viewAllLoading.value = false
  }
}

function toggleViewAll(row, on) {
  const name = String(row?.username || '').trim()
  if (!name || viewAllSaving.value) return
  const want = on === true || on === 1 || on === 'true'
  if (name.toLowerCase() === currentUsername.value.toLowerCase() && !want) {
    ElMessage.warning('不能关掉自己')
    return
  }
  if (viewAllNameSet.value.has(name.toLowerCase()) === want) return
  const next = new Set(viewAllNames.value.map((item) => String(item || '').trim()).filter(Boolean))
  if (want) next.add(name)
  else next.delete(name)
  if (currentUsername.value) next.add(currentUsername.value)
  viewAllNames.value = [...next]
}

async function saveViewAll() {
  if (!viewAllDirty.value || viewAllSaving.value) return
  const next = new Set(viewAllNames.value.map((item) => String(item || '').trim()).filter(Boolean))
  if (currentUsername.value) next.add(currentUsername.value)
  viewAllSaving.value = true
  try {
    const saved = await savePvaViewAllUsers([...next])
    viewAllNames.value = Array.isArray(saved) ? saved : [...next]
    baselineViewAll.value = sortedKeys(viewAllNames.value)
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
  } finally {
    viewAllSaving.value = false
  }
}

function discardViewAll() {
  viewAllNames.value = [...baselineViewAll.value]
}

onMounted(reload)
defineExpose({ reload })
</script>

<style scoped>
.access-matrix-panel {
  --am-primary: #b8956a;
  --am-primary-strong: #a67c52;
  --am-border: #000;
  --am-surface: #fffdf8;
  --am-head: #f3ebe0;
  --am-text: #2c2820;
  --am-muted: #9a9286;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
.am-tabs {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
}
.am-tabs :deep(.el-tabs__header) {
  margin: 0 0 8px;
  flex-shrink: 0;
}
.am-tabs :deep(.el-tabs__item) {
  font-weight: 650;
  color: #6b6458;
}
.am-tabs :deep(.el-tabs__item.is-active) {
  color: var(--am-primary-strong);
}
.am-tabs :deep(.el-tabs__active-bar) {
  background: var(--am-primary);
}
.am-tabs :deep(.el-tabs__ink-bar),
.am-tabs :deep(.el-tabs__nav-wrap::after) {
  height: 1px;
}
.am-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.am-tabs :deep(.el-tab-pane) {
  height: 100%;
  display: flex;
  flex-direction: column;
  min-height: 0;
}
.am-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.am-sel {
  font-size: 12px;
  color: var(--am-primary-strong);
  font-weight: 600;
  margin-left: 4px;
}
.am-dirty {
  font-size: 12px;
  color: #c47a2c;
  font-weight: 650;
  margin-left: 4px;
}
.am-matrix-wrap {
  flex: 1;
  min-height: 0;
  border: 1px solid var(--am-border);
  background: var(--am-surface);
  overflow: hidden;
}
.am-matrix-table {
  --el-table-header-bg-color: var(--am-head);
  --el-table-border-color: #000;
  --el-table-row-hover-bg-color: rgba(184, 149, 106, 0.08);
  --el-table-bg-color: var(--am-surface);
  width: 100%;
  border: 1px solid #000;
}
.am-matrix-table :deep(.el-table__inner-wrapper::before),
.am-matrix-table :deep(.el-table__border-left-patch),
.am-matrix-table :deep(.el-table--border .el-table__inner-wrapper::after),
.am-matrix-table :deep(.el-table--border::after),
.am-matrix-table :deep(.el-table--border::before) {
  background-color: #000;
}
.am-matrix-table :deep(th.el-table__cell) {
  color: var(--am-text);
  font-weight: 700;
  font-size: 11px;
  padding: 6px 0;
}
/* 一级菜单分组表头 */
.am-matrix-table :deep(th.am-l1-group) {
  background: #ebe4d8 !important;
  color: #5c5346;
  font-size: 12px;
  font-weight: 750;
  letter-spacing: 0.04em;
}
.am-matrix-table :deep(td.el-table__cell) {
  padding: 4px 0;
}
.am-matrix-table :deep(.el-checkbox__input.is-checked .el-checkbox__inner) {
  background-color: var(--am-primary);
  border-color: var(--am-primary);
}
.am-matrix-table :deep(.el-table__body tr.is-selected-role > td.el-table__cell) {
  background: rgba(184, 149, 106, 0.14) !important;
}
.am-matrix-table :deep(.el-table__body tr.is-manager-row > td.el-table__cell) {
  background: rgba(0, 0, 0, 0.015);
}
.am-row-head {
  font-weight: 650;
  color: var(--am-text);
  margin-right: 4px;
}
.am-sys-tag {
  vertical-align: middle;
}
.am-na {
  color: var(--am-muted);
  font-size: 12px;
}
.am-toolbar :deep(.el-button--primary) {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
}
</style>
