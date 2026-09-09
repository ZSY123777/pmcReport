<template>
  <el-dialog
    :model-value="modelValue"
    :title="title"
    width="480px"
    append-to-body
    destroy-on-close
    class="out-th-import-dialog"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)">
    <p class="imp-hint">{{ hint }}</p>

    <div v-loading="parsing || confirming" class="imp-toolbar">
      <el-button :disabled="parsing || confirming" @click="onDownloadClick">{{ downloadButtonText }}</el-button>
      <el-upload
        :auto-upload="false"
        :show-file-list="false"
        accept=".xlsx,.xls"
        :disabled="parsing || confirming"
        :on-change="onPickFile">
        <el-button type="primary" :loading="parsing || confirming">选择 Excel</el-button>
      </el-upload>
      <span class="imp-file">{{ fileName || '未选择文件' }}</span>
    </div>

    <template #footer>
      <el-button @click="emit('update:modelValue', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import * as XLSX from 'xlsx'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  title: { type: String, default: 'Excel 导入' },
  hint: { type: String, default: '' },
  columns: { type: Array, default: () => [] },
  templateFileName: { type: String, default: '导入模板.xlsx' },
  confirming: { type: Boolean, default: false },
  /** 为 true 时不下载空白模板，改为向外抛出 download-request（如扩展录入先选单号再导出） */
  customDownload: { type: Boolean, default: false },
  downloadButtonText: { type: String, default: '下载模板' }
})

const emit = defineEmits(['update:modelValue', 'confirm', 'download-request'])

const fileName = ref('')
const parsing = ref(false)

watch(
  () => props.modelValue,
  (open) => {
    if (!open) {
      fileName.value = ''
      parsing.value = false
    }
  }
)

function isDateColumn(col) {
  return !!(col && (col.date === true || col.type === 'date'))
}

function pad2(n) {
  return String(n).padStart(2, '0')
}

function formatYmd(year, month, day) {
  return `${year}/${pad2(month)}/${pad2(day)}`
}

function isValidYmd(year, month, day) {
  if (!Number.isInteger(year) || !Number.isInteger(month) || !Number.isInteger(day)) return false
  if (year < 1995 || year > 2064 || month < 1 || month > 12 || day < 1 || day > 31) return false
  const dt = new Date(Date.UTC(year, month - 1, day))
  return dt.getUTCFullYear() === year && dt.getUTCMonth() + 1 === month && dt.getUTCDate() === day
}

/** Excel 日序列 → YYYY/MM/DD；仅认约 1995–2064，避免把年份当成序列 */
function excelSerialToYmd(raw) {
  const n = Number(raw)
  if (!Number.isFinite(n)) return null
  const serial = Math.round(n)
  if (serial < 35000 || serial > 60000) return null
  const base = Date.UTC(1899, 11, 30)
  const dt = new Date(base + serial * 86400000)
  const year = dt.getUTCFullYear()
  const month = dt.getUTCMonth() + 1
  const day = dt.getUTCDate()
  if (!isValidYmd(year, month, day)) return null
  return formatYmd(year, month, day)
}

function ymdToExcelSerial(year, month, day) {
  const utc = Date.UTC(year, month - 1, day)
  const base = Date.UTC(1899, 11, 30)
  return Math.round((utc - base) / 86400000)
}

function parseYmdText(text) {
  const strict = String(text || '').trim().match(/^(\d{4})\/(\d{2})\/(\d{2})$/)
  if (strict) {
    const y = +strict[1]
    const m = +strict[2]
    const d = +strict[3]
    return isValidYmd(y, m, d) ? { year: y, month: m, day: d } : null
  }
  const loose = String(text || '').trim().match(/^(\d{4})[/\-年.](\d{1,2})[/\-月.](\d{1,2})日?$/)
  if (loose) {
    const y = +loose[1]
    const m = +loose[2]
    const d = +loose[3]
    return isValidYmd(y, m, d) ? { year: y, month: m, day: d } : null
  }
  return null
}

/**
 * 导入日期统一转成 YYYY/MM/DD：
 * - Excel 序列号（46225）——主路径，与时区无关
 * - Date 对象（若仍出现）：SheetJS cellDates 在东八区会偏一天，须经序列还原
 * - 文本日期（2026/7/21、2026-07-21）
 */
function normalizeImportDate(raw) {
  if (raw == null || raw === '') return ''

  if (raw instanceof Date && !Number.isNaN(raw.getTime())) {
    // SheetJS Date 不是日历日午夜；用 Excel 序列反推才与单元格显示一致
    const serial = Math.round(raw.getTime() / 86400000 + 25569)
    const fromSerial = excelSerialToYmd(serial)
    if (fromSerial) return fromSerial
    const y = raw.getFullYear()
    const m = raw.getMonth() + 1
    const d = raw.getDate()
    if (isValidYmd(y, m, d)) return formatYmd(y, m, d)
    const uy = raw.getUTCFullYear()
    const um = raw.getUTCMonth() + 1
    const ud = raw.getUTCDate()
    return isValidYmd(uy, um, ud) ? formatYmd(uy, um, ud) : ''
  }

  if (typeof raw === 'number') {
    return excelSerialToYmd(raw) || ''
  }

  let text = String(raw).trim()
  if (!text) return ''
  text = text.replace(/^\uFEFF/, '')
  text = text.replace(/[０-９]/g, ch => String.fromCharCode(ch.charCodeAt(0) - 0xFEE0))
  text = text.replace(/[／∕]/g, '/')
  text = text.replace(/[T\s]+\d{1,2}:\d{2}(:\d{2})?(\.\d+)?(\s*(Z|[+-]\d{2}:?\d{2}))?$/i, '').trim()

  const parts = parseYmdText(text)
  if (parts) return formatYmd(parts.year, parts.month, parts.day)

  if (/^\d+(\.\d+)?$/.test(text)) {
    return excelSerialToYmd(text) || text
  }

  return text
}

