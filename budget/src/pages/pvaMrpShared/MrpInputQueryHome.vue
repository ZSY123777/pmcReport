<template>
  <MrpPageChrome
    :title="title"
    :desc="planSheetMode ? '' : profile.lead"
    :crumb="profile.eyebrow"
    :backend-ok="backendOk"
    :updated-at="updatedAt"
    :hide-head="planSheetMode"
  >
    <template #alert>
      <el-alert
        v-if="lastError"
        type="error"
        :title="lastError"
        show-icon
        closable
        style="margin-bottom: 12px"
        @close="lastError = ''"
      />
    </template>

    <template v-if="!planSheetMode" #kpis>
      <template v-if="profile.kpiMode === 'stock'">
        <div class="wb-stat">
          <span class="wb-stat__k">库存行数</span>
          <span class="wb-stat__v">{{ tableTotal }}<span class="wb-stat__suffix">全表</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页库存合计</span>
          <span class="wb-stat__v">{{ pageStockSum }}<span class="wb-stat__suffix">汇总</span></span>
        </div>
        <div class="wb-stat wb-stat--warn">
          <span class="wb-stat__k">本页在途合计</span>
          <span class="wb-stat__v">{{ pageTransitSum }}<span class="wb-stat__suffix">OPO</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
      </template>
      <template v-else>
        <div class="wb-stat">
          <span class="wb-stat__k">制程行数</span>
          <span class="wb-stat__v">{{ tableTotal }}<span class="wb-stat__suffix">全表</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页项目</span>
          <span class="wb-stat__v">{{ pageProjectCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页机种</span>
          <span class="wb-stat__v">{{ pageModelCount }}<span class="wb-stat__suffix">机种</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">负责 PC</span>
          <span class="wb-stat__v">{{ pagePcCount }}<span class="wb-stat__suffix">本页</span></span>
        </div>
      </template>
    </template>

    <template #filters>
      <div v-if="planSheetMode" class="plan-bar" @keydown.enter="onSearch">
        <div class="plan-bar__top">
          <div>
            <h1 class="plan-bar__title">计划输入</h1>
            <p class="plan-bar__sub">一行一个指标，周次在右侧横向展开</p>
          </div>
          <div class="plan-bar__facts">
            <span><b>{{ tableTotal }}</b>总行数</span>
            <span><b>{{ total ?? 0 }}</b>个项目套</span>
            <span><b>{{ sheetWeeks.length || '—' }}</b>周列</span>
            <span v-if="updatedAt" class="plan-bar__time">{{ updatedAt }}</span>
          </div>
        </div>
        <div class="plan-bar__row">
          <label class="plan-bar__field">
            <span>项目号</span>
            <el-input v-model="projectCode" clearable size="small" placeholder="如 500650-2" style="width: 150px" />
          </label>
          <label class="plan-bar__field">
            <span>指标</span>
            <el-input v-model="metric" clearable size="small" placeholder="销售预测、良率" style="width: 150px" />
          </label>
          <label class="plan-bar__field">
            <span>文件</span>
            <el-input v-model="fileIdFilter" clearable size="small" placeholder="文件号" style="width: 110px" />
          </label>
          <el-button size="small" type="primary" :loading="loading" @click="onSearch">查询</el-button>
          <el-button size="small" @click="onReset">清空</el-button>
          <span class="plan-bar__gap" />
          <el-input
            v-model="tableKw"
            clearable
            size="small"
            placeholder="在本页里找"
            style="width: 130px"
          />
          <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
          <el-button size="small" type="success" :loading="uploading" @click="openUploadDialog">导入</el-button>
          <el-button size="small" :disabled="!displayRows.length" @click="onExport">导出</el-button>
        </div>
      </div>
      <div v-else class="wb-filter__row" @keydown.enter="onSearch">
        <div v-if="showProject" class="wb-field wb-field--grow">
          <label>项目代码</label>
          <el-input v-model="projectCode" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div v-if="showMaterial" class="wb-field wb-field--mat">
          <label>物料号</label>
          <el-input v-model="materialNo" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div v-if="view === 'plan'" class="wb-field wb-field--grow">
          <label>指标</label>
          <el-input v-model="metric" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div v-if="view === 'plan'" class="wb-field wb-field--file">
          <label>文件ID</label>
          <el-input v-model="fileIdFilter" clearable placeholder="精确" style="flex: 1; min-width: 0" />
        </div>
        <div v-if="profile.showItemType && !planSheetMode" class="wb-field wb-field--made">
          <label>Item 类型</label>
          <el-select v-model="itemType" clearable placeholder="全部" style="flex: 1; min-width: 0">
            <el-option label="Raw（产销长表）" value="Raw" />
            <el-option label="Plan Input" value="Plan Input" />
            <el-option label="Real Input" value="Real Input" />
            <el-option label="Plan Output" value="Plan Output" />
          </el-select>
        </div>
        <div v-if="profile.showPlant" class="wb-field wb-field--plant">
          <label>工厂</label>
          <el-input v-model="plant" clearable placeholder="plant" style="flex: 1; min-width: 0" />
        </div>
        <div v-if="profile.showPcFilter" class="wb-field wb-field--proj">
          <label>负责 PC</label>
          <el-input v-model="pcFilter" clearable placeholder="本页再筛" style="flex: 1; min-width: 0" />
        </div>
        <span class="wb-filter__spacer" />
        <div class="wb-filter__actions">
          <el-button @click="onReset">重置</el-button>
          <el-button type="primary" :icon="SearchIcon" :loading="loading" @click="onSearch">查询</el-button>
        </div>
      </div>
    </template>

    <template v-if="!planSheetMode" #table-bar>
      <div class="wb-card__title">
        <h2>{{ profile.tableTitle }}</h2>
        <span class="wb-card__count">
          共 {{ total ?? '—' }} 条<template v-if="planSheetMode && sheetWeeks.length">
            · {{ sheetWeeks.length }} 个时间列
          </template>
        </span>
      </div>
      <div class="wb-card__tools">
        <el-input
          v-model="tableKw"
          clearable
          placeholder="本页筛选"
          size="small"
          style="width: 170px"
          :prefix-icon="SearchIcon"
        />
        <MrpColumnSettings v-if="!planSheetMode" v-model="checkedCols" :columns="columns" />
        <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
        <el-button
          v-if="profile.showPlanUpload"
          type="success"
          size="small"
          :loading="uploading"
          @click="openUploadDialog"
        >
          导入产销长表
        </el-button>
        <el-button
          v-if="profile.showBaseUpload"
          type="success"
          size="small"
          :loading="uploading"
          @click="openUploadDialog"
        >
          {{ profile.uploadTitle || '导入' }}
        </el-button>
        <el-button
          type="primary"
          size="small"
          :icon="DownloadIcon"
          :disabled="!displayRows.length"
          @click="onExport"
        >
          导出 Excel
        </el-button>
      </div>
    </template>

    <el-dialog
      v-model="uploadVisible"
      class="mrp-upload-dialog"
      width="480px"
      align-center
      destroy-on-close
      :close-on-click-modal="!uploading"
    >
      <template #header>
        <div class="mrp-upload-dialog__head">
          <span class="mrp-upload-dialog__title">{{ uploadDialogTitle }}</span>
          <span class="mrp-upload-dialog__sub">{{ uploadDialogSub }}</span>
        </div>
      </template>
      <div class="mrp-upload-dialog__body">
        <ul v-if="profile.showPlanUpload" class="mrp-upload-dialog__tips">
          <li>支持 .xlsx / .xlsm，须含「项目」（或旧版「产销数据」）Sheet</li>
          <li>按套 × 指标 × 时间列写入 ProjMTR；周次为每月 1~7 / 8~14 / 15~21 / 22~月末四段</li>
          <li>仅导入<strong>今天起至未来约 2 年</strong>且<strong>有数值</strong>的周格，空列/空值不落库以提速</li>
          <li>月版本根据<strong>文件名或当前年月</strong>自动生成，无需手选</li>
        </ul>
        <ul v-if="profile.showBaseUpload" class="mrp-upload-dialog__tips">
          <li>支持 .xlsx / .xlsm，按中文表头识别列，不要求列顺序</li>
          <li v-if="profile.uploadView === 'stock_opo'">
            表头需含<strong>物料号</strong>、<strong>库存汇总</strong>、<strong>在途数量</strong>等；物料号为空的合计行会自动剔除
          </li>
          <li v-else>
            表头需含<strong>项目号</strong>、<strong>上阶制程</strong>、<strong>大制程</strong>、<strong>周期</strong>等
          </li>
        </ul>
        <el-upload
          class="mrp-upload-drop"
          drag
          :auto-upload="false"
          :show-file-list="false"
          accept=".xlsx,.xlsm,.xls"
          :disabled="uploading"
          @change="onUploadChange"
        >
          <template v-if="!uploadFile">
            <el-icon class="mrp-upload-drop__icon"><UploadIcon /></el-icon>
            <p class="mrp-upload-drop__main">拖入工作簿，或点击选择</p>
            <p class="mrp-upload-drop__hint">{{ uploadDropHint }}</p>
          </template>
          <template v-else>
            <el-icon class="mrp-upload-drop__icon mrp-upload-drop__icon--ok"><DocumentIcon /></el-icon>
            <p class="mrp-upload-drop__main mrp-upload-drop__fname">{{ uploadFile.name }}</p>
            <p class="mrp-upload-drop__hint">
              {{ formatBytes(uploadFile.size) }} · 点击或拖入可更换文件
            </p>
          </template>
        </el-upload>
        <div v-if="uploadFile && profile.showPlanUpload" class="mrp-upload-dialog__meta">
          <div class="mrp-upload-meta-row">
            <span class="mrp-upload-meta-row__k">月版本</span>
            <span class="mrp-upload-meta-row__v">{{ uploadPeriodPreview }}</span>
            <el-tag size="small" type="info" effect="plain">自动</el-tag>
          </div>
          <div class="mrp-upload-meta-row">
            <span class="mrp-upload-meta-row__k">导入批次</span>
            <span class="mrp-upload-meta-row__v mrp-upload-meta-row__v--muted">提交后生成 fileId</span>
          </div>
        </div>
      </div>
      <template #footer>
        <div class="mrp-upload-dialog__foot">
          <el-button :disabled="uploading" @click="uploadVisible = false">取消</el-button>
          <el-button
            type="primary"
            :loading="uploading"
            :disabled="!uploadFile"
            @click="onUploadSubmit"
          >
            开始导入
          </el-button>
        </div>
      </template>
    </el-dialog>

    <MrpPlanSheetGrid
      v-if="planSheetMode || routingSheetMode"
      :weeks="sheetWeeks"
      :rows="displayRows"
      :loading="loading"
      :fixed-columns-prop="routingSheetMode ? ROUTING_SHEET_FIXED_COLUMNS : null"
      :metric-column-prop="routingSheetMode ? ROUTING_SHEET_METRIC_COLUMN : null"
      :merge-props="routingSheetMode ? ROUTING_SHEET_MERGE_PROPS : null"
    />
    <MrpDataTable
      v-else
      :columns="visibleColumns"
      :rows="displayRows"
      :loading="loading"
      @selection-change="sel = $event"
    />

    <template #footer>
      <span v-if="planSheetMode" class="wb-card__foot-hint">
        第 {{ page }} / {{ Math.max(1, Math.ceil((total || 0) / pageSize)) }} 页 · 每页 {{ pageSize }} 套
      </span>
      <span v-else class="wb-card__foot-hint">已选择 {{ sel.length }} 项</span>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        background
        small
        :layout="planSheetMode ? 'prev, pager, next' : 'total, prev, pager, next, sizes'"
        :total="total || 0"
        :page-sizes="[20, 50, 100, 200]"
        @current-change="reload"
        @size-change="onSizeChange"
      />
    </template>
  </MrpPageChrome>
</template>

<script>
import { Search, Download, Upload, Document } from '@element-plus/icons-vue'
import { markRaw } from 'vue'
import MrpPageChrome from './MrpPageChrome.vue'
import MrpDataTable from './MrpDataTable.vue'
import MrpPlanSheetGrid from './MrpPlanSheetGrid.vue'
import MrpColumnSettings from './MrpColumnSettings.vue'
import {
  fetchMrpInputQuery,
  fetchMrpPlanSheetGrid,
  fetchMrpRoutingSheetGrid,
  fetchMrpMeta,
  fetchMrpInputCount,
  ingestMpsPlanToProductionPlan,
  ingestMrpBaseData,
  readMrpError
} from './mrpApi'
import { PLAN_SHEET_FIXED_COLUMNS, PLAN_SHEET_METRIC_COLUMN, ROUTING_SHEET_FIXED_COLUMNS, ROUTING_SHEET_METRIC_COLUMN, ROUTING_SHEET_MERGE_PROPS } from './planSheetColumns'
import { ElMessage } from 'element-plus'
import { INPUT_QUERY_COLUMNS } from './queryColumns'
import { inputProfile } from './mrpPageProfiles'
import { exportMrpExcel, formatMrpClock, sumField, uniqueCount } from './mrpErpUtils'

const STAT_KEY = {
  plan: 'mrp_production_plan',
  stock_opo: 'mrp_stock_opo',
  routing: 'mrp_routing'
}

/** 月版本：优先从文件名解析 yyyy-MM，否则用当前年月 */
function autoUploadPeriodKey(file) {
  const name = file && file.name ? file.name : ''
  const m = name.match(/(20\d{2})[-_.年](\d{1,2})/)
  if (m) {
    const mo = parseInt(m[2], 10)
    if (mo >= 1 && mo <= 12) {
      return `${m[1]}-${String(mo).padStart(2, '0')}`
    }
  }
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

export default {
  name: 'MrpInputQueryHome',
  components: { MrpPageChrome, MrpDataTable, MrpPlanSheetGrid, MrpColumnSettings },
  props: {
    view: { type: String, required: true },
    title: { type: String, required: true },
    subtitle: { type: String, default: '' }
  },
  setup() {
    return {
      SearchIcon: markRaw(Search),
      DownloadIcon: markRaw(Download),
      UploadIcon: markRaw(Upload),
      DocumentIcon: markRaw(Document),
      ROUTING_SHEET_FIXED_COLUMNS,
      ROUTING_SHEET_METRIC_COLUMN,
      ROUTING_SHEET_MERGE_PROPS
    }
  },
  data() {
    return {
      backendOk: false,
      loading: false,
      lastError: '',
      materialNo: '',
      projectCode: '',
      itemType: 'Raw',
      metric: '',
      fileIdFilter: '',
      plant: '',
      pcFilter: '',
      uploadVisible: false,
      uploadFile: null,
      uploading: false,
      tableKw: '',
      rows: [],
      sheetWeeks: [],
      total: null,
      inputStats: {},
      page: 1,
      pageSize: 50,
      updatedAt: '',
      sel: [],
      checkedCols: []
    }
  },
  computed: {
    profile() {
      return inputProfile(this.view)
    },
    planSheetMode() {
      return this.view === 'plan' && !!this.profile.planSheetLayout
    },
    routingSheetMode() {
      return this.view === 'routing'
    },
    columns() {
      return INPUT_QUERY_COLUMNS[this.view] || []
    },
    visibleColumns() {
      if (!this.checkedCols.length) return this.columns
      return this.columns.filter((c) => this.checkedCols.includes(c.prop))
    },
    showMaterial() {
      return this.view === 'stock_opo'
    },
    showProject() {
      return this.view === 'plan' || this.view === 'routing'
    },
    tableTotal() {
      const k = STAT_KEY[this.view]
      const n = k ? this.inputStats[k] : null
      return n == null || n < 0 ? '—' : n
    },
    pageProjectCount() {
      return uniqueCount(this.rows, 'project_code')
    },
    pageBatchCount() {
      return uniqueCount(this.rows, 'upload_batch')
    },
    pageMaterialCount() {
      return uniqueCount(this.rows, 'material_no')
    },
    pageModelCount() {
      return uniqueCount(this.rows, 'machine_model')
    },
    pagePcCount() {
      return uniqueCount(this.rows, 'pc')
    },
    pagePlanSum() {
      if (this.planSheetMode) {
        let n = 0
        let any = false
        for (const row of this.rows || []) {
          const cells = row.cells || {}
          for (const k of Object.keys(cells)) {
            const v = parseFloat(String(cells[k] || '').replace(/,/g, ''))
            if (!Number.isNaN(v)) {
              n += v
              any = true
            }
          }
        }
        return any ? Math.round(n * 1000) / 1000 : '—'
      }
      const s = sumField(this.rows, 'plan_qty')
      return s == null ? '—' : s
    },
    pageStockSum() {
      const s = sumField(this.rows, 'stock_summary')
      return s == null ? '—' : s
    },
    pageTransitSum() {
      const s = sumField(this.rows, 'in_transit_qty')
      return s == null ? '—' : s
    },
    uploadPeriodPreview() {
      return autoUploadPeriodKey(this.uploadFile)
    },
    uploadDialogTitle() {
      if (this.profile.showBaseUpload) return this.profile.uploadTitle || '导入'
      return '导入产销长表'
    },
    uploadDialogSub() {
      if (this.profile.uploadView === 'stock_opo') return '库存与在途 → mrp_stock_opo'
      if (this.profile.uploadView === 'routing') return '制程参数 → mrp_routing'
      return '「项目」Sheet → mrp_production_plan'
    },
    uploadDropHint() {
      if (this.profile.showBaseUpload) return '单文件，第一行放中文列名'
      return '单文件，建议与机种产销个人上传同结构'
    },
    displayRows() {
      let list = this.rows || []
      // item_type 只对计划输入有意义；库存/制程表没有这一列
      if (!this.planSheetMode && this.itemType && this.view === 'plan') {
        list = list.filter((r) => String(r.item_type || '') === this.itemType)
      }
      if (this.plant && this.view === 'stock_opo') {
        const p = this.plant.trim().toLowerCase()
        list = list.filter((r) => String(r.plant || '').toLowerCase().includes(p))
      }
      if (this.pcFilter && this.view === 'routing' && !this.routingSheetMode) {
        const p = this.pcFilter.trim().toLowerCase()
        list = list.filter((r) => String(r.pc || '').toLowerCase().includes(p))
      }
      const kw = this.tableKw.trim().toLowerCase()
      if (!kw) return list
      if (this.planSheetMode || this.routingSheetMode) {
        const hit = new Set()
        list.forEach((r, i) => {
          if (JSON.stringify(r).toLowerCase().includes(kw)) hit.add(r.suite_seq != null ? r.suite_seq : i)
        })
        return list.filter((r, i) => hit.has(r.suite_seq != null ? r.suite_seq : i))
      }
      return list.filter((r) => JSON.stringify(r).toLowerCase().includes(kw))
    }
  },
  watch: {
    columns: {
      immediate: true,
      handler(cols) {
        this.checkedCols = (cols || []).map((c) => c.prop)
      }
    }
  },
  async mounted() {
    if (this.view === 'plan') this.pageSize = 2
    if (this.view === 'routing') this.pageSize = 200
    try {
      const meta = await fetchMrpMeta()
      this.backendOk = true
      this.inputStats = meta.inputStats || {}
    } catch (e) {
      this.lastError = readMrpError(e)
    }
    await this.reload()
  },
  methods: {
    onReset() {
      this.materialNo = ''
      this.projectCode = ''
      this.itemType = ''
      this.metric = ''
      this.fileIdFilter = ''
      this.plant = ''
      this.pcFilter = ''
      this.tableKw = ''
      this.page = 1
      this.reload()
    },
    onSearch() {
      this.page = 1
      this.reload()
    },
    onSizeChange() {
      this.page = 1
      this.reload()
    },
    onExport() {
      if (this.planSheetMode) {
        const cols = [
          ...PLAN_SHEET_FIXED_COLUMNS.map((c) => ({ prop: c.prop, label: c.label })),
          { prop: PLAN_SHEET_METRIC_COLUMN.prop, label: PLAN_SHEET_METRIC_COLUMN.label },
          ...this.sheetWeeks.map((w) => ({
            prop: `w_${w.key}`,
            label: w.range ? `${w.label} (${w.range})` : w.label
          }))
        ]
        const flat = (this.displayRows || []).map((row) => {
          const out = { ...row }
          delete out.cells
          for (const w of this.sheetWeeks) {
            out[`w_${w.key}`] = row.cells && row.cells[w.key] != null ? row.cells[w.key] : ''
          }
          return out
        })
        exportMrpExcel(
          `${this.profile.exportName}_${Date.now()}.xlsx`,
          flat,
          cols,
          this.profile.tableTitle
        )
        return
      }
      exportMrpExcel(
        `${this.profile.exportName}_${Date.now()}.xlsx`,
        this.displayRows,
        this.visibleColumns,
        this.profile.tableTitle
      )
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        if (this.planSheetMode || this.routingSheetMode) {
          if (this.routingSheetMode) {
            const data = await fetchMrpRoutingSheetGrid({
              page: this.page,
              pageSize: this.pageSize,
              projectCode: this.projectCode || undefined
            })
            this.rows = data.rows || []
            this.sheetWeeks = data.weeks || []
            this.total = data.total
            this.updatedAt = formatMrpClock()
            this.backendOk = true
            return
          }
          const params = {
            page: this.page,
            pageSize: this.pageSize,
            projectCode: this.projectCode || undefined,
            metric: this.metric && this.metric.trim() ? this.metric.trim() : undefined
          }
          const fid = parseInt(String(this.fileIdFilter || '').trim(), 10)
          if (!Number.isNaN(fid) && fid > 0) params.fileId = fid
          const data = await fetchMrpPlanSheetGrid(params)
          this.rows = data.rows || []
          this.sheetWeeks = data.weeks || []
          this.total = data.total
        } else {
          const params = {
            view: this.view,
            materialNo: this.materialNo || undefined,
            projectCode: this.projectCode || undefined,
            page: this.page,
            pageSize: this.pageSize
          }
          if (this.view === 'plan') {
            if (this.metric && this.metric.trim()) params.metric = this.metric.trim()
            const fid = parseInt(String(this.fileIdFilter || '').trim(), 10)
            if (!Number.isNaN(fid) && fid > 0) params.fileId = fid
          }
          const data = await fetchMrpInputQuery(params)
          this.rows = data.rows || []
          this.sheetWeeks = []
          this.total = data.total
        }
        this.updatedAt = formatMrpClock()
        this.backendOk = true
      } catch (e) {
        this.lastError = readMrpError(e)
        this.rows = []
      } finally {
        this.loading = false
      }
    },
    openUploadDialog() {
      this.uploadFile = null
      this.uploadVisible = true
    },
    onUploadChange(file) {
      const raw = file && file.raw
      this.uploadFile = raw instanceof File ? raw : null
    },
    formatQty(v) {
      if (v == null || v === '—' || v === '') return '—'
      const n = Number(v)
      if (Number.isNaN(n)) return String(v)
      return n.toLocaleString('zh-CN', { maximumFractionDigits: 3 })
    },
    formatBytes(n) {
      if (n == null || n < 0) return ''
      if (n < 1024) return `${n} B`
      if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`
      return `${(n / (1024 * 1024)).toFixed(1)} MB`
    },
    async onUploadSubmit() {
      if (!this.uploadFile) return
      this.uploading = true
      try {
        if (this.profile.showBaseUpload) {
          const data = await ingestMrpBaseData(this.uploadFile, this.profile.uploadView)
          const rows = data && data.rows != null ? data.rows : 0
          ElMessage.success(`已导入 ${rows} 行到 ${this.profile.uploadView}`)
          this.uploadVisible = false
          this.uploadFile = null
          this.page = 1
          // 只刷新本表行数与当前页，不再拉全表 meta（那要统计 5 张表，慢）
          try {
            const cnt = await fetchMrpInputCount(this.profile.uploadView)
            if (cnt && cnt.rows != null) {
              const key = STAT_KEY[this.view]
              if (key) this.inputStats = { ...this.inputStats, [key]: cnt.rows }
            }
          } catch (e) {
            // 统计失败不影响列表
          }
          await this.reload()
          return
        }
        const fileId = Math.floor(Date.now() / 1000)
        const period = autoUploadPeriodKey(this.uploadFile)
        const data = await ingestMpsPlanToProductionPlan(this.uploadFile, {
          fileId,
          period
        })
        const rows = data && data.rows != null ? data.rows : 0
        ElMessage.success(`已导入 ${rows} 行 · 月版本 ${period} · fileId=${data.fileId || fileId}`)
        this.uploadVisible = false
        this.uploadFile = null
        this.fileIdFilter = String(data.fileId || fileId)
        const meta = await fetchMrpMeta()
        this.inputStats = meta.inputStats || {}
        this.page = 1
        await this.reload()
      } catch (e) {
        ElMessage.error(readMrpError(e))
      } finally {
        this.uploading = false
      }
    }
  }
}
</script>

<style scoped>
.mrp-upload-dialog__head {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-right: 8px;
}
.mrp-upload-dialog__title {
  font-size: 16px;
  font-weight: 600;
  color: var(--wb-text, #202939);
}
.mrp-upload-dialog__sub {
  font-size: 12px;
  color: var(--wb-text-3, #9aa4b2);
}
.mrp-upload-dialog__body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.mrp-upload-dialog__tips {
  margin: 0;
  padding: 10px 12px 10px 28px;
  font-size: 12px;
  line-height: 1.55;
  color: var(--wb-text-2, #778397);
  background: var(--wb-primary-weak, #eef4fd);
  border: 1px solid var(--wb-primary-line, #cfe0f6);
  border-radius: var(--wb-radius-sm, 6px);
}
.mrp-upload-dialog__tips strong {
  color: var(--wb-text, #202939);
  font-weight: 600;
}
.mrp-upload-drop :deep(.el-upload) {
  width: 100%;
}
.mrp-upload-drop :deep(.el-upload-dragger) {
  width: 100%;
  padding: 28px 16px;
  border-radius: var(--wb-radius, 8px);
  border-color: var(--wb-line, #e9edf3);
  background: var(--wb-surface, #fff);
  transition: border-color 0.15s, background 0.15s;
}
.mrp-upload-drop :deep(.el-upload-dragger:hover) {
  border-color: var(--wb-primary, #3978d6);
  background: var(--wb-primary-weak, #eef4fd);
}
.mrp-upload-drop__icon {
  font-size: 40px;
  color: var(--wb-primary, #3978d6);
  margin-bottom: 8px;
}
.mrp-upload-drop__icon--ok {
  color: #3a9d6e;
}
.mrp-upload-drop__main {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 500;
  color: var(--wb-text, #202939);
}
.mrp-upload-drop__fname {
  word-break: break-all;
}
.mrp-upload-drop__hint {
  margin: 0;
  font-size: 12px;
  color: var(--wb-text-3, #9aa4b2);
}
.mrp-upload-dialog__meta {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 10px 12px;
  background: var(--wb-head-bg, #f6f8fb);
  border-radius: var(--wb-radius-sm, 6px);
  border: 1px solid var(--wb-line, #e9edf3);
}
.mrp-upload-meta-row {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
}
.mrp-upload-meta-row__k {
  width: 64px;
  flex-shrink: 0;
  color: var(--wb-text-3, #9aa4b2);
}
.mrp-upload-meta-row__v {
  flex: 1;
  font-weight: 600;
  color: var(--wb-text, #202939);
  font-variant-numeric: tabular-nums;
}
.mrp-upload-meta-row__v--muted {
  font-weight: 400;
  color: var(--wb-text-2, #778397);
}
.mrp-upload-dialog__foot {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>