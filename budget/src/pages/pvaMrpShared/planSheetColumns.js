/**
 * 与 Excel「项目」Sheet 第 14 行固定列顺序一致（A~T + U 类别）。
 * prop 对应 planSheetGrid API 字段名。
 */
export const PLAN_SHEET_FIXED_COLUMNS = [
  { prop: 'dept', label: '部门', width: 72, narrow: true },
  { prop: 'rate', label: '速率', width: 76, narrow: true },
  { prop: 'pc', label: '量产PC', width: 92, narrow: true },
  { prop: 'project_code', label: '项目号', width: 84, narrow: true },
  { prop: 'rd_zh_pc', label: 'RD/智禾 PC', width: 112, narrow: true },
  { prop: 'sm_mm', label: 'SM/MM', width: 72, narrow: true },
  { prop: 'platform', label: '平台', width: 72, narrow: true },
  { prop: 'major_model', label: '大机种', width: 88 },
  { prop: 'model_dp_mrp', label: '机种-DP/MRP', width: 120 },
  { prop: 'customer', label: '客户', width: 90 },
  { prop: 'config', label: '配置', width: 100 },
  { prop: 'last_month_open_wo', label: '上月未开工单', width: 104 },
  { prop: 'wip_module_output', label: 'WIP(换算成模块产出)', width: 140 },
  { prop: 'module_stock', label: 'Module 库存', width: 96 },
  { prop: 'vim_stock', label: 'VIM库存', width: 88 },
  { prop: 'open_sales_po', label: '未清销售PO', width: 96 },
  { prop: 'total_yield', label: 'Total良率', width: 88 },
  { prop: 'total_cycle', label: '总生产周期', width: 96 },
  { prop: 'pic_version', label: 'PIC版本', width: 80, narrow: true },
  { prop: 'multiplier', label: '倍数', width: 64, narrow: true }
]

export const PLAN_SHEET_METRIC_COLUMN = {
  prop: 'metric',
  label: '类别',
  width: 148,
  narrow: true
}

/** 制程参数宽表：固定列 + 周次横向展开（与计划输入同一套组件）。 */
export const ROUTING_SHEET_FIXED_COLUMNS = [
  { prop: 'machine_model', label: '机种', width: 190 },
  { prop: 'project_name', label: '项目名称', width: 190 },
  { prop: 'project_code', label: '项目代码', width: 110 },
  { prop: 'pc', label: '负责PC', width: 88 },
  { prop: 'main_process', label: '大制程', width: 96 },
  { prop: 'prev_process', label: '下阶制程', width: 96 },
  { prop: 'process_end_part', label: '制程端/PCBA料号', width: 170 },
  { prop: 'process_plant', label: '厂别', width: 72 },
  { prop: 'cycle_weeks', label: '制程周期', width: 88 }
]

/** 制程页不需要额外的类别列（制程端已在固定列里）。 */
export const ROUTING_SHEET_METRIC_COLUMN = null

/** 制程页只合并这三列；制程相关列每行都不同，不能合并。 */
export const ROUTING_SHEET_MERGE_PROPS = ['machine_model', 'project_name', 'project_code', 'pc']