/**
 * 文件库登录态（新方式）：token 仅存 HttpOnly Cookie，JS 不可读；sessionStorage 仅放展示字段。
 * 登录/注册成功后服务端写 Cookie 并清 localStorage 旧 token，后续请求只带 Cookie（withCredentials）。
 * 后端仍兼容旧版 ?token= / Bearer，供旧书签、下载链接过渡；新前端不再主动使用。
 */
const LEGACY_TOKEN_KEY = 'file-vault-auth-token'
const USERNAME_KEY = 'file-vault-auth-username'
const MANAGER_KEY = 'file-vault-auth-is-manager'
const SESSION_KEY = 'file-vault-auth-session'

/** axios / fetch 需带此配置，浏览器才会自动附带 Cookie */
export const AUTH_WITH_CREDENTIALS = { withCredentials: true }

function clearLegacyStorage() {
  try {
    localStorage.removeItem(LEGACY_TOKEN_KEY)
    localStorage.removeItem(USERNAME_KEY)
    localStorage.removeItem(MANAGER_KEY)
    localStorage.removeItem('file-vault-auth-saved-at')
  } catch {
    /* ignore */
  }
}

export function getToken() {
  return ''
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

export function saveAuth({ username, isManager: mgr }) {
  clearLegacyStorage()
  try {
    if (username) sessionStorage.setItem(USERNAME_KEY, username)
    sessionStorage.setItem(MANAGER_KEY, mgr ? '1' : '0')
    sessionStorage.setItem(SESSION_KEY, '1')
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

/** Cookie 自动携带，无需 Authorization 头 */
export function authHeaders() {
  return {}
}

/** 供管理中心等页面读取文件库登录展示信息（不含 token） */
export function peekFileVaultSession() {
  return {
    username: getUsername(),
    isManager: isManager(),
    loggedIn: isLoggedIn()
  }
}

/** 进入页面时清掉旧版 localStorage token，避免与 Cookie 混用；仅 Cookie 未建立时需重新登录一次 */
clearLegacyStorage()
