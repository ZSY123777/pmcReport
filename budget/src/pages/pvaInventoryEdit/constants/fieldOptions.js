export const CONSUME_RULE_OPTIONS = ['正常消耗', '缓慢消耗', '无法消耗']

export const ADVICE_OPTIONS = [
  '继续使用',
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
