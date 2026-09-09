/** 分析汇总-PDM 列名。查询页与看板必须共用，禁止各写一套。 */

export const MONTH_DETAIL_COLS = [
  '物耗-1月 (已扣除工单预估待产出)',
  '物耗-2月 (已扣除工单预估待产出)',
  '物耗-3月 (已扣除工单预估待产出)',
  '物耗-4月 (已扣除工单预估待产出)',
  '物耗-5月 (已扣除工单预估待产出)',
  '物耗-6月 (已扣除工单预估待产出)',
  '物耗-7月 (已扣除工单预估待产出)',
  '物耗-8月 (已扣除工单预估待产出)',
  '物耗-9月 (已扣除工单预估待产出)',
  '物耗-10月 (已扣除工单预估待产出)',
  '物耗-11月 (已扣除工单预估待产出)',
  '物耗-12月 (已扣除工单预估待产出)'
]

export const FEE_ITEMS = [
  { key: '实验类（实验工单/快速验证/超快验证/一次性辅助料）', name: '实验类' },
  { key: 'DPA/PVT领料', name: 'DPA/PVT' },
  { key: 'ECX 报废', name: 'ECX 报废' },
  { key: 'MFG charge', name: 'MFG charge' },
  { key: 'WaferQual', name: 'WaferQual' },
  { key: '分/盘/开/搭/取/样品/外/外', name: '分盘开搭' },
  { key: '辅耗材', name: '辅耗材' },
  { key: '胶水', name: '胶水' },
  { key: '二供领料（器件中心二供）', name: '二供领料' }
]

export const FEE_TOTAL_CHILDREN = FEE_ITEMS.map((item) => item.key)

export const SPECIAL_TOTAL_CHILDREN = [
  'DPA/PVT领料',
  'ECX 报废',
  'MFG charge',
  'WaferQual',
  '分/盘/开/搭/取/样品/外/外',
  '辅耗材',
  '胶水',
  '二供领料（器件中心二供）',
  '暂估待产出'
]

export const ISSUE_TOTAL_CHILDREN = [
  '费用类-合计',
  ...FEE_TOTAL_CHILDREN,
  '账面值 生产类-待入库',
  '生产类-发料值',
  '生产类-发料',
  'SAP工单-发料',
  '生产类-暂估损失',
  '实验类-发料值'
]

export const STOCK_TOTAL_CHILDREN = [
  '原材料库存价值',
  '半成品库存价值',
  '成品库存价值'
]

export const VALUE_TOTAL_CHILDREN = [
  '库存总价值',
  'WIP价值',
  'OPO价值'
]

export const CONSUME_CHILDREN = [
  '库存 无法消耗',
  '库存 缓慢消耗',
  '库存 正常消耗'
]

export const COL_TOTAL = '价值合计 （库存+OPO+WIP）'
export const COL_STOCK = '库存总价值'
export const COL_WIP = 'WIP价值'
export const COL_OPO = 'OPO价值'
export const COL_RAW = '原材料库存价值'
export const COL_SEMI = '半成品库存价值'
export const COL_FIN = '成品库存价值'
export const COL_NONE = '库存 无法消耗'
export const COL_SLOW = '库存 缓慢消耗'
export const COL_NORMAL = '库存 正常消耗'
export const COL_BUDGET = '2026预算'
export const COL_USED = '物耗财务-合计'
export const COL_RATE = '预算使用率'
