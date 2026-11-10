/** 可编辑 PPT 原生图表（非截图） */
import { OPO_PIE_COLORS } from './opoChartOptions.js'
import { FONT, PAGE_BLUE, readGroupRate } from './quarterlyPptSlideChrome.js'

function hex(c) {
  const h = String(c || '')
    .replace('#', '')
    .trim()
    .toUpperCase()
  return /^[0-9A-F]{6}$/.test(h) ? h : '216BA5'
}

function shapeType(pptx, name) {
  const s = pptx?.ShapeType || pptx?.shapes
  return s?.[name] || s?.[name.toUpperCase()] || name
}

const NO_GRID = {
  valGridLine: { style: 'none' },
  catGridLine: { style: 'none' },
  serGridLine: { style: 'none' }
}

function niceYAxisMax(padded) {
  if (padded <= 0) return { max: 100, interval: 20 }
  const exp = 10 ** Math.floor(Math.log10(padded))
  const fr = padded / exp
  let nice = 10
  if (fr <= 1) nice = 1
  else if (fr <= 2) nice = 2
  else if (fr <= 2.5) nice = 2.5
  else if (fr <= 5) nice = 5
  const yMax = nice * exp
  const rawInterval = yMax / 5
  const iExp = 10 ** Math.floor(Math.log10(Math.max(rawInterval, 1)))
  const iFr = rawInterval / iExp
  let iNice = 1
  if (iFr > 5) iNice = 10
  else if (iFr > 2.5) iNice = 5
  else if (iFr > 2) iNice = 2
  return { max: yMax, interval: iNice * iExp }
}

/** 单产品组 Y 轴：贴合本组合计高度，避免四组共用一个顶到 2 万的刻度 */
export function feeDistYScaleForBlock(block) {
  let peak = Number(block?.total) || 0
  ;(block?.items || []).forEach((it) => {
    peak = Math.max(peak, Number(it.value) || 0)
  })
  return niceYAxisMax(peak * 1.06)
}

/** 多组合一刻度（仅 OPO 等单图复用） */
export function feeDistYScale(blocks) {
  let peak = 0
  ;(blocks || []).forEach((block) => {
    peak = Math.max(peak, Number(block.total) || 0)
    ;(block.items || []).forEach((it) => {
      peak = Math.max(peak, Number(it.value) || 0)
    })
  })
  return niceYAxisMax(peak * 1.06)
}

function chartType(pptx, name) {
  return pptx?.ChartType?.[name] || pptx?.charts?.[name.toUpperCase()] || name
}

/** 半圆环画在正方形里，只取上半（180°→359°），避免扁椭圆 */
export function addFeeGaugeCharts(slide, pptx, groups, box, fmt) {
  const { x0, y, w, h } = box
  const list = groups || []
  const gw = w / Math.max(list.length, 1)
  const blockArc = shapeType(pptx, 'blockArc')
  const arcThick = 0.16

  list.forEach((g, i) => {
    const rate = Math.round(readGroupRate(g))
    const r = Math.min(Math.max(rate, 0), 100)
    const cx = x0 + i * gw
    const size = Math.min(gw * 0.9, h * 0.98)
    const gx = cx + (gw - size) / 2
    const gy = y
    const col = hex(g.color || '216BA5')
    const sweep = (180 * r) / 100

    try {
      slide.addShape(blockArc, {
        x: gx,
        y: gy,
        w: size,
        h: size,
        angleRange: [180, 359],
        arcThicknessRatio: arcThick,
        fill: { color: 'E4EEF6' }
      })
      if (r > 0) {
        slide.addShape(blockArc, {
          x: gx,
          y: gy,
          w: size,
          h: size,
          angleRange: [180, Math.min(359, 180 + sweep)],
          arcThicknessRatio: arcThick,
          fill: { color: col }
        })
      }
    } catch (e) {
      console.warn('[quarterlyPpt] gauge arc', g.name, e)
    }

    slide.addText(`${rate}%`, {
      x: gx,
      y: gy + size * 0.22,
      w: size,
      h: size * 0.15,
      fontSize: 16,
      bold: true,
      color: col,
      fontFace: FONT,
      align: 'center',
      valign: 'middle'
    })
    const nameY = gy + size * 0.5
    slide.addText(g.name || '', {
      x: cx,
      y: nameY,
      w: gw,
      h: 0.18,
      fontSize: 10,
      bold: true,
      color: col,
      fontFace: FONT,
      align: 'center'
    })
    slide.addText(fmt ? fmt(g.amount) : String(g.amount ?? ''), {
      x: cx,
      y: nameY + 0.18,
      w: gw,
      h: 0.16,
      fontSize: 10,
      color: '5E6972',
      fontFace: FONT,
      align: 'center'
    })
  })
}

