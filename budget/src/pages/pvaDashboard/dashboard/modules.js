export const FOCUS_THRESHOLD = 0.56

export const DASHBOARD_MODULES = [
  { id: 'consume', label: '消耗结构', color: '#e05460', shape: 'ring', dock: 'left', chartKey: 'consumePie' },
  { id: 'top', label: 'TOP10', color: '#1488c4', shape: 'bars', dock: 'right', chartKey: 'topBar' },
  { id: 'group', label: '产品组', color: '#1aa3d8', shape: 'stack', dock: 'wide', chartKey: 'groupBar' },
  { id: 'budget', label: '预算', color: '#d4a017', shape: 'gauge', dock: 'side', chartKey: 'budgetBar' },
  { id: 'stockForm', label: '库存形态', color: '#22b87a', shape: 'stack', dock: 'stock', chartKey: 'stockFormBar' },
  { id: 'month', label: '物耗', color: '#7c5ce7', shape: 'wave', dock: 'mid', chartKey: 'monthLine' },
  { id: 'fee', label: '费用', color: '#d44890', shape: 'rose', dock: 'fee', chartKey: 'feePie' }
]

export const MODULE_TITLES = {
  kpi: '价值合计（库存 + WIP + OPO）',
  consume: '库存消耗结构 · 百万元',
  top: '项目价值 TOP10 · 百万元',
  group: '产品组价值结构 · 库存 / WIP / OPO · 百万元',
  budget: '预算使用率',
  stockForm: '库存形态 · 原材料 / 半成品 / 成品',
  month: '物耗月度（已扣除工单预估待产出）· 百万元',
  fee: '费用类'
}

export function pickFrontModule(depths) {
  let best = ''
  let bestD = -1
  DASHBOARD_MODULES.forEach((m) => {
    const d = depths[m.id] ?? 0
    if (d > bestD) {
      bestD = d
      best = m.id
    }
  })
  return { id: best, depth: Math.max(0, bestD) }
}
