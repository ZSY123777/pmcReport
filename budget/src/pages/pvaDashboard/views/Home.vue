<template>
  <div class="dash" :class="{ 'is-embed': embed }" :style="{ '--dash-bg': dashBg }">
    <header class="dash-head">
      <div class="head-side">
        <span class="clock">{{ clock }}</span>
        <span class="chip">版本 {{ versionNo || '—' }}</span>
        <span class="chip">{{ mcScope }}</span>
      </div>
      <h1 class="dash-title">
        <span class="title-wing" aria-hidden="true"></span>
        <span class="title-plaque">项目价值分析</span>
        <span class="title-wing title-wing-r" aria-hidden="true"></span>
      </h1>
      <div class="head-side head-right">
        <el-select
          v-model="versionNo"
          filterable
          size="small"
          class="ver-select"
          @change="load"
        >
          <el-option v-for="item in versionOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-button type="primary" size="small" :loading="loading" @click="load">刷新</el-button>
      </div>
    </header>

    <div v-if="error" class="dash-error">{{ error }}</div>

    <div class="dash-grid" v-loading="loading" element-loading-background="rgba(236, 247, 252, 0.42)">
      <section class="panel span-3">
        <div class="panel-title">价值合计（库存 + WIP + OPO）</div>
        <div class="kpi-hero">
          <div class="kpi-unit">亿元</div>
          <div class="flip">{{ formatYi(kpi.total) }}</div>
        </div>
        <div class="kpi-row">
          <div class="kpi-stock" :class="{ open: stockOpen }">
            <button type="button" class="kpi-box is-parent" :class="{ open: stockOpen }" @click="stockOpen = !stockOpen">
              <em>库存总价值</em>
              <b>{{ formatYi(kpi.stock) }}</b>
              <small>{{ pct(kpi.stock, kpi.total) }}</small>
            </button>
            <div v-if="stockOpen" class="kpi-kids">
              <div class="kpi-box">
                <em>原材料</em>
                <b>{{ formatYi(kpi.raw) }}</b>
                <small>{{ pct(kpi.raw, kpi.stock) }}</small>
              </div>
              <div class="kpi-box">
                <em>半成品</em>
                <b>{{ formatYi(kpi.semi) }}</b>
                <small>{{ pct(kpi.semi, kpi.stock) }}</small>
              </div>
              <div class="kpi-box">
                <em>成品</em>
                <b>{{ formatYi(kpi.fin) }}</b>
                <small>{{ pct(kpi.fin, kpi.stock) }}</small>
              </div>
            </div>
          </div>
          <div class="kpi-box kpi-peer">
            <em>WIP</em>
            <b>{{ formatYi(kpi.wip) }}</b>
            <small>{{ pct(kpi.wip, kpi.total) }}</small>
          </div>
          <div class="kpi-box kpi-peer">
            <em>OPO</em>
            <b>{{ formatYi(kpi.opo) }}</b>
            <small>{{ pct(kpi.opo, kpi.total) }}</small>
          </div>
        </div>
      </section>

      <section class="panel span-5">
        <div class="panel-title">
          <span>产品组价值结构 · 库存 / WIP / OPO · 亿元</span>
          <button v-if="barGroup" type="button" class="crumb" @click="barGroup = ''; renderGroupBar()">← {{ barGroup }}</button>
        </div>
        <div ref="groupBar" class="chart"></div>
      </section>

      <section class="panel span-4">
        <div class="panel-title">项目价值 TOP10 · 亿元</div>
        <div ref="topBar" class="chart"></div>
      </section>

      <section class="panel span-3">
        <div class="panel-title">
          <span>库存消耗结构 · 亿元</span>
          <button v-if="consumeDrill" type="button" class="crumb" @click="consumeDrill = null; renderConsumePie()">← {{ consumeDrill }}</button>
        </div>
        <div ref="consumePie" class="chart chart-sm"></div>
      </section>

      <section class="panel span-5">
        <div class="panel-title">
          <span>库存形态 · 原材料 / 半成品 / 成品 · 亿元</span>
          <button v-if="stockFormGroup" type="button" class="crumb" @click="stockFormGroup = ''; renderStockForm()">← {{ stockFormGroup }}</button>
        </div>
        <div ref="stockFormBar" class="chart chart-sm"></div>
      </section>

      <section class="panel span-4">
        <div class="panel-title">
          <span>费用类 · {{ formatYi(kpi.fee) }} 亿</span>
          <button v-if="feeDrill" type="button" class="crumb" @click="feeDrill = null; renderFeePie()">← {{ feeDrill.name }}</button>
        </div>
        <div ref="feePie" class="chart chart-sm"></div>
      </section>

      <section class="panel span-8">
        <div class="panel-title">
          <span>物耗月度（已扣除工单预估待产出）· 亿元</span>
          <button v-if="monthDrill" type="button" class="crumb" @click="backMonth()">← 返回上一级</button>
        </div>
        <div ref="monthLine" class="chart chart-md"></div>
      </section>

      <section class="panel span-4">
        <div class="panel-title">
          <span>预算使用率</span>
          <button v-if="budgetGroup" type="button" class="crumb" @click="budgetGroup = ''; renderBudget()">← {{ budgetGroup }}</button>
        </div>
        <div ref="budgetBar" class="chart chart-md"></div>
      </section>
    </div>
  </div>
