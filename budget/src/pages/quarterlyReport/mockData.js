/** PPT 样例数据（样式稿，后续再接真实接口） */

export const QUARTER_TABS = [
  { key: 'q1', label: '第一季度' },
  { key: 'q2', label: '第二季度' },
  { key: 'q3', label: '第三季度' },
  { key: 'q4', label: '第四季度' }
]

export const TABS = [
  { key: 'fee', label: '研发费用-财务' },
  { key: 'value', label: '研发价值分布' },
  { key: 'opo', label: '研发价值-OPO' },
  { key: 'raw', label: '研发价值-原材料' },
  { key: 'fg', label: '成品&半成品' },
  { key: 'wip', label: '研发价值-WIP' }
]

export const feeSlide = {
  title: '研发费用-财务',
  unit: '单位：万元',
  yearLabel: '2026 年度预算',
  totalBudget: 26846,
  actual: 18037,
  usageRate: 68,
  standardRate: 67,
  monthRange: '1~8月',
  groups: [
    { name: '1.6T&0.8T', rate: 75, amount: 11073, color: '#216BA5' },
    { name: '800G&AOC', rate: 143, amount: 2248, color: '#EEA512' },
    { name: '400G&200G', rate: 149, amount: 1984, color: '#77A241' },
    { name: '预研&其他', rate: 30, amount: 2732, color: '#35A6D9' }
  ],
  projectBars: [
    {
      group: '1.6T&0.8T',
      short: '1.6T&0.8T',
      top4: 94,
      total: 11074,
      items: [
        { name: '1.6T OSFP224 2xFR4', value: 3433 },
        { name: '0.8T OSFP112 DR4', value: 1883 },
        { name: '1.6T OSFP224 VM8', value: 1661 },
        { name: '1.6T OSFP224 2xDR4', value: 1440 },
        { name: '其他', value: 2657 }
      ]
    },
    {
      group: '800G&AOC',
      short: '800G',
      top4: 96,
      total: 2248,
      items: [
        { name: '800G OSFP 2xFR4', value: 720 },
        { name: '800G QSFP-DD DR8', value: 517 },
        { name: 'AOC', value: 405 },
        { name: '800G 其他机种', value: 337 },
        { name: '其他', value: 269 }
      ]
    },
    {
      group: '400G&200G',
      short: '200G&400G',
      top4: 97,
      total: 1984,
      items: [
        { name: '400G QSFP112 DR4', value: 635 },
        { name: '200G OSFP', value: 437 },
        { name: '400G SR4.2', value: 357 },
        { name: '200G 其他', value: 298 },
        { name: '其他', value: 257 }
      ]
    },
    {
      group: '预研&其他',
      short: '预研&其他',
      top4: 82,
      total: 2732,
      items: [
        { name: '预研', value: 874 },
        { name: '成研', value: 601 },
        { name: '公用', value: 492 },
        { name: '验证', value: 410 },
        { name: '其他', value: 355 }
      ]
    }
  ]
}

