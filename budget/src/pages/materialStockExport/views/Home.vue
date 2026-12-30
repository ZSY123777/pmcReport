<template>
  <div class="ops-page msx-page" :class="{ 'is-embed': embedMode }">
    <header class="ops-header">
      <div class="ops-header__title">
        <h1>材料库存导出</h1>
      </div>
      <div class="ops-header__actions">
        <el-select
          v-model="selectedDate"
          placeholder="导入日期分区"
          filterable
          size="small"
          class="msx-date-select"
          @change="onDateChange"
        >
          <el-option
            v-for="d in dates"
            :key="d.dataDate"
            :label="dateLabel(d)"
            :value="d.dataDate"
          />
        </el-select>
        <el-button size="small" :loading="loading" @click="reloadAll">刷新</el-button>
        <el-button type="primary" size="small" @click="importVisible = true">上传导入</el-button>
      </div>
    </header>

    <main class="ops-main ops-main--stack">
      <section v-if="!dates.length && !bootstrapping" class="ops-panel">
        <div class="ops-panel__body">
          <p class="msx-empty-tip">尚无数据。请「上传导入」FLUX 的 zip/xlsx（前端只传二进制，解析落库在后端；导入日期=解析开始日）。</p>
        </div>
      </section>

      <section class="ops-panel msx-query-panel">
        <div class="ops-panel__head">
          <h2>查询</h2>
        </div>
        <div class="ops-panel__body msx-filter-body">
          <div class="ops-filter msx-filter">
            <el-input
              v-model="filters.materialNo"
              clearable
              size="small"
              placeholder="料号（可多个）"
              style="width: 200px"
              @keyup.enter="search"
            />
            <el-input
              v-model="filters.po"
              clearable
              size="small"
              placeholder="PO（可多个）"
              style="width: 180px"
              @keyup.enter="search"
            />
            <el-input v-model="filters.sn" clearable size="small" placeholder="SN / 母SN" style="width: 140px" @keyup.enter="search" />
            <el-input v-model="filters.location" clearable size="small" placeholder="储位" style="width: 120px" @keyup.enter="search" />
            <el-input v-model="filters.supplier" clearable size="small" placeholder="供应商" style="width: 120px" @keyup.enter="search" />
            <el-input v-model="filters.qualityStatus" clearable size="small" placeholder="质量状态" style="width: 96px" @keyup.enter="search" />
            <el-select
              v-model="filters.receivingPlants"
              multiple
              collapse-tags
              collapse-tags-tooltip
              clearable
              size="small"
              placeholder="收料厂区"
              style="width: 168px"
            >
              <el-option v-for="p in plantOptions" :key="'r-' + p" :label="p" :value="p" />
            </el-select>
            <el-select
              v-model="filters.currentPlants"
              multiple
              collapse-tags
              collapse-tags-tooltip
              clearable
              size="small"
              placeholder="当前厂区"
              style="width: 168px"
            >
              <el-option v-for="p in plantOptions" :key="'c-' + p" :label="p" :value="p" />
            </el-select>
            <el-input v-model="filters.productName" clearable size="small" placeholder="品名" style="width: 110px" @keyup.enter="search" />
            <el-input v-model="filters.category" clearable size="small" placeholder="品类" style="width: 96px" @keyup.enter="search" />
          </div>
          <div class="msx-action-row">
            <el-button type="primary" size="small" @click="search">查询</el-button>
            <el-button size="small" @click="resetFilters">重置</el-button>
            <el-button
              type="danger"
              plain
              size="small"
              :loading="exportingAll"
              :disabled="!selectedDate"
              @click="exportAll"
            >
              全量导出
            </el-button>
            <el-button
              type="primary"
              plain
              size="small"
              :loading="exportingFiltered"
              :disabled="!selectedDate || !total"
              @click="exportFiltered"
            >
              导出筛选结果
            </el-button>
          </div>
        </div>
      </section>

      <section class="ops-panel msx-table-panel msx-page__table-wrap">
        <div class="ops-panel__body msx-table-body">
          <el-table
            ref="table"
            v-loading="loading"
            :data="rows"
            border
            stripe
            size="small"
            height="100%"
            class="msx-table"
            empty-text="暂无数据"
            highlight-current-row
            :header-cell-style="headerCellStyle"
          >
            <!-- 列顺序与 xlsx 表头一致；仅料号冻结 -->
            <el-table-column prop="receivingPlant" label="收料厂区" width="96" show-overflow-tooltip />
            <el-table-column prop="currentPlant" label="当前厂区" width="96" show-overflow-tooltip />
            <el-table-column prop="area" label="区域" width="120" show-overflow-tooltip />
            <el-table-column prop="po" label="PO" width="120" show-overflow-tooltip />
            <el-table-column prop="materialNo" label="料号" width="128" fixed show-overflow-tooltip>
              <template #default="{ row }">
                <span class="msx-strong">{{ row.materialNo || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="sn" label="SN" width="150" show-overflow-tooltip />
            <el-table-column prop="parentSn" label="母SN" width="140" show-overflow-tooltip />
            <el-table-column prop="location" label="储位" width="110" show-overflow-tooltip />
            <el-table-column prop="containerNo" label="容器号" width="120" show-overflow-tooltip />
            <el-table-column prop="supplier" label="供应商" width="100" show-overflow-tooltip />
            <el-table-column prop="supplierDesc" label="供应商描述" min-width="180" show-overflow-tooltip />
            <el-table-column prop="version" label="版本" width="72" show-overflow-tooltip />
            <el-table-column prop="productName" label="品名" width="130" show-overflow-tooltip />
            <el-table-column prop="spec" label="规格" min-width="200" show-overflow-tooltip />
            <el-table-column prop="category" label="品类" width="100" show-overflow-tooltip />
            <el-table-column prop="lineNum" label="LineNum" width="80" show-overflow-tooltip />
            <el-table-column prop="origQty" label="原始接收数量" width="120" align="right" show-overflow-tooltip>
              <template #default="{ row }">{{ formatQty(row.origQty) }}</template>
            </el-table-column>
            <el-table-column prop="qty" label="数量" width="96" align="right">
              <template #default="{ row }">
                <span class="msx-strong">{{ formatQty(row.qty) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="supplierBatch" label="供应商批次" width="120" show-overflow-tooltip />
            <el-table-column prop="qualityStatus" label="质量状态" width="96" show-overflow-tooltip />
            <el-table-column prop="dateCode" label="DateCode" width="110" show-overflow-tooltip />
            <el-table-column prop="validDate" label="有效期" width="110" show-overflow-tooltip />
            <el-table-column prop="receiveTime" label="收料时间" width="160" show-overflow-tooltip />
            <el-table-column prop="incomingDate" label="来料日期" width="110" show-overflow-tooltip />
            <el-table-column prop="receiver" label="收料人" width="90" show-overflow-tooltip />
            <el-table-column prop="warehouse" label="仓别" width="80" show-overflow-tooltip />
            <el-table-column prop="packageType" label="包装方式" width="100" show-overflow-tooltip />
            <el-table-column prop="recheckCount" label="重检次数" width="88" align="right" />
            <el-table-column prop="rawBarcode" label="原物料条码" width="140" show-overflow-tooltip />
            <el-table-column prop="sapBatch" label="SAP批次" width="130" show-overflow-tooltip />
            <el-table-column prop="disabled" label="禁用" width="64" align="center" />
            <el-table-column prop="holdReason" label="HOLD原因" min-width="160" show-overflow-tooltip />
            <el-table-column prop="holdType" label="HOLD类型" width="100" show-overflow-tooltip />
            <el-table-column prop="holdPerson" label="HOLD人" width="100" show-overflow-tooltip />
            <el-table-column prop="holdTime" label="HOLD时间" width="160" show-overflow-tooltip />
          </el-table>

          <div class="msx-pager">
            <div class="msx-pager-right">
              <div class="msx-pager-meta">
                <span>共 <strong class="msx-num">{{ total }}</strong> 条</span>
                <span v-if="dataDate" class="ops-mono"> · {{ dataDate }}</span>
                <span v-if="queryMs != null" class="msx-ms"> · {{ queryMs }}ms</span>
              </div>
              <el-pagination
                background
                small
                layout="sizes, prev, pager, next, jumper"
                :total="total"
                :page-sizes="[50, 100, 200, 500]"
                :current-page="page"
                :page-size="pageSize"
                @current-change="onPageChange"
                @size-change="onSizeChange"
              />
            </div>
          </div>
        </div>
      </section>
    </main>

    <el-dialog
      v-model="importVisible"
      title="上传导入 FLUX 材料库存"
      width="480px"
      destroy-on-close
      @closed="onImportClosed"
    >
      <p class="msx-import-note">
        入口一：本页上传。入口二：Agent「WMS材料库存导出（新）」成功后自动导入。
        表头须与 FLUX「材料库存查询(新-PMC)」一致，否则报错且不入库。导入日=解析开始日。
      </p>
      <FeishuUploadGate label="上传导入" block>
      <el-upload
        drag
        :auto-upload="false"
        :limit="1"
        accept=".zip,.xlsx,application/zip,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        :on-change="onFileChange"
        :on-remove="onFileRemove"
        :file-list="fileList"
      >
        <div class="msx-upload-text">
          <p>将 zip / xlsx 拖到此处，或点击选择</p>
          <p class="msx-upload-sub">前端只传二进制</p>
        </div>
      </el-upload>
      </FeishuUploadGate>
      <template #footer>
        <el-button size="small" @click="importVisible = false">取消</el-button>
        <el-button type="primary" size="small" :loading="importing" :disabled="!importFile" @click="doImport">
          开始导入
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import { queryStock, listDates, getWatermark, importStockFile, exportStock, downloadBlob } from '../api/poi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'MaterialStockExportHome',
  components: { FeishuUploadGate },
  data() {
    return {
      embedMode: false,
      bootstrapping: true,
      dates: [],
      selectedDate: '',
      dataDate: '',
      rows: [],
      total: 0,
      totalAll: 0,
      page: 1,
      pageSize: 100,
      loading: false,
      queryMs: null,
      plantOptions: ['1000', '2000', '5000', '5001'],
      filters: {
        materialNo: '',
        po: '',
        sn: '',
        location: '',
        supplier: '',
        qualityStatus: '',
        receivingPlants: [],
        currentPlants: [],
        productName: '',
        category: ''
      },
      importVisible: false,
      importFile: null,
      fileList: [],
      importing: false,
      exportingAll: false,
      exportingFiltered: false,
      _resizeBound: false
    }
  },
  mounted() {
    try {
      const q = new URLSearchParams(window.location.search || '')
      this.embedMode = q.get('embed') === '1'
      if (this.embedMode) {
        document.documentElement.classList.add('ops-embed-root')
      }
    } catch (e) {
      /* ignore */
    }
    this.reloadAll().finally(() => {
      this.bootstrapping = false
      this.$nextTick(() => this.bindColumnResize())
    })
  },
  updated() {
    this.$nextTick(() => this.bindColumnResize())
  },
  beforeUnmount() {
    document.documentElement.classList.remove('ops-embed-root')
    this.unbindColumnResize()
  },
  methods: {
    headerCellStyle() {
      return {
        background: '#2a3f55',
        color: '#f3f6fa',
        fontWeight: '600',
        borderColor: '#1e2f42'
      }
    },
    dateLabel(d) {
      const n = d.rowCount != null ? Number(d.rowCount).toLocaleString() : '—'
      const file = d.sourceFile ? ` · ${d.sourceFile}` : ''
      return `${d.dataDate}（${n} 条${file}）`
    },
    async reloadAll() {
      await this.loadDatesAndWatermark()
      await this.loadData()
    },
    async loadDatesAndWatermark() {
      try {
        const [datesRes, wmRes] = await Promise.all([listDates(), getWatermark()])
        let raw = []
        if (datesRes && datesRes.code === 200) {
          raw = datesRes.data || []
        }
        this.dates = raw
          .map((item) => (typeof item === 'string' ? { dataDate: item, rowCount: null } : item))
          .filter((d) => d && d.dataDate)
          .sort((a, b) => String(b.dataDate).localeCompare(String(a.dataDate)))

        let watermarkDate = ''
        if (wmRes && wmRes.code === 200 && wmRes.data && wmRes.data.dataDate) {
          watermarkDate = wmRes.data.dataDate
          if (wmRes.data.rowCount != null) {
            this.totalAll = Number(wmRes.data.rowCount)
          }
        }
        if (!this.selectedDate || !this.dates.some((d) => d.dataDate === this.selectedDate)) {
          this.selectedDate = watermarkDate || (this.dates[0] && this.dates[0].dataDate) || ''
        }
        const cur = this.dates.find((d) => d.dataDate === this.selectedDate)
        if (cur && cur.rowCount != null) {
          this.totalAll = Number(cur.rowCount)
        }
      } catch (e) {
        console.warn('加载分区/水位失败', e)
      }
    },
    onDateChange() {
      const cur = this.dates.find((d) => d.dataDate === this.selectedDate)
      this.totalAll = cur && cur.rowCount != null ? Number(cur.rowCount) : 0
      this.page = 1
      this.loadData()
    },
    buildParams(withPage = true) {
      const p = {}
      if (withPage) {
        p.page = this.page
        p.pageSize = this.pageSize
      }
      if (this.selectedDate) p.dataDate = this.selectedDate
      const f = this.filters
      Object.keys(f).forEach((k) => {
        if (k === 'receivingPlants' || k === 'currentPlants') return
        const v = f[k]
        if (v !== '' && v != null) p[k] = v
      })
      if (f.receivingPlants && f.receivingPlants.length) {
        p.receivingPlant = f.receivingPlants.join(',')
      }
      if (f.currentPlants && f.currentPlants.length) {
        p.currentPlant = f.currentPlants.join(',')
      }
      return p
    },
    async loadData() {
      if (!this.selectedDate && !this.dates.length) {
        this.rows = []
        this.total = 0
        return
      }
      this.loading = true
      try {
        const res = await queryStock(this.buildParams(true))
        if (res && res.code === 200 && res.data) {
          this.rows = res.data.rows || []
          this.total = Number(res.data.total || 0)
          this.dataDate = res.data.dataDate || this.selectedDate || ''
          this.queryMs = res.data.queryMs != null ? res.data.queryMs : null
          if (!this.totalAll && this.dataDate && !this.hasActiveFilters()) {
            this.totalAll = this.total
          }
        } else {
          this.$message.error((res && res.message) || '查询失败')
          this.rows = []
          this.total = 0
        }
      } catch (e) {
        console.error('查询失败', e)
        this.$message.error('查询失败: ' + (e.message || e))
      } finally {
        this.loading = false
      }
    },
    hasActiveFilters() {
      const f = this.filters
      return Object.keys(f).some((k) => {
        const v = f[k]
        if (Array.isArray(v)) return v.length > 0
        return v !== '' && v != null
      })
    },
    search() {
      this.page = 1
      this.loadData()
    },
    resetFilters() {
      Object.keys(this.filters).forEach((k) => {
        this.filters[k] = Array.isArray(this.filters[k]) ? [] : ''
      })
      this.search()
    },
    onPageChange(p) {
      this.page = p
      this.loadData()
    },
    onSizeChange(s) {
      this.pageSize = s
      this.page = 1
      this.loadData()
    },
    formatQty(v) {
      if (v == null || v === '') return '—'
      const n = Number(v)
      if (Number.isNaN(n)) return String(v)
      return n.toLocaleString(undefined, { maximumFractionDigits: 4 })
    },
    onFileChange(file) {
      this.importFile = file && file.raw ? file.raw : null
      this.fileList = file ? [file] : []
    },
    onFileRemove() {
      this.importFile = null
      this.fileList = []
    },
    onImportClosed() {
      this.importFile = null
      this.fileList = []
    },
    async doImport() {
      if (!this.importFile) {
        this.$message.warning('请先选择文件')
        return
      }
      this.importing = true
      try {
        const res = await importStockFile(this.importFile)
        if (res && res.code === 200) {
          const d = res.data || {}
          this.$message.success(
            `导入成功：${d.imported} 条（导入日 ${d.dataDate}，耗时 ${((d.costMs || 0) / 1000).toFixed(1)}s）`
          )
          this.importVisible = false
          this.selectedDate = d.dataDate
          this.page = 1
          await this.reloadAll()
        } else {
          this.$message.error((res && res.message) || '导入失败')
        }
      } catch (e) {
        console.error('导入失败', e)
        const msg = (e.response && e.response.data && e.response.data.message) || e.message || e
        this.$message.error('导入失败: ' + msg)
      } finally {
        this.importing = false
      }
    },
    async exportAll() {
      this.exportingAll = true
      try {
        const cur = this.dates.find((d) => d.dataDate === this.selectedDate)
        const fallback = (cur && cur.sourceFile) || `材料库存_原文件_${this.selectedDate}.xlsx`
        const res = await exportStock({ dataDate: this.selectedDate, scope: 'all' })
        await downloadBlob(res, fallback)
        this.$message.success('原文件导出已开始下载')
      } catch (e) {
        this.$message.error('全量导出失败: ' + (e.message || e))
      } finally {
        this.exportingAll = false
      }
    },
    async exportFiltered() {
      this.exportingFiltered = true
      try {
        const res = await exportStock({ ...this.buildParams(false), scope: 'filtered' })
        await downloadBlob(res, `材料库存_筛选_${this.selectedDate || 'export'}.csv`)
        this.$message.success('筛选导出已开始下载')
      } catch (e) {
        this.$message.error('筛选导出失败: ' + (e.message || e))
      } finally {
        this.exportingFiltered = false
      }
    },
    bindColumnResize() {
      const root = this.$el && this.$el.querySelector
        ? this.$el.querySelector('.msx-table .el-table__header-wrapper table')
        : null
      if (!root) return
      const ths = root.querySelectorAll('th')
      ths.forEach((th) => {
        if (th.querySelector('.msx-col-resizer')) return
        const grip = document.createElement('span')
        grip.className = 'msx-col-resizer'
        grip.addEventListener('mousedown', (e) => this.startColResize(e, th))
        th.style.position = 'relative'
        th.appendChild(grip)
      })
    },
    unbindColumnResize() {
      if (!this.$el) return
      this.$el.querySelectorAll('.msx-col-resizer').forEach((el) => el.remove())
    },
    startColResize(e, th) {
      e.preventDefault()
      e.stopPropagation()
      const startX = e.clientX
      const startW = th.offsetWidth
      const colIndex = th.cellIndex
      const onMove = (ev) => {
        const w = Math.max(56, startW + (ev.clientX - startX))
        const tables = this.$el.querySelectorAll('.msx-table table')
        tables.forEach((table) => {
          const headerCell = table.querySelectorAll('colgroup col')[colIndex]
            || table.querySelectorAll('thead th')[colIndex]
          if (headerCell && headerCell.tagName === 'COL') {
            headerCell.style.width = w + 'px'
          }
          table.querySelectorAll('thead th').forEach((cell, i) => {
            if (i === colIndex) cell.style.width = w + 'px'
          })
          table.querySelectorAll('tbody tr').forEach((tr) => {
            const cell = tr.children[colIndex]
            if (cell) cell.style.width = w + 'px'
          })
        })
      }
      const onUp = () => {
        document.removeEventListener('mousemove', onMove)
        document.removeEventListener('mouseup', onUp)
        document.body.style.cursor = ''
        document.body.style.userSelect = ''
      }
      document.body.style.cursor = 'col-resize'
      document.body.style.userSelect = 'none'
      document.addEventListener('mousemove', onMove)
      document.addEventListener('mouseup', onUp)
    }
  }
}
</script>

<style scoped>
.msx-page {
  min-height: 100%;
}
.msx-page .ops-main {
  flex: 1;
  min-height: 0;
}
.msx-date-select {
  width: min(420px, 48vw);
  min-width: 220px;
}
.msx-query-panel .ops-panel__head {
  padding: 10px 14px;
}
.msx-query-panel .ops-panel__head h2 {
  font-size: 15px;
  margin: 0;
}
.msx-filter-body {
  padding-top: 8px !important;
  padding-bottom: 8px !important;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.msx-filter {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}
.msx-action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
}
.msx-table-panel {
  flex: 1;
  min-height: 360px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.msx-table-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 12px 10px !important;
  overflow: hidden;
}
.msx-table {
  width: 100%;
  flex: 1;
}
.msx-num {
  color: var(--ops-primary, #2e74a8);
  font-weight: 700;
}
.msx-ms {
  color: var(--ops-text-muted, #5a6a7e);
  font-size: 12px;
  font-family: var(--ops-font-mono);
}
.msx-strong {
  font-weight: 700;
}
.msx-pager {
  flex-shrink: 0;
  margin-top: 8px;
  display: flex;
  justify-content: flex-end;
  width: 100%;
}
.msx-pager-right {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 10px 16px;
}
.msx-pager-meta {
  font-size: 13px;
  color: var(--ops-text-muted, #5a6a7e);
  white-space: nowrap;
}
.msx-empty-tip,
.msx-import-note {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--ops-text-muted, #5a6a7e);
}
.msx-upload-text {
  padding: 10px 8px;
  text-align: center;
}
.msx-upload-text p {
  margin: 0;
  font-size: 13px;
}
.msx-upload-sub {
  margin-top: 4px !important;
  font-size: 12px !important;
  color: var(--ops-text-muted, #5a6a7e) !important;
}

/* 深色表头 + 明显横向滚动条 + 列宽拖拽把手 */
.msx-table :deep(.el-table__header th) {
  background: #2a3f55 !important;
  color: #f3f6fa !important;
}
.msx-table :deep(.el-table__header .cell) {
  color: #f3f6fa;
}
.msx-table :deep(.el-table__body-wrapper) {
  overflow-x: auto !important;
  scrollbar-width: auto;
  scrollbar-color: #6b849e #e4ebf2;
}
.msx-table :deep(.el-table__body-wrapper::-webkit-scrollbar) {
  height: 14px;
  width: 14px;
}
.msx-table :deep(.el-table__body-wrapper::-webkit-scrollbar-track) {
  background: #e4ebf2;
  border-radius: 7px;
}
.msx-table :deep(.el-table__body-wrapper::-webkit-scrollbar-thumb) {
  background: #6b849e;
  border-radius: 7px;
  border: 2px solid #e4ebf2;
}
.msx-table :deep(.el-table__body-wrapper::-webkit-scrollbar-thumb:hover) {
  background: #4a6680;
}
.msx-table :deep(.el-scrollbar__bar.is-horizontal) {
  height: 12px !important;
  opacity: 1 !important;
}
.msx-table :deep(.el-scrollbar__thumb) {
  background: rgba(42, 63, 85, 0.55) !important;
}
.msx-table :deep(.msx-col-resizer) {
  position: absolute;
  top: 0;
  right: 0;
  width: 6px;
  height: 100%;
  cursor: col-resize;
  user-select: none;
  z-index: 2;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, 0.25));
}
.msx-table :deep(.msx-col-resizer:hover) {
  background: rgba(255, 255, 255, 0.35);
}
</style>
