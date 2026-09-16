import { getToken, getUsername, isLoggedIn, isManager, saveAuth } from './session'

export const OUT_TH_PARENT_SHELL_MSG = 'out-th-parent-shell'

/** 父页 → 子页：同步文件库登录态（管理中心 iframe embed） */
export const FV_PARENT_AUTH_MSG = 'fv-parent-auth'

/** 子页 → 父页：请求下发登录态 */
export const FV_REQUEST_PARENT_AUTH_MSG = 'fv-request-parent-auth'

/** 子页 → 父页：鉴权已失效，父页需同步退出并弹登录 */
export const FV_CHILD_AUTH_EXPIRED_MSG = 'fv-child-auth-expired'

/** URL 是否带 embed=1（从管理中心 iframe 打开） */
export function isEmbedRequested() {
  if (typeof window === 'undefined') return false
  try {
    return new URLSearchParams(window.location.search).get('embed') === '1'
  } catch {
    return false
  }
}

/** 是否在管理中心 iframe 内（embed=1 且存在父窗） */
export function isEmbedInParentFrame() {
  if (typeof window === 'undefined') return false
  if (!isEmbedRequested()) return false
  try {
    return window.parent != null && window.parent !== window
  } catch {
    return false
  }
}

/** @deprecated 请用 isEmbedRequested；保留别名避免旧引用报错 */
export function isEmbedMode() {
  return isEmbedRequested()
}

/** 供父页 postMessage 的登录快照（含 token，供子页专用头兜底） */
export function buildParentAuthPayload() {
  return {
    username: getUsername(),
    isManager: isManager(),
    token: getToken(),
    loggedIn: isLoggedIn() || !!getUsername()
  }
}

/** 子页接收父页登录快照后写入 localStorage */
export function applyParentAuthPayload(auth) {
  if (!auth || typeof auth !== 'object') return false
  if (auth.loggedOut) return false
  const username = String(auth.username || '').trim()
  const token = String(auth.token || '').trim()
  if (!username && !token && !auth.loggedIn) return false
  saveAuth({
    username: username || getUsername(),
    isManager: !!auth.isManager,
    token: token || undefined
  })
  return true
}

/** 通知管理中心：子页鉴权失效 */
export function notifyParentAuthExpired() {
  if (!isEmbedInParentFrame()) return
  try {
    window.parent.postMessage({ type: FV_CHILD_AUTH_EXPIRED_MSG }, window.location.origin)
  } catch {
    /* ignore */
  }
}
