<template>
  <el-dialog
    :model-value="modelValue"
    title="导出"
    width="720px"
    append-to-body
    class="out-th-export-dialog"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
    @open="onOpen">
    <p class="exp-hint">按月份筛选表单与物料相关工作表；可勾选要导出的工作表，生成一个 xlsx。物料表含仓位（SAP 库存地点）；「仓位」工作表为全量清单。</p>

    <div class="exp-block">
      <div class="exp-block-title">月份范围</div>
      <div class="exp-month-row">
        <el-date-picker
          v-model="draft.startMonth"
          type="month"
          placeholder="开始月份"
          value-format="YYYY-MM"
          format="YYYY-MM"
          :clearable="false"
          class="exp-month-picker" />
        <span class="exp-month-sep">至</span>
        <el-date-picker
          v-model="draft.endMonth"
          type="month"
          placeholder="结束月份"
          value-format="YYYY-MM"
          format="YYYY-MM"
          :clearable="false"
          class="exp-month-picker" />
      </div>
      <p class="exp-block-note">作用于：表单、已完结表单、物料列表、已完结物料列表。「暂时无法出口」「报关资料」「仓位」导出全量。</p>
    </div>

    <div class="exp-block">
      <div class="exp-block-title">按单号筛选</div>
      <el-input
        v-model="draft.formNosText"
        type="textarea"
        :rows="5"
        resize="none"
        placeholder="每行一个单号；留空则导出全部&#10;例如：&#10;260721001&#10;260721001_1" />
      <p class="exp-block-note">仅作用于：表单、已完结表单、物料列表、已完结物料列表。支持换行、逗号、分号分隔。</p>
    </div>

    <div class="exp-block">
      <div class="exp-block-head">
        <span class="exp-block-title">工作表</span>
        <button type="button" class="exp-link-btn" @click="toggleAllSheets">
          {{ allSheetsSelected ? '取消全选' : '全选' }}
        </button>
      </div>
      <el-checkbox-group v-model="draft.sheets" class="exp-sheet-group">
        <label
          v-for="opt in sheetOptions"
          :key="opt.key"
          class="exp-sheet-item"
          :class="{ 'is-checked': draft.sheets.includes(opt.key) }">
          <el-checkbox :label="opt.key">{{ opt.label }}</el-checkbox>
          <span class="exp-sheet-desc">{{ opt.desc }}</span>
        </label>
      </el-checkbox-group>
    </div>

    <template #footer>
      <el-button :disabled="exporting || localBusy" @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="exporting || localBusy" :disabled="!canConfirm || exporting || localBusy" @click="confirm">开始导出</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { EXPORT_SHEET_OPTIONS } from '../exportSheetOptions'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  exporting: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'confirm'])

const localBusy = ref(false)
watch(() => props.exporting, (v) => { if (!v) localBusy.value = false })
watch(() => props.modelValue, (v) => { if (!v) localBusy.value = false })

const sheetOptions = EXPORT_SHEET_OPTIONS

const draft = reactive({
  startMonth: '',
  endMonth: '',
  formNosText: '',
  sheets: EXPORT_SHEET_OPTIONS.map(o => o.key)
})

const allSheetsSelected = computed(() => draft.sheets.length === EXPORT_SHEET_OPTIONS.length)

const canConfirm = computed(() => {
  if (!draft.startMonth || !draft.endMonth) return false
  if (draft.sheets.length === 0) return false
  return draft.startMonth <= draft.endMonth
})

/** 默认：今年全部月份（1 月～12 月） */
function currentYearMonthRange() {
  const y = new Date().getFullYear()
  return { start: `${y}-01`, end: `${y}-12` }
}

function onOpen() {
  const { start, end } = currentYearMonthRange()
  draft.startMonth = start
  draft.endMonth = end
  draft.formNosText = ''
  if (!draft.sheets.length) {
    draft.sheets = EXPORT_SHEET_OPTIONS.map(o => o.key)
  }
}

function toggleAllSheets() {
  draft.sheets = allSheetsSelected.value ? [] : EXPORT_SHEET_OPTIONS.map(o => o.key)
}

function confirm() {
  if (props.exporting || localBusy.value) return
  if (!canConfirm.value) {
    if (draft.startMonth > draft.endMonth) {
      ElMessage.error('开始月份不能晚于结束月份')
    } else if (!draft.sheets.length) {
      ElMessage.error('请至少选择一个工作表')
    }
    return
  }
  localBusy.value = true
  emit('confirm', {
    startMonth: draft.startMonth,
    endMonth: draft.endMonth,
    formNosText: draft.formNosText,
    sheets: [...draft.sheets]
  })
}
</script>

<style scoped>
.exp-hint {
  margin: 0 0 14px;
  font-size: 13px;
  color: #6b6458;
  line-height: 1.5;
}
.exp-block {
  padding: 12px;
  background: #fffcf6;
  border: 1px solid #e6ddd0;
  border-radius: 10px;
}
.exp-block + .exp-block {
  margin-top: 12px;
}
.exp-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
}
.exp-block-title {
  font-size: 13px;
  font-weight: 650;
  color: #2c2820;
}
.exp-block-note {
  margin: 8px 0 0;
  font-size: 11px;
  color: #9a9286;
  line-height: 1.4;
}
.exp-month-row {
  display: flex;
  align-items: center;
  gap: 8px;
}
.exp-month-picker {
  flex: 1;
  min-width: 0;
}
.exp-month-sep {
  flex-shrink: 0;
  font-size: 12px;
  color: #9a9286;
}
.exp-link-btn {
  border: none;
  background: none;
  padding: 0;
  font-size: 12px;
  color: #a67c52;
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 2px;
}
.exp-link-btn:hover {
  color: #8f6844;
}
.exp-sheet-group {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 8px;
  width: 100%;
}
.exp-sheet-item {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 8px 10px;
  border: 1px solid #eadfce;
  border-radius: 8px;
  background: #fffdf8;
  cursor: pointer;
  min-width: 0;
}
.exp-sheet-item.is-checked {
  border-color: #d4b896;
  background: #fff8ee;
}
.exp-sheet-item :deep(.el-checkbox) {
  height: auto;
  margin-right: 0;
}
.exp-sheet-item :deep(.el-checkbox__label) {
  font-size: 13px;
  font-weight: 600;
  color: #2c2820;
}
.exp-sheet-desc {
  padding-left: 22px;
  font-size: 11px;
  color: #9a9286;
  line-height: 1.35;
}
</style>
