/**
 * 文件库登录态：优先 HttpOnly Cookie；Cookie 未留住时用 localStorage + 专用请求头兜底。
 * 单点登录：同域各业务页共用同一 token；默认有效期 30 天。
 */
/** 专用鉴权头，不用通用 Authorization: Bearer */
export const FV_AUTH_HEADER = 'X-Budget-Fv-Auth'

/** 与后端 file-vault.auth.token-ttl-days 对齐（天） */
export const AUTH_TOKEN_TTL_DAYS = 30

const TOKEN_KEY = 'budget-fv-auth-token'
const USERNAME_KEY = 'budget-fv-auth-username'
const MANAGER_KEY = 'budget-fv-auth-is-manager'
const SESSION_KEY = 'budget-fv-auth-session'
const SAVED_AT_KEY = 'budget-fv-auth-saved-at'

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

export function saveAuth({ username, isManager: mgr, token }) {
  clearLegacyStorage()
  try {
    // 清掉 sessionStorage 旧副本，统一落到 localStorage（跨页签 SSO）
    sessionStorage.removeItem(TOKEN_KEY)
    sessionStorage.removeItem(USERNAME_KEY)
    sessionStorage.removeItem(MANAGER_KEY)
    sessionStorage.removeItem(SESSION_KEY)

    const store = storage()
    if (!store) return
    if (username) store.setItem(USERNAME_KEY, username)
    store.setItem(MANAGER_KEY, mgr ? '1' : '0')
    store.setItem(SESSION_KEY, '1')
    store.setItem(SAVED_AT_KEY, String(Date.now()))
    if (token) store.setItem(TOKEN_KEY, token)
  } catch {
    /* ignore */
  }
}

export function clearAuth() {
  clearLegacyStorage()
  try {
    ;[TOKEN_KEY, USERNAME_KEY, MANAGER_KEY, SESSION_KEY, SAVED_AT_KEY].forEach((key) => {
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
