<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="860px"
    top="4vh"
    class="form-editor-dialog"
    :close-on-click-modal="false"
    append-to-body
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
    @closed="onClosed">
    <div class="fe-body">
      <section class="fe-panel">
        <div class="fe-panel-title">单头信息</div>
        <el-form label-position="top" class="fe-header-form" :disabled="readonly">
          <div class="fe-header-grid">
            <el-form-item label="单号">
              <el-input :model-value="header.formNo || '保存后自动生成'" disabled />
            </el-form-item>
            <el-form-item label="状态">
              <div class="fe-status-row">
                <button
                  type="button"
                  class="status-btn status-pill"
                  :class="[`status-btn-${statusModifier(header.status || '待办')}`, { 'is-clickable': canManage && !readonly && !!header.id }]"
                  :disabled="!canManage || readonly || !header.id"
                  @click="emit('change-status')">
                  {{ normalizeStatus(header.status || '待办') }}
                </button>
                <el-button
                  v-if="canManage && header.id && !readonly"
                  link
                  type="primary"
                  @click="emit('change-status')">
                  更改状态
                </el-button>
              </div>
            </el-form-item>
            <el-form-item label="出苏州日期">
              <el-input
                :model-value="header.actualSuzhouDate || '取自首行物料'"
                disabled
                placeholder="取自首行物料，表单不独立维护" />
              <div class="fe-field-tip">此日期来自物料列表首行，不是表单自己的字段</div>
            </el-form-item>
            <el-form-item label="到泰国厂区日期">
              <el-input
                v-model="header.arriveThailandDate"
                placeholder="YYYY/MM/DD"
                @blur="onHeaderDateBlur('arriveThailandDate')" />
            </el-form-item>
            <el-form-item label="表单备注" class="fe-span-2">
              <el-input v-model="header.remark" placeholder="物料管理员对整张表单的评论" />
            </el-form-item>
          </div>
        </el-form>
      </section>

      <section class="fe-panel">
        <div class="fe-panel-title">
          <span>明细（{{ lines.length }}）</span>
          <span v-if="boxSum != null || qtySum != null" class="fe-panel-meta">
            <template v-if="boxSum != null">箱数 {{ boxSum }}</template>
            <template v-if="boxSum != null && qtySum != null"> · </template>
            <template v-if="qtySum != null">数量 {{ qtySum }}</template>
          </span>
        </div>

        <div v-if="!readonly" class="fe-toolbar">
          <el-button type="primary" size="small" @click="addLine">新增明细行</el-button>
          <el-button size="small" plain :disabled="!lines.length" @click="copySelectedLine">复制当前行</el-button>
          <el-button
            size="small"
            plain
            type="danger"
            :disabled="!lines.length || lines.length <= 1"
            @click="removeSelectedLine">
            剔除当前行
          </el-button>
          <el-button size="small" plain :disabled="undoStack.length <= 1" @click="undo">撤销</el-button>
          <el-button size="small" plain :disabled="!redoStack.length" @click="redo">重做</el-button>
        </div>

        <div v-if="!lines.length" class="fe-empty">暂无明细，点击「新增明细行」添加</div>
        <template v-else>
          <div class="fe-line-table-wrap" @paste="onPaste">
            <table class="fe-line-table">
              <thead>
                <tr>
                  <th style="width:36px">#</th>
                  <th>料号</th>
                  <th style="width:52px">报关</th>
                  <th>项目</th>
                  <th>项目号</th>
                  <th>产品组</th>
                  <th style="width:64px">数量</th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="(row, idx) in lines"
                  :key="`fl-${idx}`"
                  class="fe-line-row"
                  :class="{ 'is-active': idx === selectedLineIdx }"
                  @click="selectLine(idx)">
                  <td>{{ idx + 1 }}</td>
                  <td class="is-strong">{{ displayCell(row.model) }}</td>
                  <td>
                    <span class="fe-customs-tag" :class="row.customsInfo === '有' ? 'is-yes' : 'is-no'">
                      {{ row.customsInfo || '无' }}
                    </span>
                  </td>
                  <td>{{ displayCell(row.project) }}</td>
                  <td>{{ displayCell(row.projectNo) }}</td>
                  <td>{{ displayCell(row.productGroup) }}</td>
                  <td>{{ displayCell(row.quantityPc) }}</td>
                </tr>
              </tbody>
            </table>
          </div>

          <div v-if="selectedLine" class="fe-line-edit">
            <div class="fe-line-edit-title">
              编辑明细 #{{ selectedLineIdx + 1 }}
              <span
                class="fe-customs-tag"
                :class="selectedLine.customsInfo === '有' ? 'is-yes' : 'is-no'">
                报关 {{ selectedLine.customsInfo || '无' }}
              </span>
            </div>
            <div class="fe-line-grid" :class="{ 'is-readonly': readonly }">
              <label v-for="col in lineColumns" :key="col.prop" class="fe-field" :class="{ required: col.required }">
                <span>{{ col.label }}</span>
                <template v-if="readonly">
                  <div class="fe-ro">{{ col.prop === 'urgencyLevel' ? (selectedLine[col.prop] || '一般') : (selectedLine[col.prop] || '—') }}</div>
                </template>
                <template v-else-if="col.prop === 'customsInfo'">
                  <div class="fe-ro">{{ selectedLine[col.prop] || '无' }}</div>
                </template>
                <el-select
                  v-else-if="col.prop === 'urgencyLevel'"
                  v-model="selectedLine[col.prop]"
                  size="small"
                  @change="pushHistory">
                  <el-option v-for="opt in urgencyOptions" :key="opt" :label="opt" :value="opt" />
                </el-select>
                <el-select
                  v-else-if="col.prop === 'poSample'"
                  v-model="selectedLine[col.prop]"
                  size="small"
                  placeholder="PO / 样品"
                  @change="pushHistory">
                  <el-option label="PO" value="PO" />
                  <el-option label="样品" value="样品" />
                </el-select>
                <el-input
                  v-else
                  v-model="selectedLine[col.prop]"
                  size="small"
                  @focus="markHistoryBeforeEdit"
                  @blur="onCellBlur(selectedLine, col.prop)"
                  @change="onCellChange(selectedLine, col.prop)" />
              </label>
            </div>
          </div>
        </template>
      </section>
    </div>

    <template #footer>
      <el-button :disabled="saving || localBusy" @click="emit('update:modelValue', false)">{{ readonly ? '关闭' : '取消' }}</el-button>
      <el-button v-if="readonly && canEdit" type="primary" @click="emit('switch-edit')">编辑</el-button>
      <el-button v-if="!readonly" type="primary" :loading="saving || localBusy" :disabled="saving || localBusy" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import {
  emptyFormLine,
  FORM_LINE_REQUIRED,
  isEmptyFormLine,
  isValidPoSample,
  linePayload,
  normalizePoSample,
  poSampleErrorMessage,
  sumNumericField
} from '../formUtils'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  mode: { type: String, default: 'create' },
  saving: { type: Boolean, default: false },
  canManage: { type: Boolean, default: false },
  canEdit: { type: Boolean, default: false },
  initialForm: { type: Object, default: null },
  lineColumns: { type: Array, required: true },
  urgencyOptions: { type: Array, default: () => ['高', '中', '一般'] },
  normalizeStatus: { type: Function, required: true },
  statusModifier: { type: Function, required: true },
  tryNormalizeDate: { type: Function, required: true },
  syncCustoms: { type: Function, required: true }
})

