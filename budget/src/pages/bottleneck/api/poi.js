/**
 * POI 服务 — 瓶颈明细「集成数据（公式版 / 数值版）」
 */
import axios from 'axios'
import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const POI_DEFAULT_TIMEOUT_MS = 60000
const POI_INTEGRATE_TIMEOUT_MS = 600000 // 10 分钟

/** 大文件下载/进度轮询基址：开发环境直连后端，避免 devServer 代理与长 POST 争抢连接 */
function resolvePoiDirectBaseUrl() {
  const direct = process.env.VUE_APP_POI_DIRECT_URL
  if (direct) {
    return String(direct).replace(/\/$/, '')
  }
  if (process.env.NODE_ENV === 'development') {
    return 'http://localhost:8081/poi-api'
  }
  return POI_BASE_URL.replace(/\/$/, '')
}

/** @deprecated 使用 resolvePoiDirectBaseUrl */
function resolvePoiDownloadBaseUrl() {
  return resolvePoiDirectBaseUrl()
}

export const BOTTLENECK_CATEGORY_FORMULA = 'bottleneck_integrate_formula'
export const BOTTLENECK_CATEGORY_FORMULA_UNMERGE = 'bottleneck_integrate_formula_unmerge'
export const BOTTLENECK_CATEGORY_VALUE = 'bottleneck_integrate_value'
export const BOTTLENECK_CATEGORY_SPLIT_MONTH = 'split_month_week'
export const BOTTLENECK_CATEGORY_SPLIT_MONTH_LEGACY = 'bottleneck_split_month_week'

const poiRequest = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: POI_DEFAULT_TIMEOUT_MS
})

poiRequest.interceptors.response.use(
  response => response.data,
  error => {
    console.error('POI 服务请求失败:', error)
    return Promise.reject(error)
  }
)

function postIntegrate(path, file, selectedModels = [], progressJobId = '') {
  const formData = new FormData()
  formData.append('file', file)
  if (progressJobId) {
    formData.append('progress_job_id', String(progressJobId))
  }
  if (Array.isArray(selectedModels) && selectedModels.length) {
    const cleaned = selectedModels
      .map(m => (m == null ? '' : String(m).trim()))
      .filter(Boolean)
    // 机种名常含英文逗号；Spring List 绑定会按逗号拆段，必须整段 JSON 传递
    if (cleaned.length) {
      formData.append('selected_models_json', JSON.stringify(cleaned))
    }
  }
  // 开发环境直连 8081，避免 webpack 代理与进度轮询抢同一条长连接 → 前端 Network Error、后端其实已跑完
  // 不要手写 Content-Type：须由浏览器/axios 自动带 multipart boundary
  return axios.post(`${resolvePoiDirectBaseUrl()}${path}`, formData, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  }).then(response => response.data)
}

/**
 * 解析上传文件，返回可集成机种列表
 * @param {File} file
 */
export function previewBottleneckModels(file) {
  return postIntegrate('/bottleneck/preview-models', file)
}

/**
 * 下载瓶颈明细填写模板（含大量示例数据）
 */
export function downloadBottleneckTemplate() {
  const base = resolvePoiDirectBaseUrl()
  const url = `${base}/bottleneck/template/download`
  const link = document.createElement('a')
  link.href = url
  link.rel = 'noopener'
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  return Promise.resolve({ success: true })
}

/**
 * 上传 Excel 并执行集成数据（公式版）
 * @param {File} file
 * @param {string[]} [selectedModels]
 */
export function integrateBottleneckFormula(file, selectedModels = [], progressJobId = '') {
  return postIntegrate('/bottleneck/integrate-formula', file, selectedModels, progressJobId)
}

/**
 * 上传 Excel 并执行集成数据（公式版，单料号不合并 I 列）
 * @param {File} file
 * @param {string[]} [selectedModels]
 */
export function integrateBottleneckFormulaUnmerge(file, selectedModels = [], progressJobId = '') {
  return postIntegrate('/bottleneck/integrate-formula-unmerge-pn', file, selectedModels, progressJobId)
}

/**
 * 上传 Excel 并执行集成数据（数值版）
 * @param {File} file
 * @param {string[]} [selectedModels]
 */
export function integrateBottleneckValue(file, selectedModels = [], progressJobId = '') {
  return postIntegrate('/bottleneck/integrate-value', file, selectedModels, progressJobId)
}

export function previewSplitFirstMonth(file) {
  return postIntegrate('/split-month/preview-first-month', file)
}

export function splitBottleneckFirstMonthToWeek(file, selectedSheets = []) {
  const formData = new FormData()
  formData.append('file', file)
  if (Array.isArray(selectedSheets)) {
    selectedSheets.filter(Boolean).forEach(s => formData.append('selected_sheets', String(s)))
  }
  return axios.post(`${resolvePoiDirectBaseUrl()}/split-month/split-first-month-to-week`, formData, {
    timeout: POI_INTEGRATE_TIMEOUT_MS
  }).then(response => response.data)
}

/**
 * 轮询瓶颈集成实时进度。开发环境直连 8081，与长 POST 错开 webpack 代理连接。
 */
export function getBottleneckIntegrateProgress(jobId = '') {
  return axios.get(`${resolvePoiDirectBaseUrl()}/bottleneck/integrate-progress`, {
    timeout: 8000,
    params: jobId ? { jobId } : undefined
  }).then(response => response.data)
}

