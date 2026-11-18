/** 投产明细周期列、联动与月年汇总（与后端固定表头 / 版本折叠一致）。 */

const MONTH_BAND = ['JAN', 'FEB', 'MAR', 'APR', 'MAY', 'JUN', 'JUL', 'AUG', 'SEP', 'OCT', 'NOV', 'DEC']

export function normalizePeriodColumns(cols) {
  const byKey = new Map()
  for (const col of cols || []) {
    const key = String(col?.key || '')
    if (!/^p\d+$/.test(key)) continue
    const prev = byKey.get(key)
    if (!prev || periodColRank(col) > periodColRank(prev)) {
      byKey.set(key, col)
    }
  }
  return Array.from(byKey.values()).sort(
    (a, b) => parseInt(a.key.slice(1), 10) - parseInt(b.key.slice(1), 10)
  )
}

function periodColRank(col) {
  if (isWeekPeriodCol(col)) return 3
  const kind = String(col?.kind || '').toUpperCase()
  if (kind === 'YEAR_TOTAL' || /total/i.test(String(col?.label || ''))) return 2
  if (kind === 'MONTH' || /月/.test(String(col?.label || ''))) return 1
  return 0
}

export function normalizeWeekLabel(label) {
  return String(label || '').trim().replace(/\/{2,}/g, '/')
}

export function parseIsoLocalDate(s) {
  const m = String(s || '').match(/^(\d{4})-(\d{2})-(\d{2})/)
  if (!m) return null
  return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
}

export function parseIsoLocalMs(s) {
  const d = parseIsoLocalDate(s)
  return d ? d.getTime() : null
}

export function parsePeriodColDate(col) {
  const label = normalizeWeekLabel(col?.labelFull || col?.label || col?.labelShort || '')
  const m = label.match(/^(\d{4})\/(\d{1,2})\/(\d{1,2})/)
  let fromLabel = null
  if (m) {
    fromLabel = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
  }
  if (col?.periodDate) {
    const p = String(col.periodDate).slice(0, 10)
    const t = Date.parse(p)
    if (!Number.isNaN(t)) {
      const fromIso = new Date(t)
      if (fromLabel && fromLabel.getFullYear() !== fromIso.getFullYear()) {
        return fromLabel
      }
      return fromIso
    }
  }
  return fromLabel
}

export function isWeekPeriodCol(col) {
  if (!col) return false
  const kind = String(col.kind || '').toUpperCase()
  if (kind === 'WEEK') return true
  if (kind === 'MONTH' || kind === 'YEAR' || kind === 'YEAR_TOTAL') return false
  const label = String(col.label || '')
  if (/total/i.test(label) || /月/.test(label)) return false
  if (/^\s*\d{4}\/\d{1,2}\/\d{1,2}/.test(label)) return true
  if (/^\s*\d{1,2}\/\d{1,2}\s*$/.test(label) && col?.periodDate) return true
  return !!parsePeriodColDate(col)
}

export function isRollupPeriodCol(col) {
  if (!col || isWeekPeriodCol(col)) return false
  const kind = String(col.kind || '').toUpperCase()
  const label = String(col.label || '').trim()
  if (kind === 'MONTH' || kind === 'YEAR_TOTAL' || kind === 'YEAR') return true
  if (/^\d{1,2}\s*月\s*$/.test(label)) return true
  if (/^(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)-\d{2}$/i.test(label)) return true
  return /total/i.test(label)
}

/** 月汇总纯色列（JAN-yy 等）；年 Total 与周列一样按 Item 分色，不着色带。 */
export function isRollupBandCol(col) {
  if (!col || isWeekPeriodCol(col)) return false
  const kind = String(col.kind || '').toUpperCase()
  const label = String(col.label || '').trim()
  if (kind === 'YEAR_TOTAL') return false
  if (/total/i.test(label)) return false
  if (kind === 'MONTH') return true
  if (/^\d{1,2}\s*月\s*$/.test(label)) return true
  return /^(JAN|FEB|MAR|APR|MAY|JUN|JUL|AUG|SEP|OCT|NOV|DEC)-\d{2}$/i.test(label)
}

/** 需要月份色带的列：月汇总 + 月份之后的年 Total（与导出 applyDetailRollupBandStyle 一致）。
 *  周列之前的年 Total（L 列 2026 Total）与周列同色，不参与月份色带。 */
export function isRollupTintCol(col, periodColumns) {
  if (!col || isWeekPeriodCol(col)) return false
  if (isPrefixYearTotalCol(col, periodColumns)) return false
  if (isRollupBandCol(col)) return true
  const kind = String(col.kind || '').toUpperCase()
  return kind === 'YEAR_TOTAL' || /total/i.test(String(col.label || ''))
}