const emit = defineEmits(['update:modelValue', 'save', 'change-status', 'switch-edit', 'closed', 'guide'])

const header = reactive({
  id: null,
  formNo: '',
  status: '待办',
  actualSuzhouDate: '',
  arriveThailandDate: '',
  remark: ''
})
const lines = ref([])
const selectedLineIdx = ref(0)
const undoStack = ref([])
const redoStack = ref([])
const HISTORY_MAX = 30
let historyArmed = false

const readonly = computed(() => props.mode === 'view')
const dialogTitle = computed(() => {
  if (props.mode === 'view') return '查看单据'
  if (props.mode === 'edit') return '编辑单据'
  return '新建单据'
})
const boxSum = computed(() => sumNumericField(lines.value, 'boxCount'))
const qtySum = computed(() => sumNumericField(lines.value, 'quantityPc'))
const selectedLine = computed(() => {
  const idx = selectedLineIdx.value
  if (idx < 0 || idx >= lines.value.length) return null
  return lines.value[idx]
})

watch(() => lines.value.length, (len) => {
  if (len <= 0) {
    selectedLineIdx.value = 0
    return
  }
  if (selectedLineIdx.value >= len) selectedLineIdx.value = len - 1
})

watch(() => props.modelValue, (open) => {
  if (open) hydrate(props.initialForm)
})

