/**
 * 文件库登录态：优先 HttpOnly Cookie；Cookie 未留住时用 localStorage + 专用请求头兜底。
 * 单点登录：同域各业务页 / 标签页共用同一 token；默认有效期 30 天。
 * 飞书授权一次后，靠本会话缓存跨刷新/新开标签复用，不必反复跳飞书。
 */
/** 专用鉴权头，不用通用 Authorization: Bearer */
export const FV_AUTH_HEADER = 'X-Budget-Fv-Auth'

/** 与后端 file-vault.auth.token-ttl-days 对齐（天）。成功对齐会刷新 savedAt，等于顺延 */
export const AUTH_TOKEN_TTL_DAYS = 30

/** 登录态与权限、用户资料对齐间隔 */
export const AUTH_ALIGN_INTERVAL_MS = 30 * 60 * 1000

/** 对齐发现差异并换发 token 后通知各页刷新权限 */
export const FV_AUTH_ALIGNED_EVENT = 'budget-fv-auth-aligned'

/** 跨标签：其它页签登录/退出时同步 */
export const FV_AUTH_SYNC_EVENT = 'budget-fv-auth-sync'

/** 与后端 FileVaultAuthCookies.ALIGN_HEADER 一致 */
export const FV_ALIGN_HEADER = 'X-Budget-Fv-Align'

let alignPromise = null
let authEpoch = 0
let authBroadcast = null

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
const PAGE_KEYS_KEY = 'budget-fv-auth-page-keys'
const ROLE_IDS_KEY = 'budget-fv-auth-role-ids'
const ACCESS_MODE_KEY = 'budget-fv-auth-access-mode'
/** 跨标签 storage 哨兵（值本身无意义，靠事件通知） */
const SYNC_PING_KEY = 'budget-fv-auth-sync-ping'

/** 旧版 storage 键（不含当前键） */
const LEGACY_STORAGE_KEYS = [
  'file-vault-auth-token',
  'file-vault-auth-username',
  'file-vault-auth-is-manager',
  'file-vault-auth-session',
  'file-vault-auth-saved-at'
]

const ALL_AUTH_KEYS = [
  TOKEN_KEY,
  USERNAME_KEY,
  MANAGER_KEY,
  SESSION_KEY,
  SAVED_AT_KEY,
  ROLE_LABEL_KEY,
  AVATAR_KEY,
  LOGIN_METHOD_KEY,
  PAGE_KEYS_KEY,
  ROLE_IDS_KEY,
  ACCESS_MODE_KEY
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
  clearAuth({ broadcast: false })
  return false
}

function parseJsonArray(raw) {
  if (!raw) return []
  try {
    const v = JSON.parse(raw)
    return Array.isArray(v) ? v.map((x) => String(x)) : []
  } catch {
    return []
  }
}

function getBroadcast() {
  if (typeof window === 'undefined' || typeof BroadcastChannel === 'undefined') {
    return null
  }
  if (!authBroadcast) {
    try {
      authBroadcast = new BroadcastChannel('budget-fv-auth')
    } catch {
      authBroadcast = null
    }
  }
  return authBroadcast
}