export const valueSlide = {
  title: '研发价值分布',
  unit: '单位：万元',
  note: 'Q3 VS Q2 减少原因：1.6T DR8 G2 beta rls PO 转移 MFG~30 亿；Q4 预测：随着项目 Beta rls 会持续降低',
  line: {
    cats: ['Y25/Q4', 'Y26/Q1', 'Y26/Q2', 'Y26/Q3'],
    series: [
      { name: '库存', data: [141868, 165687, 251324, 332888], color: '#216BA5' },
      { name: 'WIP', data: [11987, 66011, 61118, 90952], color: '#EEA512' },
      { name: 'OPO', data: [1036151, 2023369, 5089156, 4762392], color: '#77A241' }
    ]
  },
  rows: [
    { project: '8x200G OSFP224 DR8 TRO', inv: 120048, opo: 950834, wip: 14559, q13Dp: 1387466, q13Del: 411388, q4Dp: 1701800, remark: 'PIC瓶颈' },
    { project: '8x200G OSFP224 ZFR8-1&-2', inv: 79741, opo: 943055, wip: 15573, q13Dp: 465000, q13Del: 115451, q4Dp: 560000, remark: 'EML/OB瓶颈' },
    { project: '8x200G OSFP224 2xDR4 Gen2,Sipho', inv: 18786, opo: 1587924, wip: 30165, q13Dp: 2421830, q13Del: 624675, q4Dp: 3164808, remark: 'PIC瓶颈' },
    { project: '1.6T OSFP224 2xFR4 Gen2,Siph', inv: 18628, opo: 131968, wip: 13849, q13Dp: 607600, q13Del: 71425, q4Dp: 1040000, remark: 'PIC瓶颈' },
    { project: '0.8T OSFP112 DR4 Siph', inv: 13000, opo: 131430, wip: 507, q13Dp: 25200, q13Del: 14012, q4Dp: 134600, remark: '项目验证中' },
    { project: '1.6T OSFP224 VM8,EML', inv: 9380, opo: 16842, wip: 2688, q13Dp: 134700, q13Del: 69766, q4Dp: 45000, remark: 'OB瓶颈' },
    { project: '400G QSFP112 DR4 Sipho LPO Gen1.1', inv: 4113, opo: 7362, wip: 1449, q13Dp: '-', q13Del: 185, q4Dp: '-', remark: '' },
    { project: '100G QSFP28 BiDi SR1.2 Gen4', inv: 3145, opo: 9261, wip: 43, q13Dp: 360400, q13Del: 150348, q4Dp: 171000, remark: 'PCB瓶颈' },
    { project: '其他', inv: 32525, opo: 831908, wip: 5516, q13Dp: '', q13Del: '', q4Dp: '', remark: '' },
    { project: '相干', inv: 33523, opo: 151807, wip: 6602, q13Dp: 100019, q13Del: 54909, q4Dp: 55620, remark: 'ITLA交付delay' }
  ],
  total: { inv: 332888, opo: 4762392, wip: 90952 }
}

export const opoSlide = {
  title: '研发价值-OPO',
  unit: '单位：万元',
  total: 4762392,
  vsQ2: -6,
  strategy: 4675844,
  nonStrategy: 86548,
  note: '策略备料：DSP套片覆盖率77%，保障供应，降低风险；长周期备料：电子&CHIP set 按DP备料；国产替代：新项目电子料，在陆续验证导入中。',
  pie: [
    { name: 'DSP套片', value: 3679349 },
    { name: 'CHIP set', value: 561970 },
    { name: '电子', value: 434526 },
    { name: '光无源', value: 66154 },
    { name: '机构', value: 20394 }
  ],
  table: [
    { strategy: '策略 98%', category: 'DSP套片', amount: 3679349 },
    { strategy: '', category: 'CHIP set', amount: 561970 },
    { strategy: '', category: '电子', amount: 434526 },
    { strategy: '非策略 2%', category: '光无源-MT FA', amount: 10556 },
    { strategy: '', category: '光无源-OB', amount: 6438 },
    { strategy: '', category: '光无源-其他', amount: 49160 },
    { strategy: '', category: '机构-Housing', amount: 1506 },
    { strategy: '', category: '机构-其他', amount: 18888 }
  ],
  topBar: {
    cats: [
      '8x200G OSFP224\n2xDR4 Gen2,Sipho',
      '8x200G OSFP224\nDR8 TRO',
      '8x200G OSFP224\nZFR8-1&-2',
      '1.6T OSFP224\n2xDR4 Gen3',
      '1.6T OSFP224\n2xFR4 Gen2,Siph',
      '0.8T OSFP112\nDR4 Siph',
      'ELSFP\nw/JDM',
      '800G OSFP\n2xFR4 Gen2.1',
      '其他',
      '相干'
    ],
    vals: [1587924, 950834, 943055, 507200, 131968, 131430, 88167, 54131, 215877, 151807]
  }
}

