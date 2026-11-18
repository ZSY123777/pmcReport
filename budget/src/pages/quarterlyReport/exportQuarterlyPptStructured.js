/**
 * 可编辑 PPT：布局对齐 Home.vue；原生图表 + 表格（非截图）。
 */
import PptxGenJS from 'pptxgenjs'
import * as L from './quarterlySlideLayout.js'
import {
  addFeeDistCharts,
  addFeeGaugeCharts,
  addOpoPieChart,
  addOpoTopBarChart,
  addValueLineChart,
  addWipBarChart
} from './quarterlyPptCharts.js'
import {
  FONT,
  PAGE_BLUE,
  addFeeDistPanel,
  addOpoDistFrame,
  addRoundedPanel,
  addSlideHeaderRule,
  addSlideTitle,
  addSlideUnit,
  lockSlideBackground
} from './quarterlyPptSlideChrome.js'
import { repairPptxBlob } from './quarterlyPptRepairShapeIds.js'
import { sortStockKpis } from './applyReportPack.js'
import { normalizeValueLine } from './valueLineOrder.js'
import { loadPageBgDataUrl } from './quarterlyPageBg.js'
import { buildOpoDistGroups } from './opoDistGroups.js'

export { loadPageBgDataUrl }

export const SLIDE_W = L.W
export const SLIDE_H = L.H

const C_TEXT = '2D4F6E'
const C_MUTED = '646464'
const C_KPI = 'C47A2C'
const C_NOTE = 'C0392B'
const C_STD_BG = '92D050'
const C_TABLE_HEAD = PAGE_BLUE

/** 表体框线：略深于页面浅灰，导出更易辨认 */
const CELL_BORDER = [
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 }
]

/** 表体：WIP 列右侧 — 金额组 / 数量组 分隔 */
const CELL_BORDER_AMT_END = [
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'A8B4C0', pt: 1.25 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 }
]

const HEAD_BORDER = [
  { type: 'solid', color: 'B0BEC9', pt: 0.75 },
  { type: 'solid', color: 'B0BEC9', pt: 0.75 },
  { type: 'solid', color: 'B0BEC9', pt: 0.75 },
  { type: 'solid', color: 'B0BEC9', pt: 0.75 }
]

const HEAD_BORDER_AMT_END = [
  { type: 'solid', color: 'B0BEC9', pt: 0.75 },
  { type: 'solid', color: 'FFFFFF', pt: 1.25 },
  { type: 'solid', color: 'B0BEC9', pt: 0.75 },
  { type: 'solid', color: 'B0BEC9', pt: 0.75 }
]

/** OPO 主要分布表：对齐页面 #c8d5e0 */
const OPO_DIST_BORDER = [
  { type: 'solid', color: 'C8D5E0', pt: 0.5 },
  { type: 'solid', color: 'C8D5E0', pt: 0.5 },
  { type: 'solid', color: 'C8D5E0', pt: 0.5 },
  { type: 'solid', color: 'C8D5E0', pt: 0.5 }
]

function opoDistTh(text) {
  return tc(text, {
    bold: true,
    fill: C_TABLE_HEAD,
    color: 'FFFFFF',
    fontSize: 10,
    align: 'center',
    border: OPO_DIST_BORDER
  })
}

function opoDistTd(text, opt = {}) {
  return tc(text, {
    align: 'center',
    fontSize: 10,
    color: C_TEXT,
    border: OPO_DIST_BORDER,
    ...opt
  })
}

function hexColor(c) {
  const h = String(c || '').replace('#', '').trim()
  return h || '216BA5'
}

function thValue(text, align = 'center', border = HEAD_BORDER) {
  return tc(text, {
    bold: true,
    fill: C_TABLE_HEAD,
    color: 'FFFFFF',
    fontSize: 9,
    align,
    border
  })
}

function tdValue(text, opt = {}, amtGroupEnd = false) {
  return tc(text, {
    align: 'center',
    color: C_TEXT,
    border: amtGroupEnd ? CELL_BORDER_AMT_END : CELL_BORDER,
    ...opt
  })
}

export function createPptxGen() {
  const Cls = PptxGenJS?.default || PptxGenJS
  if (typeof Cls !== 'function') throw new Error('PPT 组件未加载')
  return new Cls()
}

