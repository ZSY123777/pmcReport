import { createAuthAxios } from '@fileVaultAuth'
import { attachAuthRequest, fetchCurrentUser, watchAuthAlign } from '@fileVaultAuth'
import { getUsername } from '@fileVaultAuth/session'

const authAxios = createAuthAxios()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const PVA_BASE_URL = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  const err = new Error(String(body.message || body.msg || fallback))
  throw err
}

async function call(promise, fallback) {
  try {
    const res = await promise
    return unwrap(res.data, fallback)
  } catch (e) {
    if (e?.response?.data?.message) {
      throw new Error(e.response.data.message)
    }
    throw e
  }
}

async function listPvaPortalPages() {
  return call(
    authAxios.get(`${PVA_BASE_URL}/portal/pages`),
    '加载 PVA 页面目录失败'
  )
}

async function resolveMcUsername(preferred) {
  const direct = String(preferred || getUsername() || '').trim()
  if (direct) return direct
  try {
    const data = await fetchCurrentUser()
    return String(data?.username || '').trim()
  } catch {
    return ''
  }
}

async function fetchPvaVisiblePages(username) {
  const mc = await resolveMcUsername(username)
  if (!mc) return { pageKeys: [] }
  return call(
    authAxios.get(`${PVA_BASE_URL}/portal/me/visible-pages`, { params: { mc } }),
    '加载 PVA 可见页面失败'
  )
}

function mergePageKeys(...lists) {
  const keys = new Set()
  lists.forEach((list) => {
    ;(list || []).forEach((key) => {
      if (key) keys.add(String(key))
    })
  })
  return [...keys]
}

export async function listPortalPages() {
  const [poiPages, pvaPages] = await Promise.all([
    call(authAxios.get(`${POI_BASE_URL}/portal/pages`), '加载页面目录失败'),
    listPvaPortalPages().catch(() => [])
  ])
  const byKey = new Map()
  for (const p of [...(poiPages || []), ...(pvaPages || [])]) {
    const key = p?.pageKey != null ? String(p.pageKey).trim() : ''
    if (!key) continue
    // PVA 目录在后写入，覆盖 POI 侧同名桩项的 title/path
    byKey.set(key, { ...p, pageKey: key })
  }
  return [...byKey.values()]
}

export async function fetchMyVisiblePages(username) {
  const poi = await call(authAxios.get(`${POI_BASE_URL}/portal/me/visible-pages`), '加载可见页面失败')
  if (poi?.mode === 'no_user' || poi?.accessMode === 'no_user') {
    return { ...poi, mode: 'no_user', pageKeys: [] }
  }
  const pva = await fetchPvaVisiblePages(username).catch(() => ({ pageKeys: [] }))
  return {
    ...poi,
    pageKeys: mergePageKeys(poi?.pageKeys, pva?.pageKeys)
  }
}

export function listPortalRoles() {
  return call(authAxios.get(`${POI_BASE_URL}/portal/roles`), '加载角色失败')
}

export function createPortalRole(payload) {
  return call(authAxios.post(`${POI_BASE_URL}/portal/roles`, payload), '创建角色失败')
}

export function deletePortalRole(id) {
  return call(authAxios.delete(`${POI_BASE_URL}/portal/roles/${id}`), '删除角色失败')
}

export function listPortalRoleGroups() {
  return call(authAxios.get(`${POI_BASE_URL}/portal/role-groups`), '加载角色组失败')
}

export function createPortalRoleGroup(payload) {
  return call(authAxios.post(`${POI_BASE_URL}/portal/role-groups`, payload), '创建角色组失败')
}

export function updatePortalRoleGroup(id, payload) {
  return call(authAxios.put(`${POI_BASE_URL}/portal/role-groups/${id}`, payload), '保存角色组失败')
}

export function deletePortalRoleGroup(id) {
  return call(authAxios.delete(`${POI_BASE_URL}/portal/role-groups/${id}`), '删除角色组失败')
}

export function assignPortalRoleGroup(roleId, groupId) {
  return call(
    authAxios.put(`${POI_BASE_URL}/portal/roles/${roleId}/group`, { groupId: groupId ?? null }),
    '保存角色分组失败'
  )
}

export function savePortalRolePages(id, pageKeys) {
  return call(
    authAxios.put(`${POI_BASE_URL}/portal/roles/${id}/pages`, { pageKeys }),
    '保存角色页面失败'
  )
}

export function listPortalUserRoles() {
  return call(authAxios.get(`${POI_BASE_URL}/portal/user-roles`), '加载用户角色失败')
}

export function savePortalUserRoles(username, roleIds) {
  return call(
    authAxios.put(`${POI_BASE_URL}/portal/users/${encodeURIComponent(username)}/roles`, { roleIds }),
    '保存用户角色失败'
  )
}
