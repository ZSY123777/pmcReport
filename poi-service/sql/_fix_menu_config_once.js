/**
 * 一次性修复/写入 menu_config：用会话中导出的正确 JSON 合并待开发节点，
 * 写出 UTF-8 BOM 的 patch SQL，并提示仅执行一次。
 */
const fs = require('fs')
const path = require('path')
const { serializeMenuConfig, buildEditableGroups } = require('../../budget/src/shared/menuConfig.js')

// 第一次从 BudgetDB 正确读出的配置（补丁编码损坏前）
const base = {
  version: 2,
  groups: [
    {
      id: 'dataPlan',
      title: '数据总览',
      sections: [
        {
          id: 'sec_custom_1793266554762',
          title: '预算|物耗',
          items: [
            { id: 'budget', label: 'Budget 总览与数据管理', desc: '年度预算' },
            { id: 'materialCost', label: '月度物料成本', desc: '物耗' }
          ]
        },
        {
          id: 'sec_custom_1793266634081',
          title: '数据分析',
          items: [
            {
              id: 'quarterlyReport',
              label: '季度报告：研发费用 / 价值分布 / OPO / 库存 / WIP',
              desc: 'Y26季度报告'
            }
          ]
        }
      ]
    },
    {
      id: 'pcPlan',
      title: '生产计划',
      sections: [
        {
          id: 'pcProdPlan',
          title: '生产计划',
          items: [
            {
              id: 'pvaProdDemandPlan',
              label: '投产需求汇总：全员浏览 / 全量维护',
              desc: '投产需求汇总'
            },
            {
              id: 'pvaProdDemandPlanPersonal',
              label: '投产需求个人填写：PC 权限 · 计划输入与良率',
              desc: '投产需求个人填写'
            },
            {
              id: 'modelProdSales',
              label: '机种产销数据表 · 公式版/数据版',
              desc: '产销汇总'
            }
          ]
        },
        {
          id: 'pcWorkOrder',
          title: '工单管理',
          items: [
            {
              id: 'webFetch',
              label: '批量拉取 Pit Time / Outbound · 导出 Excel',
              desc: '工单统计批量'
            },
            {
              id: 'webFetch2',
              label: '批量拉取 Process 制程汇总 · 导出 Excel',
              desc: '工单制程批量'
            }
          ]
        },
        {
          id: 'pcOrder',
          title: '订单管理',
          items: [{ id: 'order', label: '订单管理', desc: 'Order' }]
        }
      ]
    },
    {
      id: 'mcControl',
      title: '物料计划',
      sections: [
        {
          id: 'mcShortage',
          title: '缺料管理',
          items: [
            {
              id: 'pvaBottleneckDetail',
              label: '瓶颈明细：上传 Excel 原始表 / 按人替换 / 导出',
              desc: '瓶颈明细'
            },
            {
              id: 'pvaDemandSummary',
              label: 'RD需求汇总：上传 RD SMT 模版 / 全表替换',
              desc: 'RD需求汇总'
            }
          ]
        },
        { id: 'mcDemand', title: '物料需求管理', items: [] },
        {
          id: 'mcProcurement',
          title: '项目价值分析',
          items: [
            {
              id: 'pvaOpoEdit',
              label: 'OPO 明细：MC/PC 维护 / 导出 Excel 提交',
              desc: 'OPO明细'
            },
            {
              id: 'pvaUpload',
              label: '基础表数据维护：库存 / OPO / WIP / 物耗等',
              desc: '基础表数据维护'
            },
            {
              id: 'pvaReport',
              label: '按 VersionNo 查询分类汇总、分析汇总并导出',
              desc: '分析汇总查询'
            },
            {
              id: 'pvaDashboard',
              label: '库存 / WIP / OPO / 消耗结构可视化',
              desc: '分析看板'
            },
            {
              id: 'pvaInventoryEdit',
              label: 'SAP 库存明细：在线维护 / 导出 Excel 提交',
              desc: '库存明细'
            }
          ]
        },
        { id: 'mcReport', title: '物控报表', items: [] },
        {
          id: 'mcException',
          title: '工具管理',
          items: [{ id: 'bomCalc', label: '替代料梳理脚本', desc: '替代组分组' }]
        },
        {
          id: 'sec_custom_1793265829974',
          title: '料号数据查询',
          items: [
            {
              id: 'mtrPartQuery',
              label: '按料号批量查询项目/制造商信息',
              desc: '料号对应项目查询'
            },
            {
              id: 'modelProjQuery',
              label: 'ICoRD 机种、项目与物料对应关系',
              desc: '机种项目物料关系查询'
            }
          ]
        }
      ]
    },
    {
      id: 'materialExec',
      title: '调拨仓',
      sections: [
        {
          id: 'meInventory',
          title: '外发管理',
          items: [{ id: 'outTH', label: '外发泰国-台账', desc: '外发泰国' }]
        }
      ]
    },
    {
      id: 'custom_1793342934014',
      title: 'MRP',
      sections: [
        {
          id: 'sec_custom_1793343016155',
          title: 'MRP基础数据',
          items: [
            {
              id: 'rdDemandShare',
              label: 'RD需求汇总：共享目录 xlsx，按导入日留档',
              desc: 'RD需求共享'
            },
            {
              id: 'materialStockExport',
              label: '材料库存导出',
              desc: '材料库存'
            }
          ]
        }
      ]
    },
    {
      id: 'fileVersion',
      title: '文件存储',
      items: [
        {
          id: 'scriptVault',
          label: '宏代码 Excel 存档与版本',
          desc: '宏 Excel 版本库'
        },
        {
          id: 'fileVault',
          label: '分类归档 · 覆盖留历史 · 登录态本地保存',
          desc: '文件库'
        }
      ]
    },
    {
      id: 'systemPerm',
      title: '系统管理',
      items: [
        {
          id: 'userManageAccounts',
          label: '全局账号：新增、改名、改密、启禁用',
          desc: '账号管理'
        },
        {
          id: 'userManageOutth',
          label: 'OutTH 台账角色：超管 / PMC / 物料管理员 / 查看',
          desc: '外发泰国权限'
        },
        {
          id: 'userManagePageAccess',
          label: '角色可见页面 + 用户挂角色',
          desc: '权限管理'
        },
        {
          id: 'botNotify',
          label: '飞书机器人：新增机器人 / 推送群 / 模板（数据库）',
          desc: '机器人配置'
        },
        {
          id: 'deployVersion',
          label: 'Ubuntu 部署版本：查看 / 切换 / 回滚',
          desc: '版本中控'
        },
        {
          id: 'sysRecords',
          label: '业务审计 / 异常 / SQL补丁 / 飞书推送',
          desc: '系统记录中心'
        },
        {
          id: 'scheduledTasks',
          label: 'Cron / 间隔任务一览 · 运行态',
          desc: '定时任务'
        },
        {
          id: 'menuConfig',
          label: '管理中心侧边菜单：重命名 / 排序',
          desc: '菜单配置'
        }
      ]
    },
    {
      id: 'custom_1793265364144',
      title: '待使用菜单',
      items: [
        {
          id: 'demandPlan',
          label: '投产需求计划 · 产销表（线上）',
          desc: '产销表（线上）'
        },
        { id: 'lplan', label: '瓶颈管理', desc: '物料总需求' },
        {
          id: 'arrivePlanFill',
          label: '按项目成套拆分并展开到料计划',
          desc: '到料计划展开'
        },
        {
          id: 'bottleneck',
          label: '6.24 集成数据（公式版）',
          desc: '瓶颈集成'
        },
        { id: 'gapSwap', label: '导入 Excel 对调', desc: 'GAP Swap' },
        { id: 'allocate', label: '瓶颈删除 T 周脚本', desc: 'Allocate' }
      ]
    },
    {
      id: 'test',
      title: '测试菜单',
      items: [
        {
          id: 'agentCommand',
          label: '下发/查询 Agent 指令 · 联调测试',
          desc: '测试 Agent'
        }
      ]
    }
  ]
}

