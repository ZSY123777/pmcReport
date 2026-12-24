<template>
  <div class="paper-warm-root dr-page">
    <header class="dr-bar">
      <h1>{{ pageTitle }}</h1>
      <div class="dr-tools">
        <el-select
          v-if="versions.length"
          v-model="currentId"
          class="dr-version paper-input"
          placeholder="选择版本"
          filterable
          @change="loadVersion"
        >
          <el-option
            v-for="item in versions"
            :key="item.id"
            :label="versionLabel(item)"
            :value="item.id"
          />
        </el-select>
        <el-input
          v-model="remark"
          class="dr-remark paper-input"
          clearable
          placeholder="备注可选"
        />
        <el-upload
          :auto-upload="false"
          :show-file-list="false"
          accept=".xlsx,.xlsm,.xls"
          :disabled="uploading"
          :on-change="onFile"
        >
          <button type="button" class="dr-btn dr-btn--primary" :disabled="uploading">
            {{ uploading ? '上传中…' : '上传' }}
          </button>
        </el-upload>
        <button
          v-if="currentId"
          type="button"
          class="dr-btn dr-btn--ghost"
          :disabled="downloading"
          @click="downloadOriginal"
        >{{ downloading ? '下载中…' : '下载' }}</button>
        <button
          v-if="headers.length"
          type="button"
          class="dr-btn dr-btn--ghost"
          @click="openEditor"
        >编辑</button>
        <button
          v-if="currentId"
          type="button"
          class="dr-btn dr-btn--quiet"
          @click="removeVersion"
        >删除</button>
      </div>
    </header>

    <section v-if="headers.length" class="dr-sheet">
      <table>
        <colgroup>
          <col style="width: 56px" />
          <col v-for="(width, index) in widths" :key="index" :style="{ width: width + 'px' }" />
        </colgroup>
        <thead>
          <tr class="dr-ruler">
            <th class="dr-index">
              <span class="dr-row-resize" title="拖动调整行高" @mousedown.prevent="startRowResize" />
            </th>
            <th v-for="(header, index) in headers" :key="index" :style="colStyle(index)">
              <div class="dr-th">
                <button
                  type="button"
                  class="dr-icon"
                  :class="{ 'is-on': sortIndex === index && sortDir }"
                  aria-label="排序"
                  @click="toggleSort(index)"
                >
                  <svg viewBox="0 0 16 16" aria-hidden="true">
                    <path v-if="sortIndex === index && sortDir > 0" d="M8 3l4 5H4z" />
                    <path v-else-if="sortIndex === index && sortDir < 0" d="M8 13l4-5H4z" />
                    <path v-else d="M8 2.5l3 3.5H5zM8 13.5l3-3.5H5z" />
                  </svg>
                </button>
                <button
                  type="button"
                  class="dr-icon"
                  :class="{ 'is-on': isFiltered(index) }"
                  aria-label="筛选"
                  @click.stop="openFilter(index, $event)"
                >
                  <svg viewBox="0 0 16 16" aria-hidden="true">
                    <path d="M2 3h12l-4.5 5.2V13l-3 1.2V8.2z" />
                  </svg>
                </button>
              </div>
              <span
                class="dr-resize"
                title="拖动调整列宽，双击按内容适配"
                @mousedown.prevent="startResize(index, $event)"
                @dblclick.stop="fitColumn(index)"
              />
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="row in viewRows"
            :key="row._i"
            :class="{ 'is-pin': row._pin }"
            :style="{ height: row._h + 'px' }"
          >
            <td class="dr-index" :style="row._pin ? { top: row._top } : null">{{ row._excel }}</td>
            <td
              v-for="cell in lineCells(row)"
              :key="cell.c"
              :rowspan="cell.rs"
              :colspan="cell.cs"
              :style="cellStyle(row, cell)"
              :title="cell.text"
            >{{ cell.text }}</td>
          </tr>
          <tr v-if="!viewRows.length">
            <td :colspan="headers.length + 1" class="dr-none">没有符合筛选的行</td>
          </tr>
        </tbody>
      </table>
    </section>
    <section v-else-if="loading" class="dr-empty">正在载入</section>
    <section v-else class="dr-empty">
      <p>还没有版本</p>
      <el-upload
        :auto-upload="false"
        :show-file-list="false"
        accept=".xlsx,.xlsm,.xls"
        :disabled="uploading"
        :on-change="onFile"
      >
        <button type="button" class="dr-btn dr-btn--primary" :disabled="uploading">
          {{ uploading ? '上传中…' : '上传 Excel' }}
        </button>
      </el-upload>
    </section>

    <div
      v-if="filterOpen"
      class="dr-filter-panel"
      :style="{ left: filterPos.x + 'px', top: filterPos.y + 'px' }"
      @click.stop
    >
      <el-input v-model="filterQuery" size="small" clearable placeholder="搜索取值" />
      <div class="dr-filter-list">
        <label v-for="value in filterChoices" :key="value">
          <input v-model="filterDraft" type="checkbox" :value="value" />
          <span>{{ value || '（空）' }}</span>
        </label>
      </div>
      <div class="dr-filter-actions">
        <button type="button" @click="filterDraft = filterChoices.slice()">全选</button>
        <button type="button" @click="clearFilter">清除</button>
        <button type="button" class="is-primary" @click="applyFilter">确定</button>
      </div>
    </div>

    <el-dialog
      v-model="editorOpen"
      title="线上 Excel"
      width="96%"
      top="2vh"
      destroy-on-close
      append-to-body
    >
      <DeliverySheet
        v-if="editorOpen"
        ref="sheetRef"
        :headers="headers"
        :rows="rows"
        :col-widths="widths"
        :row-heights="rowHeights"
        :style-map="styleMap"
        :style-grid="styleGrid"
        :header-span="headerSpan"
      />
      <template #footer>
        <el-input v-model="editorRemark" class="dr-editor-remark" placeholder="新版本备注" />
        <el-button @click="editorOpen = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEditor">另存为新版本</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import DeliverySheet from './DeliverySheet.vue'
