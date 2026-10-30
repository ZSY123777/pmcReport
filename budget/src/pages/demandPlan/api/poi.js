/**
 * POI服务API接口 - DemandPlan（需求计划）
 */
import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000,
  headers: {
    'Content-Type': 'multipart/form-data'
  }
})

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
    console.error('POI服务请求失败:', error)
    return Promise.reject(error)
  }
)

// ========== 需求计划 ==========

/**
 * 需求计划 - 按年份查询列表
 */
export function getDemandPlanData(year) {
  const params = {}
  if (year) params.year = year
  return poiRequest.get('/lplan/demand-plan/list', { params })
}

/**
 * 需求计划 - 按年份区间查询列表（行含 yieldMatched / yieldMatchText：与同年份区间良率表做项目五键匹配）
 */
export function getDemandPlanDataByRange(startYear, endYear, keyword, pc) {
  const params = {}
  if (startYear != null) params.startYear = startYear
  if (endYear != null) params.endYear = endYear
  if (keyword != null && String(keyword).trim() !== '') params.keyword = String(keyword).trim()
  if (pc != null && String(pc).trim() !== '') params.pc = String(pc).trim()
  return poiRequest.get('/lplan/demand-plan/list', { params })
}

/**
 * 需求计划 - 变更弹窗专用查询：一次返回列表行 + 同年份区间良率行（startYear/endYear，与列表同口径）
 */
export function getDemandPlanChangeDialogData(startYear, endYear, keyword, pc) {
  const params = {}
  if (startYear != null) params.startYear = startYear
  if (endYear != null) params.endYear = endYear
  if (keyword != null && String(keyword).trim() !== '') params.keyword = String(keyword).trim()
  if (pc != null && String(pc).trim() !== '') params.pc = String(pc).trim()
  return poiRequest.get('/lplan/demand-plan/change-data/dialog/list', { params })
}

/**
 * 需求计划 - 导入项目保存
 */
