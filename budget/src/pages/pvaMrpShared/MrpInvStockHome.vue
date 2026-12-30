<template>
  <MrpPageChrome
    title="库存与在途"
    crumb="基础参数"
    desc="按 RD 物料库存数据模板合并。SAP、MES禁用、库位归属用系统已有数据；临时料号库存、临时料号PO、PIC OPO 在本页上传。"
    :backend-ok="backendOk"
    :updated-at="updatedAt"
  >
    <template #header-extra>
      <el-button size="small" @click="rulesOpen = true">规则说明</el-button>
    </template>
    <template #alert>
      <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable style="margin-bottom: 12px" @close="lastError = ''" />
    </template>
    <template #filters>
      <div class="inv-uploads">
        <div v-for="slot in slots" :key="slot.kind" class="inv-upload">
          <div class="inv-upload__text">
            <b>{{ slot.title }}</b>
            <span>{{ slot.rows }} 行 · {{ slot.meta }}</span>
          </div>
          <FeishuUploadGate :label="'上传 ' + slot.title">
            <el-button type="primary" size="small" :loading="slot.loading" @click="pick(slot)">上传</el-button>
          </FeishuUploadGate>
          <el-button size="small" :disabled="!slot.rows" @click="openPreview(slot)">查看</el-button>
          <input :ref="'file_' + slot.kind" class="inv-file" type="file" accept=".xlsx,.xlsm,.xls" @change="onFile($event, slot)" />
        </div>
      </div>
      <div class="wb-filter__row" @keydown.enter.prevent="search">
        <div class="wb-field wb-field--grow">
          <label>料号</label>
          <el-input v-model="materialNo" clearable placeholder="模糊搜索" />
        </div>
        <span class="wb-filter__spacer" />
        <div class="wb-filter__actions">
          <el-button type="primary" :loading="loading" @click="search">查询</el-button>
          <el-button :loading="exporting" @click="exportExcel">导出 Excel</el-button>
        </div>
      </div>
    </template>
    <template #kpis>
      <div class="wb-stat"><span class="wb-stat__k">SAP 版本</span><span class="wb-stat__v">{{ source.sapVersion || '—' }}</span></div>
      <div class="wb-stat"><span class="wb-stat__k">结果行数</span><span class="wb-stat__v">{{ total }}</span></div>
      <div class="wb-stat"><span class="wb-stat__k">MES 禁用</span><span class="wb-stat__v">{{ status.mes || 0 }}<span class="wb-stat__suffix">行</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">库位归属</span><span class="wb-stat__v">{{ status.location || 0 }}<span class="wb-stat__suffix">行</span></span></div>
    </template>
    <template #table-bar>
      <span>共 {{ filteredRows.length }} 行 · 点列标题旁漏斗筛选，显示与导出均按库存数据模板</span>
      <span class="inv-fold">
        <button type="button" class="inv-fold__btn" @click="toggleGroup('mfgSite')">{{ collapsed.mfgSite ? '+' : '−' }} MFG厂区</button>
        <button type="button" class="inv-fold__btn" @click="toggleGroup('whMid')">{{ collapsed.whMid ? '+' : '−' }} 仓库中段</button>
        <button type="button" class="inv-fold__btn" @click="toggleGroup('whOut')">{{ collapsed.whOut ? '+' : '−' }} 中转外协</button>
        <el-button v-if="hasColumnFilters" link type="primary" size="small" @click="clearColumnFilters">清除筛选</el-button>
      </span>
    </template>

    <div class="inv-sheet" v-loading="loading">
      <table class="inv-grid">
        <thead>
          <tr>
            <th
              v-for="(cell, idx) in headerRow1"
              :key="'r1-' + cell.key"
              :colspan="cell.span"
              :class="['tone-head-' + cell.tone, { 'is-sticky': cell.sticky, 'is-edge-right': idx === headerRow1.length - 1, 'has-fill': cell.filled }]"
            >
              <button
                v-if="cell.collapseGroup"
                type="button"
                class="inv-fold__btn"
                @click="toggleGroup(cell.collapseGroup)"
              >{{ collapsed[cell.collapseGroup] ? '+' : '−' }}</button>
              {{ cell.text }}
            </th>
          </tr>
          <tr>
            <th
              v-for="col in columns"
              v-show="isColVisible(col)"
              :key="'r2-' + col.key"
              :class="['tone-head-' + (col.tone || 'mfg'), { 'is-sticky': col.key === 'materialNo', 'is-edge-right': col.key === lastVisibleKey, 'has-fill': isHeadBand(col) }]"
            >{{ col.row2 }}</th>
          </tr>
          <tr>
            <th
              v-for="col in columns"
              v-show="isColVisible(col)"
              :key="'r3-' + col.key"
              :class="['tone-head-' + (col.tone || 'mfg'), { 'is-sticky': col.key === 'materialNo', 'is-edge-right': col.key === lastVisibleKey, 'has-fill': isHeadBand(col) }]"
            >{{ col.row3 }}</th>
          </tr>
          <tr>
            <th
              v-for="col in columns"
              v-show="isColVisible(col)"
              :key="'r4-' + col.key"
              :class="['tone-' + col.tone, 'is-name', { 'is-sticky': col.key === 'materialNo' }]"
            >
              <PvaColumnHeaderFilter
                :column-field="col.key"
                :label="col.row4 || col.header"
                :filter-keys="columnFilterKeysMap[col.key] || []"
                :selected-values="columnFilterSelection(col.key)"
                @filter-commit="onColumnFilterCommit"
              />
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="row in pageRows" :key="row.materialNo">
            <td
              v-for="col in columns"
              v-show="isColVisible(col)"
              :key="row.materialNo + col.key"
              :class="{ 'is-sticky': col.key === 'materialNo', 'is-num': isNumericCell(row[col.key], col.key) }"
              :title="exactCell(row[col.key], col.key)"
              @click="toggleExact(row, col)"
            >
              {{ displayCell(row, col) }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <template #footer>
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="filteredRows.length"
        :page-size="size"
        :page-sizes="[50, 100, 200]"
        :current-page="page"
        @current-change="onPage"
        @size-change="onSize"
      />
    </template>

    <el-dialog v-model="previewOpen" :title="previewTitle" width="92%" destroy-on-close>
      <el-table :data="previewRows" border stripe height="480" size="small" v-loading="previewLoading" class="inv-table mrp-data-table">
        <el-table-column v-for="col in previewCols" :key="col" :prop="col" :label="col" min-width="120" show-overflow-tooltip />
      </el-table>
      <div class="inv-pager">
        <el-pagination
          background
          layout="total, prev, pager, next"
          :total="previewTotal"
          :page-size="previewSize"
          :current-page="previewPage"
          @current-change="onPreviewPage"
        />
      </div>
    </el-dialog>

    <el-dialog v-model="rulesOpen" title="库存查询规则" width="720px">
      <p class="inv-rules-ver">规则更新日期 {{ rulesUpdated }}</p>
      <section v-for="sec in rules" :key="sec.id" class="inv-rules">
        <h3>{{ sec.title }}</h3>
        <p v-for="(line, i) in sec.body" :key="i" v-html="line" />
      </section>
    </el-dialog>
  </MrpPageChrome>
</template>

<script>
import { ElMessage } from 'element-plus'
import MrpPageChrome from './MrpPageChrome.vue'
import FeishuUploadGate from '../pvaShared/FeishuUploadGate.vue'
import PvaColumnHeaderFilter from '../pvaShared/PvaColumnHeaderFilter.vue'
import {
  applyPvaColumnFilters,
  attachRowFilterKeys,
  buildColumnFilterKeysMap,
  pruneColumnFilters
} from '../pvaShared/pvaEditColumnFilter'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../utils/feishuInAppBrowser'
import {
  fetchMrpInvQuery,
  fetchMrpInvStatus,
  fetchMrpInvPreview,
  uploadMrpInv,
  exportMrpInv,
  saveMrpInvBlob
} from './mrpInvApi'
import { mrpInvRulesSections, MRP_INV_RULES_UPDATED } from './mrpInvRules'
import './mrpWorkbench.css'

const SLOT_META = {
  tempStock: { title: '临时料号库存' },
  tempPo: { title: '临时料号PO' },
  picOpo: { title: 'PIC OPO' }
}

export default {
  name: 'MrpInvStockHome',
  components: { MrpPageChrome, FeishuUploadGate, PvaColumnHeaderFilter },
  data() {
    return {
      backendOk: false,
      lastError: '',
      loading: false,
      exporting: false,
      materialNo: '',
      page: 1,
      size: 50,
      total: 0,
      rows: [],
      columns: [],
      source: {},
      status: {},
      updatedAt: '',
      rulesOpen: false,
      rules: mrpInvRulesSections,
      rulesUpdated: MRP_INV_RULES_UPDATED,
      slots: [
        { kind: 'tempStock', loading: false, rows: 0, meta: '尚未上传', ...SLOT_META.tempStock },
        { kind: 'tempPo', loading: false, rows: 0, meta: '尚未上传', ...SLOT_META.tempPo },
        { kind: 'picOpo', loading: false, rows: 0, meta: '尚未上传', ...SLOT_META.picOpo }
      ],
      previewOpen: false,
      previewKind: '',
      previewTitle: '',
      previewRows: [],
      previewCols: [],
      previewTotal: 0,
      previewPage: 1,
      previewSize: 50,
      previewLoading: false,
      allRows: [],
      columnFilters: {},
      collapsed: { mfgSite: true, whMid: false, whOut: true },
      exactKey: ''
    }
  },
  computed: {
    visibleColumns() {
      return this.columns.filter((col) => !col.collapseGroup || !this.collapsed[col.collapseGroup])
    },
    lastVisibleKey() {
      const cols = this.visibleColumns
      return cols.length ? cols[cols.length - 1].key : ''
    },
    headerRow1() {
      const cells = []
      let cur = null
      for (const col of this.visibleColumns) {
        const text = col.row1 || ''
        if (cur && cur.text === text && text) {
          cur.span += 1
          continue
        }
        cur = {
          key: col.key,
          text,
          span: 1,
          tone: col.tone || 'mfg',
          sticky: col.key === 'materialNo',
          collapseGroup: col.collapseGroup || '',
          filled: this.isHeadBand(col)
        }
        cells.push(cur)
      }
      return cells
    },
    keywordFilteredRows() {
      const kw = String(this.materialNo || '').trim().toUpperCase()
      if (!kw) return this.allRows
      return this.allRows.filter((row) => String(row.materialNo || '').toUpperCase().includes(kw))
    },
    filteredRows() {
      return applyPvaColumnFilters(this.keywordFilteredRows, this.columnFilters)
    },
    columnFilterKeysMap() {
      const fields = this.columns.map((col) => col.key)
      return buildColumnFilterKeysMap(this.keywordFilteredRows, this.columnFilters, fields)
    },
    hasColumnFilters() {
      return Object.keys(this.columnFilters).length > 0
    },
    pageRows() {
      const from = (this.page - 1) * this.size
      return this.filteredRows.slice(from, from + this.size)
    }
  },
  mounted() {
    this.reloadStatus()
    this.load()
  },
  methods: {
    leafLabel(col) {
      if (col.storage) return `${col.plant}/${col.storage}`
      return col.row4 || col.header
    },
    isNumericCell(v, key) {
      if (key === 'materialNo' || key === 'rdPnCheck') return false
      if (v == null || v === '') return false
      return Number.isFinite(Number(v))
    },
    withThousands(text) {
      const raw = String(text)
      const neg = raw.startsWith('-')
      const body = neg ? raw.slice(1) : raw
      const parts = body.split('.')
      parts[0] = parts[0].replace(/\B(?=(\d{3})+(?!\d))/g, ',')
      return (neg ? '-' : '') + parts.join('.')
    },
    exactCell(v, key) {
      if (key === 'materialNo' || key === 'rdPnCheck') return v || ''
      if (v == null || v === '') return ''
      const n = Number(v)
      if (!Number.isFinite(n)) return String(v)
      if (n === 0) return '0'
      return this.withThousands(String(n))
    },
    formatCell(v, key) {
      if (!this.isNumericCell(v, key)) {
        if (key === 'materialNo' || key === 'rdPnCheck') return v || ''
        return v == null || v === '' ? '' : v
      }
      const n = Number(v)
      if (n === 0) return '0'
      return this.withThousands(String(Math.round(n)))
    },
    displayCell(row, col) {
      const id = row.materialNo + ':' + col.key
      if (this.exactKey === id) return this.exactCell(row[col.key], col.key)
      return this.formatCell(row[col.key], col.key)
    },
    toggleExact(row, col) {
      if (!this.isNumericCell(row[col.key], col.key)) return
      const id = row.materialNo + ':' + col.key
      this.exactKey = this.exactKey === id ? '' : id
    },
    async reloadStatus() {
      try {
        this.status = await fetchMrpInvStatus()
        this.slots.forEach((slot) => {
          const info = this.status[slot.kind] || {}
          slot.rows = info.rows || 0
          slot.meta = info.source_file
            ? [info.source_file, info.upload_user].filter(Boolean).join(' · ')
            : (slot.rows ? `${slot.rows} 行` : '尚未上传')
        })
      } catch (e) {
        this.lastError = e.message || '读取上传状态失败'
      }
    },
    async load() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await fetchMrpInvQuery({
          page: 1,
          size: 20000
        })
        this.backendOk = true
        this.allRows = data.rows || []
        this.rows = this.allRows
        this.columns = data.columns || []
        this.total = data.total || 0
        this.source = data.source || {}
        this.updatedAt = data.sapVersion ? `SAP ${data.sapVersion}` : ''
        const fields = this.columns.map((col) => col.key)
        this.allRows.forEach((row) => attachRowFilterKeys(row, fields))
      } catch (e) {
        this.backendOk = false
        this.lastError = e.message || '查询失败'
      } finally {
        this.loading = false
      }
    },
    search() {
      this.page = 1
    },
    columnFilterSelection(field) {
      if (!this.columnFilters || !Object.prototype.hasOwnProperty.call(this.columnFilters, field)) {
        return null
      }
      return this.columnFilters[field]
    },
    onColumnFilterCommit({ field, values }) {
      const next = { ...this.columnFilters }
      if (values == null) {
        delete next[field]
      } else {
        next[field] = values
      }
      this.columnFilters = pruneColumnFilters(this.keywordFilteredRows, next)
      this.page = 1
    },
    clearColumnFilters() {
      this.columnFilters = {}
      this.page = 1
    },
    onPage(page) {
      this.page = page
    },
    onSize(size) {
      this.size = size
      this.page = 1
    },
    isColVisible(col) {
      return !col.collapseGroup || !this.collapsed[col.collapseGroup]
    },
    isHeadBand(col) {
      return col && col.group !== '基础' && col.group !== '汇总'
    },
    toggleGroup(name) {
      this.collapsed = { ...this.collapsed, [name]: !this.collapsed[name] }
    },
    pick(slot) {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      const el = this.$refs['file_' + slot.kind]
      const input = Array.isArray(el) ? el[0] : el
      if (!input) return
      input.value = ''
      input.click()
    },
    async onFile(evt, slot) {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      const file = evt?.target?.files?.[0]
      if (!file) return
      slot.loading = true
      this.lastError = ''
      try {
        const res = await uploadMrpInv(file, slot.kind)
        ElMessage.success(`${slot.title} 已写入 ${res.rows} 行`)
        await this.reloadStatus()
        await this.load()
      } catch (e) {
        this.lastError = e.message || '上传失败'
      } finally {
        slot.loading = false
      }
    },
    async openPreview(slot) {
      this.previewKind = slot.kind
      this.previewTitle = slot.title
      this.previewPage = 1
      this.previewOpen = true
      await this.loadPreview()
    },
    async onPreviewPage(page) {
      this.previewPage = page
      await this.loadPreview()
    },
    async loadPreview() {
      this.previewLoading = true
      try {
        const data = await fetchMrpInvPreview(this.previewKind, this.previewPage, this.previewSize)
        this.previewRows = data.rows || []
        this.previewTotal = data.total || 0
        this.previewCols = this.previewRows[0]
          ? Object.keys(this.previewRows[0]).filter((k) => k !== 'id')
          : []
      } catch (e) {
        this.lastError = e.message || '预览失败'
      } finally {
        this.previewLoading = false
      }
    },
    async exportExcel() {
      this.exporting = true
      try {
        const blob = await exportMrpInv(this.materialNo)
        saveMrpInvBlob(blob, `RD物料库存_${new Date().toISOString().slice(0, 10).replace(/-/g, '')}.xlsx`)
        ElMessage.success('已导出')
      } catch (e) {
        this.lastError = e.message || '导出失败'
      } finally {
        this.exporting = false
      }
    }
  }
}
</script>

