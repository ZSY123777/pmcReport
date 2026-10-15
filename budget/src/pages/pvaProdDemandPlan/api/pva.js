import axios from 'axios'
import { withMc } from '../../pvaShared/mc'
import { filenameFromResponse } from '../../pvaShared/download'

const request = axios.create({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function readPvaError(errOrRes) {
  if (!errOrRes) return '操作失败'
  if (errOrRes.data && typeof errOrRes.data === 'object') {
    return errOrRes.data.message || errOrRes.data.msg || '操作失败'
  }
  const res = errOrRes.response
  if (res?.data?.message) return res.data.message
  const msg = typeof errOrRes.message === 'string' ? errOrRes.message : ''
  if (msg) return msg
  return '操作失败'
}

async function readBlobError(blob) {
  try {
    const text = await blob.text()
    const json = JSON.parse(text)
    return json.message || json.msg || text
  } catch {
    return '导出失败，请查看后端日志或联系管理员'
  }
}

function ppExportFallbackName(scope) {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const stamp =
    `${d.getFullYear()}${pad(d.getMonth() + 1)}${pad(d.getDate())}` +
    `${pad(d.getHours())}${pad(d.getMinutes())}${pad(d.getSeconds())}`
  const pc = scope === 'pc' || scope === 'mine'
  return pc ? `投产需求计划_我的投产明细_${stamp}.xlsm` : `投产需求计划_${stamp}.xlsx`
}

export function checkPvaHealth() {
  return request.get('/health')
}

export function getPpMeta() {
  return request.get('/prod-demand-plan/meta', { params: withMc() })
}

export function getPpPreview(versionNo) {
  return request.get('/prod-demand-plan/preview', { params: withMc({ versionNo }) })
}

export function getPpSheetTabs(versionNo) {
  return request.get('/prod-demand-plan/sheet-tabs', { params: withMc({ versionNo }) })
}

export function getPpSheetData(versionNo, sheetKey, paging) {
  const extra = paging && typeof paging === 'object' ? paging : {}
  return request.get('/prod-demand-plan/sheet-data', {
    params: withMc({ versionNo, sheetKey, ...extra })
  })
}

export function importPpExcel(file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/prod-demand-plan/import', form, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export async function exportPpExcel(versionNo, projectType, scope = 'full') {
  const res = await request.get('/prod-demand-plan/export', {
    params: withMc({ versionNo, projectType, scope }),
    responseType: 'blob'
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    throw new Error(await readBlobError(blob))
  }
  if (blob.size < 4096) {
    const head = await blob.slice(0, 1).text()
    if (head === '{') {
      throw new Error(await readBlobError(blob))
    }
  }
  const name = filenameFromResponse(res, ppExportFallbackName(scope))
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  URL.revokeObjectURL(url)
  return res
}

export function getPpDiff(versionNo, compareVersionNo) {
  return request.get('/prod-demand-plan/diff', { params: withMc({ versionNo, compareVersionNo }) })
}

export function submitPpExcel(file, versionNo) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/prod-demand-plan/submit-import', form, {
    params: withMc({ versionNo }),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function submitPpGrid(versionNo, sheetKind, changes) {
  return request.post(
    '/prod-demand-plan/submit-grid',
    { versionNo, sheetKind, changes },
    { params: withMc() }
  )
}
