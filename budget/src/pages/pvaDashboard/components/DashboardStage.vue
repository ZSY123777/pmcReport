<template>
  <div class="dash dash-light-3d" :class="{ 'is-embed': embed }" :style="{ '--dash-bg': dashBg }">
    <div class="dash-hud-bg" aria-hidden="true">
      <div class="hud-bg-img"></div>
      <div class="hud-grid"></div>
      <div class="hud-glow"></div>
    </div>
    <DashboardHeader
      v-model:version-no="versionNo"
      :clock="clock"
      :version-options="versionOptions"
      :mc-scope="mcScope"
      :loading="loading"
      :kpi="kpi"
      @change-version="load"
      @refresh="load"
    />

    <div v-if="error" class="dash-error">{{ error }}</div>

    <div class="dash-stage" v-loading="loading" element-loading-background="rgba(232, 246, 255, 0.75)">
      <div class="stage-floor" aria-hidden="true"></div>

      <div class="stage-orbit-layer">
        <ReportOrbit3d
          ref="orbit3d"
          :nodes="orbitNodes"
          :kpi="kpi"
          :active-id="activeModule"
          :paused="!!expandedModule"
          @select="onOrbitSelect"
          @focus="onOrbitFocus"
          @depths="onOrbitDepths"
          @layout="onOrbitLayout"
          @dragging="onOrbitDragging"
          @orbit-angle="onOrbitAngle"
        />
        <p class="orbit-hint">{{ expandedModule ? '大图模式：点击扇区/折线/图例下钻 · 点 × 或空白处关闭' : '拖动地球旋转 · 点击卡片标题放大' }}</p>
      </div>

      <div
        v-if="!expandedModule"
        class="globe-click-zone"
        title="点击或拖动旋转"
        aria-label="点击或拖动地球旋转"
        @pointerdown.stop="onGlobePointerDown"
        @pointermove.stop="onGlobePointerMove"
        @pointerup.stop="onGlobePointerUp"
        @pointerleave.stop="onGlobePointerUp"
        @pointercancel.stop="onGlobePointerUp"
      ></div>

      <div v-if="expandedModule" class="expand-backdrop" @click="collapsePanel"></div>

      <div id="orbit-panels" class="orbit-panels-layer orbit-panels-front" :class="{ 'has-expanded': expandedModule, 'is-dragging': orbitDragging }">
        <DashboardDockPanel
          key="consume"
          ref="panelConsume"
          panel-ref="panelConsume"
          module-id="consume"
          title="库存消耗结构 · 百万元"
          :linked="isPanelFront('consume')"
          :is-front="isPanelFront('consume')"
          :is-expanded="expandedModule === 'consume'"
          :is-back="isPanelBack('consume')"
          :panel-style="orbitPanelStyle('consume')"
          dock-class="panel"
          @expand="expandPanel('consume')"
          @collapse="collapsePanel"
        >
          <template v-if="consumeDrill" #crumb>
            <button type="button" class="crumb" @click="consumeDrill = null; renderConsumePie()">← {{ consumeDrill }}</button>
          </template>
          <template #chart>
            <div ref="consumePie" class="chart chart-pie"></div>
          </template>
        </DashboardDockPanel>

        <DashboardDockPanel
          key="top"
          ref="panelTop"
          panel-ref="panelTop"
          module-id="top"
          title="项目价值 TOP10 · 百万元"
          :linked="isPanelFront('top')"
          :is-front="isPanelFront('top')"
          :is-expanded="expandedModule === 'top'"
          :is-back="isPanelBack('top')"
          :panel-style="orbitPanelStyle('top')"
          dock-class="panel"
          @expand="expandPanel('top')"
          @collapse="collapsePanel"
        >
          <template #chart>
            <div ref="topBar" class="chart chart-rank"></div>
          </template>
        </DashboardDockPanel>

        <DashboardDockPanel
          key="group"
          ref="panelGroup"
          panel-ref="panelGroup"
          module-id="group"
          title="产品组价值结构 · 库存 / WIP / OPO · 百万元"
          :linked="isPanelFront('group')"
          :is-front="isPanelFront('group')"
          :is-expanded="expandedModule === 'group'"
          :is-back="isPanelBack('group')"
          :panel-style="orbitPanelStyle('group')"
          dock-class="panel"
          @expand="expandPanel('group')"
          @collapse="collapsePanel"
        >
          <template v-if="barGroup" #crumb>
            <button type="button" class="crumb" @click="barGroup = ''; renderGroupBar()">← {{ barGroup }}</button>
          </template>
          <template #chart>
            <div ref="groupBar" class="chart chart-bar"></div>
          </template>
        </DashboardDockPanel>

        <DashboardDockPanel
          key="budget"
          ref="panelBudget"
          panel-ref="panelBudget"
          module-id="budget"
          title="预算使用率"
          :linked="isPanelFront('budget')"
          :is-front="isPanelFront('budget')"
          :is-expanded="expandedModule === 'budget'"
          :is-back="isPanelBack('budget')"
          :panel-style="orbitPanelStyle('budget')"
          dock-class="panel"
          @expand="expandPanel('budget')"
          @collapse="collapsePanel"
        >
          <template v-if="budgetGroup" #crumb>
            <button type="button" class="crumb" @click="budgetGroup = ''; renderBudget()">← {{ budgetGroup }}</button>
          </template>
          <template #chart>
            <div ref="budgetBar" class="chart chart-rank"></div>
          </template>
        </DashboardDockPanel>

        <DashboardDockPanel
          key="stockForm"
          ref="panelStock"
          panel-ref="panelStock"
          module-id="stockForm"
          title="库存形态 · 原材料 / 半成品 / 成品"
          :linked="isPanelFront('stockForm')"
          :is-front="isPanelFront('stockForm')"
          :is-expanded="expandedModule === 'stockForm'"
          :is-back="isPanelBack('stockForm')"
          :panel-style="orbitPanelStyle('stockForm')"
          dock-class="panel"
          @expand="expandPanel('stockForm')"
          @collapse="collapsePanel"
        >
          <template v-if="stockFormGroup" #crumb>
            <button type="button" class="crumb" @click="stockFormGroup = ''; renderStockForm()">← {{ stockFormGroup }}</button>
          </template>
          <template #chart>
            <div ref="stockFormBar" class="chart chart-bar-sm"></div>
          </template>
        </DashboardDockPanel>

        <DashboardDockPanel
          key="month"
          ref="panelMonth"
          panel-ref="panelMonth"
          module-id="month"
          title="物耗月度（已扣除工单预估待产出）· 百万元"
          :linked="isPanelFront('month')"
          :is-front="isPanelFront('month')"
          :is-expanded="expandedModule === 'month'"
          :is-back="isPanelBack('month')"
          :panel-style="orbitPanelStyle('month')"
          dock-class="panel"
          @expand="expandPanel('month')"
          @collapse="collapsePanel"
        >
          <template v-if="monthDrill" #crumb>
            <button type="button" class="crumb" @click="backMonth()">← 返回上一级</button>
          </template>
          <template #chart>
            <div ref="monthLine" class="chart chart-line"></div>
          </template>
        </DashboardDockPanel>

        <DashboardDockPanel
          key="fee"
          ref="panelFee"
          panel-ref="panelFee"
          module-id="fee"
          :title="`费用类 · ${formatYi(kpi.fee)} ${VALUE_UNIT}`"
          :linked="isPanelFront('fee')"
          :is-front="isPanelFront('fee')"
          :is-expanded="expandedModule === 'fee'"
          :is-back="isPanelBack('fee')"
          :panel-style="orbitPanelStyle('fee')"
          dock-class="panel"
          @expand="expandPanel('fee')"
          @collapse="collapsePanel"
        >
          <template v-if="feeDrill" #crumb>
            <button type="button" class="crumb" @click="feeDrill = null; renderFeePie()">← {{ feeDrill.name }}</button>
          </template>
          <template #chart>
            <div ref="feePie" class="chart chart-pie"></div>
          </template>
        </DashboardDockPanel>
      </div>
    </div>

    <el-drawer
      v-model="moduleDrawer"
      :title="moduleDrawerTitle"
      direction="btt"
      size="62%"
      class="module-drawer"
      @close="onDrawerClose"
    >
      <div v-if="activeModule === 'kpi'" class="drawer-kpi">
        <div class="drawer-kpi-row"><span>价值合计</span><b>{{ formatYi(kpi.total) }} {{ VALUE_UNIT }}</b></div>
        <div class="drawer-kpi-row"><span>库存</span><b>{{ formatYi(kpi.stock) }} {{ VALUE_UNIT }}</b><small>{{ pct(kpi.stock, kpi.total) }}</small></div>
        <div class="drawer-kpi-row"><span>WIP</span><b>{{ formatYi(kpi.wip) }} {{ VALUE_UNIT }}</b><small>{{ pct(kpi.wip, kpi.total) }}</small></div>
        <div class="drawer-kpi-row"><span>OPO</span><b>{{ formatYi(kpi.opo) }} {{ VALUE_UNIT }}</b><small>{{ pct(kpi.opo, kpi.total) }}</small></div>
        <div class="drawer-kpi-row"><span>原材料 / 半成品 / 成品</span><b>{{ formatYi(kpi.raw) }} / {{ formatYi(kpi.semi) }} / {{ formatYi(kpi.fin) }} {{ VALUE_UNIT }}</b></div>
      </div>
      <div v-else ref="moduleDrawerChart" class="drawer-chart"></div>
    </el-drawer>
  </div>
