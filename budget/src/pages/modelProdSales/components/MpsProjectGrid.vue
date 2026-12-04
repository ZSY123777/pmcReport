<template>
  <div class="mps-project-grid">
    <div
      ref="wrapRef"
      class="mps-project-grid-wrap"
      tabindex="-1"
      @paste="onPaste"
      @copy="onGridCopy"
      @cut="onGridCut"
      @keydown="onWrapKeydown"
    >
      <table class="mps-project-grid-table" cellspacing="0" cellpadding="0">
        <thead>
          <tr>
            <th class="is-index">序号</th>
            <th v-if="allowRowOps" class="is-action">操作</th>
            <th
              v-for="header in headers"
              :key="header"
              :class="{ 'is-narrow': isNarrowHeader(header), 'is-fit': isAutoHeader(header) }"
              :style="colStyle(header)"
            >
              <span class="mps-project-grid-label" :class="{ 'has-tip': headerTip(header) }">
                <span>{{ header }}</span>
                <span v-if="headerTip(header)" class="mps-project-grid-tip">{{ headerTip(header) }}</span>
              </span>
              <span
                class="mps-project-grid-resizer"
                title="拖动调整列宽"
                @mousedown.stop.prevent="startResize(header, $event)"
              />
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, rowIndex) in rows" :key="'mps-grid-' + rowIndex">
            <td class="is-index">{{ rowIndex + 1 }}</td>
            <td v-if="allowRowOps" class="is-action">
              <div class="mps-project-grid-ops">
                <button type="button" class="mps-project-grid-add" :disabled="disabled" @click="insertRow(rowIndex)">
                  新增
                </button>
                <button type="button" class="mps-project-grid-del" :disabled="disabled" @click="removeRow(rowIndex)">
                  删除
                </button>
              </div>
            </td>
            <td
              v-for="(header, colIndex) in headers"
              :key="header + '-' + rowIndex"
              :style="colStyle(header)"
              :class="{
                selected: selected.row === rowIndex && selected.col === colIndex,
                'in-range': inRange(rowIndex, colIndex),
                editing: editing.row === rowIndex && editing.col === colIndex,
                'is-locked': isLocked(header)
              }"
              :title="String(row[header] || '')"
              @mousedown.left="onMouseDown($event, rowIndex, colIndex)"
              @mouseenter="onMouseEnter(rowIndex, colIndex)"
              @mouseup.left="onMouseUp(rowIndex, colIndex)"
              @dblclick="onDblClick($event, rowIndex, colIndex)"
            >
              <input
                v-if="editing.row === rowIndex && editing.col === colIndex"
                ref="inputRef"
                class="mps-project-grid-input"
                type="text"
                :value="row[header]"
                :disabled="disabled"
                @input="onInput(row, header, $event)"
                @keydown="onInputKeydown($event, rowIndex, colIndex)"
                @blur="stopEdit"
                @paste="onPaste"
              >
              <div v-else class="mps-project-grid-text">{{ row[header] || '' }}</div>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script setup>
import { nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  headers: { type: Array, default: () => [] },
  rows: { type: Array, default: () => [] },
  lockedHeaders: { type: Array, default: () => [] },
  headerTips: { type: Object, default: () => ({}) },
  disabled: { type: Boolean, default: false },
  allowRowOps: { type: Boolean, default: true }
})
const emit = defineEmits(['update:rows'])

const wrapRef = ref(null)
const inputRef = ref(null)
const selected = reactive({ row: 0, col: 0 })
const anchor = reactive({ row: 0, col: 0 })
const editing = reactive({ row: -1, col: -1 })
const dragging = ref(false)
const widths = ref({})
const autoWidths = ref({})
const NARROW_WIDTH = {
  '部门': 72,
  '速率': 76,
  '量产PC': 92,
  '项目号': 84,
  'RD/智禾 PC': 112,
  'SM/MM': 72,
  '平台': 72
}
const undoStack = ref([])
const HISTORY_MAX = 40
let editStart = null
let historySaved = false
let pasteSnap = null

function isLocked(header) {
  return props.lockedHeaders.includes(header)
}

function headerTip(header) {
  return props.headerTips?.[header] || ''
}

