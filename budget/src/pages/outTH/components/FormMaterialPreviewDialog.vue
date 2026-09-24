<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="95vw"
    top="3vh"
    append-to-body
    destroy-on-close
    class="out-th-form-material-preview-dialog"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)"
    @closed="onClosed">
    <p class="fmp-hint">
      拖选单元格松开后自动复制（制表符分隔，可贴 Excel）；本弹窗不含操作列。
      <template v-if="formNoList.length > 1">多单合并展示，单号列已固定便于对照。</template>
    </p>
    <div ref="tableWrapRef" class="fmp-table-wrap" v-loading="loading">
      <el-table
        ref="tableRef"
        :data="rows"
        class="out-th-table demand-plan-like-table table-detail-data table-list ledger-table fmp-table is-dense"
        border
        size="small"
        :height="tableHeight"
        :fit="false"
        scrollbar-always-on
        table-layout="fixed"
        style="width: 100%"
        :show-overflow-tooltip="true"
        :empty-text="emptyText">
        <el-table-column
          v-for="(col, colIndex) in columns"
          :key="col.prop"
          :prop="col.prop"
          :width="resolvedColumnWidth(col, colIndex)"
          :fixed="col.prop === 'formNo' && formNoList.length > 1 ? 'left' : false"
          :resizable="true"
          show-overflow-tooltip>
          <template #header>
            <span class="fmp-th-label">{{ col.label }}</span>
          </template>
          <template #default="{ row, $index }">
            <span
              class="ledger-copy-cell"
              :data-ledger-row="$index"
              :data-ledger-col="colIndex"
              :class="{ 'is-selected': isCopyCellSelected($index, colIndex) }"
              @mousedown.stop.prevent="onCopyMouseDown($event, $index, colIndex)"
              @mouseenter="onCopyMouseEnter($index, colIndex)"
              @click.stop>
              <div v-if="col.prop === 'status'" class="status-cell">
                <span class="status-label" :class="`status-label-${statusModifier(row.status)}`">
                  {{ normalizeStatus(row.status) }}
                </span>
              </div>
              <template v-else-if="col.prop === 'formNo'">{{ row.formNo || '—' }}</template>
              <template v-else-if="col.prop === 'model'">{{ row.model || '—' }}</template>
              <div v-else-if="col.prop === 'urgencyLevel'" class="urgency-cell">
                <span
                  class="urgency-label"
                  :class="`urgency-label-${urgencyModifier(row.urgencyLevel || '一般')}`">
                  {{ normalizeUrgency(row.urgencyLevel) || '一般' }}
                </span>
              </div>
              <span
                v-else-if="col.prop === 'warehouseLocation'"
                :class="{ 'warehouse-alert-9036': isAlert9036(row) }">
                {{ formatWarehouse(row) || '—' }}
              </span>
              <span
                v-else-if="isDateColumn(col.prop)"
                class="out-th-date-cell"
                :class="{ 'is-invalid': isInvalidDate(row[col.prop]) }"
                :title="dateTitle(row[col.prop])">
                {{ displayDate(row[col.prop]) }}
              </span>
              <template v-else>{{ row[col.prop] }}</template>
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>
    <template #footer>
      <span class="fmp-footer-meta">
        <template v-if="formNoList.length > 1">{{ formNoList.length }} 单 · </template>
        共 {{ rows.length }} 行
      </span>
      <el-button type="primary" @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, nextTick, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  formNos: { type: Array, default: () => [] },
  rows: { type: Array, default: () => [] },
  columns: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  normalizeStatus: { type: Function, required: true },
  statusModifier: { type: Function, required: true },
  normalizeUrgency: { type: Function, required: true },
  urgencyModifier: { type: Function, required: true },
  formatWarehouse: { type: Function, required: true },
  isAlert9036: { type: Function, required: true },
  isDateColumn: { type: Function, required: true },
  displayDate: { type: Function, required: true },
  isInvalidDate: { type: Function, required: true },
  dateTitle: { type: Function, required: true },
  columnWidth: { type: Function, required: true },
  formatCellForCopy: { type: Function, required: true }
})

