import { createAuthAxios } from '../../../modules/fileVaultAuth/createAuthAxios'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 180000
})

export function readError (errOrRes) {
  const body = errOrRes?.response?.data ?? errOrRes?.data ?? errOrRes
  if (body && typeof body === 'object' && body.message) return String(body.message)
  return errOrRes?.message || '请求失败'
}

export function fetchMatrix () {
  return request.get('/arrival-plan-bitable/matrix', { params: withMc() })
}

/** 手工全量提取（等同定时任务逻辑） */
export function syncNow () {
  return request.post('/arrival-plan-bitable/sync', null, { params: withMc(), timeout: 300000 })
}

export function fetchStatus () {
  return request.get('/arrival-plan-bitable/status', { params: withMc() })
}

export function exportXlsx () {
  return request.get('/arrival-plan-bitable/export-xlsx', {
    params: withMc(),
    responseType: 'blob',
    timeout: 300000
  })
}