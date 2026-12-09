import { createAuthAxios } from '../../../modules/fileVaultAuth/createAuthAxios'
import { withMc } from '../../pvaShared/mc'

const API_BASE = process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api'

const request = createAuthAxios({
  baseURL: API_BASE,
  timeout: 300000
})

/**
 * 后端 message 提取（兼容 code=500 但 HTTP 200）。
 *
 * <p>⚠️ 顺序很重要：axios 的 Error 对象本身就带 message="Network Error"，
 * 必须先判断「有没有拿到 HTTP 响应」。否则会把 axios 的英文兜底文案
 * 当成后端提示原样弹出来，用户看到 "Network Error" 完全不知道该怎么办。</p>
 */
function assertPvaOk (res) {
  const body = res?.data
  if (!body || typeof body !== 'object') {
    throw new Error('服务端返回格式异常')
  }
  if (body.code !== 200 && body.code !== 0) {
    const err = new Error(body.message || `操作失败（code=${body.code}）`)
    err.response = res
    throw err
  }
  return res
}

export function readError (errOrRes) {
  const msg0 = String(errOrRes?.message || '')
  if (!errOrRes?.response) {
    if (errOrRes?.code === 'ERR_NETWORK' || /Network Error/i.test(msg0)) {
      return '上传连接被中断。常见原因：① 文件过大，服务端清洗时间超出代理超时；'
        + '② pva-api(8082) 重启中或内存不足。'
        + '请到列表里确认是否已经生成；若没有，稍后重试。'
    }
    if (errOrRes?.code === 'ECONNABORTED' || /timeout/i.test(msg0)) {
      return '请求超时。大文件清洗需要时间（587MB 可能要十几分钟），'
        + '请到列表里查看是否已生成；仍未出现就再试一次。'
    }
    return msg0 || '请求失败（没有收到服务端响应）'
  }
  const body = errOrRes?.response?.data
  if (body && typeof body === 'object' && body.message) return String(body.message)
  const status = errOrRes?.response?.status
  if (status === 413) return '文件超过服务端允许的大小上限（当前 1GB）'
  if (status === 401) return '登录已失效，请重新登录'
  if (status === 504) return '网关超时：文件太大，清洗时间超出 nginx 等待上限'
  if (status >= 500) return `服务端处理失败（HTTP ${status}），文件可能过大或已损坏`
  return errOrRes?.message || `请求失败（HTTP ${status || '?'}）`
}

/** 权限摘要 + 保留策略（保留天数、已用磁盘）。 */
export function getScope () {
  return request.get('/data-clean/scope', { params: withMc() })
}

/** 清洗记录列表（普通用户只看自己的，管理员看全部）。 */
export function listArchives () {
  return request.get('/data-clean/list', { params: withMc() })
}

/**
 * 上传并清洗。
 *
 * <p>超大文件（500MB+）上传 + 服务端清洗在同一个请求里完成，
 * 所以超时给到 30 分钟，并在上传进度到 100% 后继续显示「清洗中」。</p>
 */
export function uploadAndClean (file, onProgress) {
  const fd = new FormData()
  fd.append('file', file)
  return request.post('/data-clean/upload', fd, {
    params: withMc(),
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 1800000,
    onUploadProgress: (e) => {
      if (typeof onProgress === 'function' && e.total) {
        onProgress(Math.round((e.loaded / e.total) * 100))
      }
    }
  }).then(assertPvaOk)
}

/** 下载清洗后的文件（responseType=blob）。 */
export function fetchCleanFile (id) {
  return request.get(`/data-clean/${id}/download`, {
    params: withMc(),
    responseType: 'blob',
    timeout: 1800000
  })
}

/** 删除一份清洗结果（上传人 / 管理员）。 */
export function deleteArchive (id) {
  return request.delete(`/data-clean/${id}`, { params: withMc() })
}

/** 手动清理过期文件（管理员）。 */
export function purgeExpired () {
  return request.post('/data-clean/purge', null, { params: withMc(), timeout: 120000 })
}

/**
 * 浏览器下载 blob。
 *
 * <p>{@code revokeObjectURL} 不能紧跟在 click() 后面 ——
 * 现代浏览器的下载是异步读取的，立刻释放会表现为「点了没反应」。</p>
 */
export function downloadBlob (blob, filename) {
  if (!(blob instanceof Blob)) {
    throw new Error('下载内容不是文件')
  }
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.style.display = 'none'
  document.body.appendChild(a)
  a.click()
  setTimeout(() => {
    try { a.remove() } catch (e) { /* 忽略 */ }
    try { URL.revokeObjectURL(url) } catch (e) { /* 忽略 */ }
  }, 1000)
}
