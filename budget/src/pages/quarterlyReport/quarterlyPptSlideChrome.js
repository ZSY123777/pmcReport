/** 六页共用：背景锁定、标题、单位、圆角面板 */
import * as L from './quarterlySlideLayout.js'

export const FONT = 'Microsoft YaHei'
/** 原始 PPT 标题蓝（六页标题、表头、合计、柱图共用） */
export const PAGE_BLUE = '2D5070'

/** 背景写入 slide.background，不可当对象拖动 */
export function lockSlideBackground(slide, bgDataUrl) {
  if (bgDataUrl && String(bgDataUrl).includes('base64,')) {
    slide.background = { data: bgDataUrl }
  }
}

/** 2. 标题框更大、更靠左（对齐页面左上） */
export function addSlideTitle(slide, pptx, title) {
  const t = title || ''
  const round = 'roundRect'
  const w = Math.min(3.55, Math.max(2.5, t.length * 0.32 + 0.55))
  slide.addShape(round, {
    x: 0.06,
    y: 0.05,
    w,
    h: 0.46,
    rectRadius: 0.03,
    fill: { color: PAGE_BLUE }
  })
  slide.addText(t, {
    x: 0.06,
    y: 0.05,
    w: w - 0.1,
    h: 0.46,
    fontFace: FONT,
    fontSize: 20,
    bold: true,
    color: 'FFFFFF',
    valign: 'middle',
    margin: 0
  })
}

export function formatUnitLabel(unit) {
  const u = String(unit || '').trim()
  if (!u) return '单位：￥/万元'
  if (u.includes('万元')) return '单位：￥/万元'
  return u
}

export function addSlideUnit(slide, unit) {
  const label = formatUnitLabel(unit)
  /* 单位继续往左 */
  slide.addText(label, {
    x: 8.95,
    y: 0.42,
    w: 1.75,
    h: 0.16,
    fontFace: FONT,
    fontSize: 10,
    bold: true,
    color: '646464',
    align: 'right',
    valign: 'middle'
  })
}

/** 2. 六页通用：标题下纯黑横线（INNOLIGHT 弧形下方） */
export function addSlideHeaderRule(slide) {
  slide.addShape('line', {
    x: 0.1,
    y: 0.66,
    w: L.W - 0.2,
    h: 0,
    line: { color: '000000', width: 0.75 }
  })
}

/** 圆角面板（pptx ROUNDED_RECTANGLE） */
export function addRoundedPanel(slide, pptx, x, y, w, h, opt = {}) {
  const Shapes = pptx?.shapes || pptx?.ShapeType
  const shape = Shapes?.ROUNDED_RECTANGLE || 'roundRect'
  slide.addShape(shape, {
    x,
    y,
    w,
    h,
    rectRadius: opt.radius ?? 0.06,
    fill: { color: opt.fill || 'FFFFFF', transparency: opt.transparency ?? 38 },
    line: { color: opt.lineColor || 'B4C6D6', width: opt.lineWidth ?? 0.75 }
  })
}

export function readGroupRate(g) {
  const r = g?.rate ?? g?.usageRate ?? g?.percent
  if (typeof r === 'string') {
    const m = r.match(/-?\d+(?:\.\d+)?/)
    return m ? Number(m[0]) : 0
  }
  const n = Number(r)
  return Number.isFinite(n) ? n : 0
}

/** 对齐 Home.vue .fee-dist-panel：细边框 + 半透明白底，非整页大圆角块 */
export function addFeeDistPanel(slide, pptx, x, y, w, h) {
  const Shapes = pptx?.shapes || pptx?.ShapeType
  const shape = Shapes?.ROUNDED_RECTANGLE || 'roundRect'
  slide.addShape(shape, {
    x,
    y,
    w,
    h,
    rectRadius: 0.02,
    fill: { color: 'FFFFFF', transparency: 45 },
    line: { color: 'B4C6D6', width: 0.75 }
  })
}

/** 对齐 Home.vue .opo-dist-frame：白底细灰框 */
export function addOpoDistFrame(slide, pptx, x, y, w, h) {
  const Shapes = pptx?.shapes || pptx?.ShapeType
  const shape = Shapes?.ROUNDED_RECTANGLE || 'roundRect'
  slide.addShape(shape, {
    x,
    y,
    w,
    h,
    rectRadius: 0.04,
    fill: { color: 'FFFFFF', transparency: 4 },
    line: { color: 'B4C6D6', width: 1 }
  })
}
