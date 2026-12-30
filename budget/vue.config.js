const { defineConfig } = require('@vue/cli-service')
const path = require('path')
const AutoImport = require('unplugin-auto-import/webpack')
const Components = require('unplugin-vue-components/webpack')
const { ElementPlusResolver } = require('unplugin-vue-components/resolvers')

const isProduction = process.env.NODE_ENV === 'production'
const targetPage = process.env.VUE_CLI_SERVICE_PAGE || process.env.npm_config_page

// 所有页面配置
const allPages = {
  main: {
    entry: 'src/pages/main/main.js',
    template: 'public/index.html',
    filename: 'main/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'main']
  },
  budget: {
    entry: 'src/pages/budget/main.js',
    template: 'public/index.html',
    filename: 'budget/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'budget']
  },
  materialCost: {
    entry: 'src/pages/materialCost/main.js',
    template: 'public/index.html',
    filename: 'materialCost/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'materialCost']
  },
  bomCalc: {
    entry: 'src/pages/bomCalc/main.js',
    template: 'public/index.html',
    filename: 'bomCalc/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'bomCalc']
  },
  allocate: {
    entry: 'src/pages/allocate/main.js',
    template: 'public/index.html',
    filename: 'allocate/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'allocate']
  },
  lplan: {
    entry: 'src/pages/lplan/main.js',
    template: 'public/index.html',
    filename: 'lplan/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'lplan']
  },
  demandPlan: {
    entry: 'src/pages/demandPlan/main.js',
    template: 'public/index.html',
    filename: 'demandPlan/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'demandPlan']
  },
  outTH: {
    entry: 'src/pages/outTH/main.js',
    template: 'public/index.html',
    filename: 'outTH/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'outTH']
  },
  order: {
    entry: 'src/pages/order/main.js',
    template: 'public/index.html',
    filename: 'order/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'order']
  },
  gapSwap: {
    entry: 'src/pages/gapSwap/main.js',
    template: 'public/index.html',
    filename: 'gapSwap/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'gapSwap']
  },
  bottleneck: {
    entry: 'src/pages/bottleneck/main.js',
    template: 'public/index.html',
    filename: 'bottleneck/index.html',
    title: '',
    chunks: ['chunk-vendors', 'chunk-common', 'bottleneck']
  },
  modelProdSales: {
    entry: 'src/pages/modelProdSales/main.js',
    template: 'public/index.html',
    filename: 'modelProdSales/index.html',
    title: '机种产销数据表',
    chunks: ['chunk-vendors', 'chunk-common', 'modelProdSales']
  },
  scriptVault: {
    entry: 'src/pages/scriptVault/main.js',
    template: 'public/index.html',
    filename: 'scriptVault/index.html',
    title: '宏 Excel 版本库',
    chunks: ['chunk-vendors', 'chunk-common', 'scriptVault']
  },
  macroInject: {
    entry: 'src/pages/macroInject/main.js',
    template: 'public/index.html',
    filename: 'macroInject/index.html',
    title: '宏注入',
    chunks: ['chunk-vendors', 'chunk-common', 'macroInject']
  },
  fileVault: {
    entry: 'src/pages/fileVault/main.js',
    template: 'public/index.html',
    filename: 'fileVault/index.html',
    title: '文件库',
    chunks: ['chunk-vendors', 'chunk-common', 'fileVault']
  },
  mtrMirrorProject: {
    entry: 'src/pages/mtrMirrorProject/main.js',
    template: 'public/index.html',
    filename: 'mtrMirrorProject/index.html',
    title: '项目关系',
    chunks: ['chunk-vendors', 'chunk-common', 'mtrMirrorProject']
  },
  mtrMirrorBasic: {
    entry: 'src/pages/mtrMirrorBasic/main.js',
    template: 'public/index.html',
    filename: 'mtrMirrorBasic/index.html',
    title: '物料基础',
    chunks: ['chunk-vendors', 'chunk-common', 'mtrMirrorBasic']
  },
  mtrMirrorMpn: {
    entry: 'src/pages/mtrMirrorMpn/main.js',
    template: 'public/index.html',
    filename: 'mtrMirrorMpn/index.html',
    title: '制造商料号',
    chunks: ['chunk-vendors', 'chunk-common', 'mtrMirrorMpn']
  },
  mtrMirrorRevs: {
    entry: 'src/pages/mtrMirrorRevs/main.js',
    template: 'public/index.html',
    filename: 'mtrMirrorRevs/index.html',
    title: '物料版本',
    chunks: ['chunk-vendors', 'chunk-common', 'mtrMirrorRevs']
  },
  userManage: {
    entry: 'src/pages/userManage/main.js',
    template: 'public/index.html',
    filename: 'userManage/index.html',
    title: '账号管理',
    chunks: ['chunk-vendors', 'chunk-common', 'userManage']
  },
  outThPerm: {
    entry: 'src/pages/outThPerm/main.js',
    template: 'public/index.html',
    filename: 'outThPerm/index.html',
    title: '外发泰国权限',
    chunks: ['chunk-vendors', 'chunk-common', 'outThPerm']
  },
  accessMatrix: {
    entry: 'src/pages/accessMatrix/main.js',
    template: 'public/index.html',
    filename: 'accessMatrix/index.html',
    title: '权限矩阵',
    chunks: ['chunk-vendors', 'chunk-common', 'accessMatrix']
  },
  permReport: {
    entry: 'src/pages/permReport/main.js',
    template: 'public/index.html',
    filename: 'permReport/index.html',
    title: '权限报表',
    chunks: ['chunk-vendors', 'chunk-common', 'permReport']
  },
  botNotify: {
    entry: 'src/pages/botNotify/main.js',
    template: 'public/index.html',
    filename: 'botNotify/index.html',
    title: '机器人推送',
    chunks: ['chunk-vendors', 'chunk-common', 'botNotify']
  },
  feishuManage: {
    entry: 'src/pages/feishuManage/main.js',
    template: 'public/index.html',
    filename: 'feishuManage/index.html',
    title: '飞书管理',
    chunks: ['chunk-vendors', 'chunk-common', 'feishuManage']
  },
  deployVersion: {
    entry: 'src/pages/deployVersion/main.js',
    template: 'public/index.html',
    filename: 'deployVersion/index.html',
    title: '版本中控',
    chunks: ['chunk-vendors', 'chunk-common', 'deployVersion']
  },
  sysRecords: {
    entry: 'src/pages/sysRecords/main.js',
    template: 'public/index.html',
    filename: 'sysRecords/index.html',
    title: '系统记录中心',
    chunks: ['chunk-vendors', 'chunk-common', 'sysRecords']
  },
  sysDevProgress: {
    entry: 'src/pages/sysDevProgress/main.js',
    template: 'public/index.html',
    filename: 'sysDevProgress/index.html',
    title: '系统开发进度汇总',
    chunks: ['chunk-vendors', 'chunk-common', 'sysDevProgress']
  },
  scheduledTasks: {
    entry: 'src/pages/scheduledTasks/main.js',
    template: 'public/index.html',
    filename: 'scheduledTasks/index.html',
    title: '定时任务',
    chunks: ['chunk-vendors', 'chunk-common', 'scheduledTasks']
  },
  webFetch: {
    entry: 'src/pages/webFetch/main.js',
    template: 'public/index.html',
    filename: 'webFetch/index.html',
    title: '工单统计拉取',
    chunks: ['chunk-vendors', 'chunk-common', 'webFetch']
  },
  webFetch2: {
    entry: 'src/pages/webFetch2/main.js',
    template: 'public/index.html',
    filename: 'webFetch2/index.html',
    title: '工单统计拉取（副本）',
    chunks: ['chunk-vendors', 'chunk-common', 'webFetch2']
  },
  workOrderFetch: {
    entry: 'src/pages/workOrderFetch/main.js',
    template: 'public/index.html',
    filename: 'workOrderFetch/index.html',
    title: '工单统计数据接口',
    chunks: ['chunk-vendors', 'chunk-common', 'workOrderFetch']
  },
  smtDeliveryRate: {
    entry: 'src/pages/smtDeliveryRate/main.js',
    template: 'public/index.html',
    filename: 'smtDeliveryRate/index.html',
    title: 'SMT交付达成率',
    chunks: ['chunk-vendors', 'chunk-common', 'smtDeliveryRate']
  },
  pcbDeliveryRate: {
    entry: 'src/pages/pcbDeliveryRate/main.js',
    template: 'public/index.html',
    filename: 'pcbDeliveryRate/index.html',
    title: 'PCB达成率',
    chunks: ['chunk-vendors', 'chunk-common', 'pcbDeliveryRate']
  },
  twInventoryBoard: {
    entry: 'src/pages/twInventoryBoard/main.js',
    template: 'public/index.html',
    filename: 'twInventoryBoard/index.html',
    title: '盘点结果',
    chunks: ['chunk-vendors', 'chunk-common', 'twInventoryBoard']
  },
  twOutsourceCoord: {
    entry: 'src/pages/twOutsourceCoord/main.js',
    template: 'public/index.html',
    filename: 'twOutsourceCoord/index.html',
    title: '外协调料',
    chunks: ['chunk-vendors', 'chunk-common', 'twOutsourceCoord']
  },
  mpExpiryRecheck: {
    entry: 'src/pages/mpExpiryRecheck/main.js',
    template: 'public/index.html',
    filename: 'mpExpiryRecheck/index.html',
    title: '过期重检',
    chunks: ['chunk-vendors', 'chunk-common', 'mpExpiryRecheck']
  },
  mpProjectBom: {
    entry: 'src/pages/mpProjectBom/main.js',
    template: 'public/index.html',
    filename: 'mpProjectBom/index.html',
    title: '项目BOM清单',
    chunks: ['chunk-vendors', 'chunk-common', 'mpProjectBom']
  },
  mpProjSapModel: {
    entry: 'src/pages/mpProjSapModel/main.js',
    template: 'public/index.html',
    filename: 'mpProjSapModel/index.html',
    title: '机种维护',
    chunks: ['chunk-vendors', 'chunk-common', 'mpProjSapModel']
  },
  mpReqMgmt: {
    entry: 'src/pages/mpReqMgmt/main.js',
    template: 'public/index.html',
    filename: 'mpReqMgmt/index.html',
    title: '需求管理',
    chunks: ['chunk-vendors', 'chunk-common', 'mpReqMgmt']
  },
  mpPlanCalc: {
    entry: 'src/pages/mpPlanCalc/main.js',
    template: 'public/index.html',
    filename: 'mpPlanCalc/index.html',
    title: '物料计划',
    chunks: ['chunk-vendors', 'chunk-common', 'mpPlanCalc']
  },
  mpOrderDelivery: {
    entry: 'src/pages/mpOrderDelivery/main.js',
    template: 'public/index.html',
    filename: 'mpOrderDelivery/index.html',
    title: '下单与交期跟踪',
    chunks: ['chunk-vendors', 'chunk-common', 'mpOrderDelivery']
  },
  mpBottleneckBoard: {
    entry: 'src/pages/mpBottleneckBoard/main.js',
    template: 'public/index.html',
    filename: 'mpBottleneckBoard/index.html',
    title: '瓶颈物料看板',
    chunks: ['chunk-vendors', 'chunk-common', 'mpBottleneckBoard']
  },
  mtrPartQuery: {
    entry: 'src/pages/mtrPartQuery/main.js',
    template: 'public/index.html',
    filename: 'mtrPartQuery/index.html',
    title: '料号信息查询',
    chunks: ['chunk-vendors', 'chunk-common', 'mtrPartQuery']
  },
  arrivePlanFill: {
    entry: 'src/pages/arrivePlanFill/main.js',
    template: 'public/index.html',
    filename: 'arrivePlanFill/index.html',
    title: '到料计划展开',
    chunks: ['chunk-vendors', 'chunk-common', 'arrivePlanFill']
  },
  pvaUpload: {
    entry: 'src/pages/pvaUpload/main.js',
    template: 'public/index.html',
    filename: 'pvaUpload/index.html',
    title: '基础表数据维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaUpload']
  },
  pvaAutoFetch: {
    entry: 'src/pages/pvaAutoFetch/main.js',
    template: 'public/index.html',
    filename: 'pvaAutoFetch/index.html',
    title: '项目价值分析原始表自动抓取',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaAutoFetch']
  },
  pvaReport: {
    entry: 'src/pages/pvaReport/main.js',
    template: 'public/index.html',
    filename: 'pvaReport/index.html',
    title: '分析汇总查询',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaReport']
  },
  pvaDashboard: {
    entry: 'src/pages/pvaDashboard/main.js',
    template: 'public/index.html',
    filename: 'pvaDashboard/index.html',
    title: '分析看板',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaDashboard']
  },
  pvaProjectList: {
    entry: 'src/pages/pvaProjectList/main.js',
    template: 'public/index.html',
    filename: 'pvaProjectList/index.html',
    title: '项目清单维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaProjectList']
  },
  pvaInventoryEdit: {
    entry: 'src/pages/pvaInventoryEdit/main.js',
    template: 'public/index.html',
    filename: 'pvaInventoryEdit/index.html',
    title: 'SAP库存明细维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaInventoryEdit']
  },
  pvaOpoEdit: {
    entry: 'src/pages/pvaOpoEdit/main.js',
    template: 'public/index.html',
    filename: 'pvaOpoEdit/index.html',
    title: 'OPO明细维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaOpoEdit']
  },
  pvaInventoryExport: {
    entry: 'src/pages/pvaInventoryExport/main.js',
    template: 'public/index.html',
    filename: 'pvaInventoryExport/index.html',
    title: 'SAP库存明细导出',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaInventoryExport']
  },
  pvaBottleneckDetail: {
    entry: 'src/pages/pvaBottleneckDetail/main.js',
    template: 'public/index.html',
    filename: 'pvaBottleneckDetail/index.html',
    title: '瓶颈明细',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaBottleneckDetail']
  },
  pvaArrivalPlanSheet: {
    entry: 'src/pages/pvaArrivalPlanSheet/main.js',
    template: 'public/index.html',
    filename: 'pvaArrivalPlanSheet/index.html',
    title: 'TOP7到料计划（飞书版）',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaArrivalPlanSheet']
  },
  pvaArrivalPlanArchive: {
    entry: 'src/pages/pvaArrivalPlanArchive/main.js',
    template: 'public/index.html',
    filename: 'pvaArrivalPlanArchive/index.html',
    title: 'TOP7瓶颈明细汇总',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaArrivalPlanArchive']
  },
  pvaDataClean: {
    entry: 'src/pages/pvaDataClean/main.js',
    template: 'public/index.html',
    filename: 'pvaDataClean/index.html',
    title: '数据清洗',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaDataClean']
  },
  pvaArrivalPlanMine: {
    entry: 'src/pages/pvaArrivalPlanMine/main.js',
    template: 'public/index.html',
    filename: 'pvaArrivalPlanMine/index.html',
    title: 'TOP7瓶颈到料计划',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaArrivalPlanMine']
  },
  pvaArrivalPlanMc: {
    entry: 'src/pages/pvaArrivalPlanMc/main.js',
    template: 'public/index.html',
    filename: 'pvaArrivalPlanMc/index.html',
    title: 'TOP7瓶颈明细MC填写',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaArrivalPlanMc']
  },
  pvaArrivalPlanBitable: {
    entry: 'src/pages/pvaArrivalPlanBitable/main.js',
    template: 'public/index.html',
    filename: 'pvaArrivalPlanBitable/index.html',
    title: '到料计划',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaArrivalPlanBitable']
  },
  pvaDemandSummary: {
    entry: 'src/pages/pvaDemandSummary/main.js',
    template: 'public/index.html',
    filename: 'pvaDemandSummary/index.html',
    title: 'RD需求汇总',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaDemandSummary']
  },
  pvaMrpBomMaintain: {
    entry: 'src/pages/pvaMrpBomMaintain/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpBomMaintain/index.html',
    title: 'BOM维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpBomMaintain']
  },
  pvaMpBomMaintain: {
    entry: 'src/pages/pvaMpBomMaintain/main.js',
    template: 'public/index.html',
    filename: 'pvaMpBomMaintain/index.html',
    title: 'BOM维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMpBomMaintain']
  },
  pvaMpDemandSummary: {
    entry: 'src/pages/pvaMpDemandSummary/main.js',
    template: 'public/index.html',
    filename: 'pvaMpDemandSummary/index.html',
    title: '光学投产汇总',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMpDemandSummary']
  },
  pvaMpAltGroupLarge: {
    entry: 'src/pages/pvaMpAltGroupLarge/main.js',
    template: 'public/index.html',
    filename: 'pvaMpAltGroupLarge/index.html',
    title: '大替代组维护',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMpAltGroupLarge']
  },
  pvaMrpPlanInput: {
    entry: 'src/pages/pvaMrpPlanInput/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpPlanInput/index.html',
    title: '计划输入',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpPlanInput']
  },
  pvaMrpStockOpo: {
    entry: 'src/pages/pvaMrpStockOpo/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpStockOpo/index.html',
    title: '库存与在途',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpStockOpo']
  },
  pvaMrpInvUpload: {
    entry: 'src/pages/pvaMrpInvUpload/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpInvUpload/index.html',
    title: '库存原始表上传',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpInvUpload']
  },
  pvaMrpInventory: {
    entry: 'src/pages/pvaMrpInventory/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpInventory/index.html',
    title: '库存查询',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpInventory']
  },
  pvaMrpRouting: {
    entry: 'src/pages/pvaMrpRouting/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpRouting/index.html',
    title: '制程参数',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpRouting']
  },
  pvaMrpRun: {
    entry: 'src/pages/pvaMrpRun/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpRun/index.html',
    title: 'MRP 运算触发',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpRun']
  },
  pvaMrpResult: {
    entry: 'src/pages/pvaMrpResult/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpResult/index.html',
    title: 'MRP 运算结果',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpResult']
  },
  pvaMrpDemandGrid: {
    entry: 'src/pages/pvaMrpDemandGrid/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpDemandGrid/index.html',
    title: 'MRP 需求查询',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpDemandGrid']
  },
  pvaMrpDemand: {
    entry: 'src/pages/pvaMrpDemand/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpDemand/index.html',
    title: 'MRP 需求明细',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpDemand']
  },
  pvaMrpSupply: {
    entry: 'src/pages/pvaMrpSupply/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpSupply/index.html',
    title: 'MRP 供给明细',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpSupply']
  },
  pvaMrpNetting: {
    entry: 'src/pages/pvaMrpNetting/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpNetting/index.html',
    title: 'MRP 净需求扣减',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpNetting']
  },
  pvaMrpException: {
    entry: 'src/pages/pvaMrpException/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpException/index.html',
    title: 'MRP 例外信息',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpException']
  },
  pvaMrpPurchase: {
    entry: 'src/pages/pvaMrpPurchase/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpPurchase/index.html',
    title: 'MRP 采购建议',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpPurchase']
  },
  pvaMrpProduction: {
    entry: 'src/pages/pvaMrpProduction/main.js',
    template: 'public/index.html',
    filename: 'pvaMrpProduction/index.html',
    title: 'MRP 生产建议',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaMrpProduction']
  },
  pvaInventoryBlockUpload: {
    entry: 'src/pages/pvaInventoryBlockUpload/main.js',
    template: 'public/index.html',
    filename: 'pvaInventoryBlockUpload/index.html',
    title: '库存禁用',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaInventoryBlockUpload']
  },
  mpStockOpoQuery: {
    entry: 'src/pages/mpStockOpoQuery/main.js',
    template: 'public/index.html',
    filename: 'mpStockOpoQuery/index.html',
    title: '库存/OPO数据查询',
    chunks: ['chunk-vendors', 'chunk-common', 'mpStockOpoQuery']
  },
  mpBasicData: {
    entry: 'src/pages/mpBasicData/main.js',
    template: 'public/index.html',
    filename: 'mpBasicData/index.html',
    title: '物料主数据',
    chunks: ['chunk-vendors', 'chunk-common', 'mpBasicData']
  },
  pvaProdDemandPlan: {
    entry: 'src/pages/pvaProdDemandPlan/main.js',
    template: 'public/index.html',
    filename: 'pvaProdDemandPlan/index.html',
    title: '投产需求汇总',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaProdDemandPlan']
  },
  pvaProdDemandPlanPersonal: {
    entry: 'src/pages/pvaProdDemandPlanPersonal/main.js',
    template: 'public/index.html',
    filename: 'pvaProdDemandPlanPersonal/index.html',
    title: '投产需求个人填写',
    chunks: ['chunk-vendors', 'chunk-common', 'pvaProdDemandPlanPersonal']
  },
  agentCommand: {
    entry: 'src/pages/agentCommand/main.js',
    template: 'public/index.html',
    filename: 'agentCommand/index.html',
    title: 'Agent 调试',
    chunks: ['chunk-vendors', 'chunk-common', 'agentCommand']
  },
  materialStockExport: {
    entry: 'src/pages/materialStockExport/main.js',
    template: 'public/index.html',
    filename: 'materialStockExport/index.html',
    title: '材料库存导出',
    chunks: ['chunk-vendors', 'chunk-common', 'materialStockExport']
  },
  rdDemandShare: {
    entry: 'src/pages/rdDemandShare/main.js',
    template: 'public/index.html',
    filename: 'rdDemandShare/index.html',
    title: 'RD需求汇总',
    chunks: ['chunk-vendors', 'chunk-common', 'rdDemandShare']
  },
  menuConfig: {
    entry: 'src/pages/menuConfig/main.js',
    template: 'public/index.html',
    filename: 'menuConfig/index.html',
    title: '菜单配置',
    chunks: ['chunk-vendors', 'chunk-common', 'menuConfig']
  },
  orgChart: {
    entry: 'src/pages/orgChart/main.js',
    template: 'public/index.html',
    filename: 'orgChart/index.html',
    title: '组织架构图',
    chunks: ['chunk-vendors', 'chunk-common', 'orgChart']
  },
  talentReview: {
    entry: 'src/pages/talentReview/main.js',
    template: 'public/index.html',
    filename: 'talentReview/index.html',
    title: '组织人才盘点',
    chunks: ['chunk-vendors', 'chunk-common', 'talentReview']
  },
  quarterlyReport: {
    entry: 'src/pages/quarterlyReport/main.js',
    template: 'public/index.html',
    filename: 'quarterlyReport/index.html',
    title: 'Y26季度报告',
    chunks: ['chunk-vendors', 'chunk-common', 'quarterlyReport']
  }
}

