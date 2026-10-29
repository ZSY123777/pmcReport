import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

export function getPvaStats() {
  return request.get('/stats')
}

export function getReport(key, versionNo, limit) {
  return request.get(`/reports/${key}`, { params: withMc({ versionNo, limit }) })
}
