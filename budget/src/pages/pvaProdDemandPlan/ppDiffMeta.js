/** 投产明细差异表项目列（与后端 PpProdDetailDiffMeta 一致，不再随 API 重复下发）。 */
export const PP_DIFF_META_FIELDS = [
  { key: 'PC', label: 'PC', numeric: false },
  { key: 'ProductFamily', label: '产品组', numeric: false },
  { key: 'PM', label: 'PM', numeric: false },
  { key: 'ProjectName', label: '项目名称', numeric: false },
  { key: 'ProjectCode', label: '项目代码', numeric: false },
  { key: 'BatchQty', label: '厂区', numeric: true },
  { key: 'LineType', label: '线别', numeric: false },
  { key: 'ProcessStage', label: '制程', numeric: false },
  { key: 'ProcessSub', label: '制程周期', numeric: false },
  { key: 'PriorityLevel', label: '优先级', numeric: false },
  { key: 'Item', label: 'Item', numeric: false }
]
