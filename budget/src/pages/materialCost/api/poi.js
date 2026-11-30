/**
 * POI服务API接口 - MaterialCost
 */
import { createAuthAxios } from '@fileVaultAuth'

// POI服务基础URL - 从环境变量读取，默认使用相对路径，通过nginx代理
const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

// 创建axios实例
const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000, // 60秒超时
  headers: {
    'Content-Type': 'multipart/form-data'
  }
})

// 响应拦截器
poiRequest.interceptors.response.use(
  response => {
    return response.data
  },
  error => {
    console.error('POI服务请求失败:', error)
    return Promise.reject(error)
  }
)

/**
 * 上传Excel文件到POI服务进行分析（生成HTML表格日志）
 * @param {File} file - Excel文件
 * @param {String} time - 上传时间
 * @param {String} remark - 备注
 * @returns {Promise}
 */
export function analyzeExcel(file, time, remark) {
  const formData = new FormData()
  formData.append('file', file)
  if (time) {
    formData.append('time', time)
  }
  if (remark) {
    formData.append('remark', remark)
  }
  
  return poiRequest.post('/budget/analyze', formData)
}

/**
 * 导入Excel物耗数据（生成HTML日志并保存导入记录）
 * @param {File} file - Excel文件
 * @param {Number} year - 年份
 * @param {Number} month - 月份（1-12）
 * @param {String} remarks - 备注
 * @returns {Promise}
 */
export function importMaterialCost(file, year, month, remarks) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('year', year)
  formData.append('month', month)
  if (remarks) {
    formData.append('remarks', remarks)
  }
  
  return poiRequest.post('/materialCost/import', formData)
}

/**
 * 从项目价值分析拉取该年月的研发物料消耗，导入月度物耗。
 */
export function syncMaterialCostFromPva(year, month) {
  return poiRequest.post('/materialCost/sync-from-value-analysis', null, {
    params: { year, month },
    timeout: 600000,
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 查询所有导入记录
 * @returns {Promise}
 */
export function getAllMaterialCostImports() {
  return poiRequest.get('/materialCost/imports')
}

/**
 * 查询所有版本列表
 * @param {Number} year - 年份（可选，用于筛选）
 * @param {Number} month - 月份（可选，用于筛选）
 * @returns {Promise}
 */
export function getMaterialCostVersionList(year, month) {
  const params = {}
  if (year) params.year = year
  if (month) params.month = month
  return poiRequest.get('/materialCost/version-list', { params })
}

/**
 * 删除导入记录
 * @param {Number} importId - 导入ID
 * @returns {Promise}
 */
export function deleteMaterialCostImport(importId) {
  return poiRequest.delete(`/materialCost/import/${importId}`)
}

/**
 * 根据导入ID查询数据JSON
 * @param {Number} importId - 导入ID
 * @returns {Promise} 返回JSON数据字符串
 */
export function getMaterialCostData(importId) {
  return poiRequest.get(`/materialCost/data/${importId}`)
}

/**
 * 保存列设置到后端（物耗报表专用，向后兼容）
 * @param {Object} settings - 设置对象，包含 selectedColumns, columnGroups, currentGroupId
 * @returns {Promise}
 */
export function saveMaterialCostSettings(settings) {
  // 使用JSON格式发送数据
  return poiRequest.post('/materialCost/settings', settings, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 加载列设置（物耗报表专用，向后兼容）
 * @returns {Promise}
 */
export function getMaterialCostSettings() {
  return poiRequest.get('/materialCost/settings')
}

/**
 * 保存列设置到后端（通用接口，支持多报表类型）
 * @param {String} reportType - 报表类型
 * @param {Object} settings - 设置对象
 * @returns {Promise}
 */
export function saveReportSettings(reportType, settings) {
  return poiRequest.post(`/report/settings/${reportType}`, settings, {
    headers: {
      'Content-Type': 'application/json'
    }
  })
}

/**
 * 加载列设置（通用接口，支持多报表类型）
 * @param {String} reportType - 报表类型
 * @returns {Promise}
 */
export function getReportSettings(reportType) {
  return poiRequest.get(`/report/settings/${reportType}`)
}

/**
 * 查询文件信息（不包含文件内容）
 * @param {Number} fileId - 文件ID
 * @returns {Promise} 返回文件信息
 */
export function getFileInfo(fileId) {
  return poiRequest.get(`/excel/file/${fileId}`)
}

const buildDownloadUrl = (fileId) => {
  const base = (POI_BASE_URL || '/poi-api').replace(/\/$/, '')
  return `${base}/excel/download/${fileId}`
}

/**
 * 触发浏览器直链下载（不走 axios blob，避免大文件 Network Error）
 */
const triggerDirectDownload = (fileId, fileName) => {
  const url = buildDownloadUrl(fileId)
  const link = document.createElement('a')
  link.href = url
  link.style.display = 'none'
  if (fileName) {
    link.setAttribute('download', fileName)
  }
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  return { success: true, fileName: fileName || `file_${fileId}.xlsx`, url }
}

/**
 * 下载Excel原文件
 * @param {Number} fileId - 文件ID
 * @returns {Promise}
 */
export function downloadExcelFile(fileId) {
  if (fileId == null || fileId === '') {
    return Promise.reject(new Error('文件ID无效'))
  }

  return getFileInfo(fileId)
    .then((fileInfo) => {
      if (!fileInfo || fileInfo.code !== 200) {
        throw new Error(fileInfo?.message || '原文件不存在或已被删除')
      }
      const fileName = fileInfo.data?.file_name || fileInfo.data?.fileName
      return triggerDirectDownload(fileId, fileName)
    })
    .catch((error) => {
      if (error?.message?.includes('原文件不存在') || error?.message?.includes('已被删除')) {
        return Promise.reject(error)
      }
      console.warn('查询文件信息失败，改用浏览器直链下载:', error)
      return triggerDirectDownload(fileId, null)
    })
}
