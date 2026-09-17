/** 看板金额展示单位：百万元（原始值 ÷ 1,000,000） */
export const BW = 1000000
export const VALUE_UNIT = '百万'

export function num(v) {
  const n = Number(String(v ?? '').replace(/,/g, ''))
  return Number.isFinite(n) ? n : 0
}

export function formatValue(v) {
  const x = num(v) / BW
  if (!Number.isFinite(x)) return '0.00'
  return x.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
}

/** 图表轴/柱标签：过小则不显示 */
export function labelValue(v) {
  const x = num(v) / BW
  if (!Number.isFinite(x) || Math.abs(x) < 0.5) return ''
  return x.toFixed(2)
}

export function pct(part, all) {
  if (!all) return '—'
  return `${((num(part) / num(all)) * 100).toFixed(1)}%`
}

/** @deprecated 兼容旧名，等同 formatValue */
export const formatYi = formatValue
/** @deprecated 兼容旧名，等同 labelValue */
export const labelYi = labelValue