import {
  deleteDeliveryVersion,
  downloadDeliveryOriginal,
  getDeliveryVersion,
  importDeliveryExcel,
  listDeliveryVersions,
  saveDeliveryGrid
} from './api'

export default {
  name: 'DeliveryRateHome',
  components: { DeliverySheet },
  props: {
    kind: { type: String, required: true },
    pageTitle: { type: String, required: true }
  },
  data() {
    return {
      versions: [],
      loading: true,
      currentId: null,
      headers: [],
      rows: [],
      widths: [],
      rowHeight: 36,
      rowHeights: [],
      merges: [],
      styleMap: [],
      styleGrid: [],
      mergeAnchor: {},
      mergeSkip: {},
      originRow: 0,
      meta: {},
      remark: '',
      sortIndex: -1,
      sortDir: 0,
      filters: {},
      filterOpen: false,
      filterIndex: -1,
      filterQuery: '',
      filterDraft: [],
      filterPos: { x: 16, y: 16 },
      uploading: false,
      downloading: false,
      saving: false,
      editorOpen: false,
      editorRemark: '',
      editHeaders: [],
      editRows: []
    }
  },
  computed: {
    fullGrid() {
      if (!this.headers.length) return []
      return [this.headers, ...this.rows]
    },
    sheetRowCount() {
      return this.fullGrid.length
    },
    headerSpan() {
      const grid = this.fullGrid
      let span = 0
      for (let i = 0; i < grid.length && span < 6; i += 1) {
        if (this.rowLooksLikeData(grid[i])) break
        span += 1
      }
      return span || (grid.length ? 1 : 0)
    },
    viewRows() {
      const grid = this.fullGrid
      const span = this.headerSpan
      const mapRow = (cells, index) => ({
        cells,
        _i: index,
        _pin: index < span,
        _excel: (this.originRow || 0) + index + 1,
        _h: (this.rowHeights && this.rowHeights[index]) || this.rowHeight
      })
      const pinned = grid.slice(0, span).map((cells, index) => mapRow(cells, index))
      let top = 30
      pinned.forEach((row) => {
        row._top = `${top}px`
        top += row._h
      })
      let body = grid.slice(span).map((cells, index) => mapRow(cells, index + span))
      Object.keys(this.filters).forEach((key) => {
        const picked = this.filters[key]
        if (!picked) return
        const index = Number(key)
        const allow = new Set(picked)
        body = body.filter((row) => allow.has(row.cells[index] || ''))
      })
      if (this.sortIndex >= 0 && this.sortDir) {
        const index = this.sortIndex
        const dir = this.sortDir
        const asNumber = (value) => {
          const text = String(value || '').replace(/,/g, '').trim()
          if (!/^-?\d+(\.\d+)?$/.test(text)) return null
          return Number(text)
        }
        body = body.slice().sort((a, b) => {
          const left = a.cells[index] || ''
          const right = b.cells[index] || ''
          const ln = asNumber(left)
          const rn = asNumber(right)
          if (ln != null && rn != null) return (ln - rn) * dir
          return String(left).localeCompare(String(right), 'zh') * dir
        })
      }
      return pinned.concat(body)
    },
    filteredCount() {
      return this.viewRows.length
    },
    filterChoices() {
      if (this.filterIndex < 0) return []
      const query = this.filterQuery.trim().toLowerCase()
      const values = new Set()
      this.fullGrid.slice(this.headerSpan).forEach((row) => values.add((row && row[this.filterIndex]) || ''))
      return [...values]
        .filter((value) => !query || String(value).toLowerCase().includes(query))
        .sort((a, b) => String(a).localeCompare(String(b), 'zh'))
        .slice(0, 300)
    }
  },
  mounted() {
    this.refreshVersions()
    this._closeFilter = () => {
      this.filterOpen = false
    }
    window.addEventListener('click', this._closeFilter)
  },
  beforeUnmount() {
    window.removeEventListener('click', this._closeFilter)
    window.removeEventListener('mousemove', this._onResizeMove)
    window.removeEventListener('mouseup', this._onResizeUp)
  },
  methods: {
    async focusVersion(data) {
      await this.refreshVersions()
      const found = (this.versions || []).find((item) =>
        (data && data.id && item.id === data.id) || (data && item.versionNo === data.versionNo)
      )
      if (!found) return
      this.currentId = found.id
      await this.loadVersion(found.id)
    },
    versionLabel(item) {
      const name = item.fileName ? ` ${item.fileName}` : ''
      const note = item.remark ? ` · ${item.remark}` : ''
      return `v${item.versionNo}${name}${note}`
    },
    async refreshVersions(selectId) {
      this.loading = true
      try {
        const list = await listDeliveryVersions(this.kind)
        this.versions = Array.isArray(list) ? list : []
        const next = selectId || this.currentId || (this.versions[0] && this.versions[0].id)
        if (next) {
          this.currentId = next
          await this.loadVersion(next)
        } else {
          this.currentId = null
          this.headers = []
          this.rows = []
          this.meta = {}
        }
      } catch (e) {
        ElMessage.error(e.message || '版本列表加载失败')
      } finally {
        this.loading = false
      }
    },
    async loadVersion(id) {
      if (!id) return
      try {
        const data = await getDeliveryVersion(this.kind, id)
        this.headers = data.headers || []
        this.rows = data.rows || []
        this.meta = data
        this.remark = data.remark || ''
        this.filters = {}
        this.sortIndex = -1
        this.sortDir = 0
        this.originRow = Number(data.originRow) || 0
        this.rowHeights = Array.isArray(data.rowHeights) ? data.rowHeights.slice() : []
        this.merges = Array.isArray(data.merges) ? data.merges : []
        this.styleMap = Array.isArray(data.styleMap) ? data.styleMap : []
        this.styleGrid = Array.isArray(data.styleGrid) ? data.styleGrid.map((id) => Number(id) || 0) : []
        this.rebuildMerges()
        this.rowHeight = (this.rowHeights && this.rowHeights[1]) || 36
        if (Array.isArray(data.colWidths) && data.colWidths.length === this.headers.length) {
          this.widths = data.colWidths.slice()
        } else {
          this.widths = this.measureWidths()
        }
      } catch (e) {
        ElMessage.error(e.message || '版本加载失败')
      }
    },
    async onFile(uploadFile) {
      const file = uploadFile && uploadFile.raw
      if (!file) return
      this.uploading = true
      try {
        const data = await importDeliveryExcel(this.kind, file, this.remark)
        ElMessage.success(`已生成 v${data.versionNo}`)
        this.remark = ''
        await this.focusVersion(data)
      } catch (e) {
        ElMessage.error(e.message || '上传失败')
      } finally {
        this.uploading = false
      }
    },
    async downloadOriginal() {
      if (!this.currentId) return
      const current = (this.versions || []).find((item) => item.id === this.currentId)
      if (current && current.hasOriginal === false) {
        ElMessage.warning('这个版本没有保存原文件')
        return
      }
      this.downloading = true
      try {
        const name = (this.meta && this.meta.fileName) || (current && current.fileName) || 'delivery.xlsx'
        await downloadDeliveryOriginal(this.kind, this.currentId, name)
      } catch (e) {
        ElMessage.error(e.message || '下载失败')
      } finally {
        this.downloading = false
      }
    },
    async removeVersion() {
      if (!this.currentId) return
      try {
        await ElMessageBox.confirm('删除后这个版本不能恢复。', '删除版本', { type: 'warning' })
      } catch (e) {
        return
      }
      try {
        await deleteDeliveryVersion(this.kind, this.currentId)
        this.currentId = null
        await this.refreshVersions()
        ElMessage.success('已删除')
      } catch (e) {
        ElMessage.error(e.message || '删除失败')
      }
    },
    openEditor() {
      this.editorRemark = ''
      this.editorOpen = true
    },
    async saveEditor() {
      const grid = this.$refs.sheetRef && this.$refs.sheetRef.readGrid()
      if (!grid || !grid.headers.length) {
        ElMessage.warning('没有读到表头')
        return
      }
      this.saving = true
      try {
        const data = await saveDeliveryGrid(this.kind, {
          remark: this.editorRemark,
          fileName: this.meta.fileName || '线上编辑',
          headers: grid.headers,
          rows: grid.rows,
          originRow: this.originRow,
          colWidths: this.widths,
          rowHeights: this.rowHeights,
          merges: this.merges,
          styleMap: this.styleMap,
          styleGrid: this.styleGrid
        })
        this.editorOpen = false
        ElMessage.success(`已另存为 v${data.versionNo}`)
        await this.focusVersion(data)
      } catch (e) {
        ElMessage.error(e.message || '保存失败')
      } finally {
        this.saving = false
      }
    },
    toggleSort(index) {
      if (this.sortIndex !== index) {
        this.sortIndex = index
        this.sortDir = 1
        return
      }
      this.sortDir = this.sortDir === 1 ? -1 : this.sortDir === -1 ? 0 : 1
      if (!this.sortDir) this.sortIndex = -1
    },
    sortMark(index) {
      if (this.sortIndex !== index || !this.sortDir) return ''
      return this.sortDir > 0 ? '↑' : '↓'
    },
    isFiltered(index) {
      return !!this.filters[index]
    },
    openFilter(index, event) {
      this.filterIndex = index
      this.filterQuery = ''
      const current = this.filters[index]
      const all = new Set()
      this.rows.forEach((row) => all.add(row[index] || ''))
      this.filterDraft = current ? current.slice() : [...all]
      const rect = event.currentTarget.getBoundingClientRect()
      this.filterPos = {
        x: Math.min(rect.left, window.innerWidth - 280),
        y: rect.bottom + 6
      }
      this.filterOpen = true
    },
    applyFilter() {
      const all = new Set()
      this.rows.forEach((row) => all.add(row[this.filterIndex] || ''))
      if (!this.filterDraft.length || this.filterDraft.length >= all.size) {
        const next = { ...this.filters }
        delete next[this.filterIndex]
        this.filters = next
      } else {
        this.filters = { ...this.filters, [this.filterIndex]: this.filterDraft.slice() }
      }
      this.filterOpen = false
    },
    clearFilter() {
      const next = { ...this.filters }
      delete next[this.filterIndex]
      this.filters = next
      this.filterOpen = false
    },
    rowLooksLikeData(cells) {
      let text = 0
      let numeric = 0
      ;(cells || []).forEach((value) => {
        const raw = String(value || '').trim()
        if (!raw) return
        const compact = raw.replace(/,/g, '').replace(/\s/g, '')
        if (/^-?\d+(\.\d+)?$/.test(compact)) numeric += 1
        else text += 1
      })
      return numeric >= 4 && numeric > text
    },
    cellStyle(row, cell) {
      const style = cell.cs > 1 ? {} : { ...this.colStyle(cell.c) }
      if (row._pin) style.top = row._top
      const look = this.lookOf(row._i, cell.c)
      if (look) Object.assign(style, look)
      if (row._pin && !style.background) style.background = '#fffdf8'
      return style
    },
    rebuildMerges() {
      const anchor = {}
      const skip = {}
      ;(this.merges || []).forEach((merge) => {
        const r = Number(merge.r) || 0
        const c = Number(merge.c) || 0
        const rs = Number(merge.rs) || 1
        const cs = Number(merge.cs) || 1
        anchor[`${r}:${c}`] = { r, c, rs, cs }
        for (let row = r; row < r + rs; row += 1) {
          for (let col = c; col < c + cs; col += 1) {
            if (row === r && col === c) continue
            skip[`${row}:${col}`] = true
          }
        }
      })
      this.mergeAnchor = anchor
      this.mergeSkip = skip
    },
    lineCells(row) {
      const gridRow = row._i
      const plain = this.sortDir || Object.keys(this.filters).length > 0
      const cells = []
      for (let c = 0; c < this.headers.length; c += 1) {
        if (!plain && this.mergeSkip[`${gridRow}:${c}`]) continue
        const merge = !plain && this.mergeAnchor[`${gridRow}:${c}`]
        cells.push({
          c,
          text: (row.cells && row.cells[c]) || '',
          rs: merge ? merge.rs : 1,
          cs: merge ? merge.cs : 1
        })
      }
      return cells
    },
    lookOf(rowIndex, colIndex) {
      const width = this.headers.length
      const slot = rowIndex * width + colIndex
      const id = this.styleGrid[slot]
      const source = id ? this.styleMap[id - 1] : null
      if (!source) return null
      const look = {}
      if (source.bg) look.background = source.bg
      if (source.color) look.color = source.color
      if (source.bold) look.fontWeight = 700
      if (source.size) look.fontSize = `${source.size}px`
      if (source.font) look.fontFamily = `${source.font}, "Microsoft YaHei", sans-serif`
      if (source.align) look.textAlign = source.align
      return look
    },
    colStyle(index) {
      const width = `${this.widths[index] || 120}px`
      return { width, minWidth: width, maxWidth: width }
    },
    textWidth(text) {
      const value = String(text || '')
      let units = 0
      for (const ch of value) units += ch.charCodeAt(0) > 255 ? 2 : 1
      return units
    },
    measureWidths() {
      const sample = this.rows.slice(0, 40)
      return this.headers.map((header, index) => {
        let longest = this.textWidth(header)
        sample.forEach((row) => {
          longest = Math.max(longest, this.textWidth(row && row[index]))
        })
        return Math.min(360, Math.max(96, longest * 8 + 28))
      })
    },
    fitColumn(index) {
      const next = this.widths.slice()
      let longest = this.textWidth(this.headers[index])
      this.rows.slice(0, 80).forEach((row) => {
        longest = Math.max(longest, this.textWidth(row && row[index]))
      })
      next[index] = Math.min(480, Math.max(96, longest * 8 + 28))
      this.widths = next
    },
    startResize(index, event) {
      this._resize = { index, x: event.clientX, width: this.widths[index] || 120 }
      document.body.classList.add('dr-resizing')
      this._onResizeMove = (ev) => {
        if (!this._resize) return
        const width = Math.max(72, this._resize.width + ev.clientX - this._resize.x)
        const next = this.widths.slice()
        next[this._resize.index] = width
        this.widths = next
      }
      this._onResizeUp = () => {
        window.removeEventListener('mousemove', this._onResizeMove)
        window.removeEventListener('mouseup', this._onResizeUp)
        document.body.classList.remove('dr-resizing')
        this._resize = null
      }
      window.addEventListener('mousemove', this._onResizeMove)
      window.addEventListener('mouseup', this._onResizeUp)
    },
    startRowResize(event) {
      this._rowResize = { y: event.clientY, height: this.rowHeight }
      document.body.classList.add('dr-resizing-row')
      this._onRowMove = (ev) => {
        if (!this._rowResize) return
        this.rowHeight = Math.max(28, Math.min(160, this._rowResize.height + ev.clientY - this._rowResize.y))
        if (this.rowHeights.length) {
          const height = this.rowHeight
          this.rowHeights = this.rowHeights.map(() => height)
        }
      }
      this._onRowUp = () => {
        window.removeEventListener('mousemove', this._onRowMove)
        window.removeEventListener('mouseup', this._onRowUp)
        document.body.classList.remove('dr-resizing-row')
        this._rowResize = null
      }
      window.addEventListener('mousemove', this._onRowMove)
      window.addEventListener('mouseup', this._onRowUp)
    }
  }
}
</script>

