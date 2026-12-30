/**
 * 管理中心侧边菜单：默认结构 + 可持久化配置。
 *
 * 「结构」= 分组/子分组/菜单项的稳定 id 与功能字段（pageKey、path、type、hint 等），
 * 只放在本文件（默认结构 / 目录）。「系统与权限」可见性由角色 pageKey 控制。
 * 「配置」= 存到后端的覆盖项：分组增删、分组/子分组顺序、菜单项归属与顺序，
 *           以及各节点的重命名（title/label/desc）。
 *
 * 目录（MENU_DEFAULT）里的每一项用稳定 id 标识；目录项的功能字段始终取自目录，
 * 因此改名/挪组不会丢 pageKey/path/type/hint。
 * 可新增「自定义页面」：不在目录里，侧栏名和完整名称随配置一起保存。
 * 这类页面还没有功能代码，打开后显示「功能待开发」。
 * 目录里的菜单项本身不支持删除。
 */

/** 待开发占位菜单项：侧栏带「（待开发）」尾缀，点击进入功能待开发页。 */
function pendingMenuItem(id, desc, label) {
  const shortName = String(desc || '').replace(/（待开发）$/, '')
  return {
    id,
    pageKey: id,
    label: label || `${shortName}（功能待开发）`,
    desc: desc.includes('（待开发）') ? desc : `${desc}（待开发）`,
    path: `pending:${id}`,
    type: 'info',
    hint: '功能待开发',
    custom: true
  }
}

