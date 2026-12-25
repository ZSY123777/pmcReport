/**
 * 缺料管理在线表 → Univer IWorkbookData（单表构建，供各独立页面复用）
 * 两行表头：第 1 行年份（跨周列合并）/第 1 行固定列名，第 2 行区间，第 3 行起数据。
 */

const BORDER = { s: 1, cl: { rgb: '#9db4c8' } }
const BORDER_DASH = { s: 4, cl: { rgb: '#8a96a3' } }
/**
 * 分组线：粗线。
 * 一条网格线由「上组末行的下边框」和「下组首行的上边框」共同绘制，
 * 后画的会盖住先画的，所以分组线两边都要用同一根粗线，否则会被细线遮掉。
 */
const BORDER_GROUP = { s: 13, cl: { rgb: '#1f3b57' } }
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
  /** 组末行：底部虚线（旧固定行数分组，BOM 页在用） */
  qtyGroupEnd: 'mp-qty-gend',
  textGroupEnd: 'mp-text-gend',
  /** 业务分组线（机种 + 项目号），粗线；后缀 -t/-b/-tb 表示上/下/上下都有线 */
  textGroup: 'mp-text-g',
  qtyGroup: 'mp-qty-g',
  versionGroup: 'mp-version-g',
  /** 月汇总列（只在「全部」视图出现，放在周列前面） */
  hdrMonth: 'mp-hdr-month',
  qtyMonth: 'mp-qty-month',
  qtyMonthGroup: 'mp-qty-mg'
}

function base() {
  return {
    ht: 2,
    vt: 2,
    bd: { t: BORDER, r: BORDER, b: BORDER, l: BORDER }
  }
}

/** 按「上/下是否分组线」生成四边边框 */
function borderOf(topGroup, bottomGroup) {
  return {
    t: topGroup ? BORDER_GROUP : BORDER,
    r: BORDER,
    l: BORDER,
    b: bottomGroup ? BORDER_GROUP : BORDER
  }
}

/** 某类单元格在「上/下是否分组线」组合下的样式 id */
function groupStyleId(kind, topGroup, bottomGroup) {
  if (!topGroup && !bottomGroup) return kind
  return kind + (topGroup ? '-t' : '') + (bottomGroup ? '-b' : '')
}

/** 生成全部样式（含分组线组合） */
export function mpStyles() {
  const out = {
    [MP_STYLE.hdr]: { ...base(), bg: { rgb: '#dbe7f3' }, bl: 1, fs: 11 },
    [MP_STYLE.hdrYear]: { ...base(), bg: { rgb: '#c7dbf0' }, bl: 1, fs: 11, ht: 2 },
    [MP_STYLE.hdrWeek]: { ...base(), bg: { rgb: '#e8f1fa' }, fs: 10 },
    [MP_STYLE.text]: { ...base(), bg: { rgb: '#ffffff' } },
    [MP_STYLE.version]: { ...base(), bg: { rgb: '#eef1f5' }, cl: { rgb: '#5a6b7c' } },
    [MP_STYLE.qty]: { ...base(), bg: { rgb: '#ffffff' }, ...QTY_FMT },
    // 旧固定行数分组：底部虚线
    [MP_STYLE.textGroupEnd]: { ...base(), bg: { rgb: '#ffffff' }, bd: borderOf(false, false) },
    [MP_STYLE.qtyGroupEnd]: { ...base(), bg: { rgb: '#ffffff' }, ...QTY_FMT, bd: borderOf(false, false) },
    // 月汇总块表头：底层是「每月 1 号」的日期，显示成 Dec-26（点开可见 2026/12/1）
    [MP_STYLE.hdrMonth]: { ...base(), bg: { rgb: '#ffe9c2' }, bl: 1, fs: 10, ht: 2, ...MONTH_FMT },
    // 月汇总数值：淡黄底，千分位
    [MP_STYLE.qtyMonth]: { ...base(), bg: { rgb: '#fffaf0' }, ...QTY_FMT },
    // 月汇总 + 组末粗线
    [MP_STYLE.qtyMonthGroup]: { ...base(), bg: { rgb: '#fffaf0' }, ...QTY_FMT, bd: {
      t: BORDER, r: BORDER, l: BORDER, b: BORDER_GROUP
    } }
  }
  out[MP_STYLE.textGroupEnd].bd.b = BORDER_DASH
  out[MP_STYLE.qtyGroupEnd].bd.b = BORDER_DASH

  // 分组线：text / qty / version 三类 × 上/下四种组合
  const variants = [
    [MP_STYLE.textGroup, () => ({ ...base(), bg: { rgb: '#ffffff' } })],
    [MP_STYLE.qtyGroup, () => ({ ...base(), bg: { rgb: '#ffffff' }, ...QTY_FMT })],
    [MP_STYLE.versionGroup, () => ({ ...base(), bg: { rgb: '#eef1f5' }, cl: { rgb: '#5a6b7c' } })]
  ]
  for (const [kind, make] of variants) {
    for (const top of [true, false]) {
      for (const bottom of [true, false]) {
        if (!top && !bottom) continue
        out[groupStyleId(kind, top, bottom)] = { ...make(), bd: borderOf(top, bottom) }
      }
    }
  }
  return out
}

