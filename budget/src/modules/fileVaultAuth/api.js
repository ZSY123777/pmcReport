import axios from 'axios'
import {
  attachAuthRequest,
  authHeaders,
  clearAuth,
  getToken,
  getUsername,
  getLoginMethod,
  getAvatarUrl,
  getRoleLabel,
  getPageKeys,
  getRoleIds,
  getAccessMode,
  isManager,
  notifyAuthExpired,
  saveAuth,
  trackAlign,
  watchAuthAlign,
  currentAuthEpoch,
  FV_AUTH_ALIGNED_EVENT,
  AUTH_WITH_CREDENTIALS
} from './session'
import { pickServerMessage } from './apiError'
import { createAuthAxios } from './createAuthAxios'

const authAxios = createAuthAxios({ timeout: 20000 })

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

function throwApiError(body, fallback) {
  const msg = String(body?.message || body?.msg || fallback).trim() || fallback
  const err = new Error(msg)
  err.code = body?.code
  err.isBusinessError = body?.code === 400
  err.serverMessage = msg
  throw err
}

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) {
    return body?.data
  }
  throwApiError(body, fallback)
}

function normalizeTransportError(error, fallback) {
  if (error?.serverMessage) {
    return error
  }
  const body = error?.response?.data
  if (body && typeof body === 'object' && (body.message || body.msg)) {
    throwApiError(body, fallback)
  }
  const status = error?.response?.status
  let msg = pickServerMessage(error)
  if (!msg || isTechnicalTransport(msg)) {
    if (!error?.response) {
      msg = '无法连接后端服务，请确认 poi-service 已启动（端口 8081）且前端代理 /poi-api 正常'
    } else if (status === 401) {
      msg = '登录已失效，请重新登录'
    } else if (status >= 500) {
      msg = '服务器异常，请稍后重试或联系管理员'
    } else {
      msg = fallback
    }
  }
  const err = new Error(msg)
  err.serverMessage = msg
  err.code = body?.code ?? status
  return err
}

function isTechnicalTransport(text) {
  return /^(Network Error|Request failed with status code \d+)$/i.test(text)
}

async function callAuthApi(requestPromise, fallback) {
  try {
    const res = await requestPromise
    return unwrap(res.data, fallback)
  } catch (e) {
    throw normalizeTransportError(e, fallback)
  }
}

export async function login(username, password) {
  const data = await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/login`, { username, password }),
    '登录失败，请稍后重试'
  )
  saveAuth(pickAuthSave({ ...data, loginMethod: 'password' }))
  return data
}

function pickAuthSave(data) {
  return {
    username: data?.username,
    isManager: data?.isManager,
    // 保留已有 token：/me、部分对齐响应可能不带 token，绝不能冲掉飞书登录缓存
    token: data?.token || getToken() || undefined,
    roleLabel: data?.roleLabel || getRoleLabel() || undefined,
    avatarUrl: data?.avatarUrl !== undefined ? data.avatarUrl : getAvatarUrl() || undefined,
    loginMethod: data?.loginMethod || getLoginMethod() || undefined,
    pageKeys: Array.isArray(data?.pageKeys) ? data.pageKeys : undefined,
    roleIds: Array.isArray(data?.roleIds) ? data.roleIds : undefined,
    accessMode: data?.accessMode || data?.mode || undefined
  }
}

/** 飞书授权登录入口（整页跳转）；带上当前页 return_to，避免 127.0.0.1 / localhost 不同源导致 token 存丢 */
export function feishuAuthorizeUrl() {
  let url = `${POI_BASE_URL}/file-vault/auth/feishu/authorize`
  if (typeof window === 'undefined') return url
  try {
    const u = new URL(window.location.href)
    u.searchParams.delete('feishu_ticket')
    u.searchParams.delete('feishu_error')
    const returnTo = u.toString()
    url += `?return_to=${encodeURIComponent(returnTo)}`
  } catch {
    /* ignore */
  }
  return url
}

export async function fetchFeishuLoginStatus() {
  // 公开配置：不走鉴权 axios，避免本地过期 token 导致查询失败、登录页误隐藏飞书入口
  try {
    const res = await axios.get(`${POI_BASE_URL}/file-vault/auth/feishu/status`, {
      withCredentials: true
    })
    return unwrap(res.data, '查询飞书登录配置失败')
  } catch (e) {
    throw normalizeTransportError(e, '查询飞书登录配置失败')
  }
}

/** 用回调页带回的一次性票据完成本系统登录 */
export async function consumeFeishuTicket(ticket) {
  const data = await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/feishu/consume`, { ticket }),
    '飞书登录失败，请重试'
  )
  saveAuth(pickAuthSave(data))
  return data
}

