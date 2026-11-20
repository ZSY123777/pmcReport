/**
 * 与 PpDetailPeriodFormulas、PpModuleInputFormulas 导出公式字符串一致（公式栏展示 / Univer f）。
 */
import { colToA1 } from './ppColA1'
import {
  isWeekPeriodCol,
  isRollupPeriodCol,
  isRollupBandCol,
  isPrefixYearTotalCol,
  monthBandMonth,
  monthBandYear,
  rollupBandYear,
  parsePeriodColDate,
  weekBelongsToPlanYear
} from './ppPeriodGrid'

const YIELD_SHEET = '良率'
/** 与 PpDetailPeriodFormulas / 导出：良率数据自第 2 行 */
const YIELD_DATA_ROW1 = 2

function col1From0(col0) {
  return col0 + 1
}

function colName(col1) {
  return colToA1(col1 - 1)
}

function ref(col1, row1) {
  return `${colName(col1)}${row1}`
}

function str(v) {
  return v == null ? '' : String(v).trim()
}

function isPlanOutputItem(item) {
  const t = str(item).toLowerCase()
  return t.includes('plan') && t.includes('output')
}

function processKind(stage) {
  const t = str(stage).toLowerCase()
  if (t.includes('module') || t.includes('模块')) return 'MOD'
  if (t.includes('光学') || t.includes('optical')) return 'OPT'
  return ''
}

function itemCode(item) {
  const t = str(item).toLowerCase()
  if (t.includes('plan') && t.includes('input')) return 'PI'
  if (t.includes('plan') && t.includes('output')) return 'PO'
  if (t.includes('real') && t.includes('input')) return 'RI'
  return ''
}

function isBaselineFactory(batchQty) {
  const s = str(batchQty)
  if (!s) return false
  if (s === '1000') return true
  return s.toLowerCase() === '1000-xjy'
}

function sameFactory(a, b) {
  const x = str(a)
  const y = str(b)
  if (!x || !y) return false
  if (x.toLowerCase() === y.toLowerCase()) return true
  return isBaselineFactory(x) && isBaselineFactory(y)
}

function projectKey(row) {
  return `${str(row?.ProjectName)}|${str(row?.ProjectCode)}`
}

function guard(cellRef) {
  // 算出差值为 0 → 数值格显示 "-"（靠数字格式第三段），避免文本 "-" 与 0 闪烁
  return `IF(OR(${cellRef}="",ISNA(${cellRef}),N(${cellRef})=0),0,${cellRef})`
}

/** 明细比良率多出的前缀周期列数（如 L 列「2026 Total」），良率周列要按此左移。 */
export function yieldColOffset(ctx) {
  const cols = ctx?.periodColumns || []
  const i = cols.findIndex(isWeekPeriodCol)
  return i > 0 ? i : 0
}

/**
 * 良率列号：按「最近的周」匹配。
 * 制程周期回推得到的日期不一定正好落在某个周列上（如 2026-11-17 vs 周列 2026-11-15），
 * 精确相等会取不到列，导致 SUMIFS 落到空列返回 0。
 */
export function yieldCol1ForDate(date, ctx) {
  const map = ctx?.yieldWeekCol1ByDate
  if (!map || !date) return 0
  const p = (n) => String(n).padStart(2, '0')
  const key = `${date.getFullYear()}-${p(date.getMonth() + 1)}-${p(date.getDate())}`
  if (map[key]) return map[key]
  const t = date.getTime()
  let best = 0
  let bestDiff = Infinity
  for (const k of Object.keys(map)) {
    const m = k.match(/^(\d{4})-(\d{2})-(\d{2})$/)
    if (!m) continue
    const dk = new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3])).getTime()
    const diff = Math.abs(dk - t)
    if (diff < bestDiff) {
      bestDiff = diff
      best = map[k]
    }
  }
  const WEEK_MS = 7 * 86400000
  return bestDiff <= WEEK_MS / 2 ? best : 0
}

function sameDay(a, b) {
  return !!(a && b
    && a.getFullYear() === b.getFullYear()
    && a.getMonth() === b.getMonth()
    && a.getDate() === b.getDate())
}

/** 制程周期对应的源周列。直接写成单元格地址，改上面的数公式会跟着重算。 */
function sourceWeekCol(col1, ctx) {
  const cycle = Number(ctx?.cycleOffset) || 0
  const weekList = (ctx?.periodColumns || []).filter(isWeekPeriodCol)
  const targetWeekIdx = weekList.findIndex((c) => sameDay(parsePeriodColDate(c), ctx?.targetDate))
  if (targetWeekIdx < 0) {
    const shifted = col1 + cycle
    return { col1: shifted > 0 ? shifted : 0, date: ctx?.targetDate || null }
  }
  const srcWeek = weekList[targetWeekIdx + cycle]
  if (!srcWeek) return { col1: 0, date: null }
  return {
    col1: weekCol1FromKey(ctx?.weekCol0Map, srcWeek.key),
    date: parsePeriodColDate(srcWeek)
  }
}

