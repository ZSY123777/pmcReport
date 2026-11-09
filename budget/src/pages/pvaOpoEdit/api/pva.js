import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function listOpoEdit(versionNo) {
  return request.get('/opo-edit', { params: withMc({ versionNo }) })
}

export function saveOpoEdit(versionNo, rowKey, fields) {
  return request.put('/opo-edit', { rowKey, ...fields }, { params: withMc({ versionNo }) })
}

export function importOpoEdit(versionNo, file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/opo-edit/import', form, {
    params: withMc({ versionNo }),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function exportOpoEdit(versionNo, rowKeys) {
  const params = withMc({ versionNo })
  if (Array.isArray(rowKeys) && rowKeys.length) {
    return request.post('/opo-edit/export', { rowKeys }, {
      params,
      responseType: 'blob'
    })
  }
  return request.get('/opo-edit/export', {
    params,
    responseType: 'blob'
  })
}

export function markAllOpoEdit(versionNo, rows) {
  const body = Array.isArray(rows) && rows.length ? rows : []
  return request.put('/opo-edit/mark-all', body, { params: withMc({ versionNo }) })
}

export function submitModifiedOpoEdit(versionNo, rows) {
  return request.put('/opo-edit/submit-modified', rows, { params: withMc({ versionNo }) })
}

export function getPvaStats() {
  return request.get('/stats')
}

export function listProjectList() {
  return request.get('/project-list', { params: withMc() })
}
