/**

 * 文件库 — 专用表 file_vault_*（单文件大小仅受 Spring/SQL Server 限制）

 */

import axios from 'axios'

import { clearAuth, AUTH_WITH_CREDENTIALS } from '@fileVaultAuth'
import { formatApiError } from '@fileVaultAuth'



export const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const UPLOAD_TIMEOUT_MS = 3600000



export const UNCATEGORIZED_ID = 0

export const UNCATEGORIZED_NAME = '未分类'



const request = axios.create({

  baseURL: POI_BASE_URL,

  timeout: 120000,

  withCredentials: true

})



request.interceptors.request.use((config) => config)



request.interceptors.response.use(

  (response) => response.data,

  (error) => {

    if (error.response?.status === 401) {
      clearAuth()
      const onFileVault = window.location.pathname.includes('/fileVault') || window.location.pathname === '/'
      if (onFileVault) {
        window.location.reload()
      } else {
        window.location.href = '/fileVault/'
      }
    }

    return Promise.reject(error)

  }

)



function withAuth(config = {}) {

  return {

    ...config,

    ...AUTH_WITH_CREDENTIALS,

    headers: { ...(config.headers || {}) }

  }

}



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



export function unwrap(res) {

  if (!res || res.code !== 200) {

    throw new Error(formatApiError({ message: res?.message }, '请求失败'))

  }

  return res.data

}



/** @returns {{ uncategorized, myCreated, sharedWithMe }} */
export async function listCategoryTabs() {

  const res = await request.get('/file-vault/categories')

  return unwrap(res)

}



export async function createCategory(name) {

  const res = await request.post('/file-vault/categories', null, {

    params: { name }

  })

  return unwrap(res)

}



export async function deleteCategory(categoryId) {

  const res = await request.post(`/file-vault/categories/${categoryId}/delete`)

  unwrap(res)

}



export async function renameCategory(categoryId, name) {

  const res = await request.post(`/file-vault/categories/${categoryId}/rename`, null, {

    params: { name }

  })

  return unwrap(res)

}



export async function reorderCategories(orderedCategoryIds) {

  const res = await request.post('/file-vault/categories/reorder', orderedCategoryIds || [])

  unwrap(res)

}



export async function fetchCategoryAcl(categoryId) {

  const res = await request.get(`/file-vault/categories/${categoryId}/acl`)

  return unwrap(res)

}



export async function saveCategoryAcl(categoryId, entries) {

  const res = await request.post(`/file-vault/categories/${categoryId}/acl`, entries)

  unwrap(res)

}



export async function listUserOptions() {

  const res = await request.get('/file-vault/users')

  return unwrap(res)

}



export async function listItems({ categoryId, uncategorized, keyword, pageNum = 1, pageSize = 50 }) {

  const params = { pageNum, pageSize }

  if (keyword && String(keyword).trim()) {

    params.keyword = String(keyword).trim()

  }

  if (uncategorized) {

    params.uncategorized = true

  } else if (categoryId != null && categoryId > 0) {

    params.categoryId = categoryId

  }

  const res = await request.get('/file-vault/items', { params })

  return unwrap(res)

}



export async function uploadNewItem({ file, categoryId, remark, operator }) {

  const formData = new FormData()

  formData.append('file', file)

  const params = {
    remark: remark ?? '',
    operator: operator || undefined
  }

  if (categoryId != null && categoryId > 0) {

    params.categoryId = categoryId

  }

  const res = await axios.post(`${POI_BASE_URL}/file-vault/items`, formData, withAuth({

    params,

    headers: { 'Content-Type': 'multipart/form-data' },

    timeout: UPLOAD_TIMEOUT_MS

  }))

  return unwrap(res.data)

}



export async function replaceItemContent({ itemId, file, remark, operator }) {

  const formData = new FormData()

  formData.append('file', file)

  const res = await axios.put(`${POI_BASE_URL}/file-vault/items/${itemId}/content`, formData, withAuth({

    params: {
      remark: remark ?? '',
      operator: operator || undefined
    },

    headers: { 'Content-Type': 'multipart/form-data' },

    timeout: UPLOAD_TIMEOUT_MS

  }))

  return unwrap(res.data)

}



export async function updateItemMeta({ itemId, categoryId, uncategorized, remark }) {

  const params = { remark: remark ?? '' }

  if (uncategorized) {

    params.uncategorized = true

  } else if (categoryId != null && categoryId > 0) {

    params.categoryId = categoryId

  }

  const res = await request.post(`/file-vault/items/${itemId}/meta`, null, { params })

  return unwrap(res)

}



export async function copyItem({ itemId, targetCategoryId, remark, operator }) {

  const res = await request.post(`/file-vault/items/${itemId}/copy`, null, {

    params: {
      targetCategoryId,
      remark: remark ?? '',
      operator: operator || undefined
    }

  })

  return unwrap(res)

}



export async function deleteItem(itemId) {
  const res = await request.post(`/file-vault/items/${itemId}/delete`)
  unwrap(res)
}

export async function listTrashItems({ keyword, pageNum = 1, pageSize = 50 }) {
  const params = { pageNum, pageSize }
  if (keyword && String(keyword).trim()) {
    params.keyword = String(keyword).trim()
  }
  const res = await request.get('/file-vault/trash', { params })
  return unwrap(res)
}

export async function restoreTrashItem(itemId) {
  const res = await request.post(`/file-vault/trash/${itemId}/restore`)
  return unwrap(res)
}

export async function purgeTrashItem(itemId) {
  const res = await request.post(`/file-vault/trash/${itemId}/purge`)
  unwrap(res)
}

export async function listAuditLogs({ keyword, pageNum = 1, pageSize = 50 }) {
  const params = { pageNum, pageSize }
  if (keyword && String(keyword).trim()) {
    params.keyword = String(keyword).trim()
  }
  const res = await request.get('/file-vault/audit-logs', { params })
  return unwrap(res)
}



export async function listItemVersions(itemId) {

  const res = await request.get(`/file-vault/items/${itemId}/versions`)

  return unwrap(res)

}



export async function rollbackItemVersion(itemId, versionNo) {

  const res = await request.post(`/file-vault/items/${itemId}/versions/${versionNo}/rollback`)

  return unwrap(res)

}



export function downloadItem(itemId, versionNo, fallbackName) {

  const base = resolveDownloadBaseUrl()

  const params = new URLSearchParams()

  if (versionNo != null && versionNo > 0) {

    params.set('versionNo', String(versionNo))

  }

  const qs = params.toString()

  const url = `${base}/file-vault/items/${itemId}/download${qs ? `?${qs}` : ''}`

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

