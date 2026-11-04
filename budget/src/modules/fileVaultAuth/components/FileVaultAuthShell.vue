<template>
  <div class="fv-auth-shell-page">
    <div class="fv-auth-shell" :class="{ 'is-locked': !authenticated }">
      <div class="fv-auth-shell-body">
        <header v-if="effectiveShowHeader" class="page-header">
          <h1 class="title">{{ title }}</h1>
          <div v-if="$slots['header-leading']" class="header-leading">
            <slot name="header-leading" />
          </div>
          <div v-if="$slots['header-extra']" class="header-extra">
            <slot name="header-extra" />
          </div>
          <div v-if="authenticated" class="header-user">
            <el-dropdown trigger="click" @command="onUserCommand">
              <span class="user-trigger">
                <span class="user-avatar">{{ userInitial }}</span>
                <span class="user-name">{{ authUsername }}</span>
                <span class="user-caret">▾</span>
              </span>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="profile">个人中心</el-dropdown-item>
                  <el-dropdown-item v-if="authIsManager && showPageAdminGrant" command="pageAdmin">管理授权</el-dropdown-item>
                  <el-dropdown-item v-if="authIsManager && showAudit" command="audit">操作审计</el-dropdown-item>
                  <el-dropdown-item v-if="authIsManager && showPermission" command="permission">用户管理</el-dropdown-item>
                  <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </header>
        <slot />
      </div>

      <el-dialog
        v-model="profileVisible"
        title="个人中心"
        width="420px"
        destroy-on-close
        append-to-body
        @closed="resetProfileForm"
        @keyup.enter="(e) => confirmOnEnter(e, submitProfile, profileSaving)"
      >
        <p class="pwd-rule-tip">{{ PASSWORD_RULE_HINT }}（不改密码可留空）</p>
        <el-form label-width="88px" @submit.prevent>
          <el-form-item label="姓名">
            <el-input
              v-model="profileName"
              placeholder="真实姓名（即登录名）"
              maxlength="80"
              clearable
            />
          </el-form-item>
          <el-form-item label="原密码">
            <el-input
              v-model="profileOldPwd"
              type="password"
              show-password
              placeholder="改密码时必填"
              autocomplete="current-password"
            />
          </el-form-item>
          <el-form-item label="新密码">
            <el-input
              v-model="profileNewPwd"
              type="password"
              show-password
              :placeholder="PASSWORD_RULE_HINT_SHORT"
              autocomplete="new-password"
            />
          </el-form-item>
          <el-form-item label="确认密码">
            <el-input
              v-model="profileConfirmPwd"
              type="password"
              show-password
              placeholder="再次输入新密码"
              autocomplete="new-password"
              @keyup.enter="submitProfile"
            />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="profileVisible = false">取消</el-button>
          <el-button type="primary" :loading="profileSaving" @click="submitProfile">
            保存
          </el-button>
        </template>
      </el-dialog>
    </div>

    <div v-if="!authenticated" class="auth-mask">
      <div v-if="sessionRestoring" class="auth-restoring">
        <el-icon class="is-loading"><Loading /></el-icon>
        <span>正在恢复登录…</span>
      </div>
      <div v-else class="auth-panel auth-panel-solo">
        <div class="auth-panel-main">
          <div class="auth-title">{{ loginTitle }}</div>
          <div class="auth-desc">请输入真实姓名与密码</div>
          <el-input
            v-model="loginName"
            placeholder="姓名"
            clearable
            @keyup.enter="focusPassword"
          />
          <el-input
            ref="passwordInputRef"
            v-model="loginPassword"
            type="password"
            show-password
            placeholder="请输入密码"
            class="auth-pwd"
            @keyup.enter="submitLogin"
          />
          <div v-if="loginError" class="auth-error">{{ loginError }}</div>
          <el-button type="primary" class="auth-btn" :loading="loginLoading" @click="submitLogin">
            登录
          </el-button>
          <div v-if="feishuLoginAvailable" class="auth-divider">
            <span>或</span>
          </div>
          <el-button
            v-if="feishuLoginAvailable"
            class="auth-btn auth-feishu-btn"
            :loading="feishuLoginLoading"
            @click="startFeishuLogin"
          >
            飞书授权登录
          </el-button>
          <el-button class="auth-link-btn" text type="primary" @click="openRegister">
            没有账号？注册
          </el-button>
        </div>
      </div>
    </div>

    <el-dialog
      v-model="forcePwdVisible"
      title="首次登录须修改密码"
      width="440px"
      :close-on-click-modal="false"
      :close-on-press-escape="false"
      :show-close="false"
      destroy-on-close
      append-to-body
      @keyup.enter="(e) => confirmOnEnter(e, submitForcePassword, forcePwdSaving)"
    >
      <p class="pwd-rule-tip">为保障账号安全，请设置新密码。<br />{{ PASSWORD_RULE_HINT }}</p>
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="原密码">
          <el-input v-model="forceOldPwd" type="password" show-password autocomplete="current-password" />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input
            v-model="forceNewPwd"
            type="password"
            show-password
            :placeholder="PASSWORD_RULE_HINT_SHORT"
            autocomplete="new-password"
          />
        </el-form-item>
        <el-form-item label="确认密码">
          <el-input
            v-model="forceConfirmPwd"
            type="password"
            show-password
            placeholder="再次输入新密码"
            autocomplete="new-password"
            @keyup.enter="submitForcePassword"
          />
        </el-form-item>
      </el-form>
      <div v-if="forcePwdError" class="auth-error">{{ forcePwdError }}</div>
      <template #footer>
        <el-button @click="cancelForcePassword">退出登录</el-button>
        <el-button type="primary" :loading="forcePwdSaving" @click="submitForcePassword">确认修改</el-button>
      </template>
    </el-dialog>

    <el-dialog
      v-model="registerVisible"
      title="注册账号"
      width="420px"
      destroy-on-close
      append-to-body
      class="fv-register-dialog"
      @closed="resetRegisterForm"
      @keyup.enter="(e) => confirmOnEnter(e, submitRegister, regLoading)"
    >
      <div class="reg-panel reg-panel-solo">
        <div class="reg-panel-main">
          <p class="register-tip pwd-rule-tip">首次使用请注册，姓名即登录名。<br />{{ PASSWORD_RULE_HINT }}</p>
          <el-input
            v-model="regName"
            placeholder="真实姓名"
            clearable
            maxlength="80"
          />
          <el-input
            v-model="regPassword"
            type="password"
            show-password
            :placeholder="PASSWORD_RULE_HINT_SHORT"
            class="auth-pwd"
          />
          <el-input
            v-model="regConfirm"
            type="password"
            show-password
            placeholder="确认密码"
            class="auth-pwd"
            @keyup.enter="submitRegister"
          />
          <div v-if="regError" class="auth-error">{{ regError }}</div>
        </div>
      </div>
      <template #footer>
        <el-button @click="registerVisible = false">取消</el-button>
        <el-button type="primary" :loading="regLoading" @click="submitRegister">注册并登录</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Loading } from '@element-plus/icons-vue'
