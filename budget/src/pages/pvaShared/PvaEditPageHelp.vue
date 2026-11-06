<template>
  <div id="page-help" class="pva-edit-help" :class="{ 'pva-edit-help--inline': inline }">
    <button type="button" class="pva-edit-help-trigger" @click="open">
      使用说明与系统逻辑
    </button>

    <el-dialog
      v-model="dialogVisible"
      class="pva-edit-help-dialog"
      :title="dialogTitle"
      width="min(960px, 94vw)"
      append-to-body
      align-center
      destroy-on-close
      @closed="onClosed"
    >
      <div class="pva-edit-help-body">
        <p class="pva-edit-help-section-label">一、取值总则（全表适用，按优先级从高到低）</p>
        <div class="pva-edit-help-keybox">
          <p v-for="(line, i) in principleLines" :key="'p' + i" v-html="line" />
        </div>

        <p class="pva-edit-help-section-label">二、适用范围与数据权限</p>
        <ol class="pva-edit-help-list pva-edit-help-list--formal">
          <li v-for="(line, i) in scopeLines" :key="'s' + i" v-html="line" />
        </ol>

        <p class="pva-edit-help-section-label">三、页面操作说明</p>
        <ol class="pva-edit-help-list pva-edit-help-list--formal">
          <li v-for="(line, i) in usageLines" :key="'u' + i" v-html="line" />
        </ol>

        <p class="pva-edit-help-section-label">四、字段取值规则</p>
        <p class="pva-edit-help-hint">
          下表「优先级」与第一节总则一致：<span class="tag-p1">P1</span> 已保存值 →
          <span class="tag-p2">P2</span> 规则/匹配 →
          <span class="tag-p3">P3</span> 往月继承 →
          <span class="tag-p4">P4</span> SAP 原值或默认。
          <span class="tag-yellow">黄底行</span> 为可维护黄列（与导出 Excel 可提交列一致）。
        </p>
        <div class="pva-edit-help-table-wrap">
          <table class="pva-edit-help-table">
            <thead>
              <tr>
                <th>字段</th>
                <th>类型</th>
                <th>优先级与规则说明</th>
                <th>写入说明</th>
              </tr>
            </thead>
            <tbody>
              <tr
                v-for="(row, i) in columnRows"
                :key="'c' + i"
                :class="{ 'row-yellow': row.editable }"
              >
                <td class="col-name">{{ row.col }}</td>
                <td class="col-type">{{ row.editable ? '可编辑' : '只读' }}</td>
                <td class="col-rule" v-html="row.rule" />
                <td>{{ row.after }}</td>
              </tr>
            </tbody>
          </table>
        </div>

        <p class="pva-edit-help-section-label">五、原始 SAP 数据导入（每月上传）</p>
        <ol class="pva-edit-help-list pva-edit-help-list--formal">
          <li v-for="(line, i) in rawImportLines" :key="'r' + i" v-html="line" />
        </ol>

        <p class="pva-edit-help-foot">
          说明：灰列业务字段由系统统一计算，与 PVA 查询页一致；看板「分析汇总-PDM」与查询页共用同一汇总结果。
        </p>
      </div>
    </el-dialog>
  </div>
</template>

<script>
const PRINCIPLE = {
  shared: [
    '<span class="prio-line"><span class="tag-p1">P1</span><strong>以系统已保存值为准。</strong>含页面保存、Excel 提交写入的内容；该行已有提交人时，以当月已保存值为准（含有意留空），不再用往月或自动规则覆盖。</span>',
    '<span class="prio-line"><span class="tag-p2">P2</span><strong>规则与匹配。</strong>无有效保存值且该字段未被人工指定时，按业务规则自动匹配或计算（见第四节）。自动匹配的项目仅用于页面展示；<strong>须提交后才会保存为正式项目</strong>。</span>',
    '<span class="prio-line"><span class="tag-p3">P3</span><strong>往月继承（限定字段）。</strong>仅对指定字段、且<strong>提交人为空</strong>的行：按关联键向前逐月取最近非空值；原始 SAP 导入完成后也可写入当月数据。</span>',
    '<span class="prio-line"><span class="tag-p4">P4</span><strong>SAP 原值及其他。</strong>数量、金额等来自当月 SAP 导入；无上述来源时按默认值或留空。</span>'
  ],
  inventoryExtra:
    '库存补充：消耗规则经人工提交后，以已保存值为准，不再自动重算；项目经人工指定后，不再被自动匹配覆盖。',
  opoExtra:
    'OPO 补充：项目经人工指定后，不再被自动匹配覆盖；Excel 导入时<strong>仅填写过的黄列</strong>会更新，空单元格不覆盖原值。'
}

