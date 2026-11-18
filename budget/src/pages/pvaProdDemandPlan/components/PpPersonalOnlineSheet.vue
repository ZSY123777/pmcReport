<template>
  <div class="pp-os" :class="{ 'pp-os--loading': sheetLoading }">
    <div class="pp-os-toolbar" role="toolbar" aria-label="表格工具">
      <div class="pp-os-toolbar-group">
        <button type="button" class="pp-os-tb-btn" title="首列已冻结" disabled>
          冻结
        </button>
        <el-input
          v-model="rowFilter"
          class="pp-os-filter"
          clearable
          size="small"
          placeholder="筛选行（项目、代码、PC…）"
        />
        <el-input
          v-model="findText"
          class="pp-os-find"
          clearable
          size="small"
          placeholder="查找"
        />
      </div>
      <div class="pp-os-toolbar-group">
        <button
          type="button"
          class="pp-os-tb-btn"
          :class="{ active: selectionHasBold }"
          title="粗体"
          @click="toggleStyle('fontWeight', '700', '400')"
        >
          B
        </button>
        <label class="pp-os-color" title="文字颜色">
          <span>A</span>
          <input v-model="textColorPick" type="color" @change="applyStyle('color', textColorPick)">
        </label>
        <label class="pp-os-color pp-os-color--fill" title="填充颜色">
          <span>▣</span>
          <input v-model="fillColorPick" type="color" @change="applyStyle('backgroundColor', fillColorPick)">
        </label>
        <button type="button" class="pp-os-tb-btn" title="清除选中格样式" @click="clearSelectionStyle">
          清样式
        </button>
      </div>
    </div>

    <div
      v-if="showWeekFoldControl"
      class="pp-period-fold-strip pp-os-fold"
      :style="{ paddingLeft: periodFoldStripPadPx + 'px' }"
    >
      <button
        type="button"
        class="pp-outline-btn-top"
        :title="(expandPastPeriods ? '收起 ' : '展开 ') + pastFoldRangeLabel"
        @click="$emit('toggle-past')"
      >
        {{ expandPastPeriods ? '−' : '+' }}
      </button>
      <span v-if="pastFoldRangeLabel" class="pp-grid-fold-label">{{ pastFoldRangeLabel }}</span>
    </div>

    <div ref="scrollEl" class="pp-os-scroll" @scroll="onScroll">
      <table class="pp-os-table" cellspacing="0" cellpadding="0">
        <thead>
          <tr>
            <th
              v-for="col in allColumns"
              :key="'h-' + col.key"
              :class="headerClass(col)"
              :style="colWidthStyle(col)"
            >
              <span class="pp-period-head" :title="api.periodHeaderTitle(col)">{{ col.label }}</span>
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(row, rowIndex) in displayRows"
            :key="rowIdentity(row, rowIndex)"
            :class="rowClass(rowIndex)"
          >
            <template v-for="col in allColumns" :key="cellKey(row, rowIndex, col)">
              <td
                v-if="cellSpanVisible(rowIndex, col).show"
                :rowspan="cellSpanVisible(rowIndex, col).rowspan"
                :class="bodyClass(row, col, rowIndex)"
                :style="mergedCellStyle(row, col, rowIndex)"
                @mousedown.left="selectCell(row, col, rowIndex, $event)"
                @contextmenu.prevent="onContextMenu($event, row, col)"
              >
                <template v-if="isPeriodCol(col)">
                  <input
                    v-if="api.canEditPeriodCell(row, col)"
                    class="pp-os-cell-input"
                    :value="api.periodCellInputValue(row, col)"
                    @input="api.onPeriodCellInput(row, col, $event.target.value)"
                    @change="api.onPeriodCellCommit(row, col, $event.target.value)"
                    @keydown.enter.prevent="api.onPeriodCellEnter($event, row, col)"
                    @paste="api.onPeriodPaste($event, row, col)"
                  >
                  <span v-else class="pp-os-cell-read">{{ api.formatPeriodCell(row, col) }}</span>
                  <i v-if="api.cellNote(row, col)" class="pp-note-mark">注</i>
                </template>
                <template v-else>
                  <span class="pp-os-meta">{{ formatMeta(row, col) }}</span>
                </template>
              </td>
            </template>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import { cellStyleKey, loadStyleMap, saveStyleMap } from '../ppPersonalSheetStyle'

