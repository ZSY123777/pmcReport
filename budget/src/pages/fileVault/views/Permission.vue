<template>
  <FileVaultAuthShell
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="权限管理"
    login-title="文件库登录"
    @ready="onAuthReady"
  >
  <div class="permission-page">
    <header class="page-header">
      <div>
        <p class="subtitle">仅配置在 manager-usernames 中的人员可访问</p>
      </div>
      <el-button @click="goBack">返回文件库</el-button>
    </header>
    <div v-if="forbidden" class="forbidden-box">
      <p>{{ forbiddenMsg }}</p>
      <el-button type="primary" @click="goBack">返回文件库</el-button>
    </div>

    <template v-else>
      <div class="toolbar">
        <el-button type="primary" @click="openCreate">新增用户</el-button>
        <el-button :loading="loading" @click="loadUsers">刷新</el-button>
      </div>

      <el-table v-loading="loading" :data="users" stripe class="user-table">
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
            <el-button
              size="small"
              :type="row.enabled ? 'warning' : 'success'"
              @click="toggleEnabled(row)"
            >
              {{ row.enabled ? '禁用' : '启用' }}
            </el-button>
            <el-button size="small" type="primary" @click="openResetPwd(row)">重置密码</el-button>
          </template>
        </el-table-column>
      </el-table>
    </template>

    <el-dialog
      v-model="createVisible"
      title="新增用户"
      width="420px"
      destroy-on-close
      @keyup.enter="(e) => confirmOnEnter(e, submitCreate, createSaving)"
    >
      <el-form label-width="72px">
        <el-form-item label="姓名" required>
          <el-input v-model="createForm.username" placeholder="真实姓名" maxlength="80" />
        </el-form-item>
        <el-form-item label="密码" required>
          <el-input v-model="createForm.password" type="password" show-password placeholder="初始密码" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="createForm.remark" placeholder="可选" maxlength="500" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="createSaving" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="resetVisible"
      :title="`重置密码 · ${resetTarget?.username || ''}`"
      width="400px"
      destroy-on-close
      @keyup.enter="(e) => confirmOnEnter(e, submitReset, resetSaving)"
    >
      <el-input v-model="resetPassword" type="password" show-password placeholder="新密码" />
      <template #footer>
        <el-button @click="resetVisible = false">取消</el-button>
        <el-button type="primary" :loading="resetSaving" @click="submitReset">确定</el-button>
      </template>
    </el-dialog>
  </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  FileVaultAuthShell,
  isManager,
  adminCreateUser,
  adminResetUserPassword,
  adminSetUserEnabled,
  fetchAdminUsers,
  formatApiError
} from '@fileVaultAuth'

const router = useRouter()
const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const loading = ref(false)
const forbidden = ref(false)
const forbiddenMsg = ref('')
const users = ref([])

const createVisible = ref(false)
const createSaving = ref(false)
const createForm = ref({ username: '', password: '', remark: '' })

const resetVisible = ref(false)
const resetSaving = ref(false)
const resetTarget = ref(null)
const resetPassword = ref('')

function formatTime(v) {
  if (!v) return '—'
  return String(v).replace('T', ' ').slice(0, 19)
}

function confirmOnEnter(e, submit, loading) {
  const isLoading = loading && typeof loading === 'object' ? loading.value : !!loading
  if (isLoading) return
  if (e.isComposing) return
  const tag = (e.target?.tagName || '').toLowerCase()
  if (tag === 'textarea' && !e.ctrlKey) return
  if (tag === 'textarea') e.preventDefault()
  if (tag === 'button') return
  submit()
}

function goBack() {
  router.push('/fileVault/')
}

function ensureAccess() {
  if (!authIsManager.value && !isManager()) {
    forbidden.value = true
    forbiddenMsg.value = '无权访问权限管理，仅指定人员可进入'
    return false
  }
  return true
}

async function onAuthReady() {
  if (ensureAccess()) {
    await loadUsers()
  }
}
async function loadUsers() {
  loading.value = true
  try {
    users.value = await fetchAdminUsers()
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

function openResetPwd(row) {
  resetTarget.value = row
  resetPassword.value = ''
  resetVisible.value = true
}

async function submitReset() {
  if (!resetPassword.value) {
    ElMessage.warning('请填写新密码')
    return
  }
  resetSaving.value = true
  try {
    await adminResetUserPassword(resetTarget.value.id, resetPassword.value)
    ElMessage.success('密码已重置')
    resetVisible.value = false
  } catch (e) {
    ElMessage.error(formatApiError(e, '重置失败'))
  } finally {
    resetSaving.value = false
  }
}
</script>

<style scoped>
.permission-page {
  width: 88%;
  max-width: 1100px;
  margin: 0 auto;
  min-height: 100vh;
  padding: 20px 0 40px;
}

.page-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  margin-bottom: 20px;
  background: #fff;
  border-radius: 14px;
  border: 1px solid #ebeef5;
  box-shadow: 0 10px 32px rgba(31, 45, 61, 0.06);
  padding: 20px 22px;
}

.forbidden-box,
.user-table {
  background: #fff;
  border-radius: 14px;
  border: 1px solid #ebeef5;
  box-shadow: 0 10px 32px rgba(31, 45, 61, 0.06);
}

.user-table {
  padding: 4px;
}

.title {
  margin: 0;
  font-size: 22px;
  color: #303133;
}

.subtitle {
  margin: 8px 0 0;
  font-size: 13px;
  color: #909399;
}

.toolbar {
  margin-bottom: 14px;
  display: flex;
  gap: 10px;
}

.user-table {
  width: 100%;
}

.forbidden-box {
  text-align: center;
  padding: 60px 20px;
  background: #fff;
  border-radius: 12px;
  border: 1px solid #ebeef5;
}

.forbidden-box p {
  margin-bottom: 20px;
  color: #606266;
  font-size: 15px;
}

.muted {
  color: #c0c4cc;
}
</style>