const SCOPE = {
  inventory: [
    '可维护版本号为<strong>当前自然月的上一日历月</strong>（示例：2026 年 11 月维护 → 版本 202610）。其他版本仅可查询。',
    '数据维护权限：原材料行由对应项目 MC 维护；成品、半成品行由对应项目 PC 维护。',
    '多人维护：若某黄列已由他人提交且与您的导入不一致，系统提示并跳过该格（不覆盖他人已提交内容）。'
  ],
  opo: [
    '可维护版本号规则与库存明细一致（上一日历月）。',
    '数据维护权限与库存明细一致（MC / PC 按行分责）。',
    'Excel 导入仅更新填写过的黄列；页面保存更新当前行已修改的黄列。'
  ]
}

const USAGE = {
  inventory: [
    '<strong>仅黄列修改会产生变更并纳入提交</strong>；灰列及展示列（如周别、项目组）修改无效、不提交。',
    '「保存」：保存当前行黄列改动。「提交修改」：提交有黄列变更的行。「提交全部」：提交可见范围内有变更的行，并记录提交人、提交时间及完成状态。',
    '导出 Excel 维护后，可通过页面导入或 Excel「全部提交」回写。Excel「全部提交」<strong>仅标记本次导出文件中的行</strong>；与页面「提交全部」的范围可能因账号可见范围不同而不一致。',
    'Excel 导入提示的「修改」行数，按相对导出时快照的黄列差异统计；项目与导出时一致时不触发 MC 转移通知。',
    '列筛选：点「确定」或 Enter 生效；搜索后仅应用当前列表中勾选项（精确匹配优先）。',
    '「项目清单」及 Excel 第二 Sheet 为参考，不参与库存提交。'
  ],
  opo: [
    '<strong>仅黄列修改会产生变更并纳入提交</strong>；灰列及展示列修改无效、不提交。',
    '可在本页维护，或导出 Excel 后导入 / 提交；权限与取值优先级见上文。',
    'Excel「全部提交」仅标记本次导出行；项目相对导出时有变更且符合规则时，可触发 MC 通知。',
    '列筛选方式与库存明细一致。',
    'Excel 第二 Sheet「项目清单」为参考，不参与 OPO 提交。'
  ]
}

const RAW_IMPORT = {
  inventory: [
    '每月上传 SAP 库存后，系统按版本替换当月 SAP 数据。SAP 不含项目名，项目由系统自动匹配供展示，须人工提交后才保存。',
    '备注、消耗原因备注：对<strong>无提交人</strong>的行，可按工厂+物料号从往月继承并写入当月（见 P3）。',
    '物料归属、处理建议、消耗规则、公用/专用、项目等按第四节 P2 规则处理，不与备注继承混用。',
    '同一版本再次上传 SAP 会重建当月行；仅存在于当次上传前的提交内容不会自动保留，可从历史版本继承或重新提交。'
  ],
  opo: [
    '每月上传 OPO 原表后，系统按版本替换当月数据。项目由系统自动匹配供展示，须提交后才保存。',
    '是否取消、备注、采购回复：对<strong>无提交人</strong>的行，可按采购订单+物料号+行项目号从往月继承并写入当月（见 P3）。',
    '项目按 P2 匹配链处理，不在上传步骤整列复制上月项目名。',
    '同一版本再次上传原表的处理原则与库存明细一致。'
  ]
}

function ruleHtml(steps) {
  return steps
    .map((s) => `<div class="rule-step"><span class="tag-${s.p.toLowerCase()}">${s.p}</span>${s.t}</div>`)
    .join('')
}

