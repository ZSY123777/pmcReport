/** 投产个人表 → Univer IWorkbookData（多 Sheet、分色、框线、公式栏、批注角标） */

import { PP_EXCEL } from './ppExcelColors'
import {
  isRollupPeriodCol,
  isRollupTintCol,
  isWeekPeriodCol,
  rollupBodyClass,
  rollupHeaderClass
} from './ppPeriodGrid'
import { colToA1 } from './ppColA1'
import { buildLayoutCol1, buildPlacedRefs } from './ppExportFormulaPort'
import { ppUniverFormulaText } from './ppUniverFormulaText'
import { parsePeriodColDate } from './ppPeriodGrid'

/** 与导出瘦模版一致：第 1 行表头、第 2 行起数据（POI row0 = Excel 行号 − 1） */
const PP_SHEET_HEADER_ROW0 = 0
const DETAIL_DATA_FIRST_ROW0 = 1
const YIELD_DATA_FIRST_ROW0 = 1
/** 与 Excel 批注角标一致：右下角橙色三角，始终可见（不依赖点选） */
const PP_NOTE_CELL_MARKER = { br: { color: '#c47b2b', size: 9 } }

function dataFirstRow0ForSheet(kind) {
  return kind === 'yield' ? YIELD_DATA_FIRST_ROW0 : DETAIL_DATA_FIRST_ROW0
}

/** 合并续行的项目名称在首行，公式条件引用这一行。 */
function anchorExcelRow1(mergeSpans, rowIndex, dataFirstRow0) {
  const spans = mergeSpans?.ProjectName
  let i = rowIndex
  if (Array.isArray(spans)) {
    while (i > 0 && spans[i] === 0) i -= 1
  }
  return i + dataFirstRow0 + 1
}

const ITEM = {
  planInput: 'Plan Input',
  realInput: 'Real Input',
  planOutput: 'Plan Output',
  realOutput: 'Real Output'
}

const STYLE_IDS = {
  hdr: 'pp-hdr',
  hdrRollupBase: 'pp-hdr-rb',
  hdrRollupNext: 'pp-hdr-rn',
  pi: 'pp-pi',
  ri: 'pp-ri',
  po: 'pp-po',
  ro: 'pp-ro',
  ot: 'pp-ot',
  rollupBase: 'pp-rb',
  rollupNext: 'pp-rn',
  plain: 'pp-plain',
  yieldPct: 'pp-yield-pct',
  piQty: 'pp-pi-qty',
  riQty: 'pp-ri-qty',
  poQty: 'pp-po-qty',
  roQty: 'pp-ro-qty',
  otQty: 'pp-ot-qty',
  rollupBaseQty: 'pp-rb-qty',
  rollupNextQty: 'pp-rn-qty',
  note: 'pp-note',
  hdrDate: 'pp-hdr-date',
  hdrDateShort: 'pp-hdr-date-md',
}

const BORDER = {
  s: 1,
  cl: { rgb: '#9db4c8' }
}

function baseCellStyle() {
  return {
    ht: 2,
    vt: 2,
    bd: {
      t: BORDER,
      r: BORDER,
      b: BORDER,
      l: BORDER
    }
  }
}

/** 展示整数；Univer 下 #,##0.## 会在整数后多出「.」。库内仍可存小数。 */
const QTY_NUM_FMT = { n: { pattern: '#,##0;[Red]-#,##0;"-"' } }