function setCell(cellData, r, c, payload) {
  if (!cellData[r]) cellData[r] = {}
  cellData[r][c] = payload
}

/**
 * 单字符估算宽度（px）。Univer 字号 11 时，中文实际约 14px、半角约 8px；
 * 估宽宁可略大，避免机种/类型贴边被截断。
 */
function charWidth(ch) {
  return ch.charCodeAt(0) > 255 ? 14 : 8
}

/** 文本显示宽度（px），不换行 */
function textWidth(text) {
  let w = 0
  for (const ch of String(text == null ? '' : text)) w += charWidth(ch)
  return w
}

/**
 * 固定列宽：中文按 14px/字、半角 8px/字估算，再留 44px 给单元格内边距
 * （Univer 单元格默认左右 padding + 筛选箭头），保证机种、类型能完整显示。
 * 上限放宽到 720px，最长机种（50+ 字符）也能一屏看全。
 */
const FIXED_COL_MIN = 80
const FIXED_COL_MAX = 720
const FIXED_COL_PADDING = 40

function widthOf(label, rows, key) {
  let widest = textWidth(label)
  if (key) {
    for (const row of rows) {
      const v = row?.[key]
      if (v == null || v === '') continue
      const w = textWidth(v)
      if (w > widest) widest = w
    }
  }
  return Math.min(Math.max(widest + FIXED_COL_PADDING, FIXED_COL_MIN), FIXED_COL_MAX)
}

/**
 * BOM 表列宽：按全表最长单元格撑开，机种/描述等长文本列上限与通用表一致（可显示全）；
 * 数量、类型等短列单独压低上限，避免被异常长串撑得过宽。
 */
const BOM_COL_WIDTH_MAX = {
  modelName: FIXED_COL_MAX,
  description: FIXED_COL_MAX,
  processOrPcba: FIXED_COL_MAX,
  remark: 640,
  supplier: FIXED_COL_MAX,
  partType: FIXED_COL_MAX,
  altGroup: 520,
  bomMaterialNo: 480,
  topPn: 440,
  parentPn: 440,
  projectCode: 320,
  projectGroup: 280,
  maintainUser: 148,
  uploadTime: 172,
  materialPhase: 160,
  qtyBom: 96,
  scrapRate: 96,
  priority: 88,
  materialType: 124,
  ownerName: 112,
  versionRev: 124,
  pcbaEvbVer: 124,
  versionNo: 112
}

const BOM_COL_WIDTH_MIN = {
  qtyBom: 68,
  scrapRate: 68,
  priority: 60,
  versionNo: 80,
  ownerName: 72,
  partType: 72
}

function widthOfBom(label, rows, key) {
  const maxPx = BOM_COL_WIDTH_MAX[key] ?? 400
  const minPx = BOM_COL_WIDTH_MIN[key] ?? 76
  let widest = textWidth(label)
  for (const row of rows || []) {
    const v = row?.[key]
    if (v == null || v === '') continue
    widest = Math.max(widest, textWidth(String(v)))
  }
  return Math.min(Math.max(widest + FIXED_COL_PADDING, minPx), maxPx)
}

function columnPixelWidth(profile, label, widthRows, key) {
  return profile === 'bom' ? widthOfBom(label, widthRows, key) : widthOf(label, widthRows, key)
}

function norm(v) {
  return String(v == null ? '' : v).trim()
}

/**
 * 计算「业务分组」的组边界。
 *
 * 分组键 = 机种 + 项目号（一个机种项目号是一组），不依赖「几行一组」，
 * 所以后续从三行变四行也不会错位。键值相同的连续行算一组。
 *
 * @param {Array} rows 数据行
 * @param {Array} keyOf 参与分组的列 key，默认 ['modelName','projectCode']
 * @returns {{ends: Set<number>, starts: Set<number>}}
 */
