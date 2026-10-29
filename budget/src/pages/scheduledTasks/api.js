import { createAuthAxios } from '@fileVaultAuth'
import { attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

const authAxios = createAuthAxios()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const BASE = `${POI_BASE_URL}/scheduled-tasks`

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  throw new Error(String(body.message || body.msg || fallback))
}

async function call(promise, fallback) {
  try {
    const res = await promise
    return unwrap(res.data, fallback)
  } catch (e) {
    if (e?.response?.data?.message) throw new Error(e.response.data.message)
    throw e
  }
}

function taskPath(id) {
  return `${BASE}/${encodeURIComponent(id)}`
}

/** @returns {Promise<{ items: Array, summary: object }>} */
export function fetchScheduledTasks() {
  return call(authAxios.get(BASE), '加载定时任务失败')
}

export function updateScheduledTask(id, payload) {
  return call(authAxios.put(taskPath(id), payload), '保存定时任务失败')
}

export function pauseScheduledTask(id) {
  return call(authAxios.post(taskPath(id) + '/pause'), '暂停失败')
}

export function resumeScheduledTask(id) {
  return call(authAxios.post(taskPath(id) + '/resume'), '恢复失败')
}

export function runScheduledTaskNow(id) {
  return call(authAxios.post(taskPath(id) + '/run-now'), '立刻执行失败')
}

export function fetchScheduledTaskRuns(params = {}) {
  return call(authAxios.get(`${BASE}/runs`, { params }), '加载运行日志失败')
}

export function fetchScheduledTaskRunDetail(runId) {
  return call(authAxios.get(`${BASE}/runs/${encodeURIComponent(runId)}`), '加载运行详情失败')
}
