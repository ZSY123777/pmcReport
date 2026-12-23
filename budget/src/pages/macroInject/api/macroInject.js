import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'
import {
  AUTH_WITH_CREDENTIALS,
  authHeaders
} from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const INJECT_TIMEOUT_MS = 600000

const request = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000
})

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  throw new Error(String(body.message || body.msg || fallback))
}

async function readBlobError(blob, fallback) {
  if (!blob) return fallback
  try {
    const text = await blob.text()
    if (!text) return fallback
    try {
      const json = JSON.parse(text)
      return String(json.error || json.message || json.msg || fallback)
    } catch {
      return text
    }
  } catch {
    return fallback
  }
}

function triggerBlobDownload(blob, fallbackName, headers) {
  const disposition = String(headers?.['content-disposition'] || headers?.['Content-Disposition'] || '')
  let fileName = fallbackName
  const utf = disposition.match(/filename\*=UTF-8''([^;]+)/i)
  const ascii = disposition.match(/filename="([^"]+)"/i)
  if (utf && utf[1]) {
    try {
      fileName = decodeURIComponent(utf[1])
    } catch {
      fileName = utf[1]
    }
  } else if (ascii && ascii[1]) {
    fileName = ascii[1]
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(url)
  return fileName
}

export async function fetchVisiblePages() {
  const res = await request.get('/portal/me/visible-pages')
  return unwrap(res.data, '加载权限失败')
}

export async function listMacroPacks() {
  const res = await request.get('/macro-inject/packs')
  return unwrap(res.data, '加载宏列表失败')
}

export async function injectMacro(file, packId, fallbackName) {
  const form = new FormData()
  form.append('file', file)
  form.append('packId', packId)
  const response = await axios.post(`${POI_BASE_URL}/macro-inject/inject`, form, {
    responseType: 'blob',
    timeout: INJECT_TIMEOUT_MS,
    withCredentials: AUTH_WITH_CREDENTIALS !== false,
    headers: authHeaders(),
    validateStatus: () => true
  })
  if (response.status === 401) {
    throw new Error('请先登录')
  }
  if (response.status === 403) {
    throw new Error(await readBlobError(response.data, '无权访问该页面'))
  }
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `注入宏失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '注入宏失败'))
  }
  return triggerBlobDownload(response.data, fallbackName, response.headers)
}
