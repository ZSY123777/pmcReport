<template>
  <div class="role-group-panel">
    <div class="rg-toolbar">
      <el-button size="small" type="primary" @click="openCreateGroup">新建角色组</el-button>
      <el-button size="small" @click="openCreateRole">新建角色</el-button>
      <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
      <span class="rg-hint">角色组只做归类，暂不改变菜单权限</span>
    </div>

    <div v-loading="loading" class="rg-split">
      <section class="rg-pane">
        <header class="rg-pane-head">角色组</header>
        <el-table :data="groups" border size="small" height="100%" empty-text="还没有角色组" class="rg-table">
          <el-table-column prop="groupName" label="名称" min-width="120" show-overflow-tooltip />
          <el-table-column prop="description" label="说明" min-width="140" show-overflow-tooltip />
          <el-table-column label="角色" width="64" align="center">
            <template #default="{ row }">{{ roleCount(row.id) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="120" align="center">
            <template #default="{ row }">
              <el-button link type="primary" size="small" @click="openEditGroup(row)">改名</el-button>
              <el-button link type="danger" size="small" @click="removeGroup(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </section>

      <section class="rg-pane">
        <header class="rg-pane-head">角色</header>
        <el-table :data="roles" border size="small" height="100%" empty-text="还没有角色" class="rg-table">
          <el-table-column prop="roleName" label="名称" min-width="120" show-overflow-tooltip>
            <template #default="{ row }">
              <span>{{ row.roleName }}</span>
              <el-tag v-if="row.isSystem" size="small" type="info" class="rg-tag">系统</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="所属角色组" min-width="180">
            <template #default="{ row }">
              <el-select
                :model-value="groupValue(row)"
                size="small"
                placeholder="未分组"
                :disabled="assigningId === row.id"
                @change="(value) => onAssign(row, value)"
              >
                <el-option label="未分组" :value="UNGROUPED" />
                <el-option
                  v-for="group in groups"
                  :key="group.id"
                  :label="group.groupName"
                  :value="group.id"
                />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column prop="description" label="说明" min-width="140" show-overflow-tooltip />
        </el-table>
      </section>
    </div>

    <el-dialog v-model="groupVisible" :title="groupForm.id ? '修改角色组' : '新建角色组'" width="380px" destroy-on-close append-to-body>
      <el-form label-width="56px" @submit.prevent="submitGroup">
        <el-form-item label="名称">
          <el-input v-model="groupForm.groupName" maxlength="64" placeholder="角色组名称" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="groupForm.description" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="groupVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitGroup">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="roleVisible" title="新建角色" width="380px" destroy-on-close append-to-body>
      <el-form label-width="72px" @submit.prevent="submitRole">
        <el-form-item label="名称">
          <el-input v-model="roleForm.roleName" maxlength="64" placeholder="角色名称" />
        </el-form-item>
        <el-form-item label="角色组">
          <el-select v-model="roleForm.groupId" clearable placeholder="未分组" style="width: 100%">
            <el-option
              v-for="group in groups"
              :key="group.id"
              :label="group.groupName"
              :value="group.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="roleForm.description" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="roleVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitRole">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { formatApiError } from '@fileVaultAuth'
import {
  assignPortalRoleGroup,
  createPortalRole,
  createPortalRoleGroup,
  deletePortalRoleGroup,
  listPortalRoleGroups,
  listPortalRoles,
  updatePortalRoleGroup
} from '../portalApi'

const UNGROUPED = 0

const loading = ref(false)
const saving = ref(false)
const assigningId = ref(null)
const groups = ref([])
const roles = ref([])
const groupVisible = ref(false)
const roleVisible = ref(false)
const groupForm = ref({ id: null, groupName: '', description: '' })
const roleForm = ref({ roleName: '', description: '', groupId: null })

function roleCount(groupId) {
  return roles.value.filter((role) => Number(role.groupId) === Number(groupId)).length
}

function groupValue(role) {
  const id = Number(role?.groupId)
  return Number.isFinite(id) && id > 0 ? id : UNGROUPED
}

