import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const PVA_BASE_URL = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'

const pvaRequest = createAuthAxios({
  baseURL: PVA_BASE_URL,
  timeout: 600000
})

export function checkPvaHealth() {
  return pvaRequest.get('/health')
}

export function getPvaStats() {
  return pvaRequest.get('/stats')
}

export function getPvaCurrentVersion() {
  return pvaRequest.get('/current-version')
}

/** 锁板预览：可选 versionNo（YYYYMM），不传则检查各表 MAX 是否一致 */
export function previewQuarterlyLockBoard(versionNo) {
  const params = withMc({})
  if (versionNo) {
    params.versionNo = versionNo
  }
  return pvaRequest.get('/quarterly-report/lock-board/preview', { params })
}

/** 季度报告锁板：执行 PVA_QuarterlyReportSummary_BuildFromPva */
export function lockQuarterlyBoard(versionNo) {
  const params = withMc({})
  if (versionNo) {
    params.versionNo = versionNo
  }
  return pvaRequest.post('/quarterly-report/lock-board', null, {
    params,
    timeout: 1_800_000
  })
}

/** 项目分布规则：bucketLabel、topSort(1~5)、projectSummary、projectMerge（|| 分隔） */
export function getFeeProjectDistRules(budgetYear) {
  const params = withMc({ budgetYear })
  return pvaRequest.get('/quarterly-report/fee-project-dist-rules', { params })
}

export function saveFeeProjectDistRules(budgetYear, rows) {
  const params = withMc({ budgetYear })
  return pvaRequest.post('/quarterly-report/fee-project-dist-rules', rows, { params })
}

export function exportFeeProjectDistRules(budgetYear) {
  const params = withMc({ budgetYear })
  return pvaRequest.get('/quarterly-report/fee-project-dist-rules/export', {
    params,
    responseType: 'blob',
    timeout: 120000
  })
}

export function importFeeProjectDistRules(budgetYear, file) {
  const formData = new FormData()
  formData.append('file', file)
  const params = withMc({ budgetYear })
  return pvaRequest.post('/quarterly-report/fee-project-dist-rules/import', formData, {
    params,
    timeout: 120000,
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  })
}

export function importPvaExcel(tableKey, file) {
  const formData = new FormData()
  formData.append('file', file)
  return pvaRequest.post(`/import/${tableKey}`, formData, {
    params: withMc(),
    timeout: 600000,
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  })
}

export function downloadPvaTemplate(tableKey) {
  return pvaRequest.get(`/template/${tableKey}`, {
    params: withMc(),
    responseType: 'blob',
    timeout: 60000
  })
}

export function exportPvaTable(tableKey, versionNo) {
  const params = withMc({})
  if (versionNo) {
    params.versionNo = versionNo
  }
  return pvaRequest.get(`/export/${tableKey}`, {
    params,
    responseType: 'blob',
    timeout: 600000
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

export { saveBlob }
