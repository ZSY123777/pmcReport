/** 各查询页默认列（API 返回 * 时按此顺序展示主要字段） */
export const QUERY_COLUMNS = {
  result: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'description', label: '描述', minWidth: 160 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'gap_qty', label: '缺口', width: 90 },
    { prop: 'gross_req_qty', label: '毛需求', width: 90 },
    { prop: 'supply_qty', label: '供给', width: 90 },
    { prop: 'project_code', label: '项目', width: 100 },
    { prop: 'action_type', label: '动作', width: 70 },
    { prop: 'exception_code', label: '异常', width: 80 }
  ],
  demand: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'level', label: '层级', width: 60 },
    { prop: 'demand_type', label: '类型', width: 90 },
    { prop: 'demand_qty', label: '数量', width: 90 },
    { prop: 'project_code', label: '项目', width: 100 },
    { prop: 'parent_material_no', label: '父件', width: 120 }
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
    { prop: 'shortage_qty', label: '缺口', width: 90 },
    { prop: 'planned_order_qty', label: '计划订单', width: 100 }
  ],
  exception: [
    { prop: 'material_no', label: '物料号', width: 120 },
    { prop: 'week_start', label: '周次', width: 110 },
    { prop: 'exception_code', label: '类型', width: 110 },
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