import {
  clearAuth,
  getUsername,
  isLoggedIn,
  isManager as readIsManager,
  AUTH_ALIGN_INTERVAL_MS,
  FV_AUTH_ALIGNED_EVENT,
  FV_AUTH_EXPIRED_EVENT
} from '../session'
import {
  alignSession,
  changeProfile,
  consumeFeishuTicket,
  feishuAuthorizeUrl,
  fetchCurrentUser,
  fetchFeishuLoginStatus,
  fetchPublicUsernames,
  login,
  logout,
  register
} from '../api'
import { formatApiError, formatAuthError } from '../apiError'
import { PASSWORD_RULE_HINT, PASSWORD_RULE_HINT_SHORT, validatePassword } from '../passwordPolicy'
import { fuzzyMatchUsername } from '../usernameMatch'
import {
  FV_PARENT_AUTH_MSG,
  FV_REQUEST_PARENT_AUTH_MSG,
  OUT_TH_PARENT_SHELL_MSG,
  applyParentAuthPayload,
  isEmbedInParentFrame,
  notifyParentAuthExpired
} from '../embed'

const props = defineProps({
  title: { type: String, default: '' },
  loginTitle: { type: String, default: '文件库登录' },
  showHeader: { type: Boolean, default: true },
  /** 文件库「操作审计」；非文件库页面请关闭 */
  showAudit: { type: Boolean, default: true },
  /** 跳转文件库权限管理；非文件库页可按需关闭 */
  showPermission: { type: Boolean, default: true },
  /** OutTH 等页：「管理授权」入口，仅超级管理员可见 */
  showPageAdminGrant: { type: Boolean, default: false }
})

const authenticated = defineModel('authenticated', { type: Boolean, default: false })
const username = defineModel('username', { type: String, default: '' })
const isManager = defineModel('isManager', { type: Boolean, default: false })

const emit = defineEmits(['ready', 'logout', 'audit', 'page-admin'])

