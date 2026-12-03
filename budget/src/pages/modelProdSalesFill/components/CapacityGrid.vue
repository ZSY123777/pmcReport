<template>
  <div class="mps-cap-grid">
    <p v-if="fault" class="mps-cap-empty">{{ fault }}</p>
    <p v-else-if="!rows.length" class="mps-cap-empty">这个版本还没有产能行</p>
    <div ref="host" class="mps-cap-host" :class="{ 'is-hidden': !rows.length }" />
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  rows: { type: Array, default: () => [] },
  weekHeaders: { type: Array, default: () => [] },
  keyHeaders: { type: Array, default: () => [] },
  marks: { type: Object, default: null }
})

const KEYS = ['plant', 'project_no', 'major_model', 'model', 'customer', 'config']
const HEADERS = ['厂别名称', '项目号', '大机种', '机种-DP/MRP', '客户', '配置', '类别']
const host = ref(null)
const fault = ref('')

let engine = null
let api = null
let mods = null
let ticket = 0
let alive = true
let paintedIds = []

watch(() => [props.rows, props.weekHeaders, props.keyHeaders, props.marks], () => {
  paint()
})

onMounted(() => {
  paint()
})

onBeforeUnmount(() => {
  alive = false
  ticket += 1
  destroyEngine()
})

async function loadMods() {
  if (mods) return mods
  const [presets, core, zh] = await Promise.all([
    import('@univerjs/presets'),
    import('@univerjs/preset-sheets-core'),
    import('@univerjs/preset-sheets-core/locales/zh-CN'),
    import('@univerjs/preset-sheets-core/lib/index.css'),
    import('@univerjs/sheets/facade'),
    import('@univerjs/sheets-ui/facade'),
    import('@univerjs/ui/facade')
  ])
  mods = {
    createUniver: presets.createUniver,
    LocaleType: presets.LocaleType,
    mergeLocales: presets.mergeLocales,
    UniverSheetsCorePreset: core.UniverSheetsCorePreset,
    zh: zh.default
  }
  return mods
}

async function paint() {
  const mine = ++ticket
  if (!props.rows.length) {
    dropWorkbook()
    return
  }
  const loaded = await loadMods()
  if (!alive || mine !== ticket || !host.value) return
  if (!api) {
    const created = loaded.createUniver({
      locale: loaded.LocaleType.ZH_CN,
      locales: {
        [loaded.LocaleType.ZH_CN]: loaded.mergeLocales(loaded.zh)
      },
      presets: [
        loaded.UniverSheetsCorePreset({
          container: host.value,
          toolbar: true,
          formulaBar: true,
          footer: false
        })
      ]
    })
    engine = created.univer
    api = created.univerAPI
  }
  if (mine !== ticket) return
  try {
    dropWorkbook()
    api.createWorkbook(buildWorkbook())
    fault.value = ''
  } catch (e) {
    fault.value = (e && e.message) || '这张表没有打开'
  }
}

function dropWorkbook() {
  const id = api?.getActiveWorkbook?.()?.getId?.()
  if (!id) return
  try {
    api.disposeUnit(id)
  } catch (e) {
    /* 切换版本时旧表可能已经卸掉 */
  }
}

function destroyEngine() {
  dropWorkbook()
  try {
    engine?.dispose?.()
  } catch (e) {
    /* ignore */
  }
  engine = null
  api = null
}

function headerRow() {
  const given = props.keyHeaders
  if (Array.isArray(given) && given.length === HEADERS.length && given.every(item => String(item || '').trim())) {
    return given
  }
  return HEADERS
}

function buildWorkbook() {
  const weeks = props.weekHeaders || []
  const rows = props.rows || []
  const titles = headerRow()
  const colCount = titles.length + weeks.length
  const rowCount = rows.length + 1
  const cellData = {}
  const header = {}
  paintedIds = rows.map((row) => {
    const id = Number(row?.id)
    return Number.isFinite(id) ? id : null
  })
  for (let col = 0; col < titles.length; col += 1) {
    header[col] = { v: titles[col], s: 'h' }
  }
  for (let col = 0; col < weeks.length; col += 1) {
    header[titles.length + col] = { v: String(weeks[col] || ''), s: 'h' }
  }
  cellData[0] = header

  rows.forEach((row, index) => writeRow(cellData, row, index + 1, weeks))

  return {
    id: `cap-${ticket}`,
    name: '产能',
    styles: {
      h: { bg: { rgb: '#efe6d6' }, bl: 1 },
      g: { bg: { rgb: '#d9f2e3' } },
      y: { bg: { rgb: '#fff3c4' } }
    },
    sheetOrder: ['cap-sheet'],
    sheets: {
      'cap-sheet': {
        id: 'cap-sheet',
        name: '产能',
        cellData,
        rowCount,
        columnCount: Math.max(colCount, 1)
      }
    }
  }
}

