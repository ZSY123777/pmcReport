import axios from 'axios'
import { withMc } from '../../pvaShared/mc'

const pvaRequest = axios.create({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

/** 从 axios 响应或 Error 中取出后端 message（含 code=500 但 HTTP 200 的情况） */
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

export function getBnStats() {
  return pvaRequest.get('/bottleneck-detail/stats', { params: withMc() })
}

export function getBnScope() {
  return pvaRequest.get('/bottleneck-detail/scope', { params: withMc() })
}

export function importBnExcel(file) {
  const formData = new FormData()
  formData.append('file', file)
  return pvaRequest.post('/bottleneck-detail/import', formData, {
    params: withMc(),
    timeout: 600000,
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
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

async function readBlobError(blob) {
  try {
    const text = await blob.text()
    const json = JSON.parse(text)
    return json.message || json.msg || text
  } catch (e) {
    return '导出失败'
  }
}

export async function exportBnExcel() {
  const res = await pvaRequest.get('/bottleneck-detail/export', {
    params: withMc(),
    responseType: 'blob',
    timeout: 600000
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    throw new Error(await readBlobError(blob))
  }
  if (blob.size < 4096) {
    const head = await blob.slice(0, 1).text()
    if (head === '{') {
      throw new Error(await readBlobError(blob))
    }
  }
  saveBlob(blob, '瓶颈明细导出.xlsx')
}
