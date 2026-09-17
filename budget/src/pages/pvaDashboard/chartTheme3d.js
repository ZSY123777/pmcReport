import * as echarts from 'echarts'

/** 浅色 3D 大屏：柱体渐变 + 阴影（不改数据逻辑） */
export function bar3DGradient(top, mid, bottom) {
  return new echarts.graphic.LinearGradient(0, 0, 0, 1, [
    { offset: 0, color: top },
    { offset: 0.42, color: mid },
    { offset: 1, color: bottom }
  ])
}

export function bar3DItem(colorTop, colorMid, colorBottom) {
  return {
    color: bar3DGradient(colorTop, colorMid, colorBottom),
    borderRadius: [6, 6, 0, 0],
    shadowColor: 'rgba(13, 122, 170, 0.38)',
    shadowBlur: 10,
    shadowOffsetY: 5
  }
}

export function hBar3DItem(from, to) {
  return {
    color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
      { offset: 0, color: from },
      { offset: 0.55, color: to },
      { offset: 1, color: shade(to, -18) }
    ]),
    borderRadius: [0, 4, 4, 0],
    shadowColor: 'rgba(13, 122, 170, 0.32)',
    shadowBlur: 8,
    shadowOffsetX: 3
  }
}

export function pie3DBase(extra = {}) {
  return {
    type: 'pie',
    radius: ['46%', '72%'],
    center: ['50%', '54%'],
    avoidLabelOverlap: true,
    itemStyle: {
      borderRadius: 8,
      borderColor: 'rgba(255, 255, 255, 0.92)',
      borderWidth: 2,
      shadowBlur: 16,
      shadowColor: 'rgba(26, 122, 168, 0.32)',
      shadowOffsetY: 8
    },
    emphasis: {
      scale: true,
      scaleSize: 12,
      itemStyle: {
        shadowBlur: 24,
        shadowOffsetY: 12
      }
    },
    ...extra
  }
}

export function rose3DBase(extra = {}) {
  return pie3DBase({
    radius: ['18%', '72%'],
    roseType: 'radius',
    ...extra
  })
}

function shade(hex, amount) {
  const raw = String(hex || '').replace('#', '')
  if (raw.length !== 6) return hex
  const clamp = (n) => Math.max(0, Math.min(255, n))
  const r = clamp(parseInt(raw.slice(0, 2), 16) + amount)
  const g = clamp(parseInt(raw.slice(2, 4), 16) + amount)
  const b = clamp(parseInt(raw.slice(4, 6), 16) + amount)
  return `#${[r, g, b].map((n) => n.toString(16).padStart(2, '0')).join('')}`
}

export const LIGHT_3D = {
  panelGlow: 'rgba(26, 163, 216, 0.14)',
  axis: '#5a8aa3',
  split: 'rgba(26, 122, 168, 0.12)'
}
