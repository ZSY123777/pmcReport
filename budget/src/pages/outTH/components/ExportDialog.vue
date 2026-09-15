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
    <div class="exp-block">
      <div class="exp-block-title">出苏州日期范围</div>
      <div class="exp-month-row">
        <el-date-picker
          v-model="draft.startMonth"
          type="date"
          placeholder="开始日期"
          value-format="YYYY-MM-DD"
          format="YYYY/MM/DD"
          :clearable="false"
          :disabled-date="disableStartAfterEnd"
          class="exp-month-picker"
          @change="onExportBoundChange" />
        <span class="exp-month-sep">至</span>
        <el-date-picker
          v-model="draft.endMonth"
          type="date"
          placeholder="结束日期"
          value-format="YYYY-MM-DD"
          format="YYYY/MM/DD"
          :clearable="false"
          :disabled-date="disableEndBeforeStart"
          class="exp-month-picker"
          @change="onExportBoundChange" />
      </div>
    </div>

    <div class="exp-block">
      <div class="exp-block-title">按单号筛选</div>
      <el-input
        v-model="draft.formNosText"
        type="textarea"
        :rows="5"
        resize="none"
        placeholder="单号（可选）" />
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
  exporting: { type: Boolean, default: false },
  /** 打开时优先用台账当前出苏州日期范围 */
  initialStart: { type: String, default: '' },
  initialEnd: { type: String, default: '' }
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

/** 默认：当年 1/1 ～ 12/31 */
function currentYearDateRange() {
  const y = new Date().getFullYear()
  return { start: `${y}-01-01`, end: `${y}-12-31` }
}

function normalizeBound(v, asEnd) {
  const t = String(v || '').replace(/\//g, '-').trim()
  if (/^\d{4}-\d{2}-\d{2}/.test(t)) return t.slice(0, 10)
  if (/^\d{4}-\d{2}$/.test(t)) {
    const [yy, mm] = t.split('-').map(Number)
    if (asEnd) {
      const last = new Date(yy, mm, 0).getDate()
      return `${t}-${String(last).padStart(2, '0')}`
    }
    return `${t}-01`
  }
  return ''
}

function ymdFromPickerTime(time) {
  if (!(time instanceof Date) || Number.isNaN(time.getTime())) return ''
  const y = time.getFullYear()
  const m = String(time.getMonth() + 1).padStart(2, '0')
  const d = String(time.getDate()).padStart(2, '0')
  return `${y}-${m}-${d}`
}

function parseYmd(ymd) {
  const t = String(ymd || '').replace(/\//g, '-').trim().slice(0, 10)
  return /^\d{4}-\d{2}-\d{2}$/.test(t) ? t : ''
}

function disableStartAfterEnd(time) {
  const end = parseYmd(draft.endMonth)
  if (!end) return false
  return ymdFromPickerTime(time) > end
}

function disableEndBeforeStart(time) {
  const start = parseYmd(draft.startMonth)
  if (!start) return false
  return ymdFromPickerTime(time) < start
}

function onExportBoundChange() {
  if (draft.startMonth && draft.endMonth && draft.startMonth > draft.endMonth) {
    draft.endMonth = draft.startMonth
  }
}

function onOpen() {
  const fromToolbarStart = normalizeBound(props.initialStart, false)
  const fromToolbarEnd = normalizeBound(props.initialEnd, true)
  if (fromToolbarStart && fromToolbarEnd) {
    draft.startMonth = fromToolbarStart
    draft.endMonth = fromToolbarEnd
  } else {
    const { start, end } = currentYearDateRange()
    draft.startMonth = start
    draft.endMonth = end
  }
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
      ElMessage.error('开始日期不能晚于结束日期')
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
.exp-block + .exp-block {
  margin-top: 18px;
}

.exp-block-title {
  font-size: 13px;
  font-weight: 700;
  color: #2c2820;
  margin-bottom: 8px;
}

.exp-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}

.exp-block-head .exp-block-title {
  margin-bottom: 0;
}

.exp-month-row {
  display: flex;
  align-items: center;
  gap: 10px;
}

.exp-month-picker {
  width: 160px;
}

.exp-month-sep {
  color: #9a9286;
  font-size: 13px;
}

.exp-link-btn {
  border: none;
  background: transparent;
  color: #b8956a;
  font-size: 12px;
  font-weight: 600;
  cursor: pointer;
  padding: 0;
}

.exp-sheet-group {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
  width: 100%;
}

.exp-sheet-item {
  display: flex;
  align-items: center;
  min-height: 36px;
  padding: 0 10px;
  border: 1px solid #e6ddd0;
  border-radius: 8px;
  background: #fffdf8;
  cursor: pointer;
}

.exp-sheet-item.is-checked {
  border-color: rgba(184, 149, 106, 0.45);
  background: rgba(184, 149, 106, 0.08);
}
</style>
