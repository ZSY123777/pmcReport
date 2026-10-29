import { createAuthAxios } from '@fileVaultAuth'

const client = createAuthAxios({
  baseURL: '/poi-api',
  timeout: 600000
})

export function processArrivePlanFill(file) {
  const formData = new FormData()
  formData.append('file', file)
  return client.post('/arrivePlanFill/process-download', formData, {
    responseType: 'blob'
  })
}

export function resolveFileNameFromDisposition(disposition, fallback) {
  if (!disposition) return fallback
  const match = disposition.match(/filename\*=UTF-8''([^;]+)|filename="([^"]+)"/i)
  if (!match) return fallback
  try {
    return decodeURIComponent((match[1] || match[2] || fallback).trim())
  } catch {
    return match[1] || match[2] || fallback
  }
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

export async function readBlobErrorMessage(error) {
  const data = error?.response?.data
  if (!(data instanceof Blob)) {
    return error?.message || '处理失败'
  }
  try {
    const text = await data.text()
    const json = JSON.parse(text)
    return json.message || json.error || text || '处理失败'
  } catch {
    return error?.message || '处理失败'
  }
}
