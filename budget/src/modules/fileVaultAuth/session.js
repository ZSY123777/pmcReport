/**
 * 文件库登录态：优先 HttpOnly Cookie；Cookie 未留住时用 localStorage + 专用请求头兜底。
 * 单点登录：同域各业务页共用同一 token；默认有效期 30 天。
 */
/** 专用鉴权头，不用通用 Authorization: Bearer */
export const FV_AUTH_HEADER = 'X-Budget-Fv-Auth'

/** 与后端 file-vault.auth.token-ttl-days 对齐（天）。成功对齐会刷新 savedAt，等于顺延 */
export const AUTH_TOKEN_TTL_DAYS = 30

/** 登录态与权限、用户资料对齐间隔 */
export const AUTH_ALIGN_INTERVAL_MS = 30 * 60 * 1000

/** 对齐发现差异并换发 token 后通知各页刷新权限 */
export const FV_AUTH_ALIGNED_EVENT = 'budget-fv-auth-aligned'

/** 与后端 FileVaultAuthCookies.ALIGN_HEADER 一致 */
export const FV_ALIGN_HEADER = 'X-Budget-Fv-Align'

let alignPromise = null
let authEpoch = 0

/** 注销或被踢下线时递增，丢弃还在飞的对齐结果，避免把登录态写回去 */
export function bumpAuthEpoch() {
  authEpoch += 1
  return authEpoch
}

export function currentAuthEpoch() {
  return authEpoch
}

/** 已有对齐在飞时复用同一次请求，避免并发把 token 换乱 */
export function trackAlign(factory) {
  if (alignPromise) return alignPromise
  alignPromise = Promise.resolve()
    .then(factory)
    .finally(() => {
      alignPromise = null
    })
  return alignPromise
}

export function alignInFlight() {
  return !!alignPromise
}

const TOKEN_KEY = 'budget-fv-auth-token'
const USERNAME_KEY = 'budget-fv-auth-username'
const MANAGER_KEY = 'budget-fv-auth-is-manager'
const SESSION_KEY = 'budget-fv-auth-session'
const SAVED_AT_KEY = 'budget-fv-auth-saved-at'
const ROLE_LABEL_KEY = 'budget-fv-auth-role-label'
const AVATAR_KEY = 'budget-fv-auth-avatar'
const LOGIN_METHOD_KEY = 'budget-fv-auth-login-method'

/** 旧版 storage 键（不含当前键） */
const LEGACY_STORAGE_KEYS = [
  'file-vault-auth-token',
  'file-vault-auth-username',
  'file-vault-auth-is-manager',
  'file-vault-auth-session',
  'file-vault-auth-saved-at'
]

/** axios / fetch 需带此配置，浏览器才会自动附带 Cookie */
export const AUTH_WITH_CREDENTIALS = { withCredentials: true }

function storage() {
  try {
    return localStorage
  } catch {
    return null
  }
}

function clearLegacyStorage() {
  try {
    LEGACY_STORAGE_KEYS.forEach((key) => {
      localStorage.removeItem(key)
      sessionStorage.removeItem(key)
    })
  } catch {
    /* ignore */
  }
}

function isLocalExpired() {
  const store = storage()
  if (!store) return true
  const raw = store.getItem(SAVED_AT_KEY)
  if (!raw) return false
  const savedAt = Number(raw)
  if (!Number.isFinite(savedAt) || savedAt <= 0) return false
  const ttlMs = AUTH_TOKEN_TTL_DAYS * 24 * 60 * 60 * 1000
  return Date.now() - savedAt > ttlMs
}

function ensureNotExpired() {
  if (!isLocalExpired()) return true
  clearAuth()
  return false
}

export function getToken() {
  if (!ensureNotExpired()) return ''
  try {
    return storage()?.getItem(TOKEN_KEY) || ''
  } catch {
    return ''
  }
}

export function getUsername() {
  if (!ensureNotExpired()) return ''
  try {
    return storage()?.getItem(USERNAME_KEY) || ''
  } catch {
    return ''
  }
}

export function isManager() {
  if (!ensureNotExpired()) return false
  try {
    return storage()?.getItem(MANAGER_KEY) === '1'
  } catch {
    return false
  }
}

export function saveAuth({ username, isManager: mgr, token, roleLabel, avatarUrl, loginMethod } = {}) {
  clearLegacyStorage()
  try {
    // 清掉 sessionStorage 旧副本，统一落到 localStorage（跨页签 SSO）
    ;[TOKEN_KEY, USERNAME_KEY, MANAGER_KEY, SESSION_KEY, ROLE_LABEL_KEY, AVATAR_KEY, LOGIN_METHOD_KEY].forEach((key) => {
      sessionStorage.removeItem(key)
    })

    const store = storage()
    if (!store) return
    if (username) store.setItem(USERNAME_KEY, username)
    store.setItem(MANAGER_KEY, mgr ? '1' : '0')
    store.setItem(SESSION_KEY, '1')
    store.setItem(SAVED_AT_KEY, String(Date.now()))
    if (token) store.setItem(TOKEN_KEY, token)
    const role = roleLabel || (mgr ? '超级管理员' : '普通用户')
    store.setItem(ROLE_LABEL_KEY, role)
    if (avatarUrl) store.setItem(AVATAR_KEY, String(avatarUrl))
    else store.removeItem(AVATAR_KEY)
    if (loginMethod) store.setItem(LOGIN_METHOD_KEY, String(loginMethod))
    else store.removeItem(LOGIN_METHOD_KEY)
  } catch {
    /* ignore */
  }
}

