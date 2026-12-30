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
        <el-button size="small" class="rds-log-btn" @click="openWatchLogDialog">
          <span class="rds-log-btn__dot" :class="{ 'is-hot': logTotal > 0 }" />
          监视日志
        </el-button>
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
      v-model="logDialogVisible"
      width="920px"
      top="6vh"
      class="rds-log-dialog"
      destroy-on-close
      append-to-body
      :close-on-click-modal="false"
    >
      <template #header>
        <div class="rds-log-dlg-head">
          <div class="rds-log-dlg-brand">
            <span class="rds-log-dlg-mark" aria-hidden="true" />
            <div>
              <h3>监视日志</h3>
              <p>本机扫描写入本地库，并同步到生产 · 本地文件另存于 watch.log</p>
            </div>
          </div>
          <div class="rds-log-dlg-stats">
            <div class="rds-log-stat">
              <span class="rds-log-stat__n">{{ logTotal }}</span>
              <span class="rds-log-stat__l">本日条数</span>
            </div>
            <div class="rds-log-stat is-warn">
              <span class="rds-log-stat__n">{{ logProblemCount }}</span>
              <span class="rds-log-stat__l">异常/拒绝</span>
            </div>
            <div class="rds-log-stat is-ok">
              <span class="rds-log-stat__n">{{ logUploadCount }}</span>
              <span class="rds-log-stat__l">已上传</span>
            </div>
          </div>
        </div>
      </template>

      <div class="rds-log-dlg-toolbar">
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
          placeholder="关键字过滤"
          class="rds-log-keyword"
          @keyup.enter="onLogFilterChange"
          @clear="onLogFilterChange"
        />
        <el-button size="small" type="primary" :loading="logLoading" @click="loadWatchLogs">查询</el-button>
      </div>

      <div v-loading="logLoading" class="rds-log-timeline">
        <div v-if="!logRows.length && !logLoading" class="rds-log-empty">
          <div class="rds-log-empty__glyph" aria-hidden="true" />
          <strong>这一天没有监视日志</strong>
          <p>双数整点会扫描共享目录；若只写了本机 watch.log 却未见此处，多半是写库接口未通。</p>
        </div>
        <article
          v-for="row in logRows"
          :key="row.id"
          class="rds-log-card"
          :class="logCardClass(row)"
        >
          <div class="rds-log-card__rail" aria-hidden="true" />
          <div class="rds-log-card__body">
            <div class="rds-log-card__meta">
              <time>{{ row.loggedAt }}</time>
              <span class="rds-log-chip">{{ logKindLabel(row.eventKind) }}</span>
            </div>
            <p class="rds-log-card__msg">{{ row.message }}</p>
          </div>
        </article>
      </div>

      <template #footer>
        <div class="rds-log-dlg-foot">
          <span class="rds-head-meta">按时间倒序 · 同刻同句不重复入库</span>
          <el-button size="small" @click="logDialogVisible = false">关闭</el-button>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      v-model="importVisible"
      title="上传导入 xlsx"
      width="480px"
      destroy-on-close
      @closed="onImportClosed"
    >
      <p class="rds-empty-tip">导入日期取解析开始日。同一天再次导入会新留一条，不覆盖已有记录。打不开或 0 行不会入库。</p>
      <FeishuUploadGate label="上传导入" block>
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
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'RdDemandShareHome',
  components: { FeishuUploadGate },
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
      logDialogVisible: false,
      logDate: '',
      logKind: 'all',
      logKeyword: '',
      logRows: [],
      logTotal: 0,
      logLoading: false
    }
  },
  computed: {
    logProblemCount() {
      return (this.logRows || []).filter((r) => r.eventKind === 'failed' || r.eventKind === 'rejected').length
    },
    logUploadCount() {
      return (this.logRows || []).filter((r) => r.eventKind === 'uploaded').length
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
    logKindLabel(kind) {
      const map = {
        start: '开始',
        end: '结束',
        uploaded: '已上传',
        failed: '失败',
        rejected: '未入库',
        info: '信息'
      }
      return map[kind] || kind || '记录'
    },
    logCardClass(row) {
      if (!row) return ''
      if (row.eventKind === 'failed' || row.eventKind === 'rejected') return 'is-bad'
      if (row.eventKind === 'uploaded') return 'is-ok'
      if (row.eventKind === 'start' || row.eventKind === 'end') return 'is-scan'
      return ''
    },
    openWatchLogDialog() {
      if (!this.logDate) this.logDate = this.todayText()
      this.logDialogVisible = true
      this.loadWatchLogs()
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
.rds-log-btn {
  position: relative;
}
.rds-log-btn__dot {
  display: inline-block;
  width: 7px;
  height: 7px;
  margin-right: 6px;
  border-radius: 50%;
  background: #9aa8b8;
  vertical-align: middle;
}
.rds-log-btn__dot.is-hot {
  background: #2e74a8;
  box-shadow: 0 0 0 3px rgba(46, 116, 168, 0.18);
}
.rds-log-kind {
  width: 150px;
}
.rds-log-keyword {
  width: min(240px, 36vw);
  min-width: 140px;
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

<style>
.rds-log-dialog .el-dialog__header {
  margin-right: 0;
  padding: 16px 20px 10px;
  border-bottom: 1px solid #e4ebf2;
}
.rds-log-dialog .el-dialog__body {
  padding: 12px 20px 8px;
  background:
    radial-gradient(1200px 240px at 0% 0%, rgba(46, 116, 168, 0.08), transparent 55%),
    linear-gradient(180deg, #f7fafc 0%, #f2f6fa 100%);
}
.rds-log-dialog .el-dialog__footer {
  padding: 10px 20px 14px;
  border-top: 1px solid #e4ebf2;
}
.rds-log-dlg-head {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 14px 20px;
  padding-right: 28px;
}
.rds-log-dlg-brand {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  min-width: 0;
}
.rds-log-dlg-mark {
  width: 38px;
  height: 38px;
  border-radius: 10px;
  background:
    linear-gradient(145deg, #3d86b8 0%, #2a5578 100%);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.25);
  flex-shrink: 0;
}
.rds-log-dlg-brand h3 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: #1c2834;
  letter-spacing: 0.02em;
}
.rds-log-dlg-brand p {
  margin: 4px 0 0;
  font-size: 12px;
  color: #5a6a7e;
  line-height: 1.4;
}
.rds-log-dlg-stats {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
.rds-log-stat {
  min-width: 76px;
  padding: 8px 10px;
  border-radius: 10px;
  background: #fff;
  border: 1px solid #d8e2ec;
  text-align: center;
}
.rds-log-stat__n {
  display: block;
  font-size: 18px;
  font-weight: 760;
  color: #2e74a8;
  line-height: 1.1;
}
.rds-log-stat__l {
  display: block;
  margin-top: 2px;
  font-size: 11px;
  color: #6a7a8c;
}
.rds-log-stat.is-warn .rds-log-stat__n {
  color: #b86a1a;
}
.rds-log-stat.is-ok .rds-log-stat__n {
  color: #2f7d4a;
}
.rds-log-dlg-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  margin-bottom: 12px;
  padding: 10px;
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.88);
  border: 1px solid #dde6ef;
}
.rds-log-timeline {
  min-height: 360px;
  max-height: min(58vh, 560px);
  overflow: auto;
  padding: 4px 2px 8px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.rds-log-empty {
  margin: 48px auto;
  max-width: 420px;
  text-align: center;
  color: #5a6a7e;
}
.rds-log-empty__glyph {
  width: 54px;
  height: 54px;
  margin: 0 auto 12px;
  border-radius: 50%;
  background:
    radial-gradient(circle at 35% 30%, #d7e7f4, #9bb8ce 70%, #7a99b2);
  opacity: 0.85;
}
.rds-log-empty strong {
  display: block;
  font-size: 15px;
  color: #243446;
}
.rds-log-empty p {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.5;
}
.rds-log-card {
  display: grid;
  grid-template-columns: 8px 1fr;
  gap: 0;
  border-radius: 12px;
  overflow: hidden;
  background: #fff;
  border: 1px solid #d9e3ee;
  box-shadow: 0 1px 0 rgba(28, 40, 52, 0.03);
}
.rds-log-card__rail {
  background: linear-gradient(180deg, #8aa4bb, #6e8aa3);
}
.rds-log-card.is-ok .rds-log-card__rail {
  background: linear-gradient(180deg, #5fad7a, #3d8a58);
}
.rds-log-card.is-bad .rds-log-card__rail {
  background: linear-gradient(180deg, #e0a06a, #c8722d);
}
.rds-log-card.is-scan .rds-log-card__rail {
  background: linear-gradient(180deg, #6ea0c8, #3d6f96);
}
.rds-log-card__body {
  padding: 10px 12px 11px;
  min-width: 0;
}
.rds-log-card__meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}
.rds-log-card__meta time {
  font-size: 12px;
  color: #607487;
  font-variant-numeric: tabular-nums;
}
.rds-log-chip {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 650;
  color: #2a5578;
  background: #e8f1f8;
  border: 1px solid #c9dceb;
}
.rds-log-card.is-ok .rds-log-chip {
  color: #24663c;
  background: #e8f6ec;
  border-color: #b9dfc5;
}
.rds-log-card.is-bad .rds-log-chip {
  color: #8a4d12;
  background: #fff2e6;
  border-color: #efd0ad;
}
.rds-log-card__msg {
  margin: 0;
  font-size: 13px;
  line-height: 1.45;
  color: #1c2834;
  word-break: break-word;
}
.rds-log-dlg-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
}
</style>