export function groupBoundaries(rows, keyOf = ['modelName', 'projectCode']) {
  const ends = new Set()
  const starts = new Set()
  const list = rows || []
  if (!list.length) return { ends, starts }
  const keyAt = (row) => keyOf.map((k) => norm(row?.[k])).join('\u0001')
  starts.add(0)
  for (let i = 0; i < list.length - 1; i += 1) {
    if (keyAt(list[i]) !== keyAt(list[i + 1])) {
      ends.add(i)
      starts.add(i + 1)
    }
  }
  // 最后一行永远算组末（收尾线）
  ends.add(list.length - 1)
  return { ends, starts }
}

/** 兼容旧调用：只要组末下标 */
export function groupEndIndexes(rows, keyOf = ['modelName', 'projectCode']) {
  return groupBoundaries(rows, keyOf).ends
}

/**
 * 把周区间按「年-月」归组，用于生成月汇总列。
 *
 * 规则：一个自然月内通常有 4 个周区间（1~7 / 8~14 / 15~21 / 22~月末），
 * 把该月所有可见周区间求和即可。当月只显示部分周（例如今天是 12/2，
 * 12 月只剩 12/1`12/7 及之后）时，求和只累加可见的那几周。
 *
 * @param {Array} periods [{year,label}]，label 形如 12/1`12/7
 * @returns {Array<{year:number, month:number, label:string, firstDate:number, indexes:number[]}>}
 *          label 是月名短写（Dec-26），firstDate 是该月 1 号的日期序号（Excel/Univer 序列号）
 */
export function monthlyBuckets(periods) {
  const list = periods || []
  const buckets = []
  const byKey = new Map()
  for (let i = 0; i < list.length; i += 1) {
    const label = String(list[i]?.label || '')
    const start = label.split('`')[0] || ''
    const slash = start.indexOf('/')
    const month = slash > 0 ? Number(start.slice(0, slash)) : 0
    const year = Number(list[i]?.year) || 0
    if (!month || !year) continue
    // 跨年周（如 12/29`1/7）按起始日所在月归组
    const key = `${year}-${month}`
    let bucket = byKey.get(key)
    if (!bucket) {
      bucket = {
        year,
        month,
        label: monthLabel(year, month),
        // 点开单元格看到的日期文本（每月 1 号）
        text: `${year}/${month}/1`,
        firstDate: excelSerialOf(year, month, 1),
        indexes: []
      }
      byKey.set(key, bucket)
      buckets.push(bucket)
    }
    bucket.indexes.push(i)
  }
  return buckets
}

const MONTH_SHORT = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/** 2026-12 → Dec-26 */
function monthLabel(year, month) {
  const name = MONTH_SHORT[month - 1] || String(month)
  return `${name}-${String(year % 100).padStart(2, '0')}`
}

/** Excel/Univer 日期序列号：1900 系统（1900-01-01 = 1） */
export function excelSerialOf(year, month, day) {
  const ms = Date.UTC(year, month - 1, day)
  const base = Date.UTC(1899, 11, 30)
  return Math.round((ms - base) / 86400000)
}

/**
 * 月汇总列的单元格格式。
 *
 * <p>要求显示 {@code Dec-26}，点进去是 {@code 2026/12/1}。
 * 中文 locale 下 Univer 会把 {@code mmm} 本地化成「十二月」，
 * 所以用 Excel 的 locale 前缀 {@code [$-409]}（en-US）强制英文月份缩写。</p>
 */
