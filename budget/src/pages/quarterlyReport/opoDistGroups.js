/** OPO 主要分布：策略/非策略分组与占比（与 PackBuilder 规则一致） */
const STRAT_CATS = new Set(['DSP套片', 'CHIP set', 'CHIPSET', '电子'])

export function opoStratGroup(row) {
  if (!row) return '策略'
  if (row.stratGroup === '策略' || row.stratGroup === '非策略') return row.stratGroup
  const s = String(row.strategy || '')
  if (s.includes('非策略')) return '非策略'
  if (s.includes('策略')) return '策略'
  const c = String(row.category || '').trim()
  if (STRAT_CATS.has(c) || c.includes('DSP') || c.toUpperCase().includes('CHIP')) return '策略'
  return '非策略'
}

export function buildOpoDistGroups(table, strategyTotal, nonStrategyTotal) {
  const rows = Array.isArray(table) ? table : []
  const stratRows = []
  const nonRows = []
  for (const row of rows) {
    if (opoStratGroup(row) === '非策略') nonRows.push(row)
    else stratRows.push(row)
  }
  const sumAmt = (list) => list.reduce((s, r) => s + Number(r.amount || 0), 0)
  const stratSum = Number(strategyTotal) || sumAmt(stratRows)
  const nonSum = Number(nonStrategyTotal) || sumAmt(nonRows)
  const total = stratSum + nonSum || sumAmt(rows)
  const pct = (part) => (total > 0 ? Math.round((part * 100) / total) : 0)
  return [
    { key: '策略', label: `策略 ${pct(stratSum)}%`, rows: stratRows },
    { key: '非策略', label: `非策略 ${pct(nonSum)}%`, rows: nonRows }
  ].filter((g) => g.rows.length > 0)
}
