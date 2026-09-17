import * as echarts from 'echarts'

/** 浅色科幻 3D 大屏配色 */
export const LIGHT = {
  text: '#1a4a66',
  muted: '#5a8aa3',
  label: '#0d8ec8',
  split: 'rgba(26, 140, 200, 0.14)',
  axis: 'rgba(26, 140, 200, 0.35)',
  tooltipBg: 'rgba(255, 255, 255, 0.96)',
  tooltipBorder: 'rgba(26, 163, 216, 0.45)',
  stock: '#1aa3d8',
  wip: '#e8a020',
  opo: '#e26a2c',
  none: '#e05460',
  slow: '#d4a017',
  normal: '#18b87a',
  raw: '#22b87a',
  semi: '#7c5ce7',
  fin: '#d44890',
  topFrom: '#8fd4f0',
  topTo: '#1488c4',
  rateFrom: '#7eb8f0',
  rateTo: '#d4a017'
}

export const LIGHT_PALETTE = [
  '#1aa3d8', '#18b87a', '#e8a020', '#e26a2c', '#7c5ce7',
  '#4d9fe8', '#2db87a', '#d4a017', '#e05460', '#9b7cf0',
  '#1699c4', '#3cb87a', '#f0a830', '#e879a8', '#5b8fe8'
]

export function shadeHex(hex, amount) {
  const raw = String(hex || '').replace('#', '')
  if (raw.length !== 6) return hex
  const clamp = (n) => Math.max(0, Math.min(255, n))
  const r = clamp(parseInt(raw.slice(0, 2), 16) + amount)
  const g = clamp(parseInt(raw.slice(2, 4), 16) + amount)
  const b = clamp(parseInt(raw.slice(4, 6), 16) + amount)
  return `#${[r, g, b].map((n) => n.toString(16).padStart(2, '0')).join('')}`
}

function barGrad(top, mid, bottom) {
  return new echarts.graphic.LinearGradient(0, 0, 0, 1, [
    { offset: 0, color: top },
    { offset: 0.45, color: mid },
    { offset: 1, color: bottom }
  ])
}

function hBarGrad(from, to) {
  return new echarts.graphic.LinearGradient(0, 0, 1, 0, [
    { offset: 0, color: from },
    { offset: 0.6, color: to },
    { offset: 1, color: shadeHex(to, -22) }
  ])
}

export function bar3DItem(color) {
  return {
    color: barGrad(shadeHex(color, 42), color, shadeHex(color, -32)),
    borderRadius: [5, 5, 0, 0],
    shadowColor: 'rgba(13, 100, 150, 0.45)',
    shadowBlur: 12,
    shadowOffsetY: 6
  }
}

export function hBar3DItem(from, to) {
  return {
    color: hBarGrad(from, to),
    borderRadius: [0, 5, 5, 0],
    shadowColor: 'rgba(13, 100, 150, 0.38)',
    shadowBlur: 10,
    shadowOffsetX: 4
  }
}

export function lightAxisX(extra = {}) {
  return {
    axisLine: { lineStyle: { color: LIGHT.axis, width: 1 } },
    axisTick: { show: false },
    axisLabel: { color: LIGHT.muted, fontSize: 10, margin: 8, ...extra.axisLabel },
    splitLine: { show: false },
    ...extra
  }
}

export function lightAxisY(extra = {}) {
  return {
    axisLine: { show: false },
    axisTick: { show: false },
    axisLabel: { color: LIGHT.muted, fontSize: 10, margin: 6, ...extra.axisLabel },
    splitLine: { lineStyle: { color: LIGHT.split, type: [4, 6], width: 1 } },
    ...extra
  }
}

/** 立体柱：侧影 + 柱体 + 顶盖 */
export function bar3DSeries(name, data, color, idx, label, labelLayout) {
  const side = shadeHex(color, -38)
  const cap = shadeHex(color, 48)
  const bw = 15
  const gap = idx === 0 ? '32%' : undefined
  return [
    {
      name: `${name}_side`,
      type: 'bar',
      barGap: gap,
      barWidth: bw,
      data,
      itemStyle: {
        color: side,
        opacity: 0.55,
        borderRadius: [3, 3, 0, 0]
      },
      barOffset: [5, 0],
      tooltip: { show: false },
      z: 1
    },
    {
      name,
      type: 'bar',
      barGap: gap,
      barWidth: bw,
      data,
      itemStyle: bar3DItem(color),
      label,
      labelLayout,
      z: 2
    },
    {
      name: `${name}_cap`,
      type: 'pictorialBar',
      symbol: 'diamond',
      symbolSize: [bw, 7],
      symbolPosition: 'end',
      symbolOffset: [0, -3],
      data,
      itemStyle: {
        color: cap,
        shadowBlur: 8,
        shadowColor: 'rgba(26, 140, 200, 0.5)'
      },
      tooltip: { show: false },
      z: 3
    },
    {
      name: `${name}_base`,
      type: 'pictorialBar',
      symbol: 'circle',
      symbolSize: [bw + 4, 5],
      symbolPosition: 'start',
      symbolOffset: [0, 2],
      data: data.map(() => 0),
      itemStyle: { color: 'rgba(26, 140, 200, 0.2)' },
      tooltip: { show: false },
      z: 0
    }
  ]
}

