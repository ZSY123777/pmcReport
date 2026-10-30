import axios from 'axios'
﻿import { createAuthAxios } from '@fileVaultAuth'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
const POI_DEFAULT_TIMEOUT_MS = 60000
const POI_SPLIT_TIMEOUT_MS = 600000

export const SPLIT_MONTH_CATEGORY = 'split_month_week'
export const SPLIT_MONTH_CATEGORY_LEGACY = 'bottleneck_split_month_week'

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

export function previewFirstMonth(file) {
  const formData = new FormData()
  formData.append('file', file)
  return axios.post(`${resolvePoiDirectBaseUrl()}/split-month/preview-first-month`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: 120000
  }).then(response => response.data)
}

export function splitFirstMonthToWeek(file) {
  const formData = new FormData()
  formData.append('file', file)
  return axios.post(`${resolvePoiDirectBaseUrl()}/split-month/split-first-month-to-week`, formData, {
    headers: { 'Content-Type': 'multipart/form-data' },
    timeout: POI_SPLIT_TIMEOUT_MS
  }).then(response => response.data)
}

function toIntegrateTime(v) {
  if (v == null || v === '') return ''
  const pad = (n) => String(Number(n) || 0).padStart(2, '0')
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

function formatElapsedMs(ms) {
  const n = Number(ms)
  if (!Number.isFinite(n) || n < 0) return ''
  if (n < 1000) return `${Math.round(n)} 毫秒`
  if (n / 1000 < 60) return `${(n / 1000).toFixed(1)} 秒`
  const min = Math.floor(n / 60000)
  const rem = Math.round((n % 60000) / 1000)
  return rem > 0 ? `${min} 分 ${rem} 秒` : `${min} 分`
}

export async function listSplitMonthFiles() {
  const [neuRes, legacyRes] = await Promise.all([
    poiRequest.get('/excel/files', {
      params: { category: SPLIT_MONTH_CATEGORY },
      timeout: 30000
    }),
    poiRequest.get('/excel/files', {
      params: { category: SPLIT_MONTH_CATEGORY_LEGACY },
      timeout: 30000
    })
  ])
  const neu = neuRes && neuRes.code === 200 && Array.isArray(neuRes.data) ? neuRes.data : []
  const legacy = legacyRes && legacyRes.code === 200 && Array.isArray(legacyRes.data) ? legacyRes.data : []
  const merged = [...neu, ...legacy].map((row) => {
    const elapsedMs = row.elapsed_ms ?? row.elapsedMs
    return {
      ...row,
      integrate_time: toIntegrateTime(row.upload_time ?? row.uploadTime ?? row.integrate_time),
      elapsed_ms: elapsedMs,
      elapsed_text: row.elapsed_text || formatElapsedMs(elapsedMs)
    }
  }).sort((a, b) => {
    const ta = Date.parse(String(a.integrate_time || '').replace(' ', 'T')) || 0
    const tb = Date.parse(String(b.integrate_time || '').replace(' ', 'T')) || 0
    return tb - ta
  })
  return { code: 200, data: merged }
}

export function clearSplitMonthHistory() {
  return poiRequest.delete('/split-month/history', { timeout: 30000 })
}

export function downloadSplitMonthFile(fileId, fallbackName) {
  const fallback = (fallbackName && String(fallbackName).trim())
    || `拆月成周_${fileId}.xlsx`
  const url = `${resolvePoiDirectBaseUrl()}/excel/download/${fileId}`
  const link = document.createElement('a')
  link.href = url
  link.rel = 'noopener'
  link.style.display = 'none'
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  return Promise.resolve({ success: true, fileName: fallback })
}
