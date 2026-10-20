<template>
  <div class="ops-page rds-page" :class="{ 'is-embed': embedMode }">
    <header class="ops-header">
      <div class="ops-header__title">
        <h1>RD需求汇总</h1>
        <p>按导入日期分区 · 每个变化单独留档 · 各 sheet 为标签</p>
      </div>
      <div class="ops-header__actions">
        <el-select
          v-model="selectedDate"
          placeholder="导入日期"
          filterable
          size="small"
          class="rds-date-select"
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
        <el-button
          size="small"
          :disabled="!importId"
          :loading="downloading"
          @click="downloadFile"
        >
          下载原文件
        </el-button>
      </div>
    </header>

    <main class="ops-main ops-main--stack">
      <section v-if="!dates.length && !bootstrapping" class="ops-panel">
        <div class="ops-panel__body">
          <p class="rds-empty-tip">尚无数据。可在此上传 xlsx，或等待本机监视程序在双数整点导入共享目录里有变化的文件。</p>
        </div>
      </section>

      <section v-if="selectedDate" class="ops-panel">
        <div class="ops-panel__head">
          <h2>文件</h2>
          <span class="rds-head-meta">{{ selectedDate }} · {{ files.length }} 个</span>
        </div>
        <div class="ops-panel__body rds-file-body">
          <p v-if="!files.length && !loading" class="rds-empty-tip">这一天没有新导入的文件。</p>
          <div v-else class="rds-file-list">
            <button
              v-for="f in files"
              :key="f.id"
              type="button"
              class="rds-file"
              :class="{ 'is-active': f.id === importId }"
              @click="selectFile(f)"
            >
              <span class="rds-file__name">{{ f.fileName }}</span>
              <span class="rds-file__meta">{{ f.importedAt }} · {{ formatSize(f.fileSize) }} · {{ f.rowCount }} 行</span>
              <span v-if="f.prodCopied === false" class="rds-file__warn">生产库未复制</span>
            </button>
          </div>
        </div>
      </section>

      <section class="ops-panel rds-log-panel">
        <div class="ops-panel__head">
          <h2>监视日志</h2>
          <span class="rds-head-meta">本机扫描记录 · {{ logTotal }} 条</span>
        </div>
        <div class="ops-panel__body rds-log-body">
          <div class="rds-log-filters">
            <el-date-picker
              v-model="logDate"
              type="date"
              value-format="YYYY-MM-DD"
              placeholder="日志日期"
              size="small"
              :clearable="false"
              @change="onLogFilterChange"
            />
            <el-select v-model="logKind" size="small" class="rds-log-kind" @change="onLogFilterChange">
              <el-option label="全部" value="all" />
              <el-option label="未入库与失败" value="problem" />
              <el-option label="已上传" value="uploaded" />
              <el-option label="扫描开始/结束" value="scan" />
            </el-select>
            <el-input
              v-model="logKeyword"
              size="small"
              clearable
              placeholder="关键字"
              class="rds-log-keyword"
              @keyup.enter="onLogFilterChange"
              @clear="onLogFilterChange"
            />
            <el-button size="small" :loading="logLoading" @click="loadWatchLogs">查询</el-button>
          </div>
          <el-table
            v-loading="logLoading"
            :data="logRows"
            border
            stripe
            size="small"
            height="220"
            class="rds-log-table"
            empty-text="这一天没有监视日志"
            :row-class-name="logRowClass"
          >
            <el-table-column prop="loggedAt" label="时间" width="170" />
            <el-table-column prop="message" label="记录" min-width="280" show-overflow-tooltip />
          </el-table>
        </div>
      </section>

      <section class="ops-panel rds-table-panel">
        <div class="ops-panel__body rds-table-body">
          <el-tabs v-if="sheets.length" v-model="sheetId" class="rds-tabs" @tab-change="onSheetChange">
            <el-tab-pane
              v-for="s in sheets"
              :key="s.id"
              :name="String(s.id)"
              :label="sheetLabel(s)"
            />
          </el-tabs>
          <el-table
            v-loading="loading"
            :data="rows"
            border
            stripe
            size="small"
            height="100%"
            class="rds-table"
            empty-text="暂无数据"
            :header-cell-style="headerCellStyle"
          >
            <el-table-column
              v-for="col in columns"
              :key="col"
              :label="col"
              min-width="120"
              show-overflow-tooltip
            >
              <template #default="{ row }">{{ row[col] }}</template>
            </el-table-column>
          </el-table>
          <div class="rds-pager">
            <div class="rds-pager-meta">
              <span>共 <strong class="rds-num">{{ total }}</strong> 条</span>
              <span v-if="headerRow" class="rds-ms"> · 表头第 {{ headerRow }} 行</span>
            </div>
            <el-pagination
              background
              small
              layout="sizes, prev, pager, next"
              :total="total"
              :page-sizes="[50, 100, 200, 500]"
              :current-page="page"
              :page-size="pageSize"
              @current-change="onPageChange"
              @size-change="onSizeChange"
            />
          </div>
        </div>
      </section>
    </main>

    <el-dialog
      v-model="importVisible"
      title="上传导入 xlsx"
      width="480px"
      destroy-on-close
      @closed="onImportClosed"
    >
      <p class="rds-empty-tip">导入日期取解析开始日。同一天再次导入会新留一条，不覆盖已有记录。打不开或 0 行不会入库。</p>
      <el-upload
        drag
        :auto-upload="false"
        :limit="1"
        accept=".xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        :on-change="onFileChange"
        :on-remove="onFileRemove"
        :file-list="fileList"
      >
        <div class="rds-upload-text">
          <p>将 xlsx 拖到此处，或点击选择</p>
        </div>
      </el-upload>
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
import { ElMessage } from 'element-plus'
import {
  downloadBlob,
  downloadOriginal,
  importShareFile,
  listDates,
  listFiles,
  listSheets,
  listWatchLogs,
  queryRows
} from '../api/poi'