/**
 * 查询历史集成结果列表（公式版 + 数值版）
 */
export async function listBottleneckIntegrateFiles() {
  const [formulaRes, formulaUnmergeRes, valueRes, splitRes, splitLegacyRes] = await Promise.all([
    poiRequest.get('/excel/files', {
      params: { category: BOTTLENECK_CATEGORY_FORMULA },
      timeout: 30000
    }),
    poiRequest.get('/excel/files', {
      params: { category: BOTTLENECK_CATEGORY_FORMULA_UNMERGE },
      timeout: 30000
    }),
    poiRequest.get('/excel/files', {
      params: { category: BOTTLENECK_CATEGORY_VALUE },
      timeout: 30000
    }),
    poiRequest.get('/excel/files', {
      params: { category: BOTTLENECK_CATEGORY_SPLIT_MONTH },
      timeout: 30000
    }),
    poiRequest.get('/excel/files', {
      params: { category: BOTTLENECK_CATEGORY_SPLIT_MONTH_LEGACY },
      timeout: 30000
    })
  ])
  const formulaList = formulaRes && formulaRes.code === 200 && Array.isArray(formulaRes.data)
    ? formulaRes.data
    : []
  const formulaUnmergeList = formulaUnmergeRes && formulaUnmergeRes.code === 200
    && Array.isArray(formulaUnmergeRes.data)
    ? formulaUnmergeRes.data
    : []
  const valueList = valueRes && valueRes.code === 200 && Array.isArray(valueRes.data)
    ? valueRes.data
    : []
  const splitList = [
    ...(splitRes && splitRes.code === 200 && Array.isArray(splitRes.data) ? splitRes.data : []),
    ...(splitLegacyRes && splitLegacyRes.code === 200 && Array.isArray(splitLegacyRes.data) ? splitLegacyRes.data : [])
  ]

  const pad = (n) => String(Number(n) || 0).padStart(2, '0')
  const toIntegrateTime = (v) => {
    if (v == null || v === '') return ''
    if (Array.isArray(v) && v.length >= 3) {
      const [y, m, d, h = 0, mi = 0, s = 0] = v
      return `${y}-${pad(m)}-${pad(d)} ${pad(h)}:${pad(mi)}:${pad(Math.floor(Number(s) || 0))}`
    }
    if (typeof v === 'string') {
      return v.replace('T', ' ').replace(/\.\d+$/, '').slice(0, 19)
    }
    if (typeof v === 'number' && Number.isFinite(v)) {
      const d = new Date(v)
      if (!Number.isNaN(d.getTime())) {
        return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
      }
    }
    return String(v)
  }
  const toSortTs = (row) => {
    const text = row.integrate_time || toIntegrateTime(row.upload_time ?? row.uploadTime)
    if (!text) return 0
    const t = Date.parse(text.replace(' ', 'T'))
    return Number.isFinite(t) ? t : 0
  }

  const formatElapsedMs = (ms) => {
    const n = Number(ms)
    if (!Number.isFinite(n) || n < 0) return ''
    if (n < 1000) return `${Math.round(n)} 毫秒`
    if (n / 1000 < 60) return `${(n / 1000).toFixed(1)} 秒`
    const min = Math.floor(n / 60000)
    const rem = Math.round((n % 60000) / 1000)
    return rem > 0 ? `${min} 分 ${rem} 秒` : `${min} 分`
  }

  const merged = [...formulaList, ...formulaUnmergeList, ...valueList, ...splitList].map((row) => {
    const elapsedMs = row.elapsed_ms ?? row.elapsedMs
    return {
      ...row,
      integrate_time: toIntegrateTime(row.upload_time ?? row.uploadTime ?? row.integrate_time),
      elapsed_ms: elapsedMs,
      elapsed_text: row.elapsed_text || formatElapsedMs(elapsedMs)
    }
  }).sort((a, b) => toSortTs(b) - toSortTs(a))
  return { code: 200, data: merged }
}

export function clearBottleneckIntegrateHistory() {
  return Promise.all([
    poiRequest.delete('/bottleneck/history', { timeout: 30000 }),
    poiRequest.delete('/split-month/history', { timeout: 30000 })
  ]).then(([bnRes]) => bnRes)
}

export function bottleneckIntegrateModeLabel(category) {
  if (category === BOTTLENECK_CATEGORY_VALUE) return '数值版'
  if (category === BOTTLENECK_CATEGORY_FORMULA) return '公式版'
  if (category === BOTTLENECK_CATEGORY_FORMULA_UNMERGE) return '不合并公式'
  if (category === BOTTLENECK_CATEGORY_SPLIT_MONTH || category === BOTTLENECK_CATEGORY_SPLIT_MONTH_LEGACY) {
    return '拆月成周'
  }
  return '—'
}

/**
 * 下载集成后的 Excel（浏览器原生下载，避免 devServer 代理 + axios blob 截断大文件）
 * @param {number} fileId
 * @param {string} [fallbackName]
 */
export function downloadBottleneckFile(fileId, fallbackName) {
  const fallback = (fallbackName && String(fallbackName).trim())
    || `瓶颈明细汇总_集成公式_${fileId}.xlsm`
  const base = resolvePoiDownloadBaseUrl()
  const url = `${base}/excel/download/${fileId}`

  const link = document.createElement('a')
  link.href = url
  link.rel = 'noopener'
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  return Promise.resolve({ success: true, fileName: fallback })
}