</template>

<script>
import * as echarts from 'echarts'
import { getPvaStats, getReport } from '../api/pva'
import { loadMcScope } from '../../pvaShared/mc'

const MONTHS = Array.from({ length: 12 }, (_, i) => `物耗-${i + 1}月 (已扣除工单预估待产出)`)
const YI = 100000000
const FEE_ITEMS = [
  { key: '实验类（实验工单/快速验证/超快验证/一次性辅助料）', name: '实验类' },
  { key: 'DPA/PVT领料', name: 'DPA/PVT' },
  { key: 'ECX 报废', name: 'ECX 报废' },
  { key: 'MFG charge', name: 'MFG charge' },
  { key: 'WaferQual', name: 'WaferQual' },
  { key: '分/盘/开/搭/取/样品/外/外', name: '分盘开搭' },
  { key: '辅耗材', name: '辅耗材' },
  { key: '胶水', name: '胶水' },
  { key: '二供领料（器件中心二供）', name: '二供领料' }
]
const THEME = {
  text: '#1e4a63',
  muted: '#4f7a94',
  label: '#245066',
  split: 'rgba(26, 122, 168, 0.16)',
  stock: '#1aa3d8',
  wip: '#c99212',
  opo: '#e26a2c',
  none: '#d4545c',
  slow: '#c99212',
  normal: '#1aa3d8',
  budget: '#4d7fe8',
  used: '#c99212',
  raw: '#2fa86a',
  semi: '#7a3fd4',
  fin: '#d44890',
  topFrom: '#8fd4f0',
  topTo: '#1488c4',
  rateFrom: '#8eb0f2',
  rateTo: '#c99212'
}
const PALETTE = [
  '#1aa3d8', '#c99212', '#e26a2c', '#2db87a', '#d4545c',
  '#5b4fd4', '#1699b0', '#b8860b', '#2fa86a', '#d44890',
  '#4d7fe8', '#7aa62e', '#d4545c', '#1aa89a', '#d47a28',
  '#6b5ce7', '#1a9ec4', '#c99212', '#3cb87a', '#e05670'
]

function num(v) {
  const n = Number(String(v ?? '').replace(/,/g, ''))
  return Number.isFinite(n) ? n : 0
}

function isSection(row) {
  const id = String(row._id || '')
  if (id === 'total') return false
  const name = String(row['项目清单'] || '')
  if (name === '合计') return false
  const level = Number(row._level)
  if (level === 1) return true
  return name === '非相干' || name === '相干'
}

