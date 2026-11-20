/**
 * 良率：与汇总页 / PpGridSubmit.parseYieldValue、PpSheetBrowser.formatPercent 一致。
 * 界面 84%（用户可填 84 或 84%）；入库为小数 0.84（>1 且 ≤100 时按百分数除 100）。
 */

export function parseYieldNumber(raw) {
  if (raw == null || raw === '') return null
  const s = String(raw).trim().replace(/%/g, '').replace(/,/g, '')
  if (!s || s === '-') return null
  const n = Number(s)
  if (!Number.isFinite(n)) return null
  if (Math.abs(n) > 1 && Math.abs(n) <= 100) return n / 100
  return n
}

export function formatYieldDisplay(v) {
  const n = parseYieldNumber(v)
  if (n == null) {
    const s = String(v ?? '').trim()
    return s
  }
  const pct = n * 100
  const text = Math.abs(pct - Math.round(pct)) < 1e-6
    ? String(Math.round(pct))
    : pct.toFixed(2).replace(/0+$/, '').replace(/\.$/, '')
  return `${text}%`
}

export function formatYieldEdit(v) {
  return formatYieldDisplay(v)
}

export function parseYieldForStore(raw) {
  const t = String(raw ?? '').trim()
  if (!t || t === '-') return { clearing: true }
  const s = t.replace(/%/g, '').replace(/,/g, '').trim()
  const n = Number(s)
  if (!Number.isFinite(n)) return { clearing: false, value: null }
  const frac = Math.abs(n) > 1 && Math.abs(n) <= 100 ? n / 100 : n
  return { clearing: false, value: String(frac) }
}