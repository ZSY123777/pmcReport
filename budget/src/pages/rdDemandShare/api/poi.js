/**
 * RD需求汇总（共享目录）API
 * 前端只传文件二进制；解析、落库、复制生产库都在后端。
 */
import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 600000
})

poiRequest.interceptors.response.use(
  (response) => response.data,
  (error) => {
    const msg = error?.response?.data?.message || error.message || '请求失败'
    return Promise.reject(new Error(msg))
  }
)

export function importShareFile(file) {
  const form = new FormData()
  form.append('file', file)
  form.append('source', 'manual')
  return poiRequest.post('/rdDemandShare/import', form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function listDates() {
  return poiRequest.get('/rdDemandShare/dates')
}

export function listFiles(dataDate) {
  return poiRequest.get('/rdDemandShare/files', { params: { dataDate } })
}

export function listSheets(importId) {
  return poiRequest.get('/rdDemandShare/sheets', { params: { importId } })
}

export function queryRows(params) {
  return poiRequest.get('/rdDemandShare/rows', { params })
}

export function listWatchLogs(params) {
  return poiRequest.get('/rdDemandShare/watchLogs', { params })
}

export async function downloadOriginal(importId) {
  const res = await axios.get(`${POI_BASE_URL}/rdDemandShare/original`, {
    params: { importId },
    responseType: 'blob',
    timeout: 600000
  })
  return res
}

export function downloadBlob(res, fallbackName) {
  const disposition = res.headers && (res.headers['content-disposition'] || res.headers['Content-Disposition'])
  let name = fallbackName || '原文件.xlsx'
  if (disposition) {
    const m = /filename\*=UTF-8''([^;]+)|filename="?([^";]+)"?/i.exec(disposition)
    if (m) {
      try {
        name = decodeURIComponent((m[1] || m[2] || '').trim())
      } catch (e) {
        name = (m[1] || m[2] || name).trim()
      }
    }
  }
  const blob = res.data instanceof Blob ? res.data : new Blob([res.data])
  if (blob.type && blob.type.includes('application/json')) {
    return blob.text().then((text) => {
      let msg = '下载失败'
      try {
        const j = JSON.parse(text)
        msg = j.message || msg
      } catch (e) {
        /* ignore */
      }
      return Promise.reject(new Error(msg))
    })
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
  return Promise.resolve(name)
}
