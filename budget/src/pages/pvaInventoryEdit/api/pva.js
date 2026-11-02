import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function listInventoryEdit(versionNo) {
  return request.get('/inventory-edit', { params: withMc({ versionNo }) })
}

export function saveInventoryEdit(versionNo, rowKey, fields) {
  return request.put('/inventory-edit', { rowKey, ...fields }, { params: withMc({ versionNo }) })
}

export function importInventoryEdit(versionNo, file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/inventory-edit/import', form, {
    params: withMc({ versionNo }),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function exportInventoryEdit(versionNo, rowKeys) {
  const params = withMc({ versionNo })
  if (Array.isArray(rowKeys) && rowKeys.length) {
    return request.post('/inventory-edit/export', { rowKeys }, {
      params,
      responseType: 'blob'
    })
  }
  return request.get('/inventory-edit/export', {
    params,
    responseType: 'blob'
  })
}

export function markAllInventoryEdit(versionNo, rows) {
  return request.put('/inventory-edit/mark-all', rows || null, { params: withMc({ versionNo }) })
}

export function getPvaStats() {
  return request.get('/stats')
}

export function listProjectList() {
  return request.get('/project-list', { params: withMc() })
}
