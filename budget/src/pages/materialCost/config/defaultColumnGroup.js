/** 月度物耗内置列分组 ID */
export const MATERIAL_COST_GROUP_ALL = 'all'
export const MATERIAL_COST_DEFAULT_GROUP_ID = 'default'

export const MATERIAL_COST_DEFAULT_GROUP_META = {
  id: MATERIAL_COST_DEFAULT_GROUP_ID,
  name: '默认分组',
  description: '产品组、项目清单、预算使用率、年度预算及物耗/库存合计',
  builtin: true
}

export const MATERIAL_COST_GROUP_ALL_META = {
  id: MATERIAL_COST_GROUP_ALL,
  name: '全部列',
  description: '按 Excel 导入表头顺序显示全部列',
  builtin: true
}

/** 内置列分组 ID（固定排在最前，不可删除） */
export const MATERIAL_COST_BUILTIN_GROUP_IDS = new Set([
  MATERIAL_COST_DEFAULT_GROUP_ID,
  MATERIAL_COST_GROUP_ALL
])

export const isMaterialCostBuiltinGroup = (group) => {
  if (!group) return false
  if (group.builtin) return true
  return MATERIAL_COST_BUILTIN_GROUP_IDS.has(group.id)
}

/**
 * 默认分组列匹配规则（按展示顺序）。
 * 每条规则先全名匹配（exactNames / exactTest），找不到再模糊匹配（fuzzyTest）。
 */
/** 归一化列名（折叠空白/换行，便于匹配） */
export const normalizeMaterialCostHeaderName = (name) => {
  return String(name ?? '').replace(/^\[|\]$/g, '').replace(/\s+/g, ' ').trim()
}

export const compactMaterialCostHeaderName = (name) => {
  return normalizeMaterialCostHeaderName(name).replace(/\s/g, '')
}

/** 全名匹配（归一化后相等，或去空白后相等） */
export const isExactMaterialCostHeader = (norm, exactNames = []) => {
  const n = normalizeMaterialCostHeaderName(norm)
  const c = compactMaterialCostHeaderName(norm)
  return exactNames.some((name) => {
    const exact = normalizeMaterialCostHeaderName(name)
    const exactCompact = compactMaterialCostHeaderName(name)
    return n === exact || c === exactCompact
  })
}

export const isMaterialCostDefaultGroupMatcherHit = (matcher, pass, norm, prop, ctx) => {
  if (pass === 'exact') {
    if (typeof matcher.exactTest === 'function') {
      return matcher.exactTest(norm, prop, ctx)
    }
    if (matcher.exactNames?.length) {
      return isExactMaterialCostHeader(norm, matcher.exactNames)
    }
    return false
  }
  if (pass === 'fuzzy') {
    const fn = matcher.fuzzyTest || matcher.test
    return fn ? fn(norm, prop, ctx) : false
  }
  return false
}

export const isMaterialCostWipColumn = (norm) => {
  const compact = normalizeMaterialCostHeaderName(norm).replace(/\s/g, '')
  if (!compact || compact.includes('价值合计')) return false
  const upper = compact.toUpperCase()
  return upper.startsWith('WIP') || (upper.includes('WIP') && (norm.includes('价值') || norm.includes('总')))
}

export const isMaterialCostOpoColumn = (norm) => {
  const compact = normalizeMaterialCostHeaderName(norm).replace(/\s/g, '')
  if (!compact || compact.includes('价值合计')) return false
  const upper = compact.toUpperCase()
  return upper.startsWith('OPO') || upper.startsWith('OP0') ||
    (upper.includes('OPO') && (norm.includes('价值') || norm.includes('总')))
}

/** 项目清单列（长文本，默认分组排在产品组之后） */
export const isMaterialCostProjectListColumn = (norm) => {
  const compact = normalizeMaterialCostHeaderName(norm).replace(/\s/g, '')
  return !!compact && compact.includes('项目清单')
}

export const isMaterialCostInventoryValueSummaryColumn = (norm) => {
  if (/^费用类/.test(norm)) return false
  if (norm.includes('物耗财务') || norm.includes('物耗内部')) return false
  if (norm === '库存总价值' || norm.includes('库存总价值')) return false
  return norm.includes('价值合计')
}

/** 可见列少于该值时，按列名长度自动计算列宽 */
export const MATERIAL_COST_AUTO_WIDTH_COLUMN_THRESHOLD = 15

