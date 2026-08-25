/**
 * 文件库登录态：优先 HttpOnly Cookie；Cookie 未留住时用 sessionStorage + 专用请求头兜底。
 * 命名空间 budget-fv-* / budget_fv_auth_token，避免与同域其它页面 auth 冲突。
 */
/** 专用鉴权头，不用通用 Authorization: Bearer */
export const FV_AUTH_HEADER = 'X-Budget-Fv-Auth'

const TOKEN_KEY = 'budget-fv-auth-token'
const USERNAME_KEY = 'budget-fv-auth-username'
const MANAGER_KEY = 'budget-fv-auth-is-manager'
const SESSION_KEY = 'budget-fv-auth-session'

/** 旧版 storage / cookie 键，启动与登出时清理 */
const LEGACY_STORAGE_KEYS = [
  'file-vault-auth-token',
  'file-vault-auth-username',
  'file-vault-auth-is-manager',
  'file-vault-auth-session',
  'file-vault-auth-saved-at'
]

/** axios / fetch 需带此配置，浏览器才会自动附带 Cookie */
export const AUTH_WITH_CREDENTIALS = { withCredentials: true }

function clearLegacyStorage() {
  try {
    LEGACY_STORAGE_KEYS.forEach(key => {
      localStorage.removeItem(key)
      sessionStorage.removeItem(key)
    })
  } catch {
    /* ignore */
  }
}

export function getToken() {
  try {
    return sessionStorage.getItem(TOKEN_KEY) || ''
  } catch {
    return ''
  }
}

export function getUsername() {
  try {
    return sessionStorage.getItem(USERNAME_KEY) || ''
  } catch {
    return ''
  }
}

export function isManager() {
  try {
    return sessionStorage.getItem(MANAGER_KEY) === '1'
  } catch {
    return false
  }
}

export function saveAuth({ username, isManager: mgr, token }) {
  clearLegacyStorage()
  try {
    if (username) sessionStorage.setItem(USERNAME_KEY, username)
    sessionStorage.setItem(MANAGER_KEY, mgr ? '1' : '0')
    sessionStorage.setItem(SESSION_KEY, '1')
    if (token) sessionStorage.setItem(TOKEN_KEY, token)
  } catch {
    /* ignore */
  }
}

export function clearAuth() {
  clearLegacyStorage()
  try {
    sessionStorage.removeItem(USERNAME_KEY)
    sessionStorage.removeItem(MANAGER_KEY)
    sessionStorage.removeItem(SESSION_KEY)
    sessionStorage.removeItem(TOKEN_KEY)
  } catch {
    /* ignore */
  }
}

export function isLoggedIn() {
  try {
    return sessionStorage.getItem(SESSION_KEY) === '1'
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

/** 进入页面时清掉旧版 storage，避免与其它页面 auth 混用 */
clearLegacyStorage()
