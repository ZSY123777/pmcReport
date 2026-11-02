import axios from 'axios'

const client = axios.create({
  baseURL: process.env.VUE_APP_PVA_API_BASE_URL || '/pva-api',
  timeout: 60000
})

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
export async function fetchSummaryRows(versionNo) {
  const { data } = await client.get('/quarterly-report/summary', {
    params: { versionNo }
  })
  if (data?.code !== 200) {
    throw new Error(data?.message || '加载汇总明细失败')
  }
  return data.data || []
}