const sessionRestoring = ref(true)
const authUsername = ref(getUsername())
const authIsManager = ref(readIsManager())
/** 防止「恢复会话」异步结果覆盖已成功的登录态 */
let restoreSeq = 0
/** 避免父页同步与本地恢复重复触发 ready */
let lastReadyKey = ''
/** 管理中心 iframe：继承父页登录，避免顶栏已登录却再弹登录 */
const embedInParent = isEmbedInParentFrame()
/** @type {Array<(ok: boolean) => void>} */
let parentAuthWaiters = []
let parentAuthListening = false
let alignTimer = null

function settleParentAuthWaiters(ok) {
  const list = parentAuthWaiters
  parentAuthWaiters = []
  list.forEach((fn) => {
    try {
      fn(!!ok)
    } catch {
      /* ignore */
    }
  })
}

function waitForParentAuth(timeoutMs = 1500) {
  if (!embedInParent) return Promise.resolve(false)
  return new Promise((resolve) => {
    let settled = false
    const done = (ok) => {
      if (settled) return
      settled = true
      clearTimeout(timer)
      resolve(!!ok)
    }
    const timer = setTimeout(() => done(false), timeoutMs)
    parentAuthWaiters.push(done)
    requestParentAuth()
  })
}

function requestParentAuth() {
  if (!embedInParent || typeof window === 'undefined') return
  try {
    window.parent.postMessage({ type: FV_REQUEST_PARENT_AUTH_MSG }, window.location.origin)
  } catch {
    /* ignore */
  }
}

function acceptRestoredUser(data, fallbackName = '') {
  authUsername.value = data?.username || fallbackName || getUsername()
  authIsManager.value = !!(data?.isManager ?? readIsManager())
  if (data?.mustChangePassword) {
    openForcePassword('')
    settleParentAuthWaiters(false)
    return
  }
  authenticated.value = true
  syncModelsFromAuth()
  emitReady()
  settleParentAuthWaiters(true)
}

async function applyParentAuthMessage(auth) {
  if (!auth || auth.loggedOut) {
    if (auth?.loggedOut) {
      clearAuth()
      clearModels()
      authenticated.value = false
      sessionRestoring.value = false
      settleParentAuthWaiters(false)
    }
    return false
  }
  if (!applyParentAuthPayload(auth)) {
    settleParentAuthWaiters(false)
    return false
  }
  const seq = ++restoreSeq
  sessionRestoring.value = true
  try {
    const data = await fetchCurrentUser()
    if (seq !== restoreSeq) return false
    acceptRestoredUser(data, auth.username)
    sessionRestoring.value = false
    return true
  } catch (e) {
    if (seq !== restoreSeq) return false
    // 父页下发的 token/Cookie 无效：绝不假装已登录（否则会「顶栏 admin + 请先登录文件库」死循环）
    clearAuth()
    clearModels()
    sessionRestoring.value = false
    settleParentAuthWaiters(false)
    const status = e?.response?.status
    if (status === 401 || /请先登录|登录已失|登录已过/.test(String(e?.message || e?.serverMessage || ''))) {
      notifyParentAuthExpired()
    }
    return false
  }
}

function onParentAuthMessage(ev) {
  if (typeof window === 'undefined') return
  if (ev.origin !== window.location.origin) return
  const data = ev.data
  if (!data || typeof data !== 'object') return
  if (data.type === FV_PARENT_AUTH_MSG) {
    if (data.loggedOut) {
      applyParentAuthMessage({ loggedOut: true })
      return
    }
    applyParentAuthMessage(data.auth || data)
    return
  }
  if (data.type === OUT_TH_PARENT_SHELL_MSG && data.auth) {
    applyParentAuthMessage(data.auth)
  }
}

const loginName = ref('')
const loginPassword = ref('')
const loginError = ref('')
const loginLoading = ref(false)
const passwordInputRef = ref(null)
const loginUserFilter = ref('')
const feishuLoginAvailable = ref(false)
const feishuLoginConfigured = ref(false)
const feishuLoginLoading = ref(false)

const regName = ref('')
const regPassword = ref('')
const regConfirm = ref('')
const regError = ref('')
const regLoading = ref(false)
const registerVisible = ref(false)
const regUserFilter = ref('')

const registeredUsernames = ref([])
const usernamesLoading = ref(false)
const usernamesError = ref('')
let usernamesLoaded = false
let usernamesLoadSeq = 0

const profileVisible = ref(false)
const profileName = ref('')
const profileOldPwd = ref('')
const profileNewPwd = ref('')
const profileConfirmPwd = ref('')
const profileSaving = ref(false)

const forcePwdVisible = ref(false)
const forceOldPwd = ref('')
const forceNewPwd = ref('')
const forceConfirmPwd = ref('')
const forcePwdSaving = ref(false)
const forcePwdError = ref('')

