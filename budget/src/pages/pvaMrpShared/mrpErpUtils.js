import * as XLSX from 'xlsx'

/** @param {Record<string, unknown>[]} rows @param {{ prop: string, label: string }[]} columns */
export function exportMrpExcel(filename, rows, columns, sheetName = '数据') {
  const cols = columns.filter((c) => c.prop)
  const header = cols.map((c) => c.label)
  const body = (rows || []).map((r) => cols.map((c) => {
    const v = r[c.prop]
    return v == null ? '' : v
  }))
  const ws = XLSX.utils.aoa_to_sheet([header, ...body])
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, sheetName.slice(0, 31))
  const name = /\.xlsx?$/i.test(filename) ? filename : `${filename}.xlsx`
  XLSX.writeFile(wb, name)
}

export function formatMrpClock(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0')
  return `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

export function uniqueCount(rows, key) {
  const s = new Set()
  for (const r of rows || []) {
    const v = r[key]
    if (v != null && v !== '') s.add(String(v))
  }
  return s.size
}

export function sumField(rows, key) {
  let t = 0
  let any = false
  for (const r of rows || []) {
    const n = Number(r[key])
    if (!Number.isNaN(n)) {
      t += n
      any = true
    }
  }
  return any ? Math.round(t * 100) / 100 : null
}

export function formatMrpNum(v) {
  if (v == null || v === '') return '—'
  const n = Number(v)
  if (Number.isNaN(n)) return String(v)
  if (Math.abs(n) >= 1000) return n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
  return String(n)
}