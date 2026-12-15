import { createAuthAxios } from '@fileVaultAuth'
import axios from 'axios'
import {
  AUTH_WITH_CREDENTIALS,
  formatApiError,
  attachAuthRequest,
  watchAuthAlign,
  notifyAuthExpired,
  authHeaders,
  isCurrentSessionRejected
} from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const POI_DEFAULT_TIMEOUT_MS = 60000
const POI_INTEGRATE_TIMEOUT_MS = 600000
// 生成要写完约 18 万个公式格，10 分钟不够，页面会先断开
const POI_EXPORT_FINAL_TIMEOUT_MS = 20 * 60 * 1000
const POI_HEALTH_TIMEOUT_MS = 15000

export const MPS_CATEGORY_PUBLIC = 'model_prod_sales_public'
export const MPS_CATEGORY_MASTER = 'model_prod_sales_master'
export const MPS_CATEGORY_PERSONAL = 'model_prod_sales_personal'
export const MPS_CATEGORY_PERSONAL_BUNDLE = 'model_prod_sales_personal_bundle'
export const MPS_CATEGORY_FORMULA = 'model_prod_sales_formula'
export const MPS_CATEGORY_DATA = 'model_prod_sales_data'
export const MPS_CATEGORY_EDITED = 'model_prod_sales_edited'
export const MPS_CATEGORY_ROLLUP = 'model_prod_sales_rollup'
export const MPS_CATEGORY_CONFIRMED = 'model_prod_sales_confirmed'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: POI_DEFAULT_TIMEOUT_MS,
  withCredentials: true,
  headers: {
    'Content-Type': 'application/json'
  }
})

function rejectUnauthorized(response) {
  if (response.status !== 401) return
  const headers = authHeaders()
  const error = { response: { status: 401, config: { headers } }, config: { headers } }
  if (isCurrentSessionRejected(error)) notifyAuthExpired()
  throw new Error('登录已失效，请重新登录')
}

poiRequest.interceptors.request.use(config => attachAuthRequest(config))
watchAuthAlign(poiRequest)

poiRequest.interceptors.response.use(
  response => {
    const data = response.data
    if (data && data.code && data.code !== 200 && data.code !== 0) {
      const error = new Error(data.message || data.msg || '请求失败')
      error.response = response
      return Promise.reject(error)
    }
    return data
  },
  error => {
    if (error?.response?.status === 401) {
      error.message = error?.response?.data?.message || '登录已失效，请重新登录'
    } else {
      error.message = formatApiError(error, error.message || '请求失败')
    }
    return Promise.reject(error)
  }
)

export async function checkPoiServiceHealth() {
  try {
    const client = createAuthAxios({
      baseURL: POI_BASE_URL,
      timeout: POI_HEALTH_TIMEOUT_MS,
      withCredentials: true
    })
    const res = await client.get('/test/health', AUTH_WITH_CREDENTIALS)
    return !!(res.data && res.data.code === 200)
  } catch {
    return false
  }
}

function buildYearsParams(options = {}) {
  const params = new URLSearchParams()
  params.set('mode', options.mode || 'formula')
  if (options.years) {
    params.set('years', options.years)
  }
  return params
}