function tc(text, opt = {}) {
  return {
    text: text == null || text === '' ? ' ' : String(text),
    options: {
      fontFace: FONT,
      color: C_TEXT,
      fontSize: 10,
      valign: 'middle',
      border: CELL_BORDER,
      ...opt
    }
  }
}

function thPpt(text, align = 'center') {
  return tc(text, {
    bold: true,
    fill: C_TABLE_HEAD,
    color: 'FFFFFF',
    fontSize: 10,
    align
  })
}

function initSlide(slide, pptx, bg, title, unit) {
  lockSlideBackground(slide, bg)
  addSlideTitle(slide, pptx, title)
  addSlideUnit(slide, unit)
  addSlideHeaderRule(slide)
}

function addTable(slide, rows, x, y, w, colW, opts = {}) {
  if (!rows.length) return
  const rowH = opts.rowH || 0.22
  const h = opts.fillH ? opts.maxH || rowH * rows.length : Math.min(opts.maxH || 4.5, rowH * rows.length)
  slide.addTable(rows, {
    x,
    y,
    w,
    h,
    colW,
    fontSize: opts.fontSize || 9,
    fontFace: FONT,
    color: C_TEXT,
    border: CELL_BORDER,
    margin: opts.margin ?? 2,
    ...opts.tableOpts
  })
}

const STOCK_BORDER = [
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 },
  { type: 'solid', color: 'C5CED8', pt: 0.75 }
]

const SUM_FILL = PAGE_BLUE
const SUM_BORDER = [
  { type: 'solid', color: PAGE_BLUE, pt: 0.5 },
  { type: 'solid', color: PAGE_BLUE, pt: 0.5 },
  { type: 'solid', color: PAGE_BLUE, pt: 0.5 },
  { type: 'solid', color: PAGE_BLUE, pt: 0.5 }
]

function stockTh(text, align = 'left') {
  return tc(text, {
    bold: true,
    fill: C_TABLE_HEAD,
    color: 'FFFFFF',
    fontSize: 10,
    align,
    border: STOCK_BORDER
  })
}

function splitReason(text) {
  const raw = String(text == null ? '' : text).replace(/\\n/g, '\n').trim()
  const idx = raw.search(/决议/)
  if (idx < 0) return { lead: raw || ' ', decision: '' }
  return {
    lead: raw.slice(0, idx).replace(/[；;\s\n]+$/g, '').trim() || ' ',
    decision: raw.slice(idx).replace(/^\n+/, '').trim()
  }
}

function reasonCell(reason, opt = {}) {
  const { lead, decision } = splitReason(reason)
  const fontSize = opt.fontSize || 9
  const fill = opt.fill
  const border = opt.border || STOCK_BORDER
  if (!decision) return stockTd(lead, opt)
  return {
    text: [
      { text: lead, options: { breakLine: true, fontFace: FONT, fontSize, color: C_TEXT } },
      { text: decision, options: { bold: true, fontFace: FONT, fontSize, color: C_NOTE } }
    ],
    options: {
      fontFace: FONT,
      fontSize,
      align: opt.align || 'center',
      valign: 'middle',
      fill,
      border
    }
  }
}

function stockTd(text, opt = {}) {
  return tc(text, {
    fontSize: 10,
    border: STOCK_BORDER,
    ...opt
  })
}

function stockAmt(text, opt = {}) {
  return stockTd(text, { align: 'center', bold: true, color: C_KPI, fontSize: 10, ...opt })
}

function stockSum(text, opt = {}) {
  return tc(text == null || text === '' ? ' ' : String(text), {
    bold: true,
    fill: SUM_FILL,
    color: 'FFFFFF',
    fontSize: 11,
    align: 'center',
    border: SUM_BORDER,
    ...opt
  })
}

