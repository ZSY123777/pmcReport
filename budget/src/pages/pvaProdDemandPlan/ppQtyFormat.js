/** 表格显示整数；编辑/悬停展示精确值（与 Excel 存值一致）。 */

export function parseQtyNumber(v) {
  if (v == null || v === '') return null
  const s = String(v).trim()
  if (!s || s === '-') return null
  const n = Number(s.replace(/,/g, ''))
  return Number.isFinite(n) ? n : null
}

export function qtyExact(v) {
  const n = parseQtyNumber(v)
  if (n == null) return String(v == null ? '' : v).trim()
  if (Math.abs(n - Math.round(n)) < 1e-9) return String(Math.round(n))
  const t = n.toFixed(4).replace(/0+$/, '').replace(/\.$/, '')
  return t
}

export function qtyDisplay(v) {
  const n = parseQtyNumber(v)
  if (n == null) {
    const s = String(v == null ? '' : v).trim()
    return s === '-' ? '' : s
  }
  if (n === 0) return '-'
  const neg = n < 0
  const r = Math.round(Math.abs(n))
  const text = r.toLocaleString('en-US')
  return (neg ? '-' : '') + text
}

export function qtyTitle(v) {
  const n = parseQtyNumber(v)
  if (n == null) return ''
  const shown = qtyDisplay(v)
  const exact = qtyExact(v)
  return exact !== shown ? exact : ''
}
