import * as XLSX from 'xlsx'
import {
  fieldText,
  formatPlanCellValue,
  isPercentMetric,
  suiteGroupId,
  weekTitle
} from './mpsPlanSheetFormat'

/**
 * 与 MrpPlanSheetGrid 一致：固定列 + 可选类别列 + 周次横展；支持机种/项目等纵向合并。
 * @param {Record<string, unknown>[]} rows
 * @param {{ key: string, label?: string, range?: string }[]} weeks
 * @param {{ prop: string, label: string }[]} fixedColumns
 * @param {{ metricColumn?: { prop: string, label: string } | null, mergeProps?: string[] | null, sheetName?: string, weekPercentAll?: boolean }} opts
 */
export function exportMrpPlanSheetExcel(filename, rows, weeks, fixedColumns, opts = {}) {
  const {
    metricColumn = null,
    mergeProps = null,
    sheetName = '数据',
    weekPercentAll = false
  } = opts

  const list = rows || []
  const weekList = weeks || []
  const fixed = fixedColumns || []

  const isMergeCol = (prop) => {
    if (!mergeProps || !mergeProps.length) return true
    return mergeProps.indexOf(prop) >= 0
  }

  const groupId = (ri) => suiteGroupId(list[ri], fixed)
  const isSuiteHead = (ri) => ri === 0 || groupId(ri) !== groupId(ri - 1)
  const suiteRowSpan = (headRi) => {
    let n = 1
    const gid = groupId(headRi)
    for (let i = headRi + 1; i < list.length; i += 1) {
      if (groupId(i) !== gid) break
      n += 1
    }
    return n
  }

  const weekCols = weekList.map((w) => ({
    prop: `w_${w.key}`,
    label: w.range ? `${weekTitle(w)} (${w.range})` : weekTitle(w)
  }))

  const cols = [...fixed]
  if (metricColumn) cols.push(metricColumn)
  cols.push(...weekCols)

  const header = cols.map((c) => c.label)
  const body = []
  const merges = []

  for (let ri = 0; ri < list.length; ri += 1) {
    const row = list[ri]
    const line = []
    let colIdx = 0

    for (const col of fixed) {
      if (isMergeCol(col.prop)) {
        if (isSuiteHead(ri)) {
          line.push(fieldText(row, col.prop))
          const span = suiteRowSpan(ri)
          if (span > 1) {
            merges.push({
              s: { r: ri + 1, c: colIdx },
              e: { r: ri + span, c: colIdx }
            })
          }
        } else {
          line.push('')
        }
      } else {
        line.push(fieldText(row, col.prop))
      }
      colIdx += 1
    }

    if (metricColumn) {
      line.push(fieldText(row, metricColumn.prop))
      colIdx += 1
    }

    const percentRow = weekPercentAll || isPercentMetric(row && row.metric)
    for (const w of weekList) {
      const raw = row.cells && row.cells[w.key] != null ? row.cells[w.key] : ''
      line.push(formatPlanCellValue(raw, { percent: percentRow }))
    }

    body.push(line)
  }

  const ws = XLSX.utils.aoa_to_sheet([header, ...body])
  if (merges.length) ws['!merges'] = merges
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, sheetName.slice(0, 31))
  const name = /\.xlsx?$/i.test(filename) ? filename : `${filename}.xlsx`
  XLSX.writeFile(wb, name)
}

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