<template>
  <div class="out-th-roles-panel">
    <div class="add-row">
      <el-select
        v-model="addName"
        filterable
        clearable
        placeholder="选择要授权的用户"
        style="flex: 1; min-width: 160px"
      >
        <el-option
          v-for="u in candidateUsers"
          :key="u.username"
          :label="u.username"
          :value="u.username"
        />
      </el-select>
      <el-select v-model="addRole" placeholder="选择角色" style="width: 150px">
        <el-option
          v-for="item in OUT_TH_ROLE_OPTIONS"
          :key="item.value"
          :label="item.label"
          :value="item.value"
        />
      </el-select>
      <el-button type="primary" :loading="saving" @click="addUser">授权/更新</el-button>
      <el-button :loading="loading" @click="loadData">刷新</el-button>
    </div>
    <p class="hint">
      角色：超管 / PMC / 物料管理员 / 查看。admin 默认全有，不出现在选人列表。
    </p>
    <el-table
      v-loading="loading"
      :data="displayRows"
      border
      size="small"
      height="100%"
      empty-text="暂无角色授权"
      class="role-table"
    >
      <el-table-column prop="username" label="用户" min-width="120" />
      <el-table-column prop="roleLabel" label="角色" width="120" />
      <el-table-column prop="grantedBy" label="授权人" width="100" />
      <el-table-column label="授权时间" min-width="160">
        <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="90" align="center">
        <template #default="{ row }">
          <el-button link type="danger" size="small" @click="removeUser(row.username)">取消</el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchAdminUsers, formatApiError } from '@fileVaultAuth'
import {
  OUT_TH_ROLE_OPTIONS,
  addOutThPageAdmin,
  listOutThPageAdmins,
  removeOutThPageAdmin
} from '../outThAdminApi'

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const allUsers = ref([])
const addName = ref('')
const addRole = ref('pmc')

const candidateUsers = computed(() =>
  allUsers.value.filter((u) => {
    const name = String(u.username || '')
    if (!name || !u.enabled) return false
    if (u.isManager) return false
    return true
  })
)

const displayRows = computed(() => {
  const managers = new Set(
    allUsers.value
      .filter((u) => u?.isManager)
      .map((u) => String(u.username || '').trim().toLowerCase())
      .filter(Boolean)
  )
  return rows.value
    .filter((row) => {
      const name = String(row?.username || '').trim()
      if (!name) return false
      if (managers.has(name.toLowerCase())) return false
      if (name.toLowerCase() === 'admin') return false
      return true
    })
    .map((row) => ({
      ...row,
      roleLabel:
        row.roleLabel ||
        OUT_TH_ROLE_OPTIONS.find((o) => o.value === (row.roleCode || row.role_code))?.label ||
        row.roleCode ||
        row.role_code ||
        '—'
    }))
})

function formatTime(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 19)
}

async function loadData() {
  loading.value = true
  addName.value = ''
  addRole.value = 'pmc'
  try {
    const [adminsRes, usersRes] = await Promise.all([
      listOutThPageAdmins(),
      fetchAdminUsers().catch(() => [])
    ])
    rows.value = Array.isArray(adminsRes?.data) ? adminsRes.data : []
    allUsers.value = Array.isArray(usersRes) ? usersRes : Array.isArray(usersRes?.data) ? usersRes.data : []
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载外发泰国授权失败'))
  } finally {
    loading.value = false
  }
}

async function addUser() {
  if (saving.value) return
  const name = String(addName.value || '').trim()
  const roleCode = String(addRole.value || '').trim()
  if (!name) {
    ElMessage.error('请选择要授权的用户')
    return
  }
  if (!roleCode) {
    ElMessage.error('请选择角色')
    return
  }
  saving.value = true
  try {
    await addOutThPageAdmin(name, roleCode)
    const roleLabel = OUT_TH_ROLE_OPTIONS.find((item) => item.value === roleCode)?.label || roleCode
    ElMessage.success(`已更新 ${name} 的角色：${roleLabel}`)
    await loadData()
  } catch (e) {
    ElMessage.error(formatApiError(e, '授权失败'))
  } finally {
    saving.value = false
  }
}

async function removeUser(username) {
  try {
    await ElMessageBox.confirm(`确定取消「${username}」的外发泰国管理授权？`, '取消授权', {
      type: 'error',
      confirmButtonText: '确定',
      cancelButtonText: '取消'
    })
  } catch {
    return
  }
  try {
    await removeOutThPageAdmin(username)
    ElMessage.success('已取消授权')
    await loadData()
  } catch (e) {
    ElMessage.error(formatApiError(e, '取消失败'))
  }
}

onMounted(loadData)

defineExpose({ loadData })
</script>

<style scoped>
.out-th-roles-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.hint {
  margin: 0 0 10px;
  font-size: 12px;
  line-height: 1.45;
  color: #9a9286;
  flex-shrink: 0;
}

.add-row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-bottom: 8px;
  align-items: center;
  flex-shrink: 0;
}

.role-table {
  width: 100%;
  flex: 1;
  min-height: 0;
  background: #fffdf8;
}
</style>
