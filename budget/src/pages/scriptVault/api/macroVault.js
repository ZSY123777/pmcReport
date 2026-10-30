/**
 * 宏 Excel 版本库 — 服务端存储（excel-app，单文件最大 50MB）
 */
import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const UPLOAD_TIMEOUT_MS = 600000

export const MACRO_VAULT_PREFIX = 'macro_vault__'
export const MAX_FILE_SIZE = 50 * 1024 * 1024

const request = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000
})

request.interceptors.response.use(
  (response) => response.data,
  (error) => Promise.reject(error)
)

function resolveDownloadBaseUrl() {
  const direct = process.env.VUE_APP_POI_DIRECT_URL
  if (direct) {
    return String(direct).replace(/\/$/, '')
  }
  if (process.env.NODE_ENV === 'development') {
    return 'http://localhost:8081/poi-api'
  }
  return POI_BASE_URL.replace(/\/$/, '')
}

export function docKeyFromItemId(itemId) {
  return `${MACRO_VAULT_PREFIX}${itemId}`
}

export function itemIdFromDocKey(docKey) {
  if (!docKey || !docKey.startsWith(MACRO_VAULT_PREFIX)) {
    return docKey || ''
  }
  return docKey.slice(MACRO_VAULT_PREFIX.length)
}

function unwrap(res) {
  if (!res || res.code !== 200) {
    throw new Error((res && res.message) || '请求失败')
  }
  return res.data
}

export async function listMacroVaultItems() {
  const res = await request.get('/excel-app/documents', {
    params: { prefix: MACRO_VAULT_PREFIX }
  })
  return unwrap(res)
}

export async function listVersionMetas(docKey) {
  const res = await request.get('/excel-app/documents/versions', {
    params: { docKey }
  })
  return unwrap(res)
}

export async function createMacroVaultItem({ itemId, name, file, operator }) {
  const docKey = docKeyFromItemId(itemId)
  const formData = new FormData()
  formData.append('file', file)
  const res = await axios.post(`${POI_BASE_URL}/excel-app/documents`, formData, {
    params: {
      docKey,
      remark: (name || '').trim(),
      createdBy: operator || undefined
    },
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: UPLOAD_TIMEOUT_MS
  })
  return unwrap(res.data)
}

export async function replaceMacroVaultItem({ docKey, file, operator }) {
  const formData = new FormData()
  formData.append('file', file)
  const res = await axios.put(
    `${POI_BASE_URL}/excel-app/documents/${encodeURIComponent(docKey)}/content`,
    formData,
    {
      params: { updatedBy: operator || undefined },
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: UPLOAD_TIMEOUT_MS
    }
  )
  return unwrap(res.data)
}

/**
 * 浏览器原生下载（大文件不走 axios blob）
 */
export function downloadMacroVaultFile(docKey, versionNo, fallbackName) {
  const base = resolveDownloadBaseUrl()
  const params = new URLSearchParams({ docKey })
  if (versionNo != null && versionNo > 0) {
    params.set('versionNo', String(versionNo))
  }
  const url = `${base}/excel-app/documents/download?${params.toString()}`
  const link = document.createElement('a')
  link.href = url
  link.rel = 'noopener'
  link.style.display = 'none'
  if (fallbackName) {
    link.download = fallbackName
  }
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
}
