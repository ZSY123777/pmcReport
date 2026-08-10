// 项目分类数据
export const categoryData = [
  { 
    category: 'NRE', 
    molding: 'PCB', 
    priceUSD: '5,000', 
    priceCNY: '36,000', 
    actualValue: '35,800',
    formulas: {
      priceCNY: '=C2*7.2',
      actualValue: '=D2*0.995'
    }
  },
  { category: 'NRE', molding: 'PCBA', priceUSD: '8,500', priceCNY: '61,200', actualValue: '60,500' },
  { 
    category: 'NRE', 
    molding: 'Machining housing', 
    priceUSD: '12,000', 
    priceCNY: '86,400', 
    actualValue: '85,200',
    formulas: {
      priceCNY: '=C4*7.2'
    }
  },
  { category: 'NRE', molding: '其他原研项目NRE', priceUSD: '15,000', priceCNY: '108,000', actualValue: '106,800' },
  { 
    category: 'NRE', 
    molding: 'Optics', 
    priceUSD: '18,000', 
    priceCNY: '129,600', 
    actualValue: '128,000',
    formulas: {
      priceCNY: '=C6*7.2',
      actualValue: '=ROUND(D6*0.988,0)'
    }
  },
  { category: 'NRE', molding: 'Housing', priceUSD: '10,000', priceCNY: '72,000', actualValue: '71,500' },
  { 
    category: 'Tooling', 
    molding: 'Lens', 
    priceUSD: '25,000', 
    priceCNY: '180,000', 
    actualValue: '178,500',
    formulas: {
      priceCNY: '=C8*7.2'
    }
  },
  { category: 'Tooling', molding: 'Cover', priceUSD: '22,000', priceCNY: '158,400', actualValue: '157,000' },
  { 
    category: 'Tooling', 
    molding: 'CB', 
    priceUSD: '30,000', 
    priceCNY: '216,000', 
    actualValue: '214,200',
    formulas: {
      priceCNY: '=C10*7.2',
      actualValue: '=D10*0.992'
    }
  },
  { category: 'Tooling', molding: 'MIM', priceUSD: '28,000', priceCNY: '201,600', actualValue: '200,000' },
  { category: 'Tooling', molding: 'H', priceUSD: '20,000', priceCNY: '144,000', actualValue: '142,800' },
  { 
    category: 'BOM mtl', 
    molding: '1.6T/0.8T', 
    priceUSD: '3,500', 
    priceCNY: '25,200', 
    actualValue: '25,000',
    formulas: {
      priceCNY: '=C13*7.2'
    }
  },
  { 
    category: 'BOM mtl', 
    molding: '800G', 
    priceUSD: '45,000', 
    priceCNY: '324,000', 
    actualValue: '322,000',
    formulas: {
      priceCNY: '=C14*7.2',
      actualValue: '=D14-2000'
    }
  },
  { category: 'BOM mtl', molding: 'AOC', priceUSD: '8,000', priceCNY: '57,600', actualValue: '57,200' },
  { category: 'BOM mtl', molding: '预研', priceUSD: '12,000', priceCNY: '86,400', actualValue: '85,800' },
  { 
    category: 'BOM mtl', 
    molding: '100G', 
    priceUSD: '35,000', 
    priceCNY: '252,000', 
    actualValue: '250,500',
    formulas: {
      priceCNY: '=C17*7.2'
    }
  },
  { category: 'BOM mtl', molding: '200G', priceUSD: '55,000', priceCNY: '396,000', actualValue: '394,000' },
  { category: 'BOM mtl', molding: 'BM', priceUSD: '6,500', priceCNY: '46,800', actualValue: '46,500' }
]