function yieldExcelRow1(ctx, detailRow) {
  const rows = ctx?.yieldRows || []
  if (!detailRow || !rows.length) return 0
  const name = str(detailRow.ProjectName)
  const code = str(detailRow.ProjectCode)
  const proc = str(detailRow.ProcessStage)
  const first = Number.isFinite(ctx?.yieldDataFirstRow0) ? ctx.yieldDataFirstRow0 : 1
  const toRow1 = (idx) => idx + first + 1
  let idx = rows.findIndex((r) => str(r.ProjectName) === name && str(r.ProjectCode) === code && str(r.ProcessStage) === proc)
  if (idx < 0 && name && proc) {
    idx = rows.findIndex((r) => str(r.ProjectName) === name && str(r.ProcessStage) === proc)
  }
  return idx >= 0 ? toRow1(idx) : 0
}

/**
 * Plan Output：源周 Input × 良率。
 * 没有输入、输入是 0、或公式出错时，结果是公式里的 "-"。有乘积就显示乘积。
 * 源格用直接引用，改上面的 Input 时这个格子会跟着变。
 */
export function planOutputExportFormula(excelRow1, col1, layout, yieldSheetName, ctx) {
  const ysn = yieldSheetName || YIELD_SHEET
  const src = sourceWeekCol(col1, ctx)
  if (!src.col1) return '0'
  const srcName = colName(src.col1)
  // 源周已发生 → Real Input，否则 Plan Input；两者都要乘良率（规则：OUTPUT = 输入 × 良率）
  const piRow = Math.max(1, excelRow1 - 1)
  const riRow = Math.max(1, excelRow1 - 2)
  const cutMs = ctx?.editableCutMs || 0
  const srcDate = src.date
  const happened = !!(srcDate && cutMs && srcDate.getTime() < cutMs)
  const input = `${srcName}${happened ? riRow : piRow}`
  const mappedYieldCol = yieldCol1ForDate(src.date, ctx)
  const yieldCol1 = mappedYieldCol > 0 ? mappedYieldCol : 0
  const yRow = yieldExcelRow1(ctx, ctx?.detailRow)
  let yieldPart = ''
  if (yRow > 0 && yieldCol1 > 0) {
    yieldPart = `'${ysn}'!${colName(yieldCol1)}${yRow}`
  } else if (yieldCol1 > 0) {
    const yLayout = ctx?.yieldLayout || layout
    const yCol = `'${ysn}'!${colName(yieldCol1)}$${YIELD_DATA_ROW1}:${colName(yieldCol1)}$4000`
    const criteriaRow = ctx?.criteriaRow1 || excelRow1
    const yName = colName(yLayout.projectNameCol1)
    const yCode = colName(yLayout.projectCodeCol1)
    const yProc = colName(yLayout.processStageCol1)
    const dName = colName(layout.projectNameCol1)
    const dCode = colName(layout.projectCodeCol1)
    const dProc = colName(layout.processStageCol1)
    if (yName && yCode && yProc && dName && dCode && dProc) {
      yieldPart = `SUMIFS(${yCol},'${ysn}'!${yName}$${YIELD_DATA_ROW1}:${yName}$4000,${dName}${criteriaRow},`
        + `'${ysn}'!${yCode}$${YIELD_DATA_ROW1}:${yCode}$4000,${dCode}${criteriaRow},`
        + `'${ysn}'!${yProc}$${YIELD_DATA_ROW1}:${yProc}$4000,${dProc}${criteriaRow})`
    }
  }
  if (!yieldPart) return '0'
  // 与后端一致：一句 IFERROR(源输入 × 良率)，不再嵌套 OFFSET
  return `IFERROR(${input}*${yieldPart},"")`
}

function cycleRow(self, placed, optical) {
  for (const row of placed) {
    if (row.projectKey !== self.projectKey) continue
    if (row.process === 'MOD' && row.item === 'PO' && sameFactory(self.factory, row.factory)) {
      return row.excelRow1
    }
  }
  return optical.excelRow1
}

/** 与 {@link com.pva.proddemand.PpModuleInputFormulas#opticalRef}：OFFSET(...,0,$K$周期行) */
function opticalRef(self, weekCol1, optical, placed) {
  const cell = ref(weekCol1, optical.excelRow1)
  if (sameFactory(self.factory, optical.factory)) return cell
  const cr = cycleRow(self, placed, optical)
  const kCol1 = self.kCol1 > 0 ? self.kCol1 : 11
  return `OFFSET(${cell},0,$${colName(kCol1)}$${cr})`
}