const userInitial = computed(() => {
  const name = (authUsername.value || '').trim()
  return name ? name.charAt(0) : '用'
})

const effectiveShowHeader = computed(() => props.showHeader)

function fuzzyMatch(name, keyword) {
  return fuzzyMatchUsername(name, keyword)
}

const filteredLoginUsernames = computed(() =>
  registeredUsernames.value.filter((n) => fuzzyMatch(n, loginUserFilter.value))
)

const filteredRegUsernames = computed(() =>
  registeredUsernames.value.filter((n) => fuzzyMatch(n, regUserFilter.value))
)

async function loadUsernames(force = false) {
  if (usernamesLoaded && !force) return
  const seq = ++usernamesLoadSeq
  usernamesLoading.value = true
  usernamesError.value = ''
  try {
    const list = await fetchPublicUsernames()
    if (seq !== usernamesLoadSeq) return
    registeredUsernames.value = Array.isArray(list)
      ? list.map((x) => String(x || '').trim()).filter(Boolean)
      : []
    usernamesLoaded = true
  } catch (e) {
    if (seq !== usernamesLoadSeq) return
    usernamesError.value = formatApiError(e, '加载用户列表失败（此接口无需登录）')
    // 失败时保留已有名单，避免并发请求失败把列表清空
    if (!registeredUsernames.value.length) {
      usernamesLoaded = false
    }
  } finally {
    if (seq === usernamesLoadSeq) {
      usernamesLoading.value = false
    }
  }
}

function pickLoginUsername(name) {
  loginName.value = name
  loginError.value = ''
  focusPassword()
}

function pickRegUsername(name) {
  regName.value = name
  regError.value = '该姓名已注册，请直接登录或更换姓名'
}

function syncModelsFromAuth() {
  username.value = authUsername.value
  isManager.value = authIsManager.value
  authenticated.value = true
}

function clearModels() {
  authUsername.value = ''
  authIsManager.value = false
  username.value = ''
  isManager.value = false
  authenticated.value = false
  lastReadyKey = ''
}

function confirmOnEnter(e, submit, loading) {
  const isLoading = loading && typeof loading === 'object' ? loading.value : !!loading
  if (isLoading) return
  if (e.isComposing) return
  const tag = (e.target?.tagName || '').toLowerCase()
  if (tag === 'textarea' && !e.ctrlKey) return
  if (tag === 'textarea') e.preventDefault()
  if (tag === 'button') return
  if (e.target?.closest?.('.el-checkbox')) return
  if (e.target?.closest?.('.el-table__body')) return
  if (e.target?.closest?.('.el-upload')) return
  submit()
}

function focusPassword() {
  passwordInputRef.value?.focus?.()
}

function openRegister() {
  resetRegisterForm()
  registerVisible.value = true
  loadUsernames()
}

function resetRegisterForm() {
  regName.value = ''
  regPassword.value = ''
  regConfirm.value = ''
  regError.value = ''
  regUserFilter.value = ''
}

function openProfile() {
  resetProfileForm()
  profileName.value = authUsername.value || ''
  profileVisible.value = true
}

function resetProfileForm() {
  profileName.value = authUsername.value || ''
  profileOldPwd.value = ''
  profileNewPwd.value = ''
  profileConfirmPwd.value = ''
}

function emitReady() {
  const key = `${String(authUsername.value || '').trim()}|${authIsManager.value ? 1 : 0}`
  if (authenticated.value && key && key === lastReadyKey) return
  lastReadyKey = key
  nextTick(() => {
    emit('ready', {
      username: authUsername.value,
      isManager: authIsManager.value
    })
  })
}

async function submitLogin() {
  const name = loginName.value.trim()
  const pwd = loginPassword.value
  if (!name && !pwd) {
    loginError.value = '请填写姓名和密码'
    return
  }
  if (!name) {
    loginError.value = '请填写姓名'
    return
  }
  if (!pwd) {
    loginError.value = '请填写密码'
    return
  }
  loginLoading.value = true
  loginError.value = ''
  try {
    const data = await login(name, pwd)
    restoreSeq += 1
    authUsername.value = data.username || name
    authIsManager.value = !!data.isManager
    loginPassword.value = ''
    loginError.value = ''
    if (data?.mustChangePassword) {
      openForcePassword(pwd)
    } else {
      syncModelsFromAuth()
      emitReady()
    }
  } catch (e) {
    loginError.value = formatAuthError(e, '登录')
  } finally {
    loginLoading.value = false
  }
}

