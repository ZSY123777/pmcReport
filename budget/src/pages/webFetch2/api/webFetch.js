import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const client = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 120000
})

/**
 * @param {{ url: string, method?: string, cookies?: string, headers?: Record<string, string>, body?: string, userAgent?: string }} payload
 */
export async function fetchWebPage(payload) {
  const { data } = await client.post('/web-fetch/fetch', payload)
  if (data.code !== 200) {
    throw new Error(data.message || '抓取失败')
  }
  return data.data
}