function blankRow() {
  const row = {}
  props.headers.forEach(header => { row[header] = '' })
  return row
}

function setRows(next) {
  emit('update:rows', next)
}

function isNarrowHeader(header) {
  return Object.prototype.hasOwnProperty.call(NARROW_WIDTH, header)
}

function isAutoHeader(header) {
  return !isNarrowHeader(header)
}

function textPx(text, font) {
  if (!textPx.ctx) textPx.ctx = document.createElement('canvas').getContext('2d')
  textPx.ctx.font = font
  return textPx.ctx.measureText(String(text ?? '')).width
}

function refreshAutoWidths() {
  const family = wrapRef.value ? getComputedStyle(wrapRef.value).fontFamily : 'sans-serif'
  const next = {}
  for (const header of props.headers) {
    if (isNarrowHeader(header)) continue
    let max = textPx(header, `500 12px ${family}`) + 22
    for (const row of props.rows) {
      max = Math.max(max, textPx(row?.[header], `400 13px ${family}`) + 18)
    }
    next[header] = Math.min(640, Math.max(72, Math.ceil(max)))
  }
  autoWidths.value = next
}

function colStyle(header) {
  let width
  if (isAutoHeader(header)) width = autoWidths.value[header] || 120
  else if (isNarrowHeader(header)) width = widths.value[header] || NARROW_WIDTH[header]
  else width = widths.value[header] || (String(header).length > 8 ? 160 : 120)
  return { width: width + 'px', minWidth: width + 'px', maxWidth: width + 'px' }
}

function rect() {
  const r0 = Math.min(anchor.row, selected.row)
  const r1 = Math.max(anchor.row, selected.row)
  const c0 = Math.min(anchor.col, selected.col)
  const c1 = Math.max(anchor.col, selected.col)
  return { r0, r1, c0, c1 }
}

function inRange(row, col) {
  const box = rect()
  return row >= box.r0 && row <= box.r1 && col >= box.c0 && col <= box.c1
}

function select(row, col, extend) {
  const maxRow = Math.max(0, props.rows.length - 1)
  const maxCol = Math.max(0, props.headers.length - 1)
  const r = Math.max(0, Math.min(maxRow, row))
  const c = Math.max(0, Math.min(maxCol, col))
  if (!extend) {
    anchor.row = r
    anchor.col = c
  }
  selected.row = r
  selected.col = c
}

function snapshot() {
  return props.rows.map(row => ({ ...row }))
}

function pushHistory() {
  undoStack.value.push(snapshot())
  if (undoStack.value.length > HISTORY_MAX) undoStack.value.shift()
}

function restore(snap) {
  const next = snap.map(row => ({ ...blankRow(), ...row }))
  setRows(next.length ? next : [blankRow()])
  editing.row = -1
  editing.col = -1
  historySaved = false
  editStart = null
  nextTick(() => {
    select(
      Math.min(selected.row, Math.max(0, next.length - 1)),
      Math.min(selected.col, Math.max(0, props.headers.length - 1)),
      false
    )
  })
}

function undo() {
  stopEdit()
  if (!undoStack.value.length) {
    ElMessage.error('暂无可撤销操作')
    return
  }
  restore(undoStack.value.pop())
}

function stopEdit() {
  const row = props.rows[editing.row]
  const header = props.headers[editing.col]
  const changed = !!(row && header != null && editStart != null && String(row[header] ?? '') !== editStart)
  if (!changed && historySaved && undoStack.value.length) undoStack.value.pop()
  editing.row = -1
  editing.col = -1
  historySaved = false
  editStart = null
}

function focusInput(selectAll) {
  nextTick(() => {
    let input = inputRef.value
    if (Array.isArray(input)) input = input[0]
    if (!input || typeof input.focus !== 'function') return
    input.focus()
    if (selectAll && typeof input.select === 'function') input.select()
  })
}

function startEdit(row, col, selectAll) {
  if (props.disabled || !props.headers.length || isLocked(props.headers[col])) return
  const entering = editing.row !== row || editing.col !== col
  if (entering && !historySaved) {
    pushHistory()
    historySaved = true
  }
  editing.row = row
  editing.col = col
  const header = props.headers[col]
  editStart = String(props.rows[row]?.[header] ?? '')
  select(row, col, false)
  focusInput(selectAll)
}

