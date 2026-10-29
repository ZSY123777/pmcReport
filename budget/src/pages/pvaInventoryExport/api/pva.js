import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 1200000
})

export function exportInventoryReport(versionNo) {
  return request.get('/inventory-export', {
    params: withMc({ versionNo }),
    responseType: 'blob'
  })
}

export function importInventoryReport(versionNo, file) {
  const form = new FormData()
  form.append('file', file)
  return request.post('/inventory-export/import', form, {
    params: withMc({ versionNo }),
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function getPvaStats() {
  return request.get('/stats')
}