</template>

<script>
import * as echarts from 'echarts'
import {
  LIGHT,
  LIGHT_PALETTE,
  lightAxisX,
  lightAxisY,
  bar3DSeries,
  hBar3DSeries,
  line3DSeries,
  lightTooltip,
  pie3DOption,
  rose3DOption
} from '../chartThemeLight3d'
import { getPvaStats, getReport } from '../api/pva'
import { loadMcScope } from '../../pvaShared/mc'
import {
  COL_BUDGET, COL_FIN, COL_NONE, COL_NORMAL, COL_OPO, COL_RATE, COL_RAW,
  COL_SEMI, COL_SLOW, COL_STOCK, COL_TOTAL, COL_USED, COL_WIP,
  FEE_ITEMS, MONTH_DETAIL_COLS
} from '../../pvaShared/analysisFields'
import { collectVersionOptions, isLayerSection, isLeafProject } from '../../pvaShared/versions'
import { DASHBOARD_MODULES, MODULE_TITLES, pickFrontModule } from '../dashboard/modules'
import { BW, formatValue, labelValue, VALUE_UNIT } from '../dashboard/utils'
import {
  computePanelsFromTheta, formatPanelStyle, expandedPanelStyle, hiddenPanelStyle
} from '../dashboard/orbitLayout'
import ReportOrbit3d from './ReportOrbit3d.vue'
import DashboardHeader from './DashboardHeader.vue'
import DashboardDockPanel from './DashboardDockPanel.vue'

const MODULE_CHART_REF = {
  consume: 'consumePie',
  top: 'topBar',
  group: 'groupBar',
  budget: 'budgetBar',
  stockForm: 'stockFormBar',
  month: 'monthLine',
  fee: 'feePie'
}
const CHART_REF_TO_MODULE = Object.fromEntries(
  Object.entries(MODULE_CHART_REF).map(([id, ref]) => [ref, id])
)
const MODULE_RENDERERS = {
  consume: 'renderConsumePie',
  top: 'renderTopBar',
  group: 'renderGroupBar',
  budget: 'renderBudget',
  stockForm: 'renderStockForm',
  month: 'renderMonthLine',
  fee: 'renderFeePie'
}
const MODULE_PANEL_REF = {
  kpi: null,
  consume: 'panelConsume',
  top: 'panelTop',
  group: 'panelGroup',
  budget: 'panelBudget',
  stockForm: 'panelStock',
  month: 'panelMonth',
  fee: 'panelFee'
}

const MONTHS = MONTH_DETAIL_COLS
const THEME = LIGHT
const PALETTE = LIGHT_PALETTE

function num(v) {
  const n = Number(String(v ?? '').replace(/,/g, ''))
  return Number.isFinite(n) ? n : 0
}

function isSection(row) {
  return isLayerSection(row)
}

