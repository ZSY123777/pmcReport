/** OutTH 导出 xlsx 可选工作表 */
export const EXPORT_SHEET_OPTIONS = [
  { key: 'form', label: '表单', desc: '进行中单据（待办 / 已外发），按月份筛选' },
  { key: 'formClosed', label: '已完结表单', desc: '结案单据，按月份筛选' },
  { key: 'material', label: '物料列表', desc: '未结案物料（含无表单）；出苏州日期按行；按月份筛选' },
  { key: 'materialClosed', label: '已完结物料列表', desc: '有表单且结案的物料；出苏州日期按行；按月份筛选' },
  { key: 'blocked', label: '暂时无法出口', desc: '料号维护清单（全量，不受月份影响）' },
  { key: 'customs', label: '报关资料', desc: '报关料号清单（全量，不受月份影响）' },
  { key: 'warehouse', label: '仓位', desc: '研发调拨仓清单（全量，按 SAP 库存地点排序）' }
]
