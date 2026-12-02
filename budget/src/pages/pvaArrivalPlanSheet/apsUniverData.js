/**
 * 把后端返回的「值 + 公式 + 合并」转成 Univer 可用的单元格数据。
 */

/** 飞书/Sheets 专有函数，Univer 不支持。 */
const UNSUPPORTED_FN = /ARRAY_CONSTRAIN|ARRAYFORMULA|FLATTEN|QUERY\(|IMPORTRANGE|SPLIT\(/i

export function isUnsupportedFormula (formula) {
  if (!formula) return false
  const f = String(formula)
  if (UNSUPPORTED_FN.test(f)) return true
  // 跨表 / 跨 sheet 引用，Univer 无法重算，只展示飞书算好的值
  if (/'[^']+'!|![A-Z]+\d/i.test(f)) return true
  return false
}

/** 列号(0-based) -> A1 列名 */
export function colLetter (ci) {
  let n = ci + 1
  let s = ''
  while (n > 0) {
    const rem = (n - 1) % 26
    s = String.fromCharCode(65 + rem) + s
    n = Math.floor((n - 1) / 26)
  }
  return s
}

/** "A9:C11" -> {startRow, startColumn, endRow, endColumn}，全部 0-based */
export function parseA1Range (text) {
  const m = String(text || '').match(/^([A-Z]+)(\d+):([A-Z]+)(\d+)$/)
  if (!m) return null
  return {
    startColumn: colIdx(m[1]),
    startRow: Number(m[2]) - 1,
    endColumn: colIdx(m[3]),
    endRow: Number(m[4]) - 1
  }
}

export function colIdx (letters) {
  let n = 0
  for (let i = 0; i < letters.length; i++) n = n * 26 + (letters.charCodeAt(i) - 64)
  return n - 1
}

/** 与缺料表一致：千分位整数 */
const INTEGER_QTY_FMT = { n: { pattern: '#,##0;[Red]-#,##0;"-"' } }

function parseDisplayNumber (display) {
  const t = String(display ?? '').trim().replace(/,/g, '')
  if (t === '' || t === '-') return null
  if (!/^-?\d+(\.\d+)?$/.test(t)) return null
  const num = Number(t)
  if (Number.isNaN(num)) return null
  return Math.round(num)
}

function cellValue (display) {
  if (display === '') return null
  const n = parseDisplayNumber(display)
  if (n != null) return n
  return display
}

function applyIntegerFormat (cellStyle, v) {
  if (typeof v === 'number' && Number.isFinite(v)) {
    Object.assign(cellStyle, INTEGER_QTY_FMT)
  }
  return cellStyle
}

/** 后端 merges：A1 字符串或 {startRow,endRow,startColumn,endColumn} */
export function toUniverMerge (m) {
  if (!m) return null
  if (typeof m === 'string') {
    return parseA1Range(m)
  }
  if (typeof m === 'object') {
    const sr = Number(m.startRow)
    const er = Number(m.endRow ?? m.startRow)
    const sc = Number(m.startColumn ?? m.startCol)
    const ec = Number(m.endColumn ?? m.endCol ?? sc)
    if (Number.isNaN(sr) || Number.isNaN(sc)) return null
    return { startRow: sr, endRow: er, startColumn: sc, endColumn: ec }
  }
  return null
}

/** 与飞书 RD瓶颈（汇总）格线深色一致 */
const ARRIVAL_BORDER_RGB = '#262626'
const BORDER_EDGE = { s: 1, cl: { rgb: ARRIVAL_BORDER_RGB } }
/** 仅组与组之间的横线 */
const BORDER_GROUP_H = { s: 1, cl: { rgb: ARRIVAL_BORDER_RGB } }
const BORDER_HIDE = { s: 0 }
/** 总缺口行底色：浅黄（飞书 RD瓶颈汇总） */
const BG_TOTAL_GAP = '#FFFF99'

const GRID_BORDER = {
  t: BORDER_EDGE,
  r: BORDER_EDGE,
  b: BORDER_EDGE,
  l: BORDER_EDGE
}

function toUniverStyle (src = {}, border = GRID_BORDER) {
  const s = { ff: '微软雅黑', fs: 10, vt: 2, bd: border }
  if (src.bg) s.bg = { rgb: String(src.bg) }
  if (src.color) s.cl = { rgb: String(src.color) }
  if (src.bold) s.bl = 1
  if (src.align === 'center') s.ht = 2
  else if (src.align === 'right') s.ht = 3
  return s
}

/** B 列「类型」（与项目一起定边框组；不用右侧 T 列类型） */
function blockTypeColIndex (headers = []) {
  const i = findHeaderCol(headers, h => headerText(h) === '类型')
  return i >= 0 ? i : 1
}

function groupLeaderCols (headers = []) {
  return {
    project: findHeaderCol(headers, h => h.includes('项目')),
    type: blockTypeColIndex(headers),
    owner: findHeaderCol(headers, h => headerText(h) === '采购'),
    process: findHeaderCol(headers, h => headerText(h) === '制程')
  }
}

function rowLeaderPatch (row, cols) {
  return {
    p: cols.project >= 0 ? cellAt(row, cols.project) : '',
    t: cols.type >= 0 ? cellAt(row, cols.type) : '',
    o: cols.owner >= 0 ? cellAt(row, cols.owner) : '',
    pr: cols.process >= 0 ? cellAt(row, cols.process) : ''
  }
}

function leaderPatchAllEmpty (patch) {
  return !patch.p && !patch.t && !patch.o && !patch.pr
}

/** 一组 = 同一「项目 + 类型 + 采购 + 制程」；四列皆空为续行；插行重复写出四列仍算同组 */
function rowBreaksGroupKey (patch, key) {
  if (patch.p && key.p && patch.p !== key.p) return true
  if (patch.t && key.t && patch.t !== key.t) return true
  if (patch.o && key.o && patch.o !== key.o) return true
  if (patch.pr && key.pr && patch.pr !== key.pr) return true
  return false
}

function resolveGroupKeyAt (rows, headers, idx) {
  const cols = groupLeaderCols(headers)
  const key = { p: '', t: '', o: '', pr: '' }
  for (let k = idx; k >= 0; k--) {
    const patch = rowLeaderPatch(rows[k], cols)
    if (!key.p && patch.p) key.p = patch.p
    if (!key.t && patch.t) key.t = patch.t
    if (!key.o && patch.o) key.o = patch.o
    if (!key.pr && patch.pr) key.pr = patch.pr
  }
  return { ...key, cols }
}

/**
 * 一组 = 项目 + 类型 + 采购 + 制程；续行四列可空；到料/缺口行跟在首行后。
 */
function buildProjectGroups (headers, rows) {
  const cols = groupLeaderCols(headers)
  const groups = []
  let i = 0
  while (i < rows.length) {
    const key = resolveGroupKeyAt(rows, headers, i)
    let end = i
    for (let j = i + 1; j < rows.length; j++) {
      const patch = rowLeaderPatch(rows[j], cols)
      if (leaderPatchAllEmpty(patch)) {
        end = j
        continue
      }
      if (rowBreaksGroupKey(patch, key)) break
      end = j
    }
    groups.push({ start: i, end })
    i = end + 1
  }
  return groups
}

function groupForRow (rowIdx, groups) {
  for (const g of groups) {
    if (rowIdx >= g.start && rowIdx <= g.end) return g
  }
  return { start: rowIdx, end: rowIdx }
}

function remarkColIndex (headers = []) {
  return findHeaderCol(headers, h => h.includes('备注'))
}

function modelTypeColIndex (headers = []) {
  return findHeaderCol(headers, h => h.includes('机种类型'))
}

/**
 * A~机种类型（含备注）：左右竖线；组内不要横线，仅组顶/组底。
 * 机种列及向右：与飞书一致，组内保留横线网格。
 */
function dataCellBorders (rowIdx, col0, group, headers) {
  const colorFrom = colorStartColIndex(headers)
  const throughCol = Math.max(
    remarkColIndex(headers),
    modelTypeColIndex(headers),
    colorFrom - 1
  )
  const first = rowIdx === group.start
  const last = rowIdx === group.end
  const bd = { l: BORDER_EDGE, r: BORDER_EDGE }

  if (col0 >= colorFrom) {
    if (first && rowIdx === 0) {
      bd.t = BORDER_EDGE
    } else if (first) {
      bd.t = BORDER_HIDE
    } else {
      bd.t = BORDER_EDGE
    }
    bd.b = last ? BORDER_GROUP_H : BORDER_EDGE
    return bd
  }

  if (col0 <= throughCol) {
    if (first && rowIdx === 0) {
      bd.t = BORDER_EDGE
    } else if (first) {
      bd.t = BORDER_GROUP_H
    } else {
      bd.t = BORDER_HIDE
    }
    if (last) {
      bd.b = BORDER_GROUP_H
    } else {
      bd.b = BORDER_HIDE
    }
    return bd
  }

  bd.t = BORDER_HIDE
  bd.b = BORDER_HIDE
  return bd
}

/**
 * 飞书日期列表头是「每月 1 号」的序列号（46447 = 2027-03-01）。
 * 页面统一显示成「月-年」，如 Mar-27；点开仍是每月 1 号。
 */
const MONTH_ABBR = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun',
  'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

function formatHeader (h) {
  const s = String(h).trim()
  if (!/^\d{4,5}(\.0+)?$/.test(s)) return h
  const d = excelSerialToDate(s)
  if (!d) return h
  return `${MONTH_ABBR[d.getUTCMonth()]}-${String(d.getUTCFullYear()).slice(-2)}`
}

/** 序列号 -> 每月 1 号的 Date（UTC），非日期返回 null */
export function excelSerialToDate (serial) {
  const n = Number(serial)
  if (!Number.isFinite(n) || n < 30000 || n > 80000) return null
  return new Date(Date.UTC(1899, 11, 30) + n * 86400000)
}

/** 时间列表头是否「每月 1 号」序列号 */
export function isMonthSerialHeader (h) {
  return excelSerialToDate(h) != null
}

/** 右侧「类型」列（T 列，与飞书一致），用于缺口行底色 */
function gapTypeColIndex (headers = []) {
  for (let i = headers.length - 1; i >= 0; i--) {
    if (headerText(headers[i]) === '类型') return i
  }
  return 19
}

export function modelColIndex (headers = []) {
  return findHeaderCol(headers, h => h === '机种')
}

/** 机种列：到料计划 / 到料计划120-xxxx / 去空格后仍含「到料计划」 */
export function isArrivalPlanModelCell (model) {
  const raw = String(model ?? '').replace(/\u00A0/g, ' ').replace(/\u3000/g, ' ').trim()
  if (!raw) return false
  if (raw.includes('到料计划')) return true
  const compact = raw.replace(/\s+/g, '')
  return compact.includes('到料计划')
}

/** 行底色从「机种」列起向右（与飞书 RD瓶颈汇总一致） */
function colorStartColIndex (headers = []) {
  const m = modelColIndex(headers)
  return m >= 0 ? m : 14
}

/**
 * 总缺口 / 订单缺口公式行（与后端 ArrivalPlanSheetService.isGapSummaryRow 口径一致）。
 *
 * 后端把「B 列类型 + T 列类型 + 机种」拼起来找关键字，任一处出现都算缺口行。
 * 这里如果只查 B 列和机种，遇到「B 列没写、只有右侧 T 列标了总缺口」的行就会误判成
 * 可编辑行：用户改完点保存，后端按缺口行拒绝，改动直接丢掉。
 */
export function isGapSummaryRow (line, headers = []) {
  if (!line) return false
  const typeCol = blockTypeColIndex(headers)
  const tail = gapTypeColIndex(headers)
  const mi = modelColIndex(headers)
  const blob = [
    cellAt(line, typeCol),
    tail === typeCol ? '' : cellAt(line, tail),
    mi >= 0 ? cellAt(line, mi) : ''
  ].join('\n')
  return blob.includes('总缺口') || blob.includes('订单缺口')
}

/**
 * 仅「机种」含「到料计划」的行可改、可保存（colPatch=本次编辑后的机种值）。
 * 总缺口 / 订单缺口行永不编辑，避免保存盖公式。
 */
export function isArrivalPlanEditableRow (line, headers = {}, colPatch = {}) {
  const mi = modelColIndex(headers)
  if (mi < 0 || !line) return false
  if (isGapSummaryRow(line, headers)) return false
  const model = colPatch[mi] != null ? String(colPatch[mi]) : cellAt(line, mi)
  return isArrivalPlanModelCell(model)
}

/**
 * 飞书插行：插在「本组总缺口/订单缺口」之前（紧挨最后一条到料计划之后）。
 * beforeRowNo=0 表示整张表末尾追加。
 */
export function mergeRowWithCellPatch (line, colPatch = {}, headers = []) {
  const n = Math.max(
    Array.isArray(line) ? line.length : 0,
    headers.length,
    ...Object.keys(colPatch).map(k => Number(k) + 1)
  )
  const out = []
  for (let i = 0; i < n; i++) {
    if (colPatch[i] != null) out[i] = colPatch[i]
    else out[i] = cellAt(line, i) || null
  }
  return out
}

/**
 * 插在本组总缺口/订单缺口之前。anchorIdx=当前选中数据行(0-based)，未选则取最后一条到料计划行。
 */
/** 插行种子行（Excel 行号）：优先选中行，否则本组最后一条到料计划行 */
export function resolveInsertSeedRowNo (headers = [], rows = [], rowNos = [], anchorIdx = -1) {
  if (anchorIdx >= 0 && anchorIdx < rowNos.length && rowNos[anchorIdx] != null) {
    return rowNos[anchorIdx]
  }
  const mi = modelColIndex(headers)
  for (let i = rows.length - 1; i >= 0; i--) {
    const model = mi >= 0 && rows[i] ? cellAt(rows[i], mi) : ''
    if (isArrivalPlanModelCell(model) && rowNos[i]) return rowNos[i]
  }
  if (rows.length && rowNos.length) {
    return rowNos[Math.min(rows.length, rowNos.length) - 1]
  }
  return undefined
}

export function computeInsertBeforeRowNo (headers = [], rows = [], rowNos = [], anchorIdx = -1) {
  if (!rows.length || !rowNos.length) return 0
  const mi = modelColIndex(headers)
  let idx = anchorIdx
  if (idx < 0 || idx >= rows.length) {
    for (let i = rows.length - 1; i >= 0; i--) {
      if (mi >= 0 && isArrivalPlanModelCell(cellAt(rows[i], mi))) {
        idx = i
        break
      }
    }
  }
  if (idx < 0) return 0
  const key = resolveGroupKeyAt(rows, headers, idx)
  const cols = key.cols || groupLeaderCols(headers)
  if (isGapSummaryRow(rows[idx], headers)) return rowNos[idx]
  for (let j = idx + 1; j < rows.length; j++) {
    const patch = rowLeaderPatch(rows[j], cols)
    if (!leaderPatchAllEmpty(patch) && rowBreaksGroupKey(patch, key)) break
    if (isGapSummaryRow(rows[j], headers)) return rowNos[j]
  }
  return rowNos[idx] + 1
}

function cellAt (line, ci) {
  if (!line || ci < 0 || ci >= line.length || line[ci] == null) return ''
  return String(line[ci]).trim()
}

/** 「总需求 / 净需求」汇总行（常见在 B 列或机种列；到料计划行不算） */
export function isTotalDemandRow (line, headers = []) {
  const typeCol = blockTypeColIndex(headers)
  const mi = modelColIndex(headers)
  const model = mi >= 0 ? cellAt(line, mi) : ''
  if (isArrivalPlanModelCell(model)) return false
  const blob = [cellAt(line, typeCol), model].join('\n')
  if (blob.includes('总缺口') || blob.includes('订单缺口')) return false
  return blob.includes('总需求') || blob.includes('净需求')
}

/** 行类型：缺口看全行；灰底仅限 B 列「总需求」；到料计划机种行恒为普通数据行 */
function rowStyleCatalogKey (line, headers) {
  const mi = modelColIndex(headers)
  const model = mi >= 0 ? cellAt(line, mi) : ''
  if (isArrivalPlanModelCell(model)) return 'row_data'
  const ti = gapTypeColIndex(headers)
  const typeCol = blockTypeColIndex(headers)
  const blob = [cellAt(line, typeCol), cellAt(line, ti), model].join('\n')
  if (blob.includes('订单缺口')) return 'row_order_gap'
  if (blob.includes('总缺口')) return 'row_total_gap'
  if (isTotalDemandRow(line, headers)) return 'row_total_demand'
  return 'row_data'
}

function styleForHeader (catalog) {
  return toUniverStyle(catalog.hdr || { bg: '#0070C0', color: '#FFFFFF', bold: true, align: 'center' })
}

function projectColIndex (headers = []) {
  return findHeaderCol(headers, h => h.includes('项目'))
}

/** 数据区排版：默认 10 号左对齐；A 列项目 12 号居中（与飞书一致） */
function applyDataTypography (s, col0, headers) {
  s.ff = '微软雅黑'
  s.fs = 10
  s.vt = 2
  const colorFrom = colorStartColIndex(headers)
  const pi = projectColIndex(headers)
  if (col0 === pi && pi >= 0) {
    s.fs = 12
    s.ht = 2
    s.vt = 2
    return s
  }
  if (col0 >= 20) s.ht = 3
  else s.ht = 1
  return s
}

function styleForDataCell (line, col0, catalog, headers, rowIdx, groups) {
  const riskCol = 12
  const colorFrom = colorStartColIndex(headers)
  let key = 'row_data'
  if (col0 >= colorFrom) {
    key = rowStyleCatalogKey(line, headers)
  }
  if (col0 === riskCol) {
    const self = cellAt(line, col0)
    if (self.includes('紧急') || self.includes('停线')) key = 'risk_emergency'
    else if (self.includes('高风险') || self.includes('预警')) key = 'risk_high'
  }
  if (col0 >= 20) {
    const v = cellAt(line, col0).replace(/,/g, '')
    const n = Number(v)
    if (v !== '' && !Number.isNaN(n) && n < 0) key = 'num_neg'
    else if (col0 >= colorFrom) {
      const gapKey = rowStyleCatalogKey(line, headers)
      if (gapKey !== 'row_data') key = gapKey
    }
  }
  const g = groupForRow(rowIdx, groups)
  const bd = dataCellBorders(rowIdx, col0, g, headers)
  const cellStyle = toUniverStyle(catalog[key] || catalog.row_data || {}, bd)
  applyDataTypography(cellStyle, col0, headers)
  paintRow(cellStyle, line, col0, headers)
  return cellStyle
}

/**
 * @returns {{cellData: object, mergeData: Array, lockedCells: string[]}}
 */
export function buildUniverCellData ({
  headers = [],
  rows = [],
  formulas = [],
  rowNos = [],
  merges = [],
  headerRow = 8,
  styleCatalog = {},
  /** 过滤后的行紧挨表头排，不再按飞书原始行号留出大段空白 */
  compact = true
} = {}) {
  const cellData = {}
  const lockedCells = []
  const catalog = styleCatalog || {}
  const headerStyle = styleForHeader(catalog)
  const projectGroups = buildProjectGroups(headers, rows)

  const ensureRow = (r) => {
    if (!cellData[r]) cellData[r] = {}
    return cellData[r]
  }

  const headerR = compact ? 0 : headerRow - 1
  headers.forEach((h, ci) => {
    if (h == null || h === '') return
    ensureRow(headerR)[ci] = {
      v: formatHeader(h),
      s: headerStyle
    }
  })

  const rowNoByDisplay = {}
  for (let i = 0; i < rows.length; i++) {
    const excelRow = rowNos[i] || (headerRow + 1 + i)
    const r = compact ? (1 + i) : (excelRow - 1)
    rowNoByDisplay[r] = excelRow
    const line = rows[i] || []
    const fLine = formulas[i] || []
    for (let ci = 0; ci < headers.length; ci++) {
      const raw = line[ci]
      const f = fLine[ci]
      const hasF = f != null && String(f).trim() !== ''
      const display = raw == null ? '' : String(raw)
      const v = cellValue(display)

      const cellStyle = styleForDataCell(line, ci, catalog, headers, i, projectGroups)
      if (hasF && !isUnsupportedFormula(f)) {
        applyIntegerFormat(cellStyle, v)
        const cell = { f: String(f).replace(/^=/, ''), s: cellStyle }
        if (v != null && v !== '') cell.v = v
        ensureRow(r)[ci] = cell
        continue
      }
      if (hasF && isUnsupportedFormula(f)) {
        const parsed = parseDisplayNumber(display)
        if (parsed != null) {
          applyIntegerFormat(cellStyle, parsed)
          ensureRow(r)[ci] = {
            v: parsed,
            s: { ...cellStyle, bg: cellStyle.bg || { rgb: '#f7f8fa' } }
          }
        } else {
          ensureRow(r)[ci] = {
            v: display,
            s: { ...cellStyle, bg: cellStyle.bg || { rgb: '#f7f8fa' } }
          }
        }
        lockedCells.push(`${r}:${ci}`)
        continue
      }
      if (display === '') continue
      applyIntegerFormat(cellStyle, v)
      ensureRow(r)[ci] = { v, s: cellStyle }
    }
  }

  // 不做单元格合并（与飞书编辑行新增一致，避免合并导致保存写到错行）
  const mergeData = []

  for (let i = 0; i < rows.length; i++) {
    const r = compact ? 1 + i : ((rowNos[i] || (headerRow + 1 + i)) - 1)
    const line = rows[i] || []
    const rowObj = ensureRow(r)
    for (let ci = 0; ci < headers.length; ci++) {
      if (rowObj[ci]) continue
      rowObj[ci] = { v: '', s: styleForDataCell(line, ci, catalog, headers, i, projectGroups) }
    }
  }
  // 表头空列也补边框
  const hdrRow = ensureRow(headerR)
  for (let ci = 0; ci < headers.length; ci++) {
    if (!hdrRow[ci] && headers[ci] != null && headers[ci] !== '') {
      hdrRow[ci] = { v: formatHeader(headers[ci]), s: headerStyle }
    } else if (!hdrRow[ci]) {
      hdrRow[ci] = { v: '', s: headerStyle }
    }
  }

  const columnData = {}
  headers.forEach((h, ci) => {
    const n = String(h || '').replace(/\n/g, '').length
    columnData[ci] = { w: Math.min(160, Math.max(72, n * 12 + 24)) }
  })
  const rowData = { 0: { h: 36 } }
  for (let i = 0; i < rows.length; i++) {
    rowData[compact ? 1 + i : ((rowNos[i] || (headerRow + 1 + i)) - 1)] = { h: 26 }
  }

  return { cellData, mergeData, lockedCells, rowNoByDisplay, columnData, rowData }
}

/** 合并区内除左上角外的格子不单独建格，避免合并后左右边框错位 */
function mergeCoverage (mergeData = []) {
  const covered = new Set()
  for (const m of mergeData) {
    const sr = Number(m.startRow)
    const er = Number(m.endRow)
    const sc = Number(m.startColumn)
    const ec = Number(m.endColumn)
    if (!Number.isFinite(sr) || !Number.isFinite(sc)) continue
    for (let r = sr; r <= er; r++) {
      for (let c = sc; c <= ec; c++) {
        if (r === sr && c === sc) continue
        covered.add(`${r}:${c}`)
      }
    }
  }
  return covered
}

/** 飞书行号(0-based) → 当前表上的行号。过滤掉的行不在表里，合并区只保留还在的行。 */
function remapMerges (merges, headerRow, rowNos, compact) {
  const toDisplay = {}
  toDisplay[headerRow - 1] = compact ? 0 : headerRow - 1
  for (let i = 0; i < rowNos.length; i++) {
    const excel0 = (rowNos[i] || (headerRow + 1 + i)) - 1
    toDisplay[excel0] = compact ? (1 + i) : excel0
  }
  const out = []
  for (const m of merges) {
    const rg = toUniverMerge(m)
    if (!rg) continue
    const rows = []
    for (let r = rg.startRow; r <= rg.endRow; r++) {
      if (toDisplay[r] != null) rows.push(toDisplay[r])
    }
    if (!rows.length) continue
    rows.sort((a, b) => a - b)
    const startRow = rows[0]
    const endRow = rows[rows.length - 1]
    if (endRow - startRow + 1 !== rows.length) continue
    if (endRow === startRow && rg.endColumn === rg.startColumn) continue
    out.push({
      startRow,
      endRow,
      startColumn: rg.startColumn,
      endColumn: rg.endColumn
    })
  }
  return out
}

function headerText (h) {
  return String(h || '').replace(/\s+/g, '')
}

function findHeaderCol (headers, pred) {
  for (let i = 0; i < headers.length; i++) {
    if (pred(headerText(headers[i]))) return i
  }
  return -1
}

/** 备注列风险色；总需求/缺口行底色仅自「机种」列向右（机种前保持白底） */
function paintRow (cellStyle, line, ci, headers) {
  const riskCol = 12
  const colorFrom = colorStartColIndex(headers)
  const self = cellAt(line, ci)
  const gapKey = rowStyleCatalogKey(line, headers)
  if (ci === riskCol) {
    if (self.includes('紧急') || self.includes('停线')) {
      cellStyle.bg = { rgb: '#FF0000' }
      cellStyle.cl = { rgb: '#FFFFFF' }
      cellStyle.bl = 1
    } else if (self.includes('高风险') || self.includes('预警')) {
      cellStyle.bg = { rgb: '#FFFF00' }
      cellStyle.cl = { rgb: '#C00000' }
      cellStyle.bl = 1
    }
    return
  }
  if (ci < colorFrom) {
    if (gapKey === 'row_total_demand') {
      cellStyle.bg = { rgb: '#FFFFFF' }
    }
    return
  }
  if (gapKey === 'row_total_demand') {
    cellStyle.bg = { rgb: '#EDEDED' }
    return
  }
  if (gapKey === 'row_order_gap') cellStyle.bg = { rgb: '#C6E0B4' }
  else if (gapKey === 'row_total_gap') cellStyle.bg = { rgb: BG_TOTAL_GAP }
}

function rowText (row) {
  if (!row) return ''
  return row.map(v => (v == null ? '' : String(v))).join(' ')
}

function isArrivalRow (row) {
  return rowText(row).includes('到料')
}

/**
 * 同一项目名为一组：项目→备注整组竖向合并（无横线）。
 * 机种、用量：除到料行外两行一组、中间无横线。周列不合并。
 */
function buildGroupMerges (headers, rows) {
  const projectCol = findHeaderCol(headers, h => h.includes('项目'))
  const remarkCol = findHeaderCol(headers, h => h.includes('备注'))
  const modelCol = findHeaderCol(headers, h => h === '机种')
  const qtyCol = findHeaderCol(headers, h => h.includes('用量'))
  const left = projectCol < 0 ? 0 : projectCol
  const right = remarkCol < left ? left : remarkCol
  const out = []
  const cell = (row, c) => {
    if (!row || c < 0 || c >= row.length || row[c] == null) return ''
    return String(row[c]).trim()
  }

  let i = 0
  while (i < rows.length) {
    const name = cell(rows[i], left)
    let end = i
    if (name) {
      for (let j = i + 1; j < rows.length; j++) {
        const next = cell(rows[j], left)
        if (next && next !== name) break
        end = j
      }
    }
    if (end > i) {
      const skipPair = new Set([modelCol, qtyCol].filter(c => c >= 0))
      for (let c = left; c <= right; c++) {
        if (skipPair.has(c)) continue
        out.push({ startRow: 1 + i, endRow: 1 + end, startColumn: c, endColumn: c })
      }
      const pairCols = [modelCol, qtyCol].filter(c => c >= 0)
      let pending = -1
      for (let j = i; j <= end; j++) {
        if (isArrivalRow(rows[j])) {
          pending = -1
          continue
        }
        if (pending < 0) {
          pending = j
          continue
        }
        for (const c of pairCols) {
          out.push({ startRow: 1 + pending, endRow: 1 + j, startColumn: c, endColumn: c })
        }
        pending = -1
      }
    }
    i = end + 1
  }
  return out
}