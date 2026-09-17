import * as echarts from 'echarts'

export const SCI = {
  text: '#b8e8ff',
  muted: '#5a8fb0',
  label: '#00f0ff',
  split: 'rgba(0, 240, 255, 0.08)',
  axis: 'rgba(0, 200, 255, 0.22)',
  tooltipBg: 'rgba(4, 18, 36, 0.94)',
  tooltipBorder: 'rgba(0, 240, 255, 0.45)',
  stock: '#00e5ff',
  wip: '#ffb347',
  opo: '#ff6b9d',
  none: '#ff4d6d',
  slow: '#ffd166',
  normal: '#00ffaa',
  raw: '#00ffaa',
  semi: '#a78bfa',
  fin: '#f472b6',
  topFrom: '#00f0ff',
  topTo: '#0066ff',
  rateFrom: '#00c8ff',
  rateTo: '#00ff88'
}

export const SCI_PALETTE = [
  '#00f0ff', '#00ffaa', '#ffb347', '#ff6b9d', '#a78bfa',
  '#38bdf8', '#34d399', '#fbbf24', '#f87171', '#818cf8',
  '#22d3ee', '#4ade80', '#fb923c', '#e879f9', '#60a5fa'
]

function neonGradient(main, deep = 'rgba(0,0,0,0)') {
  return new echarts.graphic.LinearGradient(0, 0, 0, 1, [
    { offset: 0, color: main },
    { offset: 0.55, color: shadeHex(main, -20) },
    { offset: 1, color: deep }
  ])
}

function hNeonGradient(from, to) {
  return new echarts.graphic.LinearGradient(0, 0, 1, 0, [
    { offset: 0, color: from },
    { offset: 0.65, color: to },
    { offset: 1, color: glow(to, 0.35) }
  ])
}

export function shadeHex(hex, amount) {
  const raw = String(hex || '').replace('#', '')
  if (raw.length !== 6) return hex
  const clamp = (n) => Math.max(0, Math.min(255, n))
  const r = clamp(parseInt(raw.slice(0, 2), 16) + amount)
  const g = clamp(parseInt(raw.slice(2, 4), 16) + amount)
  const b = clamp(parseInt(raw.slice(4, 6), 16) + amount)
  return `#${[r, g, b].map((n) => n.toString(16).padStart(2, '0')).join('')}`
}

function glow(hex, alpha = 0.5) {
  const c = shadeHex(hex, 0)
  const raw = c.replace('#', '')
  const r = parseInt(raw.slice(0, 2), 16)
  const g = parseInt(raw.slice(2, 4), 16)
  const b = parseInt(raw.slice(4, 6), 16)
  return `rgba(${r},${g},${b},${alpha})`
}

export function neonBarItem(color) {
  return {
    color: neonGradient(color, glow(color, 0.05)),
    borderColor: glow(color, 0.85),
    borderWidth: 1,
    shadowBlur: 18,
    shadowColor: glow(color, 0.65)
  }
}

export function neonHBarItem(from, to) {
  return {
    color: hNeonGradient(from, to),
    borderRadius: [0, 6, 6, 0],
    shadowBlur: 14,
    shadowColor: glow(to, 0.55)
  }
}

export function sciFiAxisX(extra = {}) {
  return {
    axisLine: { lineStyle: { color: SCI.axis } },
    axisTick: { show: false },
    axisLabel: { color: SCI.muted, fontSize: 10, ...extra.axisLabel },
    splitLine: { show: false },
    ...extra
  }
}

export function sciFiAxisY(extra = {}) {
  return {
    axisLine: { show: false },
    axisTick: { show: false },
    axisLabel: { color: SCI.muted, fontSize: 10, ...extra.axisLabel },
    splitLine: { lineStyle: { color: SCI.split, type: 'dashed' } },
    ...extra
  }
}

/** 分组柱：底部托盘 + 霓虹柱体 */
export function sciFiBarSeries(name, data, color, idx, label, labelLayout) {
  const cap = shadeHex(color, 40)
  return [
    {
      name,
      type: 'bar',
      barGap: idx === 0 ? '30%' : undefined,
      barMaxWidth: 14,
      data,
      itemStyle: neonBarItem(color),
      label,
      labelLayout,
      z: 2
    },
    {
      name: `${name}_cap`,
      type: 'pictorialBar',
      symbol: 'diamond',
      symbolSize: [14, 8],
      symbolPosition: 'end',
      symbolOffset: [0, -4],
      data,
      itemStyle: { color: cap, shadowBlur: 12, shadowColor: glow(color, 0.8) },
      tooltip: { show: false },
      z: 3
    }
  ]
}

