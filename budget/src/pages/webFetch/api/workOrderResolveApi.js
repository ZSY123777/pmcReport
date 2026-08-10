import axios from 'axios'

const client = axios.create({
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
