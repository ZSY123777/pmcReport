/** 页面 CSS 网格比例 → 16:9 幻灯片英寸（LAYOUT_WIDE 13.333×7.5） */
export const W = 13.3333333
export const H = 7.5

/** 幻灯片内容区（抵消 canvas padding 后的可视区） */
export const PAD = { l: 0.22, r: 0.22, t: 0.12, b: 0.48 }

export const contentBox = () => ({
  x: PAD.l,
  y: PAD.t,
  w: W - PAD.l - PAD.r,
  h: H - PAD.t - PAD.b
})

/** ppt-top 约 13.5% 内容高 */
export const TITLE = {
  x: PAD.l - 0.12,
  y: 0.28,
  w: 4.85,
  h: 0.62
}

/** fee：标题下横线，上排预算/半圆，下排项目分布 */
export const FEE = {
  headY: 0.82,
  headH: 0.26,
  bodyY: 1.12,
  bodyH: 1.4,
  leftX: 0.22,
  leftW: 4.75,
  rightX: 5.05,
  rightW: 7.95,
  /** 半圆再下移，下沿对齐绿框下沿 */
  gaugeY: 1.4,
  gaugeH: 1.12,
  distY: 2.64,
  distH: H - 2.64 - PAD.b - 0.06
}

/** value: top grid 1fr + 18% note; bottom detail table */
export const VALUE = {
  topY: 0.8,
  topH: 2.66,
  chartX: 0.18,
  chartW: 12.92,
  noteX: 9.4,
  noteW: 3.68,
  tableY: 3.54,
  tableH: H - 3.54 - PAD.b - 0.02
}

/** opo: 左列 3D 饼图拉高；右列一个 KPI 框 + 分布表；下图文合一 */
export const OPO = {
  upperY: 0.76,
  upperH: 3.22,
  pieX: 0.22,
  pieW: 4.05,
  rightX: 4.56,
  rightW: 8.54,
  kpiH: 0.64,
  /** KPI 框相对饼图再下移一点 */
  kpiShift: 0.12,
  /** 导出以 KPI 下沿为准计算主要分布 Y；此处仅页面参考 */
  detailY: 1.58,
  barY: 4.14,
  barH: H - 4.06 - PAD.b - 0.06,
  tableRowY: H - PAD.b - 0.42,
  tableRowH: 0.4
}

export const STOCK = {
  kpiY: 0.98,
  kpiH: 0.92,
  headY: 2.02,
  headH: 0.3,
  tableY: 2.32,
  tableH: H - 2.32 - PAD.b,
  leftX: 0.18,
  leftW: 6.48,
  rightX: 6.76,
  rightW: 6.39
}

export const WIP = {
  cardY: 0.86,
  cardH: H - 0.86 - PAD.b,
  leftX: 0.22,
  leftW: 6.45,
  rightX: 6.78,
  rightW: 6.35,
  headH: 0.34,
  chartY: 1.28,
  chartH: 5.4
}