<style scoped>
.dr-page {
  height: 100vh;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  padding: 18px 20px 16px;
  overflow: hidden;
}

.dr-bar {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: center;
  margin-bottom: 14px;
  flex-shrink: 0;
}

.dr-bar h1 {
  margin: 0;
  font-size: 22px;
  font-weight: 600;
  letter-spacing: 0.02em;
  color: var(--paper-text);
  white-space: nowrap;
}

.dr-tools {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
  justify-content: flex-end;
}

.dr-version {
  width: 260px;
}

.dr-remark {
  width: 140px;
}

.dr-btn {
  appearance: none;
  border: none;
  border-radius: 10px;
  padding: 8px 16px;
  font-family: var(--paper-font);
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  line-height: 1.2;
}

.dr-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.dr-btn--primary {
  background: var(--paper-primary-gradient);
  color: #fffdf8;
  box-shadow: var(--paper-shadow-primary);
}

.dr-btn--primary:hover:not(:disabled) {
  filter: brightness(1.03);
}

.dr-btn--ghost {
  background: var(--paper-surface);
  color: var(--paper-primary-strong);
  border: 1px solid var(--paper-border);
}

.dr-btn--ghost:hover:not(:disabled) {
  background: var(--paper-primary-soft);
}

.dr-btn--quiet {
  background: transparent;
  color: var(--paper-text-tertiary);
}

