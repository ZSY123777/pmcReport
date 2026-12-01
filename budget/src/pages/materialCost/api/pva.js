import { createAuthAxios } from '@fileVaultAuth'
import { withMc } from '../../pvaShared/mc'

const pvaRequest = createAuthAxios({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 600000
})

/** 分析汇总月份。只取 VersionNo，不扫各表行数。 */
export function getAnalysisSummaryVersions() {
  return pvaRequest.get('/analysis-summary-versions').then((res) => res.data)
}

/** 分析汇总-PDM。已算好的结果，打开时不再解析 Excel。 */
export function getAnalysisSummary(versionNo) {
  return pvaRequest.get('/reports/analysisSummary', {
    params: withMc({ versionNo, limit: 20000 })
  }).then((res) => res.data)
}

/** 某一版的全部行。 */
export function getRdConsumeRows(versionNo) {
  return pvaRequest.get('/rd-consume/rows', { params: { versionNo } }).then((res) => res.data)
}
