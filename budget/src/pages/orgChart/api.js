import { createAuthAxios, attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

const authAxios = createAuthAxios()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const BASE = `${POI_BASE_URL}/org-chart`

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  throw new Error(String(body.message || body.msg || fallback))
}

async function call(promise, fallback) {
  try {
    const res = await promise
    return unwrap(res.data, fallback)
  } catch (e) {
    if (e?.response?.data?.message) throw new Error(e.response.data.message)
    throw e
  }
}

/**
 * 架构图主数据。
 * @returns {Promise<{ready:boolean, writable:boolean, rootTitle:string, total:number, tree:Array, reason?:string}>}
 */
export function fetchOrgChart() {
  return call(authAxios.get(BASE), '加载组织架构图失败')
}

/** 配置自检（base / table / 列名映射） */
export function fetchOrgChartStatus() {
  return call(authAxios.get(`${BASE}/status`), '加载配置状态失败')
}

/** 通讯录是否可用（未开通权限时前端给出指引而非报错） */
export function fetchContactStatus() {
  return call(authAxios.get(`${BASE}/contacts/status`), '通讯录状态未知').then((data) => ({
    available: !!data?.available,
    reason: data?.reason || ''
  }))
}

/**
 * 通讯录选人（与多维表格「人员」字段同体验）。
 * @param {string} keyword 姓名 / 拼音 / 邮箱
 * @returns {Promise<Array<{openId:string,name:string,enName?:string,email?:string,avatarUrl?:string,department?:string}>>}
 */
export function searchOrgContacts(keyword, limit = 20) {
  return call(
    authAxios.get(`${BASE}/contacts`, { params: { keyword, limit } }),
    '搜索通讯录失败'
  ).then((data) => (Array.isArray(data) ? data : []))
}

export function createOrgPerson(payload) {
  return call(authAxios.post(`${BASE}/persons`, payload), '新增人员失败')
}

export function updateOrgPerson(recordId, payload) {
  return call(
    authAxios.put(`${BASE}/persons/${encodeURIComponent(recordId)}`, payload),
    '保存人员失败'
  )
}

export function deleteOrgPerson(recordId) {
  return call(
    authAxios.delete(`${BASE}/persons/${encodeURIComponent(recordId)}`),
    '删除人员失败'
  )
}

/**
 * 头像地址：走本系统后端代理，避免飞书附件地址过期 / 跨域 / 鉴权。
 * @param {{url?:string, fileToken?:string}} avatar
 * @param {string} recordId
 */
export function avatarSrc(avatar, recordId) {
  if (!avatar) return ''
  const params = new URLSearchParams()
  if (recordId) params.set('recordId', recordId)
  if (avatar.fileToken) params.set('fileToken', avatar.fileToken)
  else if (avatar.url) params.set('url', avatar.url)
  else return ''
  return `${BASE}/avatar?${params.toString()}`
}