function writeRow(cellData, row, excelRow, weeks) {
  const line = {}
  const mark = rowMark(row)
  for (let col = 0; col < KEYS.length; col += 1) {
    const text = String(row?.[KEYS[col]] ?? '').trim()
    if (text) line[col] = marked({ v: text }, mark)
  }
  const category = String(row?.category ?? '').trim()
  if (category) line[KEYS.length] = marked({ v: category }, mark)
  const values = row?.weeks || {}
  for (let col = 0; col < weeks.length; col += 1) {
    const raw = values[weeks[col]]
    if (raw == null || raw === '') continue
    const text = String(raw).trim()
    if (!text) continue
    line[HEADERS.length + col] = marked(numeric(text), mark)
  }
  if (mark) {
    const span = HEADERS.length + weeks.length
    for (let col = 0; col < span; col += 1) {
      if (!line[col]) line[col] = { v: '', s: mark }
    }
  }
  if (Object.keys(line).length) cellData[excelRow] = line
}

function rowMark(row) {
  const marks = props.marks
  if (!marks) return ''
  const id = Number(row?.id)
  if (!Number.isFinite(id)) return ''
  const flag = marks[id]
  if (flag === 'ok') return 'g'
  if (flag === 'miss') return 'y'
  return ''
}

function marked(cell, mark) {
  if (!mark) return cell
  return { ...cell, s: mark }
}

function numeric(text) {
  if (/^-?\d+(\.\d+)?$/.test(text)) return { v: Number(text) }
  return { v: text }
}

async function readRows() {
  const book = api?.getActiveWorkbook?.()
  const sheet = book?.getActiveSheet?.()
  if (!sheet) throw new Error('表格还没打开')
  if (book.endEditingAsync) await book.endEditingAsync(true)
  const lastRow = Number(sheet.getLastRow?.() ?? 0)
  const lastCol = Number(sheet.getLastColumn?.() ?? (HEADERS.length + (props.weekHeaders || []).length - 1))
  const weeks = []
  for (let col = HEADERS.length; col <= lastCol; col += 1) {
    weeks.push(cellText(sheet, 0, col))
  }
  const out = []
  for (let row = 1; row <= lastRow; row += 1) {
    const item = {
      id: paintedIds[row - 1] ?? null,
      plant: cellText(sheet, row, 0),
      project_no: cellText(sheet, row, 1),
      major_model: cellText(sheet, row, 2),
      model: cellText(sheet, row, 3),
      customer: cellText(sheet, row, 4),
      config: cellText(sheet, row, 5),
      category: cellText(sheet, row, 6),
      weeks: {}
    }
    weeks.forEach((week, index) => {
      if (!week) return
      const value = cellText(sheet, row, HEADERS.length + index)
      if (value) item.weeks[week] = value
    })
    const filled = item.plant || item.project_no || item.major_model || item.model
      || item.customer || item.config || item.category || Object.keys(item.weeks).length
    if (filled) out.push(item)
  }
  if (!out.length) throw new Error('表格里没有数据，没有保存')
  return out
}

function cellText(sheet, row, col) {
  const value = sheet.getRange(row, col).getValue()
  if (value == null) return ''
  return String(value).trim()
}

defineExpose({ readRows })
</script>

<style scoped>
.mps-cap-grid {
  position: relative;
  min-height: 560px;
}

.mps-cap-host {
  height: 560px;
  overflow: hidden;
  background: #fff;
}

.mps-cap-host.is-hidden {
  visibility: hidden;
}

.mps-cap-empty {
  position: absolute;
  inset: 0;
  margin: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #6b7280;
  font-size: 13px;
}
</style>

<style>
[data-radix-popper-content-wrapper],
[data-slot="popover-content"],
[data-u-comp="rect-popup"] {
  z-index: 4800 !important;
}
</style>