function normalizeImportCell(col, raw) {
  if (isDateColumn(col)) return normalizeImportDate(raw)
  if (raw == null) return ''
  return String(raw).trim()
}

function buildTemplateSheet() {
  const header = props.columns.map(col => col.label)
  const sample = props.columns.map(col => (col.sample == null ? '' : col.sample))
  const ws = XLSX.utils.aoa_to_sheet([header, sample])

  props.columns.forEach((col, idx) => {
    if (!isDateColumn(col)) return
    const addr = XLSX.utils.encode_cell({ r: 1, c: idx })
    const parts = parseYmdText(col.sample)
    if (parts) {
      ws[addr] = {
        t: 'n',
        v: ymdToExcelSerial(parts.year, parts.month, parts.day),
        z: 'yyyy/mm/dd'
      }
    }
  })

  return ws
}

function onDownloadClick() {
  if (props.customDownload) {
    emit('download-request')
    return
  }
  downloadTemplate()
}

function downloadTemplate() {
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, buildTemplateSheet(), '导入模板')
  XLSX.writeFile(wb, props.templateFileName || '导入模板.xlsx')
}

/** 按当前列定义导出已有数据行（扩展录入：选单号后带出明细） */
function downloadDataRows(dataRows, fileName) {
  const header = props.columns.map(col => col.label)
  const body = (Array.isArray(dataRows) ? dataRows : []).map(row =>
    props.columns.map(col => {
      const raw = row?.[col.key]
      if (raw == null) return ''
      if (isDateColumn(col)) return normalizeImportDate(raw) || String(raw).trim()
      return String(raw).trim()
    })
  )
  const ws = XLSX.utils.aoa_to_sheet([header, ...body])
  props.columns.forEach((col, idx) => {
    if (!isDateColumn(col)) return
    body.forEach((cells, rowIdx) => {
      const text = cells[idx]
      const parts = parseYmdText(text)
      if (!parts) return
      const addr = XLSX.utils.encode_cell({ r: rowIdx + 1, c: idx })
      ws[addr] = {
        t: 'n',
        v: ymdToExcelSerial(parts.year, parts.month, parts.day),
        z: 'yyyy/mm/dd'
      }
    })
  })
  const wb = XLSX.utils.book_new()
  XLSX.utils.book_append_sheet(wb, ws, '导入模板')
  XLSX.writeFile(wb, fileName || props.templateFileName || '导入模板.xlsx')
}

defineExpose({ downloadDataRows })

function parseSheetRows(ws) {
  const rows = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '', raw: true })
  if (!rows.length) return []
  const body = rows.slice(1).filter(row => Array.isArray(row) && row.some(cell => {
    if (cell == null || cell === '') return false
    if (cell instanceof Date) return !Number.isNaN(cell.getTime())
    return String(cell).trim() !== ''
  }))
  return body.map((row) => {
    const out = {}
    props.columns.forEach((col, idx) => {
      out[col.key] = normalizeImportCell(col, row[idx])
    })
    return out
  })
}

async function onPickFile(uploadFile) {
  const raw = uploadFile?.raw
  if (!raw || parsing.value || props.confirming) return
  fileName.value = raw.name || ''
  parsing.value = true
  try {
    const buf = await raw.arrayBuffer()
    // 关闭 cellDates：东八区下 Date 会偏一天；日期列走 Excel 序列 → excelSerialToYmd
    const wb = XLSX.read(buf, { type: 'array', cellDates: false })
    const ws = wb.Sheets[wb.SheetNames[0]]
    const list = parseSheetRows(ws)
    if (!list.length) {
      ElMessage.error('Excel 内容为空')
      return
    }
    // 选完即回填外侧表格 / 执行导入，不再二次确认
    emit('confirm', list.map(row => ({ ...row })))
  } catch (error) {
    ElMessage.error('解析 Excel 失败，请检查文件格式')
  } finally {
    parsing.value = false
  }
}
</script>

<style scoped>
.imp-hint {
  margin: 0 0 14px;
  color: #6b6458;
  font-size: 13px;
  line-height: 1.5;
}
.imp-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
  min-height: 40px;
}
.imp-file {
  min-width: 0;
  flex: 1 1 140px;
  color: #9a9286;
  font-size: 12px;
  word-break: break-all;
}
</style>

<style>
.out-th-import-dialog.el-dialog {
  max-width: 94vw;
}
.out-th-import-dialog .el-dialog__body {
  padding-top: 12px;
  padding-bottom: 8px;
}
</style>