export default {
  name: 'PpPersonalOnlineSheet',
  props: {
    versionNo: { type: String, default: '' },
    activeSheetKey: { type: String, default: '' },
    sheetRows: { type: Array, default: () => [] },
    fixedColumns: { type: Array, default: () => [] },
    periodPrefixColumns: { type: Array, default: () => [] },
    displayPeriodDataColumns: { type: Array, default: () => [] },
    mergeGrid: { type: Boolean, default: false },
    mergeSpans: { type: Object, default: () => ({}) },
    sheetLoading: { type: Boolean, default: false },
    showWeekFoldControl: { type: Boolean, default: false },
    pastFoldRangeLabel: { type: String, default: '' },
    expandPastPeriods: { type: Boolean, default: false },
    periodFoldStripPadPx: { type: Number, default: 0 },
    planBaseYear: { type: Number, default: () => new Date().getFullYear() },
    api: { type: Object, required: true }
  },
  emits: ['toggle-past', 'scroll-load'],
  data() {
    return {
      rowFilter: '',
      findText: '',
      selection: null,
      styleMap: {},
      textColorPick: '#1f2329',
      fillColorPick: '#fff7e6'
    }
  },
  computed: {
    allColumns() {
      return [
        ...(this.fixedColumns || []),
        ...(this.periodPrefixColumns || []),
        ...(this.displayPeriodDataColumns || [])
      ]
    },
    freezeColCount() {
      return (this.fixedColumns || []).length + (this.periodPrefixColumns || []).length
    },
    displayRows() {
      const q = String(this.rowFilter || '').trim().toLowerCase()
      if (!q) return this.sheetRows || []
      return (this.sheetRows || []).filter((row) => {
        const keys = ['ProjectName', 'ProjectCode', 'PC', 'PM', 'ProductFamily', 'Item']
        return keys.some((k) => String(row[k] ?? '').toLowerCase().includes(q))
      })
    },
    selectionHasBold() {
      if (!this.selection) return false
      const st = this.styleMap[this.selection.styleKey]
      return st && st.fontWeight === '700'
    }
  },
  watch: {
    versionNo: 'reloadStyles',
    activeSheetKey: 'reloadStyles',
    sheetRows() {
      this.$nextTick(() => this.attachScrollLoad())
    }
  },
  mounted() {
    this.reloadStyles()
    this.attachScrollLoad()
  },
  beforeUnmount() {
    if (this._scrollObs) this._scrollObs.disconnect()
  },
  methods: {
    reloadStyles() {
      this.styleMap = loadStyleMap(this.versionNo, this.activeSheetKey)
    },
    persistStyles() {
      saveStyleMap(this.versionNo, this.activeSheetKey, this.styleMap)
    },
    rowIdentity(row, rowIndex) {
      return this.api.rowIdentityKey(row) + '\u0002' + rowIndex
    },
    cellKey(row, rowIndex, col) {
      return `${this.rowIdentity(row, rowIndex)}-${col.key}`
    },
    isPeriodCol(col) {
      return !(this.fixedColumns || []).some((c) => c.key === col.key)
    },
    isStickyCol(colIndex) {
      return colIndex < this.freezeColCount
    },
    colIndexOf(col) {
      return this.allColumns.findIndex((c) => c.key === col.key)
    },
    colWidthStyle(col) {
      const w = this.isPeriodCol(col)
        ? this.api.periodColWidth(col)
        : this.api.fixedColWidth(col)
      const n = Number(w) || 72
      return { minWidth: `${n}px`, width: `${n}px`, maxWidth: `${n}px` }
    },
    headerClass(col) {
      const fixed = !(this.isPeriodCol(col))
      const parts = ['pp-os-th']
      if (fixed) parts.push('pp-os-th--sticky', 'pp-os-th--fixed')
      else {
        const idx = this.colIndexOf(col)
        if (this.isStickyCol(idx)) parts.push('pp-os-th--sticky')
        parts.push(this.api.gridHeaderCellClass({ column: { property: col.key } }))
      }
      return parts.filter(Boolean).join(' ')
    },
    bodyClass(row, col, rowIndex) {
      const parts = ['pp-os-td']
      const idx = this.colIndexOf(col)
      if (this.isStickyCol(idx)) parts.push('pp-os-td--sticky')
      if (this.isPeriodCol(col)) {
        parts.push('pp-os-td--period')
        parts.push(this.api.periodBodyCellClass({ row, column: { property: col.key } }))
        if (this.api.canEditPeriodCell(row, col)) parts.push('pp-os-td--edit')
      } else {
        parts.push(this.api.fixedBodyCellClass({ row, column: { property: col.key } }))
      }
      if (this.isFindHit(row, col)) parts.push('pp-os-td--find')
      if (this.selection && this.selection.styleKey === this.styleKeyFor(row, col, rowIndex)) {
        parts.push('pp-os-td--selected')
      }
      return parts.filter(Boolean).join(' ')
    },
    rowClass(rowIndex) {
      const name = this.api.gridRowClassName({ rowIndex })
      return name ? [name] : []
    },
    cellSpanVisible(rowIndex, col) {
      if (!this.mergeGrid || !this.mergeSpans[col.key]) {
        return { show: true, rowspan: 1 }
      }
      const rs = this.mergeSpans[col.key][rowIndex]
      if (rs === 0) return { show: false, rowspan: 0 }
      return { show: true, rowspan: rs || 1 }
    },
    formatMeta(row, col) {
      const v = row[col.key]
      return v == null ? '' : String(v)
    },
    styleKeyFor(row, col, rowIndex) {
      return cellStyleKey(this.api.rowIdentityKey(row), col.key)
    },
    mergedCellStyle(row, col, rowIndex) {
      const key = this.styleKeyFor(row, col, rowIndex)
      const st = this.styleMap[key] || {}
      const idx = this.colIndexOf(col)
      const left = this.stickyLeftPx(idx)
      const base = left != null ? { left: `${left}px`, zIndex: this.isStickyCol(idx) ? 2 : 0 } : {}
      return { ...base, ...st }
    },
    stickyLeftPx(colIndex) {
      if (!this.isStickyCol(colIndex)) return null
      let x = 0
      for (let i = 0; i < colIndex; i++) {
        const col = this.allColumns[i]
        const w = this.isPeriodCol(col) ? this.api.periodColWidth(col) : this.api.fixedColWidth(col)
        x += Number(w) || 72
      }
      return x
    },
    selectCell(row, col, rowIndex, e) {
      if (e.target && e.target.classList && e.target.classList.contains('pp-os-cell-input')) {
        this.selection = { row, col, rowIndex, styleKey: this.styleKeyFor(row, col, rowIndex) }
        return
      }
      this.selection = { row, col, rowIndex, styleKey: this.styleKeyFor(row, col, rowIndex) }
    },
    onContextMenu(e, row, col) {
      this.api.onCellContextMenu(e, row, col)
    },
    cellsForSelection() {
      if (!this.selection) return []
      return [{ row: this.selection.row, col: this.selection.col, rowIndex: this.selection.rowIndex }]
    },
    applyStyle(prop, value) {
      const cells = this.cellsForSelection()
      if (!cells.length) {
        ElMessage.warning('请先选中一个单元格')
        return
      }
      const next = { ...this.styleMap }
      for (const { row, col, rowIndex } of cells) {
        const key = this.styleKeyFor(row, col, rowIndex)
        next[key] = { ...(next[key] || {}), [prop]: value }
      }
      this.styleMap = next
      this.persistStyles()
    },
    toggleStyle(prop, on, off) {
      const cells = this.cellsForSelection()
      if (!cells.length) return
      const next = { ...this.styleMap }
      for (const { row, col, rowIndex } of cells) {
        const key = this.styleKeyFor(row, col, rowIndex)
        const cur = next[key] || {}
        next[key] = { ...cur, [prop]: cur[prop] === on ? off : on }
      }
      this.styleMap = next
      this.persistStyles()
    },
    clearSelectionStyle() {
      const cells = this.cellsForSelection()
      if (!cells.length) return
      const next = { ...this.styleMap }
      for (const { row, col, rowIndex } of cells) {
        delete next[this.styleKeyFor(row, col, rowIndex)]
      }
      this.styleMap = next
      this.persistStyles()
    },
    isFindHit(row, col) {
      const q = String(this.findText || '').trim().toLowerCase()
      if (!q) return false
      let text = ''
      if (this.isPeriodCol(col)) {
        text = this.api.canEditPeriodCell(row, col)
          ? this.api.periodCellInputValue(row, col)
          : this.api.formatPeriodCell(row, col)
      } else {
        text = String(row[col.key] ?? '')
      }
      return String(text).toLowerCase().includes(q)
    },
    onScroll() {
      const el = this.$refs.scrollEl
      if (!el) return
      if (el.scrollTop + el.clientHeight >= el.scrollHeight - 80) {
        this.$emit('scroll-load')
      }
    },
    attachScrollLoad() {
      /* scroll 事件已覆盖 */
    }
  }
}
</script>