// 根据环境变量选择要构建的页面
const pages = targetPage && allPages[targetPage] 
  ? { [targetPage]: allPages[targetPage] }
  : allPages

module.exports = defineConfig({
  transpileDependencies: [/@univerjs/, 'rxjs'],
  // 全量 MPA 生产构建页数多、单文件大；thread-loader / Terser Worker 并行易把堆打满（ERR_WORKER_OUT_OF_MEMORY）。
  // 仅生产构建走串行，开发 serve 不受影响。
  parallel: !isProduction,
  // ==================== 多页面配置 ====================
  pages: pages,

  // 根据环境变量自动设置 publicPath
  // 开发/测试环境: / (根路径)
  // 生产环境: /budget (部署在 /budget 路径下)
  publicPath: process.env.VUE_APP_PUBLIC_PATH || '/',
  
  outputDir: 'dist',
  assetsDir: 'static',
  lintOnSave: false,
  productionSourceMap: false,

  // Dart Sass 弃用 legacy JS API；使用 modern API 避免编译告警（见 https://sass-lang.com/d/legacy-js-api）
  css: {
    loaderOptions: {
      scss: {
        api: 'modern',
      },
      sass: {
        api: 'modern',
      },
    },
  },
  
  devServer: {
    port: 8091,
    static: {
      directory: path.join(__dirname, 'public'),
      publicPath: '/',
      watch: true
    },
    setupMiddlewares(middlewares, devServer) {
      devServer.app.get('/', (req, res) => {
        res.redirect(302, '/main/')
      })
      return middlewares
    },
    onListening(devServer) {
      const addr = devServer.server.address()
      const port = typeof addr === 'object' && addr ? addr.port : 0
      if (port !== 8091) {
        console.error(`[devServer] 需要端口 8091，当前为 ${port}。请先关闭占用 8091 的进程后重启。`)
        process.exit(1)
      }
    },
    // npm run dev --open 时直接进管理中心，避免打开裸 / 白屏
    open: '/main/',
    // 编译错误仍显示；关闭「运行时未捕获」全屏层（含 Element Plus 表格触发的 ResizeObserver 误报，真实异常见控制台）
    client: {
      overlay: {
        errors: true,
        warnings: false,
        runtimeErrors: false,
      },
    },
    historyApiFallback: {
      rewrites: [
        { from: /^\/$/, to: '/main/index.html' },
        { from: /^\/main/, to: '/main/index.html' },
        { from: /^\/budget/, to: '/budget/index.html' },
        { from: /^\/materialCost/, to: '/materialCost/index.html' },
        { from: /^\/bomCalc/, to: '/bomCalc/index.html' },
        { from: /^\/allocate/, to: '/allocate/index.html' },
        { from: /^\/lplan/, to: '/lplan/index.html' },
        { from: /^\/demandPlan/, to: '/demandPlan/index.html' },
        { from: /^\/outTH/, to: '/outTH/index.html' },
        { from: /^\/order/, to: '/order/index.html' },
        { from: /^\/gapSwap/, to: '/gapSwap/index.html' },
        { from: /^\/bottleneck/, to: '/bottleneck/index.html' },
        { from: /^\/modelProdSales/, to: '/modelProdSales/index.html' },
        { from: /^\/scriptVault/, to: '/scriptVault/index.html' },
        { from: /^\/macroInject/, to: '/macroInject/index.html' },
        { from: /^\/fileVault\/permission/, to: '/fileVault/index.html' },
        { from: /^\/fileVault\/login/, to: '/fileVault/index.html' },
        { from: /^\/fileVault/, to: '/fileVault/index.html' },
        { from: /^\/mtrMirrorProject/, to: '/mtrMirrorProject/index.html' },
        { from: /^\/mtrMirrorBasic/, to: '/mtrMirrorBasic/index.html' },
        { from: /^\/mtrMirrorMpn/, to: '/mtrMirrorMpn/index.html' },
        { from: /^\/mtrMirrorRevs/, to: '/mtrMirrorRevs/index.html' },
        { from: /^\/pvaInventoryBlockUpload/, to: '/pvaInventoryBlockUpload/index.html' },
        { from: /^\/mpStockOpoQuery/, to: '/mpStockOpoQuery/index.html' },
        { from: /^\/mpBasicData/, to: '/mpBasicData/index.html' },
        { from: /^\/userManage/, to: '/userManage/index.html' },
        { from: /^\/outThPerm/, to: '/outThPerm/index.html' },
        { from: /^\/accessMatrix/, to: '/accessMatrix/index.html' },
        { from: /^\/permReport/, to: '/permReport/index.html' },
        { from: /^\/botNotify/, to: '/botNotify/index.html' },
        { from: /^\/feishuManage/, to: '/feishuManage/index.html' },
        { from: /^\/deployVersion/, to: '/deployVersion/index.html' },
        { from: /^\/sysRecords/, to: '/sysRecords/index.html' },
        { from: /^\/sysDevProgress/, to: '/sysDevProgress/index.html' },
        { from: /^\/scheduledTasks/, to: '/scheduledTasks/index.html' },
        { from: /^\/webFetch2/, to: '/webFetch2/index.html' },
        { from: /^\/webFetch/, to: '/webFetch/index.html' },
        { from: /^\/workOrderFetch/, to: '/workOrderFetch/index.html' },
        { from: /^\/smtDeliveryRate/, to: '/smtDeliveryRate/index.html' },
        { from: /^\/pcbDeliveryRate/, to: '/pcbDeliveryRate/index.html' },
        { from: /^\/twInventoryBoard/, to: '/twInventoryBoard/index.html' },
        { from: /^\/twOutsourceCoord/, to: '/twOutsourceCoord/index.html' },
        { from: /^\/mpExpiryRecheck/, to: '/mpExpiryRecheck/index.html' },
        { from: /^\/mpProjectBom/, to: '/mpProjectBom/index.html' },
        { from: /^\/mpProjSapModel/, to: '/mpProjSapModel/index.html' },
        { from: /^\/mpReqMgmt/, to: '/mpReqMgmt/index.html' },
        { from: /^\/mpPlanCalc/, to: '/mpPlanCalc/index.html' },
        { from: /^\/mpOrderDelivery/, to: '/mpOrderDelivery/index.html' },
        { from: /^\/mpBottleneckBoard/, to: '/mpBottleneckBoard/index.html' },
        { from: /^\/mtrPartQuery/, to: '/mtrPartQuery/index.html' },
        { from: /^\/arrivePlanFill/, to: '/arrivePlanFill/index.html' },
        { from: /^\/pvaUpload/, to: '/pvaUpload/index.html' },
        { from: /^\/pvaAutoFetch/, to: '/pvaAutoFetch/index.html' },
        { from: /^\/pvaReport/, to: '/pvaReport/index.html' },
        { from: /^\/pvaDashboard/, to: '/pvaDashboard/index.html' },
        { from: /^\/pvaProjectList/, to: '/pvaProjectList/index.html' },
        { from: /^\/pvaInventoryEdit/, to: '/pvaInventoryEdit/index.html' },
        { from: /^\/pvaOpoEdit/, to: '/pvaOpoEdit/index.html' },
        { from: /^\/pvaInventoryExport/, to: '/pvaInventoryExport/index.html' },
        { from: /^\/pvaBottleneckDetail/, to: '/pvaBottleneckDetail/index.html' },
        { from: /^\/pvaDemandSummary/, to: '/pvaDemandSummary/index.html' },
        { from: /^\/agentCommand/, to: '/agentCommand/index.html' },
        { from: /^\/materialStockExport/, to: '/materialStockExport/index.html' },
        { from: /^\/rdDemandShare/, to: '/rdDemandShare/index.html' },
        { from: /^\/menuConfig/, to: '/menuConfig/index.html' },
        { from: /^\/orgChart/, to: '/orgChart/index.html' },
        { from: /^\/talentReview/, to: '/talentReview/index.html' },
        { from: /^\/quarterlyReport/, to: '/quarterlyReport/index.html' },
        { from: /^\/pvaProdDemandPlanPersonal/, to: '/pvaProdDemandPlanPersonal/index.html' },
        { from: /^\/pvaProdDemandPlan/, to: '/pvaProdDemandPlan/index.html' },
        { from: /^\/pvaArrivalPlanBitable/, to: '/pvaArrivalPlanBitable/index.html' },
        { from: /^\/pvaArrivalPlanSheet/, to: '/pvaArrivalPlanSheet/index.html' },
        { from: /^\/pvaArrivalPlanArchive/, to: '/pvaArrivalPlanArchive/index.html' },
        { from: /^\/pvaDataClean/, to: '/pvaDataClean/index.html' },
        { from: /^\/pvaArrivalPlanMine/, to: '/pvaArrivalPlanMine/index.html' },
        { from: /^\/pvaArrivalPlanMc/, to: '/pvaArrivalPlanMc/index.html' },
        { from: /^\/pvaMpAltGroupLarge/, to: '/pvaMpAltGroupLarge/index.html' },
        { from: /^\/pvaMpDemandSummary/, to: '/pvaMpDemandSummary/index.html' },
        { from: /^\/pvaMpBomMaintain/, to: '/pvaMpBomMaintain/index.html' },
        { from: /^\/pvaMrpBomMaintain/, to: '/pvaMrpBomMaintain/index.html' },
        { from: /^\/pvaMrpPlanInput/, to: '/pvaMrpPlanInput/index.html' },
        { from: /^\/pvaMrpStockOpo/, to: '/pvaMrpStockOpo/index.html' },
        { from: /^\/pvaMrpInvUpload/, to: '/pvaMrpInvUpload/index.html' },
        { from: /^\/pvaMrpInventory/, to: '/pvaMrpInventory/index.html' },
        { from: /^\/pvaMrpRouting/, to: '/pvaMrpRouting/index.html' },
        { from: /^\/pvaMrpRun/, to: '/pvaMrpRun/index.html' },
        { from: /^\/pvaMrpResult/, to: '/pvaMrpResult/index.html' },
        { from: /^\/pvaMrpDemandGrid/, to: '/pvaMrpDemandGrid/index.html' },
        { from: /^\/pvaMrpDemand/, to: '/pvaMrpDemand/index.html' },
        { from: /^\/pvaMrpSupply/, to: '/pvaMrpSupply/index.html' },
        { from: /^\/pvaMrpNetting/, to: '/pvaMrpNetting/index.html' },
        { from: /^\/pvaMrpException/, to: '/pvaMrpException/index.html' },
        { from: /^\/pvaMrpPurchase/, to: '/pvaMrpPurchase/index.html' },
        { from: /^\/pvaMrpProduction/, to: '/pvaMrpProduction/index.html' },
        { from: /^\/arrivePlanFill/, to: '/arrivePlanFill/index.html' }
      ]
    },
    proxy: {
      '/pva-api': {
        target: 'http://localhost:8082',
        changeOrigin: true,
        // 数据清洗等大文件：上传+清洗同一次请求，需与 dataClean.js 的 30min 一致
        timeout: 1800000,
        proxyTimeout: 1800000,
        onProxyReq(proxyReq, req) {
          if (req.url && req.url.includes('/quarterly-report/export-ppt')) {
            proxyReq.setHeader('Accept-Encoding', 'identity')
          }
        }
      },
      '/poi-api': {
        target: 'http://localhost:8081',
        changeOrigin: true,
        timeout: 600000,
        proxyTimeout: 600000,
        onProxyReq(proxyReq, req) {
          // 大文件下载禁用压缩协商，避免代理层解压/缓冲导致 blob 不完整
          if (req.url && (
            req.url.includes('/excel/download/')
            || req.url.includes('/excel-app/documents/download')
            || req.url.includes('/file-vault/items/')
            || req.url.includes('/model-prod-sales/download/')
            || req.url.includes('/model-prod-sales/public/template')
            || req.url.includes('/model-prod-sales/mine/template')
            || req.url.includes('/model-prod-sales/mine/date-template')
            || req.url.includes('/macro-inject/inject')
            || req.url.includes('/materialStockExport/export')
            || req.url.includes('/rdDemandShare/original')
            || req.url.includes('/deliveryRate/versions/')
            || req.url.includes('/deliveryRate/template')
            || req.url.includes('/prod-demand-plan/export')
          )) {
            proxyReq.setHeader('Accept-Encoding', 'identity')
          }
        }
      }
    }
  },

  configureWebpack: {
    resolve: {
      alias: {
        '@fileVaultAuth': path.resolve(__dirname, 'src/modules/fileVaultAuth'),
        '@userManage': path.resolve(__dirname, 'src/modules/userManage')
      }
    },
    plugins: [
      AutoImport({
        resolvers: [ElementPlusResolver()],
      }),
      Components({
        resolvers: [ElementPlusResolver()],
      }),
    ],
    // ==================== 公共依赖提取配置 ====================
    optimization: {
      splitChunks: {
        chunks: 'all',
        cacheGroups: {
          // Univer 体积很大（MB 级），必须留在各页自己的异步 chunk 内，
          // 禁止抽到 chunk-vendors / chunk-common，避免拖慢主页与其它页面首屏。
          univerLazy: {
            name: false,
            test: /[\\/]node_modules[\\/]@univerjs[\\/]/,
            priority: 100,
            chunks: 'async',
            reuseExistingChunk: true,
            enforce: true
          },
          // 所有 node_modules 依赖
          vendors: {
            name: 'chunk-vendors',
            test: /[\\/]node_modules[\\/]/,
            priority: 10,
            chunks: 'initial',
            reuseExistingChunk: true
          },
          // Element Plus 单独提取
          elementPlus: {
            name: 'chunk-elementPlus',
            priority: 20,
            test: /[\\/]node_modules[\\/]_?element-plus(.*)/,
            reuseExistingChunk: true
          },
          // 公共业务代码
          common: {
            name: 'chunk-common',
            minChunks: 2,
            priority: 5,
            chunks: 'initial',
            reuseExistingChunk: true
          }
        }
      }
    }
  },

  chainWebpack: config => {
    config.resolve.alias.set(
      '@fileVaultAuth',
      path.resolve(__dirname, 'src/modules/fileVaultAuth')
    )
    config.resolve.alias.set(
      '@userManage',
      path.resolve(__dirname, 'src/modules/userManage')
    )
  }
})