async function reload() {
  loading.value = true
  try {
    const [groupList, roleList] = await Promise.all([
      listPortalRoleGroups(),
      listPortalRoles()
    ])
    groups.value = Array.isArray(groupList) ? groupList : []
    roles.value = Array.isArray(roleList) ? roleList : []
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    loading.value = false
  }
}

function openCreateGroup() {
  groupForm.value = { id: null, groupName: '', description: '' }
  groupVisible.value = true
}

function openEditGroup(row) {
  groupForm.value = {
    id: row.id,
    groupName: row.groupName || '',
    description: row.description || ''
  }
  groupVisible.value = true
}

async function submitGroup() {
  const name = String(groupForm.value.groupName || '').trim()
  if (!name) {
    ElMessage.warning('请填写名称')
    return
  }
  saving.value = true
  try {
    const payload = { groupName: name, description: groupForm.value.description || '' }
    if (groupForm.value.id) await updatePortalRoleGroup(groupForm.value.id, payload)
    else await createPortalRoleGroup(payload)
    groupVisible.value = false
    await reload()
    ElMessage.success(groupForm.value.id ? '已保存' : '已创建')
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
  } finally {
    saving.value = false
  }
}

async function removeGroup(row) {
  try {
    await ElMessageBox.confirm(
      `删除角色组「${row.groupName}」？组内角色会变为未分组，角色和菜单权限都保留。`,
      '确认',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  try {
    await deletePortalRoleGroup(row.id)
    await reload()
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(formatApiError(e, '删除失败'))
  }
}

function openCreateRole() {
  roleForm.value = { roleName: '', description: '', groupId: null }
  roleVisible.value = true
}

function buildRoleKey() {
  return `role_${Date.now().toString(36)}_${Math.random().toString(36).slice(2, 6)}`
}

async function submitRole() {
  const name = String(roleForm.value.roleName || '').trim()
  if (!name) {
    ElMessage.warning('请填写名称')
    return
  }
  saving.value = true
  try {
    const created = await createPortalRole({
      roleKey: buildRoleKey(),
      roleName: name,
      description: roleForm.value.description || ''
    })
    if (created?.id && roleForm.value.groupId) {
      await assignPortalRoleGroup(created.id, roleForm.value.groupId)
    }
    roleVisible.value = false
    await reload()
    ElMessage.success('已创建')
  } catch (e) {
    ElMessage.error(formatApiError(e, '创建失败'))
  } finally {
    saving.value = false
  }
}

async function onAssign(role, value) {
  const next = value === UNGROUPED || value == null ? null : Number(value)
  const prev = groupValue(role)
  if (next === (prev === UNGROUPED ? null : prev)) return
  assigningId.value = role.id
  try {
    await assignPortalRoleGroup(role.id, next)
    role.groupId = next
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
    await reload()
  } finally {
    assigningId.value = null
  }
}

onMounted(reload)
</script>

<style scoped>
.role-group-panel {
  --rg-primary: #b8956a;
  --rg-primary-strong: #a67c52;
  --rg-border: #e6ddd0;
  --rg-text: #2c2820;
  --rg-muted: #9a9286;
  --rg-head: #f3ebe0;
  display: flex;
  flex-direction: column;
  height: 100%;
  min-height: 0;
}
.rg-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.rg-hint {
  font-size: 12px;
  color: var(--rg-muted);
}
.rg-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(280px, 0.9fr) minmax(360px, 1.2fr);
  gap: 10px;
}
.rg-pane {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
  border: 1px solid #000;
  background: #fffdf8;
}
.rg-pane-head {
  flex-shrink: 0;
  padding: 6px 10px;
  font-size: 13px;
  font-weight: 700;
  background: var(--rg-head);
  border-bottom: 1px solid var(--rg-border);
}
.rg-table {
  flex: 1;
  min-height: 0;
  --el-table-header-bg-color: var(--rg-head);
  --el-table-border-color: #000;
  --el-table-bg-color: #fffdf8;
}
.rg-tag {
  margin-left: 6px;
  vertical-align: middle;
}
.rg-toolbar :deep(.el-button--primary),
.role-group-panel :deep(.el-button--primary) {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
}
@media (max-width: 960px) {
  .rg-split {
    grid-template-columns: 1fr;
    overflow: auto;
  }
  .rg-pane {
    min-height: 240px;
  }
}
</style>
