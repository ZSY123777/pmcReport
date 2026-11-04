/**
 * 管理中心侧边菜单：默认结构 + 可持久化配置。
 *
 * 「结构」= 分组/子分组/菜单项的稳定 id 与功能字段（pageKey、path、type、hint、
 * requireSuperAdmin 等），只放在本文件（默认结构 / 目录）。
 * 「配置」= 存到后端的覆盖项：分组增删、分组/子分组顺序、菜单项归属与顺序，
 *           以及各节点的重命名（title/label/desc）。
 *
 * 目录（MENU_DEFAULT）里的每一项用稳定 id 标识；菜单项的功能字段始终取自目录，
 * 因此改名/挪组不会丢 pageKey/path/type/hint。
 * 增删对象仅限「一级菜单（分组）」；菜单项本身不支持增删。
 */

// —— 默认菜单（结构 + 功能字段 + 稳定 id）——
// 一级：PC / MC / 物料员 按岗位；仅挂已有页面，无对应功能的三级菜单不加。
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
            label: '投产需求汇总：全员浏览 / 全量维护',
            desc: '投产需求汇总',
            path: '/pvaProdDemandPlan/',
            type: 'warning',
            hint: '登录即可看全版本；上传/全量导出仍限维护账号'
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
          { id: 'modelProdSales', pageKey: 'modelProdSales', label: '机种产销数据表 · 公式版/数据版', desc: '产销汇总', path: '/modelProdSales', type: 'danger', hint: '页面授权分「普通 / 管理」；管理可看全部并汇总' }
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
          { id: 'pvaBottleneckDetail', pageKey: 'pvaBottleneckDetail', label: '瓶颈明细：上传 Excel 原始表 / 按人替换 / 导出', desc: '瓶颈明细', path: '/pvaBottleneckDetail/', type: 'warning', hint: '大替代组、投产计划、BOM、库存等 9 张原始表' },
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
        hint: '按 PPT 六页版式 Tab 切换（样式稿）'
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
    title: '文件与版本',
    items: [
      { id: 'scriptVault', pageKey: 'scriptVault', label: '宏代码 Excel 存档与版本', desc: '宏 Excel 版本库', path: '/scriptVault', type: 'info' },
      { id: 'fileVault', pageKey: 'fileVault', label: '分类归档 · 覆盖留历史 · 登录态本地保存', desc: '文件库', path: '/fileVault/', type: 'info', featured: true, badge: '需登录', badgeType: 'warning', hint: '与本页共用同一登录态' }
    ]
  },
  {
    id: 'systemPerm',
    title: '系统与权限',
    requireSuperAdmin: true,
    items: [
      { id: 'userManageAccounts', pageKey: 'userManage', label: '全局账号：新增、改名、改密、启禁用', desc: '账号管理', path: '/userManage/?tab=accounts', type: 'warning' },
      { id: 'userManageOutth', pageKey: 'userManage', label: 'OutTH 台账角色：超管 / PMC / 物料管理员 / 查看', desc: '外发泰国权限', path: '/userManage/?tab=outTH', type: 'warning' },
      { id: 'userManagePageAccess', pageKey: 'userManage', label: '角色可见页面 + 用户挂角色', desc: '权限管理', path: '/userManage/?tab=pageAccess', type: 'warning' },
      { id: 'botNotify', pageKey: 'botNotify', label: '飞书机器人：新增机器人 / 推送群 / 模板（数据库）', desc: '机器人配置', path: '/botNotify/', type: 'warning' },
      { id: 'feishuManage', pageKey: 'feishuManage', label: '飞书登录：连接自检 / 授权用户档案', desc: '飞书管理', path: '/feishuManage/', type: 'warning' },
      { id: 'deployVersion', pageKey: 'deployVersion', label: 'Ubuntu 部署版本：查看 / 切换 / 回滚', desc: '版本中控', path: '/deployVersion/', type: 'warning' },
      { id: 'sysRecords', pageKey: 'sysRecords', label: '业务审计 / 异常 / SQL补丁 / 飞书推送', desc: '系统记录中心', path: '/sysRecords/', type: 'warning' },
      { id: 'scheduledTasks', pageKey: 'scheduledTasks', label: 'Cron / 间隔任务一览 · 运行态', desc: '定时任务', path: '/scheduledTasks/', type: 'warning' },
      { id: 'menuConfig', pageKey: 'menuConfig', label: '管理中心侧边菜单：重命名 / 排序', desc: '菜单配置', path: '/menuConfig/', type: 'warning' }
    ]
  }
]

