/** 各查询页默认列（API 返回 * 时按此顺序展示主要字段） */
export const INPUT_QUERY_COLUMNS = {
  plan: [
    { prop: 'project_code', label: '项目号', width: 100 },
    { prop: 'dept', label: '部门', width: 72 },
    { prop: 'pc', label: '量产PC', width: 80 },
    { prop: 'major_model', label: '大机种', width: 88 },
    { prop: 'model_dp_mrp', label: '机种-DP/MRP', minWidth: 120 },
    { prop: 'customer', label: '客户', width: 90 },
    { prop: 'platform', label: '平台', width: 72 },
    { prop: 'rd_zh_pc', label: 'RD/智禾 PC', width: 96 },
    { prop: 'sales_forecast_plant', label: '销售预测厂区', width: 100 },
    { prop: 'metric', label: '指标', minWidth: 130 },
    { prop: 'time_label', label: '时间', width: 88 },
    { prop: 'bucket_start', label: '周次', width: 100 },
    { prop: 'value_raw', label: '原始值', width: 96 },
    { prop: 'plan_qty', label: '数量', width: 88, cell: 'num' },
    { prop: 'config', label: '配置', minWidth: 100 },
    { prop: 'multiplier', label: '倍数', width: 64 },
    { prop: 'file_id', label: '文件ID', width: 88 },
    { prop: 'upload_batch', label: '批次', width: 100 }
  ],
  stock_opo: [
    { prop: 'plant', label: '工厂', width: 70 },
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'version', label: '版次', width: 60 },
    { prop: 'material_desc', label: '物料描述', minWidth: 180 },
    { prop: 'machine_model', label: '机种', width: 80 },
    { prop: 'storage_location', label: '库位', width: 90 },
    { prop: 'location_desc', label: '库位描述', minWidth: 150 },
    { prop: 'mes_qc_qty', label: 'MES质检库存', width: 110, cell: 'num' },
    { prop: 'stock_qty', label: '库存数量', width: 100, cell: 'num' },
    { prop: 'reserved_qty', label: '预留数量', width: 100, cell: 'num' },
    { prop: 'stock_summary', label: '库存汇总', width: 100, cell: 'num' },
    { prop: 'intercompany_open_qty', label: '在外订单-公司间', width: 120, cell: 'num' },
    { prop: 'prpo_pending_qty', label: '审核中的PRPO', width: 110, cell: 'num' },
    { prop: 'rd_opr_qty', label: 'RD OPR', width: 90, cell: 'num' },
    { prop: 'po_executing_qty', label: '执行中的PO', width: 100, cell: 'num' },
    { prop: 'unit_price', label: '单价', width: 80, cell: 'num' },
    { prop: 'shipped_qty', label: '已发货数量', width: 100, cell: 'num' },
    { prop: 'in_transit_qty', label: '在途数量', width: 100, cell: 'num' },
    { prop: 'so_open_qty', label: 'SO未清', width: 90, cell: 'num' }
  ],
  routing: [
    { prop: 'project_code', label: '项目代码', width: 110 },
    { prop: 'project_name', label: '项目名称', minWidth: 120 },
    { prop: 'machine_model', label: '机种', width: 90 },
    { prop: 'prev_process', label: '上阶制程', width: 100 },
    { prop: 'main_process', label: '大制程', width: 100 },
    { prop: 'process_end_part', label: '制程端料号', width: 120 },
    { prop: 'process_plant', label: '厂别', width: 72 },
    { prop: 'cycle_weeks', label: '周期(周)', width: 90 },
    { prop: 'pc', label: '负责PC', width: 90 }
  ]
}

export const QUERY_COLUMNS = {
  result: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'description', label: '描述', minWidth: 160 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'gap_qty', label: '缺口', width: 90, cell: 'gap' },
    { prop: 'gross_req_qty', label: '毛需求', width: 90 },
    { prop: 'supply_qty', label: '供给', width: 90 },
    { prop: 'project_code', label: '项目', width: 100 },
    { prop: 'action_type', label: '动作', width: 70 },
    { prop: 'exception_code', label: '异常', width: 80 }
  ],
  demand: [
    { prop: 'demand_no', label: '需求号', width: 150 },
    { prop: 'material_no', label: '物料/制程端', width: 170 },
    { prop: 'requirement_date', label: '需求日期', width: 110 },
    { prop: 'level', label: '层级', width: 60 },
    { prop: 'demand_type', label: '类型', width: 90, cell: 'tag' },
    { prop: 'demand_qty', label: '数量', width: 90, cell: 'num' },
    { prop: 'project_code', label: '项目', width: 100 },
    { prop: 'parent_material_no', label: '父阶/父件', width: 120 }
  ],
  supply: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'supply_type', label: '来源', width: 100 },
    { prop: 'supply_qty', label: '数量', width: 90 },
    { prop: 'available_qty', label: '可用', width: 90 },
    { prop: 'source_ref', label: '引用', minWidth: 120 }
  ],
  netting: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'opening_inventory', label: '期初', width: 80 },
    { prop: 'gross_req_qty', label: '毛需求', width: 90 },
    { prop: 'supply_qty', label: '供给', width: 90 },
    { prop: 'net_req_qty', label: '净需求', width: 90 },
    { prop: 'shortage_qty', label: '缺口', width: 90, cell: 'gap' },
    { prop: 'planned_order_qty', label: '计划订单', width: 100 }
  ],
  exception: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'exception_code', label: '类型', width: 110, cell: 'tag' },
    { prop: 'severity', label: '严重度', width: 80 },
    { prop: 'message', label: '说明', minWidth: 280 }
  ],
  purchase: [
    { prop: 'suggestion_no', label: '单号', width: 130 },
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'suggest_qty', label: '建议量', width: 90 },
    { prop: 'suggest_week', label: '下单周', width: 110 },
    { prop: 'required_week', label: '到料周', width: 110 },
    { prop: 'status', label: '状态', width: 90 },
    { prop: 'description', label: '描述', minWidth: 140 }
  ],
  production: [
    { prop: 'suggestion_no', label: '单号', width: 130 },
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'suggest_qty', label: '建议量', width: 90 },
    { prop: 'start_week', label: '开工周', width: 110 },
    { prop: 'due_week', label: '完工周', width: 110 },
    { prop: 'status', label: '状态', width: 90 },
    { prop: 'description', label: '描述', minWidth: 140 }
  ]
}