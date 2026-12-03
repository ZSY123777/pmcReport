import { createAuthAxios } from '../../../modules/fileVaultAuth/createAuthAxios'
import { withMc } from '../../pvaShared/mc'

const API_BASE = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'

const request = createAuthAxios({
  baseURL: API_BASE,
  timeout: 180000
})

export function readError (errOrRes) {
  const body = errOrRes?.response?.data ?? errOrRes?.data ?? errOrRes
  if (body && typeof body === 'object' && body.message) return String(body.message)
  return errOrRes?.message || '请求失败'
}

export function getScope () {
  return request.get('/oo-excel/scope', { params: withMc() })
}

export function listFiles () {
  return request.get('/oo-excel/list', { params: withMc() })
}

export function uploadMpsWorkbook (file) {
  const fd = new FormData()
  fd.append('file', file)
  return request.post('/oo-excel/mps/upload', fd, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 120000
  })
}

export function uploadFile (file, onProgress) {
  const fd = new FormData()
  fd.append('file', file)
  return request.post('/oo-excel/upload', fd, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000,
    onUploadProgress: (e) => {
      if (typeof onProgress === 'function' && e.total) {
        onProgress(Math.round((e.loaded / e.total) * 100))
      }
    }
  })
}

export function fetchFile (id) {
  return request.get(`/oo-excel/${id}/file`, {
    params: withMc(),
    responseType: 'blob',
    timeout: 300000
  })
}

export function deleteFile (id) {
  return request.delete(`/oo-excel/${id}`, { params: withMc() })
}

export function forceSave (id, payload) {
  return request.post(`/oo-excel/${id}/forcesave`, payload || {}, {
    params: withMc(),
    timeout: 30000
  })
}

export function getLastSave (id) {
  return request.get(`/oo-excel/${id}/last-save`, { params: withMc(), timeout: 15000 })
}

/** 编辑器页。mode=view 时只读。 */
export function onlyOfficeFrameUrl (id, mode = 'edit') {
  const q = new URLSearchParams()
  q.set('id', id)
  if (mode === 'view') q.set('mode', 'view')
  q.set('oo', 'v3')
  return `/vendor/luckysheet/oo-excel.html?${q.toString()}`
}

export function downloadBlob (blob, filename) {
  if (!(blob instanceof Blob)) {
    throw new Error('下载内容不是文件')
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.style.display = 'none'
  document.body.appendChild(a)
  a.click()
  setTimeout(function () {
    try { a.remove() } catch (e) { /* 忽略 */ }
    try { URL.revokeObjectURL(url) } catch (e) { /* 忽略 */ }
  }, 1000)
}
