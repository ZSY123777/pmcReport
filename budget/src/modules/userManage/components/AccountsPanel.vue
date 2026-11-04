<template>
  <div class="accounts-panel">
    <div class="toolbar">
      <el-button type="primary" @click="openCreate">新增用户</el-button>
      <el-button :loading="loading" @click="loadUsers">刷新</el-button>
    </div>

    <el-table
      v-loading="loading"
      :data="users"
      stripe
      border
      size="small"
      height="100%"
      class="user-table"
    >
      <el-table-column prop="username" label="姓名" width="120" />
      <el-table-column label="状态" width="88" align="center">
        <template #default="{ row }">
          <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
            {{ row.enabled ? '启用' : '禁用' }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="管理员" width="88" align="center">
        <template #default="{ row }">
          <el-tag v-if="row.isManager" type="warning" size="small">是</el-tag>
          <span v-else class="muted">—</span>
        </template>
      </el-table-column>
      <el-table-column prop="loginCount" label="登录次数" width="96" align="center" />
      <el-table-column label="最近登录" width="168">
        <template #default="{ row }">{{ formatTime(row.lastLoginAt) }}</template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="120" show-overflow-tooltip />
      <el-table-column label="操作" width="220" fixed="right" align="center">
        <template #default="{ row }">
          <el-button size="small" type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button
            size="small"
            :type="row.enabled ? 'warning' : 'success'"
            @click="toggleEnabled(row)"
          >
            {{ row.enabled ? '禁用' : '启用' }}
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog
      v-model="createVisible"
      title="新增用户"
      width="420px"
      destroy-on-close
      append-to-body
      @keyup.enter="(e) => confirmOnEnter(e, submitCreate, createSaving)"
    >
      <p class="pwd-rule-tip">{{ PASSWORD_RULE_HINT }}</p>
      <el-form label-width="72px" @submit.prevent="submitCreate">
        <el-form-item label="姓名" required>
          <el-input v-model="createForm.username" placeholder="真实姓名" maxlength="80" />
        </el-form-item>
        <el-form-item label="密码" required>
          <el-input
            v-model="createForm.password"
            type="password"
            show-password
            :placeholder="PASSWORD_RULE_HINT_SHORT"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" placeholder="可选" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button native-type="button" @click="createVisible = false">取消</el-button>
        <el-button native-type="button" type="primary" :loading="createSaving" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="editVisible"
      title="编辑用户"
      width="440px"
      destroy-on-close
      append-to-body
      @keyup.enter="(e) => confirmOnEnter(e, submitEdit, editSaving)"
    >
      <p class="pwd-rule-tip">{{ PASSWORD_RULE_HINT }}（不改密码可留空）</p>
      <el-form label-width="88px" @submit.prevent="submitEdit">
        <el-form-item label="姓名" required>
          <el-input v-model="editForm.username" placeholder="真实姓名" maxlength="80" />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input
            v-model="editForm.password"
            type="password"
            show-password
            :placeholder="PASSWORD_RULE_HINT_SHORT"
          />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="editForm.remark" placeholder="可选" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button native-type="button" @click="editVisible = false">取消</el-button>
        <el-button native-type="button" type="primary" :loading="editSaving" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  adminCreateUser,
  adminUpdateUser,
  adminSetUserEnabled,
  fetchAdminUsers,
  formatApiError
} from '@fileVaultAuth'
import {
  PASSWORD_RULE_HINT,
  PASSWORD_RULE_HINT_SHORT,
  validatePassword
} from '../../fileVaultAuth/passwordPolicy'

const emit = defineEmits(['loaded'])

const loading = ref(false)
const users = ref([])
const createVisible = ref(false)
const createSaving = ref(false)
const createForm = ref({ username: '', password: '', remark: '' })
const editVisible = ref(false)
const editSaving = ref(false)
const editTarget = ref(null)
const editForm = ref({ username: '', password: '', remark: '' })

function formatTime(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 19)
}

function confirmOnEnter(e, submit, loadingRef) {
  const isLoading = loadingRef && typeof loadingRef === 'object' ? loadingRef.value : !!loadingRef
  if (isLoading) return
  if (e.isComposing) return
  const tag = (e.target?.tagName || '').toLowerCase()
  if (tag === 'textarea' && !e.ctrlKey) return
  if (tag === 'button') return
  submit()
}

async function loadUsers() {
  loading.value = true
  try {
    users.value = await fetchAdminUsers()
    emit('loaded', users.value)
  } catch (e) {
    ElMessage.error(formatApiError(e, '加载失败'))
  } finally {
    loading.value = false
  }
}

function openCreate() {
  createForm.value = { username: '', password: '', remark: '' }
  createVisible.value = true
}

async function submitCreate() {
  const { username, password, remark } = createForm.value
  if (!username.trim() || !password) {
    ElMessage.warning('请填写姓名和密码')
    return
  }
  const policyErr = validatePassword(password)
  if (policyErr) {
    ElMessage.warning(`${PASSWORD_RULE_HINT}（${policyErr}）`)
    return
  }
  createSaving.value = true
  try {
    await adminCreateUser(username.trim(), password, remark.trim())
    ElMessage.success('用户已创建')
    createVisible.value = false
    await loadUsers()
  } catch (e) {
    ElMessage.error(formatApiError(e, '创建失败'))
  } finally {
    createSaving.value = false
  }
}

async function toggleEnabled(row) {
  const next = !row.enabled
  const action = next ? '启用' : '禁用'
  try {
    await ElMessageBox.confirm(`确定${action}用户「${row.username}」？`, '确认', { type: 'warning' })
    await adminSetUserEnabled(row.id, next)
    ElMessage.success(`已${action}`)
    await loadUsers()
  } catch (e) {
    if (e !== 'cancel') {
      ElMessage.error(formatApiError(e, '操作失败'))
    }
  }
}

function openEdit(row) {
  editTarget.value = row
  editForm.value = {
    username: row.username || '',
    password: '',
    remark: row.remark || ''
  }
  editVisible.value = true
}

async function submitEdit() {
  if (!editTarget.value?.id) return
  const username = editForm.value.username.trim()
  if (!username) {
    ElMessage.warning('请填写姓名')
    return
  }
  if (editForm.value.password) {
    const policyErr = validatePassword(editForm.value.password)
    if (policyErr) {
      ElMessage.warning(`${PASSWORD_RULE_HINT}（${policyErr}）`)
      return
    }
  }
  editSaving.value = true
  try {
    await adminUpdateUser(editTarget.value.id, {
      username,
      password: editForm.value.password || undefined,
      remark: editForm.value.remark
    })
    ElMessage.success('已保存')
    editVisible.value = false
    await loadUsers()
  } catch (e) {
    ElMessage.error(formatApiError(e, '保存失败'))
  } finally {
    editSaving.value = false
  }
}

onMounted(loadUsers)

defineExpose({ loadUsers })
</script>

<style scoped>
.accounts-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.toolbar {
  margin-bottom: 10px;
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

.user-table {
  width: 100%;
  flex: 1;
  min-height: 0;
  background: #fffdf8;
}

.muted {
  color: #c4bcb0;
}

.pwd-rule-tip {
  margin: 0 0 14px;
  padding: 10px 12px;
  font-size: 13px;
  color: #9a3412;
  line-height: 1.55;
  background: #fff7ed;
  border: 1px solid #fed7aa;
  border-radius: 6px;
}
</style>
