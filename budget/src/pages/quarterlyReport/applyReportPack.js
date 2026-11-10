/** 将 /quarterly-report/pack 合并进页面 slide 对象（保留 mock 缺省字段） */

import { normalizeValueLine } from './valueLineOrder'

function hasItems(arr) {
  return Array.isArray(arr) && arr.length > 0
}

function moneyText(v) {
  if (v == null || v === '' || v === '-') return '-'
  const n = Number(String(v).replace(/,/g, ''))
  if (Number.isNaN(n)) return String(v)
  return n.toLocaleString('en-US')
}

/** 成品页标题带上半成品、成品各自合计 */
function fgSplitTitle(name, sum) {
  const base = String(name || '').replace(/（合计：[\s\S]*$/, '').trim()
  if (!sum || sum.total == null || sum.total === '') return name
  return `${base}（合计：${moneyText(sum.total)} 万元｜半成品 ${moneyText(sum.semi)} · 成品 ${moneyText(sum.fin)}）`
}

function mergeLine(current, incoming) {
  if (!incoming || !hasItems(incoming.cats)) return current
  return normalizeValueLine({
    cats: incoming.cats,
    series: hasItems(incoming.series) ? incoming.series : current?.series || []
  })
}

/** 与 PPT 模板一致：Total / 账龄 / 无法消耗 / 缓慢消耗 / 正常消耗 */
const STOCK_KPI_ORDER = [
  'Total 总金额',
  '总库存金额',
  '<1年账龄占比',
  '库龄<1年占比',
  '无法消耗',
  '缓慢消耗',
  '正常消耗'
]

export function sortStockKpis(kpis) {
  if (!Array.isArray(kpis) || kpis.length < 2) return kpis || []
  const rank = (label) => {
    const i = STOCK_KPI_ORDER.indexOf(String(label || '').trim())
    return i < 0 ? 80 : i
  }
  return [...kpis].sort((a, b) => rank(a?.label) - rank(b?.label))
}

export function applyReportPackToSlides(slides, pack) {
  if (!pack || !slides) return slides
  const out = { ...slides }
  if (pack.fee) {
    out.fee = {
      ...out.fee,
      ...pack.fee,
      groups: hasItems(pack.fee.groups) ? pack.fee.groups : out.fee.groups,
      projectBars: hasItems(pack.fee.projectBars) ? pack.fee.projectBars : out.fee.projectBars,
      monthRange: pack.fee.monthRange || out.fee.monthRange
    }
    out.fee.reportVersionNo = pack.versionNo || out.fee.reportVersionNo
  }
  if (pack.value) {
    out.value = {
      ...out.value,
      ...pack.value,
      line: mergeLine(out.value.line, pack.value.line),
      rows: hasItems(pack.value.rows) ? pack.value.rows : out.value.rows,
      total: { ...out.value.total, ...(pack.value.total || {}) }
    }
  }
  if (pack.opo) {
    out.opo = {
      ...out.opo,
      ...pack.opo,
      table: hasItems(pack.opo.table) ? pack.opo.table : out.opo.table,
      pie: hasItems(pack.opo.pie) ? pack.opo.pie : out.opo.pie,
      topBar: hasItems(pack.opo.topBar?.cats) ? pack.opo.topBar : out.opo.topBar
    }
  }
  if (pack.raw) {
    out.raw = {
      ...out.raw,
      ...pack.raw,
      kpis: sortStockKpis(hasItems(pack.raw.kpis) ? pack.raw.kpis : out.raw.kpis),
      cannot: hasItems(pack.raw.cannot) ? pack.raw.cannot : out.raw.cannot,
      slow: hasItems(pack.raw.slow) ? pack.raw.slow : out.raw.slow
    }
  }
  if (pack.fg) {
    const cannotSum = { ...(out.fg.cannotSum || {}), ...(pack.fg.cannotSum || {}) }
    const slowSum = { ...(out.fg.slowSum || {}), ...(pack.fg.slowSum || {}) }
    out.fg = {
      ...out.fg,
      ...pack.fg,
      kpis: sortStockKpis(hasItems(pack.fg.kpis) ? pack.fg.kpis : out.fg.kpis),
      cannot: hasItems(pack.fg.cannot) ? pack.fg.cannot : out.fg.cannot,
      slow: hasItems(pack.fg.slow) ? pack.fg.slow : out.fg.slow,
      cannotSum,
      slowSum,
      cannotTitle: fgSplitTitle(pack.fg.cannotTitle || out.fg.cannotTitle, cannotSum),
      slowTitle: fgSplitTitle(pack.fg.slowTitle || out.fg.slowTitle, slowSum)
    }
  }
  if (pack.wip) {
    out.wip = {
      ...out.wip,
      ...pack.wip,
      icord: hasItems(pack.wip.icord?.cats) ? pack.wip.icord : out.wip.icord,
      dowip: hasItems(pack.wip.dowip?.cats) ? pack.wip.dowip : out.wip.dowip
    }
  }
  return out
}