function drawDistLegend(slide, x, y, w) {
  const items = [
    { c: '9FC0DC', t: '合计', tw: 0.46 },
    { c: 'ED7D31', t: '项目物耗-财务', tw: 1.22 }
  ]
  const sw = 0.12
  const gap = 0.06
  const between = 0.28
  const total = items.reduce((sum, it, i) => sum + sw + gap + it.tw + (i ? between : 0), 0)
  let ox = x + (w - total) / 2
  items.forEach((it, i) => {
    if (i) ox += between
    slide.addShape('rect', {
      x: ox,
      y: y + 0.03,
      w: sw,
      h: 0.1,
      fill: { color: it.c }
    })
    slide.addText(it.t, {
      x: ox + sw + gap,
      y: y,
      w: it.tw,
      h: 0.16,
      fontSize: 9,
      color: '5B6B7A',
      fontFace: FONT,
      margin: 0,
      valign: 'middle'
    })
    ox += sw + gap + it.tw
  })
}

/** 整组蓝底只画到该组合计高度，和橙色柱用同一块绘图区 */
function drawGroupTotalFill(slide, chartX, chartY, chartW, chartH, layout, total, yMax, gi) {
  if (!total || !yMax) return
  const plotX = chartX + chartW * layout.x
  const plotY = chartY + chartH * layout.y
  const plotW = chartW * layout.w
  const plotH = chartH * layout.h
  const ratio = Math.max(0, Math.min(1, total / yMax))
  const fillH = Math.max(plotH * ratio, 0.04)
  const inset = plotW * 0.02
  slide.addShape('rect', {
    x: plotX + inset,
    y: plotY + plotH - fillH,
    w: Math.max(plotW - inset * 2, 0.2),
    h: fillH,
    objectName: `feeTotalGrad_${gi}`,
    fill: { color: 'CFE0EF', transparency: 10 }
  })
}