function buildStyles() {
  const bg = (rgb) => ({ bg: { rgb } })
  const withBorder = (extra) => ({ ...baseCellStyle(), ...extra })
  const qty = (rgb) => withBorder({ ...bg(rgb), ...QTY_NUM_FMT })
  return {
    [STYLE_IDS.hdr]: withBorder(bg(PP_EXCEL.header)),
    [STYLE_IDS.hdrDate]: withBorder({ ...bg(PP_EXCEL.header), n: { pattern: 'yyyy/m/d' } }),
    [STYLE_IDS.hdrDateShort]: withBorder({ ...bg(PP_EXCEL.header), n: { pattern: 'm/d' } }),
    [STYLE_IDS.hdrRollupBase]: withBorder(bg(PP_EXCEL.rollupBase)),
    [STYLE_IDS.hdrRollupNext]: withBorder(bg(PP_EXCEL.rollupNext)),
    [STYLE_IDS.pi]: withBorder({ ...bg(PP_EXCEL.planInput), ...QTY_NUM_FMT }),
    [STYLE_IDS.ri]: withBorder({ ...bg(PP_EXCEL.realInput), ...QTY_NUM_FMT }),
    [STYLE_IDS.po]: withBorder({ ...bg(PP_EXCEL.planOutput), ...QTY_NUM_FMT }),
    [STYLE_IDS.ro]: withBorder({ ...bg(PP_EXCEL.realOutput), ...QTY_NUM_FMT }),
    [STYLE_IDS.ot]: withBorder({ ...bg(PP_EXCEL.otherItem), ...QTY_NUM_FMT }),
    [STYLE_IDS.rollupBase]: withBorder({ ...bg(PP_EXCEL.rollupBase), ...QTY_NUM_FMT }),
    [STYLE_IDS.rollupNext]: withBorder({ ...bg(PP_EXCEL.rollupNext), ...QTY_NUM_FMT }),
    [STYLE_IDS.plain]: withBorder(bg('#ffffff')),
    /** 仅良率 sheet 数值格；明细绝不能共用此样式（否则 200 显示 20000%） */
    [STYLE_IDS.yieldPct]: withBorder({ ...bg('#ffffff'), n: { pattern: '0%' } }),
    [STYLE_IDS.piQty]: qty(PP_EXCEL.planInput),
    [STYLE_IDS.riQty]: qty(PP_EXCEL.realInput),
    [STYLE_IDS.poQty]: qty(PP_EXCEL.planOutput),
    [STYLE_IDS.roQty]: qty(PP_EXCEL.realOutput),
    [STYLE_IDS.otQty]: qty(PP_EXCEL.otherItem),
    [STYLE_IDS.rollupBaseQty]: qty(PP_EXCEL.rollupBase),
    [STYLE_IDS.rollupNextQty]: qty(PP_EXCEL.rollupNext)
  }
}

function qtyStyleId(styleId) {
  if (styleId === STYLE_IDS.ri) return STYLE_IDS.riQty
  if (styleId === STYLE_IDS.po) return STYLE_IDS.poQty
  if (styleId === STYLE_IDS.ro) return STYLE_IDS.roQty
  if (styleId === STYLE_IDS.ot) return STYLE_IDS.otQty
  if (styleId === STYLE_IDS.rollupBase) return STYLE_IDS.rollupBaseQty
  if (styleId === STYLE_IDS.rollupNext) return STYLE_IDS.rollupNextQty
  return STYLE_IDS.piQty
}

/** 良率转数值（'85%' → 0.85），SUMIFS 需要数值才能求和。 */
function yieldNumber(raw) {
  if (raw == null || raw === '') return null
  const s = String(raw).trim().replace(/%/g, '').replace(/,/g, '')
  if (!s || s === '-') return null
  const n = Number(s)
  if (!Number.isFinite(n)) return null
  if (Math.abs(n) > 1 && Math.abs(n) <= 100) return n / 100
  return n
}

function yieldPctStyleId() {
  return STYLE_IDS.yieldPct
}

function itemKind(item) {
  const t = String(item || '').toLowerCase()
  if (t.includes('real') && t.includes('output')) return ITEM.realOutput
  if (t.includes('plan') && t.includes('output')) return ITEM.planOutput
  if (t.includes('real') && t.includes('input')) return ITEM.realInput
  if (t.includes('plan') && t.includes('input')) return ITEM.planInput
  return ''
}

function itemStyleId(kind) {
  if (kind === ITEM.planInput) return STYLE_IDS.pi
  if (kind === ITEM.realInput) return STYLE_IDS.ri
  if (kind === ITEM.planOutput) return STYLE_IDS.po
  if (kind === ITEM.realOutput) return STYLE_IDS.ro
  return STYLE_IDS.ot
}

/** Excel 序列日（Univer 用数字 + 数字格式显示日期） */
function excelDateSerial(date) {
  const utc = Date.UTC(date.getFullYear(), date.getMonth(), date.getDate())
  const epoch = Date.UTC(1899, 11, 30)
  return Math.round((utc - epoch) / 86400000)
}

