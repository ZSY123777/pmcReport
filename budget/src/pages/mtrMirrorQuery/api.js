import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 120000
})

export function queryMirrorTable(tableKey, payload) {
  return poiRequest.post(`/mtr-mirror/${tableKey}/query`, payload)
}

export function queryMirrorOptions(tableKey, payload) {
  return poiRequest.post(`/mtr-mirror/${tableKey}/options`, payload)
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

export async function exportMirrorTable(tableKey, payload) {
  const res = await poiRequest.post(`/mtr-mirror/${tableKey}/export`, payload, {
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

export function resolveFileNameFromDisposition(disposition, fallback) {
  if (!disposition) return fallback
  const match = String(disposition).match(/filename\*=UTF-8''([^;]+)|filename="([^"]+)"/i)
  if (!match) return fallback
  try {
    return decodeURIComponent(match[1] || match[2] || fallback)
  } catch {
    return fallback
  }
}
