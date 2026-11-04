import axios from 'axios'
import { attachAuthRequest } from '@fileVaultAuth'

const client = axios.create({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 60000
})
client.interceptors.request.use((config) => attachAuthRequest(config))

async function readBlobError(blob) {
  try {
    const text = await blob.text()
    const j = JSON.parse(text)
    return j?.message || text || '请求失败'
  } catch (_) {
    return '请求失败'
  }
}

/**
 * 研发费用-财务：总预算等（year 默认 2026；quarter=q1~q4）
 * @returns {Promise<{ year, quarter, versionNo, unit, yearLabel, totalBudget }>}
 */
export async function fetchFeeSlide(quarter, year = 2026) {
  const { data } = await client.get('/quarterly-report/fee', {
    params: { year, quarter }
  })
  if (data?.code !== 200) {
    throw new Error(data?.message || '加载研发费用数据失败')
  }
  return data.data
}

/** 汇总表：版本号 YYYYMM（如 202610） */
/** 六页数据包（汇总表 → fee/value/opo/raw/fg/wip） */
export async function fetchReportPack(quarter, year = 2026) {
  const { data } = await client.get('/quarterly-report/pack', {
    params: { year, quarter }
  })
  if (data?.code !== 200) {
    throw new Error(data?.message || '加载季度报告失败')
  }
  return data.data
}

export async function fetchSummaryRows(versionNo) {
  const { data } = await client.get('/quarterly-report/summary', {
    params: { versionNo }
  })
  if (data?.code !== 200) {
    throw new Error(data?.message || '加载汇总明细失败')
  }
  return data.data || []
}

/** 下载当前季度的 PPT（服务端明文底板 + pack 数据） */
export async function downloadQuarterlyPpt(quarter, year = 2026) {
  const res = await client.get('/quarterly-report/export-ppt', {
    params: { year, quarter },
    responseType: 'blob',
    timeout: 120000,
    headers: { 'Accept-Encoding': 'identity' }
  })
  const blob = res.data
  const contentType = String(res.headers?.['content-type'] || blob?.type || '')
  if (contentType.includes('application/json')) {
    throw new Error(await readBlobError(blob))
  }
  if (!blob || blob.size < 100) {
    throw new Error(await readBlobError(blob))
  }
  const head = await blob.slice(0, 2).arrayBuffer()
  const bytes = new Uint8Array(head)
  if (bytes[0] !== 0x50 || bytes[1] !== 0x4b) {
    throw new Error('下载的文件不是有效 PPT（可能被代理截断或模板未解密），请联系管理员')
  }
  return blob
}
