/** 将 Main 工作台状态映射为 reference `window.MRP` 结构；缺字段用示例占位 */

import { mapHomeProjects } from './mapHomeProjects.js'

function assetHome(file) {
  const base =
    typeof process !== 'undefined' && process.env && process.env.BASE_URL
      ? process.env.BASE_URL
      : '/'
  return `${base}home/${file}`
}

const DECO = [
  'proj-deco-1.jpg',
  'proj-deco-2.jpg',
  'proj-deco-3.jpg',
  'proj-deco-4.jpg',
  'proj-deco-5.jpg',
  'proj-deco-6.jpg'
]

const IMG = {
  m400: assetHome('optical-400g.svg'),
  m800: assetHome('optical-800g.svg'),
  m16: assetHome('optical-16t.svg'),
  siph: assetHome('optical-siph.svg'),
  hero: assetHome('hero-banner-online.png'),
  deco: Object.fromEntries(DECO.map((f) => [f, assetHome(f)]))
}

const THUMBS = [IMG.m800, IMG.m400, IMG.m16, IMG.siph, IMG.m800]
const TONES = ['green', 'green', 'green', 'violet', 'amber']

function periodLabel(monthStr) {
  const s = String(monthStr || '').trim()
  const m = s.match(/^(\d{4})-(\d{2})$/)
  if (m) return `${m[1]}年${parseInt(m[2], 10)}月`
  const d = new Date()
  return `${d.getFullYear()}年${d.getMonth() + 1}月`
}

function flatMenuItems(groups, flatFn) {
  return (groups || []).flatMap((g) => flatFn(g))
}

