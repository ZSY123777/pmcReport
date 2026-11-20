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

/**
 * @param {string} versionNo
 * @param {{ columnFilters?: object, keyword?: string, rowKeys?: string[] }|null} subset
 */
export function exportInventoryEdit(versionNo, subset) {
  const params = withMc({ versionNo })
  if (subset && typeof subset === 'object') {
    const columnFilters = subset.columnFilters || {}
    const keyword = subset.keyword || ''
    const hasCol = Object.keys(columnFilters).length > 0
    const hasKw = !!String(keyword).trim()
    const rowKeys = subset.rowKeys
    const hasKeys = Array.isArray(rowKeys) && rowKeys.length
    const displayRows = subset.displayRows
    const hasDisplay = Array.isArray(displayRows) && displayRows.length > 0
    if (hasDisplay || hasCol || hasKw || hasKeys) {
      return request.post('/inventory-edit/export', {
        displayRows: hasDisplay ? displayRows : undefined,
        columnFilters: hasCol ? columnFilters : undefined,
        keyword: hasKw ? keyword : undefined,
        rowKeys: hasKeys ? rowKeys : undefined
      }, {
        params,
        responseType: 'blob'
      })
    }
  }
  return request.get('/inventory-edit/export', {
    params,
    responseType: 'blob'
  })
}

export function markAllInventoryEdit(versionNo, rows) {
  const body = Array.isArray(rows) && rows.length ? rows : []
  return request.put('/inventory-edit/mark-all', body, { params: withMc({ versionNo }) })
}

export function submitModifiedInventoryEdit(versionNo, rows) {
  return request.put('/inventory-edit/submit-modified', rows, { params: withMc({ versionNo }) })
}

export function getPvaStats() {
  return request.get('/stats')
}

export function listProjectList(options = {}) {
  return request.get('/project-list', {
    params: withMc(),
    skipAuthExpire: !!options.skipAuthExpire
  })
}