const MONTH_FMT = { n: { pattern: '[$-409]mmm-yy' } }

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
 * @param {Array}  [opts.groupBy] 业务分组列 key（如 ['modelName','projectCode']），组间画粗线
 * @param {Array}  [opts.autofitRows] 只用于算列宽的行（默认用 rows）。传全量数据可让筛选后列宽不跳动
 * @param {number} [opts.groupSize] 兼容旧参数：固定 N 行一组虚线（groupBy 优先）
 * @param {boolean} [opts.monthSummary] 是否在周列前插入「月汇总」块（全部视图用）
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
    groupBy = null,
    autofitRows = null,
    monthSummary = false,
    groupSize: rawGroupSize = 0,
    /** 第二张表（BOM维护）：无周列，单行表头 */
    secondSheet = null,
    /** 'bom'：BOM 维护列宽策略（带上限与抽样） */
    columnWidthProfile = null
  } = opts || {}

  // 列宽参考的行：优先用全量数据，避免筛选后列宽忽宽忽窄
  const widthRows = Array.isArray(autofitRows) && autofitRows.length ? autofitRows : rows

  const useKeyGroups = Array.isArray(groupBy) && groupBy.length > 0
  const groupSize = rawGroupSize > 0 ? rawGroupSize : 0
  const useFixedGroups = !useKeyGroups && groupSize > 1
  const bounds = useKeyGroups ? groupBoundaries(rows, groupBy) : null

  const hasPeriods = periods.length > 0
  const headerRows = hasPeriods ? 2 : 1
  const dataFirstRow0 = headerRows

  // 月汇总块（可选）：紧跟在固定列之后、周列之前
  const months = hasPeriods && monthSummary ? monthlyBuckets(periods) : []
  const monthCount = months.length
  const monthStartCol0 = columns.length
  const weekStartCol0 = columns.length + monthCount

  const cellData = {}
  const columnData = {}
  const rowData = hasPeriods ? { 0: { h: 22 }, 1: { h: 32 } } : { 0: { h: 30 } }
  const mergeData = []

  columns.forEach((col, c) => {
    setCell(cellData, 0, c, { v: col.label, s: MP_STYLE.hdr, t: 1 })
    columnData[c] = { w: columnPixelWidth(columnWidthProfile, col.label, widthRows, col.key) }
    if (hasPeriods) {
      setCell(cellData, 1, c, { v: '', s: MP_STYLE.hdr })
      mergeData.push({ startRow: 0, endRow: 1, startColumn: c, endColumn: c })
    }
  })

  if (hasPeriods) {
    // 月汇总块：显示 Dec-26，单元格真实值是「每月 1 号」的日期（点开可见 2026/12/1）
    months.forEach((m, i) => {
      const c = monthStartCol0 + i
      // 真实日期值 + mmm-yy 格式：点进单元格是 2026/12/1，显示成 Dec-26
      setCell(cellData, 0, c, {
        v: m.firstDate,
        t: 2,
        s: MP_STYLE.hdrMonth,
        // 自定义字段：读取/导出时可还原「这是哪个月的汇总」
        custom: { monthLabel: m.label, monthText: m.text }
      })
      setCell(cellData, 1, c, { v: '', s: MP_STYLE.hdrMonth })
      mergeData.push({ startRow: 0, endRow: 1, startColumn: c, endColumn: c })
      columnData[c] = { w: 92 }
    })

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
      // 周区间文案（如 12/1`12/7）按内容自适应，避免显示成 ###
      columnData[c] = { w: Math.min(Math.max(textWidth(p.label) + FIXED_COL_PADDING, 100), 170) }
    })
  }

  rows.forEach((row, ri) => {
    const r = dataFirstRow0 + ri
    // 组末行下边框、下一组首行上边框都画粗线（同一条网格线两边一起画才不会被盖）
    const topGroup = bounds ? bounds.starts.has(ri) && ri > 0 : false
    const bottomGroup = bounds ? bounds.ends.has(ri) : false
    const isFixedGroupEnd = useFixedGroups && (ri + 1) % groupSize === 0

    let textStyle = groupStyleId(MP_STYLE.textGroup, topGroup, bottomGroup)
    let qtyStyle = groupStyleId(MP_STYLE.qtyGroup, topGroup, bottomGroup)
    let versionStyle = groupStyleId(MP_STYLE.versionGroup, topGroup, bottomGroup)
    if (!topGroup && !bottomGroup) {
      textStyle = MP_STYLE.text
      qtyStyle = MP_STYLE.qty
      versionStyle = MP_STYLE.version
      if (isFixedGroupEnd) {
        textStyle = MP_STYLE.textGroupEnd
        qtyStyle = MP_STYLE.qtyGroupEnd
      }
    }

    columns.forEach((col, c) => {
      const v = row?.[col.key]
      const cellStyle = col.key === 'versionNo' ? versionStyle : textStyle
      setCell(cellData, r, c, { v: v == null ? '' : String(v), s: cellStyle, t: 1 })
    })
    // 月汇总：把该月各周求和（只统计能转成数字的周值）
    if (monthCount) {
      const monthStyle = bottomGroup ? MP_STYLE.qtyMonthGroup : MP_STYLE.qtyMonth
      months.forEach((m, mi) => {
        const c = monthStartCol0 + mi
        let sum = 0
        let has = false
        for (const idx of m.indexes) {
          const n = Number(row?.qty?.[idx])
          if (Number.isFinite(n)) {
            sum += n
            has = true
          }
        }
        setCell(cellData, r, c, has
          ? { v: sum, t: 2, s: monthStyle }
          : { v: '', s: monthStyle })
      })
    }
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
    // 冻结只到「固定列之后」：月汇总列属于横向滚动内容，不冻结。
    // 若把 13 个月份列也冻进去（固定列 8 + 月份 13 = 21 列），冻结区宽度超过可视区，
    // 横向可滚动范围变 0，Univer 会直接隐藏左右滚动条。
    freeze: hasPeriods
      ? { xSplit: columns.length, ySplit: 2, startRow: 2, startColumn: columns.length }
      : { xSplit: 1, ySplit: 1, startRow: 1, startColumn: 1 }
  }
  // 表头筛选：覆盖固定列 + 月汇总列 + 周列（末列下标 = 起点 + 数量 - 1）
  // 以前用 weekStartCol0 + periods.length 直接当末列，少减 1 且漏掉月汇总块，
  // 越界的 autoFilter ref 会让 Univer 整张表渲染不出来（页面只剩白板）。
  const filterLastCol = weekStartCol0 + periods.length - 1;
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

  const sheets = { [sheetId]: sheet }
  const sheetOrder = [sheetId]

  // 第二张表：BOM维护（单行表头，无周列），按机种分组画粗线
  if (secondSheet && secondSheet.columns && secondSheet.columns.length) {
    const b = buildPlainSheet({
      ...secondSheet,
      columnWidthProfile: secondSheet.columnWidthProfile || columnWidthProfile
    })
    sheets[b.sheet.id] = b.sheet
    sheetOrder.push(b.sheet.id)
  }

  return {
    workbook: {
      id: workbookId,
      name: workbookName,
      appVersion: '3.0.0-alpha',
      styles: mpStyles(),
      sheets,
      sheetOrder,
      calculationSettings: { iterativeCalculation: false }
    },
    meta: { sheetId, columns, periods, dataFirstRow0, headerRows, monthCount, monthStartCol0, weekStartCol0 }
  }
}

