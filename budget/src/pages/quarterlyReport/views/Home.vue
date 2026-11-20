<template>
  <div
    class="qr-page"
    :class="{ 'is-embed': embedMode }"
  >
    <div class="qr-shell">
      <header class="qr-head">
        <nav class="qr-quarters" role="tablist" aria-label="季度">
          <button
            v-for="q in quarterTabs"
            :key="q.key"
            type="button"
            role="tab"
            class="qr-quarter-tab"
            :class="{ active: activeQuarter === q.key }"
            @click="switchQuarter(q.key)"
          >
            {{ q.label }}
          </button>
        </nav>
        <div class="qr-subnav-row">
          <nav class="qr-tabs" role="tablist" aria-label="报告页">
            <button
              v-for="tab in tabs"
              :key="activeQuarter + '-' + tab.key"
              type="button"
              role="tab"
              class="qr-tab"
              :class="{ active: activeTab === tab.key }"
              @click="switchTab(tab.key)"
            >
              {{ tab.label }}
            </button>
          </nav>
          <div class="qr-head-actions">
            <span v-if="activeSlideUnit" class="qr-unit-head">{{ activeSlideUnit }}</span>
            <el-button type="primary" size="small" :loading="exporting" @click="exportPpt">导出 PPT</el-button>
          </div>
        </div>
      </header>

      <div class="qr-canvas" :style="canvasBgStyle">
        <!-- 1 研发费用-财务 -->
        <section v-show="activeTab === 'fee'" class="ppt-slide qr-slide fee-slide">
          <div class="ppt-top fee-ppt-top">
            <h2 class="ppt-title">{{ fee.title }}</h2>
          </div>
          <!-- 对齐 PPT：上排左预算 + 右仪表盘；下排整块「项目分布」统一图 -->
          <div class="fee-row">
            <div class="fee-row-head">
              <div class="fee-row-head-title">{{ fee.yearLabel }}</div>
              <div class="fee-row-head-title">产品组 {{ fee.monthRange }} 预算使用率</div>
            </div>
            <div class="fee-row-body">
              <div class="fee-budget">
                <div class="fee-budget-grid">
                  <div class="fee-metric">
                    <b>{{ fmt(fee.totalBudget) }}</b>
                    <em>总预算</em>
                  </div>
                  <div class="fee-metric">
                    <b>{{ fmt(fee.actual) }}</b>
                    <em>{{ fee.monthRange }}实际物耗</em>
                  </div>
                  <div class="fee-metric">
                    <b>{{ fee.usageRate }}%</b>
                    <em>使用率</em>
                  </div>
                  <div class="fee-metric std">
                    <b>{{ fee.standardRate }}%</b>
                    <em>标准值</em>
                  </div>
                </div>
              </div>
              <div class="fee-usage">
                <div class="fee-gauges">
                  <div v-for="g in (fee.groups || [])" :key="g.name" class="fee-gauge">
                    <div :ref="(el) => setChartRef('gauge_' + g.name, el)" class="chart-gauge" />
                    <div class="fee-gauge-name" :style="{ color: g.color }">{{ g.name }}</div>
                    <div class="fee-gauge-amt">{{ fmt(g.amount) }}</div>
                  </div>
                </div>
              </div>
            </div>
          </div>
          <div class="fee-dist">
            <div class="fee-dist-panel">
              <div ref="feeDistChart" class="chart-fee-dist" />
            </div>
          </div>
        </section>

        <!-- 2 研发价值分布 -->
        <section v-show="activeTab === 'value'" class="ppt-slide qr-slide value-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ value.title }}</h2>
          </div>
          <div class="value-layout">
            <div class="value-top">
              <div class="value-chart-panel">
                <div ref="valueLine" class="chart-line value-line-chart" />
                <table class="value-chart-table">
                  <thead>
                    <tr>
                      <th class="name-col" />
                      <th v-for="c in valueLineDisplay.cats" :key="c">{{ c }}</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="s in valueLineDisplay.series" :key="s.name">
                      <td class="name-col" :style="{ color: s.color }">{{ s.name }}</td>
                      <td v-for="(v, idx) in s.data" :key="idx">{{ fmt(v) }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <aside class="value-note">
                <p v-for="(line, idx) in valueNoteLines" :key="idx">{{ line }}</p>
              </aside>
            </div>
            <div class="ppt-table-wrap value-table-wrap">
              <table class="ppt-table value-detail-table">
                <thead>
                  <tr>
                    <th rowspan="2" class="tl">项目</th>
                    <th colspan="3">金额（单位：万元）</th>
                    <th colspan="4">数量（单位：Pcs）</th>
                  </tr>
                  <tr>
                    <th>库存</th>
                    <th>OPO</th>
                    <th>WIP</th>
                    <th>Y26Q1~3DP</th>
                    <th>Y26Q1~3下单金额</th>
                    <th>Y26Q4DP</th>
                    <th>交付说明</th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="row in value.rows" :key="row.project">
                    <td class="tl">{{ row.project }}</td>
                    <td>{{ fmt(row.inv) }}</td>
                    <td>{{ fmt(row.opo) }}</td>
                    <td>{{ fmt(row.wip) }}</td>
                    <td>{{ fmt(row.q13Dp) }}</td>
                    <td>{{ fmt(row.q13Del) }}</td>
                    <td>{{ fmt(row.q4Dp) }}</td>
                    <td class="tl">{{ row.remark }}</td>
                  </tr>
                  <tr class="total">
                    <td class="tl">Total</td>
                    <td>{{ fmt(value.total.inv) }}</td>
                    <td>{{ fmt(value.total.opo) }}</td>
                    <td>{{ fmt(value.total.wip) }}</td>
                    <td colspan="4" />
                  </tr>
                </tbody>
              </table>
            </div>
          </div>
        </section>

        <!-- 3 OPO -->
        <section v-show="activeTab === 'opo'" class="ppt-slide qr-slide opo-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ opo.title }}</h2>
          </div>
          <div class="opo-body">
            <!-- PPT slide3：左上饼图 | 右上 KPI 灰框；其下 主要分布表 + 右侧说明 -->
            <div class="opo-upper">
              <div class="opo-pie-panel">
                <div ref="opoPie" class="opo-pie-chart" />
                <div v-if="opoPieLegend.length" class="opo-pie-legend">
                  <div
                    v-for="(row, ri) in opoPieLegendRows"
                    :key="'lr' + ri"
                    class="opo-pie-legend-row"
                  >
                    <span
                      v-for="(item, li) in row"
                      :key="item.name + '-' + li"
                      class="opo-pie-legend-item"
                      :style="{ color: opoPieColor(item._idx) }"
                    >
                      <i class="opo-pie-legend-swatch" :style="{ background: opoPieColor(item._idx) }" aria-hidden="true" />
                      {{ item.name }}
                    </span>
                  </div>
                </div>
              </div>
              <div class="opo-right-block">
                <div class="slide-kpi-bar opo-kpi-box">
                  <div class="slide-kpi opo-kpi">
                    <b>{{ fmt(opo.total) }}</b>
                    <em>环比 {{ opo.vsRef || 'Q2' }}
                      <span :class="opo.vsUp ? 'up' : 'down'">{{ opo.vsUp ? '↑' : '↓' }}{{ Math.abs(opo.vsQ2 || 0) }}%</span>
                    </em>
                  </div>
                  <div class="slide-kpi opo-kpi">
                    <b>{{ fmt(opo.strategy) }}</b>
                    <em>策略金额</em>
                  </div>
                  <div class="slide-kpi opo-kpi">
                    <b>{{ fmt(opo.nonStrategy) }}</b>
                    <em>非策略金额</em>
                  </div>
                </div>
                <div class="opo-detail-row">
                  <div class="opo-dist-frame">
                    <div class="opo-block-title">主要分布：</div>
                    <div class="opo-table-shell">
                      <table
                        class="ppt-table opo-dist-table"
                        :style="{ '--opo-body-rows': opoDistBodyRows }"
                      >
                        <colgroup>
                          <col class="opo-col-strat" />
                          <col class="opo-col-cat" />
                          <col class="opo-col-amt" />
                        </colgroup>
                        <thead>
                          <tr>
                            <th>是否策略</th>
                            <th>品类</th>
                            <th>金额（万元）</th>
                          </tr>
                        </thead>
                        <tbody>
                          <template v-for="(group, gi) in opoDistGroups" :key="'g' + gi">
                            <tr v-for="(row, ri) in group.rows" :key="gi + '-' + ri">
                              <td
                                v-if="ri === 0"
                                class="opo-strategy-cell"
                                :rowspan="group.rows.length"
                              >{{ group.label }}</td>
                              <td>{{ row.category }}</td>
                              <td class="col-amt">{{ fmt(row.amount) }}</td>
                            </tr>
                          </template>
                        </tbody>
                      </table>
                    </div>
                  </div>
                  <div class="opo-notes-panel">
                    <p v-for="(line, idx) in opoNoteLines" :key="idx" class="opo-note-line">{{ line }}</p>
                  </div>
                </div>
              </div>
            </div>
            <div class="opo-bar-panel">
              <div class="opo-bar-plot">
                <div ref="opoBar" class="opo-bar-chart" />
                <table class="opo-bar-grid">
                  <colgroup>
                    <col class="opo-bar-col-stub" />
                    <col
                      v-for="(_, i) in (opo.topBar?.cats || [])"
                      :key="'col' + i"
                    />
                  </colgroup>
                  <tbody>
                    <tr>
                      <th class="opo-bar-grid-stub">品类</th>
                      <th
                        v-for="(c, i) in (opo.topBar?.cats || [])"
                        :key="'h' + i"
                      >{{ c.replace(/\n/g, ' ') }}</th>
                    </tr>
                    <tr>
                      <th class="opo-bar-grid-stub opo-bar-amt-head">
                        <span class="opo-bar-legend" aria-hidden="true" />金额
                      </th>
                      <td v-for="(v, i) in (opo.topBar?.vals || [])" :key="'v' + i">{{ fmt(v) }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </section>

        <!-- 4 原材料 -->
        <section v-show="activeTab === 'raw'" class="ppt-slide qr-slide raw-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ raw.title }}</h2>
          </div>
          <div class="slide-kpi-bar stock-kpis">
            <div v-for="k in raw.kpis" :key="k.label" class="slide-kpi stock-kpi">
              <b>{{ k.value }}<small v-if="k.sub"> {{ k.sub }}</small></b>
              <em>{{ k.label }}</em>
            </div>
          </div>
          <div class="stock-tables">
            <div>
              <h3 class="stock-h">{{ raw.cannotTitle }}</h3>
              <div class="ppt-table-wrap stock-table-wrap">
                <table class="ppt-table stock-detail-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>价值(万元)</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in raw.cannot" :key="'rc' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td class="col-amt">{{ fmt(r.value) }}</td>
                      <td class="tl reason-cell">
                        <span>{{ reasonParts(r.reason).lead }}</span>
                        <span v-if="reasonParts(r.reason).decision" class="reason-decision">{{ reasonParts(r.reason).decision }}</span>
                      </td>
                    </tr>
                    <tr class="total stock-sum-row">
                      <td colspan="2" class="tl">合计</td>
                      <td class="col-amt">{{ fmt(raw.cannotTotal) }}</td>
                      <td />
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
            <div>
              <h3 class="stock-h">{{ raw.slowTitle }}</h3>
              <div class="ppt-table-wrap stock-table-wrap">
                <table class="ppt-table stock-detail-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>价值(万元)</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in raw.slow" :key="'rs' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td class="col-amt">{{ fmt(r.value) }}</td>
                      <td class="tl reason-cell">
                        <span>{{ reasonParts(r.reason).lead }}</span>
                        <span v-if="reasonParts(r.reason).decision" class="reason-decision">{{ reasonParts(r.reason).decision }}</span>
                      </td>
                    </tr>
                    <tr class="total stock-sum-row">
                      <td colspan="2" class="tl">合计</td>
                      <td class="col-amt">{{ fmt(raw.slowTotal) }}</td>
                      <td />
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </section>

        <!-- 5 成品&半成品 -->
        <section v-show="activeTab === 'fg'" class="ppt-slide qr-slide fg-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ fg.title }}</h2>
          </div>
          <div class="slide-kpi-bar stock-kpis">
            <div v-for="k in fg.kpis" :key="k.label" class="slide-kpi stock-kpi">
              <b>{{ k.value }}<small v-if="k.sub"> {{ k.sub }}</small></b>
              <em>{{ k.label }}</em>
            </div>
          </div>
          <div class="stock-tables fg-tables">
            <div class="fg-left">
              <h3 class="stock-h">{{ fg.cannotTitle }}</h3>
              <div class="ppt-table-wrap stock-table-wrap">
                <table class="ppt-table stock-detail-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>半成品</th><th>成品</th><th>总金额</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in fg.cannot" :key="'fc' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td class="col-amt">{{ fmt(r.semi) }}</td>
                      <td class="col-amt">{{ fmt(r.fin) }}</td>
                      <td class="col-amt">{{ fmt(r.total) }}</td>
                      <td class="tl reason-cell">
                        <span>{{ reasonParts(r.reason).lead }}</span>
                        <span v-if="reasonParts(r.reason).decision" class="reason-decision">{{ reasonParts(r.reason).decision }}</span>
                      </td>
                    </tr>
                    <tr class="total stock-sum-row">
                      <td colspan="2" class="tl">合计</td>
                      <td class="col-amt">{{ fmt(fg.cannotSum?.semi) }}</td>
                      <td class="col-amt">{{ fmt(fg.cannotSum?.fin) }}</td>
                      <td class="col-amt">{{ fmt(fg.cannotSum?.total) }}</td>
                      <td />
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
            <div>
              <h3 class="stock-h">{{ fg.slowTitle }}</h3>
              <div class="ppt-table-wrap stock-table-wrap">
                <table class="ppt-table stock-detail-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>半成品</th><th>成品</th><th>总金额</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in fg.slow" :key="'fs' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td class="col-amt">{{ fmt(r.semi) }}</td>
                      <td class="col-amt">{{ fmt(r.fin) }}</td>
                      <td class="col-amt">{{ fmt(r.total) }}</td>
                      <td class="tl reason-cell">
                        <span>{{ reasonParts(r.reason).lead }}</span>
                        <span v-if="reasonParts(r.reason).decision" class="reason-decision">{{ reasonParts(r.reason).decision }}</span>
                      </td>
                    </tr>
                    <tr class="total stock-sum-row">
                      <td colspan="2" class="tl">合计</td>
                      <td class="col-amt">{{ fmt(fg.slowSum?.semi) }}</td>
                      <td class="col-amt">{{ fmt(fg.slowSum?.fin) }}</td>
                      <td class="col-amt">{{ fmt(fg.slowSum?.total) }}</td>
                      <td />
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </section>

        <!-- 6 WIP -->
        <section v-show="activeTab === 'wip'" class="ppt-slide qr-slide wip-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ wip.title }}</h2>
          </div>
          <div class="wip-grid">
            <div class="wip-card">
              <div class="wip-head">
                <span class="wip-head-mark">▶</span>
                iCord WIP 总金额 <strong>{{ wip.icordTotal }}</strong>
              </div>
              <div ref="icordBar" class="chart-wip" />
            </div>
            <div class="wip-card">
              <div class="wip-head">
                <span class="wip-head-mark">▶</span>
                DO WIP 总金额 <strong>{{ wip.doTotal }}</strong>
              </div>
              <div ref="doBar" class="chart-wip" />
            </div>
          </div>
        </section>
      </div>
    </div>
  </div>
</template>

<script>
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import {
  QUARTER_TABS,
  TABS,
  applyQuarterReportPack,
  feeSlide,
  valueSlide,
  opoSlide,
  rawSlide,
  fgSlide,
  wipSlide
} from '../mockData'
import { buildOpoBarOption, buildOpoPieOption, OPO_PIE_COLORS, splitOpoPieLegendRows } from '../opoChartOptions'
import { buildOpoDistGroups } from '../opoDistGroups'
import { normalizeValueLine } from '../valueLineOrder'
import { fetchReportPack } from '../api/quarterlyReport'
import { buildEditableQuarterlyPpt, savePptxBlob } from '../exportQuarterlyPptStructured'
import { applyReportPackToSlides } from '../applyReportPack'
import { feeDistYScale } from '../quarterlyPptCharts'
import { QUARTERLY_PAGE_BG_URL } from '../quarterlyPageBg.js'

const REPORT_BUDGET_YEAR = 2026

/** Innolight PPT 主题色 */
const C = {
  title: '#2D4F6E',
  text: '#2D4F6E',
  muted: '#646464',
  accent: '#216BA5',
  cyan: '#35A6D9',
  green: '#77A241',
  orange: '#EEA512',
  line: '#C8C1BC',
  tableHead: '#E8EEF3',
  page: '#FFFFFF',
  soft: '#F9FAFB'
}

export default {
  name: 'QuarterlyReportHome',
  data() {
    return {
      embedMode: false,
      activeQuarter: 'q4',
      quarterTabs: QUARTER_TABS,
      activeTab: 'fee',
      fee: feeSlide,
      value: valueSlide,
      opo: opoSlide,
      raw: rawSlide,
      fg: fgSlide,
      wip: wipSlide,
      exporting: false,
      chartEls: {},
      charts: {}
    }
  },
  computed: {
    canvasBgStyle() {
      // 见 quarterlyPageBg.js：勿用 BASE_URL，生产 /budget/ 前缀会导致底图 404
      return {
        backgroundImage: `url("${QUARTERLY_PAGE_BG_URL}")`
      }
    },
    activeSlideUnit() {
      const map = {
        fee: this.fee,
        value: this.value,
        opo: this.opo,
        raw: this.raw,
        fg: this.fg,
        wip: this.wip
      }
      return map[this.activeTab]?.unit || ''
    },
    opoNoteLines() {
      return (this.opo.note || '')
        .split(/[；;]/)
        .map((s) => s.trim())
        .filter(Boolean)
    },
    opoDistGroups() {
      return buildOpoDistGroups(this.opo.table, this.opo.strategy, this.opo.nonStrategy)
    },
    opoPieLegend() {
      return (this.opo.pie || []).filter((d) => Number(d.value) > 0)
    },
    opoPieLegendRows() {
      const base = this.opoPieLegend
      let idx = 0
      return splitOpoPieLegendRows(base).map((row) =>
        row.map((item) => {
          const rowItem = { ...item, _idx: idx }
          idx += 1
          return rowItem
        })
      )
    },
    opoDistBodyRows() {
      const n = (this.opoDistGroups || []).reduce((sum, g) => sum + (g.rows?.length || 0), 0)
      return Math.max(n, 1)
    },
    valueNoteLines() {
      return (this.value.note || '')
        .split(/[；;]/)
        .map((s) => s.trim())
        .filter(Boolean)
    },
    valueLineDisplay() {
      return normalizeValueLine(this.value?.line || { cats: [], series: [] })
    },
    tabs() {
      return TABS
    }
  },
  watch: {
    activeQuarter() {
      if (this.activeTab === 'opo') {
        this.$nextTick(() => this.renderOpo())
      }
    },
    activeTab(tab) {
      if (tab === 'opo') {
        this.$nextTick(() => this.renderOpo())
      }
    }
  },
  mounted() {
    const q = new URLSearchParams(window.location.search)
    this.embedMode = q.get('embed') === '1'
    if (this.embedMode) document.documentElement.classList.add('ops-embed-root')
    const quarter = q.get('quarter')
    if (quarter && this.quarterTabs.some((x) => x.key === quarter)) {
      this.activeQuarter = quarter
    }
    this.loadQuarterData(this.activeQuarter).finally(() => {
      this.$nextTick(() => {
        this.renderActiveCharts()
        this.layoutStockRows()
      })
    })
    const tab = q.get('tab')
    if (tab && this.tabs.some((x) => x.key === tab)) {
      this.activeTab = tab
    }
    this.$nextTick(() => {
      window.addEventListener('resize', this.onResize)
      const observeLayout = (...els) => {
        if (typeof ResizeObserver === 'undefined') return
        this._feeRo = new ResizeObserver(() => this.onResize())
        els.filter(Boolean).forEach((el) => this._feeRo.observe(el))
      }
      observeLayout(
        this.$el?.querySelector?.('.qr-canvas'),
        this.$el?.querySelector?.('.fee-dist-panel')
      )
    })
  },
  beforeUnmount() {
    this._feeRo?.disconnect()
    window.removeEventListener('resize', this.onResize)
    document.documentElement.classList.remove('ops-embed-root')
    Object.values(this.charts).forEach((c) => c.dispose())
    this.charts = {}
  },
  methods: {
    fmt(v) {
      if (v === '' || v == null) return ''
      if (v === '-') return '-'
      const n = Number(v)
      if (Number.isNaN(n)) return String(v)
      return n.toLocaleString('en-US')
    },
    opoPieColor(index) {
      return OPO_PIE_COLORS[Number(index) % OPO_PIE_COLORS.length]
    },
    reasonParts(text) {
      const raw = String(text == null ? '' : text).replace(/\\n/g, '\n').trim()
      const idx = raw.search(/决议/)
      if (idx < 0) return { lead: raw, decision: '' }
      return {
        lead: raw.slice(0, idx).replace(/[；;\s\n]+$/g, '').trim(),
        decision: raw.slice(idx).replace(/^\n+/, '').trim()
      }
    },
    setChartRef(key, el) {
      if (el) this.chartEls[key] = el
    },
    slideSkeleton() {
      return {
        fee: { ...feeSlide, groups: [], projectBars: [] },
        value: {
          ...valueSlide,
          note: '',
          line: { cats: [], series: [] },
          rows: [],
          total: { inv: 0, opo: 0, wip: 0 }
        },
        opo: {
          ...opoSlide,
          table: [],
          pie: [],
          topBar: { cats: [], vals: [] },
          note: ''
        },
        raw: { ...rawSlide, kpis: [], cannot: [], slow: [] },
        fg: {
          ...fgSlide,
          kpis: [],
          cannot: [],
          slow: [],
          cannotSum: { semi: '-', fin: '-', total: 0 },
          slowSum: { semi: '-', fin: '-', total: 0 }
        },
        wip: {
          ...wipSlide,
          icord: { cats: [], vals: [] },
          dowip: { cats: [], vals: [] }
        }
      }
    },
    async loadQuarterData(quarterKey) {
      const skeleton = this.slideSkeleton()
      try {
        const apiPack = await fetchReportPack(quarterKey, REPORT_BUDGET_YEAR)
        const slides = applyReportPackToSlides(skeleton, apiPack)
        this.applySlides(slides)
        return
      } catch (e) {
        console.warn('[quarterlyReport] pack API', e?.message || e)
      }
      const pack = { slides: skeleton }
      const slides = applyQuarterReportPack(pack)
      if (slides) this.applySlides(slides)
    },
    applySlides(slides) {
      if (!slides) return
      this.fee = slides.fee
      this.value = slides.value
      this.opo = slides.opo
      this.raw = slides.raw
      this.fg = slides.fg
      this.wip = slides.wip
    },
    resetChartsForDataChange() {
      Object.values(this.charts).forEach((c) => c.dispose())
      this.charts = {}
      this.chartEls = {}
    },
    switchQuarter(key) {
      if (this.activeQuarter === key) return
      this.activeQuarter = key
      this.loadQuarterData(key)
      if (!this.tabs.some((t) => t.key === this.activeTab)) {
        this.activeTab = this.tabs[0]?.key || 'fee'
      }
      this.resetChartsForDataChange()
      this.loadQuarterData(key).finally(() => {
        this.$nextTick(() => this.renderActiveCharts())
      })
    },
    switchTab(key) {
      this.activeTab = key
      this.$nextTick(() => {
        this.renderActiveCharts()
        this.layoutStockRows()
      })
    },
    onResize() {
      Object.values(this.charts).forEach((c) => c.resize())
      if (this.activeTab === 'fee') this.renderFeeDist()
      this.layoutStockRows()
    },
    /** 原材料/成品表：行高交给 CSS（tbody 100% 自动均分），此处仅触发重排 */
    layoutStockRows() {
      if (this.activeTab !== 'raw' && this.activeTab !== 'fg') return
      this.$nextTick(() => {
        requestAnimationFrame(() => {
          const root = this.$el?.querySelectorAll?.('.stock-detail-table') || []
          root.forEach((tbl) => {
            const rows = [...tbl.querySelectorAll('tbody tr')]
            rows.forEach((tr) => {
              tr.style.height = ''
              ;[...tr.children].forEach((td) => {
                td.style.height = ''
              })
            })
          })
        })
      })
    },
    ensureChart(key, el) {
      if (!el) return null
      if (this.charts[key]) {
        this.charts[key].resize()
        return this.charts[key]
      }
      const c = echarts.init(el)
      this.charts[key] = c
      return c
    },
    renderActiveCharts() {
      if (this.activeTab === 'fee') this.renderFee()
      if (this.activeTab === 'value') this.renderValue()
      if (this.activeTab === 'opo') this.renderOpo()
      if (this.activeTab === 'wip') this.renderWip()
      // flex 高度算完后再 resize，避免下方大块空白、图缩在顶部
      this.$nextTick(() => {
        requestAnimationFrame(() => {
          requestAnimationFrame(() => {
            if (this.activeTab === 'fee') {
              this.renderFeeDist()
            } else {
              Object.values(this.charts).forEach((c) => c.resize())
            }
          })
        })
      })
    },
    renderFee() {
      // PPT：环内仅占比；组名、金额在环下方 HTML 展示
      ;(this.fee.groups || []).forEach((g) => {
        const chart = this.ensureChart('gauge_' + g.name, this.chartEls['gauge_' + g.name])
        if (!chart) return
        const rate = Math.max(g.rate, 0)
        const filled = Math.min(rate, 100)
        chart.setOption({
          series: [{
            type: 'gauge',
            startAngle: 180,
            endAngle: 0,
            min: 0,
            max: 100,
            radius: '118%',
            center: ['50%', '74%'],
            pointer: { show: false },
            progress: {
              show: true,
              roundCap: true,
              width: 14,
              itemStyle: { color: g.color }
            },
            axisLine: {
              roundCap: true,
              lineStyle: { width: 14, color: [[1, '#E4EEF6']] }
            },
            splitLine: { show: false },
            axisTick: { show: false },
            axisLabel: { show: false },
            anchor: { show: false },
            title: { show: false },
            detail: {
              valueAnimation: false,
              offsetCenter: [0, '-28%'],
              formatter: () => `${g.rate}%`,
              color: g.color,
              fontSize: 22,
              fontWeight: 700,
              fontFamily: 'Microsoft YaHei, sans-serif'
            },
            data: [{ value: filled }]
          }]
        }, true)
      })
      this.renderFeeDist()
    },
    /** 项目分布 X 轴：按空格/斜杠断行，避免竖排溢出 */
    feeDistAxisLabel(name) {
      const s = String(name || '').replace(/\s+/g, ' ').trim()
      if (!s) return ''
      if (s.length <= 12) return s
      const tokens = s.split(/(\s+|\/|&)/).filter((t) => t && !/^\s+$/.test(t))
      const lines = []
      let line = ''
      const pushLine = () => {
        if (line) lines.push(line)
        line = ''
      }
      const maxPerLine = 14
      tokens.forEach((tok) => {
        if (tok === '/' || tok === '&') {
          if (line) pushLine()
          line = tok === '/' ? '/' : '&'
          return
        }
        const sep = line && !line.endsWith('/') && !line.endsWith('&') ? ' ' : ''
        const candidate = `${line}${sep}${tok}`
        if (candidate.length > maxPerLine && line) {
          pushLine()
          line = tok
        } else {
          line = candidate
        }
      })
      pushLine()
      return lines.length ? lines.join('\n') : s
    },
    /** PPT 项目分布：整图四组，蓝合计底块 + 橙项目柱 + 双 Y 轴 */
    renderFeeDist() {
      const el = this.$refs.feeDistChart
      const chart = this.ensureChart('feeDist', el)
      if (!chart) return
      const blocks = this.fee.projectBars || []
      const n = blocks.length
      if (n === 0) {
        chart.clear()
        return
      }
      chart.resize()
      const cw = chart.getWidth() || el.clientWidth || 1
      const ch = chart.getHeight() || el.clientHeight || 1
      const gap = 0.8
      const yGutterPx = 54
      const yGutterPct = (yGutterPx / cw) * 100
      const edgePad = 0.8
      const edgeL = edgePad + yGutterPct
      const edgeR = edgePad + yGutterPct
      const usable = 100 - edgeL - edgeR - gap * (n - 1)
      const w = usable / n
      let maxLabelLines = 2
      blocks.forEach((block) => {
        ;(block.items || []).forEach((it) => {
          const lines = this.feeDistAxisLabel(it.name).split('\n').length
          if (lines > maxLabelLines) maxLabelLines = lines
        })
      })
      const gridTop = Math.max(46, Math.round(ch * 0.09))
      const gridBottom = Math.max(76, Math.min(Math.round(ch * 0.4), 24 + maxLabelLines * 13))
      const plotSpanPx = ch - gridTop - gridBottom
      const grids = []
      const xAxes = []
      const yAxes = []
      const series = []
      const yScale = feeDistYScale(blocks)
      const yMax = yScale.max
      const yInterval = yScale.interval
      const graphics = [
        {
          type: 'text',
          left: 'center',
          top: 2,
          style: { text: '项目分布', fill: '#2D4F6E', font: '600 13px Microsoft YaHei, sans-serif', textAlign: 'center' }
        },
        {
          type: 'group',
          left: 'center',
          top: 20,
          children: [
            { type: 'rect', shape: { x: -78, y: 2, width: 10, height: 10 }, style: { fill: 'rgba(157, 195, 230, 0.9)' } },
            { type: 'text', style: { x: -64, y: 0, text: '合计', fill: '#646464', font: '11px Microsoft YaHei, sans-serif' } },
            { type: 'rect', shape: { x: -18, y: 2, width: 10, height: 10 }, style: { fill: '#ED7D31' } },
            { type: 'text', style: { x: -4, y: 0, text: '项目物耗-财务', fill: '#646464', font: '11px Microsoft YaHei, sans-serif' } }
          ]
        }
      ]
      const blueGrad = {
        type: 'linear',
        x: 0,
        y: 1,
        x2: 0,
        y2: 0,
        colorStops: [
          { offset: 0, color: 'rgba(141, 185, 225, 0.95)' },
          { offset: 0.45, color: 'rgba(189, 215, 238, 0.65)' },
          { offset: 1, color: 'rgba(236, 245, 252, 0.2)' }
        ]
      }

      blocks.forEach((block, i) => {
        const left = edgeL + i * (w + gap)
        const right = 100 - left - w
        const last = block.items.length - 1
        const labelCount = (block.items || []).length
        grids.push({
          left: `${left}%`,
          right: `${right}%`,
          top: gridTop,
          bottom: gridBottom,
          containLabel: false
        })
        xAxes.push({
          gridIndex: i,
          type: 'category',
          data: block.items.map((it) => it.name),
          axisTick: { show: false },
          axisLine: { lineStyle: { color: '#C8D0D8' } },
          axisLabel: {
            interval: 0,
            rotate: 0,
            fontSize: 7,
            lineHeight: 11,
            color: '#7A8694',
            margin: 10,
            hideOverlap: false,
            align: 'center',
            verticalAlign: 'top',
            overflow: 'truncate',
            width: Math.max(36, Math.round((cw * w) / 100 / Math.max(labelCount, 1) - 4)),
            formatter: (val) => this.feeDistAxisLabel(val)
          }
        })
        yAxes.push({
          gridIndex: i,
          type: 'value',
          min: 0,
          max: yMax,
          interval: yInterval,
          show: false,
          axisLine: { show: false },
          axisTick: { show: false },
          splitLine: { show: false },
          axisLabel: { show: false }
        })
        series.push({
          type: 'bar',
          name: i === 0 ? '项目物耗-财务' : undefined,
          xAxisIndex: i,
          yAxisIndex: i,
          data: block.items.map((it) => it.value),
          barWidth: '34%',
          z: 3,
          itemStyle: { color: '#ED7D31', borderRadius: [1, 1, 0, 0] },
          label: {
            show: true,
            position: 'top',
            fontSize: 10,
            color: '#4A5560',
            formatter: (p) => {
              const pct = block.total ? Math.round((p.value / block.total) * 100) : 0
              return `${pct}%`
            }
          },
          // 整组浅蓝合计底块（一张连续矩形）
          markArea: {
            silent: true,
            z: 1,
            itemStyle: { color: blueGrad },
            data: [[
              { xAxis: -0.48, yAxis: 0 },
              { xAxis: last + 0.48, yAxis: block.total }
            ]]
          },
        })
        const cx = cw * (left + w / 2) / 100
        graphics.push(
          {
            type: 'text',
            silent: true,
            style: {
              x: cx,
              y: 32,
              text: `TOP5 占比${block.top5 ?? block.top4}%`,
              textAlign: 'center',
              textVerticalAlign: 'top',
              fill: '#5B6B7A',
              font: '10px Microsoft YaHei, sans-serif'
            }
          },
          {
            type: 'text',
            silent: true,
            style: {
              x: cx,
              y: 46,
              text: this.fmt(block.total),
              textAlign: 'center',
              textVerticalAlign: 'top',
              fill: '#3D4650',
              font: '700 12px Microsoft YaHei, sans-serif'
            }
          },
          {
            type: 'text',
            silent: true,
            style: {
              x: cx,
              y: ch - 4,
              text: block.short || block.group,
              textAlign: 'center',
              textVerticalAlign: 'bottom',
              fill: '#2D4F6E',
              font: '600 11px Microsoft YaHei, sans-serif'
            }
          }
        )
      })

      const labelStyle = {
        fill: '#8A94A0',
        font: '9px Microsoft YaHei, sans-serif',
        textVerticalAlign: 'middle'
      }
      const fmtTick = (v) => Math.round(Number(v) || 0).toLocaleString('en-US')
      for (let tick = 0; tick <= yMax + yInterval * 0.01; tick += yInterval) {
        const y = gridTop + plotSpanPx * (1 - tick / yMax)
        const text = fmtTick(tick)
        graphics.push(
          {
            type: 'text',
            silent: true,
            left: 2,
            top: y,
            style: { ...labelStyle, text, textAlign: 'right', width: yGutterPx - 6 }
          },
          {
            type: 'text',
            silent: true,
            right: 2,
            top: y,
            style: { ...labelStyle, text, textAlign: 'left', width: yGutterPx - 6 }
          }
        )
      }

      chart.setOption({
        animation: false,
        legend: { show: false },
        grid: grids,
        xAxis: xAxes,
        yAxis: yAxes,
        series,
        graphic: graphics
      }, true)
      chart.resize()
    },
    /** 绿 OPO 在上、蓝库存在下、橙 WIP 再靠下，固定错开不叠字 */
    valueLineLabelStyle(seriesName) {
      if (seriesName === 'OPO') {
        return { position: 'top', distance: 28 }
      }
      if (seriesName === '库存') {
        return { position: 'bottom', distance: 10 }
      }
      // WIP
      return { position: 'bottom', distance: 26 }
    },
    renderValue() {
      const chart = this.ensureChart('valueLine', this.$refs.valueLine)
      if (!chart) return
      const line = this.valueLineDisplay
      const seriesList = line.series || []
      chart.setOption({
        color: seriesList.map((s) => s.color),
        legend: {
          show: true,
          left: 'center',
          top: 2,
          itemWidth: 16,
          itemHeight: 8,
          itemGap: 18,
          textStyle: { color: C.text, fontSize: 11 }
        },
        // 图略上移：加大 bottom，给库存/WIP 下方数字留空
        grid: { left: 56, right: 12, top: 40, bottom: 48 },
        tooltip: { trigger: 'axis' },
        xAxis: {
          type: 'category',
          boundaryGap: true,
          data: line.cats || [],
          axisLabel: { show: false },
          axisTick: { show: false },
          axisLine: { lineStyle: { color: C.line } }
        },
        yAxis: {
          type: 'value',
          // 与 PPT 一致：去掉横向网格线
          splitLine: { show: false },
          axisLine: { show: false },
          axisTick: { show: false },
          axisLabel: { color: C.muted, fontSize: 10 }
        },
        series: seriesList.map((s) => {
          const place = this.valueLineLabelStyle(s.name)
          return {
            name: s.name,
            type: 'line',
            // 与 PPT 一致：直线段折线，不用平滑曲线
            smooth: false,
            symbol: 'circle',
            symbolSize: 6,
            data: s.data,
            lineStyle: { width: 2.4 },
            label: {
              show: true,
              position: place.position,
              distance: place.distance,
              fontSize: 10,
              fontWeight: 600,
              color: s.color,
              textBorderColor: '#ffffff',
              textBorderWidth: 3,
              formatter: (p) => this.fmt(p.value)
            },
            labelLayout: { hideOverlap: false }
          }
        })
      }, true)
    },
    renderOpo() {
      const pie = this.ensureChart('opoPie', this.$refs.opoPie)
      if (pie) {
        const drawPie = () => {
          pie.resize()
          pie.setOption(buildOpoPieOption(this.opo.pie), true)
        }
        drawPie()
        this.$nextTick(() => {
          requestAnimationFrame(drawPie)
        })
      }
      const bar = this.ensureChart('opoBar', this.$refs.opoBar)
      if (bar) {
        const drawBar = () => {
          bar.resize()
          bar.setOption(
            buildOpoBarOption(this.opo.topBar?.cats || [], this.opo.topBar?.vals || [], (v) => this.fmt(v)),
            true
          )
        }
        drawBar()
        this.$nextTick(() => {
          requestAnimationFrame(drawBar)
        })
      }
    },
    renderWip() {
      const mk = (key, ref, cats, vals, amountTitle) => {
        const chart = this.ensureChart(key, ref)
        if (!chart) return
        chart.setOption({
          grid: { left: 4, right: 64, top: 28, bottom: 8, containLabel: true },
          xAxis: {
            type: 'value',
            splitLine: { show: false },
            axisLine: { show: false },
            axisTick: { show: false },
            axisLabel: { show: false }
          },
          yAxis: {
            type: 'category',
            data: cats.slice().reverse(),
            axisLine: { show: false },
            axisTick: { show: false },
            axisLabel: {
              fontSize: 10,
              color: C.text,
              width: 200,
              overflow: 'break',
              lineHeight: 14,
              align: 'right',
              margin: 12
            }
          },
          graphic: [
            {
              type: 'text',
              left: '22%',
              top: 4,
              style: {
                text: '项目',
                fill: '#646464',
                font: '600 11px Microsoft YaHei, sans-serif',
                textAlign: 'center'
              }
            },
            {
              type: 'text',
              left: '78%',
              top: 4,
              style: {
                text: amountTitle,
                fill: '#646464',
                font: '600 11px Microsoft YaHei, sans-serif',
                textAlign: 'center'
              }
            }
          ],
          series: [{
            type: 'bar',
            data: vals.slice().reverse(),
            barWidth: 14,
            itemStyle: {
              color: '#2D5070',
              borderRadius: [0, 1, 1, 0]
            },
            label: {
              show: true,
              position: 'right',
              fontSize: 10,
              color: '#2D4F6E',
              fontWeight: 600,
              formatter: (p) => this.fmt(p.value)
            }
          }]
        }, true)
      }
      mk('icordBar', this.$refs.icordBar, this.wip.icord.cats, this.wip.icord.vals, 'iCord WIP金额')
      mk('doBar', this.$refs.doBar, this.wip.dowip.cats, this.wip.dowip.vals, 'DO WIP金额')
    },
    quarterExportLabel() {
      return (
        this.quarterTabs.find((q) => q.key === this.activeQuarter)?.label ||
        this.activeQuarter
      )
    },
    async waitSlideChartsReady() {
      await this.$nextTick()
      await new Promise((r) => {
        requestAnimationFrame(() => requestAnimationFrame(r))
      })
      this.renderActiveCharts()
      this.layoutStockRows()
      await new Promise((r) => setTimeout(r, 380))
      Object.values(this.charts).forEach((c) => {
        try {
          c?.resize?.()
        } catch (_) {
          /* ignore */
        }
      })
      await new Promise((r) => setTimeout(r, 150))
    },
    /** 导出 PPT：可编辑原生图表 + 表格，版式对齐页面（非截图） */
    async exportPpt() {
      if (this.exporting) return
      this.exporting = true
      try {
        ElMessage.info('正在生成可编辑 PPT（原生图表与表格）…')
        const pptx = await buildEditableQuarterlyPpt({
          slides: {
            fee: this.fee,
            value: { ...this.value, line: this.valueLineDisplay },
            opo: this.opo,
            raw: this.raw,
            fg: this.fg,
            wip: this.wip
          },
          fmt: (v) => this.fmt(v),
          opoNoteLines: this.opoNoteLines,
          valueNoteLines: this.valueNoteLines
        })
        const stamp = new Date()
        const pad = (n) => String(n).padStart(2, '0')
        const qLabel = this.quarterExportLabel()
        const name = `Y26季度报告_${qLabel}_${stamp.getFullYear()}${pad(stamp.getMonth() + 1)}${pad(stamp.getDate())}.pptx`
        await savePptxBlob(pptx, name)
        ElMessage.success('PPT 已导出（图表与表格可在 PowerPoint 中编辑）')
      } catch (e) {
        console.error(e)
        ElMessage.error(e?.message || '导出失败')
      } finally {
        this.exporting = false
      }
    }
  }
}
</script>

<style scoped>
.qr-page {
  height: 100%;
  min-height: 100%;
  overflow: hidden;
  color: #2D4F6E;
  font-family: 'Segoe UI', 'PingFang SC', 'Microsoft YaHei', sans-serif;
  background-color: #F2F5F9;
}

.qr-shell {
  height: 100%;
  min-height: 100%;
  padding: 8px 1.6% 8px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  position: relative;
  z-index: 1;
}

.qr-head {
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  margin: 0 0 6px;
  padding: 8px 10px;
  box-sizing: border-box;
  position: relative;
  z-index: 2;
  background: rgba(255, 255, 255, 0.78);
  backdrop-filter: blur(6px);
  border: 1px solid rgba(215, 223, 231, 0.65);
  border-radius: 6px;
  flex: 0 0 auto;
  max-width: 100%;
}

.qr-subnav-row {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 10px;
  min-width: 0;
  width: 100%;
  flex-wrap: wrap;
}

.qr-quarters {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  width: 100%;
}

.qr-quarter-tab {
  border: 1px solid #B8C9D8;
  background: rgba(255, 255, 255, 0.95);
  color: #4A5560;
  font-size: 17px;
  font-weight: 700;
  padding: 12px 16px;
  border-radius: 6px;
  cursor: pointer;
  width: 100%;
  text-align: center;
  letter-spacing: 0.04em;
  box-sizing: border-box;
}

.qr-quarter-tab:hover {
  border-color: #216BA5;
  color: #216BA5;
}

.qr-quarter-tab.active {
  color: #fff;
  background: linear-gradient(180deg, #164A74 0%, #1A5A8C 100%);
  border-color: #164A74;
  box-shadow: 0 1px 3px rgba(22, 74, 116, 0.3);
}

.qr-head-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex: 0 0 auto;
  margin-left: auto;
  max-width: 100%;
}

.qr-unit-head {
  font-size: 13px;
  font-weight: 700;
  color: #1a1a1a;
  white-space: nowrap;
}

.qr-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  min-width: 0;
  flex: 1 1 320px;
}

.qr-tab {
  border: 1px solid #C8D5E0;
  background: #fff;
  color: #646464;
  font-size: 15px;
  font-weight: 600;
  padding: 8px 16px;
  border-radius: 4px;
  cursor: pointer;
  line-height: 1.25;
}

.qr-tab:hover {
  border-color: #35A6D9;
  color: #216BA5;
}

.qr-tab.active {
  color: #fff;
  background: linear-gradient(180deg, #2A7BB8 0%, #216BA5 100%);
  border-color: #1A5A8C;
  box-shadow: 0 1px 3px rgba(33, 107, 165, 0.28);
}

.qr-canvas {
  flex: 1;
  min-height: 0;
  border: 1px solid rgba(215, 223, 231, 0.45);
  border-radius: 6px;
  /* 上：标题行让出右上 logo；下：底部水印 */
  padding: 12px 16px 36px;
  box-shadow: none;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  position: relative;
  z-index: 1;
  background-color: #fff;
  background-repeat: no-repeat;
  background-position: center center;
  background-size: 100% 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.ppt-slide {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  height: 100%;
  width: 100%;
  max-width: 100%;
  box-sizing: border-box;
}

.ppt-top {
  display: flex;
  align-items: flex-start;
  justify-content: flex-start;
  /* 贴到幻灯片左上角（抵消 canvas 内边距），右侧让出 logo */
  margin: -12px 0 6px -16px;
  flex: 0 0 auto;
  box-sizing: border-box;
  position: relative;
  z-index: 3;
  padding-right: 21%;
  /* logo+小字占背景顶部约 12.1%，标题带按幻灯片高度比例预留 */
  height: 13.5%;
  min-height: 60px;
  max-width: calc(100% + 16px);
}

.qr-slide {
  position: relative;
  max-width: 100%;
}

.ppt-title {
  margin: 0;
  display: inline-block;
  font-size: 20px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: #fff;
  background: #2D5070;
  padding: 8px 20px 8px 16px;
  border-radius: 2px;
  box-shadow: 0 1px 3px rgba(22, 74, 116, 0.35);
}

.qr-slide .ppt-title,
.fee-slide .ppt-title {
  font-size: 22px;
  padding: 9px 22px 9px 18px;
}

.qr-slide .wip-card {
  background: rgba(255, 255, 255, 0.55);
  border: 1px solid rgba(183, 201, 217, 0.75);
  box-shadow: 0 1px 2px rgba(45, 79, 110, 0.05);
}

.qr-slide .slide-kpi-bar .slide-kpi {
  background: transparent;
  border: none;
  box-shadow: none;
}

.qr-slide .chart-line,
.qr-slide .chart-pie,
.qr-slide .chart-hbar {
  background: rgba(255, 255, 255, 0.55);
  border-color: rgba(183, 201, 217, 0.75);
}

.qr-slide .ppt-table-wrap {
  background: rgba(255, 255, 255, 0.72);
  border-color: rgba(183, 201, 217, 0.75);
}

.qr-slide .opo-kpis,
.qr-slide .stock-kpis {
  flex: 0 0 auto;
}

.ppt-unit {
  font-size: 12px;
  color: #646464;
  align-self: flex-end;
  padding-bottom: 4px;
}

.fee-sec-title,
.stock-h,
.wip-head {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 700;
  color: #fff;
  background: #2D5070;
  padding: 6px 10px;
  border-radius: 2px;
}

.qr-slide .stock-table-wrap {
  flex: 1 1 auto;
  min-height: 0;
  max-height: none;
}

.qr-slide .stock-kpi b {
  color: #C47A2C;
}

/* 行高比例对齐 quarterlySlideLayout FEE（distY≈35% 上区 / 65% 项目分布） */
.fee-slide {
  display: grid;
  grid-template-rows: minmax(52px, 13.5%) minmax(128px, 26%) minmax(0, 1fr);
  gap: 6px;
  height: 100%;
  min-height: 0;
}

/* PPT 上排：标题一行 + 左 KPI + 右四圆环 */
.fee-row {
  min-height: 0;
  max-height: 100%;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
  padding: 0 4px 2px;
}

.fee-row-head {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) minmax(0, 1.55fr);
  align-items: center;
  min-width: 0;
}

.fee-row-head-title {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  color: #2D4F6E;
  text-align: center;
  line-height: 1.35;
}

.fee-row-body {
  display: grid;
  grid-template-columns: minmax(280px, 1fr) minmax(0, 1.55fr);
  gap: 20px;
  align-items: center;
  min-width: 0;
}

.fee-usage,
.fee-budget,
.wip-card,
.value-note {
  background: transparent;
  border: none;
  border-radius: 0;
  padding: 2px 4px;
  box-shadow: none;
}

.fee-budget {
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.fee-usage {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.fee-gauges {
  flex: 1 1 auto;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
  min-width: 0;
  align-items: center;
}

.fee-gauge {
  display: flex;
  flex-direction: column;
  min-height: 0;
  align-items: center;
  min-width: 0;
}

.chart-gauge {
  width: 100%;
  height: clamp(88px, 12vh, 120px);
  max-width: 168px;
  margin: 0 auto -22px;
  flex: 0 0 auto;
}

.fee-gauge-name,
.fee-gauge-amt {
  width: 100%;
  text-align: center;
  line-height: 1.3;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.fee-gauge-name {
  margin-top: 0;
  font-size: 13px;
  font-weight: 700;
  position: relative;
  z-index: 1;
}

.fee-gauge-amt {
  font-size: 13px;
  font-weight: 600;
  color: #5E6972;
}

.fee-budget-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 0;
  align-items: stretch;
}

.fee-metric {
  text-align: center;
  padding: 4px 8px;
  box-sizing: border-box;
}

.fee-metric em,
.opo-kpi em,
.stock-kpi em {
  display: block;
  font-style: normal;
  font-size: 12px;
  color: #646464;
  margin-top: 2px;
}

.fee-metric b,
.opo-kpi b,
.stock-kpi b {
  display: block;
  font-size: 24px;
  line-height: 1.1;
  color: #1A1A1A;
  font-weight: 700;
}

.fee-metric em {
  font-size: 12px;
}

.fee-metric.std {
  background: rgba(146, 208, 80, 0.35);
  border: none;
  border-radius: 4px;
  padding: 4px 8px;
}

.fee-metric.std b {
  color: #1A1A1A;
}

.opo-kpi b {
  color: #C47A2C;
  font-size: 26px;
}

.fee-dist {
  min-height: 0;
  display: flex;
  flex-direction: column;
  width: 100%;
  overflow: hidden;
}

.fee-dist-panel {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 2px 4px 4px;
  border: 1px solid rgba(180, 198, 214, 0.9);
  border-radius: 2px;
  background: rgba(255, 255, 255, 0.55);
}

.chart-fee-dist {
  flex: 1 1 auto;
  min-height: 240px;
  width: 100%;
  height: 100%;
}

.qr-slide .value-layout {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.value-top {
  /* 折线图铺满整行，说明文字叠在右上角，不挤占图表宽度 */
  flex: 1.35 1 0;
  min-height: 260px;
  max-height: none;
  display: flex;
  flex-direction: column;
  position: relative;
  min-width: 0;
}

.value-chart-panel {
  flex: 1 1 auto;
  min-height: 0;
  width: 100%;
  display: flex;
  flex-direction: column;
  background: transparent;
  overflow: hidden;
}

.value-slide .value-line-chart {
  flex: 1 1 auto;
  min-height: 220px;
  /* 图表 + 小表之间留 4px，避免视觉贴边被误认为裁切 */
  margin-bottom: 4px;
  border: none;
  background: transparent;
}

.qr-slide .chart-line {
  flex: 1 1 auto;
  min-height: 150px;
  border: none;
  border-radius: 0;
  margin: 0;
  background: transparent;
}

.value-chart-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 11px;
  flex: 0 0 auto;
}

.value-chart-table th,
.value-chart-table td {
  border: 1px solid #E2E8EE;
  padding: 3px 6px;
  text-align: center;
  white-space: nowrap;
  line-height: 1.35;
}

/* 小表金额（库存/WIP/OPO 数值）加粗 */
.value-chart-table tbody td:not(.name-col) {
  font-weight: 700;
}

/* 小表名称列（库存/OPO/WIP）与图例一致居中 */
.value-chart-table th.name-col,
.value-chart-table td.name-col {
  text-align: center;
  padding-left: 4px;
  padding-right: 4px;
  font-weight: 600;
  width: 56px;
}

.value-slide .value-chart-table {
  margin-left: 56px;
  width: calc(100% - 56px - 12px);
  box-sizing: border-box;
}

.value-chart-table thead th {
  background: rgba(232, 238, 243, 0.9);
  color: #646464;
  font-weight: 600;
}

/* 价值分布大表：表体均分可用高度，合计行永不被裁 */
.ppt-table-wrap.value-table-wrap {
  flex: 1 1 auto;
  min-height: 0;
  max-height: none;
  overflow: hidden;
  display: flex;
}

.value-detail-table {
  flex: 1 1 auto;
  height: 100%;
}

.value-detail-table tbody {
  height: 100%;
}

/* 表头：两行都留足高度，长标题不拥挤 */
.value-detail-table thead th {
  padding: 4px 5px;
  line-height: 1.3;
  vertical-align: middle;
}

/* 价值分布大表：固定列宽，中间 6 列等宽，项目列加宽保证单行 */
.qr-slide .value-detail-table {
  table-layout: fixed;
}

/* 仅第一行表头设列宽（项目 / 金额组 / 数量组，含交付说明） */
.value-detail-table thead tr:first-child th:nth-child(1) { width: 26%; }
.value-detail-table thead tr:first-child th:nth-child(2) { width: 27%; }
.value-detail-table thead tr:first-child th:nth-child(3) { width: 47%; }

/* 第二行 7 个子表头：金额 3 列各 9%，数量 4 列各 11.75%（含交付说明） */
.value-detail-table thead tr:nth-child(2) th:nth-child(1),
.value-detail-table thead tr:nth-child(2) th:nth-child(2),
.value-detail-table thead tr:nth-child(2) th:nth-child(3) {
  width: 9%;
}

.value-detail-table thead tr:nth-child(2) th:nth-child(n+4) {
  width: 11.75%;
}

/* 项目列单行显示 */
.value-detail-table tbody td:nth-child(1) {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 交付说明列允许换行 */
/* 交付说明列允许换行，和全表一致居中 */
.value-detail-table tbody td:nth-child(8) {
  white-space: normal;
  word-break: break-word;
  text-align: center;
}

/* 小表：名称列固定宽，其余四列等宽 */
.value-chart-table {
  table-layout: fixed;
}

.value-chart-table thead th:not(.name-col) {
  width: auto;
}

/* 价值分布表体：竖线 + 紧凑行高 */
.qr-slide .value-detail-table tbody td {
  padding: 2px 5px;
  line-height: 1.2;
  border-right: 1px solid #DCE4EB;
}

/* 价值分布大表：表头（含库存/OPO/WIP）与数值居中；项目列正文仍左对齐见下方 */
.qr-slide .value-detail-table th,
.qr-slide .value-detail-table td {
  text-align: center;
}

.qr-slide .value-detail-table thead tr:nth-child(2) th {
  text-align: center;
}

/* 正文数字不加粗；表头比正文大一号并加粗，行高加大 */
.qr-slide .value-detail-table thead th {
  font-size: 9px;
  font-weight: 700;
  padding: 4px 3px;
  line-height: 1.25;
}

.qr-slide .value-detail-table tbody td {
  font-size: 9px;
  font-weight: 400;
  padding: 3px 3px;
  line-height: 1.25;
}

.qr-slide .value-detail-table tr.total td {
  font-weight: 800;
}

.value-detail-table th:last-child,
.value-detail-table td:last-child {
  border-right: none;
}

.value-detail-table thead th {
  line-height: 1.25;
  text-align: center;
}

.value-detail-table thead tr:first-child th {
  border-bottom: 1px solid rgba(255, 255, 255, 0.35);
}

/* 项目列与金额组之间的竖线 */
.value-detail-table thead tr:first-child th:nth-child(1) {
  border-right: 2px solid rgba(255, 255, 255, 0.9);
}

/* 金额组（库存/OPO/WIP）与数量组之间的竖线 */
.value-detail-table thead tr:first-child th:nth-child(2) {
  border-right: 2px solid rgba(255, 255, 255, 0.9);
}

.value-detail-table thead tr:nth-child(2) th:nth-child(3) {
  border-right: 2px solid rgba(255, 255, 255, 0.9);
}

.qr-slide .value-detail-table tbody td:nth-child(1) {
  border-right: 2px solid #B8C4CE;
}

.qr-slide .value-detail-table tbody td:nth-child(4) {
  border-right: 2px solid #B8C4CE;
}

.value-slide .value-note {
  position: absolute;
  top: 2px;
  right: 8px;
  width: 280px;
  max-width: 34%;
  font-size: 12px;
  line-height: 1.45;
  background: transparent;
  border: none;
  box-shadow: none;
  padding: 0;
  color: #C0392B;
  text-align: left;
  z-index: 2;
  pointer-events: none;
}

.value-slide .value-note p {
  margin: 0 0 8px;
}

.ppt-table-wrap {
  overflow: auto;
  max-height: 340px;
  border: 1px solid #D7DFE7;
  border-radius: 4px;
  background: rgba(255,255,255,0.82);
}

.ppt-table-wrap.short {
  max-height: 260px;
}

.ppt-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.ppt-table th,
.ppt-table td {
  padding: 6px 8px;
  border-bottom: 1px solid #E8EEF3;
  text-align: right;
  white-space: nowrap;
}

.ppt-table th {
  position: sticky;
  top: 0;
  background: #2D5070;
  color: #fff;
  font-weight: 600;
  z-index: 1;
  border-bottom: 1px solid #C8D5E0;
}

.ppt-table .tl {
  text-align: center;
}

.ppt-table tr.total td {
  font-weight: 700;
  background: #F3F7FA;
}

/* PPT：顶栏 KPI 一条白底横栏 + 竖分隔 */
.slide-kpi-bar {
  display: flex;
  flex-direction: row;
  align-items: stretch;
  gap: 0;
  margin-bottom: 10px;
  padding: 12px 8px;
  background: rgba(255, 255, 255, 0.92);
  border: 1px solid #D7DFE7;
  border-radius: 6px;
  box-shadow: 0 1px 4px rgba(45, 79, 110, 0.04);
}

.slide-kpi-bar .slide-kpi {
  flex: 1 1 0;
  min-width: 0;
  text-align: center;
  padding: 2px 10px;
  position: relative;
  border: none;
  border-radius: 0;
  box-shadow: none;
  background: transparent;
}

.slide-kpi-bar .slide-kpi + .slide-kpi::before {
  content: '';
  position: absolute;
  left: 0;
  top: 10%;
  bottom: 10%;
  width: 1px;
  background: #C8D4DE;
}

.slide-section-label {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 700;
  color: #2D4F6E;
}

.opo-kpi b,
.stock-kpi b {
  color: #C47A2C;
}

.opo-kpi .down {
  color: #C0392B;
}

.opo-kpi .up {
  color: #77A241;
}

.opo-slide .opo-body {
  flex: 1;
  min-height: 0;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  overflow: hidden;
  display: grid;
  grid-template-rows: minmax(0, 1.02fr) minmax(200px, 0.98fr);
  gap: 12px;
  box-sizing: border-box;
}

/* 上：饼图+KPI+表；下：TOP10（上区不溢出，避免压住 TOP10） */
.opo-slide .opo-upper {
  grid-row: 1;
  min-height: 0;
  max-height: 100%;
  overflow: hidden;
  display: grid;
  grid-template-columns: minmax(0, 34%) minmax(0, 1fr);
  gap: 8px;
  align-items: stretch;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  padding-bottom: 2px;
  box-sizing: border-box;
}

.opo-slide .opo-pie-panel {
  min-height: 0;
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
  align-self: stretch;
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.opo-slide .opo-pie-chart {
  flex: 1 1 auto;
  width: 100%;
  height: 100%;
  min-height: 148px;
  background: transparent;
  border: none;
}

.opo-slide .opo-pie-legend {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 8px;
  padding: 4px 2px 8px;
  width: 100%;
  box-sizing: border-box;
}

.opo-slide .opo-pie-legend-row {
  display: flex;
  justify-content: center;
  align-items: center;
  flex-wrap: nowrap;
  gap: 14px;
}

.opo-slide .opo-pie-legend-item {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 10px;
  font-weight: 600;
  white-space: nowrap;
}

.opo-slide .opo-pie-legend-swatch {
  display: inline-block;
  width: 11px;
  height: 7px;
  border-radius: 1px;
  flex-shrink: 0;
}

.opo-slide .opo-right-block {
  min-width: 0;
  max-width: 100%;
  min-height: 0;
  height: 100%;
  align-self: stretch;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.opo-slide .opo-kpi-box.slide-kpi-bar {
  flex: 0 0 auto;
  margin-bottom: 4px;
  padding: 5px 8px;
  max-height: 72px;
}

.opo-slide .opo-kpi-box .opo-kpi b {
  font-size: 19px;
  line-height: 1.15;
}

.opo-slide .opo-kpi-box .opo-kpi em {
  font-size: 11px;
}

.opo-slide .opo-detail-row {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  margin-top: 6px;
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  grid-template-rows: minmax(0, 1fr);
  column-gap: 10px;
  align-items: stretch;
  overflow: hidden;
}

.opo-slide .opo-dist-frame {
  grid-column: 1;
  grid-row: 1;
  min-height: 0;
  min-width: 0;
  height: 100%;
  display: flex;
  flex-direction: column;
  box-sizing: border-box;
  padding: 6px 8px 8px;
  border: 1px solid #b4c6d6;
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.96);
  box-shadow: 0 1px 3px rgba(45, 79, 110, 0.06);
}

.opo-slide .opo-dist-frame .opo-block-title {
  flex: 0 0 auto;
  margin: 0 0 4px;
}

.opo-slide .opo-detail-row .opo-table-shell {
  flex: 1 1 auto;
  min-height: 0;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  padding: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  background: transparent;
}

.opo-slide .opo-detail-row .opo-notes-panel {
  grid-column: 2;
  grid-row: 1;
  height: 100%;
  min-height: 0;
  margin-top: 0;
  min-width: 0;
  max-width: 100%;
  align-self: stretch;
}

.opo-slide .opo-table-panel {
  min-height: 0;
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.opo-slide .opo-block-title {
  margin: 0 0 6px;
  font-size: 13px;
  font-weight: 700;
  color: #2D4F6E;
}

.opo-col-strat {
  width: 24%;
}

.opo-col-cat {
  width: 46%;
}

.opo-col-amt {
  width: 30%;
}

/* 策略列合并单元格，垂直居中 */
.opo-strategy-cell {
  vertical-align: middle;
  text-align: center;
  font-weight: 600;
  background: rgba(232, 238, 243, 0.55);
}

.opo-slide .opo-table-shell .opo-dist-table {
  width: 100%;
  flex: 1 1 auto;
  height: 100%;
  min-height: 120px;
  margin: 0;
  table-layout: fixed;
  border-collapse: collapse;
  border: 1px solid #c8d5e0;
  box-sizing: border-box;
  font-size: 10px;
}

.opo-slide .opo-dist-table th,
.opo-slide .opo-dist-table td {
  padding: 4px 6px;
  line-height: 1.3;
  text-align: center;
  vertical-align: middle;
  border: 1px solid #c8d5e0;
  box-sizing: border-box;
}

/* 表头：与全站 ppt-table 深蓝一致 */
.opo-slide .opo-dist-table thead th {
  background: linear-gradient(180deg, #2a7bb8 0%, #216ba5 100%) !important;
  color: #fff !important;
  font-weight: 700;
  border-color: #1a5a8c;
  border-bottom: 1px solid #164a74;
  position: static;
}

.opo-slide .opo-dist-table thead th {
  height: 28px;
}

.opo-slide .opo-dist-table td:nth-child(2) {
  white-space: normal;
  word-break: break-word;
}

.opo-slide .opo-dist-table .opo-strategy-cell {
  font-weight: 600;
  background: rgba(232, 238, 243, 0.55);
}

.opo-slide .opo-dist-table td.col-amt {
  white-space: nowrap;
  font-weight: 700;
}

/* 表体在格内均分/可滚，不撑破上区 */
.opo-slide .opo-dist-table tbody tr {
  height: auto;
  min-height: 22px;
  max-height: calc((100% - 28px) / var(--opo-body-rows, 8));
}

.opo-slide .opo-notes-panel {
  min-height: 0;
  margin-top: 0;
  padding: 10px 12px;
  overflow: auto;
  box-sizing: border-box;
  border: 1px solid #D7DFE7;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.92);
}

.opo-slide .opo-note-line {
  margin: 0 0 12px;
  font-size: 11px;
  line-height: 1.55;
  color: #2D4F6E;
  font-family: 'Microsoft YaHei', sans-serif;
  word-break: break-word;
}

.opo-slide .opo-note-line:last-child {
  margin-bottom: 0;
}

.opo-slide .opo-bar-panel {
  grid-row: 2;
  min-height: 0;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  margin-top: 0;
  position: relative;
  z-index: 1;
  padding: 6px 8px 8px;
  overflow: hidden;
  box-sizing: border-box;
  border: 1px solid #d7dfe7;
  border-radius: 6px;
  background: rgba(255, 255, 255, 0.92);
}

/* 柱图 + 底表同一面板（对齐 PPT：Y 轴左留白 = 表首列「品类/金额」） */
.opo-slide .opo-bar-plot {
  display: flex;
  flex-direction: column;
  min-height: 0;
  min-width: 0;
  width: 100%;
  height: 100%;
  gap: 0;
}

.opo-slide .opo-bar-chart {
  flex: 1 1 auto;
  min-height: 120px;
  min-width: 0;
  width: 100%;
  max-width: 100%;
  overflow: hidden;
  background: transparent;
  border: none;
}

.opo-bar-col-stub {
  width: 58px;
}

.opo-bar-grid {
  flex: 0 0 auto;
  margin: 0;
  width: 100%;
  border-collapse: collapse;
  font-size: 8px;
  table-layout: fixed;
  background: rgba(255, 255, 255, 0.88);
  border: 1px solid rgba(183, 201, 217, 0.75);
  border-top: 1px solid #c8d0d8;
}

.opo-bar-grid th,
.opo-bar-grid td {
  border: none;
  border-left: 1px solid #e2e8ee;
  padding: 4px 3px;
  text-align: center;
  white-space: normal;
  word-break: break-all;
  line-height: 1.25;
  overflow: hidden;
  text-overflow: ellipsis;
  vertical-align: middle;
}

.opo-bar-grid-stub {
  width: 58px;
  min-width: 58px;
  max-width: 58px;
  border-left: none !important;
  background: rgba(232, 238, 243, 0.95);
  color: #646464;
  font-weight: 700;
  font-size: 8px;
}

.opo-bar-grid tr:first-child th:not(.opo-bar-grid-stub) {
  background: rgba(232, 238, 243, 0.95);
  color: #646464;
  font-weight: 600;
  font-size: 8px;
}

.opo-bar-amt-head {
  font-weight: 600;
  white-space: nowrap;
}

.opo-bar-legend {
  display: inline-block;
  width: 10px;
  height: 10px;
  margin-right: 4px;
  vertical-align: middle;
  background: #216ba5;
  border-radius: 1px;
}

.opo-bar-grid td {
  color: #2d4f6e;
  font-weight: 600;
  font-size: 8px;
}

.chart-pie {
  min-height: 200px;
  height: 100%;
  border: 1px solid rgba(183, 201, 217, 0.75);
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.55);
}

.ppt-table .col-amt {
  color: #C47A2C;
  font-weight: 600;
}

.qr-slide.raw-slide .stock-h,
.qr-slide.fg-slide .stock-h {
  background: transparent;
  color: #216BA5;
  padding: 0 0 6px;
  font-size: 13px;
  font-weight: 700;
  border: none;
  border-radius: 0;
}

.qr-slide.raw-slide .stock-h::before,
.qr-slide.fg-slide .stock-h::before {
  content: '';
  display: inline-block;
  width: 0;
  height: 0;
  margin: 0 8px 1px 0;
  vertical-align: middle;
  border-style: solid;
  border-width: 5px 0 5px 8px;
  border-color: transparent transparent transparent #5B9BD5;
}

.reason-cell {
  white-space: normal;
}
.reason-decision {
  display: block;
  color: #C0392B;
  font-weight: 700;
}

.qr-slide.raw-slide .ppt-table tr.stock-sum-row td,
.qr-slide.fg-slide .ppt-table tr.stock-sum-row td {
  background: #2D5070;
  color: #fff;
  border-top: none;
  font-weight: 700;
}

.qr-slide.raw-slide .ppt-table tr.stock-sum-row .col-amt,
.qr-slide.fg-slide .ppt-table tr.stock-sum-row .col-amt {
  color: #fff;
}

/* 原材料 / 成品&半成品：顶栏 KPI + 表内字号、行高加大 */
.qr-slide.raw-slide .stock-kpis,
.qr-slide.fg-slide .stock-kpis {
  padding: 14px 12px;
  margin-bottom: 12px;
}

.qr-slide.raw-slide .stock-kpi b,
.qr-slide.fg-slide .stock-kpi b {
  font-size: 28px;
  line-height: 1.15;
}

.qr-slide.raw-slide .stock-kpi em,
.qr-slide.fg-slide .stock-kpi em {
  font-size: 13px;
  margin-top: 4px;
}

.qr-slide.raw-slide .stock-kpi small,
.qr-slide.fg-slide .stock-kpi small {
  font-size: 16px;
}

/* 标题与合计行同宽：都做满整列宽度的蓝底条，视觉上比正文更宽 */
.qr-slide.raw-slide .stock-h,
.qr-slide.fg-slide .stock-h {
  margin: 0 0 6px;
  font-size: 14px;
  font-weight: 700;
  color: #2D5070;
  background: transparent;
  padding: 5px 2px;
  border-radius: 0;
  box-sizing: border-box;
  width: 100%;
}

.qr-slide.raw-slide .stock-h::before,
.qr-slide.fg-slide .stock-h::before {
  border-width: 6px 0 6px 9px;
  border-color: transparent transparent transparent #5B9BD5;
}

.qr-slide.raw-slide .stock-detail-table,
.qr-slide.fg-slide .stock-detail-table {
  font-size: 13px;
  height: 100%;
}

.qr-slide.raw-slide .stock-detail-table th,
.qr-slide.raw-slide .stock-detail-table td,
.qr-slide.fg-slide .stock-detail-table th,
.qr-slide.fg-slide .stock-detail-table td {
  padding: 2px 8px;
  line-height: 1.35;
  vertical-align: middle;
}

/* 行高由 layoutStockRows() 统一按行数均分整框，保证表内每行等高且铺满 */

.qr-slide.raw-slide .stock-detail-table tr,
.qr-slide.fg-slide .stock-detail-table tr {
  height: auto;
}

/* 成品表固定列宽，文字允许换行防止溢出；项目名单行显示 */
.qr-slide.fg-slide .stock-detail-table th,
.qr-slide.fg-slide .stock-detail-table td {
  white-space: normal;
  word-break: break-word;
}

.qr-slide.fg-slide .stock-detail-table td.tl:nth-child(2) {
  white-space: nowrap;
  word-break: normal;
}

/* 表头行（序号/项目…）与合计行完全同高同宽，都比正文行高 */
.qr-slide.raw-slide .stock-detail-table th,
.qr-slide.fg-slide .stock-detail-table th {
  font-size: 13px;
  padding: 0 8px;
  height: 42px;
  line-height: 42px;
}

.qr-slide.raw-slide .stock-detail-table tr.stock-sum-row td,
.qr-slide.fg-slide .stock-detail-table tr.stock-sum-row td {
  padding: 0 8px;
  font-size: 13px;
  height: 42px;
  line-height: 42px;
  border-top: none;
}

.qr-slide.raw-slide .stock-detail-table .col-amt,
.qr-slide.fg-slide .stock-detail-table .col-amt {
  font-size: 13px;
  font-weight: 700;
}

/* 原因列：允许换行（数据里带 \n 的按行断开），字号略小保证两行内放下 */
.qr-slide.raw-slide .stock-detail-table td.tl:last-child,
.qr-slide.fg-slide .stock-detail-table td.tl:last-child {
  white-space: pre-line;
  word-break: break-word;
  line-height: 1.25;
  font-size: 10.5px;
}

.wip-slide .wip-head {
  background: transparent;
  color: #1A1A1A;
  padding: 0 0 6px;
  font-size: 14px;
  font-weight: 700;
  border: none;
  border-radius: 0;
}

.wip-slide .wip-head-mark {
  color: #216BA5;
  font-size: 11px;
  margin-right: 4px;
}

.wip-slide .wip-head strong {
  color: #216BA5;
  margin-left: 4px;
}

.wip-slide .wip-card {
  background: rgba(255, 255, 255, 0.55);
  border: 1px solid rgba(183, 201, 217, 0.75);
  border-radius: 4px;
  padding: 8px 10px 4px;
}

.wip-slide .chart-wip {
  min-height: 280px;
}

.stock-kpi small {
  font-size: 14px;
  color: #646464;
  font-weight: 600;
}

.stock-tables {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 12px;
}

.stock-tables > div {
  min-height: 0;
  display: flex;
  flex-direction: column;
}

/* 表格铺满整块高度：table 100% 高 + 行高自动均分 → 行高撑满、无空白 */
.stock-tables .ppt-table-wrap {
  flex: 1 1 auto;
  min-height: 0;
  max-height: none;
  overflow: hidden;
  display: flex;
}

.stock-tables .stock-detail-table {
  flex: 1 1 auto;
  height: auto;
  max-height: 100%;
}

/* 成品&半成品：两表同列宽，合计行宽度一致 */
.fg-slide .fg-left {
  display: flex;
  flex-direction: column;
  min-height: 0;
}

/* 原材料/成品表：竖线 + 居左 + 固定列宽（左右两表列宽完全一致） */
.qr-slide.raw-slide .stock-detail-table,
.qr-slide.fg-slide .stock-detail-table {
  table-layout: fixed;
  height: 100%;
}

.qr-slide.raw-slide .stock-detail-table th,
.qr-slide.raw-slide .stock-detail-table td,
.qr-slide.fg-slide .stock-detail-table th,
.qr-slide.fg-slide .stock-detail-table td {
  text-align: center;
  border-right: 1px solid #DCE4EB;
}

.qr-slide.raw-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:nth-child(2),
.qr-slide.raw-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:last-child,
.qr-slide.fg-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:nth-child(2),
.qr-slide.fg-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:last-child,
.qr-slide .value-detail-table tbody tr:not(.total) td:nth-child(1) {
  text-align: left;
}

.qr-slide.raw-slide .stock-detail-table th:last-child,
.qr-slide.raw-slide .stock-detail-table td:last-child,
.qr-slide.fg-slide .stock-detail-table th:last-child,
.qr-slide.fg-slide .stock-detail-table td:last-child {
  border-right: none;
}

/* 金额列：PPT 为居中 + 橙色 + 加粗 */
.qr-slide.raw-slide .stock-detail-table .col-amt,
.qr-slide.fg-slide .stock-detail-table .col-amt {
  text-align: center;
  color: #C47A2C;
  font-weight: 700;
}

/* 合计行金额保持白字 */
.qr-slide.raw-slide .stock-detail-table tr.stock-sum-row .col-amt,
.qr-slide.fg-slide .stock-detail-table tr.stock-sum-row .col-amt {
  color: #fff;
}

.qr-slide.raw-slide .stock-detail-table th:first-child,
.qr-slide.raw-slide .stock-detail-table td:first-child,
.qr-slide.fg-slide .stock-detail-table th:first-child,
.qr-slide.fg-slide .stock-detail-table td:first-child {
  text-align: center;
}

/* 列宽按 PPT slide4/5 实测比例：两表列宽一致，金额列等宽 */
/* 原材料（slide4）：序号 6% / 项目 56% / 价值 12% / 原因 26%（原因可换行） */
.qr-slide.raw-slide .stock-detail-table th:nth-child(1) { width: 6%; }
.qr-slide.raw-slide .stock-detail-table th:nth-child(2) { width: 56%; }
.qr-slide.raw-slide .stock-detail-table th:nth-child(3) { width: 12%; }
.qr-slide.raw-slide .stock-detail-table th:nth-child(4) { width: 26%; }

/* 成品&半成品（slide5）：序号 5% / 项目 46% / 三个金额列各 9% / 原因 22% */
.qr-slide.fg-slide .stock-detail-table th:nth-child(1) { width: 5%; }
.qr-slide.fg-slide .stock-detail-table th:nth-child(2) { width: 34%; }
.qr-slide.fg-slide .stock-detail-table th:nth-child(3),
.qr-slide.fg-slide .stock-detail-table th:nth-child(4),
.qr-slide.fg-slide .stock-detail-table th:nth-child(5) { width: 9%; }
.qr-slide.fg-slide .stock-detail-table th:nth-child(6) { width: 34%; }

/* 项目列单行显示，不换行 */
.qr-slide.raw-slide .stock-detail-table th:nth-child(2),
.qr-slide.raw-slide .stock-detail-table td:nth-child(2),
.qr-slide.fg-slide .stock-detail-table th:nth-child(2),
.qr-slide.fg-slide .stock-detail-table td:nth-child(2) {
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

/* 每行行高一致：不加固定 px 高，tbody 撑满让行高自动均分（5 行的表也铺满整框） */
.qr-slide.raw-slide .stock-detail-table tbody tr,
.qr-slide.fg-slide .stock-detail-table tbody tr {
  height: auto;
}

/* 正文行高由 layoutStockRows() 按各自行数均分整框高度（5 行的表每行更高，铺满不留白） */
.qr-slide.raw-slide .stock-detail-table tbody tr,
.qr-slide.fg-slide .stock-detail-table tbody tr {
  height: auto;
}

.qr-slide.raw-slide .stock-detail-table tbody td,
.qr-slide.fg-slide .stock-detail-table tbody td {
  box-sizing: border-box;
  padding-top: 2px;
  padding-bottom: 2px;
}


/* 表头行（序号/项目…）与合计行占满整宽；正文数据行左右各让 8px（白底内阴影，压不到文字）→
   表头与合计同宽，且都比正文宽 */
.qr-slide.raw-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:first-child,
.qr-slide.fg-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:first-child {
  box-shadow: inset 8px 0 0 #fff;
}

.qr-slide.raw-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:last-child,
.qr-slide.fg-slide .stock-detail-table tbody tr:not(.stock-sum-row) td:last-child {
  box-shadow: inset -8px 0 0 #fff;
}

.wip-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 14px;
}

.wip-card {
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.wip-head strong {
  color: #216BA5;
  margin-left: 6px;
}

.qr-slide .chart-wip {
  flex: 1;
  min-height: 0;
  height: auto;
}

.qr-page.is-embed .qr-shell {
  padding-top: 8px;
}

/* 单列兜底只在真正窄屏（手机）生效；980px 是管理中心 iframe 的真实宽度，
   保持 PPT 双列版式，否则内容高度翻倍会被裁切 */
@media (max-width: 720px) {
  .fee-row-head,
  .fee-row-body,
  .value-top,
  .opo-slide .opo-upper,
  .opo-slide .opo-detail-row,
  .opo-grid,
  .stock-tables,
  .wip-grid,
  .opo-kpis,
  .stock-kpis {
    grid-template-columns: 1fr;
  }

  .fee-row-head {
    gap: 4px;
  }

  .fee-budget-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .fee-gauges {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .chart-gauge {
    height: 118px;
    max-width: none;
    margin-bottom: -12px;
  }

  .chart-fee-dist {
    min-height: 260px;
  }
}

@media (max-width: 640px) {
  .qr-shell {
    padding: 4px 1.2% 8px;
  }
  .qr-canvas {
    padding: 10px 8px 28px;
  }
  .ppt-top {
    padding-right: 19%;
    height: 12%;
    min-height: 48px;
  }
  .qr-subnav-row {
    flex-direction: column;
    align-items: flex-start;
  }
  .qr-head-actions {
    margin-left: 0;
  }
}

.ppt-table tbody tr:nth-child(even):not(.total) td {
  background: rgba(245, 249, 252, 0.9);
}

.ppt-table tr.total td {
  border-top: 2px solid #216BA5;
  color: #164A74;
  background: #F0F5FA;
}

</style>
