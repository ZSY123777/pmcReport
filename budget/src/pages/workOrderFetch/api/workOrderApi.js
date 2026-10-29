import { createAuthAxios } from '@fileVaultAuth'

const client = createAuthAxios({
  baseURL: process.env.VUE_APP_API_BASE_URL || '/poi-api',
  timeout: 120000
})

export async function proxyFetch({ url, method = 'POST', cookies, body, headers, userAgent }) {
  const { data } = await client.post('/web-fetch/fetch', {
    url,
    method,
    cookies,
    body: method === 'GET' ? '' : body,
    userAgent,
    headers: headers || {}
  })
  if (data.code !== 200) {
    throw new Error(data.message || '请求失败')
  }
  return data.data
}

export async function postWorkOrderApi(payload) {
  return proxyFetch({ ...payload, method: 'POST' })
}

export async function getPageForSession(payload) {
  return proxyFetch({
    ...payload,
    method: 'GET',
    body: '',
    headers: {
      Accept: 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
      ...(payload.headers || {})
    }
  })
}