<style scoped>
.pp-os {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-height: 0;
  background: #fff;
  border: 1px solid #dce6f0;
  border-radius: 8px;
  overflow: hidden;
}
.pp-os--loading {
  opacity: 0.92;
}
.pp-os-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
  padding: 8px 12px;
  background: linear-gradient(180deg, #fafbfc 0%, #f2f4f7 100%);
  border-bottom: 1px solid #e5e6eb;
}
.pp-os-toolbar-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
}
.pp-os-tb-btn {
  border: 1px solid #d0d3d6;
  background: #fff;
  border-radius: 6px;
  padding: 4px 10px;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  color: #1f2329;
  line-height: 22px;
}
.pp-os-tb-btn:hover:not(:disabled) {
  background: #f0f4ff;
  border-color: #8eb5d9;
}
.pp-os-tb-btn.active {
  background: #e8f0fe;
  border-color: #6b9fd4;
}
.pp-os-tb-btn:disabled {
  opacity: 0.65;
  cursor: default;
}
.pp-os-filter {
  width: 200px;
}
.pp-os-find {
  width: 120px;
}
.pp-os-color {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 6px;
  border: 1px solid #d0d3d6;
  border-radius: 6px;
  background: #fff;
  font-size: 13px;
  cursor: pointer;
}
.pp-os-color input[type='color'] {
  width: 22px;
  height: 22px;
  padding: 0;
  border: none;
  background: transparent;
  cursor: pointer;
}
.pp-os-scroll {
  flex: 1;
  min-height: 280px;
  overflow: auto;
  position: relative;
}
.pp-os-table {
  border-collapse: separate;
  border-spacing: 0;
  font-size: 12px;
  color: #1f2329;
}
.pp-os-th,
.pp-os-td {
  border-right: 1px solid #e5e6eb;
  border-bottom: 1px solid #e5e6eb;
  padding: 0;
  box-sizing: border-box;
  vertical-align: middle;
  background: #fff;
}
.pp-os-th {
  position: sticky;
  top: 0;
  z-index: 3;
  background: #cfe2f3;
  font-weight: 600;
  text-align: center;
  padding: 6px 4px;
  white-space: nowrap;
}
.pp-os-th--sticky {
  position: sticky;
  left: 0;
  z-index: 4;
}
.pp-os-td--sticky {
  position: sticky;
  background: #fff;
  z-index: 1;
}
.pp-os-td--period {
  text-align: right;
  padding: 0 2px;
}
.pp-os-td--edit {
  background: #fffdf6;
}
.pp-os-td--selected {
  outline: 2px solid #4a8fd4;
  outline-offset: -2px;
  z-index: 2;
}
.pp-os-td--find {
  box-shadow: inset 0 0 0 2px #ffc53d;
}
.pp-os-meta {
  display: block;
  padding: 4px 6px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100%;
}
.pp-os-cell-input {
  width: 100%;
  min-width: 0;
  box-sizing: border-box;
  border: none;
  background: transparent;
  text-align: right;
  font: inherit;
  padding: 4px 4px;
  color: inherit;
}
.pp-os-cell-input:focus {
  outline: 2px solid #6b9fd4;
  background: #fff;
}
.pp-os-cell-read {
  display: block;
  padding: 4px 4px;
}
.pp-os-fold {
  flex: none;
}
</style>