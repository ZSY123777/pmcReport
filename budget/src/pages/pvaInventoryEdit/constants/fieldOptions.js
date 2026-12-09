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

/**
 * 在待提交的行里找出「继续使用 + 无法消耗」的冲突。
 *
 * <p>只报「本次改出来的」：库里本来就是这种组合的行（历史数据）不拦，
 * 否则一次「提交全部」会被存量数据卡死。判断依据是 row._baseline（加载/保存时的库内值）。</p>
 *
 * @param {Array} rows 待提交行
 * @param {(row) => object} changedFieldsOf 取该行本次改动的字段
 * @returns {Array<{label: string, advice: string, rule: string}>}
 */
export function findAdviceRuleConflicts(rows, changedFieldsOf) {
  const out = []
  ;(rows || []).forEach((row) => {
    const changed = (changedFieldsOf && changedFieldsOf(row)) || {}
    const advice = changed.Advice != null ? changed.Advice : row.Advice
    const rule = changed.ConsumeRule != null ? changed.ConsumeRule : row.ConsumeRule
    if (!isAdviceRuleConflict(advice, rule)) return
    const base = row._baseline || {}
    if (isAdviceRuleConflict(base.Advice, base.ConsumeRule)) return
    out.push({
      label: String(row.MaterialNo == null ? '' : row.MaterialNo).trim(),
      advice: String(advice).trim(),
      rule: String(rule).trim()
    })
  })
  return out
}
