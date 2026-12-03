/**
 * 光学投产汇总 · Excel 导出 / 导入
 *
 * 导出格式与页面表格一致：
 *   第 1 行：年份（跨周区间列合并）
 *   第 2 行：固定列名 + 周区间文案（如 12/1`12/7）
 *   第 3 行起：数据
 *
 * 导入按「年份 + 区间文案」对齐列，不依赖列顺序，
 * 所以导出文件被调整列序、或中间少了已过期的周列，都能正确读回。
 */
import * as XLSX from 'xlsx'
import ExcelJS from 'exceljs'

/** 固定列（与后端 DEMAND_COLUMNS 一致，版本号不算固定列） */
export const DEMAND_FIXED_COLS = [
  { key: 'modelName', label: '机种' },
  { key: 'projectCode', label: '项目号' },
  { key: 'pm', label: 'PM' },
  { key: 'mc', label: 'MC' },
  { key: 'factory', label: '工厂' },
  { key: 'pic', label: 'PIC' },
  { key: 'materialType', label: '类型' }
]

/** 表头文案 → 行对象 key（兼容手改过表头的文件） */
const LABEL_TO_KEY = {
  机种: 'modelName',
  机种名称: 'modelName',
  项目号: 'projectCode',
  项目代码: 'projectCode',
  PM: 'pm',
  MC: 'mc',
  工厂: 'factory',
  PIC: 'pic',
  类型: 'materialType',
  版本号: 'versionNo',
  version: 'versionNo'
}

/** 区间文案里的日期是 12/1`12/7 这种，用来识别周区间列 */
const PERIOD_LABEL_RE = /^\s*\d{1,2}\s*\/\s*\d{1,2}\s*[`'’~-]\s*\d{1,2}\s*\/\s*\d{1,2}\s*$/

function norm(v) {
  return String(v == null ? '' : v).trim()
}

/**
 * 单元格转数值：Excel 里手敲的数字可能是文本（"555"、"1,234"、"-"、全角空格等），
 * 统一转成 number；转不了就原样返回字符串（后端 decimalOrNull 也会兜底）。
 */
function toQty(v) {
  if (v == null || v === '') return ''
  if (typeof v === 'number') return Number.isFinite(v) ? v : ''
  const s = String(v).replace(/,/g, '').replace(/[（(]\s*/g, '-').replace(/\s*[)）]/g, '').trim()
  if (s === '' || s === '-') return ''
  const n = Number(s)
  return Number.isFinite(n) ? n : s
}

function periodKey(year, label) {
  return `${Number(year) || 0}|${norm(label)}`
}

function todayStamp() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}${p(d.getMonth() + 1)}${p(d.getDate())}`
}

/**
 * 导出光学投产汇总为 xlsx 并触发下载（带完整样式：边框 / 表头底色 / 冻结窗格 / 分组线）。
 *
 * @param {object} opts
 * @param {Array}  opts.periods  [{year,label}]
 * @param {Array}  opts.rows     行对象（带 qty 数组，下标与 periods 对齐）
 * @param {boolean} [opts.includeVersion] 是否带版本号列（「全部」视图带，放在最前 A 列）
 * @param {string} [opts.versionNo]       版本号（仅在 includeVersion 时写入）
 * @param {Array}  [opts.groupBy] 业务分组列 key（如 ['mc','modelName','projectCode']），组末画粗线
 * @param {string} [opts.fileName]
 */