// —— 图标：按稳定 id 映射，避免重命名后图标丢失 ——
const MENU_ICONS = {
  pcPlan: '<rect x="4" y="5" width="16" height="15" rx="2"/><path d="M8 3v4M16 3v4M4 11h16"/><path d="M8 15h3M14 15h2"/>',
  mcControl: '<path d="M4 8h16v11H4z"/><path d="M8 8V6a4 4 0 0 1 8 0v2"/><path d="M9 13h6"/>',
  materialExec: '<circle cx="9" cy="7" r="3"/><path d="M4 20c0-3.2 2.5-5.5 5-5.5"/><path d="M14 11h6l-1.2 7H13.5"/><path d="M16 11V9.5"/>',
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
  systemPerm: '<path d="M12 3.5 5.5 6.2v5.6c0 3.8 2.6 6.6 6.5 7.7 3.9-1.1 6.5-3.9 6.5-7.7V6.2L12 3.5Z"/>'
}

export function groupIconSvg(group) {
  const id = group?.id
  if (id && MENU_ICONS[id]) return MENU_ICONS[id]
  return MENU_ICONS.other
}

// —— 目录索引 ——
const GROUP_CATALOG = new Map(MENU_DEFAULT.map((g) => [g.id, g]))
const ITEM_CATALOG = new Map()
;(function indexItems() {
  MENU_DEFAULT.forEach((g) => {
    if (g.sections?.length) {
      g.sections.forEach((s) => (s.items || []).forEach((i) => ITEM_CATALOG.set(i.id, i)))
    } else {
      (g.items || []).forEach((i) => ITEM_CATALOG.set(i.id, i))
    }
  })
})()

/** 目录里全部菜单项（用于「未分组」列表），顺序保持菜单默认顺序。 */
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

function buildCatalogItem(ci) {
  if (!ci || !ci.id) return null
  const def = ITEM_CATALOG.get(ci.id)
  if (!def) return null
  return {
    ...def,
    id: ci.id,
    label: ci.label != null ? ci.label : def.label,
    desc: ci.desc != null ? ci.desc : def.desc
  }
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
 * 无配置时返回默认结构。有配置时严格只渲染配置中的一级分组（不再自动补 MENU_DEFAULT）。空分组/空子分组会被过滤。
 */
export function buildMenu(config) {
  if (config == null) return cloneMenu(MENU_DEFAULT)
  const list = Array.isArray(config.groups) ? config.groups : []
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
        g.sections = cg.sections
          .map((cs) => ({
            id: cs.id,
            title: cs.title != null ? cs.title : findSectionTitle(cg.id, cs.id),
            items: (cs.items || []).map(buildCatalogItem).filter(Boolean)
          }))
          .filter((s) => s.items.length)
      } else {
        g.items = (cg.items || []).map(buildCatalogItem).filter(Boolean)
      }
      return g
    })
    .filter((g) => g && (g.items.length || g.sections.length))
  // 侧边栏严格以已保存配置为准：配置里没有的一级分组不再从 MENU_DEFAULT 自动挂上。
  // MENU_DEFAULT 仅作：无配置时的整树回退，以及按 id 补齐菜单项的 pageKey/path/type/hint。
  // 例外：超管分组（系统与权限）里，目录新增但配置未收录的项自动补上，避免超管侧栏缺入口。
  return appendMissingSuperAdminItems(built)
}

/**
 * 把 MENU_DEFAULT 中 requireSuperAdmin 分组里「配置尚未收录」的菜单项追加到对应分组末尾。
 * 不新建一级分组；不改普通业务菜单的严格配置行为。
 */
function appendMissingSuperAdminItems(built) {
  if (!Array.isArray(built) || !built.length) return built
  for (const defGroup of MENU_DEFAULT) {
    if (!defGroup?.requireSuperAdmin) continue
    const target = built.find((g) => g && g.id === defGroup.id)
    if (!target) continue

    const present = new Set()
    const mark = (items) => {
      for (const it of items || []) {
        if (it?.id) present.add(it.id)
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
      // 配置用了子分组时，缺项挂到最后一个子分组，避免无处可放
      const last = target.sections[target.sections.length - 1]
      last.items = [...(last.items || []), ...missing]
    } else {
      target.items = [...(target.items || []), ...missing]
    }
  }
  return built
}

/**
 * 生成 pageKey → {title, groupName} 的显示映射，让「权限管理」等列表与侧边栏共用同一份菜单名。
 * 仅当某 pageKey 恰好对应一个菜单项时才提供覆盖；多入口（如 userManage 三个入口共用一个 pageKey）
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
 * 生成「配置页」用的可编辑模型：分组增删/顺序为配置为准；子分组（二级菜单）与
 * 菜单项都按配置直接还原。菜单项只保留 {id,label,desc}。
 */
export function buildEditableGroups(config) {
  const src = config == null ? MENU_DEFAULT : (Array.isArray(config.groups) ? config.groups : [])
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
      items: (s.items || []).map(editableItem)
    }))
  } else {
    g.items = (cg.items || []).map(editableItem)
  }
  return g
}

function editableItem(i) {
  return { id: i.id, label: i.label, desc: i.desc }
}

// —— 序列化 ——

function serializeItem(i) {
  return { id: i.id, label: i.label, desc: i.desc }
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