const scaffold = buildEditableGroups(null).filter(
  (g) => g.id === 'materialPlan' || g.id === 'transferWh'
)
const scJson = serializeMenuConfig(scaffold).groups
for (const g of scJson) {
  const walk = (items) =>
    (items || []).forEach((it) => {
      if (String(it.id || '').startsWith('mp') || String(it.id || '').startsWith('tw')) {
        it.custom = true
        it.pageKey = it.pageKey || it.id
      }
    })
  ;(g.sections || []).forEach((s) => walk(s.items))
  walk(g.items)
}
const byId = Object.fromEntries(scJson.map((g) => [g.id, g]))

function existingIds(group) {
  const ids = new Set()
  const mark = (items) => (items || []).forEach((i) => i?.id && ids.add(i.id))
  ;(group.sections || []).forEach((s) => mark(s.items))
  mark(group.items)
  return ids
}

function mergeSections(target, source) {
  if (!target.sections) target.sections = []
  const present = existingIds(target)
  for (const sec of source.sections || []) {
    const existingSec = target.sections.find((s) => s.id === sec.id || s.title === sec.title)
    if (existingSec) {
      if (!existingSec.items) existingSec.items = []
      for (const it of sec.items || []) {
        if (!present.has(it.id)) {
          existingSec.items.push(it)
          present.add(it.id)
        }
      }
    } else {
      const items = (sec.items || []).filter((it) => !present.has(it.id))
      items.forEach((it) => present.add(it.id))
      if (items.length) target.sections.push({ id: sec.id, title: sec.title, items })
    }
  }
}