function onInput(row, header, event) {
  row[header] = event.target.value
  if (isAutoHeader(header)) refreshAutoWidths()
}

function onMouseDown(event, row, col) {
  if (event.button !== 0 || props.disabled) return
  if (event.target?.closest?.('input')) return
  if (event.shiftKey) {
    event.preventDefault()
    stopEdit()
    select(row, col, true)
    return
  }
  dragging.value = true
  stopEdit()
  select(row, col, false)
  wrapRef.value?.focus({ preventScroll: true })
}

function onMouseEnter(row, col) {
  if (!dragging.value) return
  select(row, col, true)
}

function onMouseUp(row, col) {
  if (!dragging.value) return
  dragging.value = false
  const box = rect()
  if (box.r0 === box.r1 && box.c0 === box.c1) startEdit(row, col, false)
}

function onDblClick(event, row, col) {
  event.preventDefault()
  dragging.value = false
  if (isLocked(props.headers[col])) return
  startEdit(row, col, true)
}

function endDrag() {
  dragging.value = false
}

function move(row, col, extend) {
  if (!props.rows.length || !props.headers.length) return
  stopEdit()
  select(row, col, extend)
  nextTick(() => wrapRef.value?.focus?.())
}

function moveFromInput(row, col, extend) {
  stopEdit()
  select(row, col, extend)
}

function onInputKeydown(event, row, col) {
  if (handleShortcut(event)) return
  if (event.key === 'Enter') {
    event.preventDefault()
    moveFromInput(row + 1, col, false)
  } else if (event.key === 'Tab') {
    event.preventDefault()
    moveFromInput(row, col + (event.shiftKey ? -1 : 1), false)
  } else if (event.key === 'Escape') {
    const header = props.headers[col]
    if (props.rows[row] && header != null && editStart != null) props.rows[row][header] = editStart
    stopEdit()
  } else if (event.key === 'ArrowUp') {
    event.preventDefault()
    moveFromInput(row - 1, col, event.shiftKey)
  } else if (event.key === 'ArrowDown') {
    event.preventDefault()
    moveFromInput(row + 1, col, event.shiftKey)
  }
}

function onWrapKeydown(event) {
  if (handleShortcut(event)) return
  if (event.target?.closest?.('input')) return
  const row = selected.row
  const col = selected.col
  if (event.key === 'ArrowUp') { event.preventDefault(); move(row - 1, col, event.shiftKey) }
  else if (event.key === 'ArrowDown') { event.preventDefault(); move(row + 1, col, event.shiftKey) }
  else if (event.key === 'ArrowLeft') { event.preventDefault(); move(row, col - 1, event.shiftKey) }
  else if (event.key === 'ArrowRight') { event.preventDefault(); move(row, col + 1, event.shiftKey) }
  else if (event.key === 'Enter' || event.key === 'F2') {
    event.preventDefault()
    if (!isLocked(props.headers[col])) startEdit(row, col, true)
  } else if (event.key === 'Delete' || event.key === 'Backspace') {
    event.preventDefault()
    clearSelection()
  } else if (event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey) {
    event.preventDefault()
    if (isLocked(props.headers[col])) return
    startEdit(row, col, false)
    nextTick(() => {
      const header = props.headers[col]
      if (props.rows[row] && header != null) props.rows[row][header] = event.key
      focusInput(false)
    })
  }
}

function partialInputSelection() {
  const el = document.activeElement
  if (!el || el.tagName !== 'INPUT' || !el.classList?.contains('mps-project-grid-input')) return false
  const start = el.selectionStart
  const end = el.selectionEnd
  if (start == null || end == null) return false
  const len = String(el.value ?? '').length
  return end > start && !(start === 0 && end === len)
}

function handleShortcut(event) {
  const ctrl = event.ctrlKey || event.metaKey
  if (!ctrl) return false
  const key = String(event.key || '').toLowerCase()
  if (key === 'z' && !event.shiftKey) {
    event.preventDefault()
    undo()
    return true
  }
  if (key === 'v') {
    pasteSnap = rect()
    return false
  }
  return false
}