export default {
  name: 'DashboardStage',
  components: {
    ReportOrbit3d,
    DashboardHeader,
    DashboardDockPanel
  },
  data() {
    return {
      THEME: LIGHT,
      VALUE_UNIT,
      embed: false,
      loading: false,
      error: '',
      activeModule: '',
      frontModule: '',
      frontDepth: 0,
      expandedModule: '',
      orbitLayout: {},
      panelStyles: {},
      panelStyleFormatted: {},
      orbitDragging: false,
      _layoutMeta: {},
      _orbitTheta: 0,
      moduleDepths: {},
      moduleDrawer: false,
      moduleDrawerTitle: '',
      _depthResize: null,
      _layoutResize: null,
      clock: '',
      versionNo: '',
      versionOptions: [],
      stockOpen: true,
      barGroup: '',
      consumeDrill: null,
      feeDrill: null,
      budgetGroup: '',
      stockFormGroup: '',
      monthDrill: null,
      kpi: {
        total: 0, stock: 0, wip: 0, opo: 0,
        none: 0, slow: 0, normal: 0,
        raw: 0, semi: 0, fin: 0, fee: 0
      },
      feeParts: [],
      details: [],
      sections: [],
      mcScope: ''
    }
  },
  computed: {
    dashBg() {
      return `url(${process.env.BASE_URL}pvaDashboard/pva-dashboard-bg.png)`
    },
    orbitNodes() {
      return DASHBOARD_MODULES.map((m) => ({
        id: m.id,
        label: m.label,
        color: m.color,
        shape: m.shape
      }))
    },
  },
  async mounted() {
    this.embed = new URLSearchParams(window.location.search).get('embed') === '1'
    this.tickClock()
    this._clock = setInterval(this.tickClock, 1000)
    this._onResize = () => this.resizeAll()
    window.addEventListener('resize', this._onResize)
    await this.refreshMcScope()
    await this.loadVersions()
    await this.load()
  },
  beforeUnmount() {
    clearInterval(this._clock)
    if (this._resizeTimer) clearTimeout(this._resizeTimer)
    window.removeEventListener('resize', this._onResize)
    this.disposeAll()
  },
  methods: {
    async refreshMcScope() {
      const scope = await loadMcScope()
      this.mcScope = scope.label
    },
    tickClock() {
      const d = new Date()
      const p = (n) => String(n).padStart(2, '0')
      this.clock = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} | ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
    },
    formatYi(v) {
      return formatValue(v)
    },
    labelYi(v) {
      return labelValue(v)
    },
    hasValue(item) {
      return num(item.stock) + num(item.wip) + num(item.opo) > 0
    },
    hasStockForm(item) {
      return num(item.raw) + num(item.semi) + num(item.fin) > 0
    },
    hasConsume(item) {
      return num(item.none) + num(item.slow) + num(item.normal) > 0
    },
    hasMonth(item) {
      return (item.months || []).some((v) => Math.abs(num(v)) > 0)
    },
    pct(part, all) {
      if (!all) return '—'
      return `${((num(part) / num(all)) * 100).toFixed(1)}%`
    },
    onOrbitFocus(id) {
      if (!this.moduleDrawer && id) this.activeModule = id
    },
    onOrbitDragging(active) {
      this.orbitDragging = !!active
      if (!active) {
        this.$nextTick(() => {
          const { id, depth } = pickFrontModule(this.moduleDepths)
          if (id) {
            this.frontModule = id
            this.frontDepth = depth
          }
          this.resizeAll()
        })
      }
    },
    onOrbitAngle({ theta, proj }) {
      if (this.expandedModule || theta === undefined) return
      this._orbitTheta = theta
      if (proj) {
        const meta = this._layoutMeta || (this._layoutMeta = {})
        Object.entries(proj).forEach(([id, p]) => {
          if (!meta[id]) meta[id] = {}
          meta[id].sx = p.sx
          meta[id].sy = p.sy
        })
      }
      this._applyPanelsFromTheta(theta)
    },
    onOrbitLayout(layout) {
      if (this.expandedModule || !layout) return
      const meta = this._layoutMeta || (this._layoutMeta = {})
      const depths = {}
      Object.entries(layout).forEach(([id, lay]) => {
        meta[id] = {
          depth: lay.depth,
          behindGlobe: lay.behindGlobe,
          sx: lay.sx,
          sy: lay.sy
        }
        depths[id] = lay.depth
      })
      this.moduleDepths = depths
      const { id, depth } = pickFrontModule(depths)
      if (id && !this.orbitDragging) {
        this.frontModule = id
        this.frontDepth = depth
      }
      if (this._orbitTheta !== undefined) {
        this._applyPanelsFromTheta(this._orbitTheta)
      }
    },
    _syncPanelStyleFormatted(next) {
      const formatted = {}
      Object.entries(next).forEach(([id, s]) => {
        formatted[id] = formatPanelStyle(s)
      })
      this.panelStyleFormatted = formatted
    },
    _applyPanelsFromTheta(theta) {
      const next = computePanelsFromTheta(theta, this._layoutMeta)
      this.panelStyles = next
      this._syncPanelStyleFormatted(next)
    },
    onOrbitDepths(depths) {
      this.moduleDepths = { ...depths }
    },
    isPanelFront(id) {
      const d = this.panelStyles[id]?.depth ?? 0
      return id === this.frontModule && d > 0.45
    },
    isPanelBack(id) {
      if (this.expandedModule === id) return false
      return !!this.panelStyles[id]?.behindLayer
    },
    orbitPanelStyle(id) {
      if (this.expandedModule) {
        return id === this.expandedModule ? expandedPanelStyle() : hiddenPanelStyle()
      }
      return this.panelStyleFormatted[id] || formatPanelStyle(this.panelStyles[id])
    },
    renderModuleChart(moduleId) {
      const fn = MODULE_RENDERERS[moduleId]
      if (fn && this[fn]) this[fn]()
    },
    resizeModuleChart(moduleId) {
      const ref = MODULE_CHART_REF[moduleId]
      const el = this.getChartEl(ref)
      if (!el) return
      const chart = echarts.getInstanceByDom(el)
      chart?.resize()
    },
    expandPanel(id) {
      if (!id || this.expandedModule === id) return
      this.expandedModule = id
      this.frontModule = id
      this.activeModule = id
      this.$nextTick(() => {
        this.renderModuleChart(id)
        requestAnimationFrame(() => {
          this.resizeModuleChart(id)
        })
      })
    },
    collapsePanel() {
      const prev = this.expandedModule
      if (!prev) return
      this.expandedModule = ''
      this.$refs.orbit3d?.unlock()
      this.$nextTick(() => {
        this.renderModuleChart(prev)
        requestAnimationFrame(() => this.resizeAll())
      })
    },
    getChartEl(refName) {
      const el = this.$refs[refName]
      return Array.isArray(el) ? el[0] : el
    },
    onOrbitSelect(id) {
      if (!id || id === 'kpi') return
      this.activeModule = id
    },
    onGlobePointerDown(e) {
      this._globeDragEl = e.currentTarget
      this._globeDragEl?.setPointerCapture?.(e.pointerId)
      this.$refs.orbit3d?.onPointerDown(e, this._globeDragEl)
    },
    onGlobePointerMove(e) {
      this.$refs.orbit3d?.onPointerMove(e)
    },
    onGlobePointerUp(e) {
      this._globeDragEl?.releasePointerCapture?.(e.pointerId)
      this._globeDragEl = null
      this.$refs.orbit3d?.onPointerUp(e)
    },
    onDrawerClose() {
      this.$refs.orbit3d?.unlock()
      const inst = echarts.getInstanceByDom(this.$refs.moduleDrawerChart)
      if (inst) inst.dispose()
    },
    scrollToPanel(id) {
      const refName = MODULE_PANEL_REF[id]
      if (!refName) return
      const comp = this.$refs[refName]
      const node = comp?.$el || (Array.isArray(comp) ? comp[0]?.$el : comp)
      node?.scrollIntoView?.({ behavior: 'smooth', block: 'nearest' })
    },
    cloneChartToDrawer(id) {
      const srcRef = MODULE_CHART_REF[id]
      const cached = this._chartOptions?.[srcRef]
      const dstEl = this.$refs.moduleDrawerChart
      if (!cached || !dstEl) {
        this.$nextTick(() => this.cloneChartToDrawer(id))
        return
      }
      let dst = echarts.getInstanceByDom(dstEl)
      if (dst) dst.dispose()
      dst = echarts.init(dstEl)
      this._charts = this._charts || []
      this._charts.push(dst)
      this._applyChart(dstEl, cached.option, cached.onClick, { replace: true, animate: false })
      dst.resize()
    },
    layerOf(row) {
      const parent = String(row._parent || '')
      if (parent === 'coherent') return '相干'
      if (parent === 'non-coherent') return '非相干'
      return String(row['产品组'] || '') === '相干' ? '相干' : '非相干'
    },
    projectName(row) {
      return String(row['项目清单'] || row['项目2-合并'] || '')
    },
    async loadVersions() {
      try {
        const res = await getPvaStats()
        const picked = collectVersionOptions(res.data?.data || [])
        this.versionOptions = picked.options
        if (picked.preferred) this.versionNo = picked.preferred
      } catch (e) {
        this.versionOptions = []
      }
    },
    async load() {
      if (!this.versionNo) return
      this.loading = true
      this.error = ''
      this.barGroup = ''
      this.consumeDrill = null
      this.feeDrill = null
      this.budgetGroup = ''
      this.stockFormGroup = ''
      this.monthDrill = null
      try {
        // 只读分析汇总-PDM，与查询页同一接口、同一列名，不在前端重算。
        const res = await getReport('analysisSummary', this.versionNo, 20000)
        const rows = res.data?.data?.rows || []
        this.sections = rows.filter(isSection)
        this.details = rows.filter(isLeafProject)
        this.computeKpi()
        await this.$nextTick()
        this.renderCharts()
      } catch (e) {
        this.error = e.response?.data?.message || e.message || '读取分析汇总失败'
      } finally {
        this.loading = false
      }
    },
    computeKpi() {
      const src = this.sections.length ? this.sections : this.details
      const sum = (key) => src.reduce((acc, row) => acc + num(row[key]), 0)
      this.kpi = {
        total: sum(COL_TOTAL),
        stock: sum(COL_STOCK),
        wip: sum(COL_WIP),
        opo: sum(COL_OPO),
        none: sum(COL_NONE),
        slow: sum(COL_SLOW),
        normal: sum(COL_NORMAL),
        raw: sum(COL_RAW),
        semi: sum(COL_SEMI),
        fin: sum(COL_FIN),
        fee: FEE_ITEMS.reduce((acc, item) => acc + sum(item.key), 0)
      }
      this.feeParts = FEE_ITEMS
        .map((item, idx) => ({
          name: item.name,
          value: sum(item.key),
          itemStyle: { color: PALETTE[idx % PALETTE.length] }
        }))
        .filter((item) => item.value > 0)
    },
    renderCharts() {
      this.renderGroupBar()
      this.renderTopBar()
      this.renderConsumePie()
      this.renderStockForm()
      this.renderFeePie()
      this.renderMonthLine()
      this.renderBudget()
      this.$nextTick(() => this.resizeAll())
    },
    normalizeGroup(group) {
      const name = String(group || 'NA')
      return name.includes('成研') ? '其他' : name
    },
    metricOf(row) {
      return {
        name: this.projectName(row),
        group: this.normalizeGroup(row['产品组']),
        layer: this.layerOf(row),
        stock: num(row[COL_STOCK]),
        raw: num(row[COL_RAW]),
        semi: num(row[COL_SEMI]),
        fin: num(row[COL_FIN]),
        wip: num(row[COL_WIP]),
        opo: num(row[COL_OPO]),
        none: num(row[COL_NONE]),
        slow: num(row[COL_SLOW]),
        normal: num(row[COL_NORMAL]),
        total: num(row[COL_TOTAL]),
        fee: FEE_ITEMS.reduce((acc, item) => acc + num(row[item.key]), 0),
        budget: num(row[COL_BUDGET]),
        used: num(row[COL_USED]),
        rate: num(row[COL_RATE]),
        months: MONTHS.map((col) => num(row[col]))
      }
    },
    groupRows(rows) {
      const src = rows || this.details
      const map = {}
      src.forEach((row) => {
        const item = this.metricOf(row)
        const name = item.group
        if (!map[name]) {
          map[name] = {
            name, stock: 0, raw: 0, semi: 0, fin: 0, wip: 0, opo: 0, none: 0, slow: 0, normal: 0,
            total: 0, fee: 0, budget: 0, used: 0, months: MONTHS.map(() => 0)
          }
        }
        const g = map[name]
        g.stock += item.stock
        g.raw += item.raw
        g.semi += item.semi
        g.fin += item.fin
        g.wip += item.wip
        g.opo += item.opo
        g.none += item.none
        g.slow += item.slow
        g.normal += item.normal
        g.total += item.total
        g.fee += item.fee
        g.budget += item.budget
        g.used += item.used
        item.months.forEach((v, i) => { g.months[i] += v })
      })
      const order = Object.keys(map)
      return order
        .map((name) => map[name])
        .sort((a, b) => {
          const rank = this.groupRank(a.name) - this.groupRank(b.name)
          if (rank !== 0) return rank
          return num(b.total) - num(a.total)
        })
    },
    groupRank(name) {
      const group = String(name || '')
      if (group.startsWith('1.6T')) return 0
      if (group === '相干') return 80
      if (group === '其他' || group === 'NA') return 90
      return 40
    },
    layerRows() {
      const map = {}
      this.details.forEach((row) => {
        const item = this.metricOf(row)
        const name = item.layer
        if (!map[name]) {
          map[name] = { name, stock: 0, wip: 0, opo: 0, none: 0, slow: 0, normal: 0, total: 0, fee: 0, months: MONTHS.map(() => 0) }
        }
        const g = map[name]
        g.stock += item.stock
        g.wip += item.wip
        g.opo += item.opo
        g.none += item.none
        g.slow += item.slow
        g.normal += item.normal
        g.total += item.total
        g.fee += item.fee
        item.months.forEach((v, i) => { g.months[i] += v })
      })
      return ['非相干', '相干'].map((name) => map[name] || { name, stock: 0, wip: 0, opo: 0, months: MONTHS.map(() => 0) })
    },
    projectRows(rows) {
      return (rows || this.details)
        .map((row) => this.metricOf(row))
        .filter((x) => x.name)
    },
    /** 按金额从高到低；末层下钻只取 TOP10 */
    sortByValueDesc(items, field = 'total') {
      return (items || []).slice().sort((a, b) => num(b[field]) - num(a[field]))
    },
    topByValue(items, field = 'total', limit = 10) {
      return this.sortByValueDesc(items, field).slice(0, limit)
    },
    chartScale(refName) {
      const mod = CHART_REF_TO_MODULE[refName]
      if (!mod || this.expandedModule !== mod) return 1
      return 1.9
    },
    sFont(base, refName) {
      return Math.round(base * this.chartScale(refName))
    },
    barLabel(dense, chartMax, refName = '') {
      const max = num(chartMax)
      return {
        show: !dense,
        position: 'top',
        fontSize: this.sFont(10, refName),
        color: THEME.label,
        formatter: (p) => {
          const y = num(p.value) / BW
          if (!Number.isFinite(y) || Math.abs(y) < 5) return ''
          if (max > 0 && num(p.value) < max * 0.08) return ''
          return y.toFixed(2)
        }
      }
    },
    barAxisLabel(count, refName = '') {
      return {
        color: THEME.muted,
        fontSize: this.sFont(10, refName),
        rotate: count > 5 ? 32 : 0,
        interval: 0,
        hideOverlap: true,
        width: count > 8 ? 64 : 80,
        overflow: 'truncate'
      }
    },
    valueItems(items) {
      return (items || []).filter((item) => this.hasValue(item))
    },
    consumeItems(items) {
      return (items || []).filter((item) => this.hasConsume(item))
    },
    monthItems(items) {
      return (items || []).filter((item) => this.hasMonth(item))
    },
    renderGroupedBars(refName, items, onClick, series) {
      const defs = series || [
        { name: '库存', key: 'stock', color: THEME.stock },
        { name: 'WIP', key: 'wip', color: THEME.wip },
        { name: 'OPO', key: 'opo', color: THEME.opo }
      ]
      const zoom = items.length > 8
      const dense = items.length > 4
      const chartMax = Math.max(1, ...items.flatMap((g) => defs.map((s) => num(g[s.key]))))
      const label = this.barLabel(dense, chartMax, refName)
      const labelLayout = { hideOverlap: true }
      const scale = this.chartScale(refName)
      this.setChart(refName, {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ` ${VALUE_UNIT}` },
        legend: {
          data: defs.map((s) => s.name),
          top: 0,
          textStyle: { color: THEME.muted, fontSize: this.sFont(12, refName) },
          itemWidth: Math.round(14 * scale),
          itemHeight: Math.round(10 * scale)
        },
        grid: {
          left: 52 + scale * 18,
          right: 16 + scale * 8,
          top: 28 + scale * 8,
          bottom: zoom ? 52 + scale * 8 : 40 + scale * 6
        },
        dataZoom: zoom ? [{ type: 'inside', xAxisIndex: 0 }, { type: 'slider', height: 14 + scale * 4, bottom: 4 }] : [],
        xAxis: lightAxisX({
          type: 'category',
          data: items.map((g) => g.name),
          axisLabel: this.barAxisLabel(items.length, refName)
        }),
        yAxis: lightAxisY({
          type: 'value',
          axisLabel: { formatter: (v) => this.labelYi(v), fontSize: this.sFont(10, refName) }
        }),
        series: defs.flatMap((s, idx) => bar3DSeries(
          s.name,
          items.map((g) => g[s.key]),
          s.color,
          idx,
          label,
          labelLayout
        ))
      }, onClick)
    },
    renderGroupBar() {
      const leaf = !!this.barGroup
      const raw = this.valueItems(leaf
        ? this.projectRows(this.details.filter((r) => this.normalizeGroup(r['产品组']) === this.barGroup))
        : this.groupRows())
      const items = leaf ? this.topByValue(raw, 'total', 10) : this.sortByValueDesc(raw, 'total')
      this.renderGroupedBars('groupBar', items, (params) => {
        if (this.barGroup || !params.name) return
        this.barGroup = params.name
        this.renderGroupBar()
      })
    },
    renderTopBar() {
      const top = this.topByValue(
        this.projectRows().filter((x) => x.total > 0),
        'total',
        10
      ).reverse()
      const refName = 'topBar'
      const scale = this.chartScale(refName)
      this.setChart(refName, {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ` ${VALUE_UNIT}` },
        grid: {
          left: 118 + scale * 24,
          right: 58 + scale * 12,
          top: 8 + scale * 6,
          bottom: 8 + scale * 6
        },
        xAxis: lightAxisY({
          type: 'value',
          axisLabel: { formatter: (v) => this.labelYi(v), fontSize: this.sFont(10, refName) }
        }),
        yAxis: lightAxisX({
          type: 'category',
          data: top.map((x) => x.name),
          axisLabel: {
            color: THEME.text,
            width: 110 + scale * 40,
            overflow: 'truncate',
            fontSize: this.sFont(10, refName)
          }
        }),
        series: hBar3DSeries(top.map((x) => x.total)).map((s, idx) => ({
          ...s,
          label: idx === 0 ? {
            show: true,
            position: 'right',
            color: THEME.label,
            fontSize: this.sFont(10, refName),
            formatter: (p) => this.labelYi(p.value)
          } : undefined,
          labelLayout: idx === 0 ? { hideOverlap: true } : undefined
        }))
      })
    },
    renderConsumePie() {
      if (this.consumeDrill) {
        const field = this.consumeDrill === '无法消耗' ? 'none'
          : this.consumeDrill === '缓慢消耗' ? 'slow' : 'normal'
        const items = this.topByValue(
          this.projectRows().filter((x) => num(x[field]) > 0),
          field,
          10
        )
        this.renderRankBars('consumePie', items, field)
        return
      }
      this.setChart('consumePie', {
        tooltip: {
          trigger: 'item',
          formatter: (p) => `${p.name}<br/>${this.formatYi(p.value)} ${VALUE_UNIT} (${p.percent}%)`
        },
        ...pie3DOption([
          { name: '无法消耗', value: this.kpi.none, itemStyle: { color: THEME.none } },
          { name: '缓慢消耗', value: this.kpi.slow, itemStyle: { color: THEME.slow } },
          { name: '正常消耗', value: this.kpi.normal, itemStyle: { color: THEME.normal } }
        ], (p) => `${p.name}\n${this.labelYi(p.value)}${VALUE_UNIT} ${p.percent}%`, this.chartScale('consumePie'))
      }, (params) => {
        if (!params.name) return
        this.consumeDrill = params.name
        this.renderConsumePie()
      })
    },
    renderStockForm() {
      const leaf = !!this.stockFormGroup
      const raw = (leaf
        ? this.projectRows(this.details.filter((r) => this.normalizeGroup(r['产品组']) === this.stockFormGroup))
        : this.groupRows()
      ).filter((item) => this.hasStockForm(item))
      const items = leaf ? this.topByValue(raw, 'total', 10) : this.sortByValueDesc(raw, 'total')
      this.renderGroupedBars('stockFormBar', items, (params) => {
        if (this.stockFormGroup || !params.name) return
        this.stockFormGroup = params.name
        this.renderStockForm()
      }, [
        { name: '原材料', key: 'raw', color: THEME.raw },
        { name: '半成品', key: 'semi', color: THEME.semi },
        { name: '成品', key: 'fin', color: THEME.fin }
      ])
    },
    renderFeePie() {
      if (this.feeDrill) {
        const key = this.feeDrill.key
        const ranked = this.topByValue(
          this.details
            .map((row) => ({ name: this.projectName(row), value: num(row[key]) }))
            .filter((x) => x.name && x.value > 0),
          'value',
          10
        )
        this.renderRankBars('feePie', ranked, 'value')
        return
      }
      this.setChart('feePie', {
        tooltip: {
          trigger: 'item',
          formatter: (p) => `${p.name}<br/>${this.formatYi(p.value)} ${VALUE_UNIT} (${p.percent}%)`
        },
        ...rose3DOption(this.feeParts, this.chartScale('feePie'))
      }, (params) => {
        const hit = FEE_ITEMS.find((item) => item.name === params.name)
        if (!hit) return
        this.feeDrill = hit
        this.renderFeePie()
      })
    },
    monthSeries(items, dashedNames, refName = 'monthLine') {
      const dash = new Set(dashedNames || [])
      return items.map((item, idx) => {
        const color = PALETTE[idx % PALETTE.length]
        const base = line3DSeries(item.name, item.months, color, dash.has(item.name))
        base.endLabel = {
          show: items.length <= 4,
          color: THEME.label,
          fontSize: this.sFont(10, refName),
          formatter: (p) => `${p.seriesName} ${this.labelYi(p.value)}`
        }
        if (dash.has(item.name)) {
          base.areaStyle = undefined
        }
        return base
      })
    },
    backMonth() {
      if (this.monthDrill && this.monthDrill.group) {
        this.monthDrill = { layer: this.monthDrill.layer }
      } else {
        this.monthDrill = null
      }
      this.renderMonthLine()
    },
    renderMonthLine() {
      let items
      const dashed = []
      if (this.monthDrill && this.monthDrill.group) {
        items = this.topByValue(
          this.monthItems(this.projectRows(this.details.filter((r) =>
            this.normalizeGroup(r['产品组']) === this.monthDrill.group
          ))).map((item) => ({
            ...item,
            _monthSum: (item.months || []).reduce((acc, v) => acc + num(v), 0)
          })),
          '_monthSum',
          10
        )
      } else if (this.monthDrill && this.monthDrill.layer) {
        items = this.sortByValueDesc(
          this.monthItems(this.groupRows(this.details.filter((r) => this.layerOf(r) === this.monthDrill.layer))),
          'total'
        )
      } else {
        items = this.layerRows()
      }
      const refName = 'monthLine'
      const scale = this.chartScale(refName)
      this.setChart(refName, {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ` ${VALUE_UNIT}` },
        legend: {
          type: 'scroll',
          top: 0,
          selectedMode: false,
          textStyle: { color: THEME.muted, fontSize: this.sFont(11, refName) },
          itemWidth: Math.round(14 * scale),
          itemHeight: Math.round(10 * scale)
        },
        grid: {
          left: 52 + scale * 16,
          right: 88 + scale * 12,
          top: 28 + scale * 10,
          bottom: 22 + scale * 8
        },
        xAxis: lightAxisX({
          type: 'category',
          data: MONTHS.map((_, i) => `${i + 1}月`),
          boundaryGap: false,
          axisLabel: { fontSize: this.sFont(10, refName) }
        }),
        yAxis: lightAxisY({
          type: 'value',
          axisLabel: { formatter: (v) => this.labelYi(v), fontSize: this.sFont(10, refName) }
        }),
        series: this.monthSeries(items, dashed, refName)
      }, (params) => {
        const name = params.seriesName
          || (params.componentType === 'legend' ? params.name : '')
        if (!name) return
        if (!this.monthDrill) {
          if (name !== '非相干' && name !== '相干') return
          this.monthDrill = { layer: name }
          this.renderMonthLine()
        } else if (!this.monthDrill.group) {
          this.monthDrill = { layer: this.monthDrill.layer, group: name }
          this.renderMonthLine()
        }
      })
    },
    renderBudget() {
      const refName = 'budgetBar'
      const scale = this.chartScale(refName)
      const rateOf = (item) => item.budget > 0 ? (item.used / item.budget) * 100 : 0
      if (this.budgetGroup) {
        const items = this.topByValue(
          this.projectRows(this.details.filter((r) => this.normalizeGroup(r['产品组']) === this.budgetGroup))
            .filter((x) => x.budget > 0 || x.used > 0)
            .map((x) => ({ ...x, rate: rateOf(x) })),
          'rate',
          10
        ).sort((a, b) => b.rate - a.rate)
        this.setChart(refName, {
          tooltip: {
            trigger: 'axis',
            formatter: (params) => {
              const name = params[0] && params[0].name
              const item = items.find((x) => x.name === name)
              if (!item) return ''
              return `${item.name}<br/>预算 ${this.formatYi(item.budget)} ${VALUE_UNIT}<br/>已用 ${this.formatYi(item.used)} ${VALUE_UNIT}<br/>使用率 ${item.rate.toFixed(1)}%`
            }
          },
          grid: {
            left: 88 + scale * 28,
            right: 48 + scale * 16,
            top: 8 + scale * 8,
            bottom: 8 + scale * 8
          },
          xAxis: lightAxisY({
            type: 'value',
            axisLabel: { formatter: (v) => `${v}%`, fontSize: this.sFont(10, refName) }
          }),
          yAxis: lightAxisX({
            type: 'category',
            data: items.map((x) => x.name),
            axisLabel: {
              color: THEME.text,
              width: 80 + scale * 50,
              overflow: 'truncate',
              fontSize: this.sFont(10, refName)
            }
          }),
          series: hBar3DSeries(
            items.map((x) => Number(x.rate.toFixed(1))),
            () => [THEME.rateFrom, THEME.rateTo]
          ).map((s, idx) => ({
            ...s,
            label: idx === 0 ? {
              show: true,
              position: 'right',
              color: THEME.label,
              fontSize: this.sFont(10, refName),
              formatter: (p) => `${p.value}%`
            } : undefined,
            labelLayout: idx === 0 ? { hideOverlap: true } : undefined
          }))
        })
        return
      }
      const items = this.groupRows()
        .filter((g) => g.budget > 0)
        .map((g) => ({ ...g, rate: rateOf(g) }))
        .sort((a, b) => b.rate - a.rate)
      this.setChart(refName, {
        tooltip: {
          trigger: 'axis',
          formatter: (params) => {
            const name = params[0] && params[0].name
            const item = items.find((x) => x.name === name)
            if (!item) return ''
            return `${item.name}<br/>预算 ${this.formatYi(item.budget)} ${VALUE_UNIT}<br/>已用 ${this.formatYi(item.used)} ${VALUE_UNIT}<br/>使用率 ${item.rate.toFixed(1)}%`
          }
        },
        grid: {
          left: 88 + scale * 28,
          right: 48 + scale * 16,
          top: 8 + scale * 8,
          bottom: 8 + scale * 8
        },
        xAxis: lightAxisY({
          type: 'value',
          axisLabel: { formatter: (v) => `${v}%`, fontSize: this.sFont(10, refName) }
        }),
        yAxis: lightAxisX({
          type: 'category',
          data: items.map((x) => x.name),
          axisLabel: {
            color: THEME.text,
            width: 80 + scale * 50,
            overflow: 'truncate',
            fontSize: this.sFont(10, refName)
          }
        }),
        series: hBar3DSeries(
          items.map((x) => Number(x.rate.toFixed(1))),
          () => [THEME.rateFrom, THEME.rateTo]
        ).map((s, idx) => ({
          ...s,
          label: idx === 0 ? {
            show: true,
            position: 'right',
            color: THEME.label,
            fontSize: this.sFont(10, refName),
            formatter: (p) => `${p.value}%`
          } : undefined,
          labelLayout: idx === 0 ? { hideOverlap: true } : undefined
        }))
      }, (params) => {
        if (!params.name) return
        this.budgetGroup = params.name
        this.renderBudget()
      })
    },
    renderRankBars(refName, items, field) {
      const list = (items || []).slice().reverse()
      const values = list.map((x) => num(x[field]))
      const scale = this.chartScale(refName)
      this.setChart(refName, {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ` ${VALUE_UNIT}` },
        grid: {
          left: 118 + scale * 24,
          right: 58 + scale * 12,
          top: 8 + scale * 8,
          bottom: 8 + scale * 8
        },
        xAxis: lightAxisY({
          type: 'value',
          axisLabel: { formatter: (v) => this.labelYi(v), fontSize: this.sFont(10, refName) }
        }),
        yAxis: lightAxisX({
          type: 'category',
          data: list.map((x) => x.name),
          axisLabel: {
            color: THEME.text,
            width: 110 + scale * 40,
            overflow: 'truncate',
            fontSize: this.sFont(10, refName)
          }
        }),
        series: hBar3DSeries(values, (i) => {
          const c = PALETTE[i % PALETTE.length]
          return [c, THEME.topTo]
        }).map((s, idx) => ({
          ...s,
          label: idx === 0 ? {
            show: true,
            position: 'right',
            color: THEME.label,
            fontSize: this.sFont(10, refName),
            formatter: (p) => this.labelYi(p.value)
          } : undefined,
          labelLayout: idx === 0 ? { hideOverlap: true } : undefined
        }))
      })
    },
    _applyChart(el, option, onClick, opts = {}) {
      if (!el) return null
      const { replace = true, animate = false, refName = '' } = opts
      const scale = refName ? this.chartScale(refName) : 1
      let chart = echarts.getInstanceByDom(el)
      if (!chart) {
        chart = echarts.init(el)
        this._charts = this._charts || []
        this._charts.push(chart)
      }
      chart.setOption({
        backgroundColor: 'transparent',
        textStyle: { color: THEME.text, fontSize: Math.round(12 * scale) },
        animation: animate,
        animationDuration: animate ? 720 : 0,
        animationDurationUpdate: animate ? 720 : 0,
        animationEasing: 'cubicOut',
        ...option,
        tooltip: {
          ...lightTooltip({ textStyle: { fontSize: Math.round(13 * scale) } }),
          ...(option.tooltip || {})
        }
      }, replace)
      chart.off('click')
      if (onClick) chart.on('click', onClick)
      return chart
    },
    setChart(refName, option, onClick) {
      this._chartOptions = this._chartOptions || {}
      this._chartOptions[refName] = { option, onClick }
      this._applyChart(this.getChartEl(refName), option, onClick, { refName })
    },
    resizeAll() {
      ;(this._charts || []).forEach((c) => c.resize())
    },
    disposeAll() {
      ;(this._charts || []).forEach((c) => c.dispose())
      this._charts = []
    }
  }
}
</script>

