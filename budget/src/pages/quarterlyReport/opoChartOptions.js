import * as echarts from 'echarts'

/** 与 PPT slide3 一致 */
export const OPO_PIE_COLORS = ['#3A8898', '#E07B00', '#6B9B37', '#6FAAD6', '#7E5FA5']

/** 饼图图例固定最多两行：上行 ceil(n/2)，下行其余 */
export function splitOpoPieLegendRows(items) {
  const list = Array.isArray(items) ? items : []
  const n = list.length
  if (n <= 1) return [list]
  const split = Math.ceil(n / 2)
  return [list.slice(0, split), list.slice(split)]
}

function shadeHex(hex, amount) {
  const raw = String(hex || '').replace('#', '')
  if (raw.length !== 6) return hex
  const clamp = (n) => Math.max(0, Math.min(255, n))
  const r = clamp(parseInt(raw.slice(0, 2), 16) + amount)
  const g = clamp(parseInt(raw.slice(2, 4), 16) + amount)
  const b = clamp(parseInt(raw.slice(4, 6), 16) + amount)
  return `#${[r, g, b].map((n) => n.toString(16).padStart(2, '0')).join('')}`
}

function ellipsePoint(cx, cy, rx, ry, ang) {
  return [cx + rx * Math.cos(ang), cy + ry * Math.sin(ang)]
}

function arcPoints(cx, cy, rx, ry, a0, a1) {
  const span = Math.abs(a1 - a0)
  const n = Math.max(10, Math.ceil(span / (Math.PI / 28)))
  const pts = []
  for (let i = 0; i <= n; i += 1) {
    pts.push(ellipsePoint(cx, cy, rx, ry, a0 + (a1 - a0) * (i / n)))
  }
  return pts
}

function pathFrom(points) {
  if (!points.length) return ''
  let d = `M ${points[0][0]} ${points[0][1]}`
  for (let i = 1; i < points.length; i += 1) d += ` L ${points[i][0]} ${points[i][1]}`
  return `${d} Z`
}

function frontSpans(a0, a1) {
  const out = []
  const k0 = Math.floor(a0 / (Math.PI * 2)) - 1
  const k1 = Math.ceil(a1 / (Math.PI * 2)) + 1
  for (let k = k0; k <= k1; k += 1) {
    const f0 = k * Math.PI * 2
    const f1 = f0 + Math.PI
    const s = Math.max(a0, f0)
    const e = Math.min(a1, f1)
    if (e - s > 0.02) out.push([s, e])
  }
  return out
}

function pctText(ratio) {
  const n = ratio * 100
  if (n < 1) return `${n.toFixed(1)}%`
  return `${Math.round(n)}%`
}

function getOpoPieLayout(w, h) {
  const legendH = 6
  const plotH = Math.max(h - legendH, 132)
  const cx = w * 0.5
  const labelW = 34
  const rx = Math.min(w * 0.5 - labelW * 1.9, plotH * 0.48)
  const ry = rx * 0.58
  const cy = plotH * 0.5
  const thick = Math.max(18, rx * 0.3)
  return { w, h, plotH, cx, cy, rx, ry, thick, labelW }
}

/**
 * 扇区百分比标签：大扇区写在内圈；
 * 小扇区由「斜引出 + 水平折线」引到饼外，同侧上下错开，避免数字重叠。
 */