.dr-btn--quiet:hover:not(:disabled) {
  color: #9a4a3a;
}

.dr-sheet {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: var(--paper-surface);
  border: 1px solid var(--paper-border);
  border-radius: 14px;
  box-shadow: var(--paper-shadow);
}

table {
  table-layout: fixed;
  border-collapse: separate;
  border-spacing: 0;
  width: max-content;
  min-width: 100%;
  font-size: 13px;
}

th,
td {
  border-bottom: 1px solid #efe6d8;
  border-right: 1px solid #efe6d8;
  padding: 0 6px;
  text-align: left;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  box-sizing: border-box;
  font-size: 12px;
}

td {
  background: #fffdf8;
}

tbody tr:hover td {
  outline: 1px solid #e0d2bc;
  outline-offset: -1px;
}

th {
  position: sticky;
  top: 0;
  z-index: 4;
  background: #f3eadc;
  font-weight: 600;
}

.dr-ruler th {
  height: 22px;
  padding: 0;
  background: #faf6ee;
}

tr.is-pin td {
  position: sticky;
  z-index: 2;
}

tr.is-pin td.dr-index {
  z-index: 3;
}

.dr-index {
  width: 56px;
  min-width: 56px;
  max-width: 56px;
  text-align: right;
  color: var(--paper-text-tertiary);
  background: #f7f1e6;
  position: sticky;
  left: 0;
  z-index: 1;
}

