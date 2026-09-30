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

export function checkPvaHealth() {
  return request.get('/health')
}

export function getPpMeta() {
  return request.get('/prod-demand-plan/meta', { params: withMc() })
}

export function getPpPreview(versionNo) {
  return request.get('/prod-demand-plan/preview', { params: withMc({ versionNo }) })
}

export function importPpExcel(file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/prod-demand-plan/import', form, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export async function exportPpExcel(versionNo, projectType) {
  const res = await request.get('/prod-demand-plan/export', {
    params: withMc({ versionNo, projectType }),
    responseType: 'blob'
  })
  const blob = res.data
  const name =
    filenameFromResponse(res) ||
    `投产需求计划_${new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '')}.xlsx`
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