function writeFee(slide, pptx, fee, fmt, bg) {
  initSlide(slide, pptx, bg, fee?.title, fee?.unit)
  const F = L.FEE
  const rowBottom = F.bodyY + F.bodyH

  /* 横线已由 initSlide 统一绘制 */

  /* 6. 两个表头平齐、字号 16 */
  slide.addText(fee?.yearLabel || '', {
    x: F.leftX,
    y: F.headY,
    w: F.leftW,
    h: F.headH,
    fontSize: 18,
    bold: true,
    color: C_TEXT,
    fontFace: FONT,
    align: 'center',
    valign: 'middle'
  })
  slide.addText(`产品组 ${fee?.monthRange || ''} 预算使用率`, {
    x: F.rightX,
    y: F.headY,
    w: F.rightW,
    h: F.headH,
    fontSize: 18,
    bold: true,
    color: C_TEXT,
    fontFace: FONT,
    align: 'center',
    valign: 'middle'
  })

  const metrics = [
    { b: fmt(fee?.totalBudget), em: '总预算', std: false },
    { b: fmt(fee?.actual), em: `${fee?.monthRange || ''}实际物耗`, std: false },
    { b: `${fee?.usageRate ?? ''}%`, em: '使用率', std: false },
    { b: `${fee?.standardRate ?? ''}%`, em: '标准值', std: true }
  ]
  const mw = F.leftW / 4
  const textY = F.bodyY + 0.16
  const textH = F.bodyH - 0.3
  metrics.forEach((m, i) => {
    const x = F.leftX + i * mw
    if (m.std) {
      /* 4. 绿框放大一点（包住 22% + 标准值，上下留白小） */
      const boxY = F.bodyY + 0.34
      const boxH = F.bodyH - 0.74
      slide.addShape('roundRect', {
        x: x + 0.11,
        y: boxY,
        w: mw - 0.22,
        h: boxH,
        rectRadius: 0.05,
        fill: { color: C_STD_BG, transparency: 62 }
      })
    }
    slide.addText(
      [
        { text: m.b, options: { fontSize: 16, bold: true, color: '1A1A1A', breakLine: true, fontFace: FONT } },
        {
          text: m.em,
          options: { fontSize: 8.5, bold: false, color: C_MUTED, fontFace: FONT }
        }
      ],
      {
        x: x + 0.04,
        y: textY,
        w: mw - 0.08,
        h: textH,
        align: 'center',
        valign: 'middle'
      }
    )
  })

  const groups = fee?.groups || []
  addFeeGaugeCharts(slide, pptx, groups, { x0: F.rightX, y: F.gaugeY, w: F.rightW, h: F.gaugeH }, fmt)

  addFeeDistPanel(slide, pptx, F.leftX, F.distY, L.W - F.leftX - L.PAD.r, F.distH)
  addFeeDistCharts(
    slide,
    pptx,
    fee?.projectBars,
    { x: F.leftX + 0.1, y: F.distY + 0.08, w: L.W - F.leftX - L.PAD.r - 0.2, h: F.distH - 0.16 },
    fmt
  )
}

