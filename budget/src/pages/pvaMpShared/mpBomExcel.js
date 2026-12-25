/**
 * BOM维护 · Excel 导出 / 导入
 *
 * 单行表头；导入按列标题文案对齐字段（不依赖列顺序），
 * 兼容「描述 Description」「替代组 AlternateGroup」等双语表头。
 */
import * as XLSX from 'xlsx'
import ExcelJS from 'exceljs'

/** 与后端 MrpBomService.BOM_COLUMNS 一致 */
export const BOM_FIXED_COLS = [
  { key: 'versionNo', label: '版本号' },
  { key: 'projectGroup', label: '项目组' },
  { key: 'materialType', label: '物料类型' },
  { key: 'modelName', label: '机种' },
  { key: 'projectCode', label: '项目代码' },
  { key: 'processOrPcba', label: '制程端/PCBA料号' },
  { key: 'pcbaEvbVer', label: 'PCBA/EVB版本' },
  { key: 'topPn', label: 'Top PN' },
  { key: 'parentPn', label: 'Parent PN' },
  { key: 'bomMaterialNo', label: 'BOM料号' },
  { key: 'versionRev', label: '版本version' },
  { key: 'ownerName', label: 'Owner' },
  { key: 'partType', label: 'Part Type' },
  { key: 'description', label: '描述 Description' },
  { key: 'qtyBom', label: 'Qty-BOM' },
  { key: 'scrapRate', label: '报废率' },
  { key: 'supplier', label: 'Suppier' },
  { key: 'remark', label: 'Remark' },
  { key: 'altGroup', label: '替代组 AlternateGroup' },
  { key: 'priority', label: '优先级 Priority' },
  { key: 'materialPhase', label: '材料阶段 Material Phase' }
]

const NUMERIC_KEYS = new Set(['qtyBom', 'scrapRate'])

/** 整数列格式（不含小数段，避免中文 Excel 筛选项出现 1.） */
const NUM_FMT_INT = '#,##0;-#,##0;"-"'
const NUM_FMT_RATE = '#,##0.######;[Red]-#,##0.######;"-"'

function norm(v) {
  return String(v == null ? '' : v).trim()
}

function parseBomNumeric(raw) {
  if (raw == null || raw === '') return null
  if (typeof raw === 'number' && Number.isFinite(raw)) return raw
  let s = String(raw).replace(/,/g, '').trim()
  if (s === '' || s === '-') return null
  if (/^-?\d+\.$/.test(s)) s = s.slice(0, -1)
  const n = Number(s)
  return Number.isFinite(n) ? n : null
}

/**
 * Qty-BOM：原来整数 → 导出整数（含「12.」尾点）；原来有小数 → 保留小数。
 */
function toQtyBomValue(v) {
  if (v == null || v === '') return ''
  if (typeof v === 'number' && Number.isFinite(v)) {
    if (Number.isInteger(v)) return v
    const snapped = Math.round(v * 1e6) / 1e6
    if (Math.abs(snapped - Math.round(snapped)) < 1e-9) return Math.round(snapped)
    return snapped
  }
  const s0 = String(v).replace(/,/g, '').trim()
  if (s0 === '' || s0 === '-') return ''
  if (/^-?\d+\.$/.test(s0)) return parseInt(s0, 10)
  if (/^-?\d+$/.test(s0)) return parseInt(s0, 10)
  const n = Number(s0)
  if (!Number.isFinite(n)) return norm(v)
  const dot = s0.indexOf('.')
  if (dot < 0) return n
  const frac = s0.slice(dot + 1)
  if (frac === '' || /^0+$/.test(frac)) return Math.round(n)
  return n
}

/** 写入 Excel：整数用纯整数格式；小数按原串有效小数位数设格式 */
function parseQtyBomForExcel(raw) {
  const value = toQtyBomValue(raw)
  if (value === '' || typeof value !== 'number') {
    return { value, numFmt: NUM_FMT_INT }
  }
  if (Number.isInteger(value)) {
    return { value, numFmt: NUM_FMT_INT }
  }
  let places = 0
  if (typeof raw === 'string') {
    const s0 = raw.replace(/,/g, '').trim()
    const dot = s0.indexOf('.')
    if (dot >= 0) {
      const frac = s0.slice(dot + 1)
      if (frac && !/^0+$/.test(frac)) {
        const sig = frac.replace(/0+$/, '')
        places = Math.min(Math.max(sig.length || 1, 1), 6)
      }
    }
  }
  if (places <= 0) {
    const s = String(value)
    const dot = s.indexOf('.')
    if (dot >= 0) {
      const sig = s.slice(dot + 1).replace(/0+$/, '')
      places = Math.min(Math.max(sig.length || 1, 1), 6)
    }
  }
  const hashes = '#'.repeat(places)
  return { value, numFmt: `#,##0.${hashes};-#,##0.${hashes};"-"` }
}