function openForcePassword(oldPwdHint = '') {
  forceOldPwd.value = oldPwdHint || ''
  forceNewPwd.value = ''
  forceConfirmPwd.value = ''
  forcePwdError.value = ''
  forcePwdVisible.value = true
}

async function cancelForcePassword() {
  forcePwdVisible.value = false
  forcePwdError.value = ''
  try {
    await logout()
  } catch {
    clearAuth()
  }
  clearModels()
}

async function submitForcePassword() {
  const oldPwd = forceOldPwd.value
  const newPwd = forceNewPwd.value
  const confirmPwd = forceConfirmPwd.value
  if (!oldPwd || !newPwd || !confirmPwd) {
    forcePwdError.value = '请填写原密码、新密码和确认密码'
    return
  }
  if (newPwd !== confirmPwd) {
    forcePwdError.value = '两次输入的新密码不一致'
    return
  }
  const policyErr = validatePassword(newPwd)
  if (policyErr) {
    forcePwdError.value = `${PASSWORD_RULE_HINT}（${policyErr}）`
    return
  }
  if (oldPwd === newPwd) {
    forcePwdError.value = '新密码不能与原密码相同'
    return
  }
  forcePwdSaving.value = true
  forcePwdError.value = ''
  try {
    const data = await changeProfile({
      oldPassword: oldPwd,
      newPassword: newPwd
    })
    authUsername.value = data?.username || authUsername.value
    authIsManager.value = !!(data?.isManager ?? authIsManager.value)
    syncModelsFromAuth()
    forcePwdVisible.value = false
    ElMessage.success('密码已更新')
    lastReadyKey = ''
    emitReady()
  } catch (e) {
    forcePwdError.value = formatApiError(e, '修改密码失败')
  } finally {
    forcePwdSaving.value = false
  }
}

async function submitRegister() {
  const name = regName.value.trim()
  const pwd = regPassword.value
  const confirm = regConfirm.value
  if (!name || !pwd || !confirm) {
    regError.value = '请填写完整注册信息'
    return
  }
  if (pwd !== confirm) {
    regError.value = '两次密码不一致'
    return
  }
  const policyErr = validatePassword(pwd)
  if (policyErr) {
    regError.value = `${PASSWORD_RULE_HINT}（${policyErr}）`
    return
  }
  regLoading.value = true
  regError.value = ''
  try {
    const data = await register(name, pwd)
    restoreSeq += 1
    authUsername.value = data.username || name
    authIsManager.value = !!data.isManager
    syncModelsFromAuth()
    registerVisible.value = false
    resetRegisterForm()
    usernamesLoaded = false
    emitReady()
  } catch (e) {
    regError.value = formatAuthError(e, '注册')
  } finally {
    regLoading.value = false
  }
}

async function submitProfile() {
  const name = profileName.value.trim()
  const oldPwd = profileOldPwd.value
  const newPwd = profileNewPwd.value
  const confirmPwd = profileConfirmPwd.value
  const nameChanged = name !== String(authUsername.value || '').trim()
  const wantPwd = !!(oldPwd || newPwd || confirmPwd)

  if (!name) {
    ElMessage.warning('请填写姓名')
    return
  }
  if (!nameChanged && !wantPwd) {
    ElMessage.warning('请修改姓名或密码后再保存')
    return
  }
  if (wantPwd) {
    if (!oldPwd || !newPwd || !confirmPwd) {
      ElMessage.warning('改密码时请填写原密码、新密码和确认密码')
      return
    }
    if (newPwd !== confirmPwd) {
      ElMessage.warning('两次输入的新密码不一致')
      return
    }
    const policyErr = validatePassword(newPwd)
    if (policyErr) {
      ElMessage.warning(`${PASSWORD_RULE_HINT}（${policyErr}）`)
      return
    }
  }

  profileSaving.value = true
  try {
    const data = await changeProfile({
      username: nameChanged ? name : undefined,
      oldPassword: wantPwd ? oldPwd : undefined,
      newPassword: wantPwd ? newPwd : undefined
    })
    profileVisible.value = false
    authUsername.value = data?.username || name
    authIsManager.value = !!(data?.isManager ?? authIsManager.value)
    syncModelsFromAuth()
    ElMessage.success(
      data?.passwordChanged
        ? data?.renamed
          ? '姓名与密码已更新'
          : '密码已更新'
        : data?.renamed
          ? '姓名已更新，当前登录仍然有效'
          : '资料已更新'
    )
    lastReadyKey = ''
    emitReady()
    resetProfileForm()
  } catch (e) {
    ElMessage.error(formatApiError(e, '修改失败'))
  } finally {
    profileSaving.value = false
  }
}

