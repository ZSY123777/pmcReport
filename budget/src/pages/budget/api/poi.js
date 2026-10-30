/**
 * POI服务API接口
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
 * 上传Excel文件到POI服务进行分析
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
 * 导入Excel预算数据到数据库
 * @param {File} file - Excel文件
 * @param {Number} year - 年份（如2025）
 * @param {String} remarks - 备注
 * @returns {Promise}
 */
export function importBudget(file, year, remarks) {
  const formData = new FormData()
  formData.append('file', file)
  if (year) {
    formData.append('year', year)
  }
  if (remarks) {
    formData.append('remarks', remarks)
  }
  
  return poiRequest.post('/budget/import', formData)
}

/**
 * 获取Excel文件所有单元格的值
 * @param {File} file - Excel文件
 * @returns {Promise}
 */
export function getCellValues(file) {
  const formData = new FormData()
  formData.append('file', file)
  
  return poiRequest.post('/budget/cells', formData)
}

/**
 * 测试POI服务连接
 * @returns {Promise}
 */
export function testConnection() {
  return poiRequest.get('/test/health')
}

/**
 * 按年份范围和版本查询预算数据
 * @param {Number} startYear - 开始年份
 * @param {Number} endYear - 结束年份
 * @param {String} version - 版本号（可选）
 * @returns {Promise}
 */
export function getBudgetByYearRange(startYear, endYear, version) {
  const params = {}
  if (startYear) {
    params.startYear = startYear
  }
  if (endYear) {
    params.endYear = endYear
  }
  if (version) {
    params.version = version
  }
  
  return poiRequest.get('/budget/year-range', { params })
}

/**
 * 查询详情数据
 * @param {Number} year - 年份（可选）
 * @param {String} version - 版本号（可选）
 * @param {Number} startYear - 开始年份（可选）
 * @param {Number} endYear - 结束年份（可选）
 * @returns {Promise}
 */
export function getBudgetDetails(year, version, startYear, endYear) {
  const params = {}
  // 如果指定了年度范围，使用年度范围
  if (startYear != null && endYear != null) {
    params.startYear = startYear
    params.endYear = endYear
  } else if (year) {
    // 否则使用单年份
    params.year = year
  }
  if (version) {
    params.version = version
  }
  
  return poiRequest.get('/budget/details', { params })
}

/**
 * 查询所有导入记录（用于获取版本列表）
 * @returns {Promise}
 */
export function getAllImports() {
  return poiRequest.get('/budget/imports')
}

/**
 * 查询所有可用的年份和版本信息
 * @returns {Promise}
 */
export function getYearVersionList() {
  return poiRequest.get('/budget/year-version-list')
}

/**
 * 上传Excel文件并保存到数据库（原样存储）
 * @param {File} file - Excel文件
 * @returns {Promise} 返回 { file_id, file_name }
 */
export function uploadExcelFile(file) {
  const formData = new FormData()
  formData.append('file', file)
  
  return poiRequest.post('/excel/upload', formData)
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
 * 触发浏览器直链下载（不走 axios blob，避免大文件 Network Error / axios is not defined）
 */
const triggerDirectDownload = (fileId, fileName) => {
  const url = buildDownloadUrl(fileId)
  const link = document.createElement('a')
  link.href = url
  if (fileName) {
    link.setAttribute('download', fileName)
  }
  link.rel = 'noopener'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  return { success: true, fileName: fileName || `file_${fileId}.xlsx` }
}

/**
 * 下载Excel文件
 * @param {Number} fileId - 文件ID
 * @returns {Promise} 返回 { success, fileName }
 */
export function downloadExcelFile(fileId) {
  return getFileInfo(fileId)
    .then((fileInfo) => {
      const fileName =
        fileInfo?.data?.file_name ||
        fileInfo?.data?.fileName ||
        fileInfo?.file_name ||
        fileInfo?.fileName ||
        `file_${fileId}.xlsx`
      console.log('查询到文件信息，文件名:', fileName)
      return triggerDirectDownload(fileId, fileName)
    })
    .catch((error) => {
      console.error('下载文件失败:', error)
      try {
        return triggerDirectDownload(fileId, null)
      } catch (e) {
        throw error
      }
    })
}


/**
 * 获取Excel文件预览数据（用于luckysheet查看）
 * @param {Number} fileId - 文件ID
 * @returns {Promise} 返回文件预览数据（包含Base64编码的文件数据）
 */
export function getFilePreview(fileId) {
  return poiRequest.get(`/excel/preview/${fileId}`)
}