export async function exportDemandExcel(opts = {}) {
  const periods = opts.periods || []
  const rows = opts.rows || []
  const includeVersion = opts.includeVersion === true
  const versionNo = norm(opts.versionNo)
  const withMonths = opts.monthSummary === true

  // 版本号在全部视图放最前面（A 列），与页面表格一致
  const fixed = includeVersion
    ? [{ key: 'versionNo', label: '版本号' }, ...DEMAND_FIXED_COLS]
    : [...DEMAND_FIXED_COLS]
  const totalFixed = fixed.length
  // 月汇总块（全部视图）：紧跟在固定列之后、周列之前
  const months = withMonths ? monthlySummaries(periods) : []
  const monthCol0 = totalFixed + 1 // 1-based 首个月汇总列
  const weekCol0 = totalFixed + months.length + 1 // 1-based 首个个周列
  const totalCols = totalFixed + months.length + periods.length
  const dataFirstRow = 3 // Excel 行号：1=年份、2=周区间、3 起数据
  const dataLastRow = dataFirstRow + rows.length - 1

  const wb = new ExcelJS.Workbook()
  wb.creator = '物料组管理系统'
  wb.created = new Date()
  const ws = wb.addWorksheet('光学投产汇总', {
    views: [
      {
        state: 'frozen',
        // 冻结前两行 + 全部固定列，横向看周列时始终能看到机种/项目号
        xSplit: totalFixed,
        ySplit: 2,
        topLeftCell: wsTopLeftCell(totalFixed, 2),
        activeCell: 'A3'
      }
    ]
  })

  // ---------- 1. 年份行（跨周区间列合并） ----------
  const yearRow = ws.getRow(1)
  // 月汇总块：每年各月的单元格与年份同色，但不参与年份合并（月份自己一列）
  months.forEach((m, i) => {
    const c = monthCol0 + i
    ws.mergeCells(1, c, 2, c) // 纵向合并两行，像固定列一样
    yearRow.getCell(c).value = m.date
  })
  yearRow.height = 22
  for (let i = 0; i < periods.length;) {
    const year = Number(periods[i].year) || ''
    let j = i
    while (j + 1 < periods.length && Number(periods[j + 1].year) === Number(periods[i].year)
      && Number(periods[j + 1].year) !== 0) j += 1
    const from = weekCol0 + i // 1-based
    const to = weekCol0 + j
    if (to > from) {
      // 注意：必须先合并再赋值，mergeCells 会把已有值清空
      ws.mergeCells(1, from, 1, to)
    }
    yearRow.getCell(from).value = year
    i = j + 1
  }

  // ---------- 2. 表头行（固定列名 + 月汇总 + 周区间） ----------
  const headerRow = ws.getRow(2)
  fixed.forEach((c, i) => {
    headerRow.getCell(i + 1).value = c.label
  })
  // 月汇总表头：底层是每月 1 号日期，显示成 Dec-26（与页面表格一致）
  months.forEach((m, i) => {
    const cell = headerRow.getCell(monthCol0 + i)
    cell.value = m.date
    cell.numFmt = 'mmm-yy'
  })
  periods.forEach((p, i) => {
    headerRow.getCell(weekCol0 + i).value = norm(p.label)
  })
  headerRow.height = 30

  // 固定列的表头纵向合并两行（同样要「先合并、再赋值」）
  for (let c = 1; c <= totalFixed; c += 1) {
    const label = fixed[c - 1].label
    ws.mergeCells(1, c, 2, c)
    ws.getRow(1).getCell(c).value = label
  }

  // ---------- 3. 数据行 ----------
  rows.forEach((row, ri) => {
    const line = ws.getRow(dataFirstRow + ri)
    fixed.forEach((c, i) => {
      const cell = line.getCell(i + 1)
      if (c.key === 'versionNo') {
        cell.value = norm(row?.versionNo) || versionNo
      } else {
        const v = row?.[c.key]
        cell.value = v == null ? '' : norm(v)
      }
    })
    // 月汇总：该月各周求和
    months.forEach((m, mi) => {
      const cell = line.getCell(monthCol0 + mi)
      let sum = 0
      let has = false
      for (const idx of m.indexes) {
        const n = Number(row?.qty?.[idx])
        if (Number.isFinite(n)) {
          sum += n
          has = true
        }
      }
      cell.value = has ? sum : null
    })
    periods.forEach((p, i) => {
      const cell = line.getCell(weekCol0 + i)
      const raw = row?.qty?.[i]
      if (raw == null || raw === '') {
        cell.value = null
        return
      }
      const n = Number(raw)
      cell.value = Number.isFinite(n) ? n : norm(raw)
    })
  })

  // ---------- 4. 分组线（机种 + 项目号，组末加粗线） ----------
  const groupBy = Array.isArray(opts.groupBy) && opts.groupBy.length ? opts.groupBy : null
  const groupEnds = new Set()
  if (groupBy && rows.length) {
    const keyAt = (row) => groupBy.map((k) => norm(row?.[k])).join('\u0001')
    for (let i = 0; i < rows.length - 1; i += 1) {
      if (keyAt(rows[i]) !== keyAt(rows[i + 1])) groupEnds.add(i + dataFirstRow)
    }
    groupEnds.add(dataLastRow)
  }

  // ---------- 5. 统一样式 ----------
  const borderThin = { style: 'thin', color: { argb: 'FF9DB4C8' } }
  const borderThick = { style: 'thick', color: { argb: 'FF1F3B57' } }
  const borderAll = { top: borderThin, left: borderThin, bottom: borderThin, right: borderThin }

  // 表头样式
  for (let r = 1; r <= 2; r += 1) {
    const row = ws.getRow(r)
    for (let c = 1; c <= totalCols; c += 1) {
      const cell = row.getCell(c)
      cell.font = { bold: r === 1 || c <= totalFixed, size: r === 2 ? 10 : 11, color: { argb: 'FF233746' } }
      cell.alignment = { horizontal: 'center', vertical: 'middle', wrapText: false }
      cell.fill = {
        type: 'pattern',
        pattern: 'solid',
        fgColor: { argb: r === 1 ? 'FFC7DBF0' : 'FFDBE7F3' }
      }
      if (c > totalFixed && months.length && c < weekCol0) {
        // 月汇总表头：琥珀底，与周列区分
        cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: r === 1 ? 'FFFFE0B2' : 'FFFFE9C2' } }
      } else if (c >= weekCol0) {
        // 周区间表头底色稍浅，与年份区分
        cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: r === 1 ? 'FFC7DBF0' : 'FFE8F1FA' } }
      }
      cell.border = borderAll
    }
  }

  // 数据样式 + 分组线
  for (let r = dataFirstRow; r <= dataLastRow; r += 1) {
    const row = ws.getRow(r)
    const isGroupEnd = groupEnds.has(r)
    for (let c = 1; c <= totalCols; c += 1) {
      const cell = row.getCell(c)
      cell.border = {
        ...borderAll,
        ...(isGroupEnd ? { bottom: borderThick } : null)
      }
      if (c >= weekCol0) {
        // 周列：右对齐 + 千分位；0 显示为 "-"
        cell.alignment = { horizontal: 'right', vertical: 'middle' }
        cell.numFmt = '#,##0;[Red]-#,##0;"-"'
        cell.font = { size: 10 }
      } else if (months.length && c >= monthCol0) {
        // 月汇总：同为数值，底色区分
        cell.alignment = { horizontal: 'right', vertical: 'middle' }
        cell.numFmt = '#,##0;[Red]-#,##0;"-"'
        cell.font = { size: 10, bold: true }
        cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FFFFFAF0' } }
      } else {
        cell.alignment = { horizontal: 'left', vertical: 'middle' }
        cell.font = { size: 10 }
        if (c === 1 && includeVersion) {
          // 版本号列灰底（只读感）
          cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FFEEF1F5' } }
          cell.font = { size: 10, color: { argb: 'FF5A6B7C' } }
        }
      }
    }
    row.height = 18
  }

  // ---------- 6. 列宽 ----------
  // 注意：ExcelJS 对 width < 10 会回落成默认宽度，所以下限取 10
  const MIN_W = 10
  fixed.forEach((c, i) => {
    let widest = textWidthCjk(c.label)
    for (const row of rows) {
      const raw = c.key === 'versionNo'
        ? (row?.versionNo || versionNo)
        : row?.[c.key]
      const w = textWidthCjk(norm(raw))
      if (w > widest) widest = w
    }
    ws.getColumn(i + 1).width = Math.min(Math.max(widest + 2.5, MIN_W), 58)
  })
  months.forEach((m, i) => {
    ws.getColumn(monthCol0 + i).width = 12
  })
  for (let i = 0; i < periods.length; i += 1) {
    ws.getColumn(weekCol0 + i).width = Math.min(
      Math.max(textWidthCjk(periods[i].label) + 4, 12),
      20
    )
  }

  // ---------- 7. 打印 & 筛选 ----------
  ws.autoFilter = {
    from: { row: 2, column: 1 },
    to: { row: 2, column: totalCols }
  }
  ws.pageSetup = {
    orientation: 'landscape',
    fitToPage: true,
    fitToWidth: 1,
    fitToHeight: 0,
    paperSize: 9 // A4
  }
  ws.headerFooter = {
    oddFooter: '&L光学投产汇总&R第 &P / &N 页'
  }

  const buffer = await wb.xlsx.writeBuffer()
  const fileName = opts.fileName
    || `光学投产汇总_${includeVersion ? '全部' : '个人'}_${todayStamp()}.xlsx`
  downloadBlob(
    new Blob([buffer], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
    }),
    fileName
  )
  return { fileName, rows: rows.length, columns: periods.length }
}

