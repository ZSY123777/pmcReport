/**
 * 缺料管理：动态周区间列生成（前后端同算法）
 *
 * 规则：
 *  - 每月均分 4 段：1~7、8~14、15~21、22~月末；
 *  - 从「今天所在的那一段」开始；
 *  - 结束于「今天起第 13 个月」的最后一段；
 *  - 文案用反引号：11/15`11/21；第 1 行年份、第 2 行区间。
 */

export function weekRangeOfMonth(year, month, index) {
  const lastDay = new Date(year, month, 0).getDate()
  const starts = [1, 8, 15, 22]
  const ends = [7, 14, 21, lastDay]
  return { start: starts[index], end: ends[index] }
}

export function segmentIndexByDate(date) {
  const day = date.getDate()
  if (day <= 7) return 0
  if (day <= 14) return 1
  if (day <= 21) return 2
  return 3
}

export function buildWeekPeriods(today = new Date(), startOffsetMonth = 0, endOffsetMonth = 13) {
  const base = new Date(today.getFullYear(), today.getMonth(), 1)
  const startSeg = segmentIndexByDate(today)
  const out = []
  let colNo = 1
  for (let offset = startOffsetMonth; offset <= endOffsetMonth; offset += 1) {
    const monthDate = new Date(base.getFullYear(), base.getMonth() + offset, 1)
    const y = monthDate.getFullYear()
    const m = monthDate.getMonth() + 1
    for (let seg = 0; seg < 4; seg += 1) {
      if (offset === startOffsetMonth && seg < startSeg) continue
      const { start, end } = weekRangeOfMonth(y, m, seg)
      out.push({
        year: y,
        label: `${m}/${start}\`${m}/${end}`,
        startDate: new Date(y, m - 1, start),
        endDate: new Date(y, m - 1, end),
        colNo: colNo++
      })
    }
  }
  return out
}

/** 按年份分组，供两行表头合并。 */
export function groupPeriodsByYear(periods) {
  const groups = []
  for (const p of periods || []) {
    let g = groups[groups.length - 1]
    if (!g || g.year !== p.year) {
      g = { year: p.year, periods: [] }
      groups.push(g)
    }
    g.periods.push(p)
  }
  return groups
}

/** 后端 {year,label,colNo} 规范化。 */
export function normalizePeriods(raw) {
  return (raw || []).map((p, i) => ({
    year: Number(p.year ?? p.periodYear ?? 0),
    label: String(p.label ?? p.periodLabel ?? ''),
    colNo: Number(p.colNo ?? p.periodColNo ?? i + 1)
  }))
}