async function handleLogout() {
  await logout()
  clearModels()
  loginName.value = ''
  loginPassword.value = ''
  loginError.value = ''
  loginUserFilter.value = ''
  profileVisible.value = false
  // 阻止迟到的 /me 恢复会话
  restoreSeq += 1
  sessionRestoring.value = false
  emit('logout')
}

function onUserCommand(command) {
  if (command === 'profile') {
    openProfile()
  } else if (command === 'pageAdmin') {
    if (!authIsManager.value) return
    emit('page-admin')
  } else if (command === 'permission') {
    window.location.href = '/userManage/'
  } else if (command === 'audit') {
    emit('audit')
  } else if (command === 'logout') {
    handleLogout()
  }
}

function stripFeishuQueryParams() {
  if (typeof window === 'undefined') return
  try {
    const url = new URL(window.location.href)
    if (!url.searchParams.has('feishu_ticket') && !url.searchParams.has('feishu_error')) {
      return
    }
    url.searchParams.delete('feishu_ticket')
    url.searchParams.delete('feishu_error')
    const next = url.pathname + (url.searchParams.toString() ? `?${url.searchParams}` : '') + url.hash
    window.history.replaceState({}, '', next)
  } catch {
    /* ignore */
  }
}

async function loadFeishuLoginStatus() {
  try {
    const st = await fetchFeishuLoginStatus()
    feishuLoginAvailable.value = !!st?.enabled
    feishuLoginConfigured.value = !!st?.configured
  } catch {
    feishuLoginAvailable.value = false
    feishuLoginConfigured.value = false
  }
}

function startFeishuLogin() {
  loginError.value = ''
  if (!feishuLoginConfigured.value) {
    loginError.value = '飞书登录未配置 App ID/Secret，请在 local-app-secrets 填写 FEISHU_OAUTH_APP_ID/SECRET（或 FEISHU_DM_*），并在飞书后台配置回调地址'
    return
  }
  feishuLoginLoading.value = true
  window.location.href = feishuAuthorizeUrl()
}

/** 处理飞书回调带回的 ticket / error */
async function consumeFeishuCallbackIfAny() {
  if (typeof window === 'undefined') return false
  let ticket = ''
  let errMsg = ''
  try {
    const url = new URL(window.location.href)
    ticket = String(url.searchParams.get('feishu_ticket') || '').trim()
    errMsg = String(url.searchParams.get('feishu_error') || '').trim()
  } catch {
    return false
  }
  if (errMsg) {
    try {
      loginError.value = decodeURIComponent(errMsg.replace(/\+/g, ' '))
    } catch {
      loginError.value = errMsg
    }
    stripFeishuQueryParams()
    return false
  }
  if (!ticket) return false

  feishuLoginLoading.value = true
  try {
    const data = await consumeFeishuTicket(ticket)
    stripFeishuQueryParams()
    acceptRestoredUser(data)
    ElMessage.success('飞书登录成功')
    return true
  } catch (e) {
    stripFeishuQueryParams()
    loginError.value = formatAuthError(e, '飞书登录')
    return false
  } finally {
    feishuLoginLoading.value = false
  }
}

async function tryRestoreSession() {
  const seq = ++restoreSeq
  sessionRestoring.value = true
  try {
    const feishuOk = await consumeFeishuCallbackIfAny()
    if (seq !== restoreSeq) return false
    if (feishuOk) return true

    // embed：先等父页下发并完成 /me 校验
    if (embedInParent) {
      const handed = await waitForParentAuth(2000)
      if (seq !== restoreSeq) return false
      if (handed && authenticated.value) return true
    }

    const data = await fetchCurrentUser()
    if (seq !== restoreSeq) return false
    acceptRestoredUser(data)
    return true
  } catch (e) {
    if (seq !== restoreSeq) return false
    const status = e?.response?.status
    const code = Number(e?.code ?? e?.response?.data?.code)
    const msg = String(e?.message || e?.serverMessage || '')
    const authFail =
      status === 401 ||
      code === 401 ||
      /请先登录|登录已失|登录已过|未登录/.test(msg)
    // 仅明确鉴权失败时清 token；网络异常保留本地会话，便于后端恢复后刷新
    if (authFail) {
      clearAuth()
      if (embedInParent) notifyParentAuthExpired()
    }
    clearModels()
    return false
  } finally {
    if (seq === restoreSeq) {
      sessionRestoring.value = false
      if (!authenticated.value) {
        loadUsernames(true)
      }
    }
  }
}

