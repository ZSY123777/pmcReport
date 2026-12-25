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

/** 单个输入表行数（导入后只刷新本表统计）。 */
export async function fetchMrpInputCount(view) {
  return unwrap(await request.get('/mrp/input/count', { params: { view } }))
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

/** 需求明细项目摘要（展开项目时再取该项目明细） */
export async function fetchMrpDemandProjects(params) {
  return unwrap(await request.get('/mrp/demand/projects', { params }))
}

/** 需求明细树：只取粗需求（成品 + 制程） */
export async function fetchMrpDemandRough(params) {
  return unwrap(await request.get('/mrp/demand/rough', { params }))
}

/** BOM 细需求：按 客户 × 阶段 × 料号 聚合（Top N） */
export async function fetchMrpDemandBom(params) {
  return unwrap(await request.get('/mrp/demand/bom', { params }))
}

export async function fetchMrpInputQuery(params) {
  return unwrap(await request.get('/mrp/input/query', { params }))
}

/** 计划输入宽表：一行 = Sheet 行，周列横向展开 */
export async function fetchMrpPlanSheetGrid(params) {
  return unwrap(await request.get('/mrp/plan/sheet-grid', { params }))
}

/** 制程参数宽表：一行 = 项目组 × 制程，周次横向展开。 */
export async function fetchMrpRoutingSheetGrid(params) {
  return unwrap(await request.get('/mrp/routing/sheet-grid', { params }))
}

/** 机种产销「项目」工作簿 → mrp_production_plan 原始长表（PVA 解析落库） */
export async function ingestMpsPlanToProductionPlan(file, { fileId, period } = {}) {
  const fd = new FormData()
  fd.append('file', file)
  const params = { ...withMc() }
  if (fileId != null) params.fileId = fileId
  if (period) params.period = period
  return unwrap(
    await request.post('/mrp/plan/ingest-mps', fd, {
      params,
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  )
}

/** 基础数据导入：库存与在途 / 制程参数 */
export async function ingestMrpBaseData(file, view) {
  const fd = new FormData()
  fd.append('file', file)
  return unwrap(
    await request.post('/mrp/input/ingest', fd, {
      params: { view, ...withMc() },
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  )
}

export async function fetchMrpGrid(params) {
  return unwrap(await request.get('/mrp/grid', { params }))
}