/** 与 {@code PpModuleInputFormulas#formula} */
export function moduleInputExportFormula(self, weekCol1, placed, weekCols1) {
  if (!self || self.item !== 'PI' || self.process !== 'MOD') return ''
  if (self.manualWeekCols?.has(weekCol1) || !self.projectKey) return ''
  const modules = []
  let optical = null
  let baseModule = null
  for (const row of placed) {
    if (row.projectKey !== self.projectKey) continue
    if (row.process === 'OPT' && row.item === 'PO' && isBaselineFactory(row.factory)) optical = row
    else if (row.process === 'MOD' && row.item === 'PI') {
      modules.push(row)
      if (isBaselineFactory(row.factory)) baseModule = row
    }
  }
  if (!optical) return ''
  if (modules.length === 1 && modules[0].excelRow1 === self.excelRow1) {
    const cell = sameFactory(self.factory, optical.factory)
      ? ref(weekCol1, optical.excelRow1)
      : opticalRef(self, weekCol1, optical, placed)
    return cell ? guard(cell) : ''
  }
  if (modules.length === 2 && baseModule) {
    const other = modules.find((r) => r.excelRow1 !== baseModule.excelRow1)
    if (!other) return ''
    const selfIsBase = self.excelRow1 === baseModule.excelRow1
    const baseManual = baseModule.manualWeekCols?.has(weekCol1)
    const otherManual = other.manualWeekCols?.has(weekCol1)
    if (selfIsBase) {
      if (otherManual || !sameFactory(self.factory, optical.factory)) return ''
      return guard(ref(weekCol1, optical.excelRow1))
    }
    if (!baseManual) return ''
    const opticalRefStr = opticalRef(self, weekCol1, optical, placed)
    if (!opticalRefStr) return ''
    return `IFERROR(${opticalRefStr}-${ref(weekCol1, baseModule.excelRow1)},0)`
  }
  return ''
}

export function buildLayoutCol1(allColumns) {
  const idx = (key) => {
    const i = (allColumns || []).findIndex((c) => c.key === key)
    return i >= 0 ? i + 1 : 0
  }
  return {
    processSubCol1: idx('ProcessSub') || idx('ProcessCycle') || 11,
    projectNameCol1: idx('ProjectName'),
    projectCodeCol1: idx('ProjectCode'),
    processStageCol1: idx('ProcessStage') || idx('Process'),
    joinCol1: idx('PC') || 1,
    yieldProjectNameCol1: idx('ProjectName'),
    yieldProjectCodeCol1: idx('ProjectCode'),
    yieldProcessStageCol1: idx('ProcessStage') || idx('Process')
  }
}

/** @param {number} dataFirstRow0 Univer 0-based 首行数据行（明细 1、良率 3 对齐 良率!$4） */
export function buildPlacedRefs(sheetRows, allPeriodCols, row1Map, weekCol0Map, processSubCol1, dataFirstRow0 = 1) {
  const placed = []
  const weeks = (allPeriodCols || []).filter(isWeekPeriodCol)
  const row0 = Number.isFinite(dataFirstRow0) ? dataFirstRow0 : 1
  for (const row of sheetRows || []) {
    const rowIndex = row1Map.get(row) ?? 0
    const excelRow1 = rowIndex + row0 + 1
    const manual = new Set()
    for (const col of weeks) {
      const c0 = weekCol0Map[col.key]
      if (c0 == null) continue
      const c1 = c0 + 1
      if (row._manual && row._manual[col.key]) manual.add(c1)
    }
    placed.push({
      excelRow1,
      projectKey: projectKey(row),
      factory: str(row.BatchQty),
      process: processKind(row.ProcessStage),
      item: itemCode(row.Item),
      manualWeekCols: manual,
      kCol1: processSubCol1,
      row
    })
  }
  return placed
}

export function weekCol1FromKey(weekCol0Map, colKey) {
  const c0 = weekCol0Map[colKey]
  return c0 == null ? 0 : col1From0(c0)
}