export async function register(username, password) {
  const data = await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/register`, { username, password }),
    '注册失败，请稍后重试'
  )
  saveAuth(pickAuthSave({ ...data, loginMethod: 'password' }))
  return data
}

export async function logout() {
  try {
    await authAxios.post(`${POI_BASE_URL}/file-vault/auth/align`, { reason: 'logout' }, {
      withCredentials: true
    })
  } catch {
    try {
      await authAxios.post(`${POI_BASE_URL}/file-vault/auth/logout`, null, {
        withCredentials: true
      })
    } catch {
      /* 本地仍要清掉 */
    }
  } finally {
    // 无论后端是否成功，本地 token / 会话必须清掉
    clearAuth()
  }
}

/**
 * 把当前登录和库里的用户资料、权限对一下。
 * 没差异：原 token 继续有效并续期。有差异：换发 token，调用方无感替换。
 */
export async function alignSession(reason = 'interval') {
  return trackAlign(async () => {
    const epoch = currentAuthEpoch()
    try {
      const data = await callAuthApi(
        authAxios.post(`${POI_BASE_URL}/file-vault/auth/align`, { reason }),
        '会话对齐失败'
      )
      if (epoch !== currentAuthEpoch()) {
        // 对齐飞着的时候用户已经注销：清掉这次响应可能写回的 Cookie
        authAxios.post(`${POI_BASE_URL}/file-vault/auth/logout`, null, { withCredentials: true }).catch(() => {})
        return data
      }
      if (data?.loggedOut) {
        clearAuth()
        notifyAuthExpired()
        return data
      }
      saveAuth(pickAuthSave({
        ...data,
        username: data?.username,
        isManager: !!data?.isManager,
        token: data?.token || getToken() || undefined
      }))
      if (data?.changed && typeof window !== 'undefined') {
        window.dispatchEvent(new CustomEvent(FV_AUTH_ALIGNED_EVENT, { detail: data }))
      }
      return data
    } catch (e) {
      if (epoch !== currentAuthEpoch()) throw e
      const status = e?.response?.status
      const code = Number(e?.code ?? e?.response?.data?.code)
      if (status === 401 || code === 401) {
        clearAuth()
        notifyAuthExpired()
      }
      throw e
    }
  })
}

async function fetchCurrentUserViaFetch(fallback = '获取登录信息失败') {
  const res = await fetch(`${POI_BASE_URL}/file-vault/auth/me`, {
    ...AUTH_WITH_CREDENTIALS,
    headers: {
      Accept: 'application/json',
      ...authHeaders()
    }
  })
  let body
  try {
    body = await res.json()
  } catch {
    throw new Error(fallback)
  }
  if (res.status === 401) {
    const err = new Error(body?.message || body?.msg || '请先登录')
    err.response = { status: 401, data: body }
    throw err
  }
  return unwrap(body, fallback)
}

export async function fetchCurrentUser(options = {}) {
  const pickMe = (data) => {
    saveAuth(pickAuthSave({
      ...data,
      token: data?.token || getToken() || undefined,
      loginMethod: data?.loginMethod || getLoginMethod() || undefined,
      avatarUrl: data?.avatarUrl || getAvatarUrl() || undefined,
      pageKeys: Array.isArray(data?.pageKeys) ? data.pageKeys : getPageKeys(),
      roleIds: Array.isArray(data?.roleIds) ? data.roleIds : getRoleIds(),
      accessMode: data?.accessMode || data?.mode || getAccessMode() || undefined
    }))
    return data
  }
  if (options.transport === 'fetch') {
    return pickMe(await fetchCurrentUserViaFetch())
  }
  let data
  try {
    data = await callAuthApi(
      authAxios.get(`${POI_BASE_URL}/file-vault/auth/me`, {
        skipAuthExpire: !!options.skipAuthExpire
      }),
      '获取登录信息失败'
    )
  } catch (e) {
    if (options.fallbackFetch && !e?.response) {
      data = await fetchCurrentUserViaFetch()
    } else {
      throw e
    }
  }
  return pickMe(data)
}

/** 不强制登录：本地有 admin 或 Cookie/me 能认出 admin 则 true，失败当未登录 */
export async function peekIsFileVaultAdmin() {
  const local = String(getUsername() || '').trim().toLowerCase()
  if (local === 'admin') {
    return true
  }
  try {
    const data = await fetchCurrentUser()
    return String(data?.username || '').trim().toLowerCase() === 'admin'
  } catch {
    return false
  }
}

export async function changePassword(oldPassword, newPassword) {
  await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/change-password`, { oldPassword, newPassword }),
    '修改密码失败'
  )
}

/** 个人中心资料更新 */
export async function changeProfile({ username, oldPassword, newPassword } = {}) {
  const body = {}
  if (username != null && String(username).trim()) {
    body.username = String(username).trim()
  }
  if (oldPassword != null && oldPassword !== '') {
    body.oldPassword = oldPassword
  }
  if (newPassword != null && newPassword !== '') {
    body.newPassword = newPassword
  }
  const data = await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/change-profile`, body),
    '修改资料失败'
  )
  if (data?.username || data?.token) {
    saveAuth({
      username: data.username || getUsername(),
      isManager: data.isManager != null ? !!data.isManager : isManager(),
      token: data.token || getToken() || undefined
    })
  }
  return data
}

export async function fetchPublicUsernames() {
  // 公开接口：不走鉴权 axios，无需登录
  try {
    const res = await axios.get(`${POI_BASE_URL}/file-vault/auth/usernames`, {
      withCredentials: true
    })
    const raw = unwrap(res.data, '加载用户名列表失败')
    if (Array.isArray(raw)) return raw
    if (Array.isArray(raw?.usernames)) return raw.usernames
    if (Array.isArray(raw?.list)) return raw.list
    return []
  } catch (e) {
    throw normalizeTransportError(e, '加载用户名列表失败')
  }
}

export async function fetchAdminUsers() {
  return callAuthApi(
    authAxios.get(`${POI_BASE_URL}/file-vault/auth/admin/users`),
    '加载用户列表失败'
  )
}

export async function adminCreateUser(username, password, remark) {
  return callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/admin/users`, { username, password, remark }),
    '创建用户失败'
  )
}

export async function adminSetUserEnabled(userId, enabled) {
  await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/admin/users/${userId}/enabled`, { enabled }),
    '更新用户状态失败'
  )
}

export async function adminResetUserPassword(userId, newPassword) {
  await callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/admin/users/${userId}/reset-password`, { newPassword }),
    '重置密码失败'
  )
}

export async function adminUpdateUser(userId, { username, password, remark } = {}) {
  return callAuthApi(
    authAxios.post(`${POI_BASE_URL}/file-vault/auth/admin/users/${userId}`, {
      username,
      password,
      remark
    }),
    '更新用户失败'
  )
}
