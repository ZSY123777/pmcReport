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

/**
 * 两张表一起提交（先光学投产、后 BOM，保证同一请求里新增的机种能被 BOM 使用）。
 * @param {{demandRows?: Array, periods?: Array, bomRows?: Array}} payload
 */
export async function saveMpAll(payload) {
  return unwrap(await request.post('/mp-maintain/all/save', payload, { params: withMc() }))
}

/**
 * BOM Excel 导入（后端 POI 解析，支持 RD 整包大文件）。
 * @param {File|Blob} file
 * @param {{ preview?: boolean }} [opts]
 */
export async function importMpBomExcel(file, opts = {}) {
  const fd = new FormData()
  fd.append('file', file)
  const preview = opts.preview === true
  return unwrap(await request.post('/mp-maintain/bom/import-excel', fd, {
    params: { ...withMc(), preview },
    headers: { 'Content-Type': 'multipart/form-data' }
  }))
}

// -------------------------------------------------------- 表2 光学投产汇总
/**
 * 读表2。
 * @param {string} [scope] 'self'=只看本人（默认，可提交）|'all'=看全部（只读，含版本号）
 */
export async function loadMpDemand(scope) {
  const params = withMc()
  if (scope) params.scope = scope
  return unwrap(await request.get('/mp-maintain/demand', { params }))
}

/**
 * 存表2：按「机种 + 项目号 + 类型」主键覆盖，只提交筛选后的行。
 * @param {Array} rows 筛选后的行
 * @param {Array} periods 当前可见的周区间
 */
export async function saveMpDemand(rows, periods) {
  return unwrap(await request.post('/mp-maintain/demand/save', { rows, periods }, { params: withMc() }))
}

/** 可筛选的 MC 下拉列表。 */
export async function getMpMcList() {
  return unwrap(await request.get('/mp-maintain/demand/mc-list'))
}

/**
 * 整包导出：一个 xlsx 内按参考文件顺序铺多张 Sheet
 * （光学投产汇总 / PCBA投产汇总 / 库存 / PIC需求 / 透视数据-DP1·DP2 /
 * BOM清单&需求-DP / 大替代组 / 大制程）。
 * @param {string} [scope] 'self'=本人（默认）|'all'=全部
 * @returns {Promise<{fileName: string, size: number}>}
 */
export async function exportMpDemandFull(scope) {
  const params = withMc()
  if (scope) params.scope = scope
  const base = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'
  const res = await request.get('/mp-maintain/demand/export-full', {
    params,
    responseType: 'blob',
    timeout: 600000
  })
  const blob = new Blob([res.data], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  })
  const fileName = `光学投产汇总_整包_${scope === 'all' ? '全部' : '个人'}_${todayStamp()}.xlsx`
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.style.display = 'none'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  setTimeout(() => URL.revokeObjectURL(url), 1000)
  return { fileName, size: blob.size, base }
}

function todayStamp() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}`
}

// ------------------------------------------------------------ 大替代组（实时计算）
/** 读大替代组全量：由 BOM 替代组 + 库存账龄实时算出，只读。 */
export async function loadAltGroupLarge() {
  return unwrap(await request.get('/mp-alt-group-large/load'))
}