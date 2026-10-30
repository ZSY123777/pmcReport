/**
 * 材料库存导出 API
 * 前端只传文件二进制；解析/组装/落库/导出均在后端。
 */
import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 600000
})

poiRequest.interceptors.response.use(
  (response) => response.data,
  (error) => {
    console.error('材料库存导出请求失败:', error)
    return Promise.reject(error)
  }
)

/** 上传 zip/xlsx 二进制并导入（导入日期由后端解析开始日决定） */
export function importStockFile(file) {
  const form = new FormData()
  form.append('file', file)
  return poiRequest.post('/materialStockExport/import', form, {
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

/** 导入日期分区列表（倒序） */
export function listDates() {
  return poiRequest.get('/materialStockExport/dates')
}

/** 水位：最近导入分区 */
export function getWatermark() {
  return poiRequest.get('/materialStockExport/watermark')
}

/** 分页查询材料库存 */
export function queryStock(params) {
  return poiRequest.get('/materialStockExport/query', { params })
}

/** 导出 CSV（blob） */
export async function exportStock(params) {
  const res = await axios.get(`${POI_BASE_URL}/materialStockExport/export`, {
    params,
    responseType: 'blob',
    timeout: 600000
  })
  return res
}

export function downloadBlob(res, fallbackName) {
  const disposition = res.headers && (res.headers['content-disposition'] || res.headers['Content-Disposition'])
  let name = fallbackName || '材料库存导出.csv'
  if (disposition) {
    const m = /filename\*=UTF-8''([^;]+)|filename="?([^";]+)"?/i.exec(disposition)
    if (m) {
      try {
        name = decodeURIComponent((m[1] || m[2] || '').trim())
      } catch (e) {
        name = (m[1] || m[2] || name).trim()
      }
    }
  }
  const blob = res.data instanceof Blob ? res.data : new Blob([res.data])
  if (blob.type && blob.type.includes('application/json')) {
    return blob.text().then((text) => {
      let msg = '导出失败'
      try {
        const j = JSON.parse(text)
        msg = j.message || msg
      } catch (e) {
        /* ignore */
      }
      return Promise.reject(new Error(msg))
    })
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = name
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  URL.revokeObjectURL(url)
  return Promise.resolve(name)
}