/** 冻结窗格左上角单元格（0-based 偏移 → A1 风格） */
function wsTopLeftCell(xSplit, ySplit) {
  const colName = (n) => {
    let s = ''
    let x = n + 1
    while (x > 0) {
      const m = (x - 1) % 26
      s = String.fromCharCode(65 + m) + s
      x = Math.floor((x - 1) / 26)
    }
    return s
  }
  return `${colName(xSplit)}${ySplit + 1}`
}

/** 中文按 2 个字宽估算，用于列宽 */
function textWidthCjk(text) {
  let w = 0
  for (const ch of String(text == null ? '' : text)) {
    w += ch.charCodeAt(0) > 255 ? 2 : 1
  }
  return w
}

/** 触发浏览器下载 */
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

const MONTH_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/**
 * 周区间 → 月汇总桶（与 mpBuildWorkbook.monthlyBuckets 同算法）。
 * @returns {Array<{year:number, month:number, label:string, date:Date, indexes:number[]}>}
 */
function monthlySummaries(periods) {
  const buckets = []
  const byKey = new Map()
  ;(periods || []).forEach((p, i) => {
    const start = String(p?.label || '').split('`')[0]
    const slash = start.indexOf('/')
    const month = slash > 0 ? Number(start.slice(0, slash)) : 0
    const year = Number(p?.year) || 0
    if (!month || !year) return
    const key = `${year}-${month}`
    let b = byKey.get(key)
    if (!b) {
      b = {
        year,
        month,
        label: `${MONTH_SHORT[month - 1] || month}-${String(year % 100).padStart(2, '0')}`,
        date: new Date(year, month - 1, 1),
        indexes: []
      }
      byKey.set(key, b)
      buckets.push(b)
    }
    b.indexes.push(i)
  })
  return buckets
}