export function saveDemandPlanProjects(data, year) {
  return poiRequest.post('/lplan/demand-plan/projects', {
    data,
    year
  }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 需求计划 - 项目信息变更（按旧键更新）
 */
export function updateDemandPlanProjects(data, year) {
  return poiRequest.post('/lplan/demand-plan/projects/update', {
    data,
    year
  }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 需求计划 - 变更数据保存（含周期/日期列）
 */
export function saveDemandPlanChangeData(data, year) {
  return poiRequest.post('/lplan/demand-plan/change-data', {
    data,
    year
  }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 需求计划 - 变更数据修改日志列表（分页）
 * @param {Object} [params] startYear, endYear, pageNum, pageSize, timeStart, timeEnd（可选）；或兼容传 year
 */
export function getDemandPlanChangeDataLogList(params = {}) {
  const p = typeof params === 'object' && params !== null && !Array.isArray(params)
    ? { ...params }
    : {}
  if (p.year != null && p.startYear == null && p.endYear == null) {
    p.startYear = p.year
    p.endYear = p.year
  }
  return poiRequest.get('/lplan/demand-plan/change-data/log/list', { params: p })
}

/**
 * 需求计划 - 变更数据修改日志明细
 */
export function getDemandPlanChangeDataLogDetail(id) {
  return poiRequest.get('/lplan/demand-plan/change-data/log/detail', {
    params: { id }
  })
}

export function getDemandPlanChangeDataLogRestorePreview(id) {
  return poiRequest.get('/lplan/demand-plan/change-data/log/restore-preview', {
    params: { id }
  })
}

/**
 * 需求计划 - 按修改记录恢复数据（同业务行较新日志置为失效）
 */
export function restoreDemandPlanChangeDataLog(id) {
  return poiRequest.post('/lplan/demand-plan/change-data/log/restore', { id }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 需求计划 - 单元格备注列表（按时间倒序）
 */
export function listDemandPlanCellNotes(params) {
  return poiRequest.get('/lplan/demand-plan/cell-note/list', { params })
}

/**
 * 需求计划 - 新增单元格备注
 */
export function addDemandPlanCellNote(payload) {
  return poiRequest.post('/lplan/demand-plan/cell-note/add', payload, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 需求计划 - 删除单元格备注
 */
export function deleteDemandPlanCellNote(id) {
  return poiRequest.delete('/lplan/demand-plan/cell-note/delete', {
    params: { id }
  })
}

/**
 * 需求计划 - 删除项目
 */
export function deleteDemandPlanProjects(projects, year) {
  return poiRequest.delete('/lplan/demand-plan/projects', {
    data: { projects, year },
    headers: { 'Content-Type': 'application/json' }
  })
}

// ========== 需求计划 - 良率 ==========

/**
 * 良率 - 按年份查询列表
 */
export function getDemandPlanYieldData(year) {
  const params = {}
  if (year != null) params.year = year
  return poiRequest.get('/lplan/demand-plan/yield/list', { params })
}

/**
 * 良率 - 批量新增
 */
export function saveDemandPlanYieldData(data, year) {
  return poiRequest.post('/lplan/demand-plan/yield/save', {
    data,
    year
  }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 良率 - 批量修改（仅提交改动行）
 */
export function updateDemandPlanYieldData(data, year) {
  return poiRequest.post('/lplan/demand-plan/yield/update', {
    data,
    year
  }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 良率 - 删除指定年份下所有良率数据
 */
export function deleteAllDemandPlanYieldData(year) {
  return poiRequest.delete('/lplan/demand-plan/yield/delete-all', {
    params: { year }
  })
}

export function deleteDemandPlanYieldData(ids, year) {
  return poiRequest.post('/lplan/demand-plan/yield/delete', { ids, year }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

// ========== Beta~Ramp 项目标记 ==========

/**
 * Beta~Ramp - 按年份查询标记列表
 */
export function getBetaRampList(year) {
  const params = {}
  if (year) params.year = year
  return poiRequest.get('/lplan/demand-plan/beta-ramp/list', { params })
}

/**
 * Beta~Ramp - 按年份区间查询标记列表
 */
export function getBetaRampListByRange(startYear, endYear) {
  const params = {}
  if (startYear != null) params.startYear = startYear
  if (endYear != null) params.endYear = endYear
  return poiRequest.get('/lplan/demand-plan/beta-ramp/list', { params })
}

/**
 * Beta~Ramp - 保存项目标记（全量替换）
 */
export function saveBetaRampProjects(projects, year) {
  return poiRequest.post('/lplan/demand-plan/beta-ramp/save', {
    projects,
    year
  }, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * 需求计划 - 样式化导出（后端POI生成）
 */
export function exportDemandPlanStyled(payload) {
  const base = (poiRequest.defaults.baseURL || '').replace(/\/$/, '')
  const url = `${base}/lplan/demand-plan/export-styled`
  return axios.post(url, payload, {
    responseType: 'blob',
    timeout: 180000,
    headers: { 'Content-Type': 'application/json' }
  }).then(response => {
    const blob = response.data
    const disposition = response.headers['content-disposition']
    let filename = `投产需求计划_${Date.now()}.xlsx`
    if (disposition) {
      const match = disposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i) || disposition.match(/filename=["']?([^"';]+)["']?/i)
      if (match && match[1]) filename = decodeURIComponent(match[1].trim())
    }
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = filename
    link.click()
    URL.revokeObjectURL(link.href)
  })
}

// ========== Excel 模板（上传/导出）==========

/**
 * 获取已存储的 Excel 文件列表（从数据库）
 * @param {{ category?: string }} [params] category=demand_plan_export 时仅返回需求计划导出模板
 */
export function getExcelFileList(params) {
  return poiRequest.get('/excel/files', { params: params || {} }).then(data => data.data || [])
}

/**
 * 上传 Excel 模板到 POI 后端（仅传文件流）
 * @param {File} file
 * @returns {Promise<{ file_id: number, file_name: string }>}
 */
/** 需求计划导出模板分类（与后端 excel_files.file_category 一致） */
export const DEMAND_PLAN_EXPORT_TEMPLATE_CATEGORY = 'demand_plan_export'

export function uploadExcelTemplate(file) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('category', DEMAND_PLAN_EXPORT_TEMPLATE_CATEGORY)
  // 覆盖实例默认的 multipart Content-Type，让 axios 自动带 boundary
  return poiRequest.post('/excel/upload', formData, {
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  }).then(data => {
    return { file_id: data.data?.file_id, file_name: data.data?.file_name || file.name }
  })
}

/**
 * 下载 Excel 模板（按 file_id）
 * @param {number} fileId
 */
// ========== 需求计划 - 页面说明书（首图 + pptx 服务端持久化）==========

/**
 * 查询已保存的首图 / pptx 元信息
 * @returns {Promise<{ hasCover: boolean, hasPptx: boolean, version: number }>}
 */
export function getDemandPlanPageManualMeta() {
  return poiRequest.get('/lplan/demand-plan/page-manual/meta').then(res => res?.data ?? {})
}

/**
 * 上传首图（覆盖服务器上旧文件）
 * @param {File} file
 * @returns {Promise<{ hasCover: boolean, hasPptx: boolean, version: number }>}
 */
export function uploadDemandPlanPageManualCover(file) {
  const formData = new FormData()
  formData.append('file', file)
  return poiRequest.post('/lplan/demand-plan/page-manual/upload-cover', formData, {
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  }).then(res => res?.data ?? {})
}

/**
 * 上传 pptx（覆盖服务器上旧文件）
 * @param {File} file
 * @returns {Promise<{ hasCover: boolean, hasPptx: boolean, version: number }>}
 */
export function uploadDemandPlanPageManualPptx(file) {
  const formData = new FormData()
  formData.append('file', file)
  return poiRequest.post('/lplan/demand-plan/page-manual/upload-pptx', formData, {
    transformRequest: [(data, headers) => {
      delete headers['Content-Type']
      return data
    }]
  }).then(res => res?.data ?? {})
}

/** 首图预览 URL（需带 version 避免浏览器缓存旧图） */
export function getDemandPlanPageManualCoverUrl(version) {
  const base = POI_BASE_URL.replace(/\/$/, '')
  const v = version != null && version !== '' ? String(version) : '0'
  return `${base}/lplan/demand-plan/page-manual/cover?v=${encodeURIComponent(v)}`
}

/** pptx 预览 URL（同源，供 @vue-office/pptx 拉取） */
export function getDemandPlanPageManualPptxUrl(version) {
  const base = POI_BASE_URL.replace(/\/$/, '')
  const v = version != null && version !== '' ? String(version) : '0'
  return `${base}/lplan/demand-plan/page-manual/pptx?v=${encodeURIComponent(v)}`
}

export function downloadExcelTemplate(fileId) {
  const base = (poiRequest.defaults.baseURL || '').replace(/\/$/, '')
  const url = `${base}/excel/download/${fileId}`
  return axios.get(url, { responseType: 'blob', timeout: 60000 }).then(response => {
    const blob = response.data
    const disposition = response.headers['content-disposition']
    let filename = `导出_模板_${Date.now()}.xlsx`
    if (disposition) {
      const match = disposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i) || disposition.match(/filename=["']?([^"';]+)["']?/i)
      if (match && match[1]) filename = decodeURIComponent(match[1].trim())
    }
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = filename
    link.click()
    URL.revokeObjectURL(link.href)
  })
}