/** 普通列宽：最小 / 最大（列名过长时封顶，配合 show-overflow-tooltip） */
export const MATERIAL_COST_COLUMN_MIN_WIDTH = 80
export const MATERIAL_COST_COLUMN_MAX_WIDTH = 168

/** 项目清单列宽上限（按表头计算后再乘 2） */
export const MATERIAL_COST_PROJECT_LIST_MAX_WIDTH = 220

/** 产品组列宽：最小 / 最大（按表头与分组名称内容计算） */
export const MATERIAL_COST_PRODUCT_GROUP_MIN_WIDTH = 118
export const MATERIAL_COST_PRODUCT_GROUP_MAX_WIDTH = 168

/** 按列名长度计算列宽（带上限，避免表头过长撑太宽） */
export const calcMaterialCostColumnWidthByLabel = (label, {
  min = MATERIAL_COST_COLUMN_MIN_WIDTH,
  max = MATERIAL_COST_COLUMN_MAX_WIDTH,
  padding = 44,
  charWidth = 13
} = {}) => {
  const text = normalizeMaterialCostHeaderName(label)
  if (!text) return min
  return Math.max(min, Math.min(max, text.length * charWidth + padding))
}

/** Excel 第 1 行分组表头缺失时的兜底标签（库存总价值 / WIP / OPO） */
export const MATERIAL_COST_INVENTORY_WIP_OPO_PARENT_LABEL = '价值合计（库存+WIP+OPO）'

export const MATERIAL_COST_DEFAULT_GROUP_MATCHERS = [
  {
    key: 'productGroup',
    exactNames: ['产品组'],
    fuzzyTest: (norm, prop, ctx) => ctx.isProductGroupHeader(prop)
  },
  {
    key: 'projectList',
    exactNames: ['项目清单'],
    fuzzyTest: (norm) => isMaterialCostProjectListColumn(norm)
  },
  {
    key: 'budgetUsage',
    exactNames: ['预算使用率', '预算百分比'],
    fuzzyTest: (norm, prop, ctx) => ctx.isBudgetUsageColumn(prop)
  },
  {
    key: 'yearBudget',
    exactTest: (norm, prop, ctx) => {
      if (ctx.isBudgetUsageColumn(prop)) return false
      return /^\d{4}预算$/.test(compactMaterialCostHeaderName(norm))
    },
    fuzzyTest: (norm, prop, ctx) => {
      if (ctx.isBudgetUsageColumn(prop)) return false
      const compact = compactMaterialCostHeaderName(norm)
      return /^\d{4}/.test(compact) && norm.includes('预算') && !norm.includes('使用率') && !norm.includes('百分比')
    }
  },
  {
    key: 'materialFinanceTotal',
    exactNames: ['物耗财务-合计', '物耗财务合计'],
    fuzzyTest: (norm) => norm.includes('物耗财务') && norm.includes('合计')
  },
  {
    key: 'productionDelivery',
    exactNames: ['生产交付类', '生产交付类 (EO/CR/CO/RO)'],
    fuzzyTest: (norm) => norm.includes('生产交付类')
  },
  {
    key: 'expenseCategoryTotal',
    exactNames: ['费用类-合计', '费用类合计'],
    fuzzyTest: (norm) => /^费用类/.test(norm) && norm.includes('合计')
  },
  {
    key: 'materialInternalTotal',
    exactNames: ['物耗内部-合计', '物耗内部合计'],
    fuzzyTest: (norm) => norm.includes('物耗内部') && norm.includes('合计')
  },
  {
    key: 'inventoryValueTotal',
    exactNames: [MATERIAL_COST_INVENTORY_WIP_OPO_PARENT_LABEL],
    fuzzyTest: (norm) => isMaterialCostInventoryValueSummaryColumn(norm)
  },
  {
    key: 'inventoryTotalValue',
    exactNames: ['库存总价值'],
    fuzzyTest: (norm) => norm.includes('库存总价值')
  },
  {
    key: 'wipTotal',
    exactNames: ['WIP价值'],
    fuzzyTest: (norm) => isMaterialCostWipColumn(norm)
  },
  {
    key: 'opoTotal',
    exactNames: ['OPO价值', 'OP0价值'],
    fuzzyTest: (norm) => isMaterialCostOpoColumn(norm)
  }
]
