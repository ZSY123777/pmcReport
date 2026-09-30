export const CONSUME_RULE_OPTIONS = ['正常消耗', '缓慢消耗', '无法消耗']

export function isSelectColumnField(field) {
  return field === 'ConsumeRule'
}

export function optionsForField(field) {
  if (field === 'ConsumeRule') return CONSUME_RULE_OPTIONS
  return []
}
