/**
 * POI服务API接口 - T/U/V 列删除+重置公式
 */
import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'

// POI服务基础URL - 从环境变量读取，默认使用相对路径，通过nginx代理
const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

// 瓶颈汇总等大表：上传+POI 处理可能超过 60s，单独拉长超时
const POI_DEFAULT_TIMEOUT_MS = 60000
const POI_IMPORT_CALCULATE_TIMEOUT_MS = 600000 // 10 分钟
const POI_ASYNC_UPLOAD_TIMEOUT_MS = 600000 // 大文件上传提交异步任务
const POI_DOWNLOAD_TIMEOUT_MS = 300000 // 5 分钟

// 创建axios实例（用于multipart/form-data）
const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: POI_DEFAULT_TIMEOUT_MS,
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
 * 导入Excel文件并执行（同步，易超时）
 * @param {File} file
 * @param {number} [startSheetNumber=1] 起始工作表序号，从 1 开始
 * @param {number} [endSheetNumber=1] 结束工作表序号，从 1 开始，包含该 sheet
 * @param {boolean} [printTColumnFormulas=true] 为 true 时服务端在改表前将 T 列公式打印到标准输出（与瓶颈上传同一接口）
 */
export function calculateTuvFormula(
  file,
  startSheetNumber = 1,
  endSheetNumber = startSheetNumber,
  printTColumnFormulas = true
) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('startSheetNumber', String(startSheetNumber))
  formData.append('endSheetNumber', String(endSheetNumber))
  formData.append('printTColumnFormulas', String(printTColumnFormulas))
  return poiRequest.post('/tuvFormula/calculate', formData, {
    timeout: POI_IMPORT_CALCULATE_TIMEOUT_MS
  })
}

/**
 * 提交异步处理任务（立即返回 job_id，配合轮询进度）
 * @param {File} file
 * @param {number} [startSheetNumber=1] 起始工作表序号，从 1 开始
 * @param {number} [endSheetNumber=1] 结束工作表序号，从 1 开始，包含该 sheet
 * @param {boolean} [printTColumnFormulas=true] 为 true 时服务端在改表前将 T 列公式打印到标准输出
 */
export function startTuvFormulaAsync(
  file,
  startSheetNumber = 1,
  endSheetNumber = startSheetNumber,
  printTColumnFormulas = true
) {
  const formData = new FormData()
  formData.append('file', file)
  formData.append('startSheetNumber', String(startSheetNumber))
  formData.append('endSheetNumber', String(endSheetNumber))
  formData.append('printTColumnFormulas', String(printTColumnFormulas))
  return poiRequest.post('/tuvFormula/calculate/async', formData, {
    timeout: POI_ASYNC_UPLOAD_TIMEOUT_MS
  })
}

/**
 * 查询异步任务状态
 * @param {string} jobId
 */
export function getTuvFormulaJobStatus(jobId) {
  return poiRequest.get(`/tuvFormula/calculate/status/${jobId}`, {
    timeout: 30000
  })
}

/**
 * 下载处理后的Excel文件
 * @param {Number} fileId
 */
export function downloadTuvFormulaFile(fileId) {
  return getFileInfo(fileId).then(fileInfo => {
    const fileName = fileInfo.data?.file_name || fileInfo.data?.fileName || `tuv_formula_${fileId}.xlsx`

    return axios({
      method: 'get',
      url: `${POI_BASE_URL}/tuvFormula/download/${fileId}`,
      responseType: 'blob',
      timeout: POI_DOWNLOAD_TIMEOUT_MS
    }).then(response => {
      const url = window.URL.createObjectURL(new Blob([response.data]))
      const link = document.createElement('a')
      link.href = url
      link.setAttribute('download', fileName)
      document.body.appendChild(link)
      link.click()
      document.body.removeChild(link)
      window.URL.revokeObjectURL(url)
      return { success: true, fileName }
    })
  }).catch(error => {
    console.error('下载文件失败:', error)
    throw error
  })
}

/**
 * 获取处理后的Excel文件二进制（用于前端展示预览表格）
 * 注意：不会触发浏览器下载
 */
export function fetchTuvFormulaFileBlob(fileId) {
  return axios({
    method: 'get',
    url: `${POI_BASE_URL}/tuvFormula/download/${fileId}`,
    responseType: 'blob',
    timeout: POI_DOWNLOAD_TIMEOUT_MS
  }).then(response => response.data)
}

/**
 * 查询文件信息（不包含文件内容）
 * @param {Number} fileId
 */
export function getFileInfo(fileId) {
  return poiRequest.get(`/excel/file/${fileId}`)
}

/**
 * 上传 Allocate 全员公共模板（写入数据库，覆盖旧版；所有人下载模板时得到此文件）
 * @param {File} file
 */
export function uploadAllocateSharedTemplate(file) {
  const formData = new FormData()
  formData.append('file', file)
  return poiRequest.post('/tuvFormula/template/upload', formData, {
    timeout: POI_ASYNC_UPLOAD_TIMEOUT_MS
  })
}

/**
 * 查询当前服务器上的公共模板元信息（无二进制）
 */
export function getAllocateSharedTemplateInfo() {
  return poiRequest.get('/tuvFormula/template/info', {
    timeout: 30000
  })
}

/**
 * 下载 Allocate 模板：服务器已保存公共模板则下载该文件，否则下载系统内置空白说明模板（xlsx）
 */
export function downloadAllocateTemplate() {
  const fallbackName = '瓶颈删除T周_模板.xlsx'
  return axios({
    method: 'get',
    url: `${POI_BASE_URL}/tuvFormula/template/download`,
    responseType: 'blob',
    timeout: POI_DOWNLOAD_TIMEOUT_MS
  }).then(response => {
    const cd = response.headers && response.headers['content-disposition']
    let fileName = fallbackName
    if (cd) {
      const m = /filename\*=UTF-8''([^;]+)|filename="([^"]+)"/i.exec(cd)
      if (m) {
        try {
          fileName = decodeURIComponent((m[1] || m[2] || '').trim())
        } catch (e) {
          fileName = m[2] || fallbackName
        }
      }
    }
    const url = window.URL.createObjectURL(new Blob([response.data]))
    const link = document.createElement('a')
    link.href = url
    link.setAttribute('download', fileName || fallbackName)
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
    return { success: true, fileName }
  })
}