<style scoped>
.inv-uploads { display: flex; flex-wrap: wrap; justify-content: center; gap: 8px; margin-bottom: 10px; }
.inv-upload { display: flex; align-items: center; justify-content: center; gap: 8px; padding: 8px 10px; background: #f7f9fc; border: 1px solid #e9edf3; border-radius: 6px; }
.inv-upload__text { display: flex; flex-direction: column; align-items: center; min-width: 160px; text-align: center; }
.inv-upload__text span { color: #778397; font-size: 12px; }
.inv-file { display: none; }
.inv-table { width: 100%; flex: 1; }
.inv-pager { display: flex; justify-content: center; margin-top: 12px; }
.inv-rules-ver { color: #778397; margin: 0 0 12px; text-align: center; }
.inv-rules { margin-bottom: 14px; }
.inv-rules h3 { margin: 0 0 6px; font-size: 14px; }
.inv-rules p { margin: 0 0 4px; line-height: 1.55; color: #3d4756; }
.inv-table :deep(th.el-table__cell) {
  background: #a8c8e8 !important;
  color: #12304f;
  font-weight: 600;
  text-align: center;
}
.inv-table :deep(th.el-table__cell .cell),
.inv-table :deep(td.el-table__cell .cell) {
  text-align: center;
  justify-content: center;
}
.inv-table :deep(td.el-table__cell) {
  text-align: center;
}
.inv-fold { display: inline-flex; gap: 6px; margin-left: 12px; }
.inv-fold__btn { border: 1px solid #7fa8d4; background: #fff; color: #12304f; border-radius: 4px; padding: 0 6px; cursor: pointer; line-height: 20px; }
.inv-sheet { width: 100%; height: 100%; overflow: auto; }
.inv-grid { border-collapse: separate; border-spacing: 0; min-width: 100%; font-size: 12px; }
.inv-grid th, .inv-grid td { border: 1px solid #c5d4e4; text-align: center; vertical-align: middle; padding: 4px 6px; white-space: nowrap; }
.inv-grid thead th { position: sticky; z-index: 2; font-weight: 600; }
.inv-grid thead tr:nth-child(1) th,
.inv-grid thead tr:nth-child(2) th,
.inv-grid thead tr:nth-child(3) th {
  background: #fff;
  color: #1f2d3d;
  border: none;
}
.inv-grid thead tr:nth-child(1) th { border-top: 1px solid #c5d4e4; }
.inv-grid thead tr:nth-child(1) th:first-child,
.inv-grid thead tr:nth-child(2) th.is-sticky,
.inv-grid thead tr:nth-child(3) th.is-sticky { border-left: 1px solid #c5d4e4; }
.inv-grid thead tr:nth-child(1) th.is-edge-right,
.inv-grid thead tr:nth-child(2) th.is-edge-right,
.inv-grid thead tr:nth-child(3) th.is-edge-right { border-right: 1px solid #c5d4e4; }
.inv-grid thead tr:nth-child(1) th.has-fill,
.inv-grid thead tr:nth-child(2) th.has-fill,
.inv-grid thead tr:nth-child(3) th.has-fill {
  border: 1px solid #c5d4e4;
}
.inv-grid thead th.tone-head-site.has-fill { background: #e2efda; }
.inv-grid thead th.tone-head-wh.has-fill { background: #d9d9d9; }
.inv-grid thead th.tone-head-mfg.has-fill { background: #ddebf7; }
.inv-grid thead th.tone-head-rd.has-fill,
.inv-grid thead th.tone-head-block.has-fill,
.inv-grid thead th.tone-head-yellow.has-fill { background: #e2efda; }
.inv-grid thead tr:nth-child(1) th { top: 0; }
.inv-grid thead tr:nth-child(2) th { top: 28px; }
.inv-grid thead tr:nth-child(3) th { top: 56px; }
.inv-grid thead tr:nth-child(4) th { top: 84px; }
.inv-grid .is-sticky { position: sticky; left: 0; z-index: 3; }
.inv-grid thead .is-sticky { z-index: 4; }
.inv-grid .is-name { min-width: 108px; height: 44px; white-space: normal; }
.inv-grid .is-name :deep(.pva-th-with-filter) { justify-content: center; }
.inv-grid .is-name :deep(.pva-th-label) { text-align: center; white-space: normal; }
.inv-grid .is-name :deep(.pva-th-filter-trigger) { color: currentColor; opacity: 0.72; }
.inv-grid .is-name :deep(.pva-th-filter-trigger:hover),
.inv-grid .is-name :deep(.pva-th-filter-trigger.is-active) { opacity: 1; background: rgba(255, 255, 255, 0.35); }
.tone-mfg { background: #bdd7ee; color: #000; }
.tone-rd { background: #70ad47; color: #ff0; }
.tone-opr, .tone-pic { background: #00b0f0; color: #ff0; }
.tone-pix { background: #2e75b6; color: #ff0; }
.tone-yellow { background: #ffff00; color: #000; }
.tone-block { background: #c6e0b4; color: #f00; }
.tone-site { background: #fff2cc; color: #f00; }
.tone-wh, .tone-gray { background: #d9d9d9; color: #f00; }
.inv-grid tbody td { background: #fff; }
.inv-grid tbody tr:nth-child(even) td { background: #fcfcfd; }
.inv-grid tbody td.is-num { cursor: pointer; }
</style>