watch(() => props.initialForm, (f) => {
  if (props.modelValue) hydrate(f)
})

function displayCell(v) {
  const t = String(v ?? '').trim()
  return t || '—'
}

function hydrate(form) {
  undoStack.value = []
  redoStack.value = []
  historyArmed = false
  selectedLineIdx.value = 0
  header.id = form?.id ?? null
  header.formNo = form?.formNo || ''
  header.status = form?.status || '待办'
  header.actualSuzhouDate = form?.actualSuzhouDate || ''
  header.arriveThailandDate = form?.arriveThailandDate || ''
  header.remark = form?.remark || ''
  const src = Array.isArray(form?.lines) && form.lines.length
    ? form.lines
    : (props.mode === 'create' ? [emptyFormLine()] : [])
  lines.value = src.map((line) => {
    const row = { ...emptyFormLine(), ...line }
    props.syncCustoms(row)
    return row
  })
  pushHistory(true)
}

function selectLine(idx) {
  if (idx < 0 || idx >= lines.value.length) return
  selectedLineIdx.value = idx
}

function snapshot() {
  return {
    header: { ...header },
    lines: JSON.parse(JSON.stringify(lines.value)),
    selectedLineIdx: selectedLineIdx.value
  }
}

function pushHistory(resetRedo = false) {
  undoStack.value.push(snapshot())
  if (undoStack.value.length > HISTORY_MAX) undoStack.value.shift()
  if (resetRedo) redoStack.value = []
}

function markHistoryBeforeEdit() {
  if (!historyArmed) {
    pushHistory()
    historyArmed = true
  }
}

function restore(snap) {
  Object.assign(header, snap.header)
  lines.value = JSON.parse(JSON.stringify(snap.lines))
  selectedLineIdx.value = snap.selectedLineIdx ?? 0
  historyArmed = false
}

function undo() {
  if (undoStack.value.length <= 1) {
    ElMessage.error('暂无可撤销操作')
    return
  }
  const current = undoStack.value.pop()
  redoStack.value.push(current)
  restore(undoStack.value[undoStack.value.length - 1])
}

function redo() {
  if (!redoStack.value.length) {
    ElMessage.error('暂无可重做操作')
    return
  }
  const next = redoStack.value.pop()
  undoStack.value.push(next)
  restore(next)
}

function addLine() {
  pushHistory()
  const row = emptyFormLine()
  props.syncCustoms(row)
  lines.value.push(row)
  selectedLineIdx.value = lines.value.length - 1
}

function copySelectedLine() {
  const idx = selectedLineIdx.value
  const src = lines.value[idx]
  if (!src) return
  pushHistory()
  const row = { ...emptyFormLine(), ...src, id: undefined, lineNo: undefined }
  props.syncCustoms(row)
  lines.value.splice(idx + 1, 0, row)
  selectedLineIdx.value = idx + 1
}

function removeSelectedLine() {
  removeLine(selectedLineIdx.value)
}

function removeLine(idx) {
  if (lines.value.length <= 1) {
    ElMessage.error('至少保留一条明细；若要清空请删除整张表单')
    return
  }
  pushHistory()
  lines.value.splice(idx, 1)
  if (selectedLineIdx.value >= lines.value.length) {
    selectedLineIdx.value = Math.max(0, lines.value.length - 1)
  }
}