function writeValue(slide, pptx, value, fmt, bg, noteLines) {
  initSlide(slide, pptx, bg, value?.title, value?.unit)
  const V = L.VALUE
  const line = normalizeValueLine(value?.line)

  /* 折线拉高，少留空白 */
  const lineH = 2.45
  const chartX = V.chartX + 0.02
  const chartW = V.chartW - 0.04
  addValueLineChart(slide, pptx, line, {
    x: chartX,
    y: V.topY + 0.02,
    w: chartW,
    h: lineH
  })

  const cats = line?.cats || []
  const series = line?.series || []
  let miniBottom = V.topY + lineH + 0.03
  if (cats.length && series.length) {
    const thSmall = (text, align = 'center') =>
      tc(text, { bold: true, fill: 'E8EEF3', color: '646464', fontSize: 8, align, border: CELL_BORDER })
    const miniRows = [[thSmall(' ', 'left'), ...cats.map((c) => thSmall(c))]]
    series.forEach((s) => {
      miniRows.push([
        tc(s.name, {
          bold: true,
          color: hexColor(s.color),
          align: 'left',
          fontSize: 8,
          border: CELL_BORDER
        }),
        ...s.data.map((v) =>
          tc(fmt(v), { align: 'center', fontSize: 8, color: C_TEXT, border: CELL_BORDER })
        )
      ])
    })
    const col0 = 0.5
    const rest = (chartW - col0) / Math.max(cats.length, 1)
    const miniY = V.topY + lineH + 0.03
    const miniRowH = 0.15
    const miniH = Math.min(0.66, miniRowH * miniRows.length)
    addTable(slide, miniRows, chartX, miniY, chartW, [col0, ...cats.map(() => rest)], {
      fontSize: 8,
      rowH: miniRowH,
      maxH: miniH
    })
    miniBottom = miniY + miniH
  }

  if (noteLines?.length) {
    slide.addText(noteLines.join('\n'), {
      x: V.noteX,
      y: V.topY + 0.06,
      w: V.noteW,
      h: 0.8,
      fontSize: 8.5,
      color: C_NOTE,
      fontFace: FONT,
      align: 'right',
      valign: 'top'
    })
  }

  const rows = value?.rows || []
  if (rows.length) {
    /* 表头行：写盘后加 gridSpan/rowSpan 实现原生合并 */
    const tRows = [
      [
        thValue('项目'),
        thValue('金额（单位：万元）'),
        thValue(' '),
        thValue(' ', 'center', HEAD_BORDER_AMT_END),
        thValue('数量（单位：Pcs）'),
        thValue(' '),
        thValue(' '),
        thValue(' ')
      ],
      [
        thValue(' '),
        thValue('库存'),
        thValue('OPO'),
        thValue('WIP', 'center', HEAD_BORDER_AMT_END),
        thValue('Y26Q1~3DP'),
        thValue('Y26Q1~3下单金额'),
        thValue('Y26Q4DP'),
        thValue('交付说明')
      ]
    ]
    rows.forEach((r) => {
      const cell = { fill: 'FFFFFF' }
      tRows.push([
        tdValue(r.project, { align: 'left', fontSize: 9, ...cell }),
        tdValue(fmt(r.inv), { fontSize: 9, ...cell }),
        tdValue(fmt(r.opo), { fontSize: 9, ...cell }),
        tdValue(fmt(r.wip), { fontSize: 9, ...cell }, true),
        tdValue(fmt(r.q13Dp), { fontSize: 9, ...cell }),
        tdValue(fmt(r.q13Del), { fontSize: 9, ...cell }),
        tdValue(fmt(r.q4Dp), { fontSize: 9, ...cell }),
        tdValue(r.remark, { fontSize: 9, align: 'center', ...cell })
      ])
    })
    const totalFill = { bold: true, color: '1A1A1A', fill: 'FFFFFF' }
    tRows.push([
      tdValue('Total', totalFill),
      tdValue(fmt(value?.total?.inv), totalFill),
      tdValue(fmt(value?.total?.opo), totalFill),
      tdValue(fmt(value?.total?.wip), totalFill, true),
      tdValue(' ', totalFill),
      tdValue(' ', totalFill),
      tdValue(' ', totalFill),
      tdValue(' ', totalFill)
    ])
    const tableW = L.W - V.chartX - L.PAD.r
    const headRowH = 0.22
    const tableX = V.chartX
    // 小表与明细表之间留出缝隙，避免 WIP 行贴住下方表头
    const tableY0 = miniBottom + 0.2
    const tableInnerW = tableW
    /* 项目列收窄，避免长项目名挤压其他列 */
    const colW = [2.35, 0.98, 0.98, 0.98, 1.18, 1.28, 1.05, 2.7]
    const scale = tableInnerW / colW.reduce((a, b) => a + b, 0)
    const colWS = colW.map((c) => c * scale)
    const tableRowsH = headRowH * tRows.length
    const availH = L.H - L.PAD.b - tableY0 - 0.02
    addTable(slide, tRows, tableX, tableY0, tableInnerW, colWS, {
      fontSize: 10,
      rowH: headRowH,
      maxH: Math.min(Math.max(availH, 0.8), tableRowsH + 0.02)
    })
  }
}

