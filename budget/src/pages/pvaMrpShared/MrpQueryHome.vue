<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">{{ title }}</h1>
          <p class="mp-sub">{{ subtitle }}</p>
        </div>
        <div class="mp-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
          <el-tag v-if="runNo" type="info" effect="plain" size="small">批次 {{ runNo }}</el-tag>
        </div>
      </header>

      <el-alert v-if="lastError" class="mp-alert" type="error" :title="lastError" show-icon closable @close="lastError = ''" />

      <section class="mp-toolbar">
        <el-select v-model="runNo" class="mrp-run-select" filterable placeholder="运算批次" @change="onRunChange">
          <el-option v-for="r in runOptions" :key="r.run_no" :label="runLabel(r)" :value="r.run_no" />
        </el-select>
        <el-input v-model="materialNo" class="mrp-kw" clearable placeholder="物料号" />
        <el-input
          v-if="showProject"
          v-model="projectCode"
          class="mrp-kw"
          clearable
          placeholder="项目代码"
        />
        <el-checkbox v-if="view === 'result'" v-model="gapOnly">仅缺口</el-checkbox>
        <el-button type="primary" :loading="loading" @click="reload">查询</el-button>
        <el-button type="danger" :loading="running" @click="triggerVisible = true">执行 MRP 运算</el-button>
        <el-button @click="goRunPage">运算参数页</el-button>
        <span v-if="total !== null" class="mp-hint">共 <b>{{ total }}</b> 行
          <template v-if="gapMaterialCount != null && view === 'result'">
            · 缺口物料 <b>{{ gapMaterialCount }}</b>
          </template>
        </span>
      </section>

      <el-table v-loading="loading" :data="rows" border stripe height="calc(100vh - 280px)" size="small">
        <el-table-column
          v-for="col in columns"
          :key="col.prop"
          :prop="col.prop"
          :label="col.label"
          :width="col.width"
          :min-width="col.minWidth"
          show-overflow-tooltip
        />
      </el-table>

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

      <div class="mrp-pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          layout="total, prev, pager, next, sizes"
          :total="total || 0"
          :page-sizes="[20, 50, 100, 200]"
          @current-change="reload"
          @size-change="onSizeChange"
        />
      </div>
    </div>
  </div>
</template>

<script>
import { loadMcScope } from '../pvaShared/mc'
import { fetchMrpMeta, fetchMrpQuery, fetchMrpRuns, readMrpError, runMrp } from './mrpApi'
import { QUERY_COLUMNS } from './queryColumns'

export default {
  name: 'MrpQueryHome',
  props: {
    view: { type: String, required: true },
    title: { type: String, required: true },
    subtitle: { type: String, default: '' },
    gapOnlyDefault: { type: Boolean, default: false }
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
      rows: [],
      total: null,
      gapMaterialCount: null,
      page: 1,
      pageSize: 50,
      triggerVisible: false,
      running: false,
      calcVersions: ['6+6 组合执行版', '光学投产-DP', '瓶颈分配-物料'],
      trigger: {
        calcVersion: '6+6 组合执行版',
        snapshotDate: '',
        scopeStart: '',
        scopeEnd: ''
      }
    }
  },
  computed: {
    columns() {
      return QUERY_COLUMNS[this.view] || []
    },
    showProject() {
      return this.view === 'result' || this.view === 'demand'
    }
  },
  async mounted() {
    const scope = await loadMcScope()
    this.scopeLabel = scope.label
    this.initTriggerDates()
    try {
      const meta = await fetchMrpMeta()
      this.backendOk = true
      if (meta.calcVersions && meta.calcVersions.length) this.calcVersions = meta.calcVersions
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
      const st = r.status || ''
      return `${r.run_no} · ${r.calc_version || ''} · ${st}`
    },
    async loadRuns() {
      try {
        const data = await fetchMrpRuns(1, 50)
        this.runOptions = data.rows || []
        if (!this.runNo && data.latestRunNo) {
          this.runNo = data.latestRunNo
        }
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

<style scoped>
.mp-page {
  padding: 20px 24px 32px;
  background: #f5f7fa;
  min-height: 100vh;
}
.mp-shell { max-width: 1440px; margin: 0 auto; }
.mp-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 16px;
}
.mp-title { font-size: 22px; font-weight: 600; color: #1f2d3d; }
.mp-sub { margin-top: 8px; font-size: 13px; color: #606266; line-height: 1.5; }
.mp-tags { display: flex; flex-wrap: wrap; gap: 8px; }
.mp-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.mrp-run-select { width: 280px; }
.mrp-kw { width: 140px; }
.mp-hint { font-size: 13px; color: #909399; margin-left: 8px; }
.mp-alert { margin-bottom: 12px; }
.mrp-pager { margin-top: 12px; display: flex; justify-content: flex-end; }
</style>