export const rawSlide = {
  title: '研发价值-原材料',
  unit: '单位：万元',
  cannotTitle: '无法消耗明细（合计：5,755 万元）',
  slowTitle: '缓慢消耗明细（合计：8,591 万元）',
  cannotTotal: 5755,
  slowTotal: 8591,
  kpis: [
    { label: 'Total 总金额', value: '324,017', sub: '' },
    { label: '<1年账龄占比', value: '99%', sub: '' },
    { label: '无法消耗', value: '5,755', sub: '2%' },
    { label: '缓慢消耗', value: '8,591', sub: '3%' },
    { label: '正常消耗', value: '309,671', sub: '95%' }
  ],
  cannot: [
    { no: 1, project: '1.6T OSFP224 VM8,EML', value: 2879, reason: 'Ara风险DSP影响的PCBA；\n决议：Y27待良品DSP重工' },
    { no: 2, project: '8x200G OSFP224 ZFR8-1&-2', value: 2459, reason: 'Ara风险DSP影响的PCBA；\n决议：Y27待良品DSP重工' },
    { no: 3, project: '800G QSFP-DD DR8 Gen2 Spica5n Sipho-TH', value: 103, reason: '项目计划EOL' },
    { no: 4, project: '400G QSFP112 DR4 Sipho LPO', value: 85, reason: 'Ali配置取消订单' },
    { no: 5, project: '800G QSFP-DD 2xFR4 Gen2 Spica5n Sipho-TH', value: 54, reason: '项目计划EOL' },
    { no: 6, project: '400G QSFP112 DR4 Sipho LPO Gen1.1', value: 46, reason: '客户需求取消' },
    { no: 7, project: '0.8T OSFP112 FR2.2,Siph', value: 32, reason: '项目EOL' },
    { no: 8, project: '其他', value: 97, reason: '验证取消，不再有需求' }
  ],
  slow: [
    { no: 1, project: '1.6T OSFP224 2xFR4 Gen2,Siph', value: 682, reason: '验证/EVB物料' },
    { no: 2, project: '200G OSFP BSM8+ Gen2', value: 488, reason: '客户需求减缓' },
    { no: 3, project: '研发公用项目', value: 407, reason: 'EVB/辅耗材' },
    { no: 4, project: '800G OSFP 2xFR4 Sipho LPO', value: 379, reason: '项目暂停投产' },
    { no: 5, project: 'I-TS预研', value: 330, reason: 'EVB/辅材' },
    { no: 6, project: '800G OSFP 2xFR4 Gen2.1,Sipho', value: 115, reason: '验证物料' },
    { no: 7, project: '其他', value: 1330, reason: '多为验证物料，需求减缓影响' },
    { no: 8, project: '相干', value: 4860, reason: '1.项目需求少按MOQ备料；2.备料全年，需求减少' }
  ]
}