function selectionText() {
  const box = rect()
  const lines = []
  for (let r = box.r0; r <= box.r1; r++) {
    const cells = []
    for (let c = box.c0; c <= box.c1; c++) {
      const header = props.headers[c]
      cells.push(String(props.rows[r]?.[header] ?? ''))
    }
    lines.push(cells.join('\t'))
  }
  return lines.join('\n')
}

function escapeHtml(value) {
  return String(value)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
}

function selectionHtml(text) {
  const rows = String(text || '').split('\n').map(line => {
    const cells = line.split('\t').map(cell => `<td>${escapeHtml(cell)}</td>`).join('')
    return `<tr>${cells}</tr>`
  })
  return `<table>${rows.join('')}</table>`
}

function onGridCopy(event) {
  writeSelectionToClipboard(event, false)
}

function onGridCut(event) {
  writeSelectionToClipboard(event, true)
}

function writeSelectionToClipboard(event, cut) {
  if (partialInputSelection()) return
  const text = selectionText()
  if (!event.clipboardData) return
  event.preventDefault()
  event.clipboardData.setData('text/plain', text)
  event.clipboardData.setData('text/html', selectionHtml(text))
  if (cut) {
    stopEdit()
    clearSelection()
  }
  const box = rect()
  const rows = box.r1 - box.r0 + 1
  const cols = box.c1 - box.c0 + 1
  ElMessage.success(cut
    ? (rows * cols > 1 ? `已剪切 ${rows} 行 × ${cols} 列` : '已剪切')
    : (rows * cols > 1 ? `已复制 ${rows} 行 × ${cols} 列` : '已复制'))
}

function parsePaste(text) {
  const normalized = String(text || '').replace(/\r\n/g, '\n').replace(/\r/g, '\n')
  const rows = []
  let currentRow = []
  let currentCell = ''
  let inQuotes = false
  for (let i = 0; i < normalized.length;) {
    const ch = normalized[i]
    if (inQuotes) {
      if (ch === '"') {
        if (normalized[i + 1] === '"') {
          currentCell += '"'
          i += 2
          continue
        }
        inQuotes = false
        i += 1
        continue
      }
      currentCell += ch
      i += 1
      continue
    }
    if (ch === '"') { inQuotes = true; i += 1; continue }
    if (ch === '\t') { currentRow.push(currentCell); currentCell = ''; i += 1; continue }
    if (ch === '\n') {
      currentRow.push(currentCell)
      rows.push(currentRow)
      currentRow = []
      currentCell = ''
      i += 1
      continue
    }
    currentCell += ch
    i += 1
  }
  currentRow.push(currentCell)
  rows.push(currentRow)
  if (rows.length > 1 && rows[rows.length - 1].every(cell => String(cell).trim() === '')) rows.pop()
  return rows.filter(row => row.length)
}

function cleanPastedRows(lines) {
  const filled = []
  let removedEmpty = 0
  for (const row of lines) {
    if (!row.some(cell => String(cell ?? '').trim() !== '')) {
      removedEmpty += 1
      continue
    }
    filled.push(row)
  }
  // 有内容的行原样保留：内容完全相同也各成一行，不做去重
  return { rows: filled, removedEmpty }
}

function pasteNote(cleaned) {
  if (!cleaned.removedEmpty) return ''
  return `，去掉空行 ${cleaned.removedEmpty}`
}

function scalarOf(lines) {
  if (!lines.length || lines[0].length !== 1) return null
  if (lines.length === 1) return lines[0][0]
  const restEmpty = lines.slice(1).every(row => row.length === 1 && String(row[0] ?? '').trim() === '')
  return restEmpty ? lines[0][0] : null
}

function writeMatrix(matrix, startRow, startCol) {
  const next = props.rows.map(row => ({ ...row }))
  while (next.length < startRow + matrix.length) next.push(blankRow())
  matrix.forEach((cells, r) => {
    cells.forEach((value, c) => {
      const header = props.headers[startCol + c]
      if (!header || isLocked(header)) return
      next[startRow + r][header] = String(value).replace(/\n/g, ' ').trim()
    })
  })
  setRows(next)
}

