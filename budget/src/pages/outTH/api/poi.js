import axios from 'axios'
import { AUTH_WITH_CREDENTIALS, clearAuth, formatApiError, attachAuthRequest } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = axios.create({
  baseURL: POI_BASE_URL,
  timeout: 60000,
  withCredentials: true
  // 不设全局 Content-Type：无 body 的请求带 application/json 易触发代理/预检异常
})

poiRequest.interceptors.request.use(config => attachAuthRequest(config))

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
      // embed 子页勿立刻清登录：交给 FileVaultAuthShell 向父页重同步
      const embed =
        typeof window !== 'undefined' &&
        (() => {
          try {
            return new URLSearchParams(window.location.search).get('embed') === '1'
          } catch {
            return false
          }
        })()
      if (!embed) {
        clearAuth()
      }
      error.message = error?.response?.data?.message || '登录已失效，请重新登录'
    } else {
      error.message = formatApiError(error, error.message || '请求失败')
    }
    return Promise.reject(error)
  }
)

export function getOutThLedger(params) {
  return poiRequest.get('/out-th/list', { params })
}

/** 只读明细台账（form + line 投影） */
export function getOutThLedgerReadonly(params) {
  return poiRequest.get('/out-th/ledger-readonly', { params })
}

/** 单据头列表 */
export function getOutThForms(params) {
  return poiRequest.get('/out-th/forms', { params })
}

export function getOutThForm(id) {
  return poiRequest.get(`/out-th/forms/${id}`)
}