function onPaste(event) {
  const text = event?.clipboardData?.getData('text/plain') || event?.clipboardData?.getData('text')
  if (!text) return
  event.preventDefault()
  const pasteLines = text.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n').filter(l => l.trim())
  if (!pasteLines.length) return
  pushHistory()
  const cols = props.lineColumns.filter(c => c.prop !== 'customsInfo')
  const startIdx = selectedLineIdx.value >= 0 ? selectedLineIdx.value : 0
  pasteLines.forEach((line, i) => {
    const targetIdx = startIdx + i
    if (!lines.value[targetIdx]) lines.value.push(emptyFormLine())
    const row = lines.value[targetIdx]
    const cells = line.split('\t')
    cols.forEach((col, ci) => {
      if (cells[ci] == null) return
      row[col.prop] = col.prop === 'poSample' ? normalizePoSample(cells[ci]) : cells[ci]
    })
    props.syncCustoms(row)
  })
  selectedLineIdx.value = startIdx
  ElMessage.success(`已粘贴 ${pasteLines.length} 行`)
}

function onHeaderDateBlur(prop) {
  const result = props.tryNormalizeDate(header[prop], { allowExcelSerial: false })
  if (result?.ok) header[prop] = result.value
  else if (header[prop]) ElMessage.error(result?.message || '日期格式无效')
}

function onCellBlur(row, prop) {
  historyArmed = false
  if (prop === 'model') props.syncCustoms(row)
}

function onCellChange(row, prop) {
  if (prop === 'model') props.syncCustoms(row)
}

const localBusy = ref(false)

watch(() => props.saving, (v) => {
  if (!v) localBusy.value = false
})
watch(() => props.modelValue, (v) => {
  if (!v) localBusy.value = false
})

function save() {
  if (props.saving || localBusy.value) return
  const filled = lines.value.filter(r => !isEmptyFormLine(r))
  if (!filled.length) {
    ElMessage.error('请至少填写一条明细')
    return
  }
  const dateResult = props.tryNormalizeDate(header.actualSuzhouDate, { allowExcelSerial: false })
  if (!dateResult?.ok || !dateResult.value) {
    ElMessage.error('缺少出苏州日期（应来自首行物料）。请回到列表补全物料日期，或重新新增物料。')
    return
  }
  header.actualSuzhouDate = dateResult.value
  const arrive = props.tryNormalizeDate(header.arriveThailandDate, { allowExcelSerial: false })
  if (header.arriveThailandDate && !arrive?.ok) {
    ElMessage.error(arrive?.message || '到泰国厂区日期格式无效')
    return
  }
  if (arrive?.ok) header.arriveThailandDate = arrive.value

  for (let i = 0; i < filled.length; i++) {
    const row = filled[i]
    props.syncCustoms(row)
    for (const prop of FORM_LINE_REQUIRED) {
      if (!String(row[prop] ?? '').trim()) {
        const label = props.lineColumns.find(c => c.prop === prop)?.label || prop
        ElMessage.error(`第 ${i + 1} 行请填写必填项「${label}」`)
        return
      }
    }
    if (!isValidPoSample(row.poSample)) {
      ElMessage.error(`第 ${i + 1} 行${poSampleErrorMessage(row.poSample)}`)
      return
    }
  }

  localBusy.value = true
  emit('save', {
    id: header.id,
    arriveThailandDate: header.arriveThailandDate || '',
    remark: header.remark || '',
    lines: filled.map(linePayload)
  })
}

function onClosed() {
  emit('closed')
}
</script>