function layoutSectorLabels(sectors, cx, cy, rx, ry, box) {
  const items = sectors.map((s) => {
    const mid = (s.a0 + s.a1) / 2
    const inside = s.ratio >= 0.2
    if (inside) {
      const [x, y] = ellipsePoint(cx, cy, rx * 0.46, ry * 0.46, mid)
      return { s, inside: true, text: pctText(s.ratio), x, y }
    }
    const sign = Math.cos(mid) >= 0 ? 1 : -1
    const [ax, ay] = ellipsePoint(cx, cy, rx * 1.02, ry * 1.02, mid)
    return { s, inside: false, text: pctText(s.ratio), ax, ay, mid, sign }
  })

  const outside = items.filter((l) => !l.inside)
  ;[1, -1].forEach((sign) => {
    const side = outside.filter((l) => l.sign === sign).sort((a, b) => a.ay - b.ay)
    if (!side.length) return
    // 初始高度按扇区中点，再自上而下推开保证最小行距
    side.forEach((l) => {
      l.yText = l.ay
    })
    const minGap = Math.max(16, rx * 0.15)
    for (let i = 1; i < side.length; i += 1) {
      if (side[i].yText - side[i - 1].yText < minGap) {
        side[i].yText = side[i - 1].yText + minGap
      }
    }
    // 溢出画布时整体上移
    const overflow = side[side.length - 1].yText - (cy + ry * 1.5)
    if (overflow > 0) side.forEach((l) => { l.yText -= overflow })
    const minY = cy - ry * 1.45
    if (side[0].yText < minY) {
      const push = minY - side[0].yText
      side.forEach((l) => { l.yText += push })
    }
    side.forEach((l) => {
      const maxOut = box.w / 2 - 34
      const xText = cx + sign * Math.min(rx * 1.18, maxOut)
      const p1 = [l.ax + sign * rx * 0.2, l.ay + (l.yText - l.ay) * 0.55]
      l.points = [[l.ax, l.ay], p1, [xText, l.yText]]
      l.xText = xText
      l.align = sign > 0 ? 'left' : 'right'
    })
  })
  return items
}

/**
 * Excel 三维饼：椭圆饼面 + 朝向观众的侧壁厚度。
 * 角度 0 在右侧、顺时针向下，大扇区居中在饼的正面（下方）。
 */
