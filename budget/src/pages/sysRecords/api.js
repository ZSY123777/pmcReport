import { createAuthAxios } from '@fileVaultAuth'
import { attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

const authAxios = createAuthAxios()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const BASE = `${POI_BASE_URL}/sys-records`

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

export function fetchOverview() {
  return call(authAxios.get(`${BASE}/overview`), '加载概览失败')
}

export function fetchRuntimeHealth() {
  return call(authAxios.get(`${BASE}/runtime-health`), '加载运行态势失败')
}

/** 单组件历史：series + daily(min/max/avg) */
export function fetchRuntimeMetrics(params = {}) {
  return call(authAxios.get(`${BASE}/runtime-metrics`, { params }), '加载运行指标失败')
}

export function fetchWatermark() {
  return call(authAxios.get(`${BASE}/watermark`), '加载水位失败')
}

export function runWatermarkArchive() {
  return call(authAxios.post(`${BASE}/watermark/archive`), '水位归档失败')
}

export function fetchBizAudit(params = {}) {
  return call(authAxios.get(`${BASE}/biz-audit`, { params }), '加载业务审计失败')
}

export function fetchBizAuditDetail(id) {
  return call(authAxios.get(`${BASE}/biz-audit/${id}`), '加载业务审计详情失败')
}

export function fetchExceptions(params = {}) {
  return call(authAxios.get(`${BASE}/exceptions`, { params }), '加载异常记录失败')
}

export function fetchExceptionDetail(id) {
  return call(authAxios.get(`${BASE}/exceptions/${id}`), '加载异常详情失败')
}

export function fetchSchemaPatches(params = {}) {
  return call(authAxios.get(`${BASE}/schema-patches`, { params }), '加载补丁记录失败')
}

export function fetchAuthTokens(params = {}) {
  return call(authAxios.get(`${BASE}/tokens`, { params }), '加载登录 Token 失败')
}

export function revokeAuthToken(id) {
  return call(authAxios.post(`${BASE}/tokens/${id}/revoke`), '吊销登录失败')
}

export function fetchFeishuOutbox(params = {}) {
  return call(authAxios.get(`${BASE}/feishu-outbox`, { params }), '加载飞书推送记录失败')
}

export function fetchFeishuOutboxDetail(id) {
  return call(authAxios.get(`${BASE}/feishu-outbox/${id}`), '加载飞书推送详情失败')
}

/** 物料表 PNG 预览（blob），需用 createObjectURL 展示 */
export async function fetchFeishuOutboxPreviewImage(id) {
  try {
    const res = await authAxios.get(`${BASE}/feishu-outbox/${id}/preview-image`, {
      responseType: 'blob'
    })
    return res.data
  } catch (e) {
    if (e?.response?.status === 404) return null
    if (e?.response?.data?.message) throw new Error(e.response.data.message)
    throw e
  }
}