export function buildMrpData(ctx) {
  const {
    authUsername = '',
    menuGroups = [],
    flatGroupItems,
    homeBoardForm = {},
    homeBoardDelay = {},
    homeMonth = '',
    entryDateLabel = '',
    authRoleLabel = '',
    authIsManager = false,
    authAvatarUrl = '',
    canShowOutThHome = false,
    homeProjectRows = [],
    homeMcViewAll = false,
    homeProjectsReady = false,
    homeQuickEntries = []
  } = ctx

  const name = String(authUsername || '').trim() || '访客'
  const initial = name.slice(0, 1)

  const items = flatMenuItems(menuGroups, flatGroupItems)
  const liveCount = items.filter((it) => it && !it.custom).length

  const pending = Number(homeBoardForm['待办']) || 0
  const outTotal = Number(homeBoardForm.total) || 0
  const outDone = Number(homeBoardForm['结案']) || 0
  const inTransit = Number(homeBoardForm['已外发']) || 0
  const outDoneRate = outTotal > 0 ? Math.round((outDone / outTotal) * 100) : 0

  const invItem = items.find((it) => it && it.pageKey === 'pvaInventoryEdit')
  const projectNavExtras = invItem ? [invItem] : []

  const mappedProjects = mapHomeProjects(homeProjectRows, {
    images: IMG,
    viewer: name,
    viewAll: homeMcViewAll
  }).map((p) => ({ ...p, _items: projectNavExtras }))

  const projectTotalCount = homeProjectsReady
    ? (Array.isArray(homeProjectRows) ? homeProjectRows.length : 0)
    : 0
  let projects = mappedProjects.slice(0, 5)

  if (!projects.length && homeProjectsReady) {
    projects = [
      {
        code: '—',
        name: homeMcViewAll ? '暂无项目清单数据' : '暂无您负责的项目',
        status: '—',
        tone: 'neutral',
        period: '—',
        owner: name,
        parts: 0,
        gapParts: 0,
        gapQty: 0,
        progress: 0,
        img: IMG.m400,
        _items: projectNavExtras
      }
    ]
  } else if (!projects.length && !homeProjectsReady) {
    projects = (menuGroups || []).slice(0, 5).map((g, i) => {
      const groupItems = flatGroupItems(g)
      const real = groupItems.filter((it) => it && !it.custom).length
      const progress = groupItems.length ? Math.min(100, Math.round((real / groupItems.length) * 100)) : 0
      return {
        code: `M${i + 1}`,
        name: g.title,
        status: real > 0 ? '进行中' : '规划中',
        tone: real > 0 ? 'green' : TONES[i] || 'neutral',
        period: '11.01 – 11.30',
        owner: name,
        parts: groupItems.length,
        gapParts: Math.max(0, groupItems.length - real),
        gapQty: Math.max(0, groupItems.length - real) * 3,
        progress: progress || (10 + i * 8),
        img: THUMBS[i % THUMBS.length],
        _items: groupItems
      }
    })
  }

  const moduleCount = homeProjectsReady ? projectTotalCount : projects.length

  const kpis = [
    {
      ic: 'boxes',
      tone: 'blue',
      val: String(moduleCount || 8),
      lb: '项目总数',
      delta: '',
      dir: 'up',
      spark: [5, 6, 6, 7, moduleCount || 8],
      kpiKey: 'modules'
    },
    {
      ic: 'clipboard',
      tone: 'green',
      val: outTotal > 0 ? `${outDone}/${outTotal}` : '0/0',
      lb: '外发表单（已完成/总数）',
      delta: outTotal > 0 ? `完成率 ${outDoneRate}%` : '本人范围',
      dir: outDoneRate >= 50 ? 'up' : 'down',
      spark:
        outTotal > 0
          ? [
              Math.max(0, outDoneRate - 12),
              Math.max(0, outDoneRate - 8),
              Math.max(0, outDoneRate - 4),
              outDoneRate,
              outDoneRate
            ]
          : [0, 0, 0, 0, 0],
      kpiKey: 'outTh'
    },
    {
      ic: 'target',
      tone: 'cyan',
      val: '97%',
      lb: '计划达成率',
      delta: '↑ 1%',
      dir: 'up',
      spark: [92, 93, 95, 96, 97],
      kpiKey: 'plan'
    },
    {
      ic: 'alert',
      tone: 'red',
      val: String(canShowOutThHome ? Math.max(pending, 2) : 2),
      lb: '缺料预警',
      delta: '↑ 1',
      dir: 'down',
      spark: [1, 1, 2, 1, Math.max(pending, 2)],
      kpiKey: 'alert'
    }
  ]

  const fnTiles = [
    { ic: 'chart', tone: 'blue', t: '产销计划', d: '产销汇总', pageKey: 'modelProdSales' },
    { ic: 'globe', tone: 'cyan', t: '外发泰国', d: '外发表单与报关', pageKey: 'outTH' },
    { ic: 'clipboard', tone: 'green', t: '工单管理', d: '工单统计批量', pageKey: 'webFetch' },
    { ic: 'alert', tone: 'amber', t: '缺料预警', d: '瓶颈明细', pageKey: 'pvaBottleneckDetail' },
    { ic: 'boxes', tone: 'blue', t: 'MRP', d: '物料需求计划', pageKey: '' },
    { ic: 'receipt', tone: 'violet', t: '价值分析', d: '库存明细', pageKey: 'pvaInventoryEdit' }
  ]

  const risks = [
    { ic: 'alert', tone: 'amber', t: '瓶颈物料（单一来源）', v: '17 项', action: 'pvaBottleneckDetail' },
    { ic: 'clock', tone: 'red', t: 'SMT 过期重检待确认', v: '6 批', action: '' },
    { ic: 'ship', tone: 'blue', t: '外发泰国待报关', v: `${Math.max(Number(homeBoardForm['待办']) || 0, 1)} 批`, action: 'outTH' }
  ]

  const quickFallback = [
    { ic: 'cube', tone: 'blue', t: '核料运算', d: '瓶颈明细', pageKey: 'pvaBottleneckDetail' },
    { ic: 'globe', tone: 'cyan', t: '外发泰国', d: `${inTransit || 0} 批在途`, pageKey: 'outTH' },
    { ic: 'chart', tone: 'green', t: '产销汇总', d: '产销计划', pageKey: 'modelProdSales' }
  ]
  const quickAll = (Array.isArray(homeQuickEntries) && homeQuickEntries.length
    ? homeQuickEntries
    : quickFallback
  ).filter(Boolean)
  const quickRef = quickAll.slice(0, 3)
  const quickMore = quickAll.slice(3)

  const todos = [
    { k: '待审核下单', v: pending || 38, u: '笔', s: '最早需求日 11-15', a: '去审核', pageKey: '' },
    { k: '过期重检待确认', v: 6, u: '批', s: 'SMT · 超期 12 天', a: '去确认', pageKey: '' },
    { k: '需求变更待核料', v: 4, u: '版', s: 'v3.2 变更 +18 行', a: '去核料', pageKey: 'pvaDemandSummary' },
    { k: '外发泰国待报关', v: Math.max(pending, 1), u: '批', s: '单证待补', a: '去处理', pageKey: 'outTH' }
  ]

  const buckets = Array.isArray(homeBoardDelay.buckets) ? homeBoardDelay.buckets : []
  const delayData = buckets.length
    ? buckets.map((b) => Number(b.count) || 0)
    : [2180, 1960, 1740, 1520, 1283]

  const pendingOrders = Math.max(Number(pending) || 38, 12)
  const round5 = (v) => Math.max(0, Math.round(v / 5) * 5)
  const suggestOrders = [
    round5(pendingOrders * 0.58),
    round5(pendingOrders * 0.74),
    round5(pendingOrders * 0.91),
    round5(pendingOrders * 1.05),
    round5(pendingOrders * 1.2)
  ]
  const approvedOrders = suggestOrders.map((v, i) =>
    round5(v * (0.8 + i * 0.035))
  )
  const orderPeak = Math.max(...suggestOrders, ...approvedOrders, 30)
  const orderYMax = Math.ceil(orderPeak / 30) * 30
  const orderTicks = [0, orderYMax * 0.25, orderYMax * 0.5, orderYMax * 0.75, orderYMax].map(round5)

  const progTrend = {
    labels: ['11.01', '11.07', '11.14', '11.21', '11.30'],
    yMax: orderYMax,
    ticks: orderTicks,
    unit: '',
    series: [
      { name: '建议下单', tone: 'blue', data: suggestOrders },
      { name: '已审核', tone: 'green', data: approvedOrders }
    ]
  }

  const round100 = (v) => Math.max(0, Math.round(v / 100) * 100)
  const planBase = Math.max(moduleCount * 320, 1800)
  const planProd = [
    round100(planBase * 0.78),
    round100(planBase * 0.84),
    round100(planBase * 0.9),
    round100(planBase * 0.96),
    round100(planBase * 1.02)
  ]
  const actualProd = planProd.map((v, i) => round100(v * (0.88 + i * 0.025)))
  const prodPeak = Math.max(...planProd, ...actualProd, 400)
  const prodYMax = Math.ceil(prodPeak / 400) * 400
  const prodTicks = [0, prodYMax * 0.25, prodYMax * 0.5, prodYMax * 0.75, prodYMax].map(round100)

  const kitTrend = {
    labels: ['11.01', '11.07', '11.14', '11.21', '11.30'],
    yMax: prodYMax,
    ticks: prodTicks,
    unit: '',
    series: [
      { name: '计划投产', tone: 'cyan', data: planProd },
      { name: '实投', tone: 'green', data: actualProd }
    ]
  }

  const periodText = String(entryDateLabel || '').trim() || periodLabel(homeMonth)

  return {
    period: periodText,
    user: {
      name,
      initial,
      avatarUrl: String(authAvatarUrl || '').trim(),
      dept: '物料管理组',
      role: String(authRoleLabel || '').trim() || (authIsManager ? '超级管理员' : '普通用户'),
      isManager: !!authIsManager
    },
    projectTotal: moduleCount,
    scopeNote: '',
    homeProjectsReady,
    homeMcViewAll,
    images: IMG,
    heroImage: IMG.hero,
    heroSubtitle: '聚焦项目管理 · 提升协同效率 · 保障生产交付',
    projectDialogRows: homeProjectRows,
    projects,
    kpis,
    fnTiles,
    fpTabs: ['功能入口', '项目概览', '任务中心', '协同中心', '文档资料'],
    risks,
    quickRef,
    quickMore,
    quickTotal: quickAll.length,
    todos,
    progTrend,
    kitTrend,
    totals: {
      pendingOrders: pending,
      liveMenuCount: liveCount,
      outTotal
    },
    outTh: { canShow: canShowOutThHome, form: homeBoardForm, delay: homeBoardDelay },
    menuItems: items,
    fnTilesResolve: (pageKey) => items.find((it) => it && it.pageKey === pageKey) || null,
    delaySpark: delayData
  }
}