export function getRoleLabel() {
  if (!ensureNotExpired()) return ''
  try {
    return storage()?.getItem(ROLE_LABEL_KEY) || (isManager() ? '超级管理员' : '普通用户')
  } catch {
    return ''
  }
}

export function getAvatarUrl() {
  if (!ensureNotExpired()) return ''
  try {
    return storage()?.getItem(AVATAR_KEY) || ''
  } catch {
    return ''
  }
}

export function getLoginMethod() {
  if (!ensureNotExpired()) return ''
  try {
    return storage()?.getItem(LOGIN_METHOD_KEY) || ''
  } catch {
    return ''
  }
}

export function clearAuth() {
  bumpAuthEpoch()
  clearLegacyStorage()
  try {
    ;[TOKEN_KEY, USERNAME_KEY, MANAGER_KEY, SESSION_KEY, SAVED_AT_KEY, ROLE_LABEL_KEY, AVATAR_KEY, LOGIN_METHOD_KEY].forEach((key) => {
      localStorage.removeItem(key)
      sessionStorage.removeItem(key)
    })
  } catch {
    /* ignore */
  }
}

/** 接口 401 时：清本地态并通知 Shell 弹出登录（避免顶栏仍显示用户名） */
export const FV_AUTH_EXPIRED_EVENT = 'budget-fv-auth-expired'

export function notifyAuthExpired() {
  clearAuth()
  try {
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent(FV_AUTH_EXPIRED_EVENT))
    }
  } catch {
    /* ignore */
  }
}

export function isLoggedIn() {
  if (!ensureNotExpired()) return false
  try {
    return storage()?.getItem(SESSION_KEY) === '1'
  } catch {
    return false
  }
}

/** Cookie 优先；无 Cookie 时用专用头 X-Budget-Fv-Auth（不用 Authorization） */
export function authHeaders() {
  const token = getToken()
  if (token) {
    return { [FV_AUTH_HEADER]: token }
  }
  return {}
}

/**
 * 响应头要求对齐时，无感拉一次对齐接口。
 * 各业务 axios 在 request 拦截之外再挂上这个。
 */
export function watchAuthAlign(client) {
  if (!client || client.__fvAlignWatched) return client
  client.__fvAlignWatched = true
  client.interceptors.response.use(
    (response) => {
      const headers = response?.headers || {}
      const flag = headers[FV_ALIGN_HEADER] || headers[FV_ALIGN_HEADER.toLowerCase()]
      if ((flag === '1' || flag === 1) && !alignPromise) {
        import('./api')
          .then((mod) => mod.alignSession('permission'))
          .catch(() => {})
      }
      return response
    },
    (error) => Promise.reject(error)
  )
  return client
}

/** 挂到 axios 请求：withCredentials + 专用鉴权头 */
export function attachAuthRequest(config) {
  config.withCredentials = true
  const extra = authHeaders()
  const headerName = FV_AUTH_HEADER
  if (extra[headerName]) {
    config.headers = config.headers || {}
    if (!config.headers[headerName]) {
      config.headers[headerName] = extra[headerName]
    }
  }
  return config
}

/** 供管理中心等页面读取文件库登录展示信息 */
export function peekFileVaultSession() {
  return {
    username: getUsername(),
    isManager: isManager(),
    loggedIn: isLoggedIn()
  }
}

clearLegacyStorage()

/** 将旧 sessionStorage 登录态迁移到 localStorage（一次性） */
;(function migrateSessionToLocal() {
  try {
    const ssToken = sessionStorage.getItem(TOKEN_KEY)
    const ssUser = sessionStorage.getItem(USERNAME_KEY)
    const ssMgr = sessionStorage.getItem(MANAGER_KEY)
    const ssSession = sessionStorage.getItem(SESSION_KEY)
    if (ssSession === '1' || ssToken || ssUser) {
      if (!localStorage.getItem(SESSION_KEY)) {
        if (ssUser) localStorage.setItem(USERNAME_KEY, ssUser)
        localStorage.setItem(MANAGER_KEY, ssMgr === '1' ? '1' : '0')
        localStorage.setItem(SESSION_KEY, '1')
        localStorage.setItem(SAVED_AT_KEY, String(Date.now()))
        if (ssToken) localStorage.setItem(TOKEN_KEY, ssToken)
      }
      sessionStorage.removeItem(TOKEN_KEY)
      sessionStorage.removeItem(USERNAME_KEY)
      sessionStorage.removeItem(MANAGER_KEY)
      sessionStorage.removeItem(SESSION_KEY)
    }
  } catch {
    /* ignore */
  }
})()
