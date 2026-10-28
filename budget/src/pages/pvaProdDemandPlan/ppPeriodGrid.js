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

export function weekBelongsToPlanYear(col, year) {
  if (!col || !year) return false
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

/** 只写月/年合计列，从全部周列按显示值汇总（含折叠周）。 */
export function refreshDetailRollups(row, periodColumns) {
  if (!row || !periodColumns?.length) return
  for (const col of periodColumns) {
    if (!isRollupPeriodCol(col)) continue
    const kind = String(col.kind || '').toUpperCase()
    const label = String(col.label || '').trim()
    if (kind === 'YEAR_TOTAL' || /total/i.test(label)) {
      const year = yearOfLabel(label)
      if (year > 0) row[col.key] = sumPlanYearWeeks(row, periodColumns, year)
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

export function refreshAllDetailRollups(rows, periodColumns) {
  for (const row of rows || []) {
    refreshDetailRollups(row, periodColumns)
  }
}

export function foldCutMsFromGridMeta(data, fallbackMs) {
  const from = parseIsoLocalMs(data?.periodFoldFrom)
  if (from != null && data?.periodFoldEnabled !== false) return from
  return fallbackMs
}

/** 与后端 {@code PpWeekWindow.editableFrom} 一致：上一周锚点（含该日）起可改。 */
export function editableFromDate(ref = new Date()) {
  const y = ref.getFullYear()
  const m = ref.getMonth()
  const day = ref.getDate()
  const anchor = day >= 22 ? 22 : day >= 15 ? 15 : day >= 8 ? 8 : 1
  if (anchor === 1) {
    return new Date(y, m - 1, 22)
  }
  const prev = anchor === 8 ? 1 : anchor === 15 ? 8 : 15
  return new Date(y, m, prev)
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
