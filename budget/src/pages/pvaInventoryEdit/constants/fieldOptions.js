export const SHARED_TYPE_OPTIONS = ['公用', '专用']

export const CONSUME_RULE_OPTIONS = ['正常消耗', '缓慢消耗', '无法消耗']

export function isSelectColumnField(field) {
  return field === 'SharedType' || field === 'ConsumeRule'
}

export function optionsForField(field) {
  if (field === 'SharedType') return SHARED_TYPE_OPTIONS
  if (field === 'ConsumeRule') return CONSUME_RULE_OPTIONS
  return []
}
