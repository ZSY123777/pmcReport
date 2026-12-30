/** MRP 库存查询规则：与 MrpInvMergeService 保持一致。 */
export const MRP_INV_RULES_UPDATED = '2026-12-29'

export const mrpInvRulesSections = [
  {
    id: 'source',
    title: '原始数据从哪来',
    body: [
      '<strong>SAP数据源</strong>用系统已有的 SAP_INVENTORY 最新版本（ZPPR041 物料库存综合查询）。',
      '<strong>MES禁用数据源</strong>用公共表 BN_InventoryBlock（库存禁用上传）。',
      '<strong>库位归属</strong>用公共表 BN_LocationOwner：工厂+库位 → 部门（线边）和仓别归属（地点）。',
      '<strong>临时料号库存 / 临时料号PO / PIC OPO</strong>在「库存与在途」页分别上传，全表替换。'
    ]
  },
  {
    id: 'pn',
    title: '料号怎么对齐',
    body: [
      'SAP、MES 料号先做<strong>去尾缀</strong>：有 # 截到 # 前；否则按 V0 / x0 版次尾缀截断。',
      '临时料号 PO 若物料号为空，从物料描述取 # 或逗号前一段。',
      'PIC OPO 按导出「物料」原样匹配，不去掉 -N1 这类尾缀。',
      '查询行保留：有 RD / 湃矽 库存或在途、有禁用、或出现在三张上传表里的料号。'
    ]
  },
  {
    id: 'sum',
    title: '汇总列怎么算',
    body: [
      'MFG-库存 = SAP 线边 MFG 的库存汇总 − MFG 禁用库存。',
      'RD-总库存 = SAP 线边 RD 的库存汇总 − RD 禁用 + RD 已发货 + 临时料号库存。',
      'RD-执行中的PO = SAP 线边 RD 的执行中 PO + PIC OPO 仍要交货数量 + 临时料号 PO 未清数量。',
      '湃矽三列只取线边 = 湃矽。PR-Icord审批中取 SAP 线边 RD 的 RD OPR。',
      '禁用库存按 MES 数量汇总，线边同样来自库位归属。'
    ]
  },
  {
    id: 'site',
    title: '厂区与仓库列',
    body: [
      '厂区列按线边 + 地点汇总。苏州 RD 库存再减苏州 RD 禁用，并加上临时料号库存。',
      '仓库列按工厂 + 库位汇总 SAP 库存汇总，列顺序与库存数据模板 AO～CW 一致。',
      '仓库合计 = 各仓库列之和。库存差异、最后差异确认沿用模板公式：仓库合计 − RD总库存 − RD禁用 + 苏州待验 + 苏州已发货 + 临时料号库存。'
    ]
  }
]
