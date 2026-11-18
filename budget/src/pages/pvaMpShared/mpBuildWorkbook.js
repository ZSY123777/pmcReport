/**
 * 缺料管理在线表 → Univer IWorkbookData（单表构建，供各独立页面复用）
 * 两行表头：第 1 行年份（跨周列合并）/第 1 行固定列名，第 2 行区间，第 3 行起数据。
 */

const BORDER = { s: 1, cl: { rgb: '#9db4c8' } }
// 显示整数（Univer 下 #,##0.#### 会在整数后多出「.」，库内仍存小数）
const QTY_FMT = { n: { pattern: '#,##0;[Red]-#,##0;"-"' } }

export const MP_STYLE = {
  hdr: 'mp-hdr',
  hdrYear: 'mp-hdr-year',
  hdrWeek: 'mp-hdr-week',
  text: 'mp-text',
  qty: 'mp-qty',
  /** 版本号列：只读灰底（提交时后端按年月WK覆盖） */
  version: 'mp-version',
  /** 组末行：底部虚线（销售预测 / 光学投产-DP / 瓶颈分配-物料 三行一组的组尾） */
  qtyGroupEnd: 'mp-qty-gend',
  textGroupEnd: 'mp-text-gend'
}

const BORDER_DASH = { s: 4, cl: { rgb: '#8a96a3' } }

function base() {
  return {
    ht: 2,
    vt: 2,
    bd: { t: BORDER, r: BORDER, b: BORDER, l: BORDER }
  }
}

export function mpStyles() {
  return {
    [MP_STYLE.hdr]: { ...base(), bg: { rgb: '#dbe7f3' }, bl: 1, fs: 11 },
    [MP_STYLE.hdrYear]: { ...base(), bg: { rgb: '#c7dbf0' }, bl: 1, fs: 11, ht: 2 },
    [MP_STYLE.hdrWeek]: { ...base(), bg: { rgb: '#e8f1fa' }, fs: 10 },
    [MP_STYLE.text]: { ...base(), bg: { rgb: '#ffffff' } },
    // 版本号列：只读（灰底，提交时后端自动覆盖）
    [MP_STYLE.version]: { ...base(), bg: { rgb: '#eef1f5' }, tc: '#5a6b7c' },
    [MP_STYLE.qty]: { ...base(), bg: { rgb: '#ffffff' }, ...QTY_FMT },
    // 组末行：底部改成虚线，视觉上把每 3 行一组分开
    [MP_STYLE.textGroupEnd]: { ...base(), bg: { rgb: '#ffffff' }, bd: {
      t: BORDER, r: BORDER, l: BORDER, b: BORDER_DASH
    } },
    [MP_STYLE.qtyGroupEnd]: { ...base(), bg: { rgb: '#ffffff' }, ...QTY_FMT, bd: {
      t: BORDER, r: BORDER, l: BORDER, b: BORDER_DASH
    } }
  }
}

function setCell(cellData, r, c, payload) {
  if (!cellData[r]) cellData[r] = {}
  cellData[r][c] = payload
}

function widthOf(label) {
  return Math.min(Math.max(String(label || '').length * 9 + 24, 72), 220)
}

/**
 * 固定列 + 可选动态周列的单表工作簿。
 * @param {object} opts
 * @param {string} opts.sheetId
 * @param {string} opts.sheetName
 * @param {string} opts.workbookId
 * @param {string} opts.workbookName
 * @param {Array}  opts.columns  [{key,label}]
 * @param {Array}  opts.rows     每行对象；有 periods 时带 qty 数组
 * @param {Array}  [opts.periods] [{year,label,colNo}]
 */