function isLeafProject(row) {
  const id = String(row._id || '')
  if (!id || id === 'total' || id === 'non-coherent' || id === 'coherent') return false
  const name = String(row['项目清单'] || '')
  if (!name || name === '合计' || name.endsWith('汇总')) return false
  return Number(row._level) > 1
}

export default {
  name: 'PvaDashboardHome',
  data() {
    return {
      embed: false,
      loading: false,
      error: '',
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
    }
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
      const y = num(v) / YI
      if (!Number.isFinite(y)) return '0.00'
      return y.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
    },
    labelYi(v) {
      const y = num(v) / YI
      if (!Number.isFinite(y) || Math.abs(y) < 0.005) return ''
      return y.toFixed(2)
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
        const tables = res.data?.data || []
        const byVersion = {}
        tables.forEach((table) => {
          if (!['opo', 'rdInventory', 'wip'].includes(table.tableKey)) return
          ;(table.versions || []).forEach((ver) => {
            const no = String(ver.versionNo || '').trim()
            if (!no) return
            byVersion[no] = byVersion[no] || { value: no, weight: 0 }
            byVersion[no].weight += Number(ver.rowCnt || 0)
          })
        })
        this.versionOptions = Object.values(byVersion)
          .sort((a, b) => b.value.localeCompare(a.value))
          .map((item) => ({ value: item.value, label: item.value }))
        const preferred = this.versionOptions[0]
        if (preferred) this.versionNo = preferred.value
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
        total: sum('价值合计 （库存+OPO+WIP）'),
        stock: sum('库存总价值'),
        wip: sum('WIP价值'),
        opo: sum('OPO价值'),
        none: sum('库存 无法消耗'),
        slow: sum('库存 缓慢消耗'),
        normal: sum('库存 正常消耗'),
        raw: sum('原材料库存价值'),
        semi: sum('半成品库存价值'),
        fin: sum('成品库存价值'),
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
    },
    metricOf(row) {
      return {
        name: this.projectName(row),
        group: String(row['产品组'] || 'NA'),
        layer: this.layerOf(row),
        stock: num(row['库存总价值']),
        raw: num(row['原材料库存价值']),
        semi: num(row['半成品库存价值']),
        fin: num(row['成品库存价值']),
        wip: num(row['WIP价值']),
        opo: num(row['OPO价值']),
        none: num(row['库存 无法消耗']),
        slow: num(row['库存 缓慢消耗']),
        normal: num(row['库存 正常消耗']),
        total: num(row['价值合计 （库存+OPO+WIP）']),
        fee: FEE_ITEMS.reduce((acc, item) => acc + num(row[item.key]), 0),
        budget: num(row['2026预算']),
        used: num(row['物耗财务-合计']),
        rate: num(row['预算使用率']),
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
          return rank !== 0 ? rank : order.indexOf(a.name) - order.indexOf(b.name)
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
    barLabel(dense, chartMax) {
      const max = num(chartMax)
      return {
        show: !dense,
        position: 'top',
        fontSize: 10,
        color: THEME.label,
        formatter: (p) => {
          const y = num(p.value) / YI
          if (!Number.isFinite(y) || Math.abs(y) < 0.05) return ''
          if (max > 0 && num(p.value) < max * 0.08) return ''
          return y.toFixed(2)
        }
      }
    },
    barAxisLabel(count) {
      return {
        color: THEME.muted,
        fontSize: 10,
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
      const label = this.barLabel(dense, chartMax)
      const labelLayout = { hideOverlap: true }
      this.setChart(refName, {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ' 亿' },
        legend: { data: defs.map((s) => s.name), top: 0, textStyle: { color: THEME.muted } },
        grid: { left: 52, right: 16, top: 28, bottom: zoom ? 52 : 40 },
        dataZoom: zoom ? [{ type: 'inside', xAxisIndex: 0 }, { type: 'slider', height: 14, bottom: 4 }] : [],
        xAxis: {
          type: 'category',
          data: items.map((g) => g.name),
          axisLabel: this.barAxisLabel(items.length)
        },
        yAxis: {
          type: 'value',
          axisLabel: { color: THEME.muted, formatter: (v) => this.labelYi(v) },
          splitLine: { lineStyle: { color: THEME.split } }
        },
        series: defs.map((s, idx) => ({
          name: s.name,
          type: 'bar',
          barGap: idx === 0 ? '28%' : undefined,
          barMaxWidth: 22,
          data: items.map((g) => g[s.key]),
          itemStyle: { color: s.color },
          label,
          labelLayout
        }))
      }, onClick)
    },
    renderGroupBar() {
      const items = this.valueItems(this.barGroup
        ? this.projectRows(this.details.filter((r) => String(r['产品组'] || 'NA') === this.barGroup))
        : this.groupRows())
      this.renderGroupedBars('groupBar', items, (params) => {
        if (this.barGroup || !params.name) return
        this.barGroup = params.name
        this.renderGroupBar()
      })
    },
    renderTopBar() {
      const top = this.projectRows()
        .filter((x) => x.total > 0)
        .slice()
        .sort((a, b) => a.total - b.total)
        .slice(-10)
      this.setChart('topBar', {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ' 亿' },
        grid: { left: 118, right: 58, top: 8, bottom: 8 },
        xAxis: {
          type: 'value',
          axisLabel: { color: THEME.muted, formatter: (v) => this.labelYi(v) },
          splitLine: { lineStyle: { color: THEME.split } }
        },
        yAxis: {
          type: 'category',
          data: top.map((x) => x.name),
          axisLabel: { color: THEME.text, fontSize: 10, width: 110, overflow: 'truncate' }
        },
        series: [{
          type: 'bar',
          data: top.map((x) => x.total),
          barWidth: 10,
          label: {
            show: true,
            position: 'right',
            color: THEME.label,
            fontSize: 10,
            formatter: (p) => this.labelYi(p.value)
          },
          labelLayout: { hideOverlap: true },
          itemStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
              { offset: 0, color: THEME.topFrom },
              { offset: 1, color: THEME.topTo }
            ])
          }
        }]
      })
    },
    renderConsumePie() {
      if (this.consumeDrill) {
        const field = this.consumeDrill === '无法消耗' ? 'none'
          : this.consumeDrill === '缓慢消耗' ? 'slow' : 'normal'
        const items = this.projectRows()
          .filter((x) => num(x[field]) > 0)
          .sort((a, b) => num(b[field]) - num(a[field]))
          .slice(0, 20)
        this.renderRankBars('consumePie', items, field)
        return
      }
      this.setChart('consumePie', {
        tooltip: { trigger: 'item', formatter: (p) => `${p.name}<br/>${this.formatYi(p.value)} 亿 (${p.percent}%)` },
        series: [{
          type: 'pie',
          radius: ['42%', '68%'],
          center: ['50%', '52%'],
          label: {
            color: THEME.text,
            formatter: (p) => `${p.name}\n${this.labelYi(p.value)}亿 ${p.percent}%`,
            fontSize: 11
          },
          labelLayout: { hideOverlap: true },
          minShowLabelAngle: 8,
          data: [
            { name: '无法消耗', value: this.kpi.none, itemStyle: { color: THEME.none } },
            { name: '缓慢消耗', value: this.kpi.slow, itemStyle: { color: THEME.slow } },
            { name: '正常消耗', value: this.kpi.normal, itemStyle: { color: THEME.normal } }
          ]
        }]
      }, (params) => {
        if (!params.name) return
        this.consumeDrill = params.name
        this.renderConsumePie()
      })
    },
    renderStockForm() {
      const items = (this.stockFormGroup
        ? this.projectRows(this.details.filter((r) => String(r['产品组'] || 'NA') === this.stockFormGroup))
        : this.groupRows()
      ).filter((item) => this.hasStockForm(item))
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
        const ranked = this.details
          .map((row) => ({ name: this.projectName(row), value: num(row[key]) }))
          .filter((x) => x.name && x.value > 0)
          .sort((a, b) => b.value - a.value)
          .slice(0, 20)
        this.renderRankBars('feePie', ranked, 'value')
        return
      }
      this.setChart('feePie', {
        tooltip: { trigger: 'item', formatter: (p) => `${p.name}<br/>${this.formatYi(p.value)} 亿 (${p.percent}%)` },
        series: [{
          type: 'pie',
          radius: ['40%', '68%'],
          roseType: 'radius',
          label: {
            color: THEME.text,
            formatter: (p) => `${p.name}\n${this.labelYi(p.value)}亿 ${p.percent}%`,
            fontSize: 11
          },
          labelLayout: { hideOverlap: true },
          minShowLabelAngle: 8,
          data: this.feeParts
        }]
      }, (params) => {
        const hit = FEE_ITEMS.find((item) => item.name === params.name)
        if (!hit) return
        this.feeDrill = hit
        this.renderFeePie()
      })
    },
    monthSeries(items, dashedNames) {
      const dash = new Set(dashedNames || [])
      return items.map((item, idx) => ({
        name: item.name,
        type: 'line',
        smooth: true,
        symbol: 'circle',
        symbolSize: 6,
        data: item.months,
        lineStyle: {
          width: dash.has(item.name) ? 3 : 2,
          type: dash.has(item.name) ? 'dashed' : 'solid',
          color: PALETTE[idx % PALETTE.length]
        },
        itemStyle: { color: PALETTE[idx % PALETTE.length] },
        endLabel: {
          show: items.length <= 4,
          color: THEME.label,
          fontSize: 10,
          formatter: (p) => `${p.seriesName} ${this.labelYi(p.value)}`
        },
        label: { show: false }
      }))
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
        items = this.monthItems(this.projectRows(this.details.filter((r) =>
          String(r['产品组'] || 'NA') === this.monthDrill.group
        )))
      } else if (this.monthDrill && this.monthDrill.layer) {
        items = this.monthItems(this.groupRows(this.details.filter((r) => this.layerOf(r) === this.monthDrill.layer)))
      } else {
        items = this.layerRows()
      }
      this.setChart('monthLine', {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ' 亿' },
        legend: {
          type: 'scroll',
          top: 0,
          textStyle: { color: THEME.muted, fontSize: 11 }
        },
        grid: { left: 52, right: 88, top: 28, bottom: 22 },
        xAxis: {
          type: 'category',
          data: MONTHS.map((_, i) => `${i + 1}月`),
          axisLabel: { color: THEME.muted },
          boundaryGap: false
        },
        yAxis: {
          type: 'value',
          axisLabel: { color: THEME.muted, formatter: (v) => this.labelYi(v) },
          splitLine: { lineStyle: { color: THEME.split } }
        },
        series: this.monthSeries(items, dashed)
      }, (params) => {
        const name = params.seriesName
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
      const rateOf = (item) => item.budget > 0 ? (item.used / item.budget) * 100 : 0
      if (this.budgetGroup) {
        const items = this.projectRows(this.details.filter((r) => String(r['产品组'] || 'NA') === this.budgetGroup))
          .filter((x) => x.budget > 0 || x.used > 0)
          .sort((a, b) => b.used - a.used)
          .slice(0, 16)
          const zoom = items.length > 8
          const dense = items.length > 4
          const chartMax = Math.max(1, ...items.flatMap((g) => [num(g.budget), num(g.used)]))
          const label = this.barLabel(dense, chartMax)
          const labelLayout = { hideOverlap: true }
          this.setChart('budgetBar', {
          tooltip: {
            trigger: 'axis',
            formatter: (params) => {
              const name = params[0] && params[0].name
              const item = items.find((x) => x.name === name)
              if (!item) return ''
              return `${item.name}<br/>预算 ${this.formatYi(item.budget)} 亿<br/>已用 ${this.formatYi(item.used)} 亿<br/>使用率 ${rateOf(item).toFixed(1)}%`
            }
          },
          legend: { data: ['2026预算', '物耗已用'], top: 0, textStyle: { color: THEME.muted } },
          grid: { left: 52, right: 16, top: 28, bottom: zoom ? 52 : 40 },
          dataZoom: zoom ? [{ type: 'inside', xAxisIndex: 0 }, { type: 'slider', height: 14, bottom: 4 }] : [],
          xAxis: {
            type: 'category',
            data: items.map((g) => g.name),
            axisLabel: this.barAxisLabel(items.length)
          },
          yAxis: {
            type: 'value',
            axisLabel: { color: THEME.muted, formatter: (v) => this.labelYi(v) },
            splitLine: { lineStyle: { color: THEME.split } }
          },
          series: [
            { name: '2026预算', type: 'bar', barGap: '28%', barMaxWidth: 22, data: items.map((g) => g.budget), itemStyle: { color: THEME.budget }, label, labelLayout },
            { name: '物耗已用', type: 'bar', barMaxWidth: 22, data: items.map((g) => g.used), itemStyle: { color: THEME.used }, label, labelLayout }
          ]
        })
        return
      }
      const items = this.groupRows()
        .filter((g) => g.budget > 0)
        .map((g) => ({ ...g, rate: rateOf(g) }))
        .sort((a, b) => b.rate - a.rate)
      this.setChart('budgetBar', {
        tooltip: {
          trigger: 'axis',
          formatter: (params) => {
            const name = params[0] && params[0].name
            const item = items.find((x) => x.name === name)
            if (!item) return ''
            return `${item.name}<br/>预算 ${this.formatYi(item.budget)} 亿<br/>已用 ${this.formatYi(item.used)} 亿<br/>使用率 ${item.rate.toFixed(1)}%`
          }
        },
        grid: { left: 88, right: 48, top: 8, bottom: 8 },
        xAxis: {
          type: 'value',
          axisLabel: { color: THEME.muted, formatter: (v) => `${v}%` },
          splitLine: { lineStyle: { color: THEME.split } }
        },
        yAxis: {
          type: 'category',
          data: items.map((x) => x.name),
          axisLabel: { color: THEME.text, fontSize: 10, width: 80, overflow: 'truncate' }
        },
        series: [{
          type: 'bar',
          data: items.map((x) => Number(x.rate.toFixed(1))),
          barWidth: 10,
          label: {
            show: true,
            position: 'right',
            color: THEME.label,
            fontSize: 10,
            formatter: (p) => `${p.value}%`
          },
          labelLayout: { hideOverlap: true },
          itemStyle: {
            color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
              { offset: 0, color: THEME.rateFrom },
              { offset: 1, color: THEME.rateTo }
            ])
          }
        }]
      }, (params) => {
        if (!params.name) return
        this.budgetGroup = params.name
        this.renderBudget()
      })
    },
    renderRankBars(refName, items, field) {
      const list = (items || []).slice().reverse()
      this.setChart(refName, {
        tooltip: { trigger: 'axis', valueFormatter: (v) => this.formatYi(v) + ' 亿' },
        grid: { left: 118, right: 58, top: 8, bottom: 8 },
        xAxis: {
          type: 'value',
          axisLabel: { color: THEME.muted, formatter: (v) => this.labelYi(v) },
          splitLine: { lineStyle: { color: THEME.split } }
        },
        yAxis: {
          type: 'category',
          data: list.map((x) => x.name),
          axisLabel: { color: THEME.text, fontSize: 10, width: 110, overflow: 'truncate' }
        },
        series: [{
          type: 'bar',
          data: list.map((x, idx) => ({
            value: num(x[field]),
            itemStyle: { color: PALETTE[idx % PALETTE.length] }
          })),
          barWidth: 10,
          label: {
            show: true,
            position: 'right',
            color: THEME.label,
            fontSize: 10,
            formatter: (p) => this.labelYi(p.value)
          },
          labelLayout: { hideOverlap: true }
        }]
      })
    },
    setChart(refName, option, onClick) {
      const el = this.$refs[refName]
      if (!el) return
      let chart = echarts.getInstanceByDom(el)
      if (!chart) {
        chart = echarts.init(el)
        this._charts = this._charts || []
        this._charts.push(chart)
      }
      chart.setOption({
        backgroundColor: 'transparent',
        textStyle: { color: THEME.text },
        ...option,
        tooltip: {
          backgroundColor: 'rgba(248, 252, 255, 0.96)',
          borderColor: 'rgba(26, 163, 216, 0.28)',
          textStyle: { color: THEME.text },
          ...(option.tooltip || {})
        }
      }, true)
      chart.off('click')
      if (onClick) {
        chart.on('click', onClick)
      }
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

<style scoped>
.dash {
  --line: rgba(120, 190, 220, 0.45);
  --gold: #c99212;
  --cyan: #1aa3d8;
  --text: #1e4a63;
  height: 100%;
  min-height: 100%;
  display: flex;
  flex-direction: column;
  padding: 10px 14px 12px;
  color: var(--text);
  background-color: #d6eef8;
  background-image:
    linear-gradient(180deg, rgba(255, 255, 255, 0.06), rgba(214, 238, 248, 0.05)),
    var(--dash-bg);
  background-size: cover;
  background-position: center;
  background-repeat: no-repeat;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.dash-head {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  min-height: 56px;
  margin-bottom: 10px;
  padding: 4px 16px;
  border: 1px solid rgba(26, 163, 216, 0.32);
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.38), rgba(236, 248, 255, 0.18));
  backdrop-filter: blur(12px);
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.7),
    0 8px 22px rgba(40, 90, 130, 0.07);
  position: relative;
}
.dash-head::before,
.panel::before,
.kpi-box::before {
  content: '';
  position: absolute;
  inset: -1px;
  pointer-events: none;
  z-index: 2;
  background:
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 18px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 2px 18px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 18px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 2px 18px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 18px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 2px 18px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 18px 2px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 2px 18px no-repeat;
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
  background: linear-gradient(90deg, transparent, rgba(26, 163, 216, 0.2), var(--cyan) 70%, var(--gold));
  position: relative;
}
.title-wing-r {
  margin-right: 0;
  margin-left: 10px;
  background: linear-gradient(90deg, var(--gold), var(--cyan) 30%, rgba(26, 163, 216, 0.2), transparent);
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
  background: rgba(255, 255, 255, 0.55);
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
  font-size: 24px;
  letter-spacing: 8px;
  font-weight: 800;
  color: #12324a;
  line-height: 1.2;
  text-align: center;
  text-shadow: 0 1px 0 rgba(255, 255, 255, 0.8);
  border: 1px solid rgba(26, 163, 216, 0.5);
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.78), rgba(226, 244, 252, 0.42));
  box-shadow:
    inset 0 0 0 1px rgba(255, 255, 255, 0.55),
    0 0 18px rgba(26, 163, 216, 0.18);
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
  box-shadow: 0 0 6px rgba(201, 146, 18, 0.45);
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
  border: 1px solid rgba(201, 146, 18, 0.45);
  color: var(--gold);
  font-size: 12px;
  letter-spacing: 0.5px;
  background: rgba(255, 250, 236, 0.72);
  clip-path: polygon(6px 0, calc(100% - 6px) 0, 100% 50%, calc(100% - 6px) 100%, 6px 100%, 0 50%);
}
.ver-select { width: 120px; }
.ver-select :deep(.el-input__wrapper) {
  background: rgba(255, 255, 255, 0.82);
  box-shadow: 0 0 0 1px rgba(26, 163, 216, 0.32) inset;
}
.ver-select :deep(.el-input__inner) { color: #1e4a63; }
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
}
.dash-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(12, 1fr);
  grid-template-rows: 1.15fr 0.95fr 1fr;
  gap: 10px;
}
.panel {
  min-width: 0;
  min-height: 0;
  padding: 10px 12px 8px;
  border: 1px solid rgba(26, 163, 216, 0.34);
  background: linear-gradient(180deg, rgba(255, 255, 255, 0.58), rgba(244, 251, 255, 0.4));
  box-shadow:
    inset 0 0 0 1px rgba(255, 255, 255, 0.5),
    0 10px 24px rgba(40, 90, 130, 0.08);
  backdrop-filter: blur(14px);
  position: relative;
}
.span-3 { grid-column: span 3; }
.span-4 { grid-column: span 4; }
.span-5 { grid-column: span 5; }
.span-8 { grid-column: span 8; }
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
  border: 1px solid rgba(26, 163, 216, 0.32);
  background: linear-gradient(90deg, rgba(26, 163, 216, 0.16), rgba(255, 255, 255, 0.5) 18%, rgba(255, 255, 255, 0.28));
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
  box-shadow: 0 0 5px rgba(201, 146, 18, 0.35);
}
.crumb {
  border: 1px solid rgba(26, 163, 216, 0.4);
  background: rgba(255, 255, 255, 0.82);
  color: #1488b8;
  font-size: 11px;
  padding: 1px 10px 1px 12px;
  cursor: pointer;
  clip-path: polygon(7px 0, 100% 0, 100% 100%, 7px 100%, 0 50%);
}
.kpi-hero { text-align: center; padding: 6px 0 4px; }
.kpi-unit {
  color: var(--gold);
  font-size: 11px;
  letter-spacing: 2px;
}
.flip {
  font-size: 32px;
  font-weight: 800;
  letter-spacing: 2px;
  color: #b57a0c;
  text-shadow: 0 1px 0 rgba(255, 255, 255, 0.7), 0 0 16px rgba(201, 146, 18, 0.22);
  font-variant-numeric: tabular-nums;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.kpi-row {
  display: grid;
  grid-template-columns: minmax(0, 1.4fr) minmax(0, 1fr) minmax(0, 1fr);
  gap: 6px;
  margin-top: 6px;
  align-items: stretch;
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
  border-left: 2px solid rgba(201, 146, 18, 0.65);
}
.kpi-kids .kpi-box { padding: 3px 2px; }
.kpi-kids .kpi-box b { font-size: 11px; }
.kpi-kids .kpi-box em { font-size: 10px; }
.kpi-box {
  padding: 6px 4px;
  text-align: center;
  background: rgba(255, 255, 255, 0.58);
  border: 1px solid rgba(26, 163, 216, 0.28);
  box-shadow: inset 0 0 0 1px rgba(255, 255, 255, 0.4);
  color: inherit;
  min-width: 0;
  position: relative;
}
.kpi-box.is-parent { cursor: pointer; width: 100%; }
.kpi-box.is-parent.open { border-color: rgba(201, 146, 18, 0.5); }
.kpi-box::before {
  background:
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 top 0 / 1px 8px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 top 0 / 1px 8px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) left 0 bottom 0 / 1px 8px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 8px 1px no-repeat,
    linear-gradient(var(--cyan), var(--cyan)) right 0 bottom 0 / 1px 8px no-repeat;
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
  color: #4f7a94;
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
.chart { width: 100%; height: calc(100% - 22px); min-height: 140px; }
.chart-sm { min-height: 120px; }
.chart-md { min-height: 150px; }
@media (max-width: 1280px) {
  .title-plaque { min-width: 220px; padding: 6px 32px; font-size: 18px; letter-spacing: 4px; }
  .title-wing { width: 44px; }
  .flip { font-size: 24px; }
}
</style>