function postMultipart(path, file, extraFields = {}) {
  const formData = new FormData()
  formData.append('file', file)
  Object.entries(extraFields || {}).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') {
      formData.append(key, value)
    }
  })
  return poiRequest.post(path, formData, {
    timeout: POI_INTEGRATE_TIMEOUT_MS,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

export function uploadModelProdSalesPublic(file, sheetName) {
  return postMultipart('/model-prod-sales/public/upload', file, { sheetName })
}

export function uploadModelProdSalesMaster(file) {
  return postMultipart('/model-prod-sales/master/upload', file)
}

export function uploadModelProdSalesMine(file, period, acceptHeaderMismatch = false, overwriteFileId = null) {
  const fields = { period }
  if (acceptHeaderMismatch) {
    fields.acceptHeaderMismatch = 'true'
  }
  if (overwriteFileId != null && overwriteFileId !== '') {
    fields.overwriteFileId = String(overwriteFileId)
  }
  return postMultipart('/model-prod-sales/mine/upload', file, fields)
}

export function getModelProdSalesMineOverwriteHistory(fileId) {
  const params = new URLSearchParams()
  params.set('fileId', String(fileId))
  return poiRequest.get(`/model-prod-sales/mine/overwrite-history?${params.toString()}`)
}

export function integrateModelProdSalesPeriod(period, acceptStandardHeader = false, fileIds = []) {
  const params = new URLSearchParams()
  params.set('period', period)
  if (acceptStandardHeader) {
    params.set('acceptStandardHeader', 'true')
  }
  if (Array.isArray(fileIds)) {
    fileIds.forEach(id => {
      if (id != null && id !== '') params.append('fileIds', String(id))
    })
  }
  return poiRequest.post(`/model-prod-sales/mine/integrate-period?${params.toString()}`, null, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export async function rollModelProdSalesMineNextMonth(fileId, fallbackName) {
  const params = new URLSearchParams()
  params.set('fileId', String(fileId))
  const fallback = (fallbackName && String(fallbackName).trim()) || `项目_未知.xlsx`
  const response = await axios.post(
    `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/mine/roll-next-month?${params.toString()}`,
    null,
    {
      responseType: 'blob',
      timeout: POI_INTEGRATE_TIMEOUT_MS,
      withCredentials: true,
      headers: authHeaders(),
      validateStatus: () => true
    }
  )
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `生成下月失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '生成下月失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

/** 生成产销表 / 手改 Excel：滚动下月异步入库（公式/数据→直接生成区，手改→手改区；挂起到真正完成） */
export function rollModelProdSalesFinalNextMonth(fileId) {
  const params = new URLSearchParams()
  params.set('fileId', String(fileId))
  return poiRequest.post(`/model-prod-sales/export/roll-next-month?${params.toString()}`, null, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function getModelProdSalesPublicSheets() {
  return poiRequest.get('/model-prod-sales/public/latest')
}

/** 六步表头弹窗：列号 / 表头 / 分行|合并 / 隐藏|组合（读库） */
export function getModelProdSalesHeaderMeta(step, period) {
  const params = new URLSearchParams()
  params.set('step', step || '')
  if (period) params.set('period', period)
  return poiRequest.get(`/model-prod-sales/header-meta?${params.toString()}`)
}

/** 保存表头配置：表头名，以及固定列从左到右的 id 顺序 */
export function saveModelProdSalesHeaderMeta(edits, order) {
  return poiRequest.post('/model-prod-sales/header-meta/save', {
    edits: edits || [],
    order: order || []
  })
}

/** 产销厂别配置（只读查询） */
export function getModelProdSalesPlantConfig() {
  return poiRequest.get('/model-prod-sales/plant-config')
}

/** 保存产销厂别和排序映射（管理用户） */
export function saveModelProdSalesPlantConfig(plantCodes, sortRows, plantRows, topGroupLabels, topDeptNames, topDeptLabels, topDeptLabelSets) {
  const body = {
    plantCodes: plantCodes || [],
    plantRows: plantRows || [],
    sortRows: sortRows || [],
    topGroupLabels: topGroupLabels || [],
    topDeptNames: topDeptNames || [],
    topDeptLabels: topDeptLabels || []
  }
  if (topDeptLabelSets) body.topDeptLabelSets = topDeptLabelSets
  return poiRequest.post('/model-prod-sales/plant-config/save', body)
}

export function getModelProdSalesMasterLatest() {
  return poiRequest.get('/model-prod-sales/master/latest')
}

export function getModelProdSalesMasterList() {
  return poiRequest.get('/model-prod-sales/master/list')
}

export function getModelProdSalesMasterGrid() {
  return poiRequest.get('/model-prod-sales/master/rows')
}

export function saveModelProdSalesMasterGrid(rows) {
  return poiRequest.post('/model-prod-sales/master/rows', { rows: rows || [] })
}

export function getMyProjectSuites(versionId) {
  const params = new URLSearchParams()
  if (versionId) params.set('versionId', String(versionId))
  const q = params.toString()
  return poiRequest.get(`/model-prod-sales/my-suites${q ? `?${q}` : ''}`)
}

export function saveMyProjectSuites(suites, versionId) {
  return poiRequest.post('/model-prod-sales/my-suites', {
    suites: suites || [],
    versionId: versionId || null
  })
}

export function syncMyProjectSuites(fileId) {
  return poiRequest.post('/model-prod-sales/my-suites/sync', { fileId }, { timeout: 120000 })
}

export function restoreMyProjectSuites(versionId) {
  return poiRequest.post('/model-prod-sales/my-suites/restore', { versionId })
}

export function deleteMyProjectSuites(versionId) {
  return poiRequest.post('/model-prod-sales/my-suites/delete', { versionId })
}

export function getCapacityVersions(versionId) {
  const params = new URLSearchParams()
  if (versionId) params.set('versionId', String(versionId))
  const q = params.toString()
  return poiRequest.get(`/model-prod-sales/capacity${q ? `?${q}` : ''}`)
}

export function uploadCapacityWorkbook(file) {
  const form = new FormData()
  form.append('file', file)
  return poiRequest.post('/model-prod-sales/capacity/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function restoreCapacityVersion(versionId) {
  return poiRequest.post('/model-prod-sales/capacity/restore', { versionId })
}

export function deleteCapacityVersion(versionId) {
  return poiRequest.post('/model-prod-sales/capacity/delete', { versionId })
}

export function saveCapacityVersion(versionId, rows) {
  return poiRequest.post('/model-prod-sales/capacity/save', {
    versionId,
    rows: rows || []
  })
}

export function compareCapacityVersion(fileId, versionId) {
  return poiRequest.post('/model-prod-sales/capacity/compare', { fileId, versionId }, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function applyCapacityVersion(fileId, versionId) {
  return poiRequest.post('/model-prod-sales/capacity/apply', { fileId, versionId }, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function readMyProjectSuites(fileId) {
  return poiRequest.post('/model-prod-sales/my-suites/read', { fileId })
}

export async function fetchMySuiteWorkbookBlob({ versionId, empty, period } = {}) {
  const params = new URLSearchParams()
  if (versionId) params.set('versionId', String(versionId))
  if (empty) params.set('empty', 'true')
  if (period) params.set('period', period)
  const response = await axios.get(
    `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/my-suites/workbook?${params.toString()}`,
    {
      responseType: 'blob',
      timeout: POI_DEFAULT_TIMEOUT_MS,
      withCredentials: true,
      headers: authHeaders(),
      validateStatus: () => true
    }
  )
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `导出项目信息失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '导出项目信息失败'))
  }
  return response.data
}

export function importMySuiteWorkbook(file, versionId) {
  const form = new FormData()
  form.append('file', file)
  if (versionId != null && versionId !== '') {
    form.append('versionId', String(versionId))
  }
  return poiRequest.post('/model-prod-sales/my-suites/import', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 120000
  })
}

