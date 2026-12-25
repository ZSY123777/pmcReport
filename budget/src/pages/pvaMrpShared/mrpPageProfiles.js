/** 各 MRP 页视觉与信息架构（功能不同，不完全套同一模板） */

export const INPUT_PROFILES = {
  plan: {
    variant: 'plan',
    eyebrow: '计划输入',
    exportName: '投产计划输入',
    tableTitle: '产销计划宽表',
    lead: '左侧是项目固定列和指标，右侧是周次。周次按每月四段切分。',
    showPlanUpload: true,
    kpiMode: 'plan',
    showItemType: false,
    planSheetLayout: true,
    showPlant: false
  },
  stock_opo: {
    variant: 'stock',
    eyebrow: '基础数据 · 库存',
    exportName: '库存与在途',
    tableTitle: '库存 / 在途明细',
    lead: '库存汇总与在途 OPO 合并口径；物料号为空的合计行已在导入时剔除。',
    kpiMode: 'stock',
    showItemType: false,
    showPlant: true,
    showBaseUpload: true,
    uploadView: 'stock_opo',
    uploadTitle: '导入库存与在途'
  },
  routing: {
    variant: 'routing',
    eyebrow: '基础数据 · 制程',
    exportName: '制程参数',
    tableTitle: '制程链路',
    lead: '制程链路、周期（周）与良率；PC 按项目维护，决定 MRP 提前期展开。',
    kpiMode: 'routing',
    showItemType: false,
    showPlant: false,
    showPcFilter: true,
    showBaseUpload: true,
    uploadView: 'routing',
    uploadTitle: '导入制程参数',
    planSheetLayout: true,
    showPlant: false
  }
}

export const QUERY_PROFILES = {
  result: {
    variant: 'result',
    eyebrow: '缺口与结果',
    exportName: 'MRP运算结果',
    tableTitle: '缺口清单',
    lead: '按批次查看物料周度缺口与建议动作；默认可只看有缺口的行。',
    kpiCols: 4,
    kpiMode: 'gap',
    showProject: true,
    showGapOnly: true,
    showRunDialog: true,
    ledger: false
  },
  demand: {
    variant: 'demand',
    eyebrow: '需求与供给',
    exportName: 'MRP需求明细',
    tableTitle: '展开需求',
    lead: '计划输入按版本与制程参数展开的成品/制程粗需求，含日期、层级和父阶。',
    kpiCols: 3,
    kpiMode: 'demand',
    showProject: true,
    showGapOnly: false,
    showRunDialog: true,
    ledger: false
  },
  supply: {
    variant: 'supply',
    eyebrow: '需求与供给',
    exportName: 'MRP供给明细',
    tableTitle: '可用供给',
    lead: '运算批次内参与扣减的库存快照与在途供给。',
    kpiCols: 3,
    kpiMode: 'supply',
    showProject: false,
    showGapOnly: false,
    showRunDialog: true,
    ledger: false
  },
  netting: {
    variant: 'netting',
    eyebrow: '需求与供给 · 扣减',
    exportName: '净需求扣减',
    tableTitle: '滚动扣减台账',
    lead: '期初库存 → 毛需求 → 供给 → 净需求/缺口，按物料按周滚动。',
    kpiCols: 4,
    kpiMode: 'netting',
    showProject: false,
    showGapOnly: false,
    showRunDialog: true,
    ledger: true
  },
  exception: {
    variant: 'exception',
    eyebrow: '建议与例外',
    exportName: 'MRP例外',
    tableTitle: '待处理例外',
    lead: '缺 BOM、需求逾期等需人工处理的例外清单。',
    kpiCols: 3,
    kpiMode: 'exception',
    showProject: false,
    showGapOnly: false,
    showRunDialog: false,
    ledger: false
  },
  purchase: {
    variant: 'purchase',
    eyebrow: '采购建议',
    exportName: '采购建议',
    tableTitle: '建议采购单',
    lead: '外购件缺口对应的建议下单量与到料周次。',
    kpiCols: 3,
    kpiMode: 'suggest',
    showProject: false,
    showGapOnly: false,
    showRunDialog: false,
    ledger: false
  },
  production: {
    variant: 'production',
    eyebrow: '生产建议',
    exportName: '生产建议',
    tableTitle: '建议投产',
    lead: '自制件缺口对应的建议投产量与开工/完工周次。',
    kpiCols: 3,
    kpiMode: 'suggest',
    showProject: false,
    showGapOnly: false,
    showRunDialog: false,
    ledger: false
  }
}

export function inputProfile(view) {
  return INPUT_PROFILES[view] || INPUT_PROFILES.plan
}

export function queryProfile(view) {
  return QUERY_PROFILES[view] || QUERY_PROFILES.result
}