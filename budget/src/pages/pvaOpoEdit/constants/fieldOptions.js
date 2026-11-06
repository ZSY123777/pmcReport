export const CANCEL_FLAG_OPTIONS = ['无法取消', '否', 'Hold', '取消尾单']

export function isSelectColumnField(field) {
  return field === 'CancelFlag'
}

export function optionsForField(field) {
  if (field === 'CancelFlag') return CANCEL_FLAG_OPTIONS
  return []
}
