/**
 * POI服务API接口 - LPlan
 */
import { createAuthAxios } from '@fileVaultAuth'

// POI服务基础URL
const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

// 创建axios实例
const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000,
  headers: {
    'Content-Type': 'multipart/form-data'
  }
})

// 响应拦截器
poiRequest.interceptors.response.use(
  response => {
    // 检查响应数据是否包含错误码
    const data = response.data
    if (data && data.code && data.code !== 200 && data.code !== 0) {
      // 如果响应包含错误码，抛出错误以便catch块处理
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

/**
 * 导入Excel LPlan数据
 * @param {File} file - Excel文件
 * @param {Number} year - 年份
 * @param {Number} month - 月份（1-12）
 * @param {String} remarks - 备注
 * @returns {Promise}
 */
export function importLPlan(file, year, month, remarks) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('year', year)
  formData.append('month', month)
  if (remarks) {
    formData.append('remarks', remarks)
  }
  
  return poiRequest.post('/lplan/import', formData)
}

/**
 * 查询所有导入记录
 * @returns {Promise}
 */
export function getAllLPlanImports() {
  return poiRequest.get('/lplan/imports')
}

/**
 * 查询所有版本列表
 * @param {Number} year - 年份（可选，用于筛选）
 * @param {Number} month - 月份（可选，用于筛选）
 * @returns {Promise}
 */
export function getLPlanVersionList(year, month) {
  const params = {}
  if (year) {
    params.year = year
  }
  if (month) {
    params.month = month
  }
  return poiRequest.get('/lplan/version-list', { params })
}

/**
 * 删除导入记录
 * @param {Number} importId - 导入ID
 * @returns {Promise}
 */
export function deleteLPlanImport(importId) {
  return poiRequest.delete(`/lplan/import/${importId}`)
}

/**
 * 根据导入ID查询数据JSON
 * @param {Number} importId - 导入ID
 * @returns {Promise} 返回JSON数据字符串
 */
export function getLPlanData(importId) {
  return poiRequest.get(`/lplan/data/${importId}`)
}

/**
 * 生成表头（月份和周）
 * @param {Number} year - 年份（可选）
 * @param {Number} month - 月份（可选）
 * @returns {Promise}
 */
export function generateLPlanHeaders(year = null, month = null) {
  const params = {}
  if (year) params.year = year
  if (month) params.month = month
  return poiRequest.get('/lplan/headers', { params })
}

/**
 * 保存列设置到后端（LPlan报表专用）
 * @param {Object} settings - 设置对象
 * @returns {Promise}
 */
export function saveLPlanSettings(settings) {
  return poiRequest.post('/lplan/settings', settings, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 从后端加载列设置（LPlan报表专用）
 * @returns {Promise} 返回设置对象
 */
export function getLPlanSettings() {
  return poiRequest.get('/lplan/settings')
}

/**
 * 批量生成测试数据
 * @param {Number} count - 生成的数据条数（默认500）
 * @param {Number} year - 年份（可选）
 * @param {Number} month - 月份（可选）
 * @param {String} remarks - 备注（可选）
 * @returns {Promise}
 */
export function generateBulkTestData(count = 500, year = null, month = null, remarks = null) {
  const params = { count }
  if (year) params.year = year
  if (month) params.month = month
  if (remarks) params.remarks = remarks
  
  return poiRequest.post('/lplan/generate-test-data', null, {
    params,
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 下载Excel文件
 * @param {Number} fileId - 文件ID
 * @returns {Promise} 返回文件Blob
 */
export function downloadExcelFile(fileId) {
  return axios.get(`${POI_BASE_URL}/excel/file/${fileId}`).then(fileInfo => {
    const fileName = fileInfo.data?.data?.file_name || fileInfo.data?.data?.fileName || `file_${fileId}.xlsx`
    console.log('📁 查询到文件信息，文件名:', fileName)
    
    return axios({
      method: 'get',
      url: `${POI_BASE_URL}/excel/download/${fileId}`,
      responseType: 'blob',
      timeout: 60000
    }).then(response => {
      const url = window.URL.createObjectURL(new Blob([response.data]))
      const link = document.createElement('a')
      link.href = url
      link.setAttribute('download', fileName)
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      window.URL.revokeObjectURL(url)
      
      console.log('✅ 文件下载成功，文件名:', fileName)
      return { success: true, fileName }
    })
  }).catch(error => {
    console.error('下载文件失败:', error)
    throw error
  })
}

/**
 * 保存LPlan基础数据（周期数据）
 * @param {Array} data - 数据数组
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveLPlanBasicData(data, year, queryTime) {
  const requestBody = {
    data,
    year
  }
  
  // 如果提供了查询时间，添加到请求体中
  if (queryTime) {
    if (queryTime instanceof Date) {
      // 转换为本地时间的 ISO 8601 格式字符串（不转换为UTC）
      // 格式：YYYY-MM-DDTHH:mm:ss.SSS
      const year = queryTime.getFullYear()
      const month = String(queryTime.getMonth() + 1).padStart(2, '0')
      const day = String(queryTime.getDate()).padStart(2, '0')
      const hours = String(queryTime.getHours()).padStart(2, '0')
      const minutes = String(queryTime.getMinutes()).padStart(2, '0')
      const seconds = String(queryTime.getSeconds()).padStart(2, '0')
      const milliseconds = String(queryTime.getMilliseconds()).padStart(3, '0')
      requestBody.queryTime = `${year}-${month}-${day}T${hours}:${minutes}:${seconds}.${milliseconds}`
    } else if (typeof queryTime === 'string') {
      requestBody.queryTime = queryTime
    }
  }
  
  return poiRequest.post('/lplan/basic-data', requestBody, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 保存LPlan项目数据（导入项目）
 * @param {Array} data - 项目数据数组
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveLPlanProjects(data, year) {
  return poiRequest.post('/lplan/projects', {
    data,
    year
  }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 获取LPlan基础数据
 * @param {String} year - 年份（可选）
 * @param {Number} pageNum - 页码（可选，从1开始）
 * @param {Number} pageSize - 每页大小（可选）
 * @returns {Promise}
 */
export function getLPlanBasicData(year, pageNum, pageSize) {
  const params = {}
  if (year) {
    params.year = year
  }
  if (pageNum) {
    params.pageNum = pageNum
  }
  if (pageSize) {
    params.pageSize = pageSize
  }
  return poiRequest.get('/lplan/basic-data', { params })
}

/**
 * 根据项目和项目号查询LPlan基础数据
 * @param {String} project 项目
 * @param {String} projectNo 项目号
 * @param {Number} year 年份
 * @returns {Promise}
 */
export function getLPlanBasicDataByProject(project, projectNo, year) {
  return poiRequest.get('/lplan/basic-data/by-project', {
    params: {
      project,
      projectNo,
      year
    }
  })
}

/**
 * 删除LPlan项目（通过ID）
 * @param {Array} ids - 项目ID数组
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function deleteLPlanProjects(ids, year) {
  return poiRequest.delete('/lplan/projects', {
    data: { ids, year },
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 删除LPlan项目（通过项目和项目号）
 * @param {Array} projects - 项目数组，每个元素包含 {项目, 项目号, year}
 * @returns {Promise}
 */
export function deleteLPlanProjectsByProject(projects) {
  return poiRequest.delete('/lplan/projects/by-project', {
    data: { projects },
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 保存PCBA项目数据
 * @param {Array} pcbaData - PCBA项目数据数组
 * @returns {Promise}
 */
export function savePCBAProjects(pcbaData, year) {
  return poiRequest.post('/lplan/pcba/save', { data: pcbaData, year }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 查询PCBA数据列表（按年，与光学投产一致）
 * @param {Number} year - 年份（可选）
 * @param {Number} pageNum - 页码
 * @param {Number} pageSize - 每页大小
 * @returns {Promise}
 */
export function getPCBAData(year, pageNum, pageSize) {
  const params = {}
  if (year != null) params.year = year
  if (pageNum) params.pageNum = pageNum
  if (pageSize) params.pageSize = pageSize
  return poiRequest.get('/lplan/pcba/list', { params })
}

/**
 * 删除PCBA项目
 * @param {Array} projects - 要删除的PCBA项目数组，每个元素包含 { projectNo }，只需要项目号
 * @returns {Promise}
 */
export function deletePCBAProjects(projects) {
  return poiRequest.delete('/lplan/pcba/delete', {
    data: { projects },
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 保存BOM清单数据（按年，与光学投产一致）
 * @param {Array} bomData - BOM清单数据数组
 * @param {Number} year - 年份
 * @returns {Promise}
 */
export function saveBOMData(bomData, year) {
  return poiRequest.post('/lplan/bom/save', { data: bomData, year }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 查询BOM数据列表（按年，与光学投产一致）
 * @param {Number} year - 年份（可选）
 * @param {Number} pageNum - 页码
 * @param {Number} pageSize - 每页大小
 * @returns {Promise}
 */
export function getBOMData(year, pageNum, pageSize) {
  const params = {}
  if (year != null) params.year = year
  if (pageNum) params.pageNum = pageNum
  if (pageSize) params.pageSize = pageSize
  return poiRequest.get('/lplan/bom/list', { params })
}

/**
 * 删除BOM清单数据
 * @param {Array} items - 要删除的BOM项目数组，每个元素建议包含 { 工厂, 项目代码, 制程端/PCBA料号, BOM料号 }
 * @returns {Promise}
 */
export function deleteBOMProjects(items) {
  return poiRequest.delete('/lplan/bom/delete', {
    data: { items },
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 清空BOM表（使用TRUNCATE TABLE）
 * 注意：此操作会删除所有BOM数据，且不可恢复
 * @returns {Promise}
 */
export function clearAllBOMData() {
  return poiRequest.delete('/lplan/bom/clear')
}

// ========== 投产需求计划（投产明细）==========

/**
 * 获取投产需求计划数据（投产明细）
 * @param {String} year - 年份（可选）
 * @param {Number} pageNum - 页码（可选）
 * @param {Number} pageSize - 每页大小（可选）
 * @returns {Promise}
 */
export function getProductionPlanData(year, pageNum, pageSize) {
  const params = {}
  if (year) params.year = year
  if (pageNum) params.pageNum = pageNum
  if (pageSize) params.pageSize = pageSize
  return poiRequest.get('/lplan/production-plan/list', { params })
}

/**
 * 保存投产需求计划项目数据（导入项目）
 * @param {Array} data - 项目数据数组
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveProductionPlanProjects(data, year) {
  return poiRequest.post('/lplan/production-plan/projects', {
    data,
    year
  }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 删除投产需求计划项目
 * @param {Array} projects - 要删除的项目数组，每个元素包含 { 项目名称, 项目代码 } 或 id
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function deleteProductionPlanProjects(projects, year) {
  return poiRequest.delete('/lplan/production-plan/projects', {
    data: { projects, year },
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 保存投产需求计划变更数据（含周期/日期列）
 * @param {Array} data - 变更数据数组，每行含 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item 及各日期列
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveProductionPlanChangeData(data, year) {
  return poiRequest.post('/lplan/production-plan/change-data', {
    data,
    year
  }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

// ========== 需求计划（demandPlan 页面专用，与 lplan 投产计划接口分离）==========

/**
 * 需求计划 - 按年份查询列表
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function getDemandPlanData(year) {
  const params = {}
  if (year) params.year = year
  return poiRequest.get('/lplan/demand-plan/list', { params })
}

/**
 * 需求计划 - 导入项目保存
 * @param {Array} data - 项目数据数组，每项含 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveDemandPlanProjects(data, year) {
  return poiRequest.post('/lplan/demand-plan/projects', {
    data,
    year
  }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 需求计划 - 变更数据保存（含周期/日期列）
 * @param {Array} data - 变更数据数组，每行含 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item 及各日期列
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveDemandPlanChangeData(data, year) {
  return poiRequest.post('/lplan/demand-plan/change-data', {
    data,
    year
  }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 需求计划 - 删除项目（按年份 + 项目名称、项目代码，会删除该项目下所有 Item 行）
 * @param {Array} projects - 项目数组，每项含 项目名称、项目代码
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function deleteDemandPlanProjects(projects, year) {
  return poiRequest.delete('/lplan/demand-plan/projects', {
    data: { projects, year },
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

// ========== 需求计划 - 良率（demandPlan 良率 Tab）==========

/**
 * 良率 - 按年份查询列表
 * @param {String|Number} year - 年份
 * @returns {Promise}
 */
export function getDemandPlanYieldData(year) {
  const params = {}
  if (year != null) params.year = year
  return poiRequest.get('/lplan/demand-plan/yield/list', { params })
}

/**
 * 良率 - 批量新增（仅新增，不修改）
 * @param {Array} data - 良率行数据，每项含辅助列、辅助项目、ModuleOutput辅助列、投产月度汇总辅助列、PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item、AVG 及各日期列
 * @param {String} year - 年份
 * @returns {Promise}
 */
export function saveDemandPlanYieldData(data, year) {
  return poiRequest.post('/lplan/demand-plan/yield/save', {
    data,
    year
  }, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 良率 - 删除指定年份下所有良率数据
 * @param {String|Number} year - 年份
 * @returns {Promise}
 */
export function deleteAllDemandPlanYieldData(year) {
  return poiRequest.delete('/lplan/demand-plan/yield/delete-all', {
    params: { year }
  })
}

// ========== Excel 模板（导入/导出由 POI 后端执行，前端只传文件流）==========

/**
 * 获取已存储的 Excel 文件列表（从数据库）
 * @returns {Promise<Array<{ id: number, file_name: string, content_type: string, upload_time: string }>>}
 */
export function getExcelFileList() {
  return poiRequest.get('/excel/files').then(data => data.data || [])
}

/**
 * 上传 Excel 模板到 POI 后端（仅传文件流，解析与存储在后端）
 * @param {File} file - Excel 文件
 * @returns {Promise<{ file_id: number, file_name: string }>}
 */
export function uploadExcelTemplate(file) {
  const formData = new FormData()
  formData.append('file', file)
  return poiRequest.post('/excel/upload', formData).then(data => {
    return { file_id: data.data?.file_id, file_name: data.data?.file_name || file.name }
  })
}

/**
 * 下载 Excel 模板（从 POI 后端拉取文件流并触发浏览器下载）
 * @param {number} fileId - 后端返回的 file_id
 * @returns {Promise<void>}
 */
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

/**
 * 导出：在存储的文件流中追加三个 sheet（光学、PCBA、项目BOM）后下载
 * @param {number} fileId - 文件 ID
 * @param {number} [year] - 年份，不传则后端用当年
 * @returns {Promise<void>}
 */
export function downloadExcelTemplateWithSheets(fileId, year) {
  const base = (poiRequest.defaults.baseURL || '').replace(/\/$/, '')
  const url = year != null ? `${base}/excel/export-with-sheets/${fileId}?year=${year}` : `${base}/excel/export-with-sheets/${fileId}`
  return axios.get(url, { responseType: 'blob', timeout: 120000 }).then(response => {
    const blob = response.data
    const disposition = response.headers['content-disposition']
    let filename = `导出_含光学PCBA BOM_${Date.now()}.xlsx`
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

/**
 * LPlan（复用 demand-plan）- 单元格备注列表
 */
export function listLplanCellNotes(params) {
  return poiRequest.get('/lplan/cell-note/list', { params })
}

/**
 * LPlan（复用 demand-plan）- 备注存在键（用于小红点）
 */
export function listLplanCellNoteKeys(params) {
  return poiRequest.get('/lplan/cell-note/keys', { params })
}

/**
 * LPlan（复用 demand-plan）- 新增单元格备注
 */
export function addLplanCellNote(payload) {
  return poiRequest.post('/lplan/cell-note/add', payload, {
    headers: { 'Content-Type': 'application/json' }
  })
}

/**
 * LPlan（复用 demand-plan）- 删除单元格备注
 */
export function deleteLplanCellNote(id) {
  return poiRequest.delete('/lplan/cell-note/delete', {
    params: { id }
  })
}