export const fgSlide = {
  title: '研发价值-成品&半成品',
  unit: '单位：万元',
  kpis: [
    { label: '总库存金额', value: '8,871', sub: '' },
    { label: '库龄<1年占比', value: '96%', sub: '' },
    { label: '无法消耗', value: '337', sub: '4%' },
    { label: '缓慢消耗', value: '1,283', sub: '14%' },
    { label: '正常消耗', value: '7,251', sub: '82%' }
  ],
  cannotTitle: '无法消耗明细（合计：337 万元｜半成品 192 · 成品 146）',
  slowTitle: '缓慢消耗明细（合计：1,283 万元｜半成品 371 · 成品 912）',
  cannot: [
    { no: 1, project: '400G QSFP-DD SR4.2 Gen3', semi: 40, fin: 102, total: 142, reason: 'PCBA虚焊问题；\n决议：商务在谈SMT赔偿' },
    { no: 2, project: '8x200G OSFP224 DR8 TRO', semi: 82, fin: '-', total: 82, reason: '晶振问题异常；\n决议：待确认重工' },
    { no: 3, project: '800G OSFP DR8 Gen2.1 w/ST,Sipho', semi: 60, fin: 16, total: 76, reason: '验证配置取消送样' },
    { no: 4, project: '400G QSFP112 DR4 Sipho LPO', semi: 10, fin: 11, total: 20, reason: '客户验证配置取消' },
    { no: 5, project: '其他', semi: 0, fin: 17, total: 17, reason: '前期验证入库，现无出货需求' }
  ],
  cannotSum: { semi: 192, fin: 146, total: 337 },
  slowSum: { semi: 371, fin: 912, total: 1283 },
  slow: [
    { no: 1, project: '400G QSFP-DD ER4 Lite-TH', semi: '-', fin: 183, total: 183, reason: '客户不提货' },
    { no: 2, project: '8x200G OSFP224 DR8 TRO', semi: 95, fin: 8, total: 103, reason: '验证配置待出货' },
    { no: 3, project: '1.6T OSFP224 2xFR4 Gen2,Siph', semi: 75, fin: 10, total: 85, reason: '验证配置待消耗' },
    { no: 4, project: '8x200G OSFP224 2xDR4 Gen2,Sipho', semi: 63, fin: '-', total: 63, reason: '验证配置待消耗' },
    { no: 5, project: '1.6T MBOM', semi: '-', fin: 58, total: 58, reason: '暂停出货' },
    { no: 6, project: '800G OSFP 2xFR4 Gen2.1,Sipho', semi: 48, fin: 1, total: 50, reason: '待销售出货' },
    { no: 7, project: '其他', semi: 39, fin: 234, total: 273, reason: '-' },
    { no: 8, project: '相干', semi: 51, fin: 418, total: 469, reason: '-' }
  ]
}

export const wipSlide = {
  title: '研发价值-WIP',
  unit: '单位：万元',
  icordTotal: '1.27 亿',
  doTotal: '7.82 亿',
  icord: {
    cats: [
      '相干',
      '8x200G OSFP224 2xDR4 Gen2, Sipho',
      '0.8T OSFP112 FR2.2 BiDi, Sipho',
      '1.6T OSFP224 2xGR4',
      '0.8T OSFP112 DR4 Siph',
      '8x200G OSFP224 DR8 TRO',
      '8x200G OSFP224 ZFR8-1&-2',
      '其他'
    ],
    vals: [6602, 1281, 1062, 865, 533, 343, 224, 1811]
  },
  dowip: {
    cats: [
      '8x200G OSFP224 2xDR4 Gen2, Sipho',
      '8x200G OSFP224 ZFR8-1&-2',
      '8x200G OSFP224 DR8 TRO',
      '1.6T OSFP224 2xFR4 Gen2, Siph',
      '1.6T OSFP224 VM8, EML',
      '400G QSFP112 DR4 Sipho LPO Gen1.1',
      '800G QSFP-DD800 2xFR4, EML',
      '其他'
    ],
    vals: [28884, 15349, 14216, 13849, 2687, 1433, 815, 997]
  }
}

function cloneJson(obj) {
  return JSON.parse(JSON.stringify(obj))
}

function cloneTabs() {
  return TABS.map((t) => ({ ...t }))
}

/** 标准值 = 已发生月份 / 12（四舍五入），与后端 QuarterlyReportVersionLogic 一致 */
export function standardRateForMonth(month) {
  const m = Math.max(1, Math.min(12, Number(month) || 12))
  return Math.round((m * 100) / 12)
}

