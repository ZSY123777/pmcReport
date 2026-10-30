/** PPT 样例数据（样式稿，后续再接真实接口） */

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
    { name: '800G&AOC', rate: 143, amount: 2248, color: '#35A6D9' },
    { name: '400G&200G', rate: 149, amount: 1984, color: '#77A241' },
    { name: '预研&其他', rate: 30, amount: 2732, color: '#EEA512' }
  ],
  projectBars: [
    {
      group: '1.6T&0.8T',
      color: '#216BA5',
      top4: 94,
      total: 11074,
      items: [
        { name: '1.6T OSFP224 2xFR4', value: 4200 },
        { name: '0.8T OSFP112 DR4', value: 2800 },
        { name: '1.6T OSFP224 VM8', value: 2100 },
        { name: '1.6T OSFP224 2xDR4', value: 1200 },
        { name: '其他', value: 773 }
      ]
    },
    {
      group: '800G&AOC',
      color: '#35A6D9',
      top4: 96,
      total: 2248,
      items: [
        { name: '800G OSFP 2xFR4', value: 900 },
        { name: '800G QSFP-DD DR8', value: 650 },
        { name: 'AOC', value: 420 },
        { name: '其他', value: 278 }
      ]
    },
    {
      group: '400G&200G',
      color: '#77A241',
      top4: 97,
      total: 1984,
      items: [
        { name: '400G QSFP112 DR4', value: 780 },
        { name: '200G OSFP', value: 520 },
        { name: '400G SR4.2', value: 380 },
        { name: '其他', value: 304 }
      ]
    },
    {
      group: '预研&其他',
      color: '#EEA512',
      top4: 82,
      total: 2732,
      items: [
        { name: '预研', value: 1100 },
        { name: '成研', value: 680 },
        { name: '公用', value: 520 },
        { name: '其他', value: 432 }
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
      { name: 'OPO', data: [1036151, 2023369, 5089156, 4762392], color: '#E26A2C' }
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
      '8x200G 2xDR4 Gen2',
      '8x200G DR8 TRO',
      '8x200G ZFR8',
      '1.6T 2xDR4 Gen3',
      '1.6T 2xFR4 Gen2',
      '0.8T DR4',
      'ELSFP w/JDM',
      '800G 2xFR4 Gen2.1',
      '其他',
      '相干'
    ],
    vals: [1587924, 950834, 943055, 507200, 131968, 131430, 88167, 54131, 215877, 151807]
  }
}

export const rawSlide = {
  title: '研发价值-原材料',
  unit: '单位：万元',
  kpis: [
    { label: 'Total 总金额', value: '324,017', sub: '' },
    { label: '<1年账龄占比', value: '99%', sub: '' },
    { label: '无法消耗', value: '5,755', sub: '2%' },
    { label: '缓慢消耗', value: '8,591', sub: '3%' },
    { label: '正常消耗', value: '309,671', sub: '95%' }
  ],
  cannot: [
    { no: 1, project: '1.6T OSFP224 VM8,EML', value: 2879, reason: 'Ara风险DSP影响的PCBA；决议：Y27待良品DSP重工' },
    { no: 2, project: '8x200G OSFP224 ZFR8-1&-2', value: 2459, reason: 'Ara风险DSP影响的PCBA；决议：Y27待良品DSP重工' },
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
    { no: 1, project: '400G QSFP-DD SR4.2 Gen3', semi: 40, fin: 102, total: 142, reason: 'PCBA虚焊问题；决议：商务在谈SMT赔偿' },
    { no: 2, project: '8x200G OSFP224 DR8 TRO', semi: 82, fin: '-', total: 82, reason: '晶振问题异常；决议：待确认重工' },
    { no: 3, project: '800G OSFP DR8 Gen2.1 w/ST,Sipho', semi: 60, fin: 16, total: 76, reason: '验证配置取消送样' },
    { no: 4, project: '400G QSFP112 DR4 Sipho LPO', semi: 10, fin: 11, total: 20, reason: '客户验证配置取消' },
    { no: 5, project: '其他', semi: 0, fin: 17, total: 17, reason: '前期验证入库，现无出货需求' }
  ],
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
    cats: ['相干', '8x200G 2xDR4 Gen2', '0.8T FR2.2 BiDi', '1.6T 2xGR4', '0.8T DR4', '8x200G DR8 TRO', '8x200G ZFR8', '其他'],
    vals: [6602, 1281, 1062, 865, 533, 343, 224, 1811]
  },
  dowip: {
    cats: ['8x200G 2xDR4 Gen2', '8x200G ZFR8', '8x200G DR8 TRO', '1.6T 2xFR4 Gen2', '1.6T VM8,EML', '400G LPO Gen1.1', '800G 2xFR4,EML', '其他'],
    vals: [28884, 15349, 14216, 13849, 2687, 1433, 815, 997]
  }
}
