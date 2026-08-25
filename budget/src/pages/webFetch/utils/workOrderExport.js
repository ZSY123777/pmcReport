import { exportWorkOrderJobExcel } from '../api/workOrderResolveApi'

function fileNameFromDisposition(disposition, fallback) {
  if (!disposition) {
    return fallback
  }
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (utf8 && utf8[1]) {
    try {
      return decodeURIComponent(utf8[1])
    } catch (e) {
      return utf8[1]
    }
  }
  const ascii = /filename="?([^";]+)"?/i.exec(disposition)
  return ascii && ascii[1] ? ascii[1] : fallback
}

function triggerBlobDownload(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.click()
  URL.revokeObjectURL(url)
}

/** 后端 POI 生成 xlsx，前端只下载二进制流 */
export async function downloadWorkOrderExcel(fileName, jobId, orderNos) {
  if (!jobId) {
    throw new Error('缺少任务 ID，无法导出')
  }
  const res = await exportWorkOrderJobExcel(jobId, {
    fileName,
    orderNos: orderNos || []
  })
  const name = fileNameFromDisposition(res.headers['content-disposition'], fileName)
  triggerBlobDownload(new Blob([res.data], {
    type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
  }), name)
}
