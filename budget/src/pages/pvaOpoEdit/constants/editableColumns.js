export const EDITABLE_COLUMN_FIELDS = [
  'ProjectName',
  'CancelFlag',
  'McRemark',
  'PurchaseReply'
]

export function isEditableColumnField(field) {
  return EDITABLE_COLUMN_FIELDS.includes(field)
}