// —— 默认菜单（结构 + 功能字段 + 稳定 id）——
// 一级：PC / MC / 物料员 按岗位；另有「物料计划」「调拨仓」业务树（缺页用待开发占位）。
export const MENU_DEFAULT = [
  {
    id: 'pcPlan',
    title: 'PC｜生产计划',
    sections: [
      {
        id: 'pcOrder',
        title: '订单管理',
        items: [
          { id: 'order', pageKey: 'order', label: '订单管理', desc: 'Order', path: '/order', type: 'success' }
        ]
      },
      {
        id: 'pcProdPlan',
        title: '生产计划',
        items: [
          {
            id: 'pvaProdDemandPlan',
            pageKey: 'pvaProdDemandPlan',
            label: '投产需求汇总：按权限矩阵授权',
            desc: '投产需求汇总',
            path: '/pvaProdDemandPlan/',
            type: 'warning',
            hint: '可见性由权限矩阵 pvaProdDemandPlan 控制；上传/全量导出仍限维护账号'
          },
          {
            id: 'pvaProdDemandPlanPersonal',
            pageKey: 'pvaProdDemandPlanPersonal',
            label: '投产需求个人填写：PC 权限 · 计划输入与良率',
            desc: '投产需求个人填写',
            path: '/pvaProdDemandPlanPersonal/',
            type: 'warning',
            hint: '导出 .xlsm 宏提交；仅本人 PC 与关联项目良率'
          },
          { id: 'demandPlan', pageKey: 'demandPlan', label: '投产需求计划 · 产销表（线上）', desc: '产销表（线上）', path: '/demandPlan', type: 'warning' },
          { id: 'pvaOoExcel', pageKey: 'pvaOoExcel', label: '在线上传编辑：上传 Excel 后用 ONLYOFFICE 打开整本', desc: '在线上传编辑', path: '/pvaOoExcel/', type: 'primary', hint: '原样存档，整本在线改；保存经文档服务器写回' },
          { id: 'modelProdSales', pageKey: 'modelProdSales', label: '机种产销数据表 · 公式版/数据版', desc: '产销汇总', path: '/modelProdSales', type: 'danger', hint: '页面授权分「普通 / 管理」；管理可看全部并汇总' },
        ]
      },
      {
        id: 'pcModelMap',
        title: '机种维护',
        items: [
          {
            id: 'mpProjSapModel',
            pageKey: 'mpProjSapModel',
            label: '机种维护：上传 Excel，按版本查看',
            desc: '机种维护',
            path: '/mpProjSapModel/',
            type: 'primary',
            hint: '下载模板后按机种-PC、机种-MC、PC、MC 四列填写；版本在弹窗里看文件、上传人和上传时间'
          }
        ]
      },
      {
        id: 'pcWorkOrder',
        title: '工单管理',
        items: [
          { id: 'webFetch', pageKey: 'webFetch', label: '批量拉取 Pit Time / Outbound · 导出 Excel', desc: '工单统计批量', path: '/webFetch/', type: 'success', hint: 'Sub process 明细：Pit Time / Outbound' },
          { id: 'webFetch2', pageKey: 'webFetch2', label: '批量拉取 Process 制程汇总 · 导出 Excel', desc: '工单制程批量', path: '/webFetch2/', type: 'success', hint: 'Statistics 汇总行；首列工单号，支持多工单' }
        ]
      }
    ]
  },
  {
    id: 'mcControl',
    title: 'MC｜物料控制',
    sections: [
      {
        id: 'mcDemand',
        title: '物料需求管理',
        items: [
          { id: 'lplan', pageKey: 'lplan', label: '物料总需求', desc: '物料总需求', path: '/lplan', type: 'success' },
          { id: 'rdDemandShare', pageKey: 'rdDemandShare', label: 'RD需求汇总：共享目录 xlsx，按导入日留档', desc: 'RD需求共享', path: '/rdDemandShare/', type: 'primary', hint: '共享目录 xlsx 按文件大小变化入库，sheet 为标签' },
          { id: 'pvaDemandSummary', pageKey: 'pvaDemandSummary', label: 'RD需求汇总：上传 RD SMT 模版 / 全表替换', desc: 'RD需求汇总', path: '/pvaDemandSummary/', type: 'warning', hint: '页签「RD需求汇总」（兼容旧名「需求汇总」）；TRUNCATE 后全量导入' }
        ]
      },
      {
        id: 'mcShortage',
        title: '缺料管理',
        items: [
          { id: 'pvaBottleneckDetail', pageKey: 'pvaBottleneckDetail', label: '瓶颈明细：上传 Excel 原始表 / 按人替换 / 导出', desc: '瓶颈明细', path: '/pvaBottleneckDetail/', type: 'warning', hint: '上传投产计划、BOM 与分机种备注；主数据/库存/禁用/RD 从公共大表按 BOM 带出' },
          { id: 'pvaInventoryBlockUpload', pageKey: 'pvaInventoryBlockUpload', label: '库存禁用：上传全量并在线查询', desc: '库存禁用', path: '/pvaInventoryBlockUpload/', type: 'primary', hint: 'WMS禁用合并一人传全量；可按料号/工厂查询并导出' },
          { id: 'pvaArrivalPlanSheet', pageKey: 'pvaArrivalPlanSheet', label: 'TOP7到料计划（飞书版）：飞书在线表按采购锁定筛选', desc: 'TOP7到料计划（飞书版）', path: '/pvaArrivalPlanSheet/', type: 'success', hint: 'RD瓶颈（汇总）在线编辑；每人只看自己 C 列=本人 的行' },
          { id: 'pvaArrivalPlanArchive', pageKey: 'pvaArrivalPlanArchive', label: 'TOP7瓶颈明细汇总：上传 Excel 留档 / 按采购释放可见行', desc: 'TOP7瓶颈明细汇总', path: '/pvaArrivalPlanArchive/', type: 'primary', hint: '每次上传原样存档（样式公式全保留）；表链接不变，无需重新授权；采购只看到自己 C 列的行' },
          // 数据清洗：走权限矩阵。只有被授权 pvaDataClean 页面的账号才能看到入口、才能上传。
          { id: 'pvaDataClean', pageKey: 'pvaDataClean', label: '数据清洗：公式断链转纯值 / 样式保留 / 下载', desc: '数据清洗', path: '/pvaDataClean/', type: 'success', hint: 'xlsx/xlsm：除 PIC需求 外公式转值；RD 表首次仅清洗、第二次起出光学投产汇总变更；大文件多核加速；权限矩阵授权；保留 30 天' },
          { id: 'pvaArrivalPlanMine', pageKey: 'pvaArrivalPlanMine', label: 'TOP7瓶颈到料计划：打开即见本人的 Excel 内容', desc: 'TOP7瓶颈到料计划', path: '/pvaArrivalPlanMine/', type: 'primary', hint: '采购专用入口；按飞书登录名自动匹配采购列，各看各自的，无需专属链接；支持在线改与导出/导入回流' },
          { id: 'pvaArrivalPlanMc', pageKey: 'pvaArrivalPlanMc', label: 'TOP7瓶颈明细MC填写：基表只读，贴自己的行/导入 sheet', desc: 'TOP7瓶颈明细MC填写', path: '/pvaArrivalPlanMc/', type: 'primary', hint: 'MC 专用入口；共享最新上传总表的「RD瓶颈（汇总)」，只能改自己贴的行和自己导入的 sheet；互不冲突，保存秒级合并' },
          { id: 'bottleneck', pageKey: 'bottleneck', label: '6.24 集成数据（公式版）', desc: '瓶颈集成', path: '/bottleneck', type: 'danger' }
        ]
      },
      {
        id: 'mcProcurement',
        title: '采购跟催',
        items: [
          { id: 'arrivePlanFill', pageKey: 'arrivePlanFill', label: '按项目成套拆分并展开到料计划', desc: '到料计划展开', path: '/arrivePlanFill/', type: 'success', hint: '整/非整拆分；窄表按成套展开料号与周值（空替代组补 AA）' },
          { id: 'pvaOpoEdit', pageKey: 'pvaOpoEdit', label: 'OPO 明细：MC/PC 维护 / 导出 Excel 提交', desc: 'OPO明细', path: '/pvaOpoEdit/', type: 'warning', hint: '项目、是否取消、备注、采购回复；含 PC 列' }
        ]
      },
      {
        id: 'mcException',
        title: '物料异常管理',
        items: [
          { id: 'bomCalc', pageKey: 'bomCalc', label: '替代料梳理脚本', desc: '替代组分组', path: '/bomCalc', type: 'info' },
          { id: 'gapSwap', pageKey: 'gapSwap', label: '导入 Excel 对调', desc: 'GAP Swap', path: '/gapSwap', type: 'success' },
          { id: 'allocate', pageKey: 'allocate', label: '瓶颈删除 T 周脚本', desc: 'Allocate', path: '/allocate', type: 'danger' }
        ]
      },
      {
        id: 'mcReport',
        title: '物控报表',
        items: [
          { id: 'materialStockExport', pageKey: 'materialStockExport', label: '材料库存导出', desc: '材料库存', path: '/materialStockExport/', type: 'primary', hint: 'FLUX 材料库存按天快照解析与查询' },
          { id: 'materialCost', pageKey: 'materialCost', label: '月度物料成本', desc: '月度物耗', path: '/materialCost', type: 'primary' }
        ]
      }
    ]
  },
  {
    id: 'materialExec',
    title: '物料员｜物料执行',
    sections: [
      {
        id: 'meInventory',
        title: '库存与盘点',
        items: [
          { id: 'pvaInventoryEdit', pageKey: 'pvaInventoryEdit', label: 'SAP 库存明细：在线维护 / 导出 Excel 提交', desc: '库存明细', path: '/pvaInventoryEdit/', type: 'warning', hint: '网格编辑或导出 .xlsm，改完可导入或点一键提交' }
        ]
      }
    ]
  },
  // 业务树：物料计划 / 调拨仓（导图结构；已有独立页的不重复挂，缺页补「（待开发）」）
  {
    id: 'materialPlan',
    title: '物料计划',
    sections: [
      {
        id: 'mpMasterData',
        title: '主数据',
        items: [
          {
            id: 'mpBasicData',
            pageKey: 'mpBasicData',
            label: '物料主数据：按料号/物料组查询',
            desc: '物料主数据',
            path: '/mpBasicData/',
            type: 'primary',
            hint: '每周一 ZMMR001 全表替换后的公共主数据，仅 1000 工厂'
          },
          {
            id: 'mpProjectBom',
            pageKey: 'mpProjectBom',
            label: '项目BOM清单：上传 Excel，按版本查看',
            desc: '项目BOM清单',
            path: '/mpProjectBom/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          },
          pendingMenuItem('mpAltMaterialLib', '替代料库（待开发）', '替代料库：从项目BOM清单获取（功能待开发）'),
          {
            id: 'mpStockOpoQuery',
            pageKey: 'mpStockOpoQuery',
            label: '库存/OPO数据查询：按料号/工厂/库位查询',
            desc: '库存/OPO数据查询',
            path: '/mpStockOpoQuery/',
            type: 'primary',
            hint: '每天 ZPPR041 全表替换后的公共库存，含各工厂库存与 OPO'
          },
          // 「料号对应项目/PM查询」本地已有 mtrPartQuery，不重复占位
          pendingMenuItem('mpPartReconcile', '料号对账（待开发）', '料号对账（功能待开发）')
        ]
      },
      {
        id: 'mpDemand',
        title: '物料需求',
        items: [
          {
            id: 'mpReqMgmt',
            pageKey: 'mpReqMgmt',
            label: '需求管理：上传 Excel，按版本查看',
            desc: '需求管理',
            path: '/mpReqMgmt/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          },
          {
            id: 'mpPlanCalc',
            pageKey: 'mpPlanCalc',
            label: '物料计划：上传 Excel，按版本查看',
            desc: '物料计划',
            path: '/mpPlanCalc/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      },
      {
        id: 'mpOrderTrack',
        title: '下单与交期跟踪',
        items: [
          {
            id: 'pvaArrivalPlanBitable',
            pageKey: 'pvaArrivalPlanBitable',
            label: '到料计划',
            desc: '到料计划',
            path: '/pvaArrivalPlanBitable/',
            type: 'primary',
            hint: '飞书多维表格全量同步；料号×每月四周矩阵，支持导出 Excel（每日 8:00 / 12:00 自动拉取）'
          },
          {
            id: 'mpOrderDelivery',
            pageKey: 'mpOrderDelivery',
            label: '下单与交期跟踪：上传 Excel，按版本查看',
            desc: '下单与交期跟踪',
            path: '/mpOrderDelivery/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      },
      {
        id: 'mpShortageRisk',
        title: '缺料管理',
        items: [
          { id: 'pvaMpBomMaintain', pageKey: 'pvaMpBomMaintain', label: 'BOM维护：在线表格编辑', desc: 'BOM维护', path: '/pvaMpBomMaintain/', type: 'primary', hint: '版本号 + BOM 固定列；按人整人替换并记录提交人/时间' },
          { id: 'pvaMpDemandSummary', pageKey: 'pvaMpDemandSummary', label: '光学投产汇总：默认本人 · 可查他人（只读）', desc: '光学投产汇总', path: '/pvaMpDemandSummary/', type: 'primary', hint: '版本号 + 机种/项目号/PM/MC/工厂/PIC/类型 + 动态周区间列' },
          { id: 'pvaMpAltGroupLarge', pageKey: 'pvaMpAltGroupLarge', label: '大替代组：实时计算（A↔B↔C 同组 · 老料优先）', desc: '大替代组', path: '/pvaMpAltGroupLarge/', type: 'primary', hint: '由 BOM 替代组求连通分量 + 库存账龄排优先级，只读不维护' },
          {
            id: 'mpBottleneckBoard',
            pageKey: 'mpBottleneckBoard',
            label: '瓶颈物料看板：上传 Excel，按版本查看',
            desc: '瓶颈物料看板',
            path: '/mpBottleneckBoard/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      },
      {
        id: 'mpSmt',
        title: 'SMT相关',
        items: [
          {
            id: 'mpExpiryRecheck',
            pageKey: 'mpExpiryRecheck',
            label: '过期重检：上传 Excel，按版本查看',
            desc: '过期重检',
            path: '/mpExpiryRecheck/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          },
          {
            id: 'smtDeliveryRate',
            pageKey: 'smtDeliveryRate',
            label: '交付达成率：上传 Excel，按版本查看',
            desc: '交付达成率',
            path: '/smtDeliveryRate/',
            type: 'primary',
            hint: '第一张表的表头和数据行；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      },
      {
        id: 'pcbDelivery',
        title: 'PCB交付',
        items: [
          {
            id: 'pcbDeliveryRate',
            pageKey: 'pcbDeliveryRate',
            label: '达成率：上传 Excel，按版本查看',
            desc: '达成率',
            path: '/pcbDeliveryRate/',
            type: 'primary',
            hint: '第一张表的表头和数据行；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      }
    ]
  },
  {
    id: 'transferWh',
    title: '调拨仓',
    sections: [
      {
        id: 'twInventory',
        title: '库存管理',
        items: [
          {
            id: 'twInventoryBoard',
            pageKey: 'twInventoryBoard',
            label: '盘点结果：上传 Excel，按版本查看',
            desc: '盘点结果',
            path: '/twInventoryBoard/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      },
      // 「外发管理」导图下仅为占位「输入文本」，本地已有外发泰国 outTH，不挂空节点
      {
        id: 'twTransfer',
        title: '调拨管理',
        items: [
          {
            id: 'twOutsourceCoord',
            pageKey: 'twOutsourceCoord',
            label: '外协调料：上传 Excel，按版本查看',
            desc: '外协调料',
            path: '/twOutsourceCoord/',
            type: 'primary',
            hint: '第一张表按 Excel 原样显示；版本可筛选、排序、拖列宽，线上用 Univer 编辑'
          }
        ]
      }
    ]
  },
  {
    id: 'feeRelated',
    title: '费用相关',
    items: [
      {
        id: 'quarterlyReport',
        pageKey: 'quarterlyReport',
        label: '研发费用 / 价值分布 / OPO / 库存 / WIP',
        desc: 'Y26季度报告',
        path: '/quarterlyReport/',
        type: 'primary',
        hint: '费用 · 价值分布 · OPO · 原材料 · 成品&半成品 · WIP'
      }
    ]
  },
  {
    id: 'dataPlan',
    title: '数据与计划',
    items: [
      { id: 'budget', pageKey: 'budget', label: 'Budget 总览与数据管理', desc: '预算总览', path: '/budget/', type: 'primary' },
      { id: 'outTH', pageKey: 'outTH', label: '外发泰国-台账', desc: '外发泰国', path: '/outTH', type: 'warning' }
    ]
  },
  {
    id: 'partQuery',
    title: '料号查询',
    items: [
      {
        id: 'mtrPartQuery',
        pageKey: 'mtrPartQuery',
        label: '按料号批量查询项目/制造商信息',
        desc: '料号对应项目查询',
        path: '/mtrPartQuery/',
        type: 'primary',
        hint: '支持粘贴料号或 Excel 导入'
      },
      {
        id: 'modelProjQuery',
        pageKey: 'modelProjQuery',
        label: 'ICoRD 机种、项目与物料对应关系',
        desc: '机种项目物料关系查询',
        path: 'https://rdcs.innolight.com:20080/vue/old-vue2/#/Model/ModelProjQuery',
        type: 'primary',
        hint: 'ICoRD 机种项目物料关系（内嵌打开，需网络可达）'
      }
    ]
  },
  {
    id: 'pva',
    title: '项目价值分析',
    items: [
      { id: 'pvaUpload', pageKey: 'pvaUpload', label: '基础表数据维护：库存 / OPO / WIP / 物耗等', desc: '基础表数据维护', path: '/pvaUpload/', type: 'warning', hint: '按表上传 Excel，整表替换' },
      { id: 'pvaReport', pageKey: 'pvaReport', label: '按 VersionNo 查询分类汇总、分析汇总并导出', desc: '分析汇总查询', path: '/pvaReport/', type: 'success', hint: '分类汇总 / 分析汇总 / 明细导出' },
      { id: 'pvaDashboard', pageKey: 'pvaDashboard', label: '库存 / WIP / OPO / 消耗结构可视化', desc: '分析看板', path: '/pvaDashboard/', type: 'primary', hint: '按 VersionNo 看分类汇总' }
    ]
  },
  {
    id: 'test',
    title: '测试页面',
    items: [
      { id: 'agentCommand', pageKey: 'agentCommand', label: '下发/查询 Agent 指令 · 联调测试', desc: '测试 Agent', path: '/agentCommand/', type: 'warning', hint: '页内含操作说明书（Agent 流程图）' }
    ]
  },
  {
    id: 'fileVersion',
    title: '文件存储',
    items: [
      { id: 'scriptVault', pageKey: 'scriptVault', label: '宏代码 Excel 存档与版本', desc: '宏 Excel 版本库', path: '/scriptVault', type: 'info' },
      { id: 'macroInject', pageKey: 'macroInject', label: '选已上架宏 · 注入 Excel 后下载 xlsm', desc: '宏注入', path: '/macroInject/', type: 'info', hint: '权限矩阵授权。注入会叠在原宏上，同名宏替换。不入库。' },
      { id: 'fileVault', pageKey: 'fileVault', label: '分类归档 · 覆盖留历史 · 登录态本地保存', desc: '文件库', path: '/fileVault/', type: 'info', featured: true, badge: '需登录', badgeType: 'warning', hint: '与本页共用同一登录态' },
      { id: 'mtrMirrorProject', pageKey: 'mtrMirrorProject', label: '料号项目关系副本查询', desc: '项目关系', path: '/mtrMirrorProject/', type: 'info' },
      { id: 'mtrMirrorBasic', pageKey: 'mtrMirrorBasic', label: '物料基础副本查询', desc: '物料基础', path: '/mtrMirrorBasic/', type: 'info' },
      { id: 'mtrMirrorMpn', pageKey: 'mtrMirrorMpn', label: '制造商料号副本查询', desc: '制造商料号', path: '/mtrMirrorMpn/', type: 'info' },
      { id: 'mtrMirrorRevs', pageKey: 'mtrMirrorRevs', label: '物料版本副本查询', desc: '物料版本', path: '/mtrMirrorRevs/', type: 'info' }
    ]
  },
  {
    id: 'systemPerm',
    title: '系统与权限',
    // 可见性改由角色 pageKey 控制，不再整组要求超级管理员
    sections: [
      {
        id: 'sysAccount',
        title: '账号与权限',
        items: [
          { id: 'userManageAccounts', pageKey: 'userManage', label: '全局账号：新增、改名、改密、启禁用', desc: '账号管理', path: '/userManage/', type: 'warning' },
          { id: 'accessMatrix', pageKey: 'accessMatrix', label: '角色菜单 / 人员菜单 / 人员角色矩阵', desc: '权限矩阵', path: '/accessMatrix/', type: 'warning' },
          { id: 'permReport', pageKey: 'permReport', label: '角色组 / 角色 / 人员 × 菜单', desc: '权限报表', path: '/permReport/', type: 'warning' }
        ]
      },
      {
        id: 'sysNotify',
        title: '消息通知',
        items: [
          { id: 'botNotify', pageKey: 'botNotify', label: '飞书机器人：新增机器人 / 推送群 / 模板（数据库）', desc: '机器人配置', path: '/botNotify/', type: 'warning' },
          { id: 'feishuManage', pageKey: 'feishuManage', label: '飞书登录：连接自检 / 授权用户档案', desc: '飞书管理', path: '/feishuManage/', type: 'warning' }
        ]
      },
      {
        id: 'sysOps',
        title: '系统运维',
        items: [
          { id: 'deployVersion', pageKey: 'deployVersion', label: 'Ubuntu 部署版本：查看 / 切换 / 回滚', desc: '版本中控', path: '/deployVersion/', type: 'warning' },
          { id: 'sysRecords', pageKey: 'sysRecords', label: '业务审计 / 异常 / SQL补丁 / 飞书推送', desc: '系统记录中心', path: '/sysRecords/', type: 'warning' },
          { id: 'scheduledTasks', pageKey: 'scheduledTasks', label: 'Cron / 间隔任务一览 · 运行态', desc: '定时任务', path: '/scheduledTasks/', type: 'warning' },
          { id: 'menuConfig', pageKey: 'menuConfig', label: '管理中心侧边菜单：重命名 / 排序', desc: '菜单配置', path: '/menuConfig/', type: 'warning' }
        ]
      }
    ]
  }
]

// —— 图标：按稳定 id 映射，避免重命名后图标丢失 ——
const MENU_ICONS = {
  pcPlan: '<rect x="4" y="5" width="16" height="15" rx="2"/><path d="M8 3v4M16 3v4M4 11h16"/><path d="M8 15h3M14 15h2"/>',
  mcControl: '<path d="M4 8h16v11H4z"/><path d="M8 8V6a4 4 0 0 1 8 0v2"/><path d="M9 13h6"/>',
  materialExec: '<circle cx="9" cy="7" r="3"/><path d="M4 20c0-3.2 2.5-5.5 5-5.5"/><path d="M14 11h6l-1.2 7H13.5"/><path d="M16 11V9.5"/>',
  materialPlan: '<path d="M4 5h16v14H4z"/><path d="M8 9h8M8 12h8M8 15h5"/>',
  transferWh: '<path d="M3 7h7l2 3h9v9H3z"/><path d="M7 19v-4h4v4"/>',
  feeRelated: '<path d="M4 19V7"/><path d="M4 19h16"/><path d="M7 16V11"/><path d="M11 16V8"/><path d="M15 16v-3"/><path d="M19 16v-6"/><circle cx="19" cy="6" r="1.4"/>',
  dataPlan: '<ellipse cx="12" cy="7" rx="7" ry="2.6"/><path d="M5 7v10c0 1.5 3.1 2.7 7 2.7s7-1.2 7-2.7V7"/><path d="M5 12c0 1.5 3.1 2.6 7 2.6s7-1.1 7-2.6"/>',
  partQuery: '<path d="m12 4 7 3.5L12 11 5 7.5 12 4Z"/><path d="m5 12 7 3.5L19 12"/><path d="m5 16.2 7 3.5 7-3.5"/>',
  mrp: '<circle cx="12" cy="12" r="3"/><path d="M12 3.8v2.2M12 18v2.2M3.8 12h2.2M18 12h2.2M6.1 6.1l1.6 1.6M16.3 16.3l1.6 1.6M17.9 6.1l-1.6 1.6M7.7 16.3l-1.6 1.6"/>',
  pva: '<path d="M5 19V9"/><path d="M10 19V5"/><path d="M15 19v-6"/><path d="M20 19V8"/><path d="M3.5 19h17"/>',
  bottleneck: '<path d="M12 4 3.8 19h16.4L12 4Z"/><path d="M12 10v4.2"/><path d="M12 16.6h.01"/>',
  scriptsTools: '<path d="m8 8-4 4 4 4"/><path d="m16 8 4 4-4 4"/>',
  test: '<path d="M9 3h6"/><path d="M10 3v6.2L5.2 19a2 2 0 0 0 1.8 2.8h10a2 2 0 0 0 1.8-2.8L14 9.2V3"/>',
  fileVersion: '<path d="M4 8a2 2 0 0 1 2-2h4l2 2h6a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2Z"/>',
  other: '<circle cx="6" cy="12" r="1.4"/><circle cx="12" cy="12" r="1.4"/><circle cx="18" cy="12" r="1.4"/>',
  systemPerm: '<path d="M12 3.5 5.5 6.2v5.6c0 3.8 2.6 6.6 6.5 7.7 3.9-1.1 6.5-3.9 6.5-7.7V6.2L12 3.5Z"/>',
  orgChart: '<circle cx="12" cy="5.5" r="2.5"/><circle cx="5.5" cy="17" r="2.5"/><circle cx="18.5" cy="17" r="2.5"/><path d="M12 8v3.5M12 11.5 5.5 14.5M12 11.5l6.5 3"/>',
  talentReview: '<rect x="3.5" y="4.5" width="17" height="12" rx="1.6"/><path d="M12 16.5V21M8.5 21h7"/><path d="M7.5 12.5 10 9.8l2.2 2 2-2.7 2.3 3.4"/>'
}

/** 库表 menu_config 里一级 id 可能与目录不一致，用标题兜底图标 */
const GROUP_ICON_BY_TITLE = {
  '数据总览': 'dataPlan',
  '数据与计划': 'dataPlan',
  'PC｜生产计划': 'pcPlan',
  生产计划: 'pcPlan',
  'MC｜物料控制': 'mcControl',
  '物料员｜物料执行': 'materialExec',
  物料计划: 'materialPlan',
  调拨仓: 'transferWh',
  MRP: 'mrp',
  费用相关: 'feeRelated',
  文件存储: 'fileVersion',
  文件与版本: 'fileVersion',
  系统管理: 'systemPerm',
  '系统与权限': 'systemPerm',
  料号查询: 'partQuery',
  瓶颈与脚本: 'bottleneck',
  脚本与工具: 'scriptsTools',
  测试: 'test',
  待使用菜单: 'other'
}

export function groupIconSvg(group) {
  if (!group) return MENU_ICONS.other
  const id = String(group.id || '').trim()
  if (id && MENU_ICONS[id]) return MENU_ICONS[id]
  const idKey = Object.keys(MENU_ICONS).find((k) => k.toLowerCase() === id.toLowerCase())
  if (idKey) return MENU_ICONS[idKey]
  const title = String(group.title || '').trim()
  const alias = GROUP_ICON_BY_TITLE[title]
  if (alias && MENU_ICONS[alias]) return MENU_ICONS[alias]
  if (/调拨/.test(title)) return MENU_ICONS.transferWh
  if (title === 'MRP') return MENU_ICONS.mrp
  if (/物料计划/.test(title)) return MENU_ICONS.materialPlan
  if (/生产计划/.test(title)) return MENU_ICONS.pcPlan
  if (/文件/.test(title)) return MENU_ICONS.fileVersion
  if (/系统/.test(title)) return MENU_ICONS.systemPerm
  return MENU_ICONS.other
}

// —— 目录索引 ——
const GROUP_CATALOG = new Map(MENU_DEFAULT.map((g) => [g.id, g]))

/**
 * 页面注册表：只登记「有哪些页面可被挂到菜单里」，不决定它放在哪个分组。
 * 作用：让新增页面出现在「菜单配置 → 未分组」列表里，管理员拖到想要的分组即可。
 * 注意：这里登记的项不会自动出现在侧边栏，必须由库表 menu_config 显式挂载。
 */
export const PAGE_REGISTRY = {
  pvaMrpDemandGrid: {
    path: '/pvaMrpDemandGrid/',
    pageKey: 'pvaMrpDemandGrid',
    label: 'MRP 需求查询：物料 × 周桶计划矩阵',
    desc: '需求查询',
    hint: '左侧物料信息固定、表头固定，周桶横向滚动；点击物料编码看详情'
  },
  pvaMrpPlanInput: {
    path: '/pvaMrpPlanInput/',
    pageKey: 'pvaMrpPlanInput',
    label: 'MRP 投产计划输入表只读查询',
    desc: '计划输入',
    hint: 'mrp_production_plan：页内「导入产销长表」→ PVA /mrp/plan/ingest-mps'
  },
  pvaMrpBomMaintain: {
    path: '/pvaMrpBomMaintain/',
    pageKey: 'pvaMrpBomMaintain',
    label: 'BOM维护：在线表格编辑与 Excel 导入',
    desc: 'BOM维护',
    hint: 'MRP 基础参数 · BOM维护；按机种覆盖本人旧 BOM 行'
  },
  pvaMrpStockOpo: {
    path: '/pvaMrpStockOpo/',
    pageKey: 'pvaMrpStockOpo',
    label: '库存与在途：按 RD 物料库存数据模板查询与导出',
    desc: '库存与在途',
    hint: '本页上传临时料号库存 / 临时料号PO / PIC OPO，显示和导出对齐库存数据模板'
  },
  pvaMrpInvUpload: {
    path: '/pvaMrpInvUpload/',
    pageKey: 'pvaMrpInvUpload',
    label: '库存原始表上传：临时料号库存 / 临时料号PO / PIC OPO',
    desc: '库存原始表上传',
    hint: '三张表分别上传，全表替换；SAP、MES禁用、库位归属用系统已有数据'
  },
  pvaMrpInventory: {
    path: '/pvaMrpInventory/',
    pageKey: 'pvaMrpInventory',
    label: '库存查询：按 RD 物料库存数据模板合并',
    desc: '库存查询',
    hint: '合并 SAP、MES禁用、库位归属、临时料号库存、临时料号PO、PIC OPO'
  },
  pvaMrpRouting: {
    path: '/pvaMrpRouting/',
    pageKey: 'pvaMrpRouting',
    label: '制程参数（mrp_routing）只读查询',
    desc: '制程参数',
    hint: 'PC 维护的制程周期与良率'
  },
  pvaMrpRun: {
    path: '/pvaMrpRun/',
    pageKey: 'pvaMrpRun',
    label: '选择版本与计划期，手动执行一次运算批次',
    desc: '运算触发',
    hint: '计算在 Python 引擎，可长达数分钟'
  },
  pvaMrpResult: {
    path: '/pvaMrpResult/',
    pageKey: 'pvaMrpResult',
    label: '按批次查看物料周度缺口',
    desc: '运算结果',
    hint: '默认只显示有缺口的行'
  },
  pvaMrpDemand: {
    path: '/pvaMrpDemand/',
    pageKey: 'pvaMrpDemand',
    label: 'BOM 展开后的需求明细',
    desc: '需求明细'
  },
  pvaMrpSupply: {
    path: '/pvaMrpSupply/',
    pageKey: 'pvaMrpSupply',
    label: '库存与在途供给明细',
    desc: '供给明细'
  },
  pvaMrpNetting: {
    path: '/pvaMrpNetting/',
    pageKey: 'pvaMrpNetting',
    label: '逐周滚动扣减过程',
    desc: '净需求扣减'
  },
  pvaMrpException: {
    path: '/pvaMrpException/',
    pageKey: 'pvaMrpException',
    label: '缺 BOM、需求逾期等例外',
    desc: '例外信息'
  },
  pvaMrpPurchase: {
    path: '/pvaMrpPurchase/',
    pageKey: 'pvaMrpPurchase',
    label: '外购件缺口的建议下单',
    desc: '采购建议'
  },
  pvaMrpProduction: {
    path: '/pvaMrpProduction/',
    pageKey: 'pvaMrpProduction',
    label: '自制件缺口的建议投产',
    desc: '生产建议'
  },
  orgChart: {
    path: '/orgChart/',
    pageKey: 'orgChart',
    label: '项目运营-物料组人员架构：飞书多维表格驱动',
    desc: '组织架构图',
    hint: '数据源为飞书多维表格，页面可增删并回写'
  },
  talentReview: {
    path: '/talentReview/',
    pageKey: 'talentReview',
    label: '组织人才盘点：上传 PPT 在线逐页预览',
    desc: '组织人才盘点',
    hint: '最多保留 30 份，上传/删除与 PVA 上传权限同口径'
  },
  sysDevProgress: {
    path: '/sysDevProgress/',
    pageKey: 'sysDevProgress',
    label: '系统开发进度汇总：飞书多维表格在线访问',
    desc: '系统开发进度汇总',
    hint: '点进去在本页打开飞书多维表格；用当前浏览器已登录的飞书账号访问'
  }
}

const ITEM_CATALOG = new Map()
;(function indexItems() {
  MENU_DEFAULT.forEach((g) => {
    if (g.sections?.length) {
      g.sections.forEach((s) => (s.items || []).forEach((i) => ITEM_CATALOG.set(i.id, i)))
    } else {
      (g.items || []).forEach((i) => ITEM_CATALOG.set(i.id, i))
    }
  })
  // 注册表里的页面也进目录（供「未分组」挑选），但带 registryOnly 标记，
  // 表示「默认不挂在任何分组下」。
  Object.entries(PAGE_REGISTRY).forEach(([id, def]) => {
    if (ITEM_CATALOG.has(id)) return
    ITEM_CATALOG.set(id, {
      id,
      pageKey: def.pageKey || id,
      label: def.label,
      desc: def.desc,
      path: def.path,
      type: 'info',
      hint: def.hint || '',
      registryOnly: true
    })
  })
})()

/** 目录里全部菜单项（用于「未分组」列表），顺序保持菜单默认顺序。 */
/** 侧栏短名 / 页签标题：与页面内 H1 一致，优先 desc */
export function menuTabTitle(item) {
  const desc = String(item?.desc || '').trim()
  const label = String(item?.label || '').trim()
  return desc || label || '模块'
}

/** 目录项侧栏短名（页面内标题与之对齐） */
export function catalogItemDisplay(catalogId) {
  const def = ITEM_CATALOG.get(String(catalogId || ''))
  if (!def) return ''
  return menuTabTitle(def)
}

/** 菜单 path 归一化，避免 /foo 与 /foo/ 或前缀误匹配 */
export function normalizeMenuPath(path) {
  let p = String(path || '').trim().split('?')[0].split('#')[0]
  if (!p) return ''
  if (!p.startsWith('/')) p = `/${p}`
  if (!p.endsWith('/')) p = `${p}/`
  return p
}

/**
 * 按嵌入 path 定位菜单项（精确优先，否则最长前缀）。
 * items 可带 _gi/_si/_ii；未带时由调用方在遍历时填入 gi/si/ii。
 */
export function locateMenuEmbedByPath(groups, path) {
  const want = normalizeMenuPath(path)
  if (!want) return null
  let exact = null
  let best = null
  let bestLen = 0

  const consider = (item, gi, si, ii) => {
    if (!item?.path) return false
    const p = normalizeMenuPath(item.path)
    if (!p) return false
    const loc = {
      gi: item._gi != null ? item._gi : gi,
      si: item._si != null ? item._si : si,
      ii: item._ii != null ? item._ii : ii,
      item
    }
    if (p === want) {
      exact = loc
      return true
    }
    if (want.startsWith(p) && p.length > bestLen) {
      best = loc
      bestLen = p.length
    }
    return false
  }

  for (let gi = 0; gi < (groups || []).length; gi++) {
    const group = groups[gi]
    if (group?.sections?.length) {
      for (let si = 0; si < group.sections.length; si++) {
        const sec = group.sections[si]
        for (let ii = 0; ii < (sec.items || []).length; ii++) {
          if (consider(sec.items[ii], gi, si, ii) && exact) return exact
        }
      }
    } else {
      for (let ii = 0; ii < (group.items || []).length; ii++) {
        if (consider(group.items[ii], gi, -1, ii) && exact) return exact
      }
    }
  }
  return exact || best
}

export const CATALOG_ITEMS = [...ITEM_CATALOG.values()].map((i) => ({
  id: i.id,
  label: i.label,
  desc: i.desc,
  pageKey: i.pageKey,
  path: i.path
}))

function findSectionTitle(groupId, sectionId) {
  const def = GROUP_CATALOG.get(groupId)
  return def?.sections?.find((s) => s.id === sectionId)?.title || sectionId
}

/** 旧菜单 id → 新目录 id（库表配置未改时仍能解析到新页） */
const ITEM_ID_ALIASES = {
  userManagePageAccess: 'accessMatrix',
  /** 菜单里曾用待开发 id，实际页面为 Planning Grid */
  pvaMrpDemandQuery: 'pvaMrpDemandGrid'
}

/** 已从门户撤下的菜单。库里还留着时直接丢掉，不再显示成待开发项。 */
const RETIRED_ITEM_IDS = new Set(['userManageOutth', 'modelProdSalesFill'])

function resolveCatalogId(id) {
  const raw = String(id || '')
  return ITEM_ID_ALIASES[raw] || raw
}

/** 门户恢复页签 / URL ?page= 时，把历史待开发占位路径接到真实嵌入页 */
export function normalizePortalPagePath(path) {
  let p = String(path || '').trim()
  if (!p) return ''
  if (p.startsWith('pending:')) {
    const id = p.slice('pending:'.length)
    const catalogId = resolveCatalogId(id)
    const def = ITEM_CATALOG.get(catalogId)
    if (def?.path && String(def.path).startsWith('/')) {
      return def.path
    }
  }
  const bare = p.replace(/^pending:/, '')
  if (ITEM_ID_ALIASES[bare]) {
    const def = ITEM_CATALOG.get(ITEM_ID_ALIASES[bare])
    if (def?.path) return def.path
  }
  return p
}

/** 菜单配置里已有的自定义项，按名称接到已做好的达成率页，不改库里的 id。 */
function deliveryRateBuiltin(ci, sectionTitle) {
  const name = `${ci?.desc || ''} ${ci?.label || ''}`
  const section = String(sectionTitle || '')
  if ((section.includes('PCB') || /PCB/i.test(name)) && name.includes('达成率')) {
    return { pageKey: 'pcbDeliveryRate', path: '/pcbDeliveryRate/' }
  }
  if (name.includes('交付达成率') || (section.includes('SMT') && name.includes('达成率'))) {
    return { pageKey: 'smtDeliveryRate', path: '/smtDeliveryRate/' }
  }
  return null
}

function buildCatalogItem(ci, sectionTitle) {
  if (!ci || !ci.id || RETIRED_ITEM_IDS.has(String(ci.id))) return null
  const catalogId = resolveCatalogId(ci.id)
  const def = ITEM_CATALOG.get(catalogId)
  if (def) {
    let label = ci.label != null ? ci.label : def.label
    let desc = ci.desc != null ? ci.desc : def.desc
    // 库里还留着旧名或「待开发」时，侧栏改用目录里的正式名称。
    if (catalogId === 'twInventoryBoard' && !def.custom) {
      if (/待开发|分析看板/.test(String(label || ''))) label = def.label
      if (/待开发|分析看板/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'twOutsourceCoord' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpExpiryRecheck' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpProjectBom' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpProjSapModel' && !def.custom) {
      if (/待开发|项目代码对应|机种对应维护|机种对应/.test(String(label || ''))) label = def.label
      if (/待开发|项目代码对应|机种对应维护|机种对应/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpReqMgmt' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpPlanCalc' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpOrderDelivery' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpBottleneckBoard' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpStockOpoQuery' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    if (catalogId === 'mpBasicData' && !def.custom) {
      if (/待开发/.test(String(label || ''))) label = def.label
      if (/待开发/.test(String(desc || ''))) desc = def.desc
    }
    return {
      ...def,
      id: def.id,
      label,
      desc
    }
  }
  const label = ci.label != null ? String(ci.label) : ''
  const desc = ci.desc != null ? String(ci.desc) : ''
  if (!label.trim() && !desc.trim()) return null
  const builtin = deliveryRateBuiltin(ci, sectionTitle)
  if (builtin) {
    return {
      id: ci.id,
      pageKey: builtin.pageKey,
      label: label.trim() || desc.trim(),
      desc: desc.trim() || label.trim(),
      path: builtin.path,
      type: 'primary',
      hint: '上传 Excel，按版本查看',
      custom: true
    }
  }
  return {
    id: ci.id,
    pageKey: ci.pageKey || ci.id,
    label: label.trim() || desc.trim(),
    desc: desc.trim() || label.trim(),
    path: `pending:${ci.id}`,
    type: 'info',
    hint: '功能待开发',
    custom: true
  }
}

/** 菜单配置里新增、且不在代码目录中的页面。 */
export function isCustomMenuItem(item) {
  return !!(item && item.custom && item.id && !ITEM_CATALOG.has(item.id))
}

// —— 工具：克隆 ——
function cloneItem(item) {
  return { ...item }
}

function cloneGroup(group) {
  const g = { ...group }
  if (g.sections?.length) {
    g.sections = g.sections.map((s) => ({ ...s, items: (s.items || []).map(cloneItem) }))
  } else {
    g.items = (g.items || []).map(cloneItem)
  }
  return g
}

export function cloneMenu(groups) {
  return (groups || []).map(cloneGroup)
}

// —— 渲染 / 编辑模型 ——

/**
 * 生成「渲染用」最终菜单：配置为准（分组的增删、顺序、菜单项归属），
 * 但每个菜单项的功能字段（pageKey/path/type/hint）取自目录，按 id 补齐。
 * 无配置时返回默认结构。有配置时严格只渲染配置中的一级分组（不再自动补 MENU_DEFAULT）。
 * 空分组 / 空子分组也保留：后台刚建好分组、还没挂菜单项时，侧边栏要能看见它。
 */
export function buildMenu(config) {
  const source = normalizeSystemPermConfig(config)
  if (source == null) return cloneMenu(MENU_DEFAULT)
  const list = Array.isArray(source.groups) ? source.groups : []
  const built = list
    .map((cg) => {
      if (!cg || !cg.id) return null
      const def = GROUP_CATALOG.get(cg.id) || {}
      const g = {
        id: cg.id,
        title: cg.title != null ? cg.title : def.title || cg.id,
        requireSuperAdmin: !!def.requireSuperAdmin,
        items: [],
        sections: []
      }
      if (Array.isArray(cg.sections) && cg.sections.length) {
        // 空子分组也保留（后台刚建好、还没挂菜单项时要能看见）
        g.sections = cg.sections.map((cs) => ({
          id: cs.id,
          title: cs.title != null ? cs.title : findSectionTitle(cg.id, cs.id),
          items: (cs.items || []).map((ci) => buildCatalogItem(
            ci,
            cs.title != null ? cs.title : findSectionTitle(cg.id, cs.id)
          )).filter(Boolean)
        }))
      } else {
        g.items = (cg.items || []).map((ci) => buildCatalogItem(ci, g.title)).filter(Boolean)
      }
      return g
    })
    // 空分组也保留：后台刚建好一级/二级菜单、还没挂项时，侧栏要能看到它
    .filter(Boolean)
  // 侧边栏严格以已保存配置为准：配置里没有的一级分组不再从 MENU_DEFAULT 自动挂上。
  // MENU_DEFAULT 仅作：无配置时的整树回退，以及按 id 补齐菜单项的 pageKey/path/type/hint。
  // 例外：「系统与权限」里目录新增但配置未收录的项自动补上，避免侧栏缺入口。
  // 「物料计划 / 调拨仓」待开发树以库表 menu_config 为准，不在运行时拼装。
  // 交付达成率是已做好的页：配置里还没有时补到 SMT / PCB 分组，已有同名项不重复。
  return placeProjSapModelItem(appendSysDevProgressItem(appendMacroInjectItem(appendOoExcelItem(appendDeliveryRateItems(appendMissingSystemPermItems(built))))))
}

/** 已保存菜单仍把机种维护挂在物料计划时，挪到生产计划的「机种维护」下。 */
function placeProjSapModelItem(built) {
  if (!Array.isArray(built)) return built
  const item = ITEM_CATALOG.get('mpProjSapModel')
  if (!item) return built
  const isTarget = (it) => it && (it.id === 'mpProjSapModel' || it.pageKey === 'mpProjSapModel')
  const pc = built.find((group) => group && group.id === 'pcPlan')
    || built.find((group) => group && /生产计划/.test(String(group.title || '')))
  if (!pc) {
    return built
  }
  let found = null
  const strip = (items) => (items || []).filter((it) => {
    if (!isTarget(it)) return true
    found = it
    return false
  })
  for (const group of built) {
    if (!group) continue
    if (group.sections?.length) {
      group.sections.forEach((section) => {
        section.items = strip(section.items)
      })
    } else {
      group.items = strip(group.items)
    }
  }
  if (!pc.sections) pc.sections = []
  let section = pc.sections.find((row) => row && (row.id === 'pcModelMap' || row.title === '机种对应' || row.title === '机种维护'))
  if (!section) {
    section = { id: 'pcModelMap', title: '机种维护', items: [] }
    const after = pc.sections.findIndex((row) => row && (row.id === 'pcProdPlan' || row.title === '生产计划'))
    if (after >= 0) pc.sections.splice(after + 1, 0, section)
    else pc.sections.push(section)
  }
  section.title = '机种维护'
  section.items = [...(section.items || []), { ...item, ...(found || {}), label: item.label, desc: item.desc, path: item.path, pageKey: item.pageKey }]
  return built
}

/** 已保存菜单里还没有「宏注入」时，补到「文件与版本」。 */
function appendMacroInjectItem(built) {
  if (!Array.isArray(built)) return built
  const item = ITEM_CATALOG.get('macroInject')
  if (!item) return built
  for (const group of built) {
    if (!group) continue
    const items = group.items || []
    const inItems = items.some((it) => it && (it.id === 'macroInject' || it.pageKey === 'macroInject'))
    const inSections = (group.sections || []).some((section) =>
      (section.items || []).some((it) => it && (it.id === 'macroInject' || it.pageKey === 'macroInject'))
    )
    if (inItems || inSections) return built
  }
  const target = built.find((g) => g && (g.id === 'fileVersion' || /文件/.test(String(g.title || ''))))
  if (!target) return built
  if (target.sections?.length) {
    const section = target.sections[0]
    section.items = [...(section.items || []), { ...item }]
  } else {
    target.items = [...(target.items || []), { ...item }]
  }
  return built
}

function compactMenuTitle(title) {
  return String(title || '').replace(/\s+/g, '')
}

function sectionHasSysDevProgress(section) {
  return (section?.items || []).some((item) =>
    item?.id === 'sysDevProgress' || item?.pageKey === 'sysDevProgress'
  )
}

/** 已保存菜单里挂到「物料组管理 / 系统开发进度」；缺分组或子目录时补上。 */
function appendSysDevProgressItem(built) {
  if (!Array.isArray(built)) return built
  const item = ITEM_CATALOG.get('sysDevProgress')
  if (!item) return built
  const already = built.some((group) => {
    if (sectionHasSysDevProgress(group)) return true
    return (group?.sections || []).some(sectionHasSysDevProgress)
  })
  if (already) return built

  let group = built.find((row) => compactMenuTitle(row?.title) === '物料组管理')
  if (!group) {
    group = { id: 'materialGroupMgmt', title: '物料组管理', items: [], sections: [] }
    built.unshift(group)
  }
  if (!Array.isArray(group.sections)) group.sections = []
  let section = group.sections.find((row) => compactMenuTitle(row?.title) === '系统开发进度')
  if (!section) {
    section = { id: 'sysDevProgressSec', title: '系统开发进度', items: [] }
    group.sections.push(section)
  }
  section.items = [...(section.items || []), { ...item }]
  return built
}

function isOoExcelItem (it) {
  return !!(it && (it.id === 'pvaOoExcel' || it.pageKey === 'pvaOoExcel'))
}

function isProdSalesItem (it) {
  const id = String(it?.id || it?.pageKey || '')
  return id === 'modelProdSales' || String(it?.desc || '') === '产销汇总'
}

/** 已保存的菜单里，把「在线上传编辑」固定排在「产销汇总」前面。 */
function appendOoExcelItem (built) {
  const item = ITEM_CATALOG.get('pvaOoExcel')
  if (!item || !Array.isArray(built)) return built
  let inserted = false
  const place = (items) => {
    const next = (items || []).filter((it) => !isOoExcelItem(it))
    const idx = next.findIndex(isProdSalesItem)
    if (idx >= 0 && !inserted) {
      next.splice(idx, 0, { ...item })
      inserted = true
    }
    return next
  }
  for (const group of built) {
    if (group?.sections?.length) {
      group.sections.forEach((section) => {
        section.items = place(section.items)
      })
    } else if (group?.items) {
      group.items = place(group.items)
    }
  }
  return built
}

function sectionHasDelivery(section, path, labelPart) {
  return (section?.items || []).some((item) =>
    item?.path === path || String(item?.desc || item?.label || '').includes(labelPart)
  )
}

function appendDeliveryRateItems(built) {
  if (!Array.isArray(built)) return built
  const smt = ITEM_CATALOG.get('smtDeliveryRate')
  const pcb = ITEM_CATALOG.get('pcbDeliveryRate')
  for (const group of built) {
    const sections = group?.sections || []
    const smtSection = sections.find((section) => section.id === 'mpSmt' || String(section.title || '').includes('SMT'))
    if (!smtSection) continue
    if (smt && !sectionHasDelivery(smtSection, '/smtDeliveryRate/', '交付达成率')) {
      smtSection.items = [...(smtSection.items || []), { ...smt }]
    }
    const pcbSection = sections.find((section) => section.id === 'pcbDelivery' || String(section.title || '').includes('PCB'))
    if (pcb && pcbSection && !sectionHasDelivery(pcbSection, '/pcbDeliveryRate/', '达成率')) {
      pcbSection.items = [...(pcbSection.items || []), { ...pcb }]
    } else if (pcb && !pcbSection) {
      sections.push({ id: 'pcbDelivery', title: 'PCB交付', items: [{ ...pcb }] })
    }
    break
  }
  return built
}

/** 仍按 id 识别的系统分组（历史配置可能还带 requireSuperAdmin，已不再用于侧栏门槛） */
const SYSTEM_PERM_GROUP_ID = 'systemPerm'

/** 系统与权限的二级菜单。已保存的平铺配置在渲染时按此归类，不改其它一级菜单。 */
const SYSTEM_PERM_SECTION_DEFS = [
  {
    id: 'sysAccount',
    title: '账号与权限',
    itemIds: ['userManageAccounts', 'accessMatrix', 'userManagePageAccess', 'permReport']
  },
  {
    id: 'sysNotify',
    title: '消息通知',
    itemIds: ['botNotify', 'feishuManage']
  },
  {
    id: 'sysOps',
    title: '系统运维',
    itemIds: ['deployVersion', 'sysRecords', 'scheduledTasks', 'menuConfig']
  }
]

const SYSTEM_PERM_ITEM_SECTION = new Map()
SYSTEM_PERM_SECTION_DEFS.forEach((section) => {
  section.itemIds.forEach((id) => SYSTEM_PERM_ITEM_SECTION.set(id, section.id))
})

/**
 * 库里的「系统与权限」若仍是平铺 items，按上面的二级菜单归类。
 * 已经有子分组的配置保持原样。组内项的相对顺序沿用配置里的顺序。
 */
function normalizeSystemPermConfig(config) {
  if (config == null || !Array.isArray(config.groups)) return config
  let changed = false
  const groups = config.groups.map((group) => {
    const next = normalizeSystemPermGroup(group)
    if (next !== group) changed = true
    return next
  })
  return changed ? { ...config, groups } : config
}

function normalizeSystemPermGroup(group) {
  if (!group || group.id !== SYSTEM_PERM_GROUP_ID) return group
  if (Array.isArray(group.sections) && group.sections.length) return group
  const items = Array.isArray(group.items) ? group.items : []
  const buckets = new Map(SYSTEM_PERM_SECTION_DEFS.map((section) => [section.id, []]))
  const other = []
  for (const item of items) {
    const sectionId = item?.id ? SYSTEM_PERM_ITEM_SECTION.get(item.id) : null
    if (sectionId && buckets.has(sectionId)) buckets.get(sectionId).push(item)
    else other.push(item)
  }
  const sections = []
  for (const def of SYSTEM_PERM_SECTION_DEFS) {
    const bucket = buckets.get(def.id) || []
    if (!bucket.length) continue
    sections.push({ id: def.id, title: def.title, items: bucket })
  }
  if (other.length) sections.push({ id: 'sysOther', title: '其他', items: other })
  const next = { ...group, sections }
  delete next.items
  return next
}

function placeSystemPermItem(target, item) {
  if (!target.sections) target.sections = []
  const sectionId = item?.id ? SYSTEM_PERM_ITEM_SECTION.get(item.id) : null
  let section = sectionId ? target.sections.find((row) => row.id === sectionId) : null
  if (!section && sectionId) {
    const def = SYSTEM_PERM_SECTION_DEFS.find((row) => row.id === sectionId)
    section = { id: sectionId, title: def?.title || sectionId, items: [] }
    const incomingIndex = SYSTEM_PERM_SECTION_DEFS.findIndex((row) => row.id === sectionId)
    const insertAt = target.sections.findIndex((row) => {
      const index = SYSTEM_PERM_SECTION_DEFS.findIndex((defRow) => defRow.id === row.id)
      return index === -1 || (incomingIndex !== -1 && index > incomingIndex)
    })
    if (insertAt === -1) target.sections.push(section)
    else target.sections.splice(insertAt, 0, section)
  }
  if (!section) {
    section = target.sections[target.sections.length - 1]
  }
  if (!section) {
    target.items = [...(target.items || []), item]
    return
  }
  section.items = [...(section.items || []), item]
}

/**
 * 把 MENU_DEFAULT「系统与权限」里配置尚未收录的菜单项追加到对应分组末尾。
 * 不新建一级分组；不改普通业务菜单的严格配置行为。
 */
function appendMissingSystemPermItems(built) {
  if (!Array.isArray(built) || !built.length) return built
  for (const defGroup of MENU_DEFAULT) {
    if (!defGroup || defGroup.id !== SYSTEM_PERM_GROUP_ID) continue
    const target = built.find((g) => g && g.id === defGroup.id)
    if (!target) continue

    const present = new Set()
    const mark = (items) => {
      for (const it of items || []) {
        if (!it?.id) continue
        present.add(it.id)
        present.add(resolveCatalogId(it.id))
      }
    }
    if (target.sections?.length) {
      target.sections.forEach((s) => mark(s.items))
    } else {
      mark(target.items)
    }

    const defItems = []
    if (defGroup.sections?.length) {
      defGroup.sections.forEach((s) => (s.items || []).forEach((i) => defItems.push(i)))
    } else {
      ;(defGroup.items || []).forEach((i) => defItems.push(i))
    }
    const missing = defItems.filter((i) => i?.id && !present.has(i.id)).map(cloneItem)
    if (!missing.length) continue

    if (target.sections?.length) {
      missing.forEach((item) => placeSystemPermItem(target, item))
    } else {
      target.items = [...(target.items || []), ...missing]
    }
  }
  return built
}

/**
 * 生成 pageKey → {title, groupName} 的显示映射，让「权限管理」等列表与侧边栏共用同一份菜单名。
 * 仅当某 pageKey 恰好对应一个菜单项时才提供覆盖；多入口（如 userManage 多个入口共用一个 pageKey）
 * 或无对应菜单项（如 modelProdSalesManager）时跳过，由调用方回退到后端目录里的默认名称。
 * title 取侧栏显示名 desc（空则退回 label），groupName 取所属子分组标题（无则退回分组标题）。
 */
export function buildPageMetaMap(config) {
  const menu = buildMenu(config)
  const metaByKey = new Map()
  const countByKey = new Map()
  const push = (groupTitle, secTitle, items) => {
    for (const it of items || []) {
      if (!it || !it.pageKey) continue
      countByKey.set(it.pageKey, (countByKey.get(it.pageKey) || 0) + 1)
      metaByKey.set(it.pageKey, {
        title: it.desc || it.label || it.id,
        groupName: secTitle || groupTitle
      })
    }
  }
  for (const g of menu) {
    if (g.sections && g.sections.length) {
      for (const s of g.sections) push(g.title, s.title, s.items)
    } else {
      push(g.title, null, g.items)
    }
  }
  const out = new Map()
  for (const [key, meta] of metaByKey) {
    if (countByKey.get(key) === 1) out.set(key, meta)
  }
  return out
}

/**
 * 权限矩阵列：按侧栏顺序，一菜单项一列（不合并多入口）；外层分组=一级菜单名。
 * 侧栏没有、但门户目录有的 pageKey（如产销管理）追加在末尾分组。
 */
export function buildMatrixPageColumns(config, pageList) {
  const catalog = new Map()
  for (const p of pageList || []) {
    if (!p?.pageKey) continue
    catalog.set(String(p.pageKey), p)
  }
  // 菜单已登记、但 POI/PVA jar 未升级未返回的页，矩阵仍出列（避免合并误删目录后整列消失）
  for (const item of CATALOG_ITEMS) {
    const pk = item?.pageKey ? String(item.pageKey) : ''
    if (!pk || catalog.has(pk)) continue
    catalog.set(pk, {
      pageKey: pk,
      title: String(item.desc || item.label || pk).trim(),
      groupName: '菜单目录',
      path: item.path
    })
  }
  const menu = buildMenu(config)
  const columns = []
  const usedKeys = new Set()

  const visit = (groupTitle, items) => {
    const top = String(groupTitle || '其他').trim() || '其他'
    for (const it of items || []) {
      const pageKey = it?.pageKey ? String(it.pageKey) : ''
      if (!pageKey || !catalog.has(pageKey)) continue
      const colId = String(it.id || pageKey)
      const base = catalog.get(pageKey) || {}
      columns.push({
        ...base,
        colId,
        pageKey,
        title: String(it.desc || it.label || it.id || pageKey).trim(),
        groupName: top
      })
      usedKeys.add(pageKey)
    }
  }

  for (const g of menu) {
    if (g.sections?.length) {
      for (const s of g.sections) visit(g.title, s.items)
    } else {
      visit(g.title, g.items)
    }
  }

  for (const p of pageList || []) {
    const pageKey = p?.pageKey ? String(p.pageKey) : ''
    if (!pageKey || usedKeys.has(pageKey)) continue
    usedKeys.add(pageKey)
    columns.push({
      ...p,
      colId: pageKey,
      pageKey,
      title: String(p.title || pageKey),
      groupName: String(p.groupName || '其他授权')
    })
  }

  return columns
}

/**
 * 权限报表表头：按侧栏顺序展开三级。
 * 没有二级分组的一级菜单，第二行用「直属」，叶子仍在第三行。
 * 侧栏没有、但门户目录有的 pageKey 追加在末尾，不打乱前面的菜单顺序。
 */
export function buildMenuColumnTree(config, pageList) {
  const menu = buildMenu(config)
  const tree = []
  const usedKeys = new Set()

  const toLeaf = (item) => {
    const pageKey = item?.pageKey ? String(item.pageKey) : ''
    if (!pageKey) return null
    usedKeys.add(pageKey)
    return {
      colId: String(item.id || pageKey),
      pageKey,
      title: String(item.desc || item.label || item.id || pageKey).trim()
    }
  }

  const pushGroup = (id, title, sections) => {
    const nextSections = (sections || [])
      .map((section) => ({
        id: section.id,
        title: String(section.title || '直属').trim() || '直属',
        items: (section.items || []).map(toLeaf).filter(Boolean)
      }))
      .filter((section) => section.items.length)
    if (!nextSections.length) return
    tree.push({
      id,
      title: String(title || '其他').trim() || '其他',
      sections: nextSections
    })
  }

  for (const group of menu) {
    if (group.sections?.length) {
      pushGroup(group.id, group.title, group.sections)
    } else {
      pushGroup(group.id, group.title, [{
        id: `${group.id}__direct`,
        title: '直属',
        items: group.items || []
      }])
    }
  }

  const extras = []
  for (const page of pageList || []) {
    const pageKey = page?.pageKey ? String(page.pageKey) : ''
    if (!pageKey || usedKeys.has(pageKey)) continue
    usedKeys.add(pageKey)
    extras.push({
      colId: pageKey,
      pageKey,
      title: String(page.title || pageKey).trim()
    })
  }
  if (extras.length) {
    tree.push({
      id: '__extra',
      title: '其他授权',
      sections: [{ id: '__extra_sec', title: '未挂菜单', items: extras }]
    })
  }
  return tree
}

/**
 * 生成「配置页」用的可编辑模型：分组增删/顺序为配置为准；子分组（二级菜单）与
 * 菜单项都按配置直接还原。目录项只保留 {id,label,desc}；
 * 自定义页面保留 pageKey，侧栏名和完整名称一并还原。打开后走「功能待开发」。
 */
export function buildEditableGroups(config) {
  const source = config == null ? null : normalizeSystemPermConfig(config)
  const src = source == null ? MENU_DEFAULT : (Array.isArray(source.groups) ? source.groups : [])
  return src
    .filter((cg) => cg && cg.id)
    .map((cg) => editableGroup(cg))
}

function editableGroup(cg) {
  const def = GROUP_CATALOG.get(cg.id) || {}
  const g = {
    id: cg.id,
    title: cg.title != null ? cg.title : def.title || cg.id,
    items: [],
    sections: []
  }
  if (Array.isArray(cg.sections) && cg.sections.length) {
    g.sections = cg.sections.map((s) => ({
      id: s.id,
      title: s.title,
      items: (s.items || []).map(editableItem).filter(Boolean)
    }))
  } else {
    g.items = (cg.items || []).map(editableItem).filter(Boolean)
  }
  return g
}

function editableItem(i) {
  if (!i || RETIRED_ITEM_IDS.has(String(i.id || ''))) return null
  const known = ITEM_CATALOG.has(i.id)
  const def = known ? ITEM_CATALOG.get(i.id) : null
  const item = {
    id: i.id,
    label: i.label != null ? i.label : (def ? def.label : ''),
    desc: i.desc != null ? i.desc : (def ? def.desc : '')
  }
  if (!known) {
    item.custom = true
    item.pageKey = i.pageKey || i.id
  }
  return item
}

// —— 序列化 ——

function serializeItem(i) {
  const row = { id: i.id, label: i.label, desc: i.desc }
  const catalog = i?.id ? ITEM_CATALOG.get(i.id) : null
  const isPending =
    !!(i && i.custom && i.id && !ITEM_CATALOG.has(i.id)) ||
    !!(catalog && catalog.custom)
  if (isPending) {
    row.pageKey = i.pageKey || catalog?.pageKey || i.id
    row.custom = true
  }
  return row
}

/**
 * 由可编辑模型生成配置 JSON（分组的增删/顺序、子分组重命名、菜单项归属/顺序/重命名）。
 */
export function serializeMenuConfig(groups) {
  return {
    version: 2,
    groups: (groups || []).map((g) => {
      if (g.sections?.length) {
        return {
          id: g.id,
          title: g.title,
          sections: g.sections.map((s) => ({
            id: s.id,
            title: s.title,
            items: (s.items || []).map(serializeItem)
          }))
        }
      }
      return {
        id: g.id,
        title: g.title,
        items: (g.items || []).map(serializeItem)
      }
    })
  }
}