export function createOutThForm(body, fallbackMonth) {
  return poiRequest.post('/out-th/forms', body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

/** 从无表单物料勾选创建单据 */
export function createOutThFormFromDetails(payload, fallbackMonth) {
  return poiRequest.post('/out-th/forms/from-details', payload, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function updateOutThForm(id, body, fallbackMonth) {
  return poiRequest.put(`/out-th/forms/${id}`, body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function deleteOutThForm(id, { deleteMaterials = false } = {}) {
  // 用 POST，避免 DELETE 被代理/网关拦截后前端只看到 Network Error
  return poiRequest.post(`/out-th/forms/${id}/delete`, {
    deleteMaterials: !!deleteMaterials
  })
}

export function changeOutThFormStatus(id, payload) {
  return poiRequest.put(`/out-th/forms/${id}/status`, payload)
}

export function changeOutThFormStatusBatch(payload) {
  return poiRequest.put('/out-th/forms/status/change-batch', payload)
}

export function splitOutThForm(id, payload) {
  return poiRequest.post(`/out-th/forms/${id}/split`, payload)
}

export function mergeOutThForms(payload) {
  return poiRequest.post('/out-th/forms/merge', payload)
}

export function pushOutThFormsToTodo(formIds) {
  return poiRequest.post('/out-th/forms/todo', { formIds })
}

export function removeOutThFormsFromTodo(formIds) {
  return poiRequest.delete('/out-th/forms/todo', { data: { formIds } })
}

export function getOutThFormStatusLogs(id) {
  return poiRequest.get(`/out-th/forms/${id}/status/logs`)
}

export function getOutThFormOpLogs(id) {
  return poiRequest.get(`/out-th/forms/${id}/op-logs`)
}

export function getOutThFormNoTrace(id) {
  return poiRequest.get(`/out-th/forms/${id}/form-no-trace`)
}

/** 有台账数据的月份列表（YYYY-MM） */
export function getOutThAvailableMonths() {
  return poiRequest.get('/out-th/available-months')
}

/** 全量状态统计（不受当前月份范围限制） */
export function getOutThStatusStats() {
  return poiRequest.get('/out-th/status-stats')
}

export function saveOutThRemark(payload) {
  return poiRequest.post('/out-th/remark/save', payload)
}

export function saveOutThFillData(payload) {
  return poiRequest.post('/out-th/fill/save', payload)
}

/** 按月份范围删除当前页签数据（detail / todo） */
export function deleteOutThRange(params) {
  return poiRequest.delete('/out-th/range', { params })
}

/** 新增一条外发单详细；fallbackMonth 用于推算 month_key（外发时间为空时） */
export function createOutThDetail(body, fallbackMonth) {
  return poiRequest.post('/out-th/detail', body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

/** 按 id 修改外发单详细 */
export function updateOutThDetail(id, body, fallbackMonth) {
  return poiRequest.put(`/out-th/detail/${id}`, body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function saveOutThExtendedEntries(rows) {
  return poiRequest.post('/out-th/extended-entries/save', { rows })
}

/** 扩展录入历史 */
export function getOutThExtendedEntryHistory(params) {
  return poiRequest.get('/out-th/extended-entries/history', { params })
}

/** 按 id 删除外发单详细 */
export function deleteOutThDetail(id) {
  return poiRequest.delete(`/out-th/detail/${id}`)
}

export function createOutThTodo(body, fallbackMonth) {
  return poiRequest.post('/out-th/todo', body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function updateOutThTodo(id, body, fallbackMonth) {
  return poiRequest.put(`/out-th/todo/${id}`, body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function deleteOutThTodo(id) {
  return poiRequest.delete(`/out-th/todo/${id}`)
}

/** 管理员变更状态（需填写原因） */
export function changeOutThStatus(payload) {
  return poiRequest.put('/out-th/status/change', payload)
}

/** 批量变更状态 */
export function changeOutThStatusBatch(payload) {
  return poiRequest.put('/out-th/status/change-batch', payload)
}

/** 列表勾选放入待办 */
export function pushOutThDetailsToTodo(detailIds) {
  return poiRequest.post('/out-th/todo/from-details', { detailIds })
}

/** 查询状态变更记录 */
export function getOutThStatusLogs(params) {
  return poiRequest.get('/out-th/status/logs', { params })
}

export function getOutThPageAdminMe() {
  return poiRequest.get('/out-th/page-admins/me')
}

export function listOutThPageAdmins() {
  return poiRequest.get('/out-th/page-admins')
}

export function addOutThPageAdmin(username, roleCode) {
  return poiRequest.post('/out-th/page-admins', { username, roleCode })
}

export function removeOutThPageAdmin(username) {
  return poiRequest.delete('/out-th/page-admins', { params: { username } })
}

export function listOutThBlockedModels() {
  return poiRequest.get('/out-th/blocked-models')
}

export function createOutThBlockedModel(model, remark = '') {
  return poiRequest.post('/out-th/blocked-models', { model, remark })
}

export function createOutThBlockedModelsBatch(models, remark = '') {
  return poiRequest.post('/out-th/blocked-models/batch', { models, remark })
}

export function updateOutThBlockedModel(id, model, remark = '') {
  return poiRequest.put(`/out-th/blocked-models/${id}`, { model, remark })
}

export function deleteOutThBlockedModel(id) {
  return poiRequest.delete(`/out-th/blocked-models/${id}`)
}

export function listOutThCustomsModels() {
  return poiRequest.get('/out-th/customs-models')
}

export function createOutThCustomsModelsBatch(rows) {
  return poiRequest.post('/out-th/customs-models/batch', { rows })
}

export function updateOutThCustomsModel(id, model, productName = '') {
  return poiRequest.put(`/out-th/customs-models/${id}`, { model, productName })
}

export function deleteOutThCustomsModel(id) {
  return poiRequest.delete(`/out-th/customs-models/${id}`)
}

export function listOutThWarehouseLocations() {
  return poiRequest.get('/out-th/warehouse-locations')
}

export function createOutThWarehouseLocationsBatch(rows) {
  return poiRequest.post('/out-th/warehouse-locations/batch', { rows })
}

/** 单条新增（批量导入失败时的兜底） */
export function createOutThWarehouseLocation(payload) {
  return poiRequest.post('/out-th/warehouse-locations', payload)
}

export function updateOutThWarehouseLocation(id, payload) {
  return poiRequest.put(`/out-th/warehouse-locations/${id}`, payload)
}

export function deleteOutThWarehouseLocation(id) {
  return poiRequest.delete(`/out-th/warehouse-locations/${id}`)
}

/** 管理员文件记录列表（元数据） */
export function listOutThFiles() {
  return poiRequest.get('/out-th/files')
}

/** 上传源文件（原样） */
export function uploadOutThFile(file, remark = '') {
  const form = new FormData()
  form.append('file', file)
  if (remark) form.append('remark', remark)
  return poiRequest.post('/out-th/files', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 300000
  })
}

export function deleteOutThFile(id) {
  return poiRequest.delete(`/out-th/files/${id}`)
}

/** 下载源文件（原样 blob） */
export async function downloadOutThFile(id, fallbackName = 'download') {
  const base = (poiRequest.defaults.baseURL || '').replace(/\/$/, '')
  const url = `${base}/out-th/files/${id}/download`
  const response = await axios.get(url, {
    responseType: 'blob',
    timeout: 300000,
    ...AUTH_WITH_CREDENTIALS
  })
  const blob = response.data
  if (blob?.type?.includes('application/json')) {
    const text = await blob.text()
    let message = '下载失败'
    try {
      const json = JSON.parse(text)
      message = json.message || json.msg || message
    } catch {
      message = text || message
    }
    throw new Error(message)
  }
  const disposition = response.headers['content-disposition']
  let filename = fallbackName
  if (disposition) {
    const match = disposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i)
      || disposition.match(/filename=["']?([^"';]+)["']?/i)
    if (match && match[1]) filename = decodeURIComponent(match[1].trim())
  }
  const link = document.createElement('a')
  link.href = URL.createObjectURL(blob)
  link.download = filename
  link.click()
  URL.revokeObjectURL(link.href)
}

export async function exportOutThData(payload) {
  const base = (poiRequest.defaults.baseURL || '').replace(/\/$/, '')
  const url = `${base}/out-th/export`
  try {
    const response = await axios.post(url, payload, {
      responseType: 'blob',
      timeout: 120000,
      headers: { 'Content-Type': 'application/json' },
      ...AUTH_WITH_CREDENTIALS
    })
    const blob = response.data
    if (blob?.type?.includes('application/json')) {
      const text = await blob.text()
      let message = '导出失败'
      try {
        const json = JSON.parse(text)
        message = json.message || json.msg || message
      } catch {
        message = text || message
      }
      throw new Error(message)
    }
    const disposition = response.headers['content-disposition']
    let filename = `OutTH_${Date.now()}.csv`
    if (disposition) {
      const match = disposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i) || disposition.match(/filename=["']?([^"';]+)["']?/i)
      if (match && match[1]) filename = decodeURIComponent(match[1].trim())
    }
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = filename
    link.click()
    URL.revokeObjectURL(link.href)
  } catch (error) {
    if (error?.response?.data instanceof Blob) {
      try {
        const text = await error.response.data.text()
        const json = JSON.parse(text)
        error.message = json.message || json.msg || error.message
      } catch {
        /* keep original message */
      }
    }
    if (!error.message) {
      error.message = formatApiError(error, '导出失败')
    }
    throw error
  }
}

/** 导出：可选工作表（xlsx） */
export async function exportOutThAll(payload) {
  const base = (poiRequest.defaults.baseURL || '').replace(/\/$/, '')
  const url = `${base}/out-th/export-all`
  try {
    const response = await axios.post(url, payload || {}, {
      responseType: 'blob',
      timeout: 180000,
      headers: { 'Content-Type': 'application/json' },
      ...AUTH_WITH_CREDENTIALS
    })
    const blob = response.data
    if (blob?.type?.includes('application/json')) {
      const text = await blob.text()
      let message = '导出失败'
      try {
        const json = JSON.parse(text)
        message = json.message || json.msg || message
      } catch {
        message = text || message
      }
      throw new Error(message)
    }
    const disposition = response.headers['content-disposition']
    let filename = `OutTH_全部_${Date.now()}.xlsx`
    if (disposition) {
      const match = disposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i) || disposition.match(/filename=["']?([^"';]+)["']?/i)
      if (match && match[1]) filename = decodeURIComponent(match[1].trim())
    }
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = filename
    link.click()
    URL.revokeObjectURL(link.href)
  } catch (error) {
    if (error?.response?.data instanceof Blob) {
      try {
        const text = await error.response.data.text()
        const json = JSON.parse(text)
        error.message = json.message || json.msg || error.message
      } catch {
        /* keep */
      }
    }
    if (!error.message) {
      error.message = formatApiError(error, '导出失败')
    }
    throw error
  }
}

/** 按料号批量自动获取项目 / 项目号 / 描述（MTR 查询库） */
export function autofillOutThMaterialByPartNos(partNoList) {
  return poiRequest.post('/out-th/material-autofill', { partNoList })
}