function toCellValue(key, v) {
  if (v == null || v === '') return ''
  if (key === 'qtyBom') return toQtyBomValue(v)
  if (NUMERIC_KEYS.has(key)) {
    const n = parseBomNumeric(v)
    if (n == null) return norm(v)
    return n
  }
  return norm(v)
}

function todayStamp() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}`
}

function textWidthCjk(text) {
  let w = 0
  for (const ch of String(text == null ? '' : text)) {
    w += ch.charCodeAt(0) > 255 ? 2 : 1
  }
  return w
}

function downloadBlob(blob, fileName) {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = fileName
  a.style.display = 'none'
  document.body.appendChild(a)
  a.click()
  document.body.removeChild(a)
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

function buildHeaderLabelMap() {
  const map = {}
  const put = (label, key) => {
    const k = norm(label)
    if (!k) return
    const low = k.toLowerCase()
    map[k] = key
    map[low] = key
    map[k.replace(/\s+/g, '')] = key
  }
  for (const c of BOM_FIXED_COLS) {
    put(c.label, c.key)
    put(c.key, c.key)
    for (const part of c.label.split(/\s+/)) {
      put(part, c.key)
    }
  }
  put('项目号', 'projectCode')
  put('料号', 'bomMaterialNo')
  put('BOM料号', 'bomMaterialNo')
  put('Supplier', 'supplier')
  put('供应商', 'supplier')
  put('描述', 'description')
  put('替代组', 'altGroup')
  put('优先级', 'priority')
  put('材料阶段', 'materialPhase')
  put('制程端', 'processOrPcba')
  put('PCBA料号', 'processOrPcba')
  put('制程端/PCBA料号', 'processOrPcba')
  put('材料阶段Material Phase', 'materialPhase')
  return map
}

/** 整包 RD 物料总需求 · BOM 数据所在 Sheet（与后端 MpDemandExportSheets 一致） */
const PREFERRED_BOM_SHEETS = ['BOM清单&需求-DP', 'BOM清单&需求', 'BOM维护']

function pickBomWorksheetName(names) {
  const list = names || []
  const normNames = list.map((n) => norm(n))
  for (const pref of PREFERRED_BOM_SHEETS) {
    const idx = normNames.findIndex((n) => n === pref || n.includes(pref.replace(/&/g, '')))
    if (idx >= 0) return list[idx]
  }
  const fuzzy = list.find((n) => /BOM\s*清单/i.test(n) && /需求|维护|DP/i.test(n))
  if (fuzzy) return fuzzy
  const only = list.find((n) => /^BOM维护$/i.test(norm(n)))
  if (only) return only
  if (list.length === 1) return list[0]
  throw new Error(
    `这是多 Sheet 工作簿，没找到 BOM 页。请使用含「BOM清单&需求-DP」的 RD 总需求文件，`
      + `或「BOM维护」单页导出的 Excel。当前工作表：${list.join('、')}`
  )
}

function scoreHeaderRow(cells) {
  let score = 0
  const keys = new Set()
  for (const cell of cells || []) {
    const key = resolveHeaderKey(cell)
    if (key) {
      score += 1
      keys.add(key)
    }
  }
  if (keys.has('bomMaterialNo')) score += 3
  if (keys.has('qtyBom')) score += 1
  if (keys.has('materialType')) score += 1
  return score
}

const HEADER_LABEL_MAP = buildHeaderLabelMap()

function resolveHeaderKey(cellText) {
  const t = norm(cellText)
  if (!t) return null
  return (
    HEADER_LABEL_MAP[t]
    || HEADER_LABEL_MAP[t.toLowerCase()]
    || HEADER_LABEL_MAP[t.replace(/\s+/g, '')]
    || null
  )
}

function rowBlank(line) {
  return !(line || []).some((c) => norm(c) !== '')
}

function resolveWorksheet(wb, sheetName) {
  const sheets = wb?.Sheets
  if (!sheets) return null
  if (sheets[sheetName]) return sheets[sheetName]
  const want = norm(sheetName).toLowerCase()
  const names = wb.SheetNames || Object.keys(sheets)
  for (const n of names) {
    if (norm(n).toLowerCase() === want && sheets[n]) return sheets[n]
  }
  const keys = Object.keys(sheets)
  if (keys.length === 1) return sheets[keys[0]]
  return null
}

function sheetIndex(names, sheetName) {
  const want = norm(sheetName).toLowerCase()
  const idx = (names || []).findIndex((n) => norm(n).toLowerCase() === want)
  if (idx >= 0) return idx
  return (names || []).findIndex((n) => /BOM\s*清单/i.test(n) && /需求|维护|DP/i.test(n))
}

/** 排除误把「光学投产汇总」等 Sheet 当 BOM 读入的行 */
function isImportableBomRow(row) {
  if (norm(row.bomMaterialNo)) return true
  const core = norm(row.modelName) && (norm(row.processOrPcba) || norm(row.projectCode))
  if (!core) return false
  return ['materialType', 'qtyBom', 'description', 'partType', 'supplier', 'altGroup']
    .some((k) => norm(row[k]) !== '')
}

/**
 * @param {object} opts
 * @param {Array} opts.rows
 * @param {string} [opts.versionNo]
 * @param {string} [opts.fileName]
 */
export async function exportBomExcel(opts = {}) {
  const rows = opts.rows || []
  const versionNo = norm(opts.versionNo)
  const cols = Array.isArray(opts.columns) && opts.columns.length ? opts.columns : BOM_FIXED_COLS
  const dataFirstRow = 2
  const dataLastRow = dataFirstRow + rows.length - 1

  const wb = new ExcelJS.Workbook()
  wb.creator = '物料组管理系统'
  wb.created = new Date()
  const ws = wb.addWorksheet('BOM维护', {
    views: [
      {
        state: 'frozen',
        xSplit: 4,
        ySplit: 1,
        topLeftCell: 'E2',
        activeCell: 'A2'
      }
    ]
  })

  const headerRow = ws.getRow(1)
  cols.forEach((c, i) => {
    headerRow.getCell(i + 1).value = c.label
  })
  headerRow.height = 28

  rows.forEach((row, ri) => {
    const line = ws.getRow(dataFirstRow + ri)
    cols.forEach((c, i) => {
      const cell = line.getCell(i + 1)
      if (c.key === 'versionNo') {
        cell.value = norm(row?.versionNo) || versionNo
      } else if (c.key === 'qtyBom') {
        const parsed = parseQtyBomForExcel(row?.[c.key])
        cell.value = parsed.value
        if (parsed.value !== '' && typeof parsed.value === 'number') {
          cell.numFmt = parsed.numFmt
        }
      } else {
        const v = row?.[c.key]
        cell.value = v == null ? '' : (NUMERIC_KEYS.has(c.key) ? toCellValue(c.key, v) : norm(v))
      }
    })
    line.height = 18
  })

  const borderThin = { style: 'thin', color: { argb: 'FF9DB4C8' } }
  const borderAll = { top: borderThin, left: borderThin, bottom: borderThin, right: borderThin }
  const totalCols = cols.length

  for (let c = 1; c <= totalCols; c += 1) {
    const cell = headerRow.getCell(c)
    cell.font = { bold: true, size: 10, color: { argb: 'FF233746' } }
    cell.alignment = { horizontal: 'center', vertical: 'middle', wrapText: true }
    cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FFC7DBF0' } }
    cell.border = borderAll
  }

  for (let r = dataFirstRow; r <= dataLastRow; r += 1) {
    const line = ws.getRow(r)
    for (let c = 1; c <= totalCols; c += 1) {
      const cell = line.getCell(c)
      const key = cols[c - 1].key
      cell.border = borderAll
      cell.font = { size: 10 }
      if (key === 'qtyBom') {
        cell.alignment = { horizontal: 'right', vertical: 'middle' }
        if (!cell.numFmt) cell.numFmt = NUM_FMT_INT
      } else if (key === 'scrapRate') {
        cell.alignment = { horizontal: 'right', vertical: 'middle' }
        cell.numFmt = NUM_FMT_RATE
      } else if (key === 'versionNo') {
        cell.alignment = { horizontal: 'center', vertical: 'middle' }
        cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FFEEF1F5' } }
      } else {
        cell.alignment = { horizontal: 'left', vertical: 'middle' }
      }
    }
  }

  const MIN_W = 10
  cols.forEach((c, i) => {
    let widest = textWidthCjk(c.label)
    for (const row of rows) {
      const raw = c.key === 'versionNo' ? (row?.versionNo || versionNo) : row?.[c.key]
      const w = textWidthCjk(raw)
      if (w > widest) widest = w
    }
    ws.getColumn(i + 1).width = Math.min(Math.max(widest + 2.5, MIN_W), 56)
  })

  if (rows.length) {
    ws.autoFilter = { from: { row: 1, column: 1 }, to: { row: 1, column: totalCols } }
  }
  ws.pageSetup = { orientation: 'landscape', fitToPage: true, fitToWidth: 1, fitToHeight: 0, paperSize: 9 }

  const buffer = await wb.xlsx.writeBuffer()
  const fileName = opts.fileName || `BOM维护_${todayStamp()}.xlsx`
  downloadBlob(
    new Blob([buffer], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    }),
    fileName
  )
  return { fileName, rows: rows.length, columns: cols.length }
}

/**
 * @param {ArrayBuffer} buffer
 * @returns {{rows: Array, sheetName: string, headerRowIndex: number, matchedHeaders: number, skippedRows: number}}
 */
export function parseBomExcel(buffer) {
  const nameBook = XLSX.read(buffer, { type: 'array', bookSheets: true })
  const allNames = nameBook.SheetNames || []
  const sheetName = pickBomWorksheetName(allNames)
  const idx = sheetIndex(allNames, sheetName)
  let wb = null
  let ws = null
  const readOpts = { type: 'array', cellDates: false, raw: true, dense: true }
  if (idx >= 0) {
    wb = XLSX.read(buffer, { ...readOpts, sheets: idx })
    ws = resolveWorksheet(wb, sheetName)
  }
  if (!ws) {
    wb = XLSX.read(buffer, { ...readOpts, sheets: sheetName })
    ws = resolveWorksheet(wb, sheetName)
  }
  if (!ws) {
    wb = XLSX.read(buffer, readOpts)
    const picked = pickBomWorksheetName(wb.SheetNames)
    ws = resolveWorksheet(wb, picked)
    if (!ws) throw new Error(`工作表「${picked}」读取失败（请确认文件含 BOM清单&需求-DP 页）`)
  }
  const aoa = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '', raw: true, blankrows: false })
  if (aoa.length < 2) throw new Error(`工作表「${sheetName}」内容太少（至少要有表头 + 1 行数据）`)

  // RD 总需求：第 4 行表头（整包导出）；「BOM维护」单页导出：第 1 行表头
  let headerRowIndex = 0
  let bestScore = -1
  const scanMax = Math.min(25, aoa.length)
  for (let r = 0; r < scanMax; r += 1) {
    const score = scoreHeaderRow(aoa[r])
    if (score > bestScore) {
      bestScore = score
      headerRowIndex = r
    }
  }
  if (bestScore < 5) {
    throw new Error(
      `在工作表「${sheetName}」前 ${scanMax} 行没找到 BOM 表头（需含「BOM料号」「机种」等）。`
        + '整包 RD 文件请确认其中有「BOM清单&需求-DP」页。'
    )
  }

  const headerRow = aoa[headerRowIndex] || []
  const fixedIndex = {}
  headerRow.forEach((cell, c) => {
    const key = resolveHeaderKey(cell)
    if (key && fixedIndex[key] == null) fixedIndex[key] = c
  })
  const matchedKeys = Object.keys(fixedIndex)
  if (!matchedKeys.includes('bomMaterialNo') && !matchedKeys.includes('qtyBom')) {
    throw new Error(`表头未识别到「BOM料号」——当前读到的工作表是「${sheetName}」，可能不是 BOM 清单页`)
  }

  const rows = []
  let skippedRows = 0
  for (let r = headerRowIndex + 1; r < aoa.length; r += 1) {
    const line = aoa[r] || []
    if (rowBlank(line)) {
      skippedRows += 1
      continue
    }
    const row = {}
    for (const [key, c] of Object.entries(fixedIndex)) {
      row[key] = NUMERIC_KEYS.has(key) ? toCellValue(key, line[c]) : norm(line[c])
    }
    delete row.versionNo
    if (!isImportableBomRow(row)) {
      skippedRows += 1
      continue
    }
    rows.push(row)
  }

  if (!rows.length) {
    throw new Error(`工作表「${sheetName}」在表头下没有可导入的 BOM 行`)
  }

  return {
    rows,
    sheetName,
    headerRowIndex,
    matchedHeaders: matchedKeys.length,
    skippedRows
  }
}