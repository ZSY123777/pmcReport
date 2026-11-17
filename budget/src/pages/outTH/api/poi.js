import { createAuthAxios } from '@fileVaultAuth'
import axios from 'axios'
import {
  AUTH_WITH_CREDENTIALS,
  notifyAuthExpired,
  formatApiError,
  attachAuthRequest,
  watchAuthAlign,
  alignInFlight,
  getToken,
  FV_AUTH_HEADER,
  isEmbedRequested,
  notifyParentAuthExpired
} from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 60000,
  withCredentials: true
})

function handleAuthExpired(error) {
  const headers = error?.config?.headers || {}
  const sent = String(headers[FV_AUTH_HEADER] || headers[FV_AUTH_HEADER.toLowerCase()] || '').trim()
  const current = getToken()
  // 改权限触发的对齐，或已经换过的旧请求，不能把整站打回飞书授权
  if (alignInFlight() || (sent && current && sent !== current)) {
    return
  }
  notifyAuthExpired()
  if (isEmbedRequested()) {
    notifyParentAuthExpired()
  }
}

function isAuthExpiredPayload(data) {
  if (!data || typeof data !== 'object') return false
  return Number(data.code) === 401
}

poiRequest.interceptors.request.use(config => attachAuthRequest(config))
watchAuthAlign(poiRequest)

poiRequest.interceptors.response.use(
  response => {
    const data = response.data
    if (data && data.code && data.code !== 200 && data.code !== 0) {
      if (isAuthExpiredPayload(data)) {
        handleAuthExpired(response)
      }
      const error = new Error(data.message || data.msg || '\u8bf7\u6c42\u5931\u8d25')
      error.response = response
      return Promise.reject(error)
    }
    return data
  },
  error => {
    const status = error?.response?.status
    const body = error?.response?.data
    if (status === 401 || isAuthExpiredPayload(body)) {
      handleAuthExpired(error)
      error.message = body?.message || body?.msg || '???????????'
    } else {
      error.message = formatApiError(error, error.message || '\u8bf7\u6c42\u5931\u8d25')
    }
    return Promise.reject(error)
  }
)

export function getOutThLedger(params) {
  return poiRequest.get('/out-th/list', { params })
}

/** ???????form + line ??? */
export function getOutThLedgerReadonly(params) {
  return poiRequest.get('/out-th/ledger-readonly', { params })
}

/** ????? */
export function getOutThForms(params) {
  return poiRequest.get('/out-th/forms', { params })
}

export function getOutThForm(id) {
  return poiRequest.get(`/out-th/forms/${id}`)
}

export function getOutThFormShares(id) {
  return poiRequest.get(`/out-th/forms/${id}/shares`)
}

export function saveOutThFormShares(id, usernames) {
  return poiRequest.put(`/out-th/forms/${id}/shares`, { usernames: usernames || [] })
}