/** 周列之前的年 Total（L 列 2026 Total）：按周列求和、随周列分色。 */
export function isPrefixYearTotalCol(col, periodColumns) {
  if (!col) return false
  const kind = String(col.kind || '').toUpperCase()
  const label = String(col.label || '').trim()
  const isTotal = kind === 'YEAR_TOTAL' || /total/i.test(label)
  if (!isTotal) return false
  const cols = periodColumns || []
  const firstWeek = cols.findIndex(isWeekPeriodCol)
  const idx = cols.findIndex((c) => c?.key === col.key)
  if (firstWeek < 0 || idx < 0) return false
  return idx < firstWeek
}

export function weekBelongsToPlanYear(col, year) {  if (!col || !year) return false
  const label = normalizeWeekLabel(col.label)
  if (new RegExp(`^\\s*${year}/`).test(label)) return true
  const d = parsePeriodColDate(col)
  return !!d && d.getFullYear() === year
}

export function monthBandMonth(col) {
  const label = String(col?.label || '').trim().toUpperCase()
  for (let i = 0; i < MONTH_BAND.length; i++) {
    if (label.startsWith(`${MONTH_BAND[i]}-`)) return i + 1
  }
  return 0
}

export function monthBandYear(col) {
  const label = String(col?.label || '').trim()
  const m = label.match(/-(\d{2})\s*$/)
  return m ? 2000 + Number(m[1]) : 0
}

/** 月/年汇总所属自然年（用于色带分区）。 */
export function rollupBandYear(col, baseYear, periodColumns) {
  if (!col || !baseYear) return 0
  if (!isRollupTintCol(col, periodColumns)) return 0
  const label = String(col?.label || '').trim()
  const full = label.match(/(20\d{2})/)
  let y = full ? Number(full[1]) : 0
  if (!y) {
    const shortY = label.match(/Y(\d{2})/i)
    y = shortY ? 2000 + Number(shortY[1]) : 0
  }
  if (!y) y = monthBandYear(col)
  return y || baseYear
}

/** 月/年汇总列表头色带：当年浅绿、次年浅桃（与 Excel 导出一致）。 */
export function rollupHeaderClass(col, baseYear, periodColumns) {
  const y = rollupBandYear(col, baseYear, periodColumns)
  if (!y || !baseYear) return ''
  return y > baseYear ? 'pp-th-rollup-next' : 'pp-th-rollup-base'
}

/** 月/年汇总列数据格底色（表头同色系的浅底）。 */
export function rollupBodyClass(col, baseYear, periodColumns) {
  const h = rollupHeaderClass(col, baseYear, periodColumns)
  if (h === 'pp-th-rollup-next') return 'pp-rollup-next-cell'
  if (h === 'pp-th-rollup-base') return 'pp-rollup-base-cell'
  return ''
}

