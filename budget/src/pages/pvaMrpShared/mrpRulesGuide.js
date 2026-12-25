/**
 * MRP 运算与 BOM 匹配规则（页面「规则说明」唯一文案源）。
 * 修改 `mrp_engine` 中粗需求 / BOM 展开逻辑时，必须同步更新本文件。
 * 对应 Python：`mrp/bom_rules.py`、`rough_demand.py`、`expansion.py`
 */
export const MRP_RULES_UPDATED = '2026-12-23b'

export const mrpRulesSections = [
  {
    id: 'match',
    title: 'BOM 与计划 / 制程对齐',
    body: [
      'BOM 里的<strong>项目代码</strong>与计划输入（Plan Input）的<strong>项目代码</strong>一致才参与运算。',
      'BOM 里的<strong>机种</strong>对应计划里的<strong>客户</strong>（常见为三位机种代码）。计划里还有「非三位代码」类客户（描述性名称等），这类客户在 BOM 机种列往往<strong>没有单独一行</strong>：粗需求仍可按制程参数展开；正式 BOM 下钻时只匹配 BOM 上有机种行或机种为空的通用行。',
      'BOM 里的<strong>制程端 / PCBA 料号</strong>与制程参数表中该阶的<strong>制程端 / PCBA 料号</strong>对应，用来把某一阶需求挂到正确的 BOM 父件 / PCBA 节点。',
      '粗需求阶段：按计划输入 × 制程参数（良率、周期、厂别份额）自成品向链上各阶倒推，<strong>不读 BOM 子件</strong>。完整 BOM 展开（full-run）在粗需求口径稳定后，用本节的匹配键把各阶数量接到 BOM 树上。'
    ]
  },
  {
    id: 'real-qty',
    title: '真实用量（替代组）',
    body: [
      'BOM 表 <code>Qty-BOM</code> 为单层用量。展开时还乘<strong>真实用量</strong>（再乘 1+报废率）：',
      '替代组<strong>为空</strong> → 真实用量 = Qty-BOM。',
      '替代组<strong>非空</strong>且<strong>优先级 = 1</strong> → 真实用量 = Qty-BOM。',
      '替代组<strong>非空</strong>且<strong>优先级 &gt; 1</strong>（或未填优先级）→ 真实用量 = 0（该料号不参与展开，记入替代组跳过列表）。',
      '某一阶的需求量（例如 Module 阶）× 各子件真实用量 = 该 BOM 料号在对应日期的毛需求；同层同料同周合并。'
    ]
  },
  {
    id: 'timing',
    title: '需求时间与提前期',
    body: [
      'BOM 子件若<strong>没有维护提前期</strong>（物料主数据交期为空或 0），其<strong>需求日期与所属制程端 / PCBA 料号</strong>在制程链上的时间对齐，不因交期把需求周再往前推。',
      '有提前期的外购件：交期只影响<strong>建议下单周次</strong>，不把毛需求周提前（避免缺口落在尚未需要料的周）。',
      '制程周期：子件相对父件的需求周 = 按制程参数链上相邻两阶偏移之差（成品投产周由计划输入确定，向上游为负偏移 = 提前）。'
    ]
  },
  {
    id: 'rough',
    title: '粗需求（当前默认运算）',
    body: [
      '运算版本（光学投产-DP / 瓶颈分配-物料 / 6+6 组合执行版）决定计划输入取哪一类度量（销售预测、瓶颈物料等）。',
      '厂别：制程参数中的厂别与计划行 metric 中括号内厂区匹配；无匹配或未维护份额时该厂别按 100% 计（见引擎 warning）。',
      '无制程行上的 33% 均分：制程参数未写比例时按 100% 除良率，不按制程端个数均分。',
      '导出 Excel「粗需求」含良率、份额、父子阶 trace；需求明细页<strong>粗需求</strong>保留成品→制程端连线，<strong>BOM 细需求</strong>只展示数量不画连线。',
      '每次 MRP 运算：先按<strong>客户</strong>（计划 Customer / 机种）拆粗需求，再对每个<strong>制程端/PCBA 料号</strong>的数量向下乘 BOM 真实用量，写入 <code>BOM需求</code> 行。'
    ]
  },
  {
    id: 'bom-stage',
    title: 'BOM 细需求：按制程阶段对接',
    body: [
      'BOM 维护表按<strong>制程阶段</strong>平铺：<code>制程端/PCBA料号</code> 列就是制程参数里的制程端，取值可能是阶段名（Module / BOSA / CB / COC / OE…）或 PCBA 料号（如 <code>504-2590</code>）。',
      '匹配顺序：先用 <code>制程端/PCBA料号</code> 找 BOM 阶段，找不到再用<strong>大制程名</strong>。',
      '一个阶段下会有多颗 <code>Parent_PN</code>（并行组件），其子件互不重叠，因此细需求是<strong>单层展开</strong>，不递归。',
      '用量取该制程端的<strong>产出量</strong>（已含良率）：Module 产 25930，就按 25930 × 真实用量算它的组件。',
      '同一 BOM 阶段只由<strong>一个</strong>制程端展开（取需求量最大者），其余同阶制程端（如 OB / OE / Preform 共享 BOSA）跳过并记 warning，避免重复放大。',
      '子件如果本身就是制程端（有独立阶段，如 <code>504-2590</code>），只由它自己的阶段展开，不在父阶段再算一次。',
      '机种匹配：BOM <code>机种</code> 需包含计划客户代号（<code>699&amp;国际others</code> → <code>699</code>）；都对不上时退回该阶段全部 BOM 行。',
      'BOM 数据源：优先 <code>mrp_bom</code>；为空时自动回退 <code>BN_BomMaintain</code>（取各项目最新版本号）。'
    ]
  }
]