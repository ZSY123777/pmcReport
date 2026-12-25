<template>
  <MrpPageChrome
    :title="title"
    :desc="profile.lead"
    :crumb="profile.eyebrow"
    :ledger="profile.ledger"
    :backend-ok="backendOk"
    :updated-at="updatedAt"
  >
    <template #header-extra>
      <el-tag v-if="runNo" effect="plain" size="small" round>批次 {{ runNo }}</el-tag>
      <el-tag effect="plain" size="small" round type="info">{{ scopeLabel }}</el-tag>
    </template>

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

    <template #kpis>
      <template v-if="profile.kpiMode === 'gap'">
        <div class="wb-stat">
          <span class="wb-stat__k">结果行数</span>
          <span class="wb-stat__v">{{ total ?? '—' }}<span class="wb-stat__suffix">筛选后</span></span>
        </div>
        <div class="wb-stat wb-stat--danger">
          <span class="wb-stat__k">缺口物料</span>
          <span class="wb-stat__v">{{ gapMaterialCount ?? '—' }}<span class="wb-stat__suffix">批次</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat wb-stat--danger">
          <span class="wb-stat__k">本页缺口行</span>
          <span class="wb-stat__v">{{ pageGapRows }}<span class="wb-stat__suffix">gap &gt; 0</span></span>
        </div>
      </template>
      <template v-else-if="profile.kpiMode === 'demand'">
        <div class="wb-stat">
          <span class="wb-stat__k">需求行数</span>
          <span class="wb-stat__v">{{ total ?? '—' }}<span class="wb-stat__suffix">筛选后</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">父件追溯行</span>
          <span class="wb-stat__v">{{ pageWithParent }}<span class="wb-stat__suffix">有 parent</span></span>
        </div>
      </template>
      <template v-else-if="profile.kpiMode === 'supply'">
        <div class="wb-stat">
          <span class="wb-stat__k">供给行数</span>
          <span class="wb-stat__v">{{ total ?? '—' }}<span class="wb-stat__suffix">筛选后</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat wb-stat--warn">
          <span class="wb-stat__k">来源类型</span>
          <span class="wb-stat__v">{{ pageSupplyTypes }}<span class="wb-stat__suffix">种类</span></span>
        </div>
      </template>
      <template v-else-if="profile.kpiMode === 'netting'">
        <div class="wb-stat">
          <span class="wb-stat__k">扣减行数</span>
          <span class="wb-stat__v">{{ total ?? '—' }}<span class="wb-stat__suffix">筛选后</span></span>
        </div>
        <div class="wb-stat wb-stat--danger">
          <span class="wb-stat__k">本页缺口行</span>
          <span class="wb-stat__v">{{ pageShortageRows }}<span class="wb-stat__suffix">shortage</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">涉及周次</span>
          <span class="wb-stat__v">{{ pageWeekCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
      </template>
      <template v-else-if="profile.kpiMode === 'exception'">
        <div class="wb-stat wb-stat--warn">
          <span class="wb-stat__k">例外条数</span>
          <span class="wb-stat__v">{{ total ?? '—' }}<span class="wb-stat__suffix">筛选后</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat wb-stat--danger">
          <span class="wb-stat__k">异常类型</span>
          <span class="wb-stat__v">{{ pageExceptionTypes }}<span class="wb-stat__suffix">种类</span></span>
        </div>
      </template>
      <template v-else>
        <div class="wb-stat">
          <span class="wb-stat__k">建议条数</span>
          <span class="wb-stat__v">{{ total ?? '—' }}<span class="wb-stat__suffix">筛选后</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">本页物料</span>
          <span class="wb-stat__v">{{ pageMaterialCount }}<span class="wb-stat__suffix">去重</span></span>
        </div>
        <div class="wb-stat wb-stat--warn">
          <span class="wb-stat__k">待确认</span>
          <span class="wb-stat__v">{{ pagePendingStatus }}<span class="wb-stat__suffix">status</span></span>
        </div>
      </template>
    </template>

    <template #filters>
      <div class="wb-filter__row" @keydown.enter="onSearch">
        <div class="wb-field wb-field--run">
          <label>运算批次</label>
          <el-select
            v-model="runNo"
            filterable
            placeholder="选择批次"
            style="flex: 1; min-width: 0"
            @change="onRunChange"
          >
            <el-option v-for="r in runOptions" :key="r.run_no" :label="runLabel(r)" :value="r.run_no" />
          </el-select>
        </div>
        <div class="wb-field wb-field--mat">
          <label>物料号</label>
          <el-input v-model="materialNo" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div v-if="profile.showProject" class="wb-field wb-field--proj">
          <label>项目代码</label>
          <el-input v-model="projectCode" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <el-checkbox
          v-if="profile.showGapOnly"
          v-model="gapOnly"
          size="small"
          label="仅显示有缺口"
        />
        <span class="wb-filter__spacer" />
        <div class="wb-filter__actions">
          <el-button @click="onReset">重置</el-button>
          <el-button type="primary" :icon="SearchIcon" :loading="loading" @click="onSearch">查询</el-button>
          <el-button
            v-if="profile.showRunDialog"
            type="primary"
            plain
            :loading="running"
            @click="triggerVisible = true"
          >
            执行 MRP 运算
          </el-button>
          <el-button v-if="profile.showRunDialog" size="small" link @click="goRunPage">运算参数页</el-button>
          <el-button v-if="!profile.showRunDialog" size="small" link @click="goRunPage">去运算触发页</el-button>
        </div>
      </div>
    </template>

    <template #table-bar>
      <div class="wb-card__title">
        <h2>{{ profile.tableTitle }}</h2>
        <span class="wb-card__count">共 {{ total ?? '—' }} 条</span>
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
        <MrpColumnSettings v-model="checkedCols" :columns="columns" />
        <el-button size="small" @click="rulesVisible = true">规则说明</el-button>
        <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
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

    <MrpDataTable
      :columns="visibleColumns"
      :rows="displayRows"
      :loading="loading"
      @selection-change="sel = $event"
    />

    <template #footer>
      <span class="wb-card__foot-hint">已选择 {{ sel.length }} 项</span>
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        background
        small
        layout="total, prev, pager, next, sizes"
        :total="total || 0"
        :page-sizes="[20, 50, 100, 200]"
        @current-change="reload"
        @size-change="onSizeChange"
      />
    </template>

    <template #after>
      <el-dialog v-model="triggerVisible" title="执行 MRP 运算" width="480px" :close-on-click-modal="false">
        <el-form label-width="90px">
          <el-form-item label="运算版本">
            <el-select v-model="trigger.calcVersion" style="width: 100%">
              <el-option v-for="v in calcVersions" :key="v" :label="v" :value="v" />
            </el-select>
          </el-form-item>
          <el-form-item label="快照日">
            <el-date-picker v-model="trigger.snapshotDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="计划起">
            <el-date-picker v-model="trigger.scopeStart" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
          <el-form-item label="计划止">
            <el-date-picker v-model="trigger.scopeEnd" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
          </el-form-item>
        </el-form>
        <template #footer>
          <el-button @click="triggerVisible = false">取消</el-button>
          <el-button type="primary" :loading="running" @click="onTrigger">开始运算</el-button>
        </template>
      </el-dialog>
    </template>
    <MrpRulesDialog v-model="rulesVisible" />
  </MrpPageChrome>
</template>

<script>
import { Search, Download } from '@element-plus/icons-vue'
import { markRaw } from 'vue'
import MrpPageChrome from './MrpPageChrome.vue'
import MrpDataTable from './MrpDataTable.vue'
import MrpColumnSettings from './MrpColumnSettings.vue'
import MrpRulesDialog from './MrpRulesDialog.vue'
import { loadMcScope } from '../pvaShared/mc'
import { fetchMrpMeta, fetchMrpQuery, fetchMrpRuns, readMrpError, runMrp } from './mrpApi'
import { QUERY_COLUMNS } from './queryColumns'
import { queryProfile } from './mrpPageProfiles'
import { exportMrpExcel, formatMrpClock, uniqueCount } from './mrpErpUtils'

export default {
  name: 'MrpQueryHome',
  components: { MrpPageChrome, MrpDataTable, MrpColumnSettings, MrpRulesDialog },
  props: {
    view: { type: String, required: true },
    title: { type: String, required: true },
    subtitle: { type: String, default: '' },
    gapOnlyDefault: { type: Boolean, default: false }
  },
  setup() {
    return { SearchIcon: markRaw(Search), DownloadIcon: markRaw(Download) }
  },
  data() {
    return {
      backendOk: false,
      scopeLabel: '加载中…',
      loading: false,
      lastError: '',
      runNo: '',
      runOptions: [],
      materialNo: '',
      projectCode: '',
      gapOnly: this.gapOnlyDefault,
      tableKw: '',
      rows: [],
      total: null,
      gapMaterialCount: null,
      page: 1,
      pageSize: 50,
      triggerVisible: false,
      rulesVisible: false,
      running: false,
      calcVersions: ['6+6 组合执行版', '光学投产-DP', '瓶颈分配-物料'],
      trigger: {
        calcVersion: '6+6 组合执行版',
        snapshotDate: '',
        scopeStart: '',
        scopeEnd: ''
      },
      updatedAt: '',
      sel: [],
      checkedCols: []
    }
  },
  computed: {
    profile() {
      return queryProfile(this.view)
    },
    columns() {
      return QUERY_COLUMNS[this.view] || []
    },
    visibleColumns() {
      if (!this.checkedCols.length) return this.columns
      return this.columns.filter((c) => this.checkedCols.includes(c.prop))
    },
    pageMaterialCount() {
      return uniqueCount(this.rows, 'material_no')
    },
    pageWeekCount() {
      return uniqueCount(this.rows, 'week_start')
    },
    pageGapRows() {
      return (this.rows || []).filter((r) => Number(r.gap_qty) > 0).length
    },
    pageShortageRows() {
      return (this.rows || []).filter((r) => Number(r.shortage_qty) > 0).length
    },
    pageWithParent() {
      return (this.rows || []).filter((r) => r.parent_material_no).length
    },
    pageSupplyTypes() {
      return uniqueCount(this.rows, 'supply_type')
    },
    pageExceptionTypes() {
      return uniqueCount(this.rows, 'exception_code')
    },
    pagePendingStatus() {
      return (this.rows || []).filter((r) => !r.status || String(r.status).includes('待')).length
    },
    displayRows() {
      const kw = this.tableKw.trim().toLowerCase()
      if (!kw) return this.rows || []
      return (this.rows || []).filter((r) => JSON.stringify(r).toLowerCase().includes(kw))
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
    const scope = await loadMcScope()
    this.scopeLabel = scope.label
    this.initTriggerDates()
    try {
      const meta = await fetchMrpMeta()
      this.backendOk = true
      if (meta.calcVersions?.length) this.calcVersions = meta.calcVersions
      if (meta.defaultCalcVersion) this.trigger.calcVersion = meta.defaultCalcVersion
    } catch (e) {
      this.backendOk = false
      this.lastError = readMrpError(e)
    }
    await this.loadRuns()
    if (this.runNo) await this.reload()
  },
  methods: {
    runLabel(r) {
      return `${r.run_no} · ${r.calc_version || ''} · ${r.status || ''}`
    },
    onReset() {
      this.materialNo = ''
      this.projectCode = ''
      this.tableKw = ''
      this.gapOnly = this.gapOnlyDefault
      this.page = 1
      if (!this.runNo && this.runOptions[0]) this.runNo = this.runOptions[0].run_no
      this.reload()
    },
    onSearch() {
      this.page = 1
      this.reload()
    },
    onExport() {
      exportMrpExcel(
        `${this.profile.exportName}_${this.runNo || 'batch'}.xlsx`,
        this.displayRows,
        this.visibleColumns,
        this.profile.tableTitle
      )
    },
    async loadRuns() {
      try {
        const data = await fetchMrpRuns(1, 50)
        this.runOptions = data.rows || []
        if (!this.runNo && data.latestRunNo) this.runNo = data.latestRunNo
      } catch (e) {
        this.lastError = readMrpError(e)
      }
    },
    onRunChange() {
      this.page = 1
      this.reload()
    },
    onSizeChange() {
      this.page = 1
      this.reload()
    },
    async reload() {
      if (!this.runNo) {
        this.lastError = '请先选择运算批次，或在「MRP 运算触发」页执行一次运算'
        return
      }
      this.loading = true
      this.lastError = ''
      try {
        const data = await fetchMrpQuery({
          view: this.view,
          runNo: this.runNo,
          materialNo: this.materialNo || undefined,
          projectCode: this.projectCode || undefined,
          gapOnly: this.gapOnly,
          page: this.page,
          pageSize: this.pageSize
        })
        this.rows = data.rows || []
        this.total = data.total
        this.gapMaterialCount = data.gapMaterialCount
        this.updatedAt = formatMrpClock()
        this.backendOk = true
      } catch (e) {
        this.lastError = readMrpError(e)
        this.rows = []
      } finally {
        this.loading = false
      }
    },
    goRunPage() {
      window.open('/pvaMrpRun/', '_blank')
    },
    initTriggerDates() {
      const d = new Date()
      const y = new Date(d)
      y.setDate(y.getDate() - 1)
      const day = d.getDay() || 7
      d.setDate(d.getDate() - day + 1)
      const start = d.toISOString().slice(0, 10)
      const end = new Date(d)
      end.setMonth(end.getMonth() + 12)
      this.trigger.snapshotDate = y.toISOString().slice(0, 10)
      this.trigger.scopeStart = start
      this.trigger.scopeEnd = end.toISOString().slice(0, 10)
    },
    async onTrigger() {
      this.running = true
      this.lastError = ''
      try {
        const out = await runMrp({
          calcVersion: this.trigger.calcVersion,
          snapshotDate: this.trigger.snapshotDate,
          scopeStart: this.trigger.scopeStart,
          scopeEnd: this.trigger.scopeEnd,
          runType: '全量'
        })
        this.triggerVisible = false
        await this.loadRuns()
        if (out.runNo) this.runNo = out.runNo
        this.page = 1
        await this.reload()
      } catch (e) {
        this.lastError = readMrpError(e)
      } finally {
        this.running = false
      }
    }
  }
}
</script>