const emit = defineEmits(['update:modelValue'])

const tableRef = ref(null)
const tableWrapRef = ref(null)
const tableHeight = ref(620)

const formNoList = computed(() =>
  Array.from(new Set(
    (props.formNos || []).map(n => String(n || '').trim()).filter(Boolean)
  ))
)

const dialogTitle = computed(() => {
  const list = formNoList.value
  if (list.length === 1) return `物料列表 · ${list[0]}`
  if (list.length > 1) return `物料列表 · 已选 ${list.length} 单`
  return '物料列表'
})

const emptyText = computed(() =>
  formNoList.value.length > 1 ? '所选单据暂无物料明细' : '该单暂无物料明细'
)

/** 前 8 列整体略收窄；下列字段再额外收窄 */
const PREVIEW_NARROW_COL_COUNT = 8
const PREVIEW_NARROW_SCALE = 0.68
const PREVIEW_EXTRA_NARROW_PROPS = new Set([
  'status',
  'urgencyLevel',
  'warehouseLocation',
  'customsInfo',
  'projectNo',
  'poSample',
  'version'
])
const PREVIEW_EXTRA_NARROW_SCALE = 0.72

function resolvedColumnWidth(col, colIndex) {
  const prop = String(col?.prop || '')
  let w = Number(props.columnWidth?.(col)) || Number(col?.width) || 100
  if (colIndex < PREVIEW_NARROW_COL_COUNT) {
    w = Math.round(w * PREVIEW_NARROW_SCALE)
  }
  if (PREVIEW_EXTRA_NARROW_PROPS.has(prop)) {
    w = Math.round(w * PREVIEW_EXTRA_NARROW_SCALE)
  }
  // 状态 / 紧急程度 / 报关 / 版本可再压一点
  if (prop === 'status' || prop === 'urgencyLevel' || prop === 'customsInfo' || prop === 'version') {
    w = Math.min(w, prop === 'version' ? 56 : 64)
  } else if (prop === 'warehouseLocation' || prop === 'poSample') {
    w = Math.min(w, 72)
  } else if (prop === 'projectNo') {
    w = Math.min(w, 88)
  }
  return Math.max(48, w)
}

const copyAnchor = ref(null)
const copyFocus = ref(null)
const copyDragging = ref(false)
const lastDragClient = ref({ x: 0, y: 0 })
let autoScrollRafId = null

function getCopyRange() {
  if (!copyAnchor.value || !copyFocus.value) return null
  const a = copyAnchor.value
  const f = copyFocus.value
  return {
    r0: Math.min(a.rowIndex, f.rowIndex),
    r1: Math.max(a.rowIndex, f.rowIndex),
    c0: Math.min(a.colIndex, f.colIndex),
    c1: Math.max(a.colIndex, f.colIndex)
  }
}

function isCopyCellSelected(rowIndex, colIndex) {
  const range = getCopyRange()
  if (!range) return false
  return rowIndex >= range.r0
    && rowIndex <= range.r1
    && colIndex >= range.c0
    && colIndex <= range.c1
}

function setCopySelection(rowIndex, colIndex, { extend = false } = {}) {
  const maxRow = Math.max(0, props.rows.length - 1)
  const maxCol = Math.max(0, props.columns.length - 1)
  const r = Math.max(0, Math.min(maxRow, rowIndex))
  const c = Math.max(0, Math.min(maxCol, colIndex))
  if (!extend) copyAnchor.value = { rowIndex: r, colIndex: c }
  copyFocus.value = { rowIndex: r, colIndex: c }
}

function clearCopySelection() {
  copyAnchor.value = null
  copyFocus.value = null
  copyDragging.value = false
  stopDragListeners()
}

function getScrollWrap() {
  const root = tableRef.value?.$el
  if (!root) return null
  return root.querySelector('.el-table__body-wrapper .el-scrollbar__wrap')
    || root.querySelector('.el-table__body-wrapper')
}