function headerCellPayload(col, planBaseYear, periodColumns) {
  if (isWeekPeriodCol(col)) {
    const d = parsePeriodColDate(col)
    if (d) {
      const nextYear = planBaseYear > 0 && d.getFullYear() > planBaseYear
      return {
        v: excelDateSerial(d),
        t: 2,
        s: nextYear ? STYLE_IDS.hdrDateShort : STYLE_IDS.hdrDate
      }
    }
  }
  return {
    v: col.label == null ? '' : String(col.label),
    s: headerStyleId(col, planBaseYear, periodColumns)
  }
}

function headerStyleId(col, planBaseYear, periodColumns) {
  const rollup = rollupHeaderClass(col, planBaseYear, periodColumns)
  if (rollup === 'pp-th-rollup-next') return STYLE_IDS.hdrRollupNext
  if (rollup === 'pp-th-rollup-base') return STYLE_IDS.hdrRollupBase
  return STYLE_IDS.hdr
}

function bodyStyleId(row, col, colKey, ctx) {
  const { activeSheetKind, fixedColumns, periodColumns, planBaseYear } = ctx
  if (activeSheetKind === 'yield') return STYLE_IDS.plain
  if (activeSheetKind !== 'detail' && activeSheetKind !== 'beta') return STYLE_IDS.plain

  const kind = itemKind(row?.Item)
  const itemStyle = itemStyleId(kind)

  const isFixed = (fixedColumns || []).some((f) => f.key === colKey)
  if (isFixed) {
    const itemIdx = (fixedColumns || []).findIndex((c) => c.key === 'Item')
    const colIdx = (fixedColumns || []).findIndex((c) => c.key === colKey)
    const isPeriod = (periodColumns || []).some((c) => c.key === colKey)
    if (!isPeriod && (itemIdx < 0 || colIdx < itemIdx)) return STYLE_IDS.plain
    return itemStyle
  }

  const periodCol = col || (periodColumns || []).find((c) => c.key === colKey)
  if (!periodCol) return STYLE_IDS.plain
  if (isRollupTintCol(periodCol, periodColumns)) {
    const rollup = rollupBodyClass(periodCol, planBaseYear, periodColumns)
    if (rollup === 'pp-rollup-next-cell') return STYLE_IDS.rollupNext
    if (rollup === 'pp-rollup-base-cell') return STYLE_IDS.rollupBase
  }
  return itemStyle
}

function setCell(cellData, r, c, payload) {
  if (!cellData[r]) cellData[r] = {}
  cellData[r][c] = payload
}

function buildWeekCol0Map(allColumns) {
  const map = {}
  allColumns.forEach((col, c) => {
    if (isWeekPeriodCol(col)) map[col.key] = c
  })
  return map
}

function buildAllCol0Map(allColumns) {
  const map = {}
  ;(allColumns || []).forEach((col, c) => {
    if (col?.key) map[col.key] = c
  })
  return map
}

