export const CONSUME_RULE_OPTIONS = ['正常消耗', '缓慢消耗', '无法消耗']

/** 防呆：处理建议=继续使用 时，消耗规则不允许「无法消耗」 */
export const ADVICE_KEEP_USING = '继续使用'
export const RULE_CANNOT_CONSUME = '无法消耗'

export const ADVICE_OPTIONS = [
  ADVICE_KEEP_USING,
  '待报废',
  '待核实',
  '二供验证',
  '待处理',
  'ECN报废',
  '已转/已用'
]

export const MATERIAL_BELONG_OPTIONS = ['BOM内', '组件', '成品', 'BOM外', 'EVB']

export const SHARED_TYPE_OPTIONS = ['专用', '公用', '二供', '辅耗材']

const SELECT_FIELDS = new Set([
  'ConsumeRule',
  'Advice',
  'MaterialBelong',
  'SharedType'
])

export function isSelectColumnField(field) {
  return SELECT_FIELDS.has(field)
}

export function optionsForField(field) {
  if (field === 'ConsumeRule') return CONSUME_RULE_OPTIONS
  if (field === 'Advice') return ADVICE_OPTIONS
  if (field === 'MaterialBelong') return MATERIAL_BELONG_OPTIONS
  if (field === 'SharedType') return SHARED_TYPE_OPTIONS
  return []
}

/** 处理建议=继续使用 且 消耗规则=无法消耗 → 自相矛盾 */
export function isAdviceRuleConflict(advice, consumeRule) {
  return String(advice == null ? '' : advice).trim() === ADVICE_KEEP_USING
    && String(consumeRule == null ? '' : consumeRule).trim() === RULE_CANNOT_CONSUME
}

function mergedAdviceRule(row, changedFieldsOf) {
  const changed = (changedFieldsOf && changedFieldsOf(row)) || {}
  const advice = changed.Advice != null ? changed.Advice : row.Advice
  const rule = changed.ConsumeRule != null ? changed.ConsumeRule : row.ConsumeRule
  return {
    advice: String(advice == null ? '' : advice).trim(),
    rule: String(rule == null ? '' : rule).trim()
  }
}

/** 本次改出来的矛盾：库内（_baseline）不是矛盾，合并后变成矛盾。 */
export function findIntroducedAdviceRuleConflicts(rows, changedFieldsOf) {
  const out = []
  ;(rows || []).forEach((row) => {
    const { advice, rule } = mergedAdviceRule(row, changedFieldsOf)
    if (!isAdviceRuleConflict(advice, rule)) return
    const base = row._baseline || {}
    if (isAdviceRuleConflict(base.Advice, base.ConsumeRule)) return
    out.push({
      label: String(row.MaterialNo == null ? '' : row.MaterialNo).trim(),
      advice,
      rule
    })
  })
  return out
}

/**
 * 库内历史矛盾仍未改正：baseline 已是矛盾，界面合并后仍是矛盾。
 * 须在本次提交中全部改正后才能提交。
 */
export function findLegacyUnfixedAdviceRuleConflicts(rows, changedFieldsOf) {
  const out = []
  ;(rows || []).forEach((row) => {
    const base = row._baseline || {}
    if (!isAdviceRuleConflict(base.Advice, base.ConsumeRule)) return
    const { advice, rule } = mergedAdviceRule(row, changedFieldsOf)
    if (!isAdviceRuleConflict(advice, rule)) return
    out.push({
      label: String(row.MaterialNo == null ? '' : row.MaterialNo).trim(),
      advice,
      rule
    })
  })
  return out
}
