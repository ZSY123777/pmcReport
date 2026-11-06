import { createAuthAxios } from '@fileVaultAuth'
import { attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

const authAxios = createAuthAxios()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const BASE = `${POI_BASE_URL}/deploy/version`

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

export function fetchDeployOverview() {
  return call(authAxios.get(`${BASE}/overview`), '加载版本列表失败')
}

export function fetchDeployStatus() {
  return call(authAxios.get(`${BASE}/status`), '加载运行状态失败')
}

export function activateDeployVersion(version, agentOnly = false) {
  return call(
    authAxios.post(`${BASE}/activate`, { version, agentOnly }, { timeout: 60000 }),
    '切换版本失败'
  )
}

export function rollbackDeployVersion() {
  return call(authAxios.post(`${BASE}/rollback`, {}, { timeout: 60000 }), '回滚失败')
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms))
}

/** 本地全量切换典型耗时（秒），用于进度条估算 */
export const DEPLOY_SWITCH_ESTIMATE_SEC = 120

const SWITCH_STAGE_BUCKETS = [
  { untilMs: 8000, label: '同步 release 文件…' },
  { untilMs: 20000, label: '停止旧进程…' },
  { untilMs: 45000, label: '重启 Agent / Executor…' },
  { untilMs: 90000, label: '重启后端 poi-service…' },
  { untilMs: DEPLOY_SWITCH_ESTIMATE_SEC * 1000, label: '重启前端 dev…' },
  { untilMs: Infinity, label: '仍在启动，请稍候…' }
]

function resolveSwitchStageLabel(elapsedMs, backendUp) {
  if (!backendUp && elapsedMs >= 20000) {
    return '重启后端 poi-service…'
  }
  for (const stage of SWITCH_STAGE_BUCKETS) {
    if (elapsedMs < stage.untilMs) return stage.label
  }
  return SWITCH_STAGE_BUCKETS[SWITCH_STAGE_BUCKETS.length - 1].label
}

function buildSwitchProgress(targetVersion, started, estimatedMs, extra = {}) {
  const elapsedMs = Date.now() - started
  const estimatedSec = Math.round(estimatedMs / 1000)
  const elapsedSec = Math.floor(elapsedMs / 1000)
  const remainingSec = Math.max(0, Math.ceil((estimatedMs - elapsedMs) / 1000))
  const backendUp = extra.backendUp !== false
  const stageLabel = resolveSwitchStageLabel(elapsedMs, backendUp)
  const percent = Math.min(95, Math.round((elapsedMs / estimatedMs) * 100))
  return {
    targetVersion,
    elapsedMs,
    elapsedSec,
    estimatedMs,
    estimatedSec,
    remainingSec,
    percent,
    stageLabel,
    backendUp,
    ...extra
  }
}

/** 后端重启期间轮询，直到 activeVersion 匹配或超时；onProgress 用于进度条 */
export async function waitDeployActivateComplete(targetVersion, options = {}) {
  const {
    maxMs = 360000,
    pollInterval = 3000,
    estimatedMs = DEPLOY_SWITCH_ESTIMATE_SEC * 1000,
    onProgress
  } = typeof options === 'number' ? { maxMs: options } : options

  const started = Date.now()
  const report = (extra) => {
    onProgress?.(buildSwitchProgress(targetVersion, started, estimatedMs, extra))
  }

  report({ backendUp: true })
  while (Date.now() - started < maxMs) {
    await sleep(pollInterval)
    try {
      const overview = await fetchDeployOverview()
      if (overview?.activeVersion === targetVersion) {
        onProgress?.({
          ...buildSwitchProgress(targetVersion, started, estimatedMs, { backendUp: true }),
          percent: 100,
          remainingSec: 0,
          stageLabel: '切换完成',
          done: true,
          overview
        })
        return overview
      }
      report({
        backendUp: true,
        agentOk: overview?.agentHealth?.ok !== false,
        activeVersion: overview?.activeVersion
      })
    } catch {
      report({ backendUp: false })
    }
  }
  throw new Error('切换超时（后端可能仍在启动），请稍后刷新页面或查看 部署脚本/scripts/logs/activate-*.log')
}

export function markDeployVersionSuccess(version) {
  return call(authAxios.post(`${BASE}/mark-success`, { version }), '标记成功失败')
}

export function markDeployVersionFailed(version) {
  return call(authAxios.post(`${BASE}/mark-failed`, { version }), '标记失败失败')
}

export function deleteDeployVersion(version) {
  return call(authAxios.post(`${BASE}/delete`, { version }), '删除版本失败')
}

export function fetchDeployNotifyConfig() {
  return call(authAxios.get(`${BASE}/notify-config`), '加载部署私信配置失败')
}

export function saveDeployNotifyConfig(payload) {
  return call(authAxios.put(`${BASE}/notify-config`, payload || {}), '保存部署私信配置失败')
}

/** 切换/回滚完成后通知；Ubuntu 正式环境才会真正发私信 */
export function notifyDeployDeployed(payload) {
  return call(authAxios.post(`${BASE}/notify-deployed`, payload || {}), '部署私信失败')
}

export function testDeployNotify() {
  return call(authAxios.post(`${BASE}/notify-test`, {}), '测试私信失败')
}