function buildOneSheet(def, api, planBaseYear) {
  const {
    sheetRows,
    fixedColumns,
    periodPrefixColumns,
    displayPeriodDataColumns,
    periodColumns,
    mergeGrid,
    mergeSpans,
    sheetName,
    sheetKey,
    activeSheetKind
  } = def

  const allColumns = [
    ...(fixedColumns || []),
    ...(periodPrefixColumns || []),
    ...(displayPeriodDataColumns || [])
  ]
  const allPeriodCols = periodColumns || [
    ...(periodPrefixColumns || []),
    ...(displayPeriodDataColumns || [])
  ]
  const freezeCount = (fixedColumns || []).length + (periodPrefixColumns || []).length
  const styleCtx = {
    activeSheetKind: activeSheetKind || 'detail',
    fixedColumns: fixedColumns || [],
    periodColumns: allPeriodCols,
    planBaseYear: planBaseYear || new Date().getFullYear()
  }

  const cellData = {}
  const mergeData = []
  const columnData = {}
  const cellIndex = new Map()
  const editable = new Set()
  const noteAt = []

  const row1Map = new Map()
  ;(sheetRows || []).forEach((row, rowIndex) => {
    row1Map.set(row, rowIndex)
  })

  const dataFirstRow0 = dataFirstRow0ForSheet(activeSheetKind)
  const weekCol0Map = buildWeekCol0Map(allColumns)
  const allCol0Map = buildAllCol0Map(allColumns)
  const layout = buildLayoutCol1(allColumns)
  const placed = buildPlacedRefs(
    sheetRows,
    allPeriodCols,
    row1Map,
    weekCol0Map,
    layout.processSubCol1,
    dataFirstRow0
  )
  const weekCols1 = allPeriodCols.filter(isWeekPeriodCol).map((col) => weekCol0Map[col.key] + 1)

  const hidePast = def.foldPastWeeks !== false
  const hideKeys = new Set(def.pastFoldWeekKeys || [])
  allColumns.forEach((col, c) => {
    let w = c < (fixedColumns || []).length || (periodPrefixColumns || []).some((p) => p.key === col.key)
      ? (Number(api.fixedColWidth(col)) || 72)
      : (Number(api.periodColWidth(col)) || 96)
    if (col?.key === 'ProjectName') w = Math.max(w, 128)
    if (col?.key === 'ProjectCode') w = Math.max(w, 88)
    const meta = { w: Math.min(260, Math.max(48, w)) }
    if (hidePast && hideKeys.has(col.key)) meta.hd = 1
    columnData[c] = meta
  })

  const rowData = { [PP_SHEET_HEADER_ROW0]: { h: 28 } }

  for (let pad = 0; pad < dataFirstRow0; pad++) {
    if (pad === PP_SHEET_HEADER_ROW0) {
      allColumns.forEach((col, c) => {
        setCell(cellData, pad, c, headerCellPayload(col, styleCtx.planBaseYear, allPeriodCols))
      })
      continue
    }
    allColumns.forEach((col, c) => {
      setCell(cellData, pad, c, { v: '', s: STYLE_IDS.plain })
    })
  }

  const skipAt = {}
  if (mergeGrid && mergeSpans) {
    for (const col of fixedColumns || []) {
      const spans = mergeSpans[col.key]
      if (!spans) continue
      for (let ri = 0; ri < spans.length; ri++) {
        const rs = spans[ri]
        if (rs > 1) {
          mergeData.push({
            startRow: ri + dataFirstRow0,
            endRow: ri + dataFirstRow0 + rs - 1,
            startColumn: allColumns.findIndex((x) => x.key === col.key),
            endColumn: allColumns.findIndex((x) => x.key === col.key)
          })
        }
        if (rs === 0) {
          const colIdx = allColumns.findIndex((x) => x.key === col.key)
          if (colIdx >= 0) {
            if (!skipAt[colIdx]) skipAt[colIdx] = {}
            skipAt[colIdx][ri] = true
          }
        }
      }
    }
  }

  const isFutureWeek = (col) => {
    const d = parsePeriodColDate(col)
    const anchor = api.editableCutMs
    if (!d || anchor == null) return true
    return d.getTime() >= anchor
  }

  const formulaCtxBase = {
    editableCutMs: api.editableCutMs,
    sheetRows,
    periodColumns: allPeriodCols,
    layout,
    placed,
    weekCols1,
    yieldSheetName: api.yieldSheetName || '良率',
    yieldRates: api.yieldRates,
    weekCol0Map,
    allCol0Map,
    planBaseYear: planBaseYear || new Date().getFullYear(),
    row1Map,
    isManualWeek: (row, col) => api.isManualWeek(row, col),
    isDetailQtyRow: (row) => api.isDetailQtyRow?.(row),
    isFutureWeekCol: (col) => isFutureWeek(col),
    yieldWeekCol1ByDate: api.yieldWeekCol1ByDate || null,
    yieldRows: api.yieldRows || [],
    yieldDataFirstRow0: Number.isFinite(api.yieldDataFirstRow0) ? api.yieldDataFirstRow0 : YIELD_DATA_FIRST_ROW0,
    yieldLayout: api.yieldLayout || null
  }

  ;(sheetRows || []).forEach((row, rowIndex) => {
    const r = rowIndex + dataFirstRow0
    const dataRow1 = r + 1
    allColumns.forEach((col, c) => {
      const styleId = bodyStyleId(row, col, col.key, styleCtx)
      if (skipAt[c] && skipAt[c][rowIndex]) {
        // 合并格的续行仍写入项目名称/代码/制程，公式 SUMIFS 才能对上
        const carried = row[col.key]
        setCell(cellData, r, c, { v: carried == null ? '' : String(carried), s: styleId })
        return
      }
      const isPeriod = !(fixedColumns || []).some((f) => f.key === col.key)
      if (!isPeriod) {
        const v = row[col.key]
        // 制程周期（ProcessSub）必须是数值：公式里 COUNT($I$4) 为 0 会让 OFFSET 偏移失效
        if (col.key === 'ProcessSub' && v != null && String(v).trim() !== '') {
          const n = Number(String(v).replace(/,/g, '').trim())
          if (Number.isFinite(n)) {
            setCell(cellData, r, c, { v: n, t: 2, s: styleId })
            return
          }
        }
        setCell(cellData, r, c, {
          v: v == null ? '' : String(v),
          s: styleId
        })
        return
      }
      const cellStyle = (activeSheetKind === 'detail' || activeSheetKind === 'beta')
        ? qtyStyleId(styleId)
        : styleId
      const numStyleId = (activeSheetKind === 'detail' || activeSheetKind === 'beta')
        ? qtyStyleId(styleId)
        : (activeSheetKind === 'yield' ? yieldPctStyleId() : styleId)
      const canEdit = api.canEditPeriodCell(row, col, activeSheetKind)
      const display = canEdit
        ? api.periodCellInputValue(row, col)
        : api.formatPeriodCell(row, col, activeSheetKind)
      // 良率必须写成数值（0.85）+ 百分比格式；写成 '85%' 文本会让 SUMIFS 求和为 0
      const yieldNumeric = activeSheetKind === 'yield' ? yieldNumber(row?.[col.key]) : null
      const note = api.cellNote(row, col)
      let formulaText = ''
      const isFormulaLogic = api.isFormulaLogicRow?.(row, sheetRows)
      const noted = !!(note && String(note).trim())
      // 手填的格子保持手填值；只有非手填的未来公式格才写公式
      const manualCell = !!api.isManualWeek?.(row, col)
      const wantWeekFormula = activeSheetKind === 'detail' && isWeekPeriodCol(col) && isFormulaLogic
        && isFutureWeek(col) && !noted && !manualCell
      const wantRollupFormula = activeSheetKind === 'detail' && isRollupPeriodCol(col)
        && api.isDetailQtyRow?.(row) && !manualCell
      if (wantWeekFormula || wantRollupFormula) {
        formulaText = ppUniverFormulaText(row, col, {
          ...formulaCtxBase,
          dataRow1,
          col0: c,
          detailRow: row,
          criteriaRow1: anchorExcelRow1(mergeSpans, rowIndex, dataFirstRow0),
          targetDate: parsePeriodColDate(col),
          // Plan Output 的制程周期：公式里良率要匹配源周
          cycleOffset: wantWeekFormula ? (Number(String(row?.ProcessSub ?? '').replace(/,/g, '').replace(/−/g, '-')) || 0) : 0
        })
      }
      // 写真正的公式：填 100、良率 85% → 单元格算出 85
      let payload
      if (formulaText) {
        // 不写缓存 v，避免与公式引擎结果（0 / 空）来回抢显示造成闪烁
        payload = { f: formulaText, s: cellStyle }
      } else if (activeSheetKind === 'yield' && yieldNumeric != null) {
        // 良率按数值写入，靠数字格式显示成百分比（SUMIFS 才能求和）
        payload = { v: yieldNumeric, t: 2, s: yieldPctStyleId() }
      } else if (activeSheetKind === 'detail') {
        // 明细数量必须是数值：写成字符串会让 COUNT() 得到 0，公式全部短路成空
        const n = Number(String(display ?? '').replace(/,/g, '').trim())
        payload = Number.isFinite(n) && String(display ?? '').trim() !== ''
          ? { v: n, t: 2, s: cellStyle }
          : { v: display == null ? '' : String(display), s: cellStyle }
      } else {
        payload = { v: display == null ? '' : String(display), s: cellStyle }
      }
      if (note) {
        noteAt.push({ r, c, text: String(note) })
        payload.markers = { ...(payload.markers || {}), ...PP_NOTE_CELL_MARKER }
      }
      const editOk = canEdit || (
        activeSheetKind === 'detail' && isWeekPeriodCol(col) && isFormulaLogic
        && isFutureWeek(col) && api.canEditPeriodCell(row, col, activeSheetKind)
      )
      if (editOk) {
        editable.add(`${r},${c}`)
      }

      setCell(cellData, r, c, payload)
      cellIndex.set(`${r},${c}`, {
        row,
        col,
        rowIndex,
        sheetKind: activeSheetKind,
        note: note || '',
        hadFormula: !!formulaText,
        bizFormula: !!formulaText && !manualCell,
        manualOverride: manualCell,
        lockText: display == null ? '' : String(display),
        formulaText: manualCell ? '' : (formulaText || ''),
        _formulaRestore: formulaText || '',
        numStyleId
      })
    })
  })

  const lastCol = Math.max(allColumns.length - 1, 0)
  const filterEndRow1 = Math.max(1, dataFirstRow0 + (sheetRows || []).length)
  const filterRef = `A1:${colToA1(lastCol)}${filterEndRow1}`
  /** 业务表头行（PC/周期），非画布列标 A/B/C；与 Excel 首行筛选一致 */
  const filterHeaderRow0 = PP_SHEET_HEADER_ROW0
  const filterNumRows = Math.max(1, (sheetRows || []).length + dataFirstRow0 - filterHeaderRow0)
  const filterNumCols = Math.max(1, allColumns.length)
  const filterRangeRect = {
    startRow: filterHeaderRow0,
    endRow: filterHeaderRow0 + filterNumRows - 1,
    startColumn: 0,
    endColumn: filterNumCols - 1
  }

  const colKeyTo0 = {}
  allColumns.forEach((col, c) => {
    if (col?.key) colKeyTo0[col.key] = c
  })
  const pastFoldWeekCol0s = (def.pastFoldWeekKeys || [])
    .map((key) => colKeyTo0[key])
    .filter((c) => c != null && Number.isFinite(c))
    .sort((a, b) => a - b)

  return {
    sheet: {
      id: def.id,
      name: sheetName || 'Sheet',
      cellData,
      mergeData,
      columnData,
      rowCount: Math.max((sheetRows || []).length + 20, 100),
      columnCount: Math.max(allColumns.length + 5, 26),
      freeze: {
        xSplit: freezeCount,
        ySplit: 1,
        startRow: 1,
        startColumn: freezeCount
      },
      rowData,
      autoFilter: (activeSheetKind === 'detail' || activeSheetKind === 'yield')
        ? { ref: filterRangeRect }
        : undefined
    },
    cellIndex,
    editable,
    noteAt,
    sheetKey,
    sheetKind: activeSheetKind,
    filterRef: (activeSheetKind === 'detail' || activeSheetKind === 'yield') ? filterRef : '',
    filterRange: (activeSheetKind === 'detail' || activeSheetKind === 'yield') ? filterRangeRect : null,
    filterHeaderRow0,
    filterNumRows,
    filterNumCols,
    pastFoldWeekCol0s,
    freezeCol0: freezeCount,
    dataFirstRow0,
    headerRow0: PP_SHEET_HEADER_ROW0,
    dataRowCount: (sheetRows || []).length,
    columns: allColumns.map((col, i) => ({
      key: col.key,
      fixed: i < (fixedColumns || []).length,
      week: isWeekPeriodCol(col)
    }))
  }
}