/** 项目分布：整组蓝底（对齐 markArea）+ 橙色项目柱 */
export function addFeeDistCharts(slide, pptx, blocks, box, fmt) {
  const list = blocks || []
  if (!list.length) return
  const { x, y, w, h } = box
  const n = list.length
  const gap = 0.1
  const panelW = (w - gap * (n - 1)) / n
  slide.addText('项目分布', {
    x: x + w / 2 - 0.95,
    y: y + 0.04,
    w: 1.9,
    h: 0.22,
    fontSize: 12,
    bold: true,
    color: '2D4F6E',
    fontFace: FONT,
    align: 'center',
    valign: 'middle'
  })
  drawDistLegend(slide, x, y + 0.3, w)

  list.forEach((block, i) => {
    const bx = x + i * (panelW + gap)
    const items = block.items || []
    const labels = items.map((it) => String(it.name || ''))
    const values = items.map((it) => Number(it.value) || 0)
    const total = Number(block.total) || 0
    const { max: yMax, interval: yInterval } = feeDistYScaleForBlock(block)
    /* 四组用同一块绘图区，避免后两组因为坐标轴被挤偏 */
    const chartTop = y + 0.68
    const chartH = h - 0.9
    const chartX = bx
    const chartW = panelW
    /* 第一组预留 Y 轴刻度区，避免手工刻度画到面板外 */
    const layout =
      i === 0 ? { x: 0.17, y: 0.0, w: 0.8, h: 0.74 } : { x: 0.06, y: 0.0, w: 0.9, h: 0.74 }

    /* 6. TOP5 与合计数拉开距离 */
    slide.addText(`TOP5 占比${block.top5 ?? block.top4 ?? ''}%`, {
      x: bx,
      y: y + 0.46,
      w: panelW,
      h: 0.14,
      fontSize: 8,
      color: '5B6B7A',
      fontFace: FONT,
      align: 'center'
    })
    slide.addText(fmt(block.total), {
      x: bx,
      y: y + 0.62,
      w: panelW,
      h: 0.16,
      fontSize: 11,
      bold: true,
      color: '3D4650',
      fontFace: FONT,
      align: 'center'
    })

    if (labels.length && total > 0) {
      drawGroupTotalFill(slide, chartX, chartTop, chartW, chartH, layout, total, yMax, i)
      try {
        slide.addChart(
          chartType(pptx, 'bar'),
          [{ name: '项目物耗-财务', labels, values }],
          {
            x: chartX,
            y: chartTop,
            w: chartW,
            h: chartH,
            barDir: 'col',
            barGrouping: 'cluster',
            barGapWidthPct: 55,
            chartColors: ['ED7D31'],
            showLegend: false,
            showTitle: false,
            showValue: false,
            layout,
            valAxisMaxVal: yMax,
            valAxisMinVal: 0,
            valAxisMajorUnit: yInterval,
            valAxisHidden: true,
            showValAxis: false,
            valAxisLabelFontSize: 1,
            valAxisLabelColor: 'FFFFFF',
            valAxisLineShow: false,
            catAxisLabelRotate: -90,
            catAxisLabelFontSize: 6,
            catAxisLabelColor: '7A8694',
            catAxisLineShow: true,
            catAxisLabelPos: 'low',
            chartArea: { fill: { color: 'FFFFFF', transparency: 100 } },
            plotArea: { fill: { color: 'FFFFFF', transparency: 100 } },
            ...NO_GRID
          }
        )
      } catch (e) {
        console.warn('[quarterlyPpt] fee dist', i, e)
      }
      const plotX = chartX + chartW * layout.x
      const plotY = chartTop + chartH * layout.y
      const plotW = chartW * layout.w
      const plotH = chartH * layout.h
      const slotW = plotW / Math.max(labels.length, 1)
      if (i === 0) {
        const steps = Math.max(1, Math.round(yMax / yInterval))
        const yLabelRight = plotX - 0.04
        const yLabelLeft = Math.max(x + 0.04, yLabelRight - 0.52)
        const yLabelW = Math.max(0.34, yLabelRight - yLabelLeft)
        for (let s = 0; s <= steps; s += 1) {
          const val = Math.round((yMax * s) / steps)
          const ly = plotY + plotH * (1 - val / yMax) - 0.07
          slide.addText(String(val.toLocaleString('en-US')), {
            x: yLabelLeft,
            y: ly,
            w: yLabelW,
            h: 0.14,
            fontSize: 7.5,
            color: '8A94A0',
            fontFace: FONT,
            align: 'right',
            wrap: false
          })
        }
      }
      items.forEach((it, ji) => {
        const v = Number(it.value) || 0
        const pct = total ? Math.round((v / total) * 100) : 0
        if (!pct) return
        const barTop = plotY + plotH * (1 - Math.min(v, yMax) / yMax)
        slide.addText(`${pct}%`, {
          x: plotX + ji * slotW,
          y: Math.max(plotY, barTop - 0.15),
          w: slotW,
          h: 0.14,
          fontSize: 8,
          color: '4A5560',
          fontFace: FONT,
          align: 'center'
        })
      })
    }
    slide.addText(block.short || block.group || '', {
      x: bx,
      y: y + h - 0.2,
      w: panelW,
      h: 0.18,
      fontSize: 9,
      bold: true,
      color: '2D4F6E',
      fontFace: FONT,
      align: 'center'
    })
  })
}