function writeOpo(slide, pptx, opo, fmt, bg, noteLines) {
  initSlide(slide, pptx, bg, opo?.title, opo?.unit)
  const O = L.OPO

  /* 3D 饼图占满左列高度，框接近正方形，避免压扁 */
  addOpoPieChart(slide, pptx, opo?.pie, {
    x: O.pieX,
    y: O.upperY,
    w: O.pieW,
    h: O.upperH
  })

  /* 环比 / 策略 / 非策略：同一个圆角框，相对饼图再往下 */
  const vs = opo?.vsUp ? '↑' : '↓'
  const vsColor = opo?.vsUp ? '77A241' : C_NOTE
  const kpiY = O.upperY + (O.kpiShift || 0)
  addRoundedPanel(slide, pptx, O.rightX, kpiY, O.rightW, O.kpiH, {
    transparency: 10,
    radius: 0.05
  })
  const kpiW = O.rightW / 3
  ;[1, 2].forEach((i) => {
    slide.addShape('line', {
      x: O.rightX + kpiW * i,
      y: kpiY + 0.12,
      w: 0,
      h: O.kpiH - 0.24,
      line: { color: 'C8D4DE', width: 0.75 }
    })
  })
  ;[
    { b: fmt(opo?.total), em: `环比 ${opo?.vsRef || 'Q2'} ${vs}${Math.abs(opo?.vsQ2 || 0)}%`, emColor: vsColor },
    { b: fmt(opo?.strategy), em: '策略金额' },
    { b: fmt(opo?.nonStrategy), em: '非策略金额' }
  ].forEach((k, i) => {
    const kx = O.rightX + i * kpiW
    slide.addText(
      [
        { text: k.b, options: { fontSize: 16, bold: true, color: C_KPI, breakLine: true, fontFace: FONT } },
        { text: k.em, options: { fontSize: 9, color: k.emColor || C_MUTED, fontFace: FONT } }
      ],
      { x: kx, y: kpiY + 0.06, w: kpiW, h: O.kpiH - 0.1, align: 'center', valign: 'middle', fontFace: FONT }
    )
  })

  const table = opo?.table || []
  const stratAmt = Number(opo?.strategy) || 0
  const nonAmt = Number(opo?.nonStrategy) || 0
  const distGroups = buildOpoDistGroups(table, stratAmt, nonAmt)
  /* 与页面 grid 1.05fr : 0.95fr 对齐 */
  const detailGap = 0.09
  const distColRatio = 1.05 / (1.05 + 0.95)
  const frameW = O.rightW * distColRatio - detailGap / 2
  const frameX = O.rightX
  const notesX = frameX + frameW + detailGap
  const notesW = Math.max(0.55, O.rightX + O.rightW - notesX)
  const insetX = 0.09
  const insetBottom = 0.08
  const titleH = 0.22
  const titleGap = 0.05
  const kpiBottom = kpiY + O.kpiH
  const distTop = kpiBottom + 0.14
  const maxBottom = O.barY - 0.24
  const frameH = Math.max(1.05, maxBottom - distTop)
  const tableTop = distTop + titleH + titleGap
  const tableH = frameH - (tableTop - distTop) - insetBottom
  const tableX = frameX + insetX
  const tableWInner = frameW - insetX * 2
  const bodyRows = distGroups.reduce((n, g) => n + g.rows.length, 0)
  const tableRows = distGroups.length ? 1 + bodyRows : 0
  const rowH = tableRows ? Math.max(0.27, tableH / tableRows) : 0.28

  addOpoDistFrame(slide, pptx, frameX, distTop, frameW, frameH)
  slide.addText('主要分布：', {
    x: frameX + insetX,
    y: distTop + 0.05,
    w: frameW - insetX * 2,
    h: titleH,
    fontSize: 13,
    bold: true,
    color: C_TEXT,
    fontFace: FONT
  })

  /* 表格外框与页面 .opo-dist-table 一致，铺满内框 */
  if (distGroups.length) {
    const tRows = [[
      opoDistTh('是否策略'),
      opoDistTh('品类'),
      opoDistTh('金额（万元）')
    ]]
    distGroups.forEach((group) => {
      group.rows.forEach((r, ri) => {
        const cat = opoDistTd(r.category)
        const amt = opoDistTd(fmt(r.amount), { bold: true })
        if (ri === 0) {
          tRows.push([
            opoDistTd(group.label, {
              bold: true,
              valign: 'middle',
              rowspan: group.rows.length,
              fill: 'E8EEF3'
            }),
            cat,
            amt
          ])
        } else {
          tRows.push([cat, amt])
        }
      })
    })
    const colRatios = [0.24, 0.46, 0.30]
    const colWS = colRatios.map((r) => r * tableWInner)
    addTable(slide, tRows, tableX, tableTop, tableWInner, colWS, {
      fontSize: 10,
      rowH,
      maxH: tableH,
      fillH: true,
      margin: 0
    })
  }

  if (noteLines?.length) {
    addRoundedPanel(slide, pptx, notesX, distTop, notesW, frameH, {
      transparency: 8,
      lineColor: 'D7DFE7',
      lineWidth: 0.75,
      radius: 0.05
    })
  }
  noteLines?.forEach((line, idx) => {
    const n = noteLines.length
    const padT = 0.1
    const padB = 0.1
    const gap = n > 1 ? 0.06 : 0
    const lineH = (frameH - padT - padB - gap * Math.max(n - 1, 0)) / Math.max(n, 1)
    slide.addText(line, {
      x: notesX + 0.12,
      y: distTop + padT + idx * (lineH + gap),
      w: notesW - 0.22,
      h: lineH,
      fontSize: 10,
      color: C_TEXT,
      fontFace: FONT,
      valign: 'top',
      margin: 0,
      wrap: true
    })
  })

  /* TOP10：柱图 + 品类/金额表同一面板，列宽对齐，品类 8 号居中 */
  const cats = opo?.topBar?.cats || []
  if (cats.length) {
    const panelX = O.pieX
    const panelW = L.W - O.pieX - L.PAD.r
    const panelY = O.barY + 0.03
    const panelH = Math.min(O.barH, L.H - panelY - L.PAD.b) - 0.04
    const tableH = 0.66
    const panelPad = 0.08
    const yAxisGutter = 0.54
    const chartX = panelX + panelPad + yAxisGutter
    const chartW = panelW - panelPad * 2 - yAxisGutter
    const stubW = 0.76
    addRoundedPanel(slide, pptx, panelX, panelY, panelW, panelH)
    addOpoTopBarChart(slide, pptx, opo?.topBar, {
      x: chartX,
      y: panelY + 0.04,
      w: chartW,
      h: Math.max(panelH - tableH - 0.06, 1.08),
      plotLeft: stubW,
      panelX,
      yAxisGutter
    })
    const vals = opo?.topBar?.vals || []
    const catW = (chartW - stubW) / Math.max(cats.length, 1)
    const barRows = [
      [
        tc('品类', { align: 'center', bold: true, fill: C_TABLE_HEAD, color: 'FFFFFF', fontSize: 8 }),
        ...cats.map((c) =>
          tc(String(c).replace(/恒信啊/g, ''), {
            align: 'center',
            bold: true,
            fill: C_TABLE_HEAD,
            color: 'FFFFFF',
            fontSize: 8,
            valign: 'middle'
          })
        )
      ],
      [
        tc('金额（万元）', { align: 'center', bold: true, fontSize: 8 }),
        ...vals.map((v) => tc(fmt(v), { align: 'center', fontSize: 8 }))
      ]
    ]
    addTable(slide, barRows, chartX, panelY + panelH - tableH, chartW, [stubW, ...cats.map(() => catW)], {
      fontSize: 8,
      rowH: 0.32,
      maxH: tableH
    })
  }
}

