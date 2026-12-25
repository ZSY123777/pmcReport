<template>
  <div ref="host" class="dr-univer-host" />
</template>

<script>
import { createUniver, LocaleType, mergeLocales } from '@univerjs/presets'
import { UniverSheetsCorePreset } from '@univerjs/preset-sheets-core'
import UniverPresetSheetsCoreZhCN from '@univerjs/preset-sheets-core/locales/zh-CN'
import { UniverSheetsFilterPreset } from '@univerjs/preset-sheets-filter'
import UniverPresetSheetsFilterZhCN from '@univerjs/preset-sheets-filter/locales/zh-CN'
import '@univerjs/preset-sheets-core/lib/index.css'
import '@univerjs/preset-sheets-filter/lib/index.css'
import '@univerjs/sheets-filter/facade'
import '@univerjs/sheets/facade'
import '@univerjs/sheets-ui/facade'
import '@univerjs/ui/facade'

function hairline() {
  const edge = { s: 1, cl: { rgb: '#d0d5db' } }
  return { t: edge, r: edge, b: edge, l: edge }
}

function univerStyle(source) {
  const style = {
    ff: source.font || '微软雅黑',
    fs: source.size ? Math.max(8, Math.round(source.size * 72 / 96)) : 9,
    vt: 2,
    bd: hairline()
  }
  if (source.bold) style.bl = 1
  if (source.bg) style.bg = { rgb: source.bg }
  if (source.color) style.cl = { rgb: source.color }
  if (source.align === 'center') style.ht = 2
  else if (source.align === 'right') style.ht = 3
  return style
}

function cellText(raw) {
  if (raw == null) return ''
  let value = raw
  if (typeof value === 'object') value = value.v != null ? value.v : ''
  return String(value).trim()
}

export default {
  name: 'DeliverySheet',
  props: {
    headers: { type: Array, default: () => [] },
    rows: { type: Array, default: () => [] },
    colWidths: { type: Array, default: () => [] },
    rowHeights: { type: Array, default: () => [] },
    styleMap: { type: Array, default: () => [] },
    styleGrid: { type: Array, default: () => [] },
    headerSpan: { type: Number, default: 1 },
    headerFill: { type: String, default: '' }
  },
  mounted() {
    this.initUniver()
  },
  beforeUnmount() {
    this.destroyUniver()
  },
  methods: {
    initUniver() {
      const el = this.$refs.host
      if (!el) return
      const { univer, univerAPI } = createUniver({
        locale: LocaleType.ZH_CN,
        locales: {
          [LocaleType.ZH_CN]: mergeLocales(
            UniverPresetSheetsCoreZhCN,
            UniverPresetSheetsFilterZhCN
          )
        },
        presets: [
          UniverSheetsCorePreset({
            container: el,
            toolbar: true,
            formulaBar: true,
            footer: false
          }),
          UniverSheetsFilterPreset()
        ]
      })
      this._univer = univer
      this._univerAPI = univerAPI
      univerAPI.createWorkbook(this.buildWorkbook())
    },
    buildWorkbook() {
      const headers = this.headers.length ? this.headers.map((item) => String(item || '')) : ['']
      const rows = this.rows || []
      const colCount = headers.length
      const rowCount = Math.max(rows.length + 1, 1)
      const styles = {
        g: {
          ff: '微软雅黑',
          fs: 9,
          vt: 2,
          bd: hairline()
        }
      }
      ;(this.styleMap || []).forEach((source, index) => {
        styles[`s${index + 1}`] = univerStyle(source)
      })
      if (this.headerFill) {
        styles.h = {
          ff: '微软雅黑',
          fs: 9,
          vt: 2,
          bl: 1,
          bg: { rgb: this.headerFill },
          bd: hairline()
        }
      }
      const cellData = {}
      const width = colCount
      const styleAt = (row, col) => {
        const id = Number((this.styleGrid || [])[row * width + col]) || 0
        return id ? `s${id}` : 'g'
      }
      for (let row = 0; row < rowCount; row += 1) {
        const line = {}
        const values = row === 0 ? headers : (rows[row - 1] || [])
        for (let col = 0; col < colCount; col += 1) {
          const text = values[col] != null ? String(values[col]) : ''
          const cell = { s: row === 0 && this.headerFill ? 'h' : styleAt(row, col) }
          if (text) cell.v = text
          line[col] = cell
        }
        cellData[row] = line
      }
      const columnData = {}
      for (let col = 0; col < colCount; col += 1) {
        columnData[col] = { w: Number(this.colWidths[col]) || 72 }
      }
      const rowData = {}
      for (let row = 0; row < rowCount; row += 1) {
        const height = Number(this.rowHeights[row])
        if (height) rowData[row] = { h: height }
      }
      const frozen = Math.max(1, Math.min(this.headerSpan || 1, rowCount))
      return {
        id: 'delivery-rate',
        name: '达成率',
        appVersion: '3.0.0-alpha',
        styles,
        sheetOrder: ['sheet-1'],
        sheets: {
          'sheet-1': {
            id: 'sheet-1',
            name: '数据',
            cellData,
            columnData,
            rowData,
            rowCount: rowCount + 8,
            columnCount: colCount,
            freeze: { xSplit: 0, ySplit: frozen, startRow: frozen, startColumn: 0 }
          }
        }
      }
    },
    readGrid() {
      const sheet = this._univerAPI?.getActiveWorkbook?.()?.getActiveSheet?.()
      if (!sheet?.getRange) return null
      const width = Math.max(this.headers.length, 1)
      const height = Math.max((this.rows || []).length + 1, 1)
      const header = this.readRow(sheet, 0, width)
      const rows = []
      const chunk = 100
      for (let start = 1; start < height; start += chunk) {
        const blockHeight = Math.min(chunk, height - start)
        let block = []
        try {
          block = sheet.getRange(start, 0, blockHeight, width).getValues?.() || []
        } catch (e) {
          block = []
        }
        for (let i = 0; i < blockHeight; i += 1) {
          const line = (block[i] || []).map(cellText)
          while (line.length < width) line.push('')
          rows.push(line.slice(0, width))
        }
      }
      return { headers: header, rows }
    },
    readRow(sheet, row, width) {
      try {
        const values = sheet.getRange(row, 0, 1, width).getValues?.()?.[0] || []
        return values.map(cellText)
      } catch (e) {
        return []
      }
    },
    destroyUniver() {
      try {
        this._univer?.dispose?.()
      } catch (e) {
        /* ignore */
      }
      this._univer = null
      this._univerAPI = null
    }
  }
}
</script>

<style scoped>
.dr-univer-host {
  height: calc(100vh - 150px);
  min-height: 480px;
  overflow: hidden;
  background: #fff;
}
</style>
