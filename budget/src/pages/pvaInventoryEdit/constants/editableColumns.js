/** 与后端 PvaInventoryEditService.DISPLAY 第三列一致，用于黄色列标识（与是否可写权限无关） */
export const EDITABLE_COLUMN_FIELDS = [
  'ProjectName',
  'MaterialBelong',
  'Advice',
  'SharedType',
  'Remark',
  'ConsumeRule',
  'ConsumeRemark'
]

export function isEditableColumnField(field) {
  return EDITABLE_COLUMN_FIELDS.includes(field)
}
