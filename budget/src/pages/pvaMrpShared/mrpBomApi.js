import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function readMrpBomError(errOrRes) {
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
    throw new Error(readMrpBomError(res))
  }
  return res.data.data
}

/** 本周版本号（年月WK）。 */
export async function getMrpBomVersionNo() {
  return unwrap(await request.get('/mrp/bom/version'))
}

/** BOM 行；scope=self 我的 BOM，scope=all 全部 BOM（只读）。 */
export async function loadMrpBomRows(opts = {}) {
  const scope = opts.scope === 'all' ? 'all' : 'self'
  return unwrap(await request.get('/mrp/bom/rows', { params: { ...withMc(), scope } }))
}

/** 提交：按机种覆盖本人旧 BOM 行。 */
export async function saveMrpBomRows(rows) {
  return unwrap(await request.post('/mrp/bom/save', { rows }, { params: withMc() }))
}

/** Excel 导入；preview=true 只解析不入库。 */
export async function importMrpBomExcel(file, opts = {}) {
  const fd = new FormData()
  fd.append('file', file)
  const preview = opts.preview === true
  return unwrap(await request.post('/mrp/bom/import-excel', fd, {
    params: { ...withMc(), preview },
    headers: { 'Content-Type': 'multipart/form-data' }
  }))
}