export async function downloadProjectInfoSheet(period, suites) {
  const fallback = '项目信息.xlsm'
  const response = await axios.post(`${POI_BASE_URL}/model-prod-sales/my-suites/download`, {
    period: period || '',
    suites: suites || []
  }, {
    responseType: 'blob',
    timeout: POI_DEFAULT_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `下载项目信息失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '下载项目信息失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

export function saveFileProjectSuites(fileId, suites) {
  return poiRequest.post('/model-prod-sales/my-suites/edit-file', {
    fileId,
    suites: suites || []
  }, { timeout: 120000 })
}

export function applyMyProjectSuites(fileIds) {
  return poiRequest.post('/model-prod-sales/my-suites/apply', { fileIds: fileIds || [] }, { timeout: 120000 })
}

export function getModelProdSalesMineLatest() {
  return poiRequest.get('/model-prod-sales/mine/latest')
}

export function getModelProdSalesMineList(period) {
  const params = new URLSearchParams()
  if (period) params.set('period', period)
  const q = params.toString()
  return poiRequest.get(`/model-prod-sales/mine/list${q ? `?${q}` : ''}`)
}

export function getModelProdSalesPeriodOverview(period) {
  const params = new URLSearchParams()
  params.set('period', period)
  return poiRequest.get(`/model-prod-sales/mine/period-overview?${params.toString()}`)
}

export function getModelProdSalesPersonalBundles() {
  return poiRequest.get('/model-prod-sales/mine/bundles')
}

/** 四步轻量修订指纹（不含明细）；轮询比对后按需刷新对应步骤 */
export function getModelProdSalesPageRevision(period) {
  const params = new URLSearchParams()
  if (period) params.set('period', period)
  const q = params.toString()
  return poiRequest.get(`/model-prod-sales/page-revision${q ? `?${q}` : ''}`, {
    timeout: POI_HEALTH_TIMEOUT_MS
  })
}

export function exportModelProdSalesFinal(options = {}) {
  const params = new URLSearchParams()
  params.set('mode', options.mode || 'formula')
  if (options.bundleFileId != null && options.bundleFileId !== '') {
    params.set('bundleFileId', String(options.bundleFileId))
  }
  return poiRequest.post(`/model-prod-sales/export-final?${params.toString()}`, null, {
    timeout: POI_EXPORT_FINAL_TIMEOUT_MS
  })
}

/** 生成产销表是否有人正在生成（用于页面提示占用用户） */
export function getModelProdSalesFinalGenerateStatus() {
  return poiRequest.get('/model-prod-sales/export-final/status', {
    timeout: POI_HEALTH_TIMEOUT_MS
  })
}

export function clearModelProdSalesIntegrateHistory() {
  return poiRequest.delete('/model-prod-sales/history')
}

export function deleteModelProdSalesFile(fileId) {
  return poiRequest.delete(`/model-prod-sales/file/${fileId}`)
}

export function getModelProdSalesIntegrateHistory() {
  return poiRequest.get('/model-prod-sales/history')
}

export function getModelProdSalesRollupSources(period) {
  const params = new URLSearchParams()
  params.set('period', period || '')
  return poiRequest.get(`/model-prod-sales/rollup-sources?${params.toString()}`)
}

export function getModelProdSalesConfirmCandidates(period) {
  const params = new URLSearchParams()
  params.set('period', period || '')
  return poiRequest.get(`/model-prod-sales/confirm-candidates?${params.toString()}`)
}

export function getModelProdSalesConfirmedMe(period) {
  const params = new URLSearchParams()
  params.set('period', period || '')
  return poiRequest.get(`/model-prod-sales/confirmed-me?${params.toString()}`)
}

export function confirmModelProdSales(fileId) {
  const params = new URLSearchParams()
  params.set('fileId', String(fileId))
  return poiRequest.post(`/model-prod-sales/confirm?${params.toString()}`, null, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function unconfirmModelProdSales(period) {
  const params = new URLSearchParams()
  params.set('period', period || '')
  return poiRequest.post(`/model-prod-sales/unconfirm?${params.toString()}`)
}

export function uploadModelProdSalesRollupSource(file, period, acceptBnDpWarning = false) {
  const form = new FormData()
  form.append('file', file)
  form.append('period', period || '')
  if (acceptBnDpWarning) {
    form.append('acceptBnDpWarning', 'true')
  }
  return poiRequest.post('/model-prod-sales/upload-rollup-source', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function uploadFinalRollup(file, period) {
  const form = new FormData()
  form.append('file', file)
  form.append('period', period || '')
  return poiRequest.post('/model-prod-sales/rollup/upload', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function splitFinalRollup(fileId) {
  return poiRequest.post('/model-prod-sales/rollup/split', { fileId }, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function listRollupSplitPeople(fileId) {
  return poiRequest.get('/model-prod-sales/rollup/split-people', {
    params: { fileId },
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

/** 外部 Excel 注入当前宏后下载。服务端不入库。 */
export async function injectRefreshMacro(file, fallbackName) {
  const fallback = (fallbackName && String(fallbackName).trim()) || '产销.xlsm'
  const form = new FormData()
  form.append('file', file)
  const response = await axios.post(`${POI_BASE_URL}/model-prod-sales/macro/inject`, form, {
    responseType: 'blob',
    timeout: POI_INTEGRATE_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `注入宏失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '注入宏失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

export async function downloadRollupSplit(fileId, pc, fallbackName) {
  const fallback = (fallbackName && String(fallbackName).trim()) || `拆分_${pc || ''}.xlsm`
  const response = await axios.get(`${POI_BASE_URL}/model-prod-sales/rollup/split-download`, {
    params: { fileId, pc },
    responseType: 'blob',
    timeout: POI_INTEGRATE_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `拆分失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '拆分失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

export async function downloadRollupSplitAll(fileId, fallbackName) {
  const fallback = (fallbackName && String(fallbackName).trim()) || '拆分_全部.zip'
  const response = await axios.get(`${POI_BASE_URL}/model-prod-sales/rollup/split-download-all`, {
    params: { fileId },
    responseType: 'blob',
    timeout: POI_EXPORT_FINAL_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `拆分失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '拆分失败'))
  }
  const downloaded = triggerBlobDownload(response.data, fallback, response.headers)
  return {
    ...downloaded,
    warning: parseMpsWarningHeader(response.headers)
  }
}

export function rollupModelProdSales(period, fileIds = [], mode = 'formula') {
  const params = new URLSearchParams()
  params.set('period', period || '')
  params.set('mode', mode === 'data' ? 'data' : 'formula')
  ;(fileIds || []).forEach(id => {
    if (id != null && id !== '') params.append('fileIds', String(id))
  })
  return poiRequest.post(`/model-prod-sales/rollup?${params.toString()}`, null, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

/** 当前用户是否机种产销管理用户（门户「产销汇总（管理）」pageKey；超管恒 true） */
export function getModelProdSalesPageManagerMe() {
  return poiRequest.get('/model-prod-sales/managers/me')
}

export function getModelProdSalesRollupHistory(period) {
  const params = new URLSearchParams()
  if (period) params.set('period', period)
  const q = params.toString()
  return poiRequest.get(`/model-prod-sales/rollup-history${q ? `?${q}` : ''}`)
}

export function modelProdSalesModeLabel(category) {
  if (category === MPS_CATEGORY_DATA) return '生成产销'
  if (category === MPS_CATEGORY_FORMULA) return '生成产销'
  if (category === MPS_CATEGORY_EDITED) return '手改上传'
  if (category === MPS_CATEGORY_ROLLUP) return '产销汇总'
  if (category === MPS_CATEGORY_PUBLIC) return '公共区'
  if (category === MPS_CATEGORY_MASTER) return '项目信息模板'
  if (category === MPS_CATEGORY_PERSONAL) return '个人产销数据'
  if (category === MPS_CATEGORY_PERSONAL_BUNDLE) return '月集成'
  return '—'
}

export function resolveModelProdSalesDownloadUrl(fileId) {
  return `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/download/${fileId}`
}

export function resolveModelProdSalesPublicTemplateUrl(sheetName) {
  const q = encodeURIComponent(sheetName || '')
  return `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/public/template?sheetName=${q}`
}

export function resolveModelProdSalesMasterTemplateUrl() {
  return `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/master/template`
}

export function resolveModelProdSalesMasterDateTemplateUrl(years, fileId, period, headerOnly, aggregateAll, suiteVersionId) {
  const params = new URLSearchParams()
  if (years) params.set('years', years)
  if (suiteVersionId != null && suiteVersionId !== '') {
    params.set('suiteVersionId', String(suiteVersionId))
  } else if (fileId != null && fileId !== '') {
    params.set('fileId', String(fileId))
  }
  if (period) params.set('period', period)
  if (headerOnly) params.set('headerOnly', 'true')
  if (aggregateAll) params.set('aggregateAll', 'true')
  const q = params.toString()
  return `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/master/date-template${q ? `?${q}` : ''}`
}

export async function downloadModelProdSalesFile(fileId, fallbackName) {
  const fallback = (fallbackName && String(fallbackName).trim()) || `产销数据表.xlsx`
  const response = await axios.get(resolveModelProdSalesDownloadUrl(fileId), {
    responseType: 'blob',
    timeout: POI_INTEGRATE_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `下载失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '下载失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

export async function downloadModelProdSalesPublicTemplate(sheetName) {
  const name = (sheetName && String(sheetName).trim()) || 'PCS_DP_DETAIL'
  const fallback = `${name}.xlsx`
  const response = await axios.get(resolveModelProdSalesPublicTemplateUrl(name), {
    responseType: 'blob',
    timeout: POI_DEFAULT_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `下载模板失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '下载模板失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

export async function downloadModelProdSalesMasterTemplate() {
  const fallback = '项目.xlsx'
  const response = await axios.get(resolveModelProdSalesMasterTemplateUrl(), {
    responseType: 'blob',
    timeout: POI_DEFAULT_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `下载模板失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '下载模板失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

export function resolveFillMacroDateTemplateUrl(years, fileId, period, headerOnly, aggregateAll, suiteVersionId) {
  const params = new URLSearchParams()
  if (years) params.set('years', years)
  if (suiteVersionId != null && suiteVersionId !== '') {
    params.set('suiteVersionId', String(suiteVersionId))
  } else if (fileId != null && fileId !== '') {
    params.set('fileId', String(fileId))
  }
  if (period) params.set('period', period)
  if (headerOnly) params.set('headerOnly', 'true')
  if (aggregateAll) params.set('aggregateAll', 'true')
  const q = params.toString()
  return `${POI_BASE_URL.replace(/\/$/, '')}/model-prod-sales/master/date-template-fill${q ? `?${q}` : ''}`
}

export async function downloadFillMacroDateTemplate(
  years,
  fileId,
  period,
  headerOnly = false,
  aggregateAll = false,
  suiteVersionId = null
) {
  const fallback = '产销填写_宏.xlsm'
  const response = await axios.get(
    resolveFillMacroDateTemplateUrl(years, fileId, period, headerOnly, aggregateAll, suiteVersionId),
    {
      responseType: 'blob',
      timeout: POI_INTEGRATE_TIMEOUT_MS,
      withCredentials: true,
      headers: authHeaders(),
      validateStatus: () => true
    }
  )
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `生成产销数据模板失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '生成产销数据模板失败'))
  }
  const downloaded = triggerBlobDownload(response.data, fallback, response.headers)
  return {
    ...downloaded,
    warning: parseMpsWarningHeader(response.headers)
  }
}

export async function downloadModelProdSalesMasterDateTemplate(
  years,
  fileId,
  period,
  headerOnly = false,
  aggregateAll = false,
  suiteVersionId = null
) {
  const fallback = '项目.xlsx'
  const response = await axios.get(
    resolveModelProdSalesMasterDateTemplateUrl(years, fileId, period, headerOnly, aggregateAll, suiteVersionId),
    {
      responseType: 'blob',
      timeout: POI_INTEGRATE_TIMEOUT_MS,
      withCredentials: true,
      headers: authHeaders(),
      validateStatus: () => true
    }
  )
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `生成产销数据模板失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '生成产销数据模板失败'))
  }
  const downloaded = triggerBlobDownload(response.data, fallback, response.headers)
  return {
    ...downloaded,
    warning: parseMpsWarningHeader(response.headers)
  }
}

/** 后端 X-Mps-Warning（UTF-8 percent-encoded）；无则空串 */
function parseMpsWarningHeader(headers) {
  if (!headers) return ''
  const raw = headers['x-mps-warning'] || headers['X-Mps-Warning'] || ''
  if (!raw) return ''
  try {
    return decodeURIComponent(String(raw).trim())
  } catch {
    return String(raw).trim()
  }
}

async function readBlobError(data, fallback) {
  try {
    const text = data instanceof Blob ? await data.text() : String(data || '')
    const json = JSON.parse(text)
    return json.error || json.message || json.msg || fallback
  } catch {
    return fallback
  }
}

/** 优先使用后端 Content-Disposition（含 filename*） */
function parseContentDispositionFileName(headers) {
  if (!headers) return null
  const raw = headers['content-disposition'] || headers['Content-Disposition'] || ''
  if (!raw) return null
  const star = /filename\*\s*=\s*UTF-8''([^;\s]+)/i.exec(raw)
  if (star) {
    try {
      return decodeURIComponent(String(star[1]).trim().replace(/^"+|"+$/g, ''))
    } catch {
      // ignore decode errors
    }
  }
  const quoted = /filename\s*=\s*"([^"]+)"/i.exec(raw)
  if (quoted) return quoted[1].trim()
  const plain = /filename\s*=\s*([^;]+)/i.exec(raw)
  if (plain) return String(plain[1]).trim().replace(/^"+|"+$/g, '')
  return null
}

export function checkModelProdSalesSheets(fileId, kind) {
  return poiRequest.get(`/model-prod-sales/check/${fileId}`, {
    params: { kind },
    timeout: 120000
  })
}

export async function downloadModelProdSalesCheckWorkbook(fileId, kind, fallbackName) {
  const fallback = `校验_${fallbackName || '产销表'}.xlsx`
  const response = await axios.get(`${POI_BASE_URL}/model-prod-sales/check/${fileId}/workbook`, {
    params: { kind },
    responseType: 'blob',
    timeout: 180000,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `校验失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '校验失败'))
  }
  const downloaded = triggerBlobDownload(response.data, fallback, response.headers)
  return {
    ...downloaded,
    warning: parseMpsWarningHeader(response.headers)
  }
}

export function getModelProdSalesLabStatus() {
  return poiRequest.get('/model-prod-sales/lab/status')
}

export function uploadModelProdSalesLabTemplate(file) {
  const body = new FormData()
  body.append('file', file)
  return poiRequest.post('/model-prod-sales/lab/template', body, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function applyModelProdSalesLabLatest() {
  return poiRequest.post('/model-prod-sales/lab/apply-latest', null, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function uploadModelProdSalesLabRollup(file) {
  const body = new FormData()
  body.append('file', file)
  return poiRequest.post('/model-prod-sales/lab/rollup', body, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export function splitModelProdSalesLabRollup(fileId) {
  const params = new URLSearchParams()
  params.set('fileId', String(fileId))
  return poiRequest.post(`/model-prod-sales/lab/split?${params.toString()}`, null, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  })
}

export async function downloadModelProdSalesLabTemplate() {
  return downloadLab('/model-prod-sales/lab/template', '产销试验模板.xlsx')
}

export async function downloadModelProdSalesLabFile(fileId, fallbackName) {
  return downloadLab(`/model-prod-sales/lab/download/${fileId}`, fallbackName || '试验.xlsx')
}

async function downloadLab(url, fallback) {
  const response = await axios.get(`${POI_BASE_URL}${url}`, {
    responseType: 'blob',
    timeout: POI_INTEGRATE_TIMEOUT_MS,
    withCredentials: true,
    headers: authHeaders(),
    validateStatus: () => true
  })
  rejectUnauthorized(response)
  if (response.status < 200 || response.status >= 300) {
    throw new Error(await readBlobError(response.data, `下载失败(${response.status})`))
  }
  const ct = String(response.headers?.['content-type'] || '')
  if (ct.includes('application/json')) {
    throw new Error(await readBlobError(response.data, '下载失败'))
  }
  return triggerBlobDownload(response.data, fallback, response.headers)
}

function triggerBlobDownload(data, fallbackName, headers) {
  const fileName = parseContentDispositionFileName(headers) || fallbackName
  const blob = data instanceof Blob
    ? data
    : new Blob([data], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    })
  if (blob.size < 32) {
    throw new Error('下载内容为空')
  }
  const objectUrl = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = objectUrl
  link.download = fileName
  link.rel = 'noopener'
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  setTimeout(() => URL.revokeObjectURL(objectUrl), 60_000)
  return { success: true, fileName }
}