<style scoped>
.fe-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: calc(92vh - 140px);
  overflow: auto;
  padding-right: 4px;
}
.fe-panel {
  border: 1px solid #e6ddd0;
  border-radius: 12px;
  background: #fffdf8;
  padding: 12px 14px 14px;
}
.fe-panel-title {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  font-size: 14px;
  font-weight: 650;
  color: #2c2820;
}
.fe-panel-meta {
  font-size: 12px;
  font-weight: 400;
  color: #9a9286;
}
.fe-field-tip {
  margin-top: 4px;
  font-size: 12px;
  color: #a67c52;
  line-height: 1.3;
}
.fe-empty {
  padding: 20px;
  text-align: center;
  font-size: 13px;
  color: #9a9286;
  background: #fffcf6;
  border: 1px dashed #e6ddd0;
  border-radius: 8px;
}
.fe-header-form :deep(.el-form-item) {
  margin-bottom: 0;
}
.fe-header-form :deep(.el-form-item__label) {
  color: #6b6458;
  font-size: 12px;
  padding-bottom: 4px;
  line-height: 1.2;
}
.fe-header-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px 12px;
}
.fe-span-2 { grid-column: span 2; }
.fe-status-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 32px;
}
.fe-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}
.fe-line-table-wrap {
  overflow: auto;
  border: 1px solid #e6ddd0;
  border-radius: 8px;
  background: #fffcf6;
  margin-bottom: 12px;
}
.fe-line-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}
.fe-line-table th,
.fe-line-table td {
  padding: 8px 10px;
  text-align: left;
  border-bottom: 1px solid #efe6d8;
  white-space: nowrap;
}
.fe-line-table th {
  background: #faf4ea;
  color: #6b6458;
  font-weight: 600;
  position: sticky;
  top: 0;
}
.fe-line-table tbody tr:last-child td {
  border-bottom: none;
}
.fe-line-row {
  cursor: pointer;
}
.fe-line-row:hover td {
  background: #faf4ea;
}
.fe-line-row.is-active td {
  background: #fff3e0;
}
.fe-line-row.is-active td:first-child {
  box-shadow: inset 3px 0 0 #a67c52;
}
.is-strong {
  font-weight: 650;
  color: #2c2820;
}
.fe-customs-tag {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 24px;
  padding: 1px 6px;
  border-radius: 5px;
  font-size: 11px;
  font-weight: 650;
  border: 1px solid #e6ddd0;
  background: #f3efe8;
  color: #8a8074;
}
.fe-customs-tag.is-yes {
  color: #2f6b4f;
  background: #e8f5ee;
  border-color: #b7dcc8;
}
.fe-line-edit {
  border: 1px solid #e6ddd0;
  border-radius: 10px;
  background: #fffcf6;
  padding: 10px 12px 12px;
}
.fe-line-edit-title {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 10px;
  padding-bottom: 8px;
  border-bottom: 1px solid #efe6d8;
  font-size: 13px;
  font-weight: 650;
  color: #a67c52;
}
.fe-line-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px 10px;
}
.fe-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.fe-field > span {
  font-size: 11px;
  color: #9a9286;
  line-height: 1.2;
}
.fe-field.required > span::after {
  content: ' *';
  color: #c45c4a;
}
.fe-ro {
  min-height: 28px;
  display: flex;
  align-items: center;
  font-size: 13px;
  color: #2c2820;
  word-break: break-word;
}
.fe-line-grid.is-readonly .fe-field {
  padding: 4px 0;
}

@media (max-width: 960px) {
  .fe-header-grid,
  .fe-line-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .fe-span-2 { grid-column: span 2; }
}
</style>

<style>
.form-editor-dialog.el-dialog {
  border-radius: 12px;
  background: #f5f0e6;
}
.form-editor-dialog .el-dialog__header {
  border-bottom: 1px solid #e6ddd0;
  margin-right: 0;
  padding: 14px 18px;
  background: #fffdf8;
}
.form-editor-dialog .el-dialog__title {
  color: #2c2820;
  font-weight: 650;
}
.form-editor-dialog .el-dialog__body {
  padding: 14px 16px;
  background: #f5f0e6;
}
.form-editor-dialog .el-dialog__footer {
  border-top: 1px solid #e6ddd0;
  background: #fffdf8;
  padding: 12px 16px;
}
</style>