<style>
.dash-light-3d {
  --cyan: #1aa3d8;
  --cyan-dim: rgba(26, 163, 216, 0.35);
  --gold: #d4a017;
  --text: #1a4a66;
  --text-dim: #5a8aa3;
  --panel-bg: rgba(255, 255, 255, 0.85);
  --panel-border: rgba(26, 163, 216, 0.42);
  position: relative;
  overflow: hidden;
}
.dash-light-3d::before {
  content: '';
  position: absolute;
  inset: 6px;
  border: 1px solid rgba(26, 163, 216, 0.18);
  border-radius: 4px;
  pointer-events: none;
  z-index: 3;
  box-shadow:
    inset 0 0 48px rgba(26, 163, 216, 0.05),
    inset 0 0 0 1px rgba(255, 255, 255, 0.35);
}
.dash-hud-bg {
  position: absolute;
  inset: 0;
  pointer-events: none;
  z-index: 0;
}
.hud-bg-img {
  position: absolute;
  inset: 0;
  background-image: var(--dash-bg);
  background-size: cover;
  background-position: center bottom;
  background-repeat: no-repeat;
  opacity: 0.92;
}
.hud-grid {
  position: absolute;
  inset: 0;
  background:
    radial-gradient(ellipse 70% 45% at 50% 38%, rgba(255, 255, 255, 0.28), transparent 70%),
    linear-gradient(180deg, rgba(232, 248, 255, 0.38) 0%, transparent 26%, transparent 74%, rgba(200, 230, 250, 0.28) 100%),
    repeating-linear-gradient(0deg, rgba(26, 163, 216, 0.025) 0 1px, transparent 1px 52px),
    repeating-linear-gradient(90deg, rgba(26, 163, 216, 0.025) 0 1px, transparent 1px 52px);
}
.hud-glow {
  position: absolute;
  left: 50%;
  bottom: 6%;
  width: 62%;
  height: 32%;
  transform: translateX(-50%);
  background: radial-gradient(ellipse, rgba(26, 163, 216, 0.2), transparent 72%);
  filter: blur(12px);
}
.hud-glow::after {
  content: '';
  position: absolute;
  left: 50%;
  top: -120%;
  width: 38%;
  height: 55%;
  transform: translateX(-50%);
  background: radial-gradient(ellipse, rgba(120, 200, 240, 0.12), transparent 70%);
  filter: blur(10px);
}
.dash {
  height: 100%;
  min-height: 100%;
  display: flex;
  flex-direction: column;
  padding: 4px 8px 2px;
  color: var(--text);
  background: #d8eef8;
  font-family: 'PingFang SC', 'Microsoft YaHei', 'Segoe UI', sans-serif;
}
.dash-head-wrap {
  position: relative;
  z-index: 2;
}
.dash-head {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  min-height: 48px;
  margin-bottom: 0;
  padding: 0;
  border: none;
  background: transparent;
  backdrop-filter: none;
  box-shadow: none;
  position: relative;
  z-index: 2;
}
.dash-head::before {
  content: '';
  position: absolute;
  inset: -1px;
  pointer-events: none;
  z-index: 2;
  background:
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 20px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 2px 20px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 20px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 2px 20px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 20px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 2px 20px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 20px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 2px 20px no-repeat;
  opacity: 0.65;
}
.dash-title {
  display: flex;
  align-items: center;
  justify-content: center;
  margin: 0;
  font-size: inherit;
  font-weight: inherit;
}
.title-wing {
  width: 72px;
  height: 1px;
  margin-right: 10px;
  background: linear-gradient(90deg, transparent, var(--cyan-dim), var(--cyan) 70%, var(--gold));
  position: relative;
}
.title-wing-r {
  margin-right: 0;
  margin-left: 10px;
  background: linear-gradient(90deg, var(--gold), var(--cyan) 30%, var(--cyan-dim), transparent);
}
.title-wing::before,
.title-wing::after {
  content: '';
  position: absolute;
  top: 50%;
}
.title-wing::before {
  right: -4px;
  width: 8px;
  height: 8px;
  border: 1px solid var(--gold);
  transform: translateY(-50%) rotate(45deg);
  background: rgba(255, 255, 255, 0.7);
}
.title-wing::after {
  right: 12px;
  width: 1px;
  height: 12px;
  transform: translateY(-50%);
  background: linear-gradient(180deg, transparent, var(--cyan), transparent);
}
.title-wing-r::before { right: auto; left: -4px; }
.title-wing-r::after { right: auto; left: 12px; }
.title-plaque {
  position: relative;
  min-width: 280px;
  padding: 8px 46px;
  font-size: 23px;
  letter-spacing: 7px;
  font-weight: 800;
  color: #12324a;
  line-height: 1.2;
  text-align: center;
  text-shadow: 0 1px 0 rgba(255, 255, 255, 0.95);
  border: 1px solid rgba(26, 163, 216, 0.42);
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.88), rgba(226, 244, 252, 0.58));
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.9),
    inset 0 0 0 1px rgba(255, 255, 255, 0.5),
    0 0 28px rgba(26, 163, 216, 0.16);
  clip-path: polygon(16px 0, calc(100% - 16px) 0, 100% 50%, calc(100% - 16px) 100%, 16px 100%, 0 50%);
}
.title-plaque::before,
.title-plaque::after {
  content: '';
  position: absolute;
  top: 50%;
  width: 7px;
  height: 7px;
  background: var(--gold);
  transform: translateY(-50%) rotate(45deg);
  box-shadow: 0 0 6px rgba(212, 160, 23, 0.45);
}
.title-plaque::before { left: 12px; }
.title-plaque::after { right: 12px; }
.head-side { display: flex; align-items: center; gap: 10px; }
.head-right { justify-content: flex-end; }
.clock {
  color: #3d6d86;
  font-size: 13px;
  letter-spacing: 1px;
  font-variant-numeric: tabular-nums;
}
.chip {
  padding: 3px 10px;
  border: 1px solid rgba(212, 160, 23, 0.45);
  color: var(--gold);
  font-size: 12px;
  letter-spacing: 0.5px;
  background: rgba(255, 250, 236, 0.75);
  clip-path: polygon(6px 0, calc(100% - 6px) 0, 100% 50%, calc(100% - 6px) 100%, 6px 100%, 0 50%);
}
.ver-select { width: 120px; }
.ver-select :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.85);
  box-shadow: 0 0 0 1px rgba(26, 163, 216, 0.32) inset;
}
.ver-select :deep(.el-input__inner) { color: var(--text); }
.dash :deep(.el-button--primary) {
  --el-button-bg-color: #1aa3d8;
  --el-button-border-color: #1aa3d8;
  --el-button-hover-bg-color: #1488b8;
  --el-button-hover-border-color: #1488b8;
  letter-spacing: 1px;
}
.dash-error {
  color: #c43d48;
  font-size: 13px;
  margin-bottom: 6px;
  position: relative;
  z-index: 2;
}
.dash-stage {
  flex: 1;
  min-height: 0;
  position: relative;
  overflow: hidden;
  padding-top: 0;
}
.expand-backdrop {
  position: absolute;
  inset: 0;
  z-index: 50;
  background: rgba(210, 235, 250, 0.42);
  backdrop-filter: blur(5px);
  -webkit-backdrop-filter: blur(5px);
}
.orbit-panels-layer {
  position: absolute;
  inset: 0;
  pointer-events: none;
}
.orbit-panels-front {
  z-index: 10;
}
.orbit-panels-front.has-expanded {
  z-index: 52;
}
.orbit-panels-front :deep(.dock-panel) {
  pointer-events: auto;
  cursor: pointer;
}
.orbit-panels-front.is-dragging :deep(.dock-panel) {
  pointer-events: none;
  contain: layout paint;
}
.stage-orbit-layer {
  position: absolute;
  inset: 0;
  z-index: 4;
  pointer-events: none;
}
.stage-orbit-layer :deep(.orbit-host) {
  pointer-events: none;
}
.globe-click-zone {
  position: absolute;
  left: 50%;
  top: 37%;
  width: 28%;
  height: 32%;
  transform: translate(-50%, -50%);
  z-index: 7;
  cursor: grab;
  pointer-events: auto;
  border-radius: 50%;
  touch-action: none;
}
.globe-click-zone:active {
  cursor: grabbing;
}
.orbit-hint {
  position: absolute;
  left: 50%;
  bottom: 8px;
  transform: translateX(-50%);
  margin: 0;
  padding: 4px 16px;
  text-align: center;
  font-size: 11px;
  color: #4a7a94;
  letter-spacing: 0.8px;
  pointer-events: none;
  border-radius: 20px;
  border: 1px solid rgba(26, 163, 216, 0.18);
  background: rgba(255, 255, 255, 0.62);
  box-shadow: 0 4px 16px rgba(26, 122, 168, 0.08);
  backdrop-filter: blur(6px);
  -webkit-backdrop-filter: blur(6px);
}
.kpi-hero-float {
  margin: 0 auto;
  padding: 6px 20px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.82), rgba(255, 255, 255, 0.45));
  border: 1px solid rgba(26, 163, 216, 0.35);
  border-radius: 10px;
  backdrop-filter: blur(8px);
  box-shadow: 0 8px 24px rgba(26, 122, 168, 0.12);
}
.kpi-orbit-compact {
  display: flex;
  gap: 6px;
  justify-content: center;
  margin-top: 6px;
}
.kpi-orbit-compact .kpi-box {
  min-width: 72px;
  padding: 4px 6px;
}
.kpi-orbit-compact .kpi-box b { font-size: 12px; }
.panel-linked {
  box-shadow:
    0 20px 52px rgba(26, 163, 216, 0.16),
    0 0 32px rgba(26, 163, 216, 0.1),
    0 0 0 1px rgba(26, 163, 216, 0.18) !important;
  transition: box-shadow 0.35s ease;
}
.drawer-chart {
  width: 100%;
  height: calc(62vh - 80px);
  min-height: 320px;
}
.drawer-kpi {
  display: grid;
  gap: 12px;
  padding: 8px 4px;
}
.drawer-kpi-row {
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 10px 14px;
  border: 1px solid rgba(26, 163, 216, 0.25);
  border-radius: 8px;
  background: rgba(236, 248, 255, 0.6);
}
.drawer-kpi-row span { color: #5a8aa3; min-width: 140px; }
.drawer-kpi-row b { color: #1488b8; font-size: 18px; }
.drawer-kpi-row small { color: #d4a017; margin-left: auto; }
.stage-floor {
  display: none;
}
.panel-front {
  box-shadow: 0 14px 36px rgba(26, 122, 168, 0.14) !important;
}
.hud-panel {
  overflow: hidden;
}
.panel {
  min-width: 0;
  min-height: 0;
  height: 100%;
  padding: 6px 8px 8px;
  border: none;
  background: transparent;
  box-shadow: none;
  backdrop-filter: none;
  position: relative;
}
.panel-expanded {
  border-radius: 18px !important;
  background: rgba(255, 255, 255, 0.96) !important;
  box-shadow:
    0 24px 64px rgba(26, 122, 168, 0.16),
    0 0 0 1px rgba(26, 163, 216, 0.12) !important;
  backdrop-filter: blur(14px) saturate(1.1) !important;
}
.panel-expanded :deep(.crumb) {
  font-size: 18px;
  padding: 4px 14px 4px 18px;
}
.panel-tilt-l {
  transform: perspective(900px) rotateY(9deg) rotateX(1.5deg) translateZ(14px);
  transform-origin: right center;
}
.panel-tilt-r {
  transform: perspective(900px) rotateY(-9deg) rotateX(1.5deg) translateZ(14px);
  transform-origin: left center;
}
.panel-tilt-flat {
  transform: perspective(1000px) rotateX(2deg) translateZ(8px);
  transform-origin: center bottom;
}
.panel-title-hero { justify-content: center; margin-bottom: 2px; }
.panel-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
  color: #24586f;
  letter-spacing: 1px;
  margin: 0 2px 8px;
  padding: 5px 16px 5px 22px;
  position: relative;
  z-index: 1;
  border: 1px solid rgba(26, 163, 216, 0.32);
  background: linear-gradient(90deg, rgba(26, 163, 216, 0.14), rgba(255, 255, 255, 0.55) 18%, rgba(255, 255, 255, 0.3));
  clip-path: polygon(10px 0, calc(100% - 10px) 0, 100% 50%, calc(100% - 10px) 100%, 10px 100%, 0 50%);
}
.panel-title::before {
  content: '';
  position: absolute;
  left: 8px;
  top: 50%;
  width: 6px;
  height: 6px;
  background: var(--gold);
  transform: translateY(-50%) rotate(45deg);
  box-shadow: 0 0 5px rgba(212, 160, 23, 0.35);
}
.crumb {
  border: 1px solid rgba(26, 163, 216, 0.32);
  border-radius: 14px;
  background: rgba(255, 255, 255, 0.88);
  color: #1488b8;
  font-size: 11px;
  padding: 2px 12px 2px 14px;
  cursor: pointer;
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.9);
  clip-path: polygon(7px 0, 100% 0, 100% 100%, 7px 100%, 0 50%);
  transition: background 0.2s;
}
.crumb:hover { background: rgba(236, 248, 255, 0.95); }
.kpi-hero {
  text-align: center;
  padding: 4px 0 2px;
  position: relative;
  z-index: 1;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.72), rgba(255, 255, 255, 0.35));
  border-radius: 8px;
  margin: 0 12px;
  backdrop-filter: blur(6px);
}
.kpi-unit {
  color: var(--gold);
  font-size: 11px;
  letter-spacing: 2px;
}
.flip {
  font-size: 46px;
  font-weight: 800;
  letter-spacing: 3px;
  color: #b57a0c;
  text-shadow:
    0 2px 0 rgba(255, 255, 255, 0.9),
    0 8px 20px rgba(212, 160, 23, 0.25),
    0 0 30px rgba(26, 163, 216, 0.15);
  font-variant-numeric: tabular-nums;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.kpi-orbit {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(0, 1fr);
  gap: 8px;
  margin-top: 0;
  align-items: stretch;
}
.kpi-orbit-side {
  display: grid;
  grid-template-rows: 1fr 1fr;
  gap: 6px;
}
.kpi-stock {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.kpi-kids {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 3px;
  margin-left: 6px;
  padding: 2px 0 0 6px;
  border-left: 2px solid rgba(212, 160, 23, 0.6);
}
.kpi-kids .kpi-box { padding: 3px 2px; }
.kpi-kids .kpi-box b { font-size: 11px; }
.kpi-kids .kpi-box em { font-size: 10px; }
.kpi-box {
  padding: 6px 4px;
  text-align: center;
  background: rgba(255, 255, 255, 0.58);
  border: 1px solid rgba(26, 163, 216, 0.28);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.45);
  color: inherit;
  min-width: 0;
  position: relative;
}
.kpi-box-3d {
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.9), rgba(228, 244, 252, 0.65));
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.95),
    0 10px 20px rgba(26, 122, 168, 0.14);
  transform: translateZ(10px);
}
.kpi-box.is-parent { cursor: pointer; width: 100%; }
.kpi-box.is-parent.open { border-color: rgba(212, 160, 23, 0.5); }
.kpi-box::before {
  content: '';
  position: absolute;
  inset: -1px;
  pointer-events: none;
  background:
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 1px 8px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 1px 8px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 1px 8px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 1px 8px no-repeat;
  opacity: 0.55;
}
.kpi-peer {
  display: flex;
  flex-direction: column;
  justify-content: center;
  height: 100%;
  padding: 10px 4px;
}
.kpi-peer em { font-size: 13px; }
.kpi-peer b { font-size: 22px; margin-top: 8px; }
.kpi-peer small { font-size: 12px; }
.kpi-box em {
  display: block;
  font-style: normal;
  color: var(--text-dim);
  font-size: 11px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.kpi-box b {
  display: block;
  margin-top: 2px;
  color: #1488b8;
  font-size: 14px;
  font-variant-numeric: tabular-nums;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.kpi-box small { color: var(--gold); font-size: 10px; }
.dash-stage { position: relative; z-index: 1; }
.dash-head { z-index: 2; }
.chart { width: 100%; height: calc(100% - 28px); min-height: 0; }
.chart-pie { min-height: 0; }
.chart-rank { min-height: 0; }
.chart-bar { min-height: 0; }
.chart-bar-sm { min-height: 0; }
.chart-line { min-height: 160px; }
.orbit-panels-back :deep(.chart),
.orbit-panels-front :deep(.chart) {
  min-height: 0;
  height: 100%;
}
.orbit-panels-layer :deep(.panel-front .chart) {
  min-height: 120px;
}
@media (max-width: 1280px) {
  .title-plaque { min-width: 220px; padding: 6px 32px; font-size: 18px; letter-spacing: 4px; }
  .title-wing { width: 44px; }
  .flip { font-size: 28px; }
  .kpi-orbit { grid-template-columns: 1fr; }
}
</style>