export default {
  name: 'RdDemandShareHome',
  data() {
    return {
      embedMode: false,
      bootstrapping: true,
      dates: [],
      selectedDate: '',
      files: [],
      importId: null,
      sheets: [],
      sheetId: '',
      columns: [],
      rows: [],
      headerRow: null,
      total: 0,
      page: 1,
      pageSize: 100,
      loading: false,
      importing: false,
      downloading: false,
      importVisible: false,
      importFile: null,
      fileList: [],
      logDate: '',
      logKind: 'all',
      logKeyword: '',
      logRows: [],
      logTotal: 0,
      logLoading: false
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
    this.logDate = this.todayText()
    this.reloadAll().finally(() => {
      this.bootstrapping = false
    })
    this.loadWatchLogs()
  },
  beforeUnmount() {
    document.documentElement.classList.remove('ops-embed-root')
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
      const n = d.fileCount != null ? d.fileCount : 0
      return `${d.dataDate}（${n} 个文件）`
    },
    sheetLabel(s) {
      return `${s.sheetName}（${s.rowCount}）`
    },
    todayText() {
      const d = new Date()
      const m = String(d.getMonth() + 1).padStart(2, '0')
      const day = String(d.getDate()).padStart(2, '0')
      return `${d.getFullYear()}-${m}-${day}`
    },
    logRowClass({ row }) {
      if (!row) return ''
      if (row.eventKind === 'failed' || row.eventKind === 'rejected') return 'is-log-bad'
      if (row.eventKind === 'uploaded') return 'is-log-ok'
      return ''
    },
    onLogFilterChange() {
      this.loadWatchLogs()
    },
    async loadWatchLogs() {
      if (!this.logDate) this.logDate = this.todayText()
      this.logLoading = true
      try {
        const res = await listWatchLogs({
          date: this.logDate,
          keyword: this.logKeyword || undefined,
          eventKind: this.logKind || undefined,
          page: 1,
          pageSize: 200
        })
        if (res && res.code === 200 && res.data) {
          this.logRows = res.data.rows || []
          this.logTotal = Number(res.data.total) || 0
        } else {
          this.logRows = []
          this.logTotal = 0
        }
      } catch (e) {
        ElMessage.error(e.message || '监视日志加载失败')
      } finally {
        this.logLoading = false
      }
    },
    formatSize(n) {
      const v = Number(n) || 0
      if (v < 1024) return `${v} B`
      if (v < 1024 * 1024) return `${(v / 1024).toFixed(1)} KB`
      return `${(v / 1024 / 1024).toFixed(1)} MB`
    },
    async reloadAll() {
      await this.loadDates()
      await this.loadFiles()
    },
    async loadDates() {
      try {
        const res = await listDates()
        this.dates = res && res.code === 200 ? (res.data || []) : []
        if (!this.selectedDate || !this.dates.some((d) => d.dataDate === this.selectedDate)) {
          this.selectedDate = (this.dates[0] && this.dates[0].dataDate) || ''
        }
      } catch (e) {
        ElMessage.error(e.message || '日期加载失败')
      }
    },
    async onDateChange() {
      this.importId = null
      this.sheets = []
      this.sheetId = ''
      this.columns = []
      this.rows = []
      this.total = 0
      await this.loadFiles()
    },
    async loadFiles() {
      if (!this.selectedDate) {
        this.files = []
        return
      }
      this.loading = true
      try {
        const res = await listFiles(this.selectedDate)
        this.files = res && res.code === 200 ? (res.data || []) : []
        const still = this.files.some((f) => f.id === this.importId)
        if (!still) {
          this.importId = this.files.length ? this.files[0].id : null
        }
        await this.loadSheets()
      } catch (e) {
        ElMessage.error(e.message || '文件列表加载失败')
      } finally {
        this.loading = false
      }
    },
    async selectFile(f) {
      if (!f || f.id === this.importId) return
      this.importId = f.id
      this.page = 1
      await this.loadSheets()
    },
    async loadSheets() {
      this.sheets = []
      this.columns = []
      this.rows = []
      this.total = 0
      this.headerRow = null
      if (!this.importId) {
        this.sheetId = ''
        return
      }
      try {
        const res = await listSheets(this.importId)
        this.sheets = res && res.code === 200 ? (res.data || []) : []
        const still = this.sheets.some((s) => String(s.id) === this.sheetId)
        this._suppressSheet = true
        this.sheetId = still ? this.sheetId : (this.sheets[0] ? String(this.sheets[0].id) : '')
        this.page = 1
        await this.loadRows()
        this.$nextTick(() => {
          this._suppressSheet = false
        })
      } catch (e) {
        ElMessage.error(e.message || '工作表加载失败')
      }
    },
    onSheetChange() {
      if (this._suppressSheet) return
      this.page = 1
      this.loadRows()
    },
    async loadRows() {
      if (!this.sheetId) return
      this.loading = true
      try {
        const res = await queryRows({
          sheetId: this.sheetId,
          page: this.page,
          pageSize: this.pageSize
        })
        if (res && res.code === 200 && res.data) {
          this.columns = res.data.columns || []
          this.rows = res.data.rows || []
          this.total = Number(res.data.total) || 0
          this.headerRow = res.data.headerRow
        }
      } catch (e) {
        ElMessage.error(e.message || '数据加载失败')
      } finally {
        this.loading = false
      }
    },
    onPageChange(p) {
      this.page = p
      this.loadRows()
    },
    onSizeChange(size) {
      this.pageSize = size
      this.page = 1
      this.loadRows()
    },
    onFileChange(file, list) {
      this.importFile = file && file.raw ? file.raw : null
      this.fileList = list.slice(-1)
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
      if (!this.importFile) return
      this.importing = true
      try {
        const res = await importShareFile(this.importFile)
        if (!res || res.code !== 200) {
          throw new Error((res && res.message) || '导入失败')
        }
        const copied = res.data && res.data.prodCopied
        ElMessage.success(copied ? '已导入，并复制到生产库' : '已导入本地库，生产库复制未成功')
        this.importVisible = false
        this.selectedDate = (res.data && res.data.dataDate) || this.selectedDate
        this.importId = res.data && res.data.importId ? res.data.importId : null
        await this.reloadAll()
      } catch (e) {
        ElMessage.error(e.message || '导入失败')
      } finally {
        this.importing = false
      }
    },
    async downloadFile() {
      if (!this.importId) return
      this.downloading = true
      try {
        const current = this.files.find((f) => f.id === this.importId)
        const res = await downloadOriginal(this.importId)
        await downloadBlob(res, (current && current.fileName) || '原文件.xlsx')
      } catch (e) {
        ElMessage.error(e.message || '下载失败')
      } finally {
        this.downloading = false
      }
    }
  }
}
</script>

