/**
 * POI服务API接口 - BomCalc
 */
import axios from 'axios'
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
 * 导入Excel文件并计算大替代组
 * @param {File} file - Excel文件
 * @returns {Promise}
 */
export function calculateBomCalc(file) {
  const formData = new FormData()
  formData.append('file', file)
  
  return poiRequest.post('/bomCalc/calculate', formData)
}

/**
 * 下载处理后的Excel文件
 * @param {Number} fileId - 文件ID
 * @returns {Promise} 返回文件Blob
 */
export function downloadBomCalcFile(fileId) {
  return getFileInfo(fileId).then(fileInfo => {
    const fileName = fileInfo.data?.file_name || fileInfo.data?.fileName || `bomCalc_${fileId}.xlsx`
    console.log('📁 查询到文件信息，文件名:', fileName)
    
    return axios({
      method: 'get',
      url: `${POI_BASE_URL}/bomCalc/download/${fileId}`,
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
 * 查询文件信息（不包含文件内容）
 * @param {Number} fileId - 文件ID
 * @returns {Promise} 返回文件信息
 */
export function getFileInfo(fileId) {
  return poiRequest.get(`/excel/file/${fileId}`)
}