/** 按季度缩放财务页样例（后续接接口时整包替换 slides） */
function buildFeeSlide(base, monthRange, scale, monthEnd) {
  const s = cloneJson(base)
  s.monthRange = monthRange
  s.standardRate = standardRateForMonth(monthEnd)
  s.actual = Math.round(base.actual * scale)
  s.usageRate = Math.min(99, Math.round(base.usageRate * scale * 1.08))
  s.groups = s.groups.map((g, i) => ({
    ...g,
    amount: Math.round(base.groups[i].amount * scale),
    rate: Math.min(200, Math.round(base.groups[i].rate * scale * 1.05))
  }))
  s.projectBars = s.projectBars.map((pb, pi) => ({
    ...pb,
    total: Math.round(base.projectBars[pi].total * scale),
    items: pb.items.map((it, ii) => ({
      ...it,
      value: Math.round(base.projectBars[pi].items[ii].value * scale)
    }))
  }))
  return s
}

function buildValueSlide(base, note, scale) {
  const s = cloneJson(base)
  s.note = note
  s.total = {
    inv: Math.round(base.total.inv * scale),
    opo: Math.round(base.total.opo * scale),
    wip: Math.round(base.total.wip * scale)
  }
  return s
}

function buildOpoSlide(base, scale) {
  const s = cloneJson(base)
  s.total = Math.round(base.total * scale)
  s.strategy = Math.round(base.strategy * scale)
  s.nonStrategy = Math.round(base.nonStrategy * scale)
  s.pie = s.pie.map((p, i) => ({ ...p, value: Math.round(base.pie[i].value * scale) }))
  s.topBar.vals = s.topBar.vals.map((v, i) => Math.round(base.topBar.vals[i] * scale))
  s.table = s.table.map((row, i) => ({
    ...row,
    amount: Math.round(base.table[i].amount * scale)
  }))
  return s
}

function buildQuarterSlides(qKey) {
  const scaleByQ = { q1: 0.38, q2: 0.58, q3: 0.82, q4: 1 }
  const monthByQ = { q1: '1~3月', q2: '1~6月', q3: '1~9月', q4: '1~12月' }
  const monthEndByQ = { q1: 3, q2: 6, q3: 9, q4: 12 }
  const scale = scaleByQ[qKey] ?? 1
  const monthEnd = monthEndByQ[qKey] ?? 12
  const noteByQ = {
    q1: 'Q1 样例：价值分布以 Y26/Q1 为观察点；后续接真实接口按季度刷新。',
    q2: 'Q2 样例：对比 Q1 库存与 OPO 抬升；后续接真实接口按季度刷新。',
    q3: 'Q3 VS Q2 减少原因：1.6T DR8 G2 beta rls PO 转移 MFG~30 亿；Q4 预测：随着项目 Beta rls 会持续降低',
    q4: 'Q4 样例（当前 PPT 稿）：与 slide 数据一致；后续接真实接口按季度刷新。'
  }
  return {
    fee: buildFeeSlide(feeSlide, monthByQ[qKey], scale, monthEnd),
    value: buildValueSlide(valueSlide, noteByQ[qKey], scale),
    opo: buildOpoSlide(opoSlide, scale),
    raw: cloneJson(rawSlide),
    fg: cloneJson(fgSlide),
    wip: cloneJson(wipSlide)
  }
}

/** 每个季度独立六页 Tab + 六页数据（切换季度时整包替换） */
export const QUARTER_REPORTS = {
  q1: {
    label: '第一季度',
    tabs: cloneTabs(),
    slides: buildQuarterSlides('q1')
  },
  q2: {
    label: '第二季度',
    tabs: cloneTabs(),
    slides: buildQuarterSlides('q2')
  },
  q3: {
    label: '第三季度',
    tabs: cloneTabs(),
    slides: buildQuarterSlides('q3')
  },
  q4: {
    label: '第四季度',
    tabs: cloneTabs(),
    slides: buildQuarterSlides('q4')
  }
}

export function applyQuarterReportPack(pack) {
  if (!pack?.slides) return null
  const s = pack.slides
  return {
    fee: s.fee,
    value: s.value,
    opo: s.opo,
    raw: s.raw,
    fg: s.fg,
    wip: s.wip
  }
}