function writeStockSlide(slide, pptx, block, fmt, bg, fgMode) {
  initSlide(slide, pptx, bg, block?.title, block?.unit)
  const S = L.STOCK
  const kpis = sortStockKpis(block?.kpis || [])
  const kpiBarW = L.W - S.leftX - L.PAD.r
  const tableGap = 0.1
  const sideW = (kpiBarW - tableGap) / 2
  const leftX = S.leftX
  const rightX = S.leftX + sideW + tableGap

  addRoundedPanel(slide, pptx, S.leftX, S.kpiY, kpiBarW, S.kpiH, {
    transparency: 10,
    radius: 0.05
  })
  if (kpis.length) {
    const kw = kpiBarW / kpis.length
    ;[...Array(Math.max(kpis.length - 1, 0))].forEach((_, i) => {
      slide.addShape('line', {
        x: S.leftX + kw * (i + 1),
        y: S.kpiY + 0.16,
        w: 0,
        h: S.kpiH - 0.32,
        line: { color: 'C8D4DE', width: 0.75 }
      })
    })
    kpis.forEach((k, i) => {
      const runs = [
        {
          text: String(k.value ?? ' '),
          options: { fontSize: 20, bold: true, color: C_KPI, fontFace: FONT, breakLine: !k.sub }
        }
      ]
      if (k.sub) {
        runs.push({
          text: `  ${k.sub}`,
          options: { fontSize: 12, bold: true, color: C_MUTED, fontFace: FONT, breakLine: true }
        })
      }
      runs.push({
        text: String(k.label || ' '),
        options: { fontSize: 11, color: C_MUTED, fontFace: FONT }
      })
      slide.addText(runs, {
        x: S.leftX + i * kw,
        y: S.kpiY + 0.1,
        w: kw,
        h: S.kpiH - 0.16,
        align: 'center',
        valign: 'middle',
        fontFace: FONT
      })
    })
  }

  const sectionHead = (title, x, w) => {
    slide.addShape('triangle', {
      x,
      y: S.headY + 0.08,
      w: 0.14,
      h: 0.13,
      rotate: 90,
      fill: { color: '5B9BD5' },
      line: { color: '5B9BD5', width: 0 }
    })
    slide.addText(title || '', {
      x: x + 0.2,
      y: S.headY,
      w: Math.max(w - 0.2, 0.4),
      h: S.headH,
      fontSize: 12,
      bold: true,
      color: PAGE_BLUE,
      fontFace: FONT,
      valign: 'middle'
    })
  }

  const fitCols = (sideW, ratios) => {
    const cols = ratios.map((r) => Math.round(sideW * r * 1000) / 1000)
    const drift = Math.round((sideW - cols.reduce((a, b) => a + b, 0)) * 1000) / 1000
    cols[cols.length - 1] = Math.round((cols[cols.length - 1] + drift) * 1000) / 1000
    return cols
  }

  const writeBlock = (title, list, sumRow, x, w, colW, header, mapRow) => {
    sectionHead(title, x, w)
    const tRows = [header]
    ;(list || []).forEach((r, idx) => {
      const stripe = idx % 2 === 1 ? { fill: 'F7FAFC' } : {}
      tRows.push(mapRow(r, stripe, idx))
    })
    if (sumRow) tRows.push(sumRow)
    const n = tRows.length
    const rowH = S.tableH / Math.max(n, 1)
    addTable(slide, tRows, x, S.tableY, w, colW, {
      fontSize: 10,
      rowH,
      maxH: S.tableH,
      fillH: true,
      margin: 2
    })
  }

  if (fgMode) {
    const fgW = (sideW) => fitCols(sideW, [0.06, 0.34, 0.1, 0.1, 0.1, 0.3])
    const fgHead = [
      stockTh('序号', 'center'),
      stockTh('项目', 'center'),
      stockTh('半成品', 'center'),
      stockTh('成品', 'center'),
      stockTh('总金额', 'center'),
      stockTh('原因', 'center')
    ]
    const fgRow = (r, stripe) => [
      stockTd(r.no, { align: 'center', ...stripe }),
      stockTd(r.project, { align: 'left', ...stripe }),
      stockAmt(fmt(r.semi), stripe),
      stockAmt(fmt(r.fin), stripe),
      stockAmt(fmt(r.total), stripe),
      reasonCell(r.reason, { align: 'left', fontSize: 9, ...stripe })
    ]
    const fgSum = (sum) => [
      stockSum('合计', { colspan: 2, align: 'center' }),
      stockSum(fmt(sum?.semi)),
      stockSum(fmt(sum?.fin)),
      stockSum(fmt(sum?.total)),
      stockSum(' ')
    ]
    writeBlock(block?.cannotTitle, block?.cannot, fgSum(block?.cannotSum), leftX, sideW, fgW(sideW), fgHead, fgRow)
    writeBlock(block?.slowTitle, block?.slow, fgSum(block?.slowSum), rightX, sideW, fgW(sideW), fgHead, fgRow)
  } else {
    const rawW = (sideW) => fitCols(sideW, [0.07, 0.48, 0.2, 0.25])
    const rawHead = [
      stockTh('序号', 'center'),
      stockTh('项目', 'center'),
      stockTh('价值(万元)', 'center'),
      stockTh('原因', 'center')
    ]
    const rawRow = (r, stripe, idx) => [
      stockTd(r.no, { align: 'center', ...stripe }),
      stockTd(r.project, { align: 'left', ...stripe }),
      stockAmt(fmt(r.value), stripe),
      reasonCell(r.reason, { align: 'left', fontSize: 9, ...stripe })
    ]
    const rawSum = (total) => [
      stockSum('合计', { colspan: 2, align: 'center' }),
      stockSum(fmt(total)),
      stockSum(' ')
    ]
    writeBlock(block?.cannotTitle, block?.cannot, rawSum(block?.cannotTotal), leftX, sideW, rawW(sideW), rawHead, rawRow)
    writeBlock(block?.slowTitle, block?.slow, rawSum(block?.slowTotal), rightX, sideW, rawW(sideW), rawHead, rawRow)
  }
}