/** @type {Record<'inventory'|'opo', Array<{col:string, editable:boolean, rule:string, after:string}>>} */
const COLUMNS = {
  inventory: [
    {
      col: '项目',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存的项目名称，或已人工指定/提交过的项目。' },
        {
          p: 'P2',
          t: '否则按序匹配：BOM+EVB BOM（近六个月需求最大项目）→ 上一版本同物料 → PR 模板 → MTR 物料项目；可参考「项目来源」。'
        },
        { p: 'P4', t: '均无则留空，待人工维护。' }
      ]),
      after: '提交或 Excel 回写后保存；相对导出时变更项目可通知 MC。'
    },
    {
      col: '物料归属',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值。' },
        {
          p: 'P2',
          t: '原材料：当月 BOM 清册→「BOM内」；EVB BOM→「EVB」；否则查上一版本；清册已加载仍无→「BOM外」。成品/半成品原则上沿用上一版本，不自动变更。'
        },
        { p: 'P4', t: '仍无则留空。' }
      ]),
      after: '提交后保存。'
    },
    {
      col: '处理建议',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值。' },
        { p: 'P2', t: '当月已在 BOM 或 EVB→「继续使用」；否则查上一版本。' },
        { p: 'P4', t: '仍无则留空。' }
      ]),
      after: '提交后保存。'
    },
    {
      col: '公用/专用',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存的选项（专用、公用、二供、辅耗材）。' },
        { p: 'P2', t: '未保存时：按物料关联项目数量，多项目→公用，单项目→专用。' }
      ]),
      after: '提交后保存；有保存值后展示与汇总均以该值为准。'
    },
    {
      col: '备注',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值（含已提交行的有意留空）。' },
        { p: 'P3', t: '无提交人且未保存：按工厂+物料号向前逐月继承。' },
        { p: 'P4', t: '仍无则留空。' }
      ]),
      after: '提交后保存；有提交人后不再从往月自动带出。'
    },
    {
      col: '消耗规则',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已人工提交过的消耗规则。' },
        {
          p: 'P2',
          t: '原材料：在当月 BOM/EVB 内，按六个月总需求及 EVB Total 与库存数量比较（不低于→正常消耗，否则→缓慢消耗）；不在 BOM/EVB→继承上一版本规则→仍无→无法消耗。成品/半成品沿用上一版本。'
        }
      ]),
      after: '提交后保存，后续以人工维护值为准。'
    },
    {
      col: '消耗原因备注',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值。' },
        { p: 'P3', t: '同「备注」关联方式与条件。' },
        { p: 'P4', t: '仍无则留空。' }
      ]),
      after: '提交后保存。'
    },
    {
      col: '项目组',
      editable: false,
      rule: ruleHtml([
        { p: 'P2', t: '按当前展示「项目」关联项目清单取产品组（项目组）。' },
        { p: 'P4', t: '无项目时显示 NA。' }
      ]),
      after: '只读，不可提交。'
    },
    {
      col: '周别',
      editable: false,
      rule: ruleHtml([{ p: 'P4', t: '按数据上传时间取自然周（示例：40W）。' }]),
      after: '只读。'
    },
    {
      col: 'SAP 数量、金额、账龄等',
      editable: false,
      rule: ruleHtml([{ p: 'P4', t: '以当月版本 SAP 导入数据为准。' }]),
      after: '重新导入 SAP 原表时更新。'
    },
    {
      col: '是否策略',
      editable: false,
      rule: ruleHtml([{ p: 'P2', t: '库存库位为 9039→「是」，否则→「否」。' }]),
      after: '只读。'
    },
    {
      col: 'PM / MC / PC / 项目号等',
      editable: false,
      rule: ruleHtml([{ p: 'P2', t: '按当前「项目」关联项目清单及主数据自动填充。' }]),
      after: '只读。'
    },
    {
      col: '品类、TOP1 机种描述、TOP1 需求数量',
      editable: false,
      rule: ruleHtml([
        { p: 'P2', t: '按物料主数据及 BOM Top1（近六个月、按物料/项目）自动计算。' }
      ]),
      after: '只读。'
    },
    {
      col: '提交人 / 提交时间 / 是否已完成更新',
      editable: false,
      rule: ruleHtml([{ p: 'P4', t: '黄列提交成功后由系统记录。' }]),
      after: '「是否已完成更新」为「是」表示该行已完成维护提交。'
    }
  ],
  opo: [
    {
      col: '项目',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存的项目名称，或已人工指定/提交过的项目。' },
        {
          p: 'P2',
          t: '否则按序：上一版本同公司+物料号 → 上一版本同采购订单+物料+行 → PR（申请单+物料，多行按数量/日期）→ 仅物料 PR → MTR；可参考项目来源。'
        },
        { p: 'P4', t: '均无则留空。' }
      ]),
      after: '有填写导入或提交后保存。'
    },
    {
      col: '是否取消',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值。' },
        { p: 'P3', t: '无提交人且未保存：按采购订单+物料+行项目号从往月继承。' },
        {
          p: 'P4',
          t: '仍无则默认「无法取消」。可选：无法取消、否、Hold、取消尾单（旧选项「是」视为取消尾单）。'
        }
      ]),
      after: '提交或有填写的 Excel 单元格保存。'
    },
    {
      col: '备注',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值。' },
        { p: 'P3', t: '无提交人且未保存：同采购订单+物料+行项目号从往月继承。' },
        { p: 'P4', t: '仍无则留空。' }
      ]),
      after: '提交或有填写导入后保存。'
    },
    {
      col: '采购回复',
      editable: true,
      rule: ruleHtml([
        { p: 'P1', t: '已保存值。' },
        { p: 'P3', t: '条件与关联方式同「备注」。' },
        { p: 'P4', t: '仍无则留空。' }
      ]),
      after: '提交或有填写导入后保存。'
    },
    {
      col: '项目组 / PDM / PM / MC / PC / 项目号',
      editable: false,
      rule: ruleHtml([{ p: 'P2', t: '按当前「项目」关联项目清单自动填充。' }]),
      after: '只读。'
    },
    {
      col: '总需求 TOP1 项目（6个月）',
      editable: false,
      rule: ruleHtml([
        { p: 'P2', t: 'BOM Top1：近六个月按物料/项目取需求最大机种，展示为「机种 + 需求量」。' },
        { p: 'P4', t: '无匹配则留空。' }
      ]),
      after: '只读，不可提交。'
    },
    {
      col: '是否策略',
      editable: false,
      rule: ruleHtml([
        { p: 'P2', t: '采购订单号前两位为 73→「是」，否则→「否」（与库存库位规则不同）。' }
      ]),
      after: '只读。'
    },
    {
      col: '品类 / 物料组描述',
      editable: false,
      rule: ruleHtml([
        { p: 'P2', t: '按当月物料主数据及品类维护表自动计算。' }
      ]),
      after: '只读。'
    },
    {
      col: '周别',
      editable: false,
      rule: ruleHtml([{ p: 'P4', t: '按上传时间取自然周。' }]),
      after: '只读。'
    },
    {
      col: 'SAP 订单、数量、金额等',
      editable: false,
      rule: ruleHtml([{ p: 'P4', t: '以当月版本 OPO 原表导入为准。' }]),
      after: '重新导入原表时更新。'
    },
    {
      col: '提交人 / 提交时间 / 是否已完成更新',
      editable: false,
      rule: ruleHtml([{ p: 'P4', t: '黄列提交成功后由系统写入。' }]),
      after: '用于标识该行是否已完成维护提交。'
    }
  ]
}

