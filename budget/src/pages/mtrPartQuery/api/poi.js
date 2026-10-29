import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 120000
})

export function queryMtrParts(partNoList) {
  return poiRequest.post('/mtr-part/query', { partNoList })
}

export function downloadMtrPartTemplate() {
  return poiRequest.get('/mtr-part/template', { responseType: 'blob' })
}

async function readBlobError(blob) {
  try {
    const text = await blob.text()
    const json = JSON.parse(text)
    return json.message || json.msg || text
  } catch {
    return '导入失败，请确认使用 .xlsx 且在「料号」列填写了数据'
  }
}

export async function importMtrPartExcel(file) {
  const formData = new FormData()
  formData.append('file', file)
  const res = await poiRequest.post('/mtr-part/import-export', formData, {
    responseType: 'blob',
    timeout: 300000,
    validateStatus: () => true
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (res.status >= 400 || contentType.includes('application/json')) {
    throw new Error(await readBlobError(blob))
  }
  if (!blob || blob.size < 32) {
    throw new Error(await readBlobError(blob))
  }
  return res
}

export function exportMtrPartResults(items) {
  return poiRequest.post('/mtr-part/export', items, {
    responseType: 'blob',
    timeout: 120000
  })
}
