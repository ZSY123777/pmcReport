import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function readMrpError(errOrRes) {
  if (!errOrRes) return '操作失败'
  if (errOrRes.data && typeof errOrRes.data === 'object' && errOrRes.data.message) {
    return errOrRes.data.message
  }
  const res = errOrRes.response
  if (res?.data?.message) return res.data.message
  return errOrRes.message || '操作失败'
}

function unwrap(res) {
  if (res.data?.code !== 200) {
    throw new Error(readMrpError(res))
  }
  return res.data.data
}

export async function fetchMrpMeta() {
  return unwrap(await request.get('/mrp/meta'))
}

export async function fetchMrpSelfcheck() {
  return unwrap(await request.get('/mrp/selfcheck'))
}

export async function initMrpSchema() {
  return unwrap(await request.post('/mrp/schema/init', {}, { params: withMc() }))
}

export async function runMrp(body) {
  return unwrap(await request.post('/mrp/run', body, { params: withMc() }))
}

export async function fetchMrpRuns(page = 1, pageSize = 20) {
  return unwrap(await request.get('/mrp/runs', { params: { page, pageSize } }))
}

export async function fetchMrpQuery(params) {
  return unwrap(await request.get('/mrp/query', { params }))
}