/** 横向立体条 */
export function hBar3DSeries(data, colorFn) {
  const from = (i) => (colorFn ? colorFn(i)[0] : LIGHT.topFrom)
  const to = (i) => (colorFn ? colorFn(i)[1] : LIGHT.topTo)
  return [
    {
      type: 'bar',
      data: data.map((v, i) => ({
        value: v,
        itemStyle: hBar3DItem(from(i), to(i))
      })),
      barWidth: 10,
      z: 2
    },
    {
      type: 'pictorialBar',
      symbol: 'circle',
      symbolSize: [9, 9],
      symbolPosition: 'end',
      symbolOffset: [5, 0],
      data,
      itemStyle: {
        color: '#fff',
        borderColor: LIGHT.label,
        borderWidth: 2,
        shadowBlur: 8,
        shadowColor: 'rgba(26, 163, 216, 0.5)'
      },
      tooltip: { show: false },
      z: 3
    }
  ]
}

export function pie3DOption(data, labelFormatter, fontScale = 1) {
  const fs = fontScale || 1
  return {
    series: [{
      type: 'pie',
      radius: [`${42 + fs * 2}%`, `${Math.min(82, 70 + fs * 5)}%`],
      center: ['50%', '54%'],
      avoidLabelOverlap: true,
      itemStyle: {
        borderRadius: 10,
        borderColor: 'rgba(255,255,255,0.95)',
        borderWidth: 2,
        shadowBlur: 18,
        shadowColor: 'rgba(26, 122, 168, 0.35)',
        shadowOffsetY: 10
      },
      emphasis: {
        scale: true,
        scaleSize: 14,
        itemStyle: { shadowBlur: 28, shadowOffsetY: 14 }
      },
      label: {
        color: LIGHT.text,
        fontSize: Math.round(11 * fs),
        lineHeight: Math.round(18 * fs),
        formatter: labelFormatter
      },
      labelLine: {
        length: Math.round(12 * fs),
        length2: Math.round(10 * fs)
      },
      labelLayout: { hideOverlap: true },
      minShowLabelAngle: 8,
      data
    }]
  }
}

export function rose3DOption(data, fontScale = 1) {
  const fs = fontScale || 1
  return {
    series: [{
      type: 'pie',
      radius: [`${16 + fs * 2}%`, `${Math.min(84, 72 + fs * 6)}%`],
      center: ['50%', '54%'],
      roseType: 'radius',
      avoidLabelOverlap: true,
      itemStyle: {
        borderRadius: 8,
        borderColor: 'rgba(255,255,255,0.92)',
        borderWidth: 2,
        shadowBlur: 14,
        shadowColor: 'rgba(26, 122, 168, 0.3)',
        shadowOffsetY: 8
      },
      emphasis: {
        scale: true,
        scaleSize: 10,
        itemStyle: { shadowBlur: 22, shadowOffsetY: 12 }
      },
      label: {
        color: LIGHT.text,
        fontSize: Math.round(10 * fs),
        lineHeight: Math.round(17 * fs),
        formatter: (p) => `${p.name}\n${p.percent}%`
      },
      labelLine: {
        length: Math.round(14 * fs),
        length2: Math.round(12 * fs)
      },
      labelLayout: { hideOverlap: true },
      minShowLabelAngle: 8,
      data
    }]
  }
}

export function line3DSeries(name, data, color, dashed = false) {
  return {
    name,
    type: 'line',
    smooth: 0.4,
    symbol: 'circle',
    symbolSize: 7,
    data,
    lineStyle: {
      width: dashed ? 2 : 2.5,
      type: dashed ? 'dashed' : 'solid',
      color,
      shadowBlur: 8,
      shadowColor: 'rgba(26, 140, 200, 0.35)',
      shadowOffsetY: 3
    },
    itemStyle: {
      color,
      borderWidth: 2,
      borderColor: '#fff',
      shadowBlur: 6,
      shadowColor: 'rgba(26, 140, 200, 0.4)'
    },
    areaStyle: {
      color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
        { offset: 0, color: 'rgba(26, 163, 216, 0.28)' },
        { offset: 1, color: 'rgba(26, 163, 216, 0.02)' }
      ])
    },
    endLabel: { show: false },
    label: { show: false }
  }
}

export function lightTooltip(extra = {}) {
  return {
    backgroundColor: LIGHT.tooltipBg,
    borderColor: LIGHT.tooltipBorder,
    borderWidth: 1,
    padding: [10, 14],
    textStyle: { color: LIGHT.text, fontSize: 12, lineHeight: 20 },
    extraCssText:
      'border-radius:10px;box-shadow:0 10px 28px rgba(26,140,200,0.16),inset 0 1px 0 rgba(255,255,255,0.9);backdrop-filter:blur(8px);',
    ...extra
  }
}