export function buildOpoPieOption(pieItems) {
  const items = Array.isArray(pieItems) ? pieItems : []
  if (!items.length) {
    return {
      color: OPO_PIE_COLORS,
      series: [{ type: 'pie', radius: ['0%', '0%'], data: [], silent: true }]
    }
  }
  const pieData = items.map((d, i) => ({
    name: d.name,
    value: d.value,
    itemStyle: { color: OPO_PIE_COLORS[i % OPO_PIE_COLORS.length] }
  }))
  const sum = pieData.reduce((s, d) => s + Number(d.value), 0) || 1
  const firstSpan = (Number(pieData[0].value) / sum) * Math.PI * 2
  const sectors = []
  let ang = Math.PI / 2 - firstSpan / 2
  pieData.forEach((d, i) => {
    const span = (Number(d.value) / sum) * Math.PI * 2
    sectors.push({
      name: d.name,
      value: d.value,
      ratio: Number(d.value) / sum,
      color: OPO_PIE_COLORS[i % OPO_PIE_COLORS.length],
      a0: ang,
      a1: ang + span
    })
    ang += span
  })

  return {
    color: OPO_PIE_COLORS,
    tooltip: {
      trigger: 'item',
      formatter: (p) => {
        if (p.seriesType !== 'custom' || p.seriesName !== 'opo-pie-hit' || !p.name) return ''
        const ratio = sum > 0 ? Number(p.value) / sum : 0
        return `${p.name}<br/>${Number(p.value).toLocaleString('en-US')}（${pctText(ratio)}）`
      }
    },
    legend: { show: false },
    series: [
      {
        type: 'custom',
        coordinateSystem: 'none',
        silent: true,
        z: 1,
        data: [{ value: 1 }],
        renderItem(_params, api) {
          const w = Math.max(api.getWidth(), 260)
          const h = Math.max(api.getHeight(), 252)
          const { cx, cy, rx, ry, thick } = getOpoPieLayout(w, h)
          const children = []
          sectors.forEach((s) => {
            frontSpans(s.a0, s.a1).forEach(([a0, a1]) => {
              const top = arcPoints(cx, cy, rx, ry, a0, a1)
              const bot = arcPoints(cx, cy + thick, rx, ry, a0, a1).reverse()
              children.push({
                type: 'path',
                shape: { pathData: pathFrom(top.concat(bot)) },
                style: { fill: shadeHex(s.color, -48), stroke: shadeHex(s.color, -60), lineWidth: 0.5 },
                z2: 1
              })
            })
            const topArc = arcPoints(cx, cy, rx, ry, s.a0, s.a1)
            children.push({
              type: 'path',
              shape: { pathData: pathFrom([[cx, cy]].concat(topArc)) },
              style: {
                fill: s.color,
                stroke: 'rgba(255,255,255,0.55)',
                lineWidth: 1
              },
              z2: 3
            })
          })
          layoutSectorLabels(sectors, cx, cy, rx, ry, { w, h }).forEach((lab) => {
            if (!lab.inside && lab.points) {
              children.push({
                type: 'polyline',
                shape: { points: lab.points },
                style: { stroke: '#8A94A0', lineWidth: 0.9, fill: 'none' },
                z2: 4
              })
            }
            children.push({
              type: 'text',
              style: {
                text: lab.text,
                x: lab.inside ? lab.x : lab.xText,
                y: lab.inside ? lab.y : lab.yText,
                fill: lab.inside ? '#ffffff' : '#2D4F6E',
                font: '700 12px Microsoft YaHei, sans-serif',
                textAlign: lab.inside ? 'center' : lab.align,
                textVerticalAlign: 'middle'
              },
              z2: 5
            })
          })
          return { type: 'group', children }
        }
      },
      {
        type: 'custom',
        name: 'opo-pie-hit',
        coordinateSystem: 'none',
        z: 10,
        data: sectors.map((s) => ({
          name: s.name,
          value: s.value,
          a0: s.a0,
          a1: s.a1,
          color: s.color
        })),
        emphasis: {
          focus: 'self',
          itemStyle: { opacity: 0.15 }
        },
        renderItem(params, api) {
          const w = Math.max(api.getWidth(), 260)
          const h = Math.max(api.getHeight(), 252)
          const { cx, cy, rx, ry } = getOpoPieLayout(w, h)
          const s = sectors[params.dataIndex]
          if (!s) return
          const topArc = arcPoints(cx, cy, rx, ry, s.a0, s.a1)
          return {
            type: 'path',
            shape: { pathData: pathFrom([[cx, cy]].concat(topArc)) },
            style: {
              fill: s.color,
              opacity: 0.01
            },
            emphasis: {
              style: {
                fill: s.color,
                opacity: 0.12
              }
            }
          }
        }
      }
    ]
  }
}

/** 与 PPT / 页面底表同宽：品类只在底表展示，柱图不重复 X 轴文字 */
export const OPO_BAR_GRID_LEFT = 58
export const OPO_BAR_STUB_PX = OPO_BAR_GRID_LEFT

export function buildOpoBarOption(cats, vals, fmt) {
  return {
    title: {
      text: 'OPO TOP 10',
      left: 'center',
      top: 2,
      textStyle: { fontSize: 14, color: '#2D4F6E', fontWeight: 700 }
    },
    grid: {
      left: OPO_BAR_GRID_LEFT,
      right: 10,
      top: 34,
      bottom: 10,
      containLabel: false
    },
    xAxis: {
      type: 'category',
      data: cats,
      axisLine: { show: true, lineStyle: { color: '#C8D0D8' } },
      axisTick: { show: false },
      axisLabel: { show: false }
    },
    yAxis: {
      type: 'value',
      splitLine: { show: false },
      axisLine: { show: false },
      axisTick: { show: false },
      axisLabel: {
        fontSize: 9,
        color: '#8A94A0',
        width: 48,
        overflow: 'truncate',
        align: 'right',
        margin: 4
      }
    },
    series: [{
      type: 'bar',
      data: vals,
      barMaxWidth: 36,
      itemStyle: {
        color: '#216BA5',
        borderRadius: [2, 2, 0, 0]
      },
      label: {
        show: true,
        position: 'top',
        fontSize: 9,
        fontWeight: 600,
        color: '#2D4F6E',
        formatter: (p) => fmt(p.value)
      }
    }]
  }
}
