export const CANCEL_FLAG_OPTIONS = ['是', '否']

export function isSelectColumnField(field) {
  return field === 'CancelFlag'
}

export function optionsForField(field) {
  if (field === 'CancelFlag') return CANCEL_FLAG_OPTIONS
  return []
}