async function applyPaste(text, box) {
  const lines = parsePaste(text)
  if (!lines.length || !props.headers.length) return
  const startRow = Math.max(0, box.r0)
  const startCol = Math.max(0, box.c0)
  const selRows = Math.max(1, box.r1 - box.r0 + 1)
  const selCols = Math.max(1, box.c1 - box.c0 + 1)
  const scalar = scalarOf(lines)
  if (scalar !== null && (selRows > 1 || selCols > 1)) {
    pushHistory()
    writeMatrix(Array.from({ length: selRows }, () => Array.from({ length: selCols }, () => scalar)), startRow, startCol)
    await nextTick()
    anchor.row = startRow
    anchor.col = startCol
    selected.row = startRow + selRows - 1
    selected.col = Math.min(props.headers.length - 1, startCol + selCols - 1)
    ElMessage.success(`已粘贴到选区 ${selRows}×${selCols}`)
    return
  }
  const cleaned = cleanPastedRows(lines)
  if (!cleaned.rows.length) {
    ElMessage.info('剪贴板里没有可粘贴的内容')
    return
  }
  pushHistory()
  const matrix = cleaned.rows
  const maxCols = Math.max(...matrix.map(line => line.length))
  writeMatrix(matrix, startRow, startCol)
  await nextTick()
  anchor.row = startRow
  anchor.col = startCol
  selected.row = Math.min(props.rows.length - 1, startRow + matrix.length - 1)
  selected.col = Math.min(props.headers.length - 1, startCol + maxCols - 1)
  const sizeText = matrix.length === 1 && maxCols === 1 ? '已粘贴' : `已粘贴 ${matrix.length} 行 × ${maxCols} 列`
  ElMessage.success(`${sizeText}${pasteNote(cleaned)}`)
}

async function onPaste(event) {
  let text = event?.clipboardData?.getData('text/plain') || event?.clipboardData?.getData('text') || ''
  if (!text) {
    try { text = await navigator.clipboard.readText() } catch { text = '' }
  }
  if (!text) return
  event.preventDefault()
  event.stopPropagation()
  const box = pasteSnap || rect()
  pasteSnap = null
  stopEdit()
  await applyPaste(text, box)
  nextTick(() => wrapRef.value?.focus?.())
}

function clearSelection() {
  if (props.disabled) return
  pushHistory()
  const box = rect()
  for (let r = box.r0; r <= box.r1; r++) {
    const row = props.rows[r]
    if (!row) continue
    for (let c = box.c0; c <= box.c1; c++) {
      const header = props.headers[c]
      if (header && !isLocked(header)) row[header] = ''
    }
  }
}

function insertRow(index) {
  if (props.disabled) return
  pushHistory()
  const next = props.rows.slice()
  next.splice(index + 1, 0, blankRow())
  setRows(next)
  nextTick(() => {
    select(Math.min(index + 1, next.length - 1), selected.col, false)
  })
}

function removeRow(index) {
  if (props.disabled) return
  pushHistory()
  const next = props.rows.filter((_, i) => i !== index)
  setRows(next.length ? next : [blankRow()])
  select(Math.min(index, Math.max(0, next.length - 1)), selected.col, false)
}

function startResize(header, event) {
  const startX = event.clientX
  const start = widths.value[header]
    || autoWidths.value[header]
    || NARROW_WIDTH[header]
    || (String(header).length > 8 ? 160 : 120)
  function moveResize(ev) {
    const width = Math.max(72, start + ev.clientX - startX)
    if (isAutoHeader(header)) {
      autoWidths.value = { ...autoWidths.value, [header]: width }
      return
    }
    widths.value = { ...widths.value, [header]: width }
  }
  function up() {
    window.removeEventListener('mousemove', moveResize)
    window.removeEventListener('mouseup', up)
  }
  window.addEventListener('mousemove', moveResize)
  window.addEventListener('mouseup', up)
}

watch(() => props.rows, () => {
  refreshAutoWidths()
  if (selected.row >= props.rows.length) select(Math.max(0, props.rows.length - 1), selected.col, false)
}, { deep: true })