/**
 * 单行表头的普通表（BOM维护）。
 * @param {{sheetId:string, sheetName:string, columns:Array, rows:Array, groupBy?:Array, autofitRows?:Array}} o
 */
export function buildPlainSheet(o) {
  const {
    sheetId = 'mp-plain',
    sheetName = 'Sheet',
    columns = [],
    rows = [],
    groupBy = null,
    autofitRows = null,
    columnWidthProfile = null
  } = o || {}
  const widthRows = Array.isArray(autofitRows) && autofitRows.length ? autofitRows : rows
  const useKeyGroups = Array.isArray(groupBy) && groupBy.length > 0
  const bounds = useKeyGroups ? groupBoundaries(rows, groupBy) : null
  const dataFirstRow0 = 1

  const cellData = {}
  const columnData = {}
  const rowData = { 0: { h: 30 } }

  columns.forEach((col, c) => {
    setCell(cellData, 0, c, { v: col.label, s: MP_STYLE.hdr, t: 1 })
    columnData[c] = { w: columnPixelWidth(columnWidthProfile, col.label, widthRows, col.key) }
  })

  rows.forEach((row, ri) => {
    const r = dataFirstRow0 + ri
    const topGroup = bounds ? bounds.starts.has(ri) && ri > 0 : false
    const bottomGroup = bounds ? bounds.ends.has(ri) : false
    let textStyle = groupStyleId(MP_STYLE.textGroup, topGroup, bottomGroup)
    let versionStyle = groupStyleId(MP_STYLE.versionGroup, topGroup, bottomGroup)
    if (!topGroup && !bottomGroup) {
      textStyle = MP_STYLE.text
      versionStyle = MP_STYLE.version
    }
    columns.forEach((col, c) => {
      const v = row?.[col.key]
      const s = col.key === 'versionNo' ? versionStyle : textStyle
      setCell(cellData, r, c, { v: v == null ? '' : String(v), s, t: 1 })
    })
  })

  const lastCol = Math.max(columns.length - 1, 0)
  const sheet = {
    id: sheetId,
    name: sheetName,
    cellData,
    columnData,
    rowData,
    rowCount: Math.max(rows.length + 60, 200),
    columnCount: Math.max(columns.length + 2, 12),
    freeze: { xSplit: 1, ySplit: 1, startRow: 1, startColumn: 1 },
    autoFilter: {
      ref: {
        startRow: 0,
        endRow: Math.max(rows.length, 1),
        startColumn: 0,
        endColumn: lastCol
      }
    }
  }
  return { sheet, meta: { sheetId, columns, dataFirstRow0, headerRows: 1 } }
}