export function buildSingleSheetWorkbook(opts) {
  const {
    sheetId = 'mp-sheet',
    sheetName = 'Sheet',
    workbookId = 'mp-wb',
    workbookName = '缺料管理',
    columns = [],
    rows = [],
    periods = [],
    groupSize = 0
  } = opts || {}

  const hasPeriods = periods.length > 0
  const headerRows = hasPeriods ? 2 : 1
  const dataFirstRow0 = headerRows
  const weekStartCol0 = columns.length

  const cellData = {}
  const columnData = {}
  const rowData = hasPeriods ? { 0: { h: 22 }, 1: { h: 32 } } : { 0: { h: 30 } }
  const mergeData = []

  columns.forEach((col, c) => {
    setCell(cellData, 0, c, { v: col.label, s: MP_STYLE.hdr, t: 1 })
    columnData[c] = { w: widthOf(col.label) }
    if (hasPeriods) {
      setCell(cellData, 1, c, { v: '', s: MP_STYLE.hdr })
      mergeData.push({ startRow: 0, endRow: 1, startColumn: c, endColumn: c })
    }
  })

  if (hasPeriods) {
    let i = 0
    while (i < periods.length) {
      const year = periods[i].year
      let j = i
      while (j + 1 < periods.length && periods[j + 1].year === year) j += 1
      const c0 = weekStartCol0 + i
      const c1 = weekStartCol0 + j
      if (c1 > c0) {
        mergeData.push({ startRow: 0, endRow: 0, startColumn: c0, endColumn: c1 })
      }
      i = j + 1
    }
    periods.forEach((p, i) => {
      const c = weekStartCol0 + i
      setCell(cellData, 0, c, { v: String(p.year), s: MP_STYLE.hdrYear, t: 1 })
      setCell(cellData, 1, c, { v: p.label, s: MP_STYLE.hdrWeek, t: 1 })
      columnData[c] = { w: 92 }
    })
  }

  rows.forEach((row, ri) => {
    const r = dataFirstRow0 + ri
    // 每 3 行一组（销售预测 / 光学投产-DP / 瓶颈分配-物料），组末行画虚线分隔
    const groupSize = opts.groupSize > 0 ? opts.groupSize : 3
    const isGroupEnd = groupSize > 1 && (ri + 1) % groupSize === 0
    const textStyle = isGroupEnd ? MP_STYLE.textGroupEnd : MP_STYLE.text
    const qtyStyle = isGroupEnd ? MP_STYLE.qtyGroupEnd : MP_STYLE.qty
    columns.forEach((col, c) => {
      const v = row?.[col.key]
      const cellStyle = col.key === 'versionNo' ? MP_STYLE.version : textStyle
      setCell(cellData, r, c, { v: v == null ? '' : String(v), s: cellStyle, t: 1 })
    })
    if (hasPeriods) {
      periods.forEach((p, i) => {
        const c = weekStartCol0 + i
        const raw = row?.qty?.[i]
        if (raw == null || raw === '') {
          setCell(cellData, r, c, { v: '', s: qtyStyle })
          return
        }
        const n = Number(raw)
        if (Number.isFinite(n)) {
          setCell(cellData, r, c, { v: n, t: 2, s: qtyStyle })
        } else {
          setCell(cellData, r, c, { v: String(raw), s: qtyStyle })
        }
      })
    }
  })

  const sheet = {
    id: sheetId,
    name: sheetName,
    cellData,
    columnData,
    rowData,
    rowCount: Math.max(rows.length + 60, 200),
    columnCount: Math.max(weekStartCol0 + periods.length + 2, columns.length + 2, 12),
    freeze: hasPeriods
      ? { xSplit: weekStartCol0, ySplit: 2, startRow: 2, startColumn: weekStartCol0 }
      : { xSplit: 1, ySplit: 1, startRow: 1, startColumn: 1 }
  }
  // 表头筛选：覆盖固定列（含 MC），有周列时一并覆盖
  const filterLastCol = Math.max(weekStartCol0 + periods.length, columns.length) - 1
  if (columns.length && filterLastCol >= 0) {
    sheet.autoFilter = {
      ref: {
        startRow: hasPeriods ? 1 : 0,
        endRow: hasPeriods ? Math.max(rows.length + 1, 1) : Math.max(rows.length, 0),
        startColumn: 0,
        endColumn: filterLastCol
      }
    }
  }
  if (mergeData.length) sheet.mergeData = mergeData

  return {
    workbook: {
      id: workbookId,
      name: workbookName,
      appVersion: '3.0.0-alpha',
      styles: mpStyles(),
      sheets: { [sheetId]: sheet },
      sheetOrder: [sheetId],
      calculationSettings: { iterativeCalculation: false }
    },
    meta: { sheetId, columns, periods, dataFirstRow0, headerRows }
  }
}