import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'
import { filenameFromResponse } from '../../pvaShared/download'

const request = createAuthAxios({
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

function ppExportFallbackName(versionNo, projectType, scope) {
  const d = new Date()
  const pad = (n) => String(n).padStart(2, '0')
  const timeSuffix =
    `${pad(d.getMonth() + 1)}${pad(d.getDate())}` +
    `${pad(d.getHours())}${pad(d.getMinutes())}${pad(d.getSeconds())}`
  const pc = scope === 'pc' || scope === 'mine'
  if (pc) {
    const ver = (versionNo || '').trim() || '版本'
    return `投产个人填写_${ver}_${timeSuffix}.xlsx`
  }
  const ver = (versionNo || '').trim() || '版本'
  const project = (projectType || '').trim()
  const mid = project ? `_${project}` : ''
  return `投产明细汇总_${ver}${mid}_${timeSuffix}.xlsx`
}

export function checkPvaHealth() {
  return request.get('/health')
}

export function getPpMeta() {
  return request.get('/prod-demand-plan/meta', { params: withMc() })
}

function withBrowse(params, browseAll) {
  const p = { ...(params || {}) }
  if (browseAll) p.browse = 'all'
  return p
}

export function getPpPreview(versionNo, browseAll = false) {
  return request.get('/prod-demand-plan/preview', { params: withMc(withBrowse({ versionNo }, browseAll)) })
}

export function getPpSheetTabs(versionNo, browseAll = false) {
  return request.get('/prod-demand-plan/sheet-tabs', { params: withMc(withBrowse({ versionNo }, browseAll)) })
}

export function getPpSheetData(versionNo, sheetKey, paging, browseAll = false) {
  const extra = paging && typeof paging === 'object' ? paging : {}
  const { compareVersionNo, ...rest } = extra
  const params = { versionNo, sheetKey, ...rest }
  if (compareVersionNo) params.compareVersionNo = compareVersionNo
  return request.get('/prod-demand-plan/sheet-data', {
    params: withMc(withBrowse(params, browseAll))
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

export async function exportPpExcel(versionNo, projectType, scope = 'full', compareVersionNo) {
  const params = { versionNo, projectType, scope }
  if (compareVersionNo) params.compareVersionNo = compareVersionNo
  let res
  try {
    res = await request.get('/prod-demand-plan/export', {
      params: withMc(params),
      responseType: 'blob'
    })
  } catch (err) {
    const blob = err?.response?.data
    if (blob && typeof Blob !== 'undefined' && blob instanceof Blob) {
      throw new Error(await readBlobError(blob))
    }
    throw err
  }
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
  const name = filenameFromResponse(res, ppExportFallbackName(versionNo, projectType, scope))
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  a.click()
  URL.revokeObjectURL(url)
  return res
}

export function getPpDiff(versionNo, compareVersionNo, browseAll = false) {
  return request.get('/prod-demand-plan/diff', {
    params: withMc(withBrowse({ versionNo, compareVersionNo }, browseAll))
  })
}

export function submitPpExcel(file, versionNo) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/prod-demand-plan/submit-import', form, {
    params: withMc({ versionNo }),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function submitPpGrid(versionNo, sheetKind, changes, newRows) {
  return request.post(
    '/prod-demand-plan/submit-grid',
    { versionNo, sheetKind, changes, newRows: newRows || [] },
    { params: withMc() }
  )
}