// 具体项目数据
export const projectData = {
  'NRE - PCB': [
    { 
      type: '常规', 
      factory: 'A厂', 
      productionType: '批量生产', 
      line: 'Line-01', 
      orderNo: 'WO-2024-001', 
      orderStatus: '进行中', 
      processStatus: '生产中', 
      settlementStatus: '未清算', 
      days: 5, 
      materialNo: 'MAT-001', 
      quantity: 1000, 
      feedTime: '2024-12-01', 
      expectedTime: '2024-12-15', 
      closeTime: '-', 
      actualFeedTime: '2024-12-01 08:00', 
      pm: '张三', 
      project: 'PCB板设计', 
      phase: 'Phase 2',
      formulas: {
        days: '=TODAY()-L2',
        quantity: '=SUM(K2:K6)'
      }
    },
    { type: '紧急', factory: 'A厂', productionType: '小批量', line: 'Line-02', orderNo: 'WO-2024-002', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-002', quantity: 500, feedTime: '2024-09-15', expectedTime: '2024-09-28', closeTime: '-', actualFeedTime: '-', pm: '李四', project: '多层PCB', phase: 'Phase 1' },
    { 
      type: '常规', 
      factory: 'B厂', 
      productionType: '批量生产', 
      line: 'Line-03', 
      orderNo: 'WO-2024-009', 
      orderStatus: '进行中', 
      processStatus: '生产中', 
      settlementStatus: '未清算', 
      days: 7, 
      materialNo: 'MAT-009', 
      quantity: 2000, 
      feedTime: '2024-07-28', 
      expectedTime: '2024-08-18', 
      closeTime: '-', 
      actualFeedTime: '2024-07-28 09:00', 
      pm: '张三', 
      project: '高频PCB', 
      phase: 'Phase 2',
      formulas: {
        days: '=TODAY()-L4'
      }
    },
    { type: '常规', factory: 'C厂', productionType: '批量生产', line: 'Line-04', orderNo: 'WO-2024-010', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 15, materialNo: 'MAT-010', quantity: 1500, feedTime: '2024-05-10', expectedTime: '2024-06-05', closeTime: '2024-06-03', actualFeedTime: '2024-05-10 08:30', pm: '王五', project: '柔性PCB', phase: 'Phase 3' },
    { 
      type: '常规', 
      factory: 'A厂', 
      productionType: '批量生产', 
      line: 'Line-05', 
      orderNo: 'WO-2024-041', 
      orderStatus: '进行中', 
      processStatus: '生产中', 
      settlementStatus: '未清算', 
      days: 6, 
      materialNo: 'MAT-041', 
      quantity: 1800, 
      feedTime: '2024-10-29', 
      expectedTime: '2024-11-17', 
      closeTime: '-', 
      actualFeedTime: '2024-10-29 08:30', 
      pm: '赵六', 
      project: '双面PCB', 
      phase: 'Phase 2',
      formulas: {
        quantity: '=K6+K7+K8'
      }
    },
    { type: '紧急', factory: 'B厂', productionType: '小批量', line: 'Line-06', orderNo: 'WO-2024-042', orderStatus: '进行中', processStatus: '质检中', settlementStatus: '未清算', days: 4, materialNo: 'MAT-042', quantity: 800, feedTime: '2024-08-12', expectedTime: '2024-08-24', closeTime: '-', actualFeedTime: '2024-08-12 09:00', pm: '孙七', project: '刚性PCB', phase: 'Phase 2' },
    { type: '常规', factory: 'C厂', productionType: '批量生产', line: 'Line-07', orderNo: 'WO-2024-043', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-043', quantity: 1200, feedTime: '2024-06-08', expectedTime: '2024-06-20', closeTime: '-', actualFeedTime: '-', pm: '周八', project: '高密度PCB', phase: 'Phase 1' },
    { type: '常规', factory: 'A厂', productionType: '批量生产', line: 'Line-08', orderNo: 'WO-2024-044', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 13, materialNo: 'MAT-044', quantity: 2500, feedTime: '2024-03-08', expectedTime: '2024-04-05', closeTime: '2024-04-04', actualFeedTime: '2024-03-08 08:00', pm: '吴九', project: '阻抗板PCB', phase: 'Phase 3' },
    { type: '常规', factory: 'B厂', productionType: '批量生产', line: 'Line-09', orderNo: 'WO-2024-058', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 10, materialNo: 'MAT-058', quantity: 1600, feedTime: '2024-01-15', expectedTime: '2024-02-05', closeTime: '2024-02-04', actualFeedTime: '2024-01-15 09:00', pm: '郑十', project: '单面PCB', phase: 'Phase 3' },
    { type: '紧急', factory: 'C厂', productionType: '小批量', line: 'Line-10', orderNo: 'WO-2024-059', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 8, materialNo: 'MAT-059', quantity: 900, feedTime: '2024-04-20', expectedTime: '2024-05-10', closeTime: '-', actualFeedTime: '2024-04-20 10:00', pm: '李四', project: '多层HDI板', phase: 'Phase 2' }
  ],
  'NRE - PCBA': [
    { type: '常规', factory: 'B厂', productionType: '批量生产', line: 'Line-05', orderNo: 'WO-2024-003', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 12, materialNo: 'MAT-003', quantity: 2000, feedTime: '2024-02-20', expectedTime: '2024-03-10', closeTime: '2024-03-08', actualFeedTime: '2024-02-20 09:00', pm: '王五', project: 'PCBA组装', phase: 'Phase 3' },
    { type: '常规', factory: 'B厂', productionType: '批量生产', line: 'Line-06', orderNo: 'WO-2024-004', orderStatus: '进行中', processStatus: '质检中', settlementStatus: '未清算', days: 8, materialNo: 'MAT-004', quantity: 1500, feedTime: '2024-11-28', expectedTime: '2024-12-18', closeTime: '-', actualFeedTime: '2024-11-28 10:00', pm: '赵六', project: '主控板组装', phase: 'Phase 2' },
    { type: '紧急', factory: 'A厂', productionType: '小批量', line: 'Line-07', orderNo: 'WO-2024-011', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 4, materialNo: 'MAT-011', quantity: 800, feedTime: '2024-05-12', expectedTime: '2024-05-24', closeTime: '-', actualFeedTime: '2024-05-12 08:00', pm: '李四', project: '电源板组装', phase: 'Phase 2' },
    { type: '常规', factory: 'C厂', productionType: '批量生产', line: 'Line-08', orderNo: 'WO-2024-012', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-012', quantity: 1200, feedTime: '2024-08-18', expectedTime: '2024-08-30', closeTime: '-', actualFeedTime: '-', pm: '张三', project: '接口板组装', phase: 'Phase 1' },
    { type: '常规', factory: 'A厂', productionType: '批量生产', line: 'Line-09', orderNo: 'WO-2024-045', orderStatus: '进行中', processStatus: '装配中', settlementStatus: '未清算', days: 5, materialNo: 'MAT-045', quantity: 1000, feedTime: '2024-07-01', expectedTime: '2024-07-15', closeTime: '-', actualFeedTime: '2024-07-01 09:30', pm: '郑十', project: '显示板组装', phase: 'Phase 2' },
    { type: '高优先级', factory: 'B厂', productionType: '批量生产', line: 'Line-10', orderNo: 'WO-2024-046', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 7, materialNo: 'MAT-046', quantity: 1800, feedTime: '2024-10-07', expectedTime: '2024-10-27', closeTime: '-', actualFeedTime: '2024-10-07 08:00', pm: '李四', project: '通讯板组装', phase: 'Phase 2' },
    { type: '常规', factory: 'C厂', productionType: '批量生产', line: 'Line-11', orderNo: 'WO-2024-047', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 11, materialNo: 'MAT-047', quantity: 2200, feedTime: '2024-04-15', expectedTime: '2024-05-08', closeTime: '2024-05-07', actualFeedTime: '2024-04-15 09:00', pm: '王五', project: '控制板组装', phase: 'Phase 3' },
    { type: '紧急', factory: 'A厂', productionType: '小批量', line: 'Line-12', orderNo: 'WO-2024-048', orderStatus: '进行中', processStatus: '测试中', settlementStatus: '未清算', days: 3, materialNo: 'MAT-048', quantity: 600, feedTime: '2024-09-04', expectedTime: '2024-09-13', closeTime: '-', actualFeedTime: '2024-09-04 10:00', pm: '张三', project: '传感板组装', phase: 'Phase 2' },
    { type: '常规', factory: 'B厂', productionType: '批量生产', line: 'Line-13', orderNo: 'WO-2024-060', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 9, materialNo: 'MAT-060', quantity: 1400, feedTime: '2024-01-10', expectedTime: '2024-01-30', closeTime: '2024-01-29', actualFeedTime: '2024-01-10 08:30', pm: '周八', project: '驱动板组装', phase: 'Phase 3' },
    { type: '常规', factory: 'C厂', productionType: '批量生产', line: 'Line-14', orderNo: 'WO-2024-061', orderStatus: '进行中', processStatus: '焊接中', settlementStatus: '未清算', days: 6, materialNo: 'MAT-061', quantity: 1100, feedTime: '2024-06-22', expectedTime: '2024-07-08', closeTime: '-', actualFeedTime: '2024-06-22 09:30', pm: '孙七', project: '信号板组装', phase: 'Phase 2' }
  ],
  'NRE - Machining housing': [
    { type: '常规', factory: 'D厂', productionType: '定制生产', line: 'Line-09', orderNo: 'WO-2024-013', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 6, materialNo: 'MAT-013', quantity: 500, feedTime: '2024-11-30', expectedTime: '2024-12-16', closeTime: '-', actualFeedTime: '2024-11-30 09:30', pm: '孙七', project: '铝合金外壳', phase: 'Phase 2' },
    { type: '高优先级', factory: 'D厂', productionType: '定制生产', line: 'Line-10', orderNo: 'WO-2024-014', orderStatus: '进行中', processStatus: '加工中', settlementStatus: '未清算', days: 8, materialNo: 'MAT-014', quantity: 600, feedTime: '2024-11-26', expectedTime: '2024-12-18', closeTime: '-', actualFeedTime: '2024-11-26 08:00', pm: '周八', project: '不锈钢机箱', phase: 'Phase 2' },
    { type: '常规', factory: 'E厂', productionType: '批量生产', line: 'Line-11', orderNo: 'WO-2024-015', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 14, materialNo: 'MAT-015', quantity: 1000, feedTime: '2024-11-08', expectedTime: '2024-12-01', closeTime: '2024-11-30', actualFeedTime: '2024-11-08 08:30', pm: '王五', project: '塑料外壳', phase: 'Phase 3' },
    { type: '常规', factory: 'D厂', productionType: '定制生产', line: 'Line-13', orderNo: 'WO-2024-049', orderStatus: '进行中', processStatus: '铣削中', settlementStatus: '未清算', days: 9, materialNo: 'MAT-049', quantity: 700, feedTime: '2024-11-23', expectedTime: '2024-12-19', closeTime: '-', actualFeedTime: '2024-11-23 09:00', pm: '赵六', project: '钛合金外壳', phase: 'Phase 2' },
    { type: '紧急', factory: 'E厂', productionType: '小批量', line: 'Line-14', orderNo: 'WO-2024-050', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-050', quantity: 300, feedTime: '2024-12-09', expectedTime: '2024-12-16', closeTime: '-', actualFeedTime: '-', pm: '孙七', project: '镁合金机箱', phase: 'Phase 1' },
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-15', orderNo: 'WO-2024-051', orderStatus: '进行中', processStatus: '抛光中', settlementStatus: '未清算', days: 5, materialNo: 'MAT-051', quantity: 800, feedTime: '2024-12-01', expectedTime: '2024-12-15', closeTime: '-', actualFeedTime: '2024-12-01 08:00', pm: '周八', project: '碳纤维外壳', phase: 'Phase 2' }
  ],
  'NRE - Optics': [
    { type: '高优先级', factory: 'F厂', productionType: '定制生产', line: 'Line-12', orderNo: 'WO-2024-016', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 5, materialNo: 'MAT-016', quantity: 300, feedTime: '2024-12-01', expectedTime: '2024-12-15', closeTime: '-', actualFeedTime: '2024-12-01 09:00', pm: '赵六', project: '光学镜头', phase: 'Phase 2' },
    { type: '常规', factory: 'F厂', productionType: '批量生产', line: 'Line-13', orderNo: 'WO-2024-017', orderStatus: '进行中', processStatus: '检测中', settlementStatus: '未清算', days: 7, materialNo: 'MAT-017', quantity: 500, feedTime: '2024-11-28', expectedTime: '2024-12-18', closeTime: '-', actualFeedTime: '2024-11-28 10:00', pm: '孙七', project: '光纤组件', phase: 'Phase 2' },
    { type: '常规', factory: 'F厂', productionType: '批量生产', line: 'Line-16', orderNo: 'WO-2024-052', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 10, materialNo: 'MAT-052', quantity: 600, feedTime: '2024-11-18', expectedTime: '2024-12-08', closeTime: '2024-12-07', actualFeedTime: '2024-11-18 08:30', pm: '吴九', project: '激光组件', phase: 'Phase 3' },
    { type: '紧急', factory: 'F厂', productionType: '小批量', line: 'Line-17', orderNo: 'WO-2024-053', orderStatus: '进行中', processStatus: '镀膜中', settlementStatus: '未清算', days: 4, materialNo: 'MAT-053', quantity: 200, feedTime: '2024-12-03', expectedTime: '2024-12-13', closeTime: '-', actualFeedTime: '2024-12-03 09:30', pm: '郑十', project: '光学滤镜', phase: 'Phase 2' },
    { type: '常规', factory: 'F厂', productionType: '批量生产', line: 'Line-18', orderNo: 'WO-2024-054', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-054', quantity: 800, feedTime: '2024-12-10', expectedTime: '2024-12-22', closeTime: '-', actualFeedTime: '-', pm: '李四', project: '棱镜组件', phase: 'Phase 1' }
  ],
  'NRE - Housing': [
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-14', orderNo: 'WO-2024-018', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 9, materialNo: 'MAT-018', quantity: 1500, feedTime: '2024-11-22', expectedTime: '2024-12-20', closeTime: '-', actualFeedTime: '2024-11-22 08:00', pm: '李四', project: '设备外壳', phase: 'Phase 2' },
    { type: '紧急', factory: 'E厂', productionType: '小批量', line: 'Line-15', orderNo: 'WO-2024-019', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-019', quantity: 400, feedTime: '2024-12-06', expectedTime: '2024-12-13', closeTime: '-', actualFeedTime: '-', pm: '张三', project: '防护罩', phase: 'Phase 1' },
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-19', orderNo: 'WO-2024-055', orderStatus: '进行中', processStatus: '喷涂中', settlementStatus: '未清算', days: 6, materialNo: 'MAT-055', quantity: 1200, feedTime: '2024-11-30', expectedTime: '2024-12-16', closeTime: '-', actualFeedTime: '2024-11-30 09:00', pm: '王五', project: '仪器外壳', phase: 'Phase 2' },
    { type: '高优先级', factory: 'E厂', productionType: '定制生产', line: 'Line-20', orderNo: 'WO-2024-056', orderStatus: '进行中', processStatus: '组装中', settlementStatus: '未清算', days: 7, materialNo: 'MAT-056', quantity: 900, feedTime: '2024-11-27', expectedTime: '2024-12-17', closeTime: '-', actualFeedTime: '2024-11-27 08:30', pm: '赵六', project: '机柜外壳', phase: 'Phase 2' },
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-21', orderNo: 'WO-2024-057', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 12, materialNo: 'MAT-057', quantity: 1800, feedTime: '2024-11-12', expectedTime: '2024-12-10', closeTime: '2024-12-09', actualFeedTime: '2024-11-12 08:00', pm: '孙七', project: '控制柜外壳', phase: 'Phase 3' }
  ],
  'Tooling - Lens': [
    { type: '高优先级', factory: 'F厂', productionType: '定制生产', line: 'Line-16', orderNo: 'WO-2024-005', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 3, materialNo: 'MAT-005', quantity: 300, feedTime: '2024-12-03', expectedTime: '2024-12-20', closeTime: '-', actualFeedTime: '2024-12-03 07:30', pm: '孙七', project: '模具镜片', phase: 'Phase 1' },
    { type: '常规', factory: 'F厂', productionType: '批量生产', line: 'Line-17', orderNo: 'WO-2024-020', orderStatus: '进行中', processStatus: '开模中', settlementStatus: '未清算', days: 11, materialNo: 'MAT-020', quantity: 800, feedTime: '2024-11-18', expectedTime: '2024-12-22', closeTime: '-', actualFeedTime: '2024-11-18 09:00', pm: '王五', project: '透镜模具', phase: 'Phase 2' }
  ],
  'Tooling - Cover': [
    { type: '常规', factory: 'A厂', productionType: '批量生产', line: 'Line-18', orderNo: 'WO-2024-006', orderStatus: '进行中', processStatus: '装配中', settlementStatus: '未清算', days: 6, materialNo: 'MAT-006', quantity: 800, feedTime: '2024-11-30', expectedTime: '2024-12-16', closeTime: '-', actualFeedTime: '2024-11-30 08:30', pm: '周八', project: '上盖模具', phase: 'Phase 2' },
    { type: '紧急', factory: 'A厂', productionType: '小批量', line: 'Line-19', orderNo: 'WO-2024-007', orderStatus: '已暂停', processStatus: '已暂停', settlementStatus: '未清算', days: 2, materialNo: 'MAT-007', quantity: 200, feedTime: '2024-12-04', expectedTime: '2024-12-11', closeTime: '-', actualFeedTime: '2024-12-04 09:00', pm: '吴九', project: '防尘盖模具', phase: 'Phase 1' },
    { type: '常规', factory: 'B厂', productionType: '批量生产', line: 'Line-20', orderNo: 'WO-2024-021', orderStatus: '进行中', processStatus: '加工中', settlementStatus: '未清算', days: 8, materialNo: 'MAT-021', quantity: 1000, feedTime: '2024-11-26', expectedTime: '2024-12-19', closeTime: '-', actualFeedTime: '2024-11-26 10:00', pm: '赵六', project: '后盖模具', phase: 'Phase 2' }
  ],
  'Tooling - CB': [
    { type: '常规', factory: 'C厂', productionType: '批量生产', line: 'Line-21', orderNo: 'WO-2024-022', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 10, materialNo: 'MAT-022', quantity: 1200, feedTime: '2024-11-20', expectedTime: '2024-12-22', closeTime: '-', actualFeedTime: '2024-11-20 08:00', pm: '李四', project: 'CB模具', phase: 'Phase 2' },
    { type: '高优先级', factory: 'C厂', productionType: '定制生产', line: 'Line-22', orderNo: 'WO-2024-023', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-023', quantity: 600, feedTime: '2024-12-07', expectedTime: '2024-12-21', closeTime: '-', actualFeedTime: '-', pm: '张三', project: '精密CB模', phase: 'Phase 1' }
  ],
  'Tooling - MIM': [
    { type: '常规', factory: 'G厂', productionType: '批量生产', line: 'Line-23', orderNo: 'WO-2024-024', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 12, materialNo: 'MAT-024', quantity: 1500, feedTime: '2024-11-15', expectedTime: '2024-12-25', closeTime: '-', actualFeedTime: '2024-11-15 08:30', pm: '王五', project: 'MIM注塑模', phase: 'Phase 2' },
    { type: '常规', factory: 'G厂', productionType: '批量生产', line: 'Line-24', orderNo: 'WO-2024-025', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 18, materialNo: 'MAT-025', quantity: 2000, feedTime: '2024-10-28', expectedTime: '2024-12-05', closeTime: '2024-12-04', actualFeedTime: '2024-10-28 09:00', pm: '孙七', project: '金属粉末模', phase: 'Phase 3' }
  ],
  'Tooling - H': [
    { type: '常规', factory: 'H厂', productionType: '批量生产', line: 'Line-25', orderNo: 'WO-2024-026', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 7, materialNo: 'MAT-026', quantity: 900, feedTime: '2024-11-27', expectedTime: '2024-12-17', closeTime: '-', actualFeedTime: '2024-11-27 08:00', pm: '周八', project: 'H型模具', phase: 'Phase 2' }
  ],
  'BOM mtl - 1.6T/0.8T': [
    { type: '常规', factory: 'I厂', productionType: '批量生产', line: 'Line-26', orderNo: 'WO-2024-027', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 5, materialNo: 'MAT-027', quantity: 5000, feedTime: '2024-12-01', expectedTime: '2024-12-15', closeTime: '-', actualFeedTime: '2024-12-01 08:00', pm: '吴九', project: '1.6T板材', phase: 'Phase 2' },
    { type: '常规', factory: 'I厂', productionType: '批量生产', line: 'Line-27', orderNo: 'WO-2024-028', orderStatus: '进行中', processStatus: '备料中', settlementStatus: '未清算', days: 3, materialNo: 'MAT-028', quantity: 3000, feedTime: '2024-12-03', expectedTime: '2024-12-13', closeTime: '-', actualFeedTime: '2024-12-03 09:00', pm: '赵六', project: '0.8T板材', phase: 'Phase 1' }
  ],
  'BOM mtl - 800G': [
    { type: '高优先级', factory: 'J厂', productionType: '批量生产', line: 'Line-28', orderNo: 'WO-2024-029', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 9, materialNo: 'MAT-029', quantity: 2000, feedTime: '2024-11-22', expectedTime: '2024-12-20', closeTime: '-', actualFeedTime: '2024-11-22 08:30', pm: '李四', project: '800G光模块', phase: 'Phase 2' },
    { type: '常规', factory: 'J厂', productionType: '批量生产', line: 'Line-29', orderNo: 'WO-2024-030', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-030', quantity: 1500, feedTime: '2024-12-08', expectedTime: '2024-12-22', closeTime: '-', actualFeedTime: '-', pm: '张三', project: '800G芯片', phase: 'Phase 1' }
  ],
  'BOM mtl - AOC': [
    { type: '常规', factory: 'K厂', productionType: '批量生产', line: 'Line-30', orderNo: 'WO-2024-031', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 6, materialNo: 'MAT-031', quantity: 1000, feedTime: '2024-11-30', expectedTime: '2024-12-16', closeTime: '-', actualFeedTime: '2024-11-30 08:00', pm: '王五', project: 'AOC线缆', phase: 'Phase 2' },
    { type: '紧急', factory: 'K厂', productionType: '小批量', line: 'Line-31', orderNo: 'WO-2024-032', orderStatus: '进行中', processStatus: '测试中', settlementStatus: '未清算', days: 4, materialNo: 'MAT-032', quantity: 500, feedTime: '2024-12-02', expectedTime: '2024-12-12', closeTime: '-', actualFeedTime: '2024-12-02 09:30', pm: '孙七', project: 'AOC连接器', phase: 'Phase 2' }
  ],
  'BOM mtl - 预研': [
    { type: '高优先级', factory: 'L厂', productionType: '定制生产', line: 'Line-32', orderNo: 'WO-2024-033', orderStatus: '进行中', processStatus: '研发中', settlementStatus: '未清算', days: 15, materialNo: 'MAT-033', quantity: 100, feedTime: '2024-11-10', expectedTime: '2024-12-25', closeTime: '-', actualFeedTime: '2024-11-10 08:00', pm: '周八', project: '新材料预研', phase: 'Phase 1' },
    { type: '常规', factory: 'L厂', productionType: '定制生产', line: 'Line-33', orderNo: 'WO-2024-034', orderStatus: '待审核', processStatus: '待开始', settlementStatus: '未清算', days: 0, materialNo: 'MAT-034', quantity: 200, feedTime: '2024-12-09', expectedTime: '2024-12-30', closeTime: '-', actualFeedTime: '-', pm: '吴九', project: '工艺预研', phase: 'Phase 1' }
  ],
  'BOM mtl - 100G': [
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-34', orderNo: 'WO-2024-008', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 10, materialNo: 'MAT-008', quantity: 1200, feedTime: '2024-03-25', expectedTime: '2024-04-22', closeTime: '-', actualFeedTime: '2024-03-25 08:00', pm: '郑十', project: '100G光模块', phase: 'Phase 3' },
    { type: '常规', factory: 'M厂', productionType: '批量生产', line: 'Line-35', orderNo: 'WO-2024-035', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 14, materialNo: 'MAT-035', quantity: 2500, feedTime: '2024-06-05', expectedTime: '2024-07-08', closeTime: '2024-07-07', actualFeedTime: '2024-06-05 09:00', pm: '赵六', project: '100G收发器', phase: 'Phase 3' },
    { type: '紧急', factory: 'M厂', productionType: '小批量', line: 'Line-36', orderNo: 'WO-2024-036', orderStatus: '进行中', processStatus: '装配中', settlementStatus: '未清算', days: 5, materialNo: 'MAT-036', quantity: 800, feedTime: '2024-09-11', expectedTime: '2024-09-24', closeTime: '-', actualFeedTime: '2024-09-11 10:00', pm: '李四', project: '100G交换机', phase: 'Phase 2' },
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-37', orderNo: 'WO-2024-062', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 12, materialNo: 'MAT-062', quantity: 1800, feedTime: '2024-01-20', expectedTime: '2024-02-15', closeTime: '2024-02-14', actualFeedTime: '2024-01-20 08:30', pm: '吴九', project: '100G路由器', phase: 'Phase 3' },
    { type: '高优先级', factory: 'M厂', productionType: '批量生产', line: 'Line-38', orderNo: 'WO-2024-063', orderStatus: '进行中', processStatus: '测试中', settlementStatus: '未清算', days: 7, materialNo: 'MAT-063', quantity: 1500, feedTime: '2024-08-15', expectedTime: '2024-09-05', closeTime: '-', actualFeedTime: '2024-08-15 09:00', pm: '王五', project: '100G网卡', phase: 'Phase 2' },
    { type: '常规', factory: 'D厂', productionType: '批量生产', line: 'Line-39', orderNo: 'WO-2024-064', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 8, materialNo: 'MAT-064', quantity: 2000, feedTime: '2024-10-18', expectedTime: '2024-11-10', closeTime: '-', actualFeedTime: '2024-10-18 08:00', pm: '张三', project: '100G接口模块', phase: 'Phase 2' }
  ],
  'BOM mtl - 200G': [
    { type: '高优先级', factory: 'N厂', productionType: '批量生产', line: 'Line-37', orderNo: 'WO-2024-037', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 8, materialNo: 'MAT-037', quantity: 1800, feedTime: '2024-11-26', expectedTime: '2024-12-19', closeTime: '-', actualFeedTime: '2024-11-26 08:00', pm: '张三', project: '200G光模块', phase: 'Phase 2' },
    { type: '常规', factory: 'N厂', productionType: '批量生产', line: 'Line-38', orderNo: 'WO-2024-038', orderStatus: '进行中', processStatus: '质检中', settlementStatus: '未清算', days: 6, materialNo: 'MAT-038', quantity: 1500, feedTime: '2024-11-29', expectedTime: '2024-12-16', closeTime: '-', actualFeedTime: '2024-11-29 09:00', pm: '王五', project: '200G接口卡', phase: 'Phase 2' }
  ],
  'BOM mtl - BM': [
    { type: '常规', factory: 'O厂', productionType: '批量生产', line: 'Line-39', orderNo: 'WO-2024-039', orderStatus: '进行中', processStatus: '生产中', settlementStatus: '未清算', days: 7, materialNo: 'MAT-039', quantity: 3000, feedTime: '2024-11-27', expectedTime: '2024-12-18', closeTime: '-', actualFeedTime: '2024-11-27 08:30', pm: '孙七', project: 'BM基板', phase: 'Phase 2' },
    { type: '常规', factory: 'O厂', productionType: '批量生产', line: 'Line-40', orderNo: 'WO-2024-040', orderStatus: '已完成', processStatus: '已完成', settlementStatus: '已清算', days: 12, materialNo: 'MAT-040', quantity: 2000, feedTime: '2024-11-12', expectedTime: '2024-12-10', closeTime: '2024-12-09', actualFeedTime: '2024-11-12 09:00', pm: '周八', project: 'BM组件', phase: 'Phase 3' }
  ]
}