export function periodColDateLabel(col) {
  if (!col) return ''
  const d = parsePeriodColDate(col)
  if (!d) return String(col.label || '').trim()
  return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`
}

export function numOf(row, col) {
  if (!row || !col) return null
  const raw = row[col.key]
  if (raw == null || raw === '' || raw === '-') return null
  const n = Number(String(raw).replace(/,/g, ''))
  return Number.isFinite(n) ? n : null
}

export function displayWeekQty(row, col) {
  return numOf(row, col)
}

export function sumPlanYearWeeks(row, periodColumns, year) {
  let sum = 0
  let any = false
  for (const col of periodColumns || []) {
    if (!isWeekPeriodCol(col) || !weekBelongsToPlanYear(col, year)) continue
    const n = displayWeekQty(row, col)
    if (n == null) continue
    sum += n
    any = true
  }
  return any ? roundStoredSum(sum) : '-'
}

function roundStoredSum(n) {
  return Math.round(n * 10000) / 10000
}

/**
 * 年 Total：直接 SUM 同级 12 个月列（与导出 writeRollupYearFromMonths 一致）。
 * 没有月列时回退到按周列求和。
 */
export function rollupYearMonthCols(targetCol, periodColumns, planBaseYear) {
  const year = yearOfLabel(String(targetCol?.label || '')) || rollupBandYear(targetCol, planBaseYear)
  if (!year) return []
  const months = (periodColumns || []).filter((c) => {
    if (!isRollupBandCol(c)) return false
    if (String(c.kind || '').toUpperCase() === 'YEAR_TOTAL' || /total/i.test(String(c.label || ''))) return false
    return monthBandYear(c) === year
  })
  return months
}

export function sumPlanYearMonths(row, periodColumns, year, planBaseYear) {
  const months = rollupYearMonthCols({ label: `${year} Total`, kind: 'YEAR_TOTAL' }, periodColumns, planBaseYear)
  if (!months.length) return sumPlanYearWeeks(row, periodColumns, year)
  let sum = 0
  let any = false
  for (const col of months) {
    const n = numOf(row, col)
    if (n == null) continue
    sum += n
    any = true
  }
  return any ? roundStoredSum(sum) : '-'
}

/** 按列位置选汇总口径：L 列（周列前的年 Total）按周求和，月份后的年 Total 按月求和。 */
export function sumYearTotalForCol(row, col, periodColumns, planBaseYear) {
  const year = yearOfLabel(String(col?.label || '')) || rollupBandYear(col, planBaseYear, periodColumns)
  if (!year) return '-'
  if (isPrefixYearTotalCol(col, periodColumns)) {
    return sumPlanYearWeeks(row, periodColumns, year)
  }
  return sumPlanYearMonths(row, periodColumns, year, planBaseYear)
}

function sumWeeksInMonth(row, periodColumns, month, bandYear) {
  let sum = 0
  let any = false
  for (const col of periodColumns || []) {
    if (!isWeekPeriodCol(col)) continue
    const d = parsePeriodColDate(col)
    if (!d || d.getMonth() + 1 !== month) continue
    if (bandYear > 0 && d.getFullYear() !== bandYear) continue
    const n = displayWeekQty(row, col)
    if (n == null) continue
    sum += n
    any = true
  }
  return any ? roundStoredSum(sum) : '-'
}

function yearOfLabel(label) {
  const text = String(label || '')
  const full = text.match(/(20\d{2})/)
  if (full) return Number(full[1])
  const short = text.match(/Y(\d{2})/i)
  return short ? 2000 + Number(short[1]) : 0
}

function monthNumFromLabel(col) {
  const m = String(col?.label || '').match(/(\d{1,2})\s*月/)
  return m ? Number(m[1]) : 0
}

/** 只写月/年合计列：月列按周汇总；年 Total 按同级 12 个月列汇总（与导出一致）。 */
export function refreshDetailRollups(row, periodColumns, planBaseYear) {
  if (!row || !periodColumns?.length) return
  for (const col of periodColumns) {
    if (!isRollupPeriodCol(col)) continue
    const kind = String(col.kind || '').toUpperCase()
    const label = String(col.label || '').trim()
    if (kind === 'YEAR_TOTAL' || /total/i.test(label)) {
      row[col.key] = sumYearTotalForCol(row, col, periodColumns, planBaseYear)
    } else if (monthBandMonth(col) > 0) {
      const month = monthBandMonth(col)
      const bandYear = monthBandYear(col)
      row[col.key] = sumWeeksInMonth(row, periodColumns, month, bandYear)
    } else if (kind === 'MONTH' || /^\d{1,2}\s*月\s*$/.test(label)) {
      const month = monthNumFromLabel(col)
      if (month > 0) row[col.key] = sumWeeksInMonth(row, periodColumns, month, 0)
    }
  }
}

export function refreshAllDetailRollups(rows, periodColumns, planBaseYear) {
  for (const row of rows || []) {
    refreshDetailRollups(row, periodColumns, planBaseYear)
  }
}

export function foldCutMsFromGridMeta(data, fallbackMs) {
  const from = parseIsoLocalMs(data?.periodFoldFrom)
  if (from != null && data?.periodFoldEnabled !== false) return from
  return fallbackMs
}

/** 当月全部周四日号（1–31），与后端 {@code PpThursdayWeeks} 一致。 */
export function thursdayDaysInMonth(year, monthIndex0) {
  const days = []
  const last = new Date(year, monthIndex0 + 1, 0).getDate()
  for (let d = 1; d <= last; d++) {
    if (new Date(year, monthIndex0, d).getDay() === 4) days.push(d)
  }
  return days
}

/** 与后端 {@code PpWeekWindow.editableFrom} 一致：上一周四（含）起可改；W5 时可改上一周四（如 22 日）。 */
export function editableFromDate(ref = new Date()) {
  const y = ref.getFullYear()
  const m = ref.getMonth()
  const day = ref.getDate()
  const thurs = thursdayDaysInMonth(y, m)
  if (!thurs.length) {
    return new Date(y, m, day)
  }
  let idx = 0
  for (let i = 0; i < thurs.length; i++) {
    if (day >= thurs[i]) idx = i
  }
  if (idx === 0) {
    const py = m === 0 ? y - 1 : y
    const pm = m === 0 ? 11 : m - 1
    const prevThurs = thursdayDaysInMonth(py, pm)
    const d = prevThurs.length ? prevThurs[prevThurs.length - 1] : 22
    return new Date(py, pm, d)
  }
  return new Date(y, m, thurs[idx - 1])
}

export function editableFromMs(ref = new Date()) {
  return editableFromDate(ref).getTime()
}

export function isWeekOpenForPersonalEdit(col, cutMs) {
  if (!isWeekPeriodCol(col)) return false
  const d = parsePeriodColDate(col)
  if (!d) return false
  return d.getTime() >= cutMs
}