function broadcastAuthChange(type) {
  const payload = { type: type || 'change', at: Date.now() }
  try {
    getBroadcast()?.postMessage(payload)
  } catch {
    /* ignore */
  }
  try {
    const store = storage()
    if (store) {
      store.setItem(SYNC_PING_KEY, String(payload.at))
    }
  } catch {
    /* ignore */
  }
  try {
    if (typeof window !== 'undefined') {
      window.dispatchEvent(new CustomEvent(FV_AUTH_SYNC_EVENT, { detail: payload }))
    }
  } catch {
    /* ignore */
  }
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

/**
 * 写入/合并本地会话。未传入的字段保持原值（避免 /me 无 token 时把飞书登录态冲掉）。
 * 显式传空字符串可清除 avatarUrl / loginMethod。
 */
export function saveAuth( partial = {}, { broadcast = true } = {}) {
  clearLegacyStorage()
  try {
    ALL_AUTH_KEYS.forEach((key) => {
      sessionStorage.removeItem(key)
    })

    const store = storage()
    if (!store) return

    const {
      username,
      isManager: mgr,
      token,
      roleLabel,
      avatarUrl,
      loginMethod,
      pageKeys,
      roleIds,
      accessMode
    } = partial || {}

    if (username) store.setItem(USERNAME_KEY, username)
    if (typeof mgr === 'boolean') {
      store.setItem(MANAGER_KEY, mgr ? '1' : '0')
    } else if (mgr != null) {
      store.setItem(MANAGER_KEY, mgr ? '1' : '0')
    }
    store.setItem(SESSION_KEY, '1')
    store.setItem(SAVED_AT_KEY, String(Date.now()))
    if (token) store.setItem(TOKEN_KEY, String(token))

    if (roleLabel) {
      store.setItem(ROLE_LABEL_KEY, String(roleLabel))
    } else if (!store.getItem(ROLE_LABEL_KEY)) {
      const asMgr = store.getItem(MANAGER_KEY) === '1'
      store.setItem(ROLE_LABEL_KEY, asMgr ? '超级管理员' : '普通用户')
    }

    if (avatarUrl !== undefined) {
      if (avatarUrl) store.setItem(AVATAR_KEY, String(avatarUrl))
      else store.removeItem(AVATAR_KEY)
    }
    if (loginMethod !== undefined) {
      if (loginMethod) store.setItem(LOGIN_METHOD_KEY, String(loginMethod))
      else store.removeItem(LOGIN_METHOD_KEY)
    }
    if (pageKeys !== undefined) {
      store.setItem(PAGE_KEYS_KEY, JSON.stringify(Array.isArray(pageKeys) ? pageKeys : []))
    }
    if (roleIds !== undefined) {
      store.setItem(ROLE_IDS_KEY, JSON.stringify(Array.isArray(roleIds) ? roleIds : []))
    }
    if (accessMode !== undefined) {
      if (accessMode) store.setItem(ACCESS_MODE_KEY, String(accessMode))
      else store.removeItem(ACCESS_MODE_KEY)
    }

    if (broadcast) broadcastAuthChange('save')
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

export function getPageKeys() {
  if (!ensureNotExpired()) return []
  try {
    return parseJsonArray(storage()?.getItem(PAGE_KEYS_KEY))
  } catch {
    return []
  }
}

export function getRoleIds() {
  if (!ensureNotExpired()) return []
  try {
    return parseJsonArray(storage()?.getItem(ROLE_IDS_KEY))
  } catch {
    return []
  }
}

export function getAccessMode() {
  if (!ensureNotExpired()) return ''
  try {
    return storage()?.getItem(ACCESS_MODE_KEY) || ''
  } catch {
    return ''
  }
}

/** 刷新/新标签乐观恢复用：本地快照（不发起网络） */
export function readLocalAuthSnapshot() {
  if (!isLoggedIn()) return null
  const username = getUsername()
  if (!username && !getToken()) return null
  return {
    username,
    isManager: isManager(),
    roleLabel: getRoleLabel(),
    avatarUrl: getAvatarUrl(),
    loginMethod: getLoginMethod(),
    pageKeys: getPageKeys(),
    roleIds: getRoleIds(),
    accessMode: getAccessMode(),
    token: getToken()
  }
}

export function clearAuth({ broadcast = true } = {}) {
  bumpAuthEpoch()
  clearLegacyStorage()
  try {
    ALL_AUTH_KEYS.forEach((key) => {
      localStorage.removeItem(key)
      sessionStorage.removeItem(key)
    })
  } catch {
    /* ignore */
  }
  if (broadcast) broadcastAuthChange('clear')
}

/** 接口 401 时：清本地态并通知 Shell 弹出登录（避免顶栏仍显示用户名） */
export const FV_AUTH_EXPIRED_EVENT = 'budget-fv-auth-expired'

export function notifyAuthExpired() {
  clearAuth({ broadcast: true })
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

/**
 * 业务 API 401：通知 Shell 退出，而不是只清 storage 却顶栏仍显示已登录。
 * 可挂到任意 axios instance。
 */
/** 这次 401 是否还代表当前登录已死。换 token、对齐进行中都不算，避免误跳飞书。 */
export function isCurrentSessionRejected(error) {
  const status = error?.response?.status
  const code = Number(error?.code ?? error?.response?.data?.code)
  if (status !== 401 && code !== 401) return false
  if (alignInFlight()) return false
  const headers = error?.config?.headers || error?.response?.config?.headers || {}
  const sent = String(headers[FV_AUTH_HEADER] || headers[FV_AUTH_HEADER.toLowerCase()] || '').trim()
  const current = getToken()
  if (sent && current && sent !== current) return false
  return true
}

export function watchAuthExpired(client) {
  if (!client || client.__fvExpiredWatched) return client
  client.__fvExpiredWatched = true
  client.interceptors.response.use(
    (response) => response,
    (error) => {
      // 首页项目清单等探测请求带 skipAuthExpire，401 不能把刚登录的会话清掉；
      // 其余 401 还需确认是「当前会话失效」（排除校准期间换了新 token 的场景）
      if (error?.response?.status === 401 && !error?.config?.skipAuthExpire) {
        if (!isCurrentSessionRejected(error)) {
          return Promise.reject(error)
        }
        notifyAuthExpired()
        const msg = error?.response?.data?.message || error?.response?.data?.msg
        if (msg) error.message = msg
        else if (!error.message || /status code 401/i.test(error.message)) {
          error.message = '登录已失效，请重新登录'
        }
      }
      return Promise.reject(error)
    }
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
    loggedIn: isLoggedIn(),
    loginMethod: getLoginMethod()
  }
}

/**
 * 监听其它标签页的登录/退出（BroadcastChannel + storage）。
 * 返回取消订阅函数。
 */
export function subscribeAuthSync(handler) {
  if (typeof handler !== 'function' || typeof window === 'undefined') {
    return () => {}
  }
  const onMsg = (ev) => {
    try {
      handler(ev?.data || { type: 'change' })
    } catch {
      /* ignore */
    }
  }
  const onStorage = (ev) => {
    if (!ev) return
    if (ev.key === SYNC_PING_KEY || (ev.key && String(ev.key).startsWith('budget-fv-auth-'))) {
      handler({ type: 'storage', key: ev.key })
    }
  }
  const onCustom = (ev) => {
    try {
      handler(ev?.detail || { type: 'change' })
    } catch {
      /* ignore */
    }
  }
  const ch = getBroadcast()
  if (ch) ch.addEventListener('message', onMsg)
  window.addEventListener('storage', onStorage)
  window.addEventListener(FV_AUTH_SYNC_EVENT, onCustom)
  return () => {
    if (ch) ch.removeEventListener('message', onMsg)
    window.removeEventListener('storage', onStorage)
    window.removeEventListener(FV_AUTH_SYNC_EVENT, onCustom)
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
