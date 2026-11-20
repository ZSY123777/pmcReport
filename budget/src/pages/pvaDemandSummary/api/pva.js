import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const pvaRequest = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function readPvaError(errOrRes) {
  if (!errOrRes) return '操作失败'
  if (errOrRes.data && typeof errOrRes.data === 'object') {
    return errOrRes.data.message || errOrRes.data.msg || '操作失败'
  }
  const res = errOrRes.response
  if (res?.data?.message) return res.data.message
  if (typeof errOrRes.message === 'string' && errOrRes.message) return errOrRes.message
  return '操作失败'
}

export function checkPvaHealth() {
  return pvaRequest.get('/health')
}

export function getDemandSummaryStats() {
  return pvaRequest.get('/demand-summary/stats')
}

function saveBlob(data, filename) {
  const url = URL.createObjectURL(data)
  const link = document.createElement('a')
  link.href = url
  link.download = filename
  link.click()
  URL.revokeObjectURL(url)
}

export async function downloadDemandSummaryTemplate() {
  const res = await pvaRequest.get('/demand-summary/template', {
    responseType: 'blob',
    timeout: 60000
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    const text = await blob.text()
    try {
      const json = JSON.parse(text)
      throw new Error(json.message || json.msg || text)
    } catch (e) {
      if (e instanceof Error && e.message && !e.message.startsWith('{')) throw e
      throw new Error(text || '下载模板失败')
    }
  }
  saveBlob(blob, 'RD需求汇总_上传模板.xlsx')
}

export async function exportDemandSummaryExcel() {
  const res = await pvaRequest.get('/demand-summary/export', {
    responseType: 'blob',
    timeout: 600000
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    const text = await blob.text()
    try {
      const json = JSON.parse(text)
      throw new Error(json.message || json.msg || text)
    } catch (e) {
      throw new Error(text || '导出失败')
    }
  }
  saveBlob(blob, 'RD需求汇总导出.xlsx')
}

export function importDemandSummaryExcel(file) {
  const formData = new FormData()
  formData.append('file', file)
  return pvaRequest.post('/demand-summary/import', formData, {
    params: withMc(),
    timeout: 600000,
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  })
}