function getHeaderScrollWrap() {
  const root = tableRef.value?.$el
  if (!root) return null
  return root.querySelector('.el-table__header-wrapper .el-scrollbar__wrap')
    || root.querySelector('.el-table__header-wrapper')
}

function syncHeaderScroll(scrollLeft) {
  const header = getHeaderScrollWrap()
  if (header && header.scrollLeft !== scrollLeft) {
    header.scrollLeft = scrollLeft
  }
}

function updateCopyFromPoint(clientX, clientY) {
  const under = document.elementFromPoint(clientX, clientY)
  const cell = under?.closest?.('[data-ledger-row]')
  if (!cell || !tableWrapRef.value?.contains(cell)) return
  const rowIndex = Number(cell.dataset.ledgerRow)
  const colIndex = Number(cell.dataset.ledgerCol)
  if (Number.isNaN(rowIndex) || Number.isNaN(colIndex)) return
  setCopySelection(rowIndex, colIndex, { extend: true })
}

function isNearScrollEdge(clientX, clientY, rect, edgePx) {
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  return leftIn < edgePx || rightIn < edgePx || topIn < edgePx || bottomIn < edgePx
}

function applyDragScrollAndHitTest(clientX, clientY) {
  const wrap = getScrollWrap()
  if (!wrap || !copyDragging.value) return
  const rect = wrap.getBoundingClientRect()
  const EDGE = 48
  const MAX_STEP = 26
  let dx = 0
  let dy = 0
  const leftIn = clientX - rect.left
  const rightIn = rect.right - clientX
  const topIn = clientY - rect.top
  const bottomIn = rect.bottom - clientY
  if (leftIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - leftIn) / EDGE))
    dx = -Math.max(1, Math.round(t * MAX_STEP))
  } else if (rightIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - rightIn) / EDGE))
    dx = Math.max(1, Math.round(t * MAX_STEP))
  }
  if (topIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - topIn) / EDGE))
    dy = -Math.max(1, Math.round(t * MAX_STEP))
  } else if (bottomIn < EDGE) {
    const t = Math.min(1, Math.max(0, (EDGE - bottomIn) / EDGE))
    dy = Math.max(1, Math.round(t * MAX_STEP))
  }
  if (dx !== 0) {
    wrap.scrollLeft += dx
    syncHeaderScroll(wrap.scrollLeft)
  }
  if (dy !== 0) wrap.scrollTop += dy
  updateCopyFromPoint(clientX, clientY)
}

function ensureAutoScrollLoop() {
  if (autoScrollRafId != null) return
  const wrap = getScrollWrap()
  if (!wrap || !copyDragging.value) return
  const EDGE = 48
  const { x, y } = lastDragClient.value
  const rect = wrap.getBoundingClientRect()
  if (!isNearScrollEdge(x, y, rect, EDGE)) return

  const tick = () => {
    autoScrollRafId = null
    if (!copyDragging.value) return
    const wrap2 = getScrollWrap()
    if (!wrap2) return
    const { x: lx, y: ly } = lastDragClient.value
    applyDragScrollAndHitTest(lx, ly)
    const r = wrap2.getBoundingClientRect()
    if (copyDragging.value && isNearScrollEdge(lx, ly, r, EDGE)) {
      autoScrollRafId = requestAnimationFrame(tick)
    }
  }
  autoScrollRafId = requestAnimationFrame(tick)
}

function onDragMouseMove(event) {
  if (!copyDragging.value) return
  lastDragClient.value = { x: event.clientX, y: event.clientY }
  applyDragScrollAndHitTest(event.clientX, event.clientY)
  ensureAutoScrollLoop()
}

function stopDragListeners() {
  if (typeof window !== 'undefined') {
    window.removeEventListener('mousemove', onDragMouseMove)
  }
  if (autoScrollRafId != null) {
    cancelAnimationFrame(autoScrollRafId)
    autoScrollRafId = null
  }
}