const TITLES = {
  inventory: 'SAP 库存明细 · 使用说明与系统逻辑',
  opo: 'OPO 明细 · 使用说明与系统逻辑'
}

export default {
  name: 'PvaEditPageHelp',
  props: {
    variant: {
      type: String,
      required: true,
      validator: (v) => v === 'inventory' || v === 'opo'
    },
    inline: { type: Boolean, default: false }
  },
  data() {
    return {
      dialogVisible: false
    }
  },
  computed: {
    principleLines() {
      const lines = [...PRINCIPLE.shared]
      const extra = this.variant === 'opo' ? PRINCIPLE.opoExtra : PRINCIPLE.inventoryExtra
      lines.push(`<span class="prio-line prio-line--note">${extra}</span>`)
      return lines
    },
    usageLines() {
      return USAGE[this.variant] || USAGE.inventory
    },
    scopeLines() {
      return SCOPE[this.variant] || SCOPE.inventory
    },
    rawImportLines() {
      return RAW_IMPORT[this.variant] || RAW_IMPORT.inventory
    },
    columnRows() {
      return COLUMNS[this.variant] || COLUMNS.inventory
    },
    dialogTitle() {
      return TITLES[this.variant] || TITLES.inventory
    }
  },
  mounted() {
    this.openFromRoute()
    window.addEventListener('hashchange', this.openFromRoute)
  },
  beforeUnmount() {
    window.removeEventListener('hashchange', this.openFromRoute)
  },
  methods: {
    open() {
      this.dialogVisible = true
    },
    openFromRoute() {
      const hash = (window.location.hash || '').replace(/^#/, '').toLowerCase()
      const q = new URLSearchParams(window.location.search)
      if (hash === 'help' || hash === 'page-help' || q.get('help') === '1') {
        this.open()
      }
    },
    onClosed() {
      const url = new URL(window.location.href)
      let changed = false
      if (url.hash) {
        url.hash = ''
        changed = true
      }
      if (url.searchParams.has('help')) {
        url.searchParams.delete('help')
        changed = true
      }
      if (changed) {
        window.history.replaceState(null, '', url.pathname + url.search + url.hash)
      }
    }
  }
}
</script>

<style scoped>
.pva-edit-help {
  margin-top: 6px;
}

.pva-edit-help--inline {
  margin-top: 0;
}

.pva-edit-help-trigger {
  padding: 4px 10px;
  border: 1px solid rgba(61, 122, 184, 0.28);
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.85);
  font-size: 12px;
  color: #3d7ab8;
  cursor: pointer;
  white-space: nowrap;
}

.pva-edit-help--inline .pva-edit-help-trigger {
  padding: 5px 12px;
}

.pva-edit-help-trigger:hover {
  color: #1a5a96;
}

.pva-edit-help-body {
  max-height: min(78vh, 640px);
  overflow-y: auto;
  padding-right: 4px;
}

.pva-edit-help-section-label {
  margin: 14px 0 8px;
  font-size: 14px;
  font-weight: 600;
  color: #2d4a5e;
}

.pva-edit-help-section-label:first-child {
  margin-top: 0;
}

.pva-edit-help-keybox {
  margin: 0;
  padding: 10px 12px;
  border-left: 3px solid #3d7ab8;
  background: rgba(61, 122, 184, 0.06);
  border-radius: 0 8px 8px 0;
  font-size: 13px;
  line-height: 1.65;
  color: #4a6278;
}

.pva-edit-help-keybox p {
  margin: 0;
}

.pva-edit-help-keybox p + p {
  margin-top: 8px;
}

.pva-edit-help-hint {
  margin: 0 0 8px;
  font-size: 12px;
  line-height: 1.55;
  color: #6b8499;
}

.pva-edit-help-list {
  margin: 0;
  padding-left: 1.35em;
  color: #4a6278;
  font-size: 13px;
  line-height: 1.65;
}

.pva-edit-help-list--formal li {
  list-style-type: decimal;
}

.pva-edit-help-list li + li {
  margin-top: 6px;
}

.pva-edit-help-table-wrap {
  overflow-x: auto;
  border: 1px solid rgba(53, 86, 111, 0.12);
  border-radius: 8px;
}

.pva-edit-help-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  line-height: 1.5;
  color: #4a6278;
}

.pva-edit-help-table th,
.pva-edit-help-table td {
  padding: 8px 10px;
  text-align: left;
  vertical-align: top;
  border-bottom: 1px solid rgba(53, 86, 111, 0.08);
}

.pva-edit-help-table th {
  background: rgba(61, 122, 184, 0.08);
  color: #2d4a5e;
  font-weight: 600;
}

.pva-edit-help-table tr:last-child td {
  border-bottom: none;
}

.pva-edit-help-table tr.row-yellow td {
  background: rgba(255, 236, 179, 0.35);
}

.pva-edit-help-table .col-name {
  font-weight: 600;
  color: #2d4a5e;
  min-width: 6.5em;
  white-space: nowrap;
}

.pva-edit-help-table .col-type {
  white-space: nowrap;
  width: 4em;
}

.pva-edit-help-foot {
  margin: 12px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: #8a9bab;
}
</style>

<style>
.pva-edit-help-dialog.el-dialog {
  border-radius: 12px;
}

.pva-edit-help-dialog .el-dialog__header {
  margin-right: 0;
  padding-bottom: 8px;
}

.pva-edit-help-dialog .el-dialog__body {
  padding-top: 8px;
}

.pva-edit-help-body .tag-p1,
.pva-edit-help-body .tag-p2,
.pva-edit-help-body .tag-p3,
.pva-edit-help-body .tag-p4 {
  display: inline-block;
  min-width: 1.6em;
  margin-right: 6px;
  padding: 0 4px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 700;
  text-align: center;
  vertical-align: top;
}

.pva-edit-help-body .tag-p1 {
  color: #8b4513;
  background: #ffe8cc;
}

.pva-edit-help-body .tag-p2 {
  color: #1a5a96;
  background: #dceefb;
}

.pva-edit-help-body .tag-p3 {
  color: #2d6a3e;
  background: #dcf0e0;
}

.pva-edit-help-body .tag-p4 {
  color: #5f6b7a;
  background: #eef1f4;
}

.pva-edit-help-body .tag-yellow {
  padding: 1px 6px;
  border-radius: 4px;
  background: rgba(255, 236, 179, 0.8);
  font-weight: 600;
}

.pva-edit-help-body .tag-lock {
  padding: 0 4px;
  border-radius: 4px;
  background: #f0e6ff;
  color: #5c3d91;
  font-weight: 600;
}

.pva-edit-help-body .prio-line strong {
  color: #2d4a5e;
}

.pva-edit-help-body .prio-line--note {
  display: block;
  margin-top: 8px;
  padding-top: 8px;
  border-top: 1px dashed rgba(61, 122, 184, 0.25);
  font-size: 12px;
}

.pva-edit-help-body .rule-step {
  margin-bottom: 6px;
}

.pva-edit-help-body .rule-step:last-child {
  margin-bottom: 0;
}
</style>