function writeWip(slide, pptx, wip, fmt, bg) {
  initSlide(slide, pptx, bg, wip?.title, wip?.unit)
  const Wp = L.WIP

  const card = (label, total, cats, vals, title, x, w) => {
    addRoundedPanel(slide, pptx, x, Wp.cardY, w, Wp.cardH, { transparency: 42, radius: 0.04 })
    slide.addText(
      [
        { text: '▶  ', options: { color: PAGE_BLUE, bold: true, fontSize: 12, fontFace: FONT } },
        { text: `${label}  `, options: { color: '1A1A1A', bold: true, fontSize: 13, fontFace: FONT } },
        { text: String(total || ''), options: { color: PAGE_BLUE, bold: true, fontSize: 13, fontFace: FONT } }
      ],
      {
        x: x + 0.12,
        y: Wp.cardY + 0.08,
        w: w - 0.24,
        h: Wp.headH,
        valign: 'middle',
        fontFace: FONT
      }
    )
    addWipBarChart(
      slide,
      pptx,
      cats,
      vals,
      { x: x + 0.06, y: Wp.cardY + Wp.headH + 0.1, w: w - 0.12, h: Wp.cardH - Wp.headH - 0.2 },
      title
    )
  }

  card('iCord WIP 总金额', wip?.icordTotal, wip?.icord?.cats, wip?.icord?.vals, 'iCord WIP金额', Wp.leftX, Wp.leftW)
  card('DO WIP 总金额', wip?.doTotal, wip?.dowip?.cats, wip?.dowip?.vals, 'DO WIP金额', Wp.rightX, Wp.rightW)
  void fmt
}