th.dr-index {
  z-index: 5;
  background: #f3eadc;
}

.dr-th {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 2px;
  min-width: 0;
  height: 22px;
  padding-right: 6px;
  opacity: 0;
}

th:hover .dr-th,
th:focus-within .dr-th,
.dr-th:has(.is-on) {
  opacity: 1;
}

.dr-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 18px;
  padding: 0;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: #b0a696;
  cursor: pointer;
}

.dr-icon svg {
  width: 12px;
  height: 12px;
  fill: currentColor;
}

.dr-icon.is-on,
.dr-icon:hover {
  color: var(--paper-primary-strong);
  background: var(--paper-primary-soft);
}

.dr-resize {
  position: absolute;
  top: 0;
  right: -4px;
  z-index: 4;
  width: 10px;
  height: 100%;
  cursor: col-resize;
}

.dr-row-resize {
  position: absolute;
  left: 0;
  right: 0;
  bottom: -3px;
  z-index: 4;
  height: 8px;
  cursor: row-resize;
}

.dr-none {
  text-align: center;
  color: var(--paper-text-tertiary);
  padding: 28px 10px;
  max-width: none;
}

.dr-empty {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 16px;
  color: var(--paper-text-secondary);
  background: var(--paper-surface);
  border: 1px solid var(--paper-border);
  border-radius: 14px;
  box-shadow: var(--paper-shadow);
}