/** 价值页折线（数据点标签在图上分三行，避免重叠；对齐页面 renderValue） */
export function addValueLineChart(slide, pptx, line, box) {
  const cats = line?.cats || []
  const series = line?.series || []
  if (!cats.length || !series.length) return

  const data = series.map((s) => ({
    name: s.name,
    labels: cats,
    values: (s.data || []).map((v) => Number(v) || 0)
  }))
  const colors = series.map((s) => hex(s.color || '216BA5'))
  const fmtFull = (v) => Math.round(Number(v) || 0).toLocaleString('en-US')

  try {
    slide.addChart(chartType(pptx, 'line'), data, {
      x: box.x,
      y: box.y,
      w: box.w,
      h: box.h,
      showLegend: true,
      legendPos: 't',
      legendFontSize: 11,
      legendColor: '2D4F6E',
      chartColors: colors,
      lineDataSymbol: 'circle',
      lineDataSymbolSize: 6,
      lineSize: 2.4,
      showValue: false,
      valAxisMinVal: 0,
      valLabelFormatCode: '#,##0',
      valAxisLineShow: false,
      valAxisLabelFontSize: 10,
      valAxisLabelColor: '646464',
      catAxisLabelFontSize: 1,
      catAxisLabelColor: 'FFFFFF',
      catAxisHidden: true,
      showCatAxis: false,
      ...NO_GRID
    })
  } catch (e) {
    console.warn('[quarterlyPpt] value line', e)
  }

  /* 每个季度三条数字上下错开，不压线、不互相叠 */
  const plotY = box.y + box.h * 0.3
  const plotH = box.h * 0.52
  const all = data.flatMap((d) => d.values)
  const vMax = Math.max(...all, 1) * 1.08
  const slotW = box.w / Math.max(cats.length, 1)
  const labelH = 0.15
  const gap = 0.03
  cats.forEach((_, ci) => {
    const pts = series.map((s, si) => {
      const n = Number((s.data || [])[ci]) || 0
      return {
        si,
        n,
        color: colors[si],
        px: box.x + (ci + 0.5) * slotW,
        py: plotY + plotH * (1 - n / vMax)
      }
    }).sort((a, b) => a.py - b.py)
    pts.forEach((p, i) => {
      p.ly = i === pts.length - 1 ? p.py + 0.05 : p.py - labelH - 0.06
    })
    for (let i = 1; i < pts.length; i += 1) {
      const minY = pts[i - 1].ly + labelH + gap
      if (pts[i].ly < minY) pts[i].ly = minY
    }
    const bottom = box.y + box.h - labelH - 0.02
    const overflow = pts[pts.length - 1].ly - bottom
    if (overflow > 0) pts.forEach((p) => { p.ly -= overflow })
    const top = box.y + 0.24
    if (pts[0].ly < top) {
      const push = top - pts[0].ly
      pts.forEach((p) => { p.ly += push })
    }
    pts.forEach((p) => {
      const edge = p.ly < p.py ? p.ly + labelH : p.ly
      if (Math.abs(edge - p.py) > 0.05) {
        slide.addShape('line', {
          x: p.px,
          y: Math.min(p.py, edge),
          w: 0,
          h: Math.abs(edge - p.py),
          line: { color: p.color, width: 0.6, transparency: 35 }
        })
      }
      slide.addText(fmtFull(p.n), {
        x: p.px - slotW * 0.46,
        y: p.ly,
        w: slotW * 0.92,
        h: labelH,
        fontSize: 8,
        bold: true,
        color: p.color,
        fontFace: FONT,
        align: 'center',
        valign: 'middle'
      })
    })
  })
}
/** OPO 3D 饼图（写盘后转 pie3DChart；框尽量接近正方形，避免压扁） */
export function addOpoPieChart(slide, pptx, pieItems, box) {
  const items = (pieItems || []).filter((d) => Number(d.value) > 0)
  if (!items.length) return
  const labels = items.map((d) => d.name)
  const values = items.map((d) => Number(d.value))
  const colors = items.map((_, i) => hex(OPO_PIE_COLORS[i % OPO_PIE_COLORS.length]))
  try {
    slide.addChart(chartType(pptx, 'pie'), [{ name: 'OPO', labels, values }], {
      objectName: 'opo3d',
      firstSliceAng: 300,
      x: box.x,
      y: box.y,
      w: box.w,
      h: box.h,
      showLegend: true,
      legendPos: 'b',
      legendFontSize: 9,
      legendColor: '333333',
      chartColors: colors,
      showValue: false,
      showPercent: true,
      showLeaderLines: true,
      dataLabelFontSize: 9,
      dataLabelColor: '2D4F6E',
      layout: { x: 0.04, y: 0.0, w: 0.92, h: 0.86 },
      ...NO_GRID
    })
  } catch (e) {
    console.warn('[quarterlyPpt] opo pie', e)
  }
}

function cleanCatLabel(c) {
  return String(c || '')
    .replace(/\\n/g, '\n')
    .replace(/恒信啊/g, '')
    .trim()
}

