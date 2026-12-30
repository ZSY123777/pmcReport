<template>
  <el-dialog
    :model-value="modelValue"
    title="项目分布规则"
    width="92vw"
    top="4vh"
    align-center
    class="pva-upload-dialog pva-upload-dialog--wide"
    @update:model-value="$emit('update:modelValue', $event)"
    @opened="$emit('opened')"
  >
    <p class="dlg-lead">
      表 <code>PVA_QuarterlyFeePgRule</code>：每行一个 TOP 槽位。Excel 导入会整表替换当前预算年。
    </p>
    <div class="fee-head">
      <span class="label">预算年</span>
      <el-input-number :model-value="feeRuleYear" :min="2020" :max="2099" size="small" controls-position="right" @update:model-value="onYearChange" />
    </div>
    <div class="fee-rule-toolbar">
      <el-button size="small" type="primary" :loading="feeRuleSaving" @click="$emit('save')">保存本预算年</el-button>
      <el-button size="small" :loading="feeRuleExporting" @click="$emit('export')">导出 Excel</el-button>
      <FeishuUploadGate label="导入 Excel（全表替换）" type="default" size="small">
        <el-upload
          :auto-upload="false"
          :show-file-list="false"
          accept=".xlsx,.xls"
          :disabled="feeRuleImporting"
          @change="(f) => $emit('import-file', f)"
        >
          <el-button size="small" :loading="feeRuleImporting">导入 Excel（全表替换）</el-button>
        </el-upload>
      </FeishuUploadGate>
      <el-button size="small" text @click="$emit('refresh')">刷新</el-button>
      <el-button size="small" text @click="$emit('add-row')">加一行</el-button>
    </div>
    <el-table
      :data="feeProjRules"
      size="small"
      border
      max-height="58vh"
      style="width: 100%"
      :empty-text="feeProjRulesLoaded ? `预算年 ${feeRuleYear} 暂无规则，可导入 Excel 或点「加一行」` : '加载中…'"
    >
      <el-table-column prop="bucketLabel" label="产品组" min-width="118">
        <template #default="{ row }">
          <el-input v-model="row.bucketLabel" size="small" placeholder="1.6T&0.8T" />
        </template>
      </el-table-column>
      <el-table-column prop="topSort" label="TOP" width="88" align="center">
        <template #default="{ row }">
          <el-input-number v-model="row.topSort" size="small" :min="1" :max="5" controls-position="right" style="width: 72px" />
        </template>
      </el-table-column>
      <el-table-column prop="projectSummary" label="项目汇总" min-width="140">
        <template #default="{ row }">
          <el-input v-model="row.projectSummary" size="small" />
        </template>
      </el-table-column>
      <el-table-column prop="projectMerge" label="项目合并（||）" min-width="280">
        <template #default="{ row }">
          <el-input v-model="row.projectMerge" size="small" type="textarea" :autosize="{ minRows: 1, maxRows: 3 }" />
        </template>
      </el-table-column>
      <el-table-column prop="remark" label="备注" min-width="90">
        <template #default="{ row }">
          <el-input v-model="row.remark" size="small" />
        </template>
      </el-table-column>
      <el-table-column label="" width="56" align="center">
        <template #default="{ $index }">
          <el-button text type="danger" size="small" @click="$emit('remove-row', $index)">删</el-button>
        </template>
      </el-table-column>
    </el-table>
  </el-dialog>
</template>

<script>
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'PvaFeeRulesDialog',
  components: { FeishuUploadGate },
  props: {
    modelValue: { type: Boolean, default: false },
    feeRuleYear: { type: Number, default: 2026 },
    feeProjRules: { type: Array, default: () => [] },
    feeProjRulesLoaded: { type: Boolean, default: false },
    feeRuleSaving: { type: Boolean, default: false },
    feeRuleExporting: { type: Boolean, default: false },
    feeRuleImporting: { type: Boolean, default: false }
  },
  emits: [
    'update:modelValue',
    'update:feeRuleYear',
    'opened',
    'save',
    'export',
    'import-file',
    'refresh',
    'add-row',
    'remove-row',
    'year-change'
  ],
  methods: {
    onYearChange(y) {
      this.$emit('update:feeRuleYear', y)
      this.$emit('year-change')
    }
  }
}
</script>

<style scoped>
.dlg-lead {
  margin: 0 0 12px;
  font-size: 13px;
  color: #606266;
  line-height: 1.5;
}
.dlg-lead code {
  font-size: 12px;
}
.fee-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.label {
  font-size: 13px;
  color: #606266;
}
.fee-rule-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}
</style>
