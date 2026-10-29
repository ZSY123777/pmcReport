import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const request = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 120000
})

export function listProjectList() {
  return request.get('/project-list', { params: withMc() })
}

export function saveProjectList(projectNo, fields) {
  return request.put('/project-list', { projectNo, ...fields }, { params: withMc() })
}

export function markAllProjectList(rows) {
  return request.put('/project-list/mark-all', rows && rows.length ? rows : null, { params: withMc() })
}