export async function buildEditableQuarterlyPpt({ slides, fmt, baseUrl, opoNoteLines, valueNoteLines }) {
  const pptx = createPptxGen()
  pptx.layout = 'LAYOUT_WIDE'
  pptx.title = 'Y26季度报告'
  pptx.author = 'Innolight'

  void baseUrl
  const bg = await loadPageBgDataUrl()

  writeFee(pptx.addSlide(), pptx, slides.fee, fmt, bg)
  writeValue(pptx.addSlide(), pptx, slides.value, fmt, bg, valueNoteLines)
  writeOpo(pptx.addSlide(), pptx, slides.opo, fmt, bg, opoNoteLines)
  writeStockSlide(pptx.addSlide(), pptx, slides.raw, fmt, bg, false)
  writeStockSlide(pptx.addSlide(), pptx, slides.fg, fmt, bg, true)
  writeWip(pptx.addSlide(), pptx, slides.wip, fmt, bg)

  return pptx
}

export async function savePptxBlob(pptx, fileName) {
  let blob = await pptx.write({ outputType: 'blob', compression: true })
  if (!blob || blob.size < 500) throw new Error('PPT 文件生成失败')
  blob = await repairPptxBlob(blob)
  const a = document.createElement('a')
  const obj = URL.createObjectURL(blob)
  a.href = obj
  a.download = fileName
  document.body.appendChild(a)
  a.click()
  a.remove()
  URL.revokeObjectURL(obj)
}
