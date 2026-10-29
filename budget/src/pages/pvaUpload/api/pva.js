import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const PVA_BASE_URL = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'

const pvaRequest = createAuthAxios({
  baseURL: PVA_BASE_URL,
  timeout: 600000
})

export function checkPvaHealth() {
  return pvaRequest.get('/health')
}

export function getPvaStats() {
  return pvaRequest.get('/stats')
}

export function getPvaCurrentVersion() {
  return pvaRequest.get('/current-version')
}

export function importPvaExcel(tableKey, file) {
  const formData = new FormData()
  formData.append('file', file)
  return pvaRequest.post(`/import/${tableKey}`, formData, {
    params: withMc(),
    timeout: 600000,
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  })
}

export function downloadPvaTemplate(tableKey) {
  return pvaRequest.get(`/template/${tableKey}`, {
    params: withMc(),
    responseType: 'blob',
    timeout: 60000
  })
}

export function exportPvaTable(tableKey, versionNo) {
  const params = withMc({})
  if (versionNo) {
    params.versionNo = versionNo
  }
  return pvaRequest.get(`/export/${tableKey}`, {
    params,
    responseType: 'blob',
    timeout: 600000
  })
}

function saveBlob(data, filename) {
  const url = URL.createObjectURL(data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

export { saveBlob }