/**
 * 解析导入文件。
 *
 * @param {ArrayBuffer} buffer
 * @param {Array} periods 当前页面的周区间（用于把文件里的列对齐到当前列）
 * @returns {{rows: Array, fixedLabels: Array, matchedColumns: number, ignoredColumns: number, skippedRows: number}}
 */
export function parseDemandExcel(buffer, periods = []) {
  // cellDates: false 避免东八区把日期偏移一天（本表日期列只有表头文案，不走 Date）
  const wb = XLSX.read(buffer, { type: 'array', cellDates: false })
  const sheetName = wb.SheetNames?.[0]
  if (!sheetName) throw new Error('Excel 里没有工作表')
  const ws = wb.Sheets[sheetName]
  const aoa = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '', raw: true, blankrows: false })
  if (aoa.length < 3) throw new Error('Excel 内容太少：至少要有 2 行表头 + 1 行数据')

  const yearRow = aoa[0] || []
  const headerRow = aoa[1] || []

  // 识别固定列
  const fixedIndex = {}
  const periodCols = [] // { colIndex, key, label }
  for (let c = 0; c < headerRow.length; c += 1) {
    const label = norm(headerRow[c])
    if (!label) continue
    if (PERIOD_LABEL_RE.test(label)) {
      periodCols.push({ colIndex: c, label, year: Number(yearRow[c]) || 0 })
      continue
    }
    const key = LABEL_TO_KEY[label] || LABEL_TO_KEY[label.toUpperCase()] || null
    if (key) fixedIndex[key] = c
  }
  if (!periodCols.length) {
    throw new Error('没找到周区间列，请用「导出」得到的文件修改后再导入')
  }

  // 文件里的周列 → 当前页面列下标（按年份 + 区间文案对齐）
  const currentIndex = new Map()
  periods.forEach((p, idx) => {
    currentIndex.set(periodKey(p.year, p.label), idx)
  })
  const aligned = []
  let ignoredColumns = 0
  for (const col of periodCols) {
    let idx = currentIndex.get(periodKey(col.year, col.label))
    if (idx == null) {
      // 年份可能被用户改过或导出时是空 —— 退化成只按区间文案匹配
      for (let k = 0; k < periods.length; k += 1) {
        if (norm(periods[k].label) === col.label) {
          idx = k
          break
        }
      }
    }
    if (idx == null) {
      ignoredColumns += 1
      continue
    }
    aligned.push({ colIndex: col.colIndex, periodIndex: idx })
  }
  if (!aligned.length) {
    throw new Error('文件里的周区间与当前表格完全对不上，请重新导出后再改')
  }

  const rows = []
  let skippedRows = 0
  /** 每行在 Excel 里的真实行号（1-based），用于报错定位 */
  const sourceLines = []
  for (let r = 2; r < aoa.length; r += 1) {
    const line = aoa[r] || []
    const row = {}
    for (const [key, c] of Object.entries(fixedIndex)) {
      row[key] = norm(line[c])
    }
    const qty = new Array(periods.length).fill('')
    let hasValue = false
    for (const { colIndex, periodIndex } of aligned) {
      const v = toQty(line[colIndex])
      if (v !== '') {
        qty[periodIndex] = v
        hasValue = true
      }
    }
    const hasKey = ['modelName', 'projectCode', 'materialType'].some((k) => norm(row[k]) !== '')
    if (!hasKey && !hasValue) {
      if (line.some((x) => norm(x) !== '')) skippedRows += 1
      continue
    }
    row.qty = qty
    rows.push(row)
    sourceLines.push(r + 1) // aoa 下标 0 = Excel 第 1 行
  }

  return {
    rows,
    sourceLines,
    matchedColumns: aligned.length,
    ignoredColumns,
    skippedRows,
    hasMcColumn: fixedIndex.mc != null
  }
}

