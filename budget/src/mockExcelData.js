// 模拟 Excel 数据，每个单元格包含 value 和可选的 formula 字段
export default [
  [
    { value: '产品名称' },
    { value: '单价' },
    { value: '数量' },
    { value: '小计' }
  ],
  [
    { value: 'MacBook Pro' },
    { value: 12999 },
    { value: 5 },
    { value: 64995, formula: '=B2*C2' }
  ],
  [
    { value: 'iPhone 15' },
    { value: 5999 },
    { value: 10 },
    { value: 59990, formula: '=B3*C3' }
  ],
  [
    { value: 'iPad Air' },
    { value: 4799 },
    { value: 8 },
    { value: 38392, formula: '=B4*C4' }
  ],
  [
    { value: 'AirPods Pro' },
    { value: 1999 },
    { value: 15 },
    { value: 29985, formula: '=B5*C5' }
  ],
  [
    { value: '总计' },
    { value: '' },
    { value: 38, formula: '=SUM(C2:C5)' },
    { value: 193362, formula: '=SUM(D2:D5)' }
  ]
]