function stopAlignLoop() {
  if (alignTimer != null) {
    clearInterval(alignTimer)
    alignTimer = null
  }
}

function startAlignLoop() {
  stopAlignLoop()
  alignSession('interval').catch(() => {})
  alignTimer = setInterval(() => {
    if (!authenticated.value) return
    alignSession('interval').catch(() => {})
  }, AUTH_ALIGN_INTERVAL_MS)
}

function onAuthAligned(ev) {
  if (!authenticated.value) return
  const data = ev?.detail || {}
  if (data.username) authUsername.value = data.username
  if (typeof data.isManager === 'boolean') authIsManager.value = !!data.isManager
  if (authenticated.value) syncModelsFromAuth()
}

watch(authenticated, (ok) => {
  if (!ok) {
    stopAlignLoop()
    loadUsernames(true)
    return
  }
  startAlignLoop()
})

// 登录遮罩真正展示时再拉一次（避免恢复会话期间的失败把列表卡在空状态）
watch(sessionRestoring, (restoring) => {
  if (!restoring && !authenticated.value) {
    loadUsernames(true)
  }
})

function onAuthExpiredFromApi() {
  clearModels()
  sessionRestoring.value = false
  settleParentAuthWaiters(false)
  loadUsernames(true)
  if (embedInParent) notifyParentAuthExpired()
}

onMounted(() => {
  if (embedInParent) {
    parentAuthListening = true
    window.addEventListener('message', onParentAuthMessage)
    requestParentAuth()
  }
  if (typeof window !== 'undefined') {
    window.addEventListener(FV_AUTH_EXPIRED_EVENT, onAuthExpiredFromApi)
    window.addEventListener(FV_AUTH_ALIGNED_EVENT, onAuthAligned)
  }
  loadFeishuLoginStatus()
  // 有本地会话时先转圈校验 /me，成功则进页；失败再弹登录并拉用户列表
  tryRestoreSession()
})

onUnmounted(() => {
  if (parentAuthListening && typeof window !== 'undefined') {
    window.removeEventListener('message', onParentAuthMessage)
    parentAuthListening = false
  }
  if (typeof window !== 'undefined') {
    window.removeEventListener(FV_AUTH_EXPIRED_EVENT, onAuthExpiredFromApi)
    window.removeEventListener(FV_AUTH_ALIGNED_EVENT, onAuthAligned)
  }
  stopAlignLoop()
  settleParentAuthWaiters(false)
})

defineExpose({ tryRestoreSession, handleLogout })
</script>

<style scoped>
.fv-auth-shell-page {
  width: 100%;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: linear-gradient(160deg, #eef4ff 0%, #f7fbff 45%, #f5f7fa 100%);
}

.fv-auth-shell {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.fv-auth-shell.is-locked .fv-auth-shell-body {
  filter: blur(3px);
  opacity: 0.6;
  user-select: none;
  pointer-events: none;
}

.fv-auth-shell-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  width: 100%;
}

.page-header {
  margin-bottom: 0;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 16px;
  background: #fff;
  border-bottom: 1px solid #ebeef5;
  box-shadow: 0 1px 0 rgba(31, 45, 61, 0.04);
}

.header-leading {
  flex: 0 0 auto;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  margin-left: 10px;
  padding-left: 10px;
  border-left: 1px solid #d0d5dd;
}

.title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: #1f2d3d;
  letter-spacing: -0.01em;
  padding-left: 10px;
  border-left: 3px solid #0d9488;
  flex: 0 0 auto;
  white-space: nowrap;
}

.header-extra {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  align-items: center;
  justify-content: flex-start;
  padding: 0 8px 0 4px;
  overflow-x: auto;
  overflow-y: hidden;
}

.header-user {
  flex-shrink: 0;
  margin-left: auto;
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 8px 4px 4px;
  border-radius: 999px;
  cursor: pointer;
  color: #64748b;
  font-size: 13px;
  border: 1px solid transparent;
  transition: background 0.15s, border-color 0.15s;
}

.user-trigger:hover {
  background: #f8fafc;
  border-color: #e8ecf1;
}