function onCopyMouseDown(event, rowIndex, colIndex) {
  if (event.button !== 0) return
  copyDragging.value = true
  setCopySelection(rowIndex, colIndex, { extend: !!event.shiftKey })
  lastDragClient.value = { x: event.clientX, y: event.clientY }
  if (typeof window !== 'undefined') {
    window.addEventListener('mousemove', onDragMouseMove, { passive: true })
  }
}

function onCopyMouseEnter(rowIndex, colIndex) {
  if (!copyDragging.value) return
  setCopySelection(rowIndex, colIndex, { extend: true })
}

async function copyPlainTextToClipboard(text, okMsg = '已复制') {
  try {
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text)
      ElMessage.success(okMsg)
      return true
    }
    throw new Error('no clipboard api')
  } catch {
    try {
      const ta = document.createElement('textarea')
      ta.value = text
      ta.setAttribute('readonly', '')
      ta.style.position = 'fixed'
      ta.style.left = '-9999px'
      ta.style.top = '0'
      document.body.appendChild(ta)
      ta.select()
      const ok = document.execCommand('copy')
      document.body.removeChild(ta)
      if (!ok) throw new Error('execCommand failed')
      ElMessage.success(okMsg)
      return true
    } catch {
      ElMessage.error('复制失败，请检查浏览器剪贴板权限')
      return false
    }
  }
}

async function copySelectionToClipboard() {
  const range = getCopyRange()
  if (!range) return false
  const { r0, r1, c0, c1 } = range
  const lines = []
  for (let r = r0; r <= r1; r++) {
    const cells = []
    for (let c = c0; c <= c1; c++) {
      const prop = props.columns[c]?.prop
      cells.push(props.formatCellForCopy(props.rows[r], prop))
    }
    lines.push(cells.join('\t'))
  }
  const text = lines.join('\n')
  if (!text.trim()) {
    ElMessage.warning('选区没有可复制的内容')
    return false
  }
  const rowCount = r1 - r0 + 1
  const colCount = c1 - c0 + 1
  const okMsg = rowCount === 1 && colCount === 1
    ? '已复制'
    : `已复制 ${rowCount} 行 × ${colCount} 列`
  const ok = await copyPlainTextToClipboard(text, okMsg)
  if (ok) clearCopySelection()
  return ok
}

function endCopyDrag() {
  if (!copyDragging.value) return
  copyDragging.value = false
  stopDragListeners()
  if (getCopyRange()) {
    void copySelectionToClipboard()
  }
}

function onWindowMouseUp() {
  endCopyDrag()
}

function measureTableHeight() {
  const vh = typeof window !== 'undefined' ? window.innerHeight : 800
  // 密行模式下尽量占满视口，方便一次多看
  tableHeight.value = Math.max(380, Math.min(760, Math.round(vh * 0.76)))
}

function onClosed() {
  clearCopySelection()
}

watch(
  () => props.modelValue,
  async (open) => {
    if (!open) {
      clearCopySelection()
      if (typeof window !== 'undefined') {
        window.removeEventListener('mouseup', onWindowMouseUp)
      }
      return
    }
    measureTableHeight()
    if (typeof window !== 'undefined') {
      window.addEventListener('mouseup', onWindowMouseUp)
    }
    await nextTick()
    tableRef.value?.doLayout?.()
  }
)

watch(
  () => [props.rows, props.columns],
  () => clearCopySelection()
)

onUnmounted(() => {
  clearCopySelection()
  if (typeof window !== 'undefined') {
    window.removeEventListener('mouseup', onWindowMouseUp)
  }
})
</script>

<style scoped>
.fmp-hint {
  margin: 0 0 8px;
  font-size: 12px;
  color: #6b6458;
  line-height: 1.45;
}

.fmp-table-wrap {
  min-height: 200px;
}

.fmp-th-label {
  display: inline-block;
  font-weight: 600;
  font-size: 12px;
}

.fmp-footer-meta {
  float: left;
  line-height: 32px;
  color: #6b6458;
  font-size: 13px;
}