/** OPO TOP10 — 柱与底表同宽对齐；Y 轴刻度手工绘制，避免贴 chart 左缘溢出面板 */
export function addOpoTopBarChart(slide, pptx, topBar, box) {
  const cats = (topBar?.cats || []).map(cleanCatLabel)
  const vals = (topBar?.vals || []).map((v) => Number(v) || 0)
  if (!cats.length) return
  slide.addText('OPO TOP 10', {
    x: box.x + box.w / 2 - 1.2,
    y: box.y,
    w: 2.4,
    h: 0.2,
    fontSize: 12,
    bold: true,
    color: '2D4F6E',
    fontFace: FONT,
    align: 'center'
  })
  const plotLeft = box.plotLeft || 0.76
  const panelX = box.panelX ?? box.x - (box.yAxisGutter || 0.54)
  const chartX = box.x
  const chartW = box.w
  const chartTop = box.y + 0.22
  const chartH = box.h - 0.24
  const peak = vals.length ? Math.max(...vals) : 0
  const { max: yMax, interval: yInterval } = feeDistYScale([
    { total: peak, items: vals.map((v) => ({ value: v })) }
  ])
  const fracX = chartW > 0 ? plotLeft / chartW : 0.12
  const fracW = chartW > 0 ? Math.max((chartW - plotLeft) / chartW, 0.48) : 0.88
  const layout = { x: fracX, y: 0.05, w: fracW, h: 0.86 }
  try {
    slide.addChart(chartType(pptx, 'bar'), [{ name: 'OPO', labels: cats, values: vals }], {
      x: chartX,
      y: chartTop,
      w: chartW,
      h: chartH,
      barDir: 'col',
      barGapWidthPct: 80,
      chartColors: [PAGE_BLUE],
      showLegend: false,
      showTitle: false,
      showCatAxisTitle: false,
      showValAxisTitle: false,
      showSerName: false,
      showValue: true,
      dataLabelFormatCode: '#,##0',
      dataLabelFontSize: 7,
      dataLabelColor: '2D4F6E',
      catAxisHidden: true,
      showCatAxis: false,
      catAxisLabelFontSize: 1,
      catAxisLabelColor: 'FFFFFF',
      catAxisLineShow: false,
      valAxisLineShow: false,
      valAxisHidden: true,
      showValAxis: false,
      valAxisLabelFontSize: 1,
      valAxisLabelColor: 'FFFFFF',
      valAxisMaxVal: yMax,
      valAxisMinVal: 0,
      valAxisMajorUnit: yInterval,
      valLabelFormatCode: '#,##0',
      layout,
      ...NO_GRID,
      plotArea: { fill: { transparency: 100 } }
    })
  } catch (e) {
    console.warn('[quarterlyPpt] opo bar', e)
  }
  const plotX = chartX + chartW * layout.x
  const plotY = chartTop + chartH * layout.y
  const plotH = chartH * layout.h
  const yLabelRight = plotX - 0.03
  const yLabelLeft = Math.max(panelX + 0.06, yLabelRight - 0.54)
  const yLabelW = Math.max(0.34, yLabelRight - yLabelLeft)
  const steps = Math.max(1, Math.round(yMax / yInterval))
  for (let s = 0; s <= steps; s += 1) {
    const val = Math.round((yMax * s) / steps)
    const ly = plotY + plotH * (1 - val / yMax) - 0.06
    slide.addText(String(val.toLocaleString('en-US')), {
      x: yLabelLeft,
      y: ly,
      w: yLabelW,
      h: 0.12,
      fontSize: 7.5,
      color: '8A94A0',
      fontFace: FONT,
      align: 'right',
      wrap: false
    })
  }
}

/** WIP 横向条形 */
export function addWipBarChart(slide, pptx, cats, vals, box, amountTitle) {
  const labels = (cats || []).slice().reverse().map(cleanCatLabel)
  const values = (vals || []).slice().reverse().map((v) => Number(v) || 0)
  if (!labels.length) return
  slide.addText('项目', {
    x: box.x + 0.08,
    y: box.y + 0.02,
    w: 0.7,
    h: 0.18,
    fontSize: 10,
    bold: true,
    color: '646464',
    fontFace: FONT
  })
  slide.addText(amountTitle || '金额', {
    x: box.x + box.w * 0.62,
    y: box.y + 0.02,
    w: 1.6,
    h: 0.18,
    fontSize: 10,
    bold: true,
    color: '646464',
    fontFace: FONT,
    align: 'right'
  })
  try {
    slide.addChart(chartType(pptx, 'bar'), [{ name: 'WIP', labels, values }], {
      x: box.x + 0.04,
      y: box.y + 0.22,
      w: box.w - 0.08,
      h: box.h - 0.26,
      barDir: 'bar',
      barGapWidthPct: 70,
      chartColors: [PAGE_BLUE],
      showLegend: false,
      showValue: true,
      dataLabelPosition: 'outEnd',
      dataLabelFormatCode: '#,##0',
      dataLabelFontSize: 10,
      dataLabelColor: '2D4F6E',
      catAxisLabelFontSize: 9,
      catAxisLabelColor: '2D4F6E',
      valAxisHidden: true,
      ...NO_GRID,
      plotArea: { fill: { transparency: 100 } }
    })
  } catch (e) {
    console.warn('[quarterlyPpt] wip bar', e)
  }
}
