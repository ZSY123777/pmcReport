import { createAuthAxios } from '@fileVaultAuth'

const http = createAuthAxios()
const POI = process.env.VUE_APP_API_BASE_URL || '/poi-api'

function unwrap(body, fallback) {
  if (body && (body.code === 200 || body.code === 0)) return body.data
  const err = new Error(body?.message || body?.msg || fallback)
  err.code = body?.code
  throw err
}

export async function fetchOverview() {
  const res = await http.get(`${POI}/feishu/oauth-admin/overview`)
  return unwrap(res.data, '加载概览失败')
}

export async function runDiagnose() {
  const res = await http.post(`${POI}/feishu/oauth-admin/diagnose`)
  return unwrap(res.data, '自检失败')
}

export async function fetchOauthUsers({ keyword = '', page = 1, size = 20 } = {}) {
  const res = await http.get(`${POI}/feishu/oauth-admin/users`, {
    params: { keyword, page, size }
  })
  return unwrap(res.data, '查询授权用户失败')
}

/** 绑定飞书档案到系统用户（vaultUsername = 系统登录姓名） */
export async function bindOauthUser(id, vaultUsername) {
  const res = await http.post(`${POI}/feishu/oauth-admin/users/${id}/bind`, { vaultUsername })
  return unwrap(res.data, '绑定失败')
}

export async function unbindOauthUser(id) {
  const res = await http.post(`${POI}/feishu/oauth-admin/users/${id}/unbind`)
  return unwrap(res.data, '解绑失败')
}

export async function autoBindOauthByName() {
  const res = await http.post(`${POI}/feishu/oauth-admin/users/auto-bind-by-name`)
  return unwrap(res.data, '自动绑定失败')
}

export async function syncOauthOpenIds() {
  const res = await http.post(`${POI}/feishu/oauth-admin/users/sync-open-ids`)
  return unwrap(res.data, '同步 open_id 失败')
}
