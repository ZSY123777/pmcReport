import { createAuthAxios } from '@fileVaultAuth'

const client = createAuthAxios({
  baseURL: process.env.VUE_APP_API_BASE_URL || '/poi-api',
  timeout: 120000
})

/**
 * 工单号 → FormID，后端优先读缓存，缺失时调 getOrderInfo.ashx 并落库
 * @param {{ orderNos: string[], cookies?: string }} payload
 */
export async function resolveWorkOrderMappings(payload) {
  const { data } = await client.post('/work-order/resolve', payload)
  if (data.code !== 200) {
    throw new Error(data.message || '工单号解析失败')
  }
  return data.data || []
}

export async function listWorkOrderMappings() {
  const { data } = await client.get('/work-order/mappings')
  if (data.code !== 200) {
    throw new Error(data.message || '读取缓存失败')
  }
  return data.data || []
}

export async function submitWorkOrderJob(payload) {
  const { data } = await client.post('/work-order/jobs/submit', payload)
  if (data.code !== 200) {
    throw new Error(data.message || '提交后台任务失败')
  }
  return data.data
}

export async function getWorkOrderJobDetail(jobId) {
  const { data } = await client.get(`/work-order/jobs/${encodeURIComponent(jobId)}`)
  if (data.code !== 200) {
    throw new Error(data.message || '读取任务详情失败')
  }
  return data.data
}

export async function listWorkOrderJobHistory(pageType, limit = 20) {
  const { data } = await client.get('/work-order/jobs/history', {
    params: { pageType, limit }
  })
  if (data.code !== 200) {
    throw new Error(data.message || '读取任务历史失败')
  }
  return data.data || []
}

export async function exportWorkOrderJobExcel(jobId, payload = {}) {
  const res = await client.post(
    `/work-order/jobs/${encodeURIComponent(jobId)}/excel`,
    payload,
    { responseType: 'blob', timeout: 180000 }
  )
  const type = String(res.headers['content-type'] || '')
  if (type.includes('application/json')) {
    const text = await new Blob([res.data]).text()
    let message = '导出失败'
    try {
      message = JSON.parse(text).message || message
    } catch (e) {
      /* ignore */
    }
    throw new Error(message)
  }
  if (!res.data || res.status >= 400) {
    throw new Error('导出失败')
  }
  return res
}