.ledger-copy-cell {
  display: block;
  width: 100%;
  min-height: 1em;
  margin: -1px -3px;
  padding: 1px 3px;
  cursor: cell;
  user-select: none;
  border-radius: 2px;
  line-height: 1.25;
  font-size: 12px;
}

.ledger-copy-cell.is-selected {
  background: rgba(64, 158, 255, 0.22);
  box-shadow: inset 0 0 0 1px rgba(64, 158, 255, 0.55);
}

.ledger-copy-cell .status-cell,
.ledger-copy-cell .urgency-cell {
  pointer-events: none;
}

.status-label {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  min-width: 40px;
  height: 16px;
  padding: 0 6px;
  border-radius: 999px;
  border: none;
  font-size: 10px;
  font-weight: 600;
  line-height: 1;
  white-space: nowrap;
  cursor: default;
  user-select: none;
}

.status-label-pending {
  background: rgba(168, 132, 122, 0.16);
  color: #8a736c;
}

.status-label-processing {
  background: rgba(118, 148, 132, 0.16);
  color: #6d8576;
}

.status-label-customs {
  background: rgba(118, 142, 162, 0.16);
  color: #6b7f92;
}

.status-label-done {
  background: rgba(130, 140, 155, 0.16);
  color: #6b7280;
}

.urgency-label {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  min-width: 32px;
  height: 16px;
  padding: 0 6px;
  border-radius: 999px;
  border: none;
  font-size: 10px;
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  cursor: default;
  user-select: none;
}

.urgency-label-high {
  background: rgba(180, 130, 130, 0.16);
  color: #8f6666;
}

.urgency-label-medium {
  background: rgba(180, 150, 120, 0.16);
  color: #8a7358;
}

.urgency-label-normal {
  background: rgba(118, 148, 132, 0.14);
  color: #6d8576;
}

.out-th-date-cell {
  color: #9a9286;
  font-weight: 400;
  font-size: 12px;
}

.out-th-date-cell.is-invalid {
  color: #ff4d4f;
  text-decoration: underline dotted;
  cursor: help;
}

.warehouse-alert-9036 {
  color: #dc2626;
  font-weight: 700;
}
</style>

<style>
.out-th-form-material-preview-dialog.el-dialog {
  width: 95vw !important;
  max-width: 95vw;
  margin-bottom: 3vh;
}

.out-th-form-material-preview-dialog .el-dialog__body {
  padding: 6px 16px 8px;
}

.out-th-form-material-preview-dialog .fmp-table {
  --el-table-border-color: #c4b8a4;
  border: 1px solid #b8a990;
}

.out-th-form-material-preview-dialog .fmp-table.is-dense .el-table__cell {
  padding: 1px 4px !important;
}

.out-th-form-material-preview-dialog .fmp-table.is-dense .el-table__header .cell,
.out-th-form-material-preview-dialog .fmp-table.is-dense .el-table__body .cell {
  line-height: 1.25 !important;
  font-size: 12px !important;
  padding-left: 2px !important;
  padding-right: 2px !important;
}

.out-th-form-material-preview-dialog .fmp-table .el-table__header th {
  background: #f5f0e6;
  border-color: #c4b8a4 !important;
  border-bottom: 1px solid #b8a990 !important;
  height: 28px !important;
}

.out-th-form-material-preview-dialog .fmp-table .el-table__body td {
  border-color: #c4b8a4 !important;
  height: 24px !important;
}

.out-th-form-material-preview-dialog .fmp-table .el-table__inner-wrapper::before,
.out-th-form-material-preview-dialog .fmp-table .el-table__border-left-patch,
.out-th-form-material-preview-dialog .fmp-table::before,
.out-th-form-material-preview-dialog .fmp-table::after {
  background-color: #b8a990 !important;
}

.out-th-form-material-preview-dialog .fmp-table .el-table__cell {
  border-right: 1px solid #c4b8a4 !important;
}
</style>