/** 横向霓虹胶囊条 */
export function sciFiRankBarSeries(data, colorFn) {
  return [
    {
      type: 'bar',
      data: data.map((v, i) => ({
        value: v,
        itemStyle: neonHBarItem(
          colorFn ? colorFn(i)[0] : SCI.topFrom,
          colorFn ? colorFn(i)[1] : SCI.topTo
        )
      })),
      barWidth: 8,
      z: 2
    },
    {
      type: 'pictorialBar',
      symbol: 'circle',
      symbolSize: [10, 10],
      symbolPosition: 'end',
      symbolOffset: [6, 0],
      data,
      itemStyle: {
        color: '#fff',
        shadowBlur: 16,
        shadowColor: glow(SCI.label, 0.9)
      },
      tooltip: { show: false },
      z: 3
    }
  ]
}

/** 极坐标辐射柱（消耗结构） */
export function polarMetricOption(categories, values, colors, labelFormatter) {
  return {
    polar: { radius: ['14%', '86%'] },
    angleAxis: {
      type: 'category',
      data: categories,
      startAngle: 90,
      axisLine: { lineStyle: { color: SCI.axis } },
      axisLabel: { color: SCI.text, fontSize: 11, margin: 10 },
      axisTick: { show: false }
    },
    radiusAxis: {
      axisLine: { show: false },
      axisLabel: { color: SCI.muted, fontSize: 9 },
      splitLine: { lineStyle: { color: SCI.split, type: 'dashed' } }
    },
    series: [{
      type: 'bar',
      coordinateSystem: 'polar',
      data: values.map((v, i) => ({
        value: v,
        itemStyle: neonBarItem(colors[i])
      })),
      barWidth: 26,
      label: {
        show: true,
        position: 'outside',
        color: SCI.label,
        fontSize: 10,
        formatter: labelFormatter
      }
    }]
  }
}

/** 雷达玫瑰（费用类） */
export function radarRoseOption(data, maxVal) {
  const indicators = data.map((d) => ({
    name: d.name,
    max: maxVal * 1.15 || 1
  }))
  return {
    radar: {
      indicator: indicators,
      center: ['50%', '54%'],
      radius: '68%',
      startAngle: 90,
      splitNumber: 4,
      axisName: { color: SCI.muted, fontSize: 9 },
      splitLine: { lineStyle: { color: SCI.split } },
      splitArea: { areaStyle: { color: ['rgba(0,240,255,0.02)', 'rgba(0,240,255,0.05)'] } },
      axisLine: { lineStyle: { color: SCI.axis } }
    },
    series: [{
      type: 'radar',
      symbol: 'circle',
      symbolSize: 6,
      lineStyle: { width: 2, color: SCI.label, shadowBlur: 10, shadowColor: glow(SCI.label, 0.6) },
      areaStyle: { color: glow(SCI.label, 0.18) },
      itemStyle: { color: SCI.label, borderColor: '#fff', borderWidth: 1 },
      data: [{
        value: data.map((d) => d.value),
        name: '费用类'
      }]
    }]
  }
}

/** 发光折线 */
export function sciFiLineSeries(name, data, color, dashed = false) {
  return {
    name,
    type: 'line',
    smooth: 0.35,
    symbol: 'circle',
    symbolSize: 7,
    data,
    lineStyle: {
      width: dashed ? 2 : 2.5,
      type: dashed ? 'dashed' : 'solid',
      color,
      shadowBlur: 12,
      shadowColor: glow(color, 0.7)
    },
    itemStyle: {
      color,
      borderWidth: 2,
      borderColor: '#041224',
      shadowBlur: 10,
      shadowColor: glow(color, 0.8)
    },
    areaStyle: {
      color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
        { offset: 0, color: glow(color, 0.35) },
        { offset: 1, color: glow(color, 0.02) }
      ])
    },
    endLabel: {
      show: false
    },
    label: { show: false }
  }
}

export function sciFiTooltip(extra = {}) {
  return {
    backgroundColor: SCI.tooltipBg,
    borderColor: SCI.tooltipBorder,
    borderWidth: 1,
    textStyle: { color: SCI.text, fontSize: 12 },
    extraCssText: 'box-shadow: 0 0 18px rgba(0,240,255,0.25);',
    ...extra
  }
}
