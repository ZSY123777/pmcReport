import { createAuthAxios } from '@fileVaultAuth'

const pvaRequest = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 120000
})

export function checkPvaHealth() {
  return pvaRequest.get('/health')
}

export function materialMasterStatus() {
  return pvaRequest.get('/bn-material-master/status')
}

export function materialMasterQuery(payload) {
  return pvaRequest.post('/bn-material-master/query', payload)
}

export async function materialMasterExport(payload) {
  const res = await pvaRequest.post('/bn-material-master/export', payload, {
    responseType: 'blob',
    timeout: 600000,
    validateStatus: () => true
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (res.status >= 400 || contentType.includes('application/json')) {
    throw new Error(await readBlobError(blob))
  }
  if (!blob || blob.size < 32) {
    throw new Error(await readBlobError(blob))
  }
  return res
}

export function datedExportName(prefix) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit'
  }).formatToParts(new Date())
  const get = (type) => (parts.find((p) => p.type === type) || {}).value || ''
  return `${prefix}${get('year')}${get('month')}${get('day')}.xlsx`
}

export function downloadBlob(blob, fileName) {
  const url = window.URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.setAttribute('download', fileName)
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  window.URL.revokeObjectURL(url)
}

async function readBlobError(blob) {
  try {
    const text = await blob.text()
    const json = JSON.parse(text)
    return json.message || json.msg || text
  } catch {
    return '导出失败'
  }
}

export function readPvaError(errOrRes) {
  if (errOrRes?.response?.data?.message) return errOrRes.response.data.message
  if (errOrRes?.data && typeof errOrRes.data === 'object') {
    return errOrRes.data.message || errOrRes.data.msg || '操作失败'
  }
  if (errOrRes?.message) return errOrRes.message
  return '操作失败'
}

export function parseMaterialNos(raw) {
  return String(raw || '')
    .split(/[,，;；\s]+/)
    .map((s) => s.trim())
    .filter(Boolean)
}
