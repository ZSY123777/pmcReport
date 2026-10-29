import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from './mc'

const pvaRequest = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function getAutoFetchStatus() {
  return pvaRequest.get('/auto-fetch/status', { params: withMc() })
}

export function getAutoFetchHistory(sourceKey, limit = 30) {
  const params = withMc({ limit })
  if (sourceKey) params.sourceKey = sourceKey
  return pvaRequest.get('/auto-fetch/history', { params })
}

export function runAutoFetch(sourceKey) {
  return pvaRequest.post('/auto-fetch/run', null, {
    params: withMc({ sourceKey }),
    timeout: 600000
  })
}