export function createOutThForm(body, fallbackMonth) {
  return poiRequest.post('/out-th/forms', body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

/** ???????????? */
export function createOutThFormFromDetails(payload, fallbackMonth) {
  return poiRequest.post('/out-th/forms/from-details', payload, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function saveOutThAdminRemarks(id, payload) {
  return poiRequest.put(`/out-th/forms/${id}/admin-remarks`, payload || {})
}

export function updateOutThForm(id, body, fallbackMonth) {
  return poiRequest.put(`/out-th/forms/${id}`, body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function deleteOutThForm(id) {
  // POST 避免部分代理拦截 DELETE 导致 Network Error；物料随单据一并删除
  return poiRequest.post(`/out-th/forms/${id}/delete`, {
    deleteMaterials: true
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

/** 全局操作记录（添加/修改/删除等） */
export function getOutThRecentOpLogs(params) {
  return poiRequest.get('/out-th/op-logs', { params })
}

/** 外发泰国页内飞书通知（与框架机器人配置分开） */
export function getOutThFeishuNotify() {
  return poiRequest.get('/out-th/feishu-notify')
}

export function saveOutThFeishuNotify(payload) {
  return poiRequest.put('/out-th/feishu-notify', payload)
}

export function testOutThFeishuGroup(payload) {
  return poiRequest.post('/out-th/feishu-notify/test-group', payload || {})
}

export function testOutThFeishuDm(payload) {
  return poiRequest.post('/out-th/feishu-notify/test-dm', payload || {})
}

export function createOutThFeishuChat(payload) {
  return poiRequest.post('/out-th/feishu-notify/chats', payload)
}

export function updateOutThFeishuChat(id, payload) {
  return poiRequest.put(`/out-th/feishu-notify/chats/${id}`, payload)
}

export function deleteOutThFeishuChat(id) {
  return poiRequest.delete(`/out-th/feishu-notify/chats/${id}`)
}

export function refreshOutThFeishuChatName(id) {
  return poiRequest.post(`/out-th/feishu-notify/chats/${id}/refresh-name`)
}

export function updateOutThFeishuPerson(id, payload) {
  return poiRequest.put(`/out-th/feishu-notify/persons/${id}`, payload)
}

export function getOutThFeishuRecords(params) {
  return poiRequest.get('/out-th/feishu-notify/records', { params })
}

export function getOutThFeishuRecord(id) {
  return poiRequest.get(`/out-th/feishu-notify/records/${id}`)
}

export function getOutThFormNoTrace(id) {
  return poiRequest.get(`/out-th/forms/${id}/form-no-trace`)
}

/** 有数据的月份列表（兼容旧接口；台账已改为按日筛选） */
export function getOutThAvailableMonths() {
  return poiRequest.get('/out-th/available-months')
}

/** 全量状态统计（顶栏） */
export function getOutThStatusStats() {
  return poiRequest.get('/out-th/status-stats')
}

/** 个人首页看板：本人单据状态 + 物料延期 */
export function getOutThHomeBoard() {
  return poiRequest.get('/out-th/home-board')
}

export function saveOutThRemark(payload) {
  return poiRequest.post('/out-th/remark/save', payload)
}

export function saveOutThFillData(payload) {
  return poiRequest.post('/out-th/fill/save', payload)
}

/** ??????????????detail / todo? */
export function deleteOutThRange(params) {
  return poiRequest.delete('/out-th/range', { params })
}

/** ??????????fallbackMonth ???? month_key????????? */
export function createOutThDetail(body, fallbackMonth) {
  return poiRequest.post('/out-th/detail', body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

/** ? id ??????? */
export function updateOutThDetail(id, body, fallbackMonth) {
  return poiRequest.put(`/out-th/detail/${id}`, body, {
    params: fallbackMonth ? { fallbackMonth } : {}
  })
}

export function saveOutThExtendedEntries(rows) {
  return poiRequest.post('/out-th/extended-entries/save', { rows })
}

/** ?????? */
export function getOutThExtendedEntryHistory(params) {
  return poiRequest.get('/out-th/extended-entries/history', { params })
}

/** ? id ??????? */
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

/** ?????????????? */
export function changeOutThStatus(payload) {
  return poiRequest.put('/out-th/status/change', payload)
}

/** ?????? */
export function changeOutThStatusBatch(payload) {
  return poiRequest.put('/out-th/status/change-batch', payload)
}

/** ???????? */
export function pushOutThDetailsToTodo(detailIds) {
  return poiRequest.post('/out-th/todo/from-details', { detailIds })
}

/** ???????? */
export function getOutThStatusLogs(params) {
  return poiRequest.get('/out-th/status/logs', { params })
}

export function getOutThPageAdminMe() {
  return poiRequest.get('/out-th/page-admins/me')
}

export function listOutThPageAdmins() {
  return poiRequest.get('/out-th/page-admins')
}

export function listOutThShareCandidates() {
  return poiRequest.get('/out-th/share-candidates')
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

export function getOutThCustomsPendingCount() {
  return poiRequest.get('/out-th/customs-models/pending-count')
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

export function confirmOutThCustomsModels(ids) {
  return poiRequest.post('/out-th/customs-models/confirm', { ids: ids || [] })
}

export function listOutThWarehouseLocations() {
  return poiRequest.get('/out-th/warehouse-locations')
}

export function createOutThWarehouseLocationsBatch(rows) {
  return poiRequest.post('/out-th/warehouse-locations/batch', { rows })
}

/** ???????????????? */
export function createOutThWarehouseLocation(payload) {
  return poiRequest.post('/out-th/warehouse-locations', payload)
}

export function updateOutThWarehouseLocation(id, payload) {
  return poiRequest.put(`/out-th/warehouse-locations/${id}`, payload)
}

export function deleteOutThWarehouseLocation(id) {
  return poiRequest.delete(`/out-th/warehouse-locations/${id}`)
}

/** ?????????????? */
export function listOutThFiles() {
  return poiRequest.get('/out-th/files')
}

/** ????????? */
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

/** ???????? blob? */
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
    let message = '????'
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
      let message = '????'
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
      error.message = formatApiError(error, '????')
    }
    throw error
  }
}

/** ?????????xlsx? */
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
      let message = '????'
      try {
        const json = JSON.parse(text)
        message = json.message || json.msg || message
      } catch {
        message = text || message
      }
      throw new Error(message)
    }
    const disposition = response.headers['content-disposition']
    let filename = `OutTH_??_${Date.now()}.xlsx`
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
      error.message = formatApiError(error, '????')
    }
    throw error
  }
}

/** ??? / ??????????MTR ???? */
export function autofillOutThMaterialByPartNos(partNoList, projectNoList) {
  const body = {}
  if (Array.isArray(partNoList) && partNoList.length) body.partNoList = partNoList
  if (Array.isArray(projectNoList) && projectNoList.length) body.projectNoList = projectNoList
  return poiRequest.post('/out-th/material-autofill', body)
}

/** ?????? Vw_MtrBasicInfo.Rev */
export function fetchOutThMaterialRevs(partNoList) {
  const body = {}
  if (Array.isArray(partNoList) && partNoList.length) body.partNoList = partNoList
  return poiRequest.post('/out-th/material-revs', body)
}