/** @param {{ sheetDefs: object[], api: object, planBaseYear: number, workbookId: string }} opts */
export function buildPpUniverWorkbookMulti(opts) {
  const { sheetDefs, api, planBaseYear, workbookId } = opts
  const styles = buildStyles()
  const sheets = {}
  const sheetOrder = []
  const cellIndexBySheet = {}
  const editableBySheet = {}
  const noteAtBySheet = {}
  const sheetMeta = []
  const filterBySheet = {}
  const yieldDef = (sheetDefs || []).find((d) => d.activeSheetKind === 'yield' || String(d.sheetName || '').includes('良率'))
  const yieldSheetName = yieldDef?.sheetName || '良率'
  // 良率周列号在构建时就算好：良率固定列数/前缀列与明细不同，
  // 运行期依赖缓存会取不到，导致公式退化成固定列 → SUMIFS 命中空列返回 0。
  const yieldWeekCol1ByDate = (() => {
    if (!yieldDef) return null
    const cols = [
      ...(yieldDef.fixedColumns || []),
      ...(yieldDef.periodPrefixColumns || []),
      ...(yieldDef.displayPeriodDataColumns || [])
    ]
    const map = {}
    cols.forEach((col, c) => {
      if (!isWeekPeriodCol(col)) return
      const d = parsePeriodColDate(col)
      if (!d) return
      const p = (n) => String(n).padStart(2, '0')
      map[`${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`] = c + 1
    })
    return Object.keys(map).length ? map : null
  })()
  const yieldCols = yieldDef
    ? [
      ...(yieldDef.fixedColumns || []),
      ...(yieldDef.periodPrefixColumns || []),
      ...(yieldDef.displayPeriodDataColumns || [])
    ]
    : []
  const apiWithYield = {
    ...api,
    yieldSheetName,
    yieldWeekCol1ByDate,
    yieldRows: yieldDef?.sheetRows || [],
    yieldDataFirstRow0: YIELD_DATA_FIRST_ROW0,
    yieldLayout: yieldCols.length ? buildLayoutCol1(yieldCols) : null
  }

  for (const def of sheetDefs || []) {
    const built = buildOneSheet(def, apiWithYield, planBaseYear)
    sheets[def.id] = built.sheet
    sheetOrder.push(def.id)
    cellIndexBySheet[def.id] = built.cellIndex
    editableBySheet[def.id] = built.editable
    noteAtBySheet[def.id] = built.noteAt
    if (built.filterRange) filterBySheet[def.id] = { ref: built.filterRange }
    sheetMeta.push({
      id: def.id,
      key: built.sheetKey,
      kind: built.sheetKind,
      name: def.sheetName,
      filterRef: built.filterRef || '',
      filterHeaderRow0: built.filterHeaderRow0 ?? 0,
      filterNumRows: built.filterNumRows || 0,
      filterNumCols: built.filterNumCols || 0,
      pastFoldWeekCol0s: built.pastFoldWeekCol0s || [],
      freezeCol0: built.freezeCol0 ?? 0,
      dataFirstRow0: built.dataFirstRow0 ?? DETAIL_DATA_FIRST_ROW0,
      headerRow0: built.headerRow0 ?? PP_SHEET_HEADER_ROW0,
      dataRowCount: built.dataRowCount || 0,
      columns: built.columns || []
    })
  }

  const workbook = {
    id: workbookId || 'pp-wb-personal',
    name: '投产个人填写',
    appVersion: '3.0.0-alpha',
    styles,
    sheets,
    // 标签顺序保持「计划输入 → 良率」，不因加载顺序改变显示顺序
    sheetOrder,
    resources: [{
      name: 'SHEET_FILTER_PLUGIN',
      data: JSON.stringify(filterBySheet)
    }],
    calculationSettings: { iterativeCalculation: false }
  }
  return { workbook, cellIndexBySheet, editableBySheet, noteAtBySheet, sheetMeta }
}

/** 单表兼容 */
export function buildPpUniverWorkbook(options) {
  const id = `pp-sheet-${options.sheetKey || 'one'}`
  const multi = buildPpUniverWorkbookMulti({
    workbookId: `pp-wb-${options.sheetKey || 'default'}`,
    planBaseYear: options.planBaseYear,
    api: options.api,
    sheetDefs: [{
      id,
      sheetKey: options.sheetKey,
      sheetName: options.sheetName,
      activeSheetKind: options.activeSheetKind,
      sheetRows: options.sheetRows,
      fixedColumns: options.fixedColumns,
      periodPrefixColumns: options.periodPrefixColumns,
      displayPeriodDataColumns: options.displayPeriodDataColumns,
      periodColumns: options.periodColumns,
      mergeGrid: options.mergeGrid,
      mergeSpans: options.mergeSpans
    }]
  })
  const firstId = multi.workbook.sheetOrder[0]
  return {
    workbook: multi.workbook,
    cellIndex: multi.cellIndexBySheet[firstId],
    editable: multi.editableBySheet[firstId],
    cellIndexBySheet: multi.cellIndexBySheet,
    editableBySheet: multi.editableBySheet,
    sheetMeta: multi.sheetMeta
  }
}