/**
 * 导入前的 MC 归属校验。
 *
 * <p>MC 人员只能导入自己的行；文件里出现别的 MC 一律拦下并逐行报出，
 * 避免「个人页面导入别人的数据」把别人的记录覆盖掉。</p>
 *
 * @param {object} parsed       parseDemandExcel 的返回值
 * @param {object} ctx
 * @param {string} ctx.selfMc   当前登录人
 * @param {boolean} ctx.canEditAll 是否全量账号（可代提交任意 MC）
 * @returns {{ok: boolean, message: string, foreign: Array, blankMc: number}}
 */
export function validateImportOwnership(parsed, ctx = {}) {
  const rows = parsed?.rows || []
  const lines = parsed?.sourceLines || []
  const selfMc = norm(ctx.selfMc).toLowerCase()
  const canEditAll = ctx.canEditAll === true
  if (canEditAll) {
    return { ok: true, message: '', foreign: [], blankMc: 0 }
  }

  const foreign = []
  let blankMc = 0
  rows.forEach((row, i) => {
    const mc = norm(row?.mc)
    if (!mc) {
      blankMc += 1
      return
    }
    if (mc.toLowerCase() !== selfMc) {
      foreign.push({
        line: lines[i] || i + 3,
        mc,
        modelName: norm(row?.modelName),
        projectCode: norm(row?.projectCode),
        materialType: norm(row?.materialType)
      })
    }
  })

  if (!foreign.length) {
    return { ok: true, message: '', foreign: [], blankMc }
  }

  // 按 MC 归类，给出「哪几行是谁的」这种可执行提示
  const byMc = new Map()
  for (const f of foreign) {
    if (!byMc.has(f.mc)) byMc.set(f.mc, [])
    byMc.get(f.mc).push(f.line)
  }
  const detail = [...byMc.entries()]
    .map(([mc, ls]) => `「${mc}」第 ${ls.slice(0, 8).join('、')}${ls.length > 8 ? ` 等 ${ls.length} 行` : ' 行'}`)
    .join('；')
  const preview = foreign.slice(0, 3)
    .map((f) => `第 ${f.line} 行：${f.mc} / ${f.modelName || '(无机种)'} / ${f.projectCode || '(无项目号)'} / ${f.materialType || '(无类型)'}`)
    .join('\n')

  return {
    ok: false,
    message:
      `有 ${foreign.length} 行的 MC 不是你本人（${ctx.selfMc || '—'}），不能导入：${detail}。\n`
      + `请只保留 MC = ${ctx.selfMc || '本人'} 的行，或让对应 MC 自己导入。`
      + (preview ? `\n\n${preview}${foreign.length > 3 ? '\n…' : ''}` : ''),
    foreign,
    blankMc
  }
}