export function col1FromKey(allCol0Map, colKey) {
  const c0 = allCol0Map?.[colKey]
  return c0 == null ? 0 : col1From0(c0)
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

function appendSumRange(sb, excelRow1, start, end, first) {
  if (!first) sb.push(',')
  const a = ref(start, excelRow1)
  if (start === end) sb.push(a)
  else sb.push(`${a}:${ref(end, excelRow1)}`)
}

/** 与 PpExportXmlFill#rangeSumFormula：连续段 SUM(O4:BJ4)。 */
export function rangeSumFormula(excelRow1, cols1Based) {
  const cols = [...new Set((cols1Based || []).filter((c) => c > 0))].sort((a, b) => a - b)
  if (!cols.length) return ''
  const parts = []
  let start = cols[0]
  let prev = cols[0]
  let first = true
  for (let i = 1; i < cols.length; i++) {
    const col = cols[i]
    if (col === prev + 1) {
      prev = col
      continue
    }
    appendSumRange(parts, excelRow1, start, prev, first)
    first = false
    start = col
    prev = col
  }
  appendSumRange(parts, excelRow1, start, prev, first)
  return `=SUM(${parts.join('')})`
}

export function rollupSourceCols1(targetCol, ctx) {
  const { periodColumns, allCol0Map, planBaseYear } = ctx
  const targetCol1 = col1FromKey(allCol0Map, targetCol.key)
  const kind = String(targetCol.kind || '').toUpperCase()
  const label = String(targetCol.label || '').trim()
  const toCol1 = (c) => col1FromKey(allCol0Map, c.key)
  const weekCols = (periodColumns || []).filter(isWeekPeriodCol)

  if (kind === 'YEAR_TOTAL' || /total/i.test(label)) {
    const year = yearOfLabel(label) || rollupBandYear(targetCol, planBaseYear, periodColumns)
    // L 列（周列前的年 Total）仍按周列求和；月份后的年 Total 按同级 12 个月列求和
    if (isPrefixYearTotalCol(targetCol, periodColumns)) {
      return weekCols
        .filter((c) => weekBelongsToPlanYear(c, year))
        .map(toCol1)
        .filter((c) => c > 0 && c !== targetCol1)
    }
    const monthCols = (periodColumns || [])
      .filter((c) => isRollupBandCol(c)
        && rollupBandYear(c, planBaseYear, periodColumns) === year
        && !/total/i.test(String(c.label || '')))
      .map(toCol1)
      .filter((c) => c > 0 && c !== targetCol1)
    if (monthCols.length) return monthCols
    if (year > 0) {
      return weekCols
        .filter((c) => weekBelongsToPlanYear(c, year))
        .map(toCol1)
        .filter((c) => c > 0 && c !== targetCol1)
    }
  }
  if (monthBandMonth(targetCol) > 0) {
    const month = monthBandMonth(targetCol)
    const bandYear = monthBandYear(targetCol)
    return weekCols
      .filter((c) => {
        const d = parsePeriodColDate(c)
        if (!d || d.getMonth() + 1 !== month) return false
        if (bandYear > 0 && d.getFullYear() !== bandYear) return false
        return true
      })
      .map(toCol1)
      .filter((c) => c > 0 && c !== targetCol1)
  }
  if (kind === 'MONTH' || /^\d{1,2}\s*月\s*$/.test(label)) {
    const month = monthNumFromLabel(targetCol)
    if (month > 0) {
      return weekCols
        .filter((c) => {
          const d = parsePeriodColDate(c)
          return d && d.getMonth() + 1 === month
        })
        .map(toCol1)
        .filter((c) => c > 0 && c !== targetCol1)
    }
  }
  return []
}

export function rollupExportFormula(col, excelRow1, ctx) {
  const cols = rollupSourceCols1(col, ctx)
  if (!cols.length) return ''
  return rangeSumFormula(excelRow1, cols)
}

export function exportFormulaForCell(row, col, ctx) {
  if (!row || !col) return ''
  const excelRow1 = ctx.dataRow1
  if (ctx.isManualWeek?.(row, col)) return ''

  if (isRollupPeriodCol(col)) {
    if (ctx.isDetailQtyRow && !ctx.isDetailQtyRow(row)) return ''
    return rollupExportFormula(col, excelRow1, ctx)
  }

  if (!isWeekPeriodCol(col)) return ''
  if (ctx.isFutureWeekCol && !ctx.isFutureWeekCol(col)) return ''

  const col1 = weekCol1FromKey(ctx.weekCol0Map, col.key)
  if (!col1) return ''
  const layout = ctx.layout
  const placed = ctx.placed
  const weekCols1 = ctx.weekCols1 || []

  if (isPlanOutputItem(row.Item)) {
    const cycle = Number(String(row?.ProcessSub ?? '').replace(/,/g, '').replace(/−/g, '-')) || 0
    return planOutputExportFormula(excelRow1, col1, layout, ctx.yieldSheetName, { ...ctx, cycleOffset: cycle })
  }
  const self = placed.find((p) => p.row === row)
  if (!self || self.item !== 'PI' || self.process !== 'MOD') return ''
  return moduleInputExportFormula(self, col1, placed, weekCols1)
}