import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  // 提交 300+ 行 × 54 周，服务端批量写入较慢，放宽到 10 分钟
  timeout: 600000
})

export function readMpError(errOrRes) {
  if (!errOrRes) return '操作失败'
  if (errOrRes.data && typeof errOrRes.data === 'object' && errOrRes.data.message) {
    return errOrRes.data.message
  }
  const res = errOrRes.response
  if (res?.data?.message) return res.data.message
  const msg = typeof errOrRes.message === 'string' ? errOrRes.message : ''
  if (errOrRes.code === 'ERR_NETWORK' || /network error/i.test(msg)) {
    return '网络连接中断，请稍后重试。'
  }
  return msg || '操作失败'
}

function unwrap(res) {
  if (res.data?.code !== 200) {
    throw new Error(readMpError(res))
  }
  return res.data.data
}

/** 本次动态周区间（服务器执行时间）。 */
export async function getMpPeriods() {
  return unwrap(await request.get('/mp-maintain/periods'))
}

/** 本周自动版本号（年月WK）。 */
export async function getMpVersionNo() {
  return unwrap(await request.get('/mp-maintain/version'))
}

// ---------------------------------------------------------------- 表1 BOM维护
export async function loadMpBom() {
  return unwrap(await request.get('/mp-maintain/bom', { params: withMc() }))
}

export async function saveMpBom(rows) {
  return unwrap(await request.post('/mp-maintain/bom/save', { rows }, { params: withMc() }))
}

// -------------------------------------------------------- 表2 光学投产汇总
/** @param {string} [owner] 传别人 MC 名则返回该 MC 数据且 canEdit=false */
export async function loadMpDemand(owner) {
  return unwrap(
    await request.get('/mp-maintain/demand', { params: withMc(owner ? { owner } : {}) })
  )
}

export async function saveMpDemand(rows, periods) {
  return unwrap(await request.post('/mp-maintain/demand/save', { rows, periods }, { params: withMc() }))
}

/** 可筛选的 MC 下拉列表。 */
export async function getMpMcList() {
  return unwrap(await request.get('/mp-maintain/demand/mc-list'))
}