watch(() => props.headers, () => refreshAutoWidths())

onMounted(() => {
  window.addEventListener('mouseup', endDrag)
  nextTick(() => {
    refreshAutoWidths()
    wrapRef.value?.focus?.()
  })
})
onBeforeUnmount(() => {
  window.removeEventListener('mouseup', endDrag)
})
</script>

<style scoped>
.mps-project-grid {
  display: flex;
  flex-direction: column;
  min-height: 0;
  height: 100%;
}
.mps-project-grid-wrap {
  flex: 1;
  min-height: 0;
  height: 100%;
  overflow: auto;
  border: 1px solid #d0d7e5;
  outline: none;
}
.mps-project-grid-table {
  width: max-content;
  min-width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 13px;
}
.mps-project-grid-table th,
.mps-project-grid-table td {
  box-sizing: border-box;
  border-right: 1px solid #d0d7e5;
  border-bottom: 1px solid #e8e8e8;
  height: 32px;
  padding: 0;
  overflow: hidden;
  background: #fff;
  cursor: cell;
}
.mps-project-grid-table th {
  position: sticky;
  top: 0;
  z-index: 2;
  height: auto;
  min-height: 32px;
  padding: 4px 8px;
  background: #f5f7fa;
  color: #8c8c8c;
  font-size: 12px;
  font-weight: 500;
  text-align: left;
  overflow: visible;
  white-space: normal;
}
.mps-project-grid-table th.is-narrow,
.mps-project-grid-table th.is-fit {
  white-space: nowrap;
}
.mps-project-grid-table th.is-index,
.mps-project-grid-table td.is-index {
  width: 52px;
  min-width: 52px;
  text-align: center;
  background: #f5f7fa;
  color: #8c8c8c;
}
.mps-project-grid-table th.is-action,
.mps-project-grid-table td.is-action {
  width: 96px;
  min-width: 96px;
  text-align: center;
}
.mps-project-grid-ops {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}
.mps-project-grid-add {
  border: 0;
  background: transparent;
  color: #2f6fb3;
  cursor: pointer;
  font-size: 12px;
  padding: 0;
}
.mps-project-grid-add:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
.mps-project-grid-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  max-width: calc(100% - 8px);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mps-project-grid-label.has-tip {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  overflow: visible;
  white-space: normal;
}
.mps-project-grid-tip {
  color: #8c8c8c;
  font-size: 11px;
  font-weight: 400;
  line-height: 1.2;
}
.mps-project-grid-info {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 13px;
  height: 13px;
  border-radius: 50%;
  border: 1px solid #c4b5a0;
  background: #fffdf8;
  color: #6b4f2e;
  font-size: 9px;
  font-style: italic;
  font-weight: 700;
  line-height: 1;
  cursor: help;
}
.mps-project-grid-table td.is-locked {
  background: #ececec;
  color: #8c8c8c;
  cursor: default;
}
.mps-project-grid-table td.is-locked.in-range,
.mps-project-grid-table td.is-locked.selected {
  background: #e4e4e4;
}
.mps-project-grid-resizer {
  position: absolute;
  top: 0;
  right: 0;
  width: 8px;
  height: 100%;
  cursor: col-resize;
}
.mps-project-grid-table th {
  position: sticky;
}
.mps-project-grid-table thead th {
  position: sticky;
  top: 0;
}
.mps-project-grid-text {
  height: 32px;
  line-height: 32px;
  padding: 0 6px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mps-project-grid-input {
  width: 100%;
  height: 30px;
  border: 0;
  outline: none;
  padding: 0 6px;
  font: inherit;
  background: transparent;
}
.mps-project-grid-table td.in-range {
  background: rgba(24, 144, 255, 0.12);
}
.mps-project-grid-table td.selected {
  background: #e6f7ff;
  box-shadow: inset 0 0 0 2px #1890ff;
}
.mps-project-grid-table td.editing {
  background: #f0f9ff;
}
.mps-project-grid-del {
  border: 0;
  background: transparent;
  color: #c45656;
  cursor: pointer;
  font-size: 12px;
}
.mps-project-grid-del:disabled {
  cursor: not-allowed;
  opacity: 0.5;
}
</style>