<style scoped>
.rds-page {
  min-height: 100%;
}
.rds-page .ops-main {
  flex: 1;
  min-height: 0;
}
.rds-date-select {
  width: min(280px, 40vw);
  min-width: 180px;
}
.rds-head-meta,
.rds-empty-tip {
  margin: 0;
  font-size: 13px;
  color: var(--ops-text-muted, #5a6a7e);
}
.rds-file-body {
  padding-top: 8px !important;
  padding-bottom: 8px !important;
}
.rds-file-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.rds-file {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  max-width: 360px;
  padding: 8px 10px;
  border: 1px solid var(--ops-border, #d5dee8);
  border-radius: 8px;
  background: #fff;
  cursor: pointer;
  text-align: left;
}
.rds-file.is-active {
  border-color: #2e74a8;
  background: #f3f8fc;
}
.rds-file__name {
  font-size: 13px;
  font-weight: 650;
  color: var(--ops-text, #1c2834);
}
.rds-file__meta,
.rds-file__warn {
  font-size: 12px;
  color: var(--ops-text-muted, #5a6a7e);
}
.rds-file__warn {
  color: #a15c12;
}
.rds-log-panel {
  flex-shrink: 0;
}
.rds-log-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-top: 8px !important;
}
.rds-log-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.rds-log-kind {
  width: 150px;
}
.rds-log-keyword {
  width: min(240px, 40vw);
}
.rds-log-table :deep(.is-log-bad) {
  --el-table-tr-bg-color: #fff6f0;
}
.rds-log-table :deep(.is-log-ok) {
  --el-table-tr-bg-color: #f3faf4;
}
.rds-table-panel {
  flex: 1;
  min-height: 360px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.rds-table-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 12px 10px !important;
  overflow: hidden;
}
.rds-tabs {
  flex-shrink: 0;
}
.rds-table {
  width: 100%;
  flex: 1;
}
.rds-num {
  color: var(--ops-primary, #2e74a8);
  font-weight: 700;
}
.rds-ms,
.rds-pager-meta {
  font-size: 13px;
  color: var(--ops-text-muted, #5a6a7e);
}
.rds-pager {
  flex-shrink: 0;
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 10px 16px;
}
.rds-upload-text {
  padding: 10px 8px;
  text-align: center;
}
.rds-upload-text p {
  margin: 0;
  font-size: 13px;
}
.rds-table :deep(.el-table__header th) {
  background: #2a3f55 !important;
  color: #f3f6fa !important;
}
.rds-table :deep(.el-table__header .cell) {
  color: #f3f6fa;
}
.rds-table :deep(.el-table__body-wrapper) {
  overflow-x: auto !important;
}
</style>