.user-avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  background: linear-gradient(135deg, #0d9488, #14b8a6);
  color: #fff;
  font-size: 12px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.user-name {
  max-width: 100px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: 500;
  color: #475569;
}

.user-caret {
  font-size: 10px;
  color: #cbd5e1;
}

.auth-mask {
  position: fixed;
  inset: 0;
  z-index: 2000;
  display: flex;
  align-items: center;
  justify-content: center;
  background: rgba(15, 23, 42, 0.25);
  backdrop-filter: blur(4px);
  padding: 16px;
}

.auth-restoring {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 24px;
  background: #fff;
  border-radius: 12px;
  color: #64748b;
  font-size: 14px;
  box-shadow: 0 8px 32px rgba(15, 23, 42, 0.1);
}

.auth-panel,
.reg-panel {
  display: flex;
  align-items: stretch;
  background: #fff;
  border-radius: 16px;
  overflow: hidden;
  box-shadow: 0 12px 40px rgba(15, 23, 42, 0.12);
  border: 1px solid #e8ecf1;
  max-width: calc(100vw - 32px);
}

.auth-panel-solo {
  width: 400px !important;
  max-width: calc(100vw - 32px);
  margin: 0 auto;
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

.auth-panel {
  width: 640px;
}

.auth-panel-main,
.reg-panel-main {
  flex: 1 1 280px;
  min-width: 0;
  padding: 32px 28px 24px;
}

.auth-panel-side,
.reg-panel-side {
  flex: 0 0 240px;
  width: 240px;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 20px 16px;
  background: #f8fafc;
  border-left: 1px solid #e8ecf1;
}

.side-title {
  font-size: 13px;
  font-weight: 600;
  color: #334155;
}

.side-filter {
  flex-shrink: 0;
}

.side-list {
  flex: 1 1 auto;
  min-height: 180px;
  max-height: 280px;
  overflow-y: auto;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-right: 2px;
}

.side-item {
  appearance: none;
  border: 1px solid transparent;
  background: #fff;
  color: #334155;
  text-align: left;
  padding: 7px 10px;
  border-radius: 8px;
  font-size: 13px;
  cursor: pointer;
  transition: background 0.12s, border-color 0.12s, color 0.12s;
}

.side-item:hover {
  background: #ecfdf5;
  border-color: #99f6e4;
  color: #0f766e;
}

.side-item.active {
  background: #ccfbf1;
  border-color: #5eead4;
  color: #0f766e;
  font-weight: 600;
}

.side-empty {
  padding: 24px 8px;
  text-align: center;
  font-size: 12px;
  color: #94a3b8;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 10px;
}

.side-retry {
  border: 1px solid #cbd5e1;
  background: #fff;
  color: #334155;
  border-radius: 6px;
  padding: 4px 10px;
  font-size: 12px;
  cursor: pointer;
}

.side-retry:hover {
  border-color: #94a3b8;
  color: #0f172a;
}

.side-hint {
  font-size: 11px;
  color: #94a3b8;
  line-height: 1.4;
}

.auth-link-btn {
  width: 100%;
  margin-top: 6px;
  font-size: 13px;
}

.register-tip {
  margin: 0 0 14px;
  font-size: 13px;
  color: #94a3b8;
}

.auth-title {
  font-size: 18px;
  font-weight: 600;
  color: #1e293b;
  margin-bottom: 6px;
  letter-spacing: -0.02em;
}

.auth-desc {
  font-size: 13px;
  color: #94a3b8;
  margin-bottom: 20px;
}

.auth-pwd {
  margin-top: 10px;
}

.auth-panel-main :deep(.el-input__wrapper),
.reg-panel-main :deep(.el-input__wrapper) {
  border-radius: 10px;
  box-shadow: 0 0 0 1px #e8ecf1 inset;
}

.auth-error {
  margin-top: 10px;
  font-size: 13px;
  color: #ef4444;
}

.auth-btn {
  width: 100%;
  margin-top: 16px;
  height: 40px;
  border-radius: 10px;
  font-weight: 600;
  font-size: 14px;
}

.auth-divider {
  display: flex;
  align-items: center;
  gap: 12px;
  margin: 14px 0 0;
  color: #94a3b8;
  font-size: 12px;
}

.auth-divider::before,
.auth-divider::after {
  content: '';
  flex: 1;
  height: 1px;
  background: #e8ecf1;
}

.auth-feishu-btn {
  margin-top: 12px;
  color: #3370ff;
  background: #fff;
  border: 1px solid #c9d4f5;
}

.auth-feishu-btn:hover {
  color: #245bdb;
  border-color: #3370ff;
  background: #f5f8ff;
}

@media (max-width: 640px) {
  .auth-panel,
  .reg-panel {
    flex-direction: column;
    width: 100%;
  }

  .auth-panel-side,
  .reg-panel-side {
    flex: none;
    width: 100%;
    border-left: none;
    border-top: 1px solid #e8ecf1;
  }

  .side-list {
    max-height: 160px;
    min-height: 120px;
  }
}
</style>

<style>
.fv-register-dialog .el-dialog__body {
  padding-top: 10px;
  padding-bottom: 8px;
}
</style>
