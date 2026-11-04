/** 与 Home.vue 幻灯片区比例对齐（pptxgenjs 宽屏 13.333"×7.5"，单位：英寸） */
export const SW = 13.3333333
export const SH = 7.5

export const PPT_THEME = {
  titleBg: '164A74',
  titleText: 'FFFFFF',
  body: '2D4F6E',
  headFill: 'E8EEF3',
  accent: '216BA5'
}

/** 标题带：对应 .ppt-top ~13.5% 高 */
export const TITLE = { x: 0, y: 0, w: SW, h: 0.95 }
export const TITLE_TEXT = { x: 0.12, y: 0.22, w: 8.5, h: 0.55, fontSize: 18 }

export const FEE = {
  headY: 1.05,
  budget: { x: 0.35, y: 1.35, w: 4.2, h: 1.55 },
  gauges: { x: 4.85, y: 1.25, w: 8.2, h: 1.75 },
  distChart: { x: 0.35, y: 3.15, w: 12.6, h: 4.0 }
}

export const VALUE = {
  lineChart: { x: 0.35, y: 1.05, w: 8.4, h: 2.35 },
  note: { x: 8.9, y: 1.05, w: 4.0, h: 2.35, fontSize: 9 },
  table: { x: 0.35, y: 3.55, w: 12.6, h: 3.6 }
}

export const OPO = {
  pie: { x: 0.35, y: 1.05, w: 4.5, h: 2.8 },
  kpi: { x: 5.0, y: 1.05, w: 8.0, h: 1.0 },
  table: { x: 0.35, y: 4.0, w: 12.6, h: 3.0 }
}

export const STOCK = {
  kpis: { x: 0.35, y: 1.05, w: 12.6, h: 0.85 },
  tableMain: { x: 0.35, y: 2.0, w: 12.6, h: 5.0 }
}

export const WIP = {
  icord: { x: 0.35, y: 1.05, w: 6.1, h: 5.8 },
  dowip: { x: 6.65, y: 1.05, w: 6.1, h: 5.8 }
}

export function resolvePublicUrl(baseUrl, relativePath) {
  const b = baseUrl || '/'
  const norm = b.endsWith('/') ? b : `${b}/`
  if (typeof window !== 'undefined' && window.location?.origin) {
    return `${window.location.origin}${norm}${relativePath.replace(/^\//, '')}`
  }
  return `${norm}${relativePath}`
}