.dr-empty p {
  margin: 0;
  font-size: 15px;
}

.dr-filter-panel {
  position: fixed;
  z-index: 30;
  width: 240px;
  padding: 12px;
  background: var(--paper-surface);
  border: 1px solid var(--paper-border);
  border-radius: 12px;
  box-shadow: var(--paper-shadow);
}

.dr-filter-list {
  max-height: 240px;
  overflow: auto;
  margin: 8px 0;
}

.dr-filter-list label {
  display: flex;
  gap: 6px;
  align-items: center;
  padding: 3px 2px;
  font-size: 13px;
}

.dr-filter-list span {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dr-filter-actions {
  display: flex;
  justify-content: flex-end;
  gap: 6px;
}

.dr-filter-actions button {
  border: 1px solid var(--paper-border);
  background: var(--paper-surface);
  border-radius: 8px;
  padding: 4px 10px;
  cursor: pointer;
  color: var(--paper-text-secondary);
  font-family: var(--paper-font);
}

.dr-filter-actions .is-primary {
  background: var(--paper-primary);
  color: #fffdf8;
  border-color: var(--paper-primary);
}

.dr-editor-tip {
  margin: 0 0 8px;
  color: #5d6e7a;
  font-size: 13px;
}

.dr-editor-remark {
  width: 240px;
  margin-right: 8px;
}

.dr-page :deep(.el-input__wrapper),
.dr-page :deep(.el-select__wrapper) {
  min-height: 36px;
  height: 36px;
  border-radius: 10px;
  background: var(--paper-input-bg);
  box-shadow: 0 0 0 1px var(--paper-border) inset;
}

.dr-page :deep(.el-input__wrapper.is-focus),
.dr-page :deep(.el-select__wrapper.is-focused) {
  box-shadow: 0 0 0 1px var(--paper-primary) inset, 0 0 0 3px var(--paper-primary-soft);
}

.dr-page :deep(.el-button--primary) {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
}

@media (max-width: 860px) {
  .dr-bar {
    flex-direction: column;
    align-items: stretch;
  }

  .dr-tools {
    justify-content: flex-start;
  }

  .dr-version,
  .dr-remark {
    width: 100%;
  }
}
</style>

<style>
html,
body,
#app {
  height: 100%;
  margin: 0;
  background: #f5f0e6;
}

body.dr-resizing,
body.dr-resizing * {
  cursor: col-resize !important;
  user-select: none !important;
}

body.dr-resizing-row,
body.dr-resizing-row * {
  cursor: row-resize !important;
  user-select: none !important;
}
</style>
