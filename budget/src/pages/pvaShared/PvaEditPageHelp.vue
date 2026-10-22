<template>
  <div id="page-help" class="pva-edit-help" :class="{ 'pva-edit-help--inline': inline }">
    <button type="button" class="pva-edit-help-trigger" @click="open">
      使用说明与系统逻辑
    </button>

    <el-dialog
      v-model="dialogVisible"
      class="pva-edit-help-dialog"
      :title="dialogTitle"
      width="640px"
      append-to-body
      align-center
      destroy-on-close
      @closed="onClosed"
    >
      <div class="pva-edit-help-body">
        <p class="pva-edit-help-section-label">一、本页怎么用</p>
        <ol class="pva-edit-help-list">
          <li v-for="(line, i) in usageLines" :key="'u' + i">{{ line }}</li>
        </ol>

        <p class="pva-edit-help-section-label">二、灰色列怎么来的（系统自动算，查询/导出时生成）</p>
        <ol class="pva-edit-help-list">
          <li v-for="(line, i) in logicLines" :key="'l' + i">{{ line }}</li>
        </ol>
        <p class="pva-edit-help-foot">
          以上规则在后端统一计算（与 PVA 查询页、看板分析汇总一致）；黄列手改或 xlsm 提交后会写入数据库，下次不再被自动覆盖（消耗类以「手工标记」为准）。
        </p>
      </div>
    </el-dialog>
  </div>
</template>

<script>
const USAGE = {
  inventory: [
    '仅当月版本可修改、提交。原材料只给该项目 MC，成品和半成品只给该项目 PC，避免两人改同一行。',
    '黄列可编辑：项目、物料归属、处理建议、公用/专用、备注、消耗规则、消耗原因备注（与导出 xlsm 一致）。',
    '「保存」改单行；「提交全部」或 xlsm 提交会写入提交人/时间，并上传有改动的黄列。',
    '「项目清单」Tab 与 Excel 第二 Sheet 为全员项目，只读参考，不随库存提交。'
  ],
  opo: [
    '仅当月版本可修改、提交。原材料只给该项目 MC，成品和半成品只给该项目 PC，避免两人改同一行。',
    '黄列可编辑：项目、是否取消、备注、采购回复（与导出 xlsm 一致）。',
    '可在本页改，或导出 xlsm 本地改完再提交。',
    'Excel 第二 Sheet「项目清单」为全员项目，只读参考，不随 OPO 提交。'
  ]
}

const LOGIC = {
  inventory: [
    '项目：当月原表无项目名 → 按序匹配 BOM+EVB BOM（取近六月需求最大项目）→ 上月库存同料号 → PR 模板 → MTR 料号查询；导出可看「项目来源」列。',
    '物料归属（原材料）：当月 BOM 清册 → BOM内；否则 EVB BOM → EVB；否则查上月；清册已加载仍无 → BOM外。成品/半成品只沿用上月，不自动改。',
    '处理建议：当月已在 BOM 或 EVB → 继续使用；否则查上月；仍无则留空由人填。',
    '消耗规则（原材料）：先在当月 BOM/EVB 用「6 个月总需求 + EVB Total」与库存数量比较（≥ 正常消耗，否则缓慢消耗）；不在当月 BOM/EVB 则用上月规则，再无 → 无法消耗。成品/半成品只沿用上月。',
    'MC、PC、PM、项目号等：按当前「项目」对项目清单；是否策略：库位 9039。'
  ],
  opo: [
    '项目：当月原表无项目 → 上月同公司+料号（AuxKeyB）→ 上月同 PO+料号+行 → PR（申请单+料号，多行时先比数量、再比最新下单日、再比最大数量）→ 仅料号查 PR → MTR 兜底；手改过的不再自动覆盖。',
    '是否取消 / 备注 / 采购回复：当月为空时，从上月同 PO+料号+行带出；黄列提交后写入当月库。',
    '是否策略：采购订单号前两位为 73 → 是，否则否（与库存「是否策略」算法不同）。',
    '品类、物料组描述：查询时按物料主数据（当月版本）与品类维护表在内存计算，不入 OPO 原表。',
    'MC、PC、PM、项目号：按匹配到的「项目」对项目清单。'
  ]
}

const TITLES = {
  inventory: 'SAP 库存明细 · 说明',
  opo: 'OPO 明细 · 说明'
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
    usageLines() {
      return USAGE[this.variant] || USAGE.inventory
    },
    logicLines() {
      return LOGIC[this.variant] || LOGIC.inventory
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
  max-height: min(70vh, 520px);
  overflow-y: auto;
  padding-right: 4px;
}

.pva-edit-help-section-label {
  margin: 12px 0 6px;
  font-size: 14px;
  font-weight: 600;
  color: #35566f;
}

.pva-edit-help-section-label:first-child {
  margin-top: 0;
}

.pva-edit-help-list {
  margin: 0;
  padding-left: 1.25em;
  color: #5f758a;
  font-size: 13px;
  line-height: 1.65;
}

.pva-edit-help-list li + li {
  margin-top: 6px;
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
</style>