const cfg = JSON.parse(JSON.stringify(base))
const mp = cfg.groups.find((g) => g.id === 'mcControl')
const tw = cfg.groups.find((g) => g.id === 'materialExec')
mp.title = '物料计划'
tw.title = '调拨仓'
mergeSections(mp, byId.materialPlan)
mergeSections(tw, byId.transferWh)

const outJson = JSON.stringify(cfg)
const sqlLiteral = outJson.replace(/'/g, "''")

const sql = `-- 菜单配置：补齐「物料计划」「调拨仓」导图缺项（待开发）
-- 表：dbo.menu_config（config_key = main）
-- 【只执行一次】已写入后不要再跑，否则会覆盖之后在菜单配置页的改动。
-- 防重复：若已含 mpBasicData 则跳过。

IF OBJECT_ID(N'dbo.menu_config', N'U') IS NULL
BEGIN
    RAISERROR(N'menu_config 表不存在，请先执行 menu_config.sql', 16, 1);
    RETURN;
END
GO

IF EXISTS (
    SELECT 1 FROM dbo.menu_config
    WHERE config_key = N'main'
      AND config_json LIKE N'%mpBasicData%'
      AND config_json LIKE N'%基础数据（待开发）%'
)
BEGIN
    PRINT N'[skip] menu_config 已含物料计划待开发节点，本补丁只执行一次，已跳过';
END
ELSE
BEGIN
    UPDATE dbo.menu_config
    SET config_json = N'${sqlLiteral}',
        updated_by = N'sql-patch-once',
        updated_at = SYSUTCDATETIME()
    WHERE config_key = N'main';

    IF @@ROWCOUNT = 0
    BEGIN
        INSERT INTO dbo.menu_config (config_key, config_json, updated_by, created_at, updated_at)
        VALUES (N'main', N'${sqlLiteral}', N'sql-patch-once', SYSUTCDATETIME(), SYSUTCDATETIME());
    END

    PRINT N'[ok] menu_config 已写入物料计划/调拨仓待开发节点（仅此一次）';
END
GO
`

const outSql = path.join(__dirname, 'patch_menu_material_plan_transfer_wh.sql')
// UTF-8 BOM，便于 SSMS / sqlcmd 正确识别中文
fs.writeFileSync(outSql, '\ufeff' + sql, 'utf8')
fs.writeFileSync(path.join(__dirname, '_menu_config_once.json'), outJson, 'utf8')

const pendingMp = mp.sections.filter((s) => String(s.id || '').startsWith('mp'))
const pendingTw = tw.sections.filter((s) => String(s.id || '').startsWith('tw'))
console.log('wrote', outSql)
console.log(
  '物料计划 +sections',
  pendingMp.map((s) => `${s.title}(${s.items.length})`).join(', ')
)
console.log(
  '调拨仓 +sections',
  pendingTw.map((s) => `${s.title}(${s.items.length})`).join(', ')
)
console.log('sample', mp.sections.find((s) => s.id === 'mpMasterData').items[0].desc)
