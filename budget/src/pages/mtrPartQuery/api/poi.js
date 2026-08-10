import axios from 'axios'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = axios.create({
  baseURL: POI_BASE_URL,
  timeout: 120000
})

export function queryMtrParts(partNoList) {
  return poiRequest.post('/mtr-part/query', { partNoList })
}

export function downloadMtrPartTemplate() {
  return poiRequest.get('/mtr-part/template', { responseType: 'blob' })
}

export function importMtrPartExcel(file) {
  const formData = new FormData()
  formData.append('file', file)
  return poiRequest.post('/mtr-part/import-export', formData, {
    responseType: 'blob',
    timeout: 300000
  })
}

export function exportMtrPartResults(items) {
  return poiRequest.post('/mtr-part/export', items, {
    responseType: 'blob',
    timeout: 120000
  })
}
