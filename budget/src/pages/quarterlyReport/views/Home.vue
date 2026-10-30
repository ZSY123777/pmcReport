<template>
  <div
    class="qr-page"
    :class="{ 'is-embed': embedMode }"
    :style="{ backgroundImage: pageBgStyle }"
  >
    <div class="qr-shell">
      <header class="qr-head">
        <div class="qr-head-left">
          <h1 class="qr-brand">季度报告：研发费用 / 价值分布 / OPO / 库存 / WIP</h1>
          <nav class="qr-tabs" role="tablist">
            <button
              v-for="tab in tabs"
              :key="tab.key"
              type="button"
              role="tab"
              class="qr-tab"
              :class="{ active: activeTab === tab.key }"
              @click="switchTab(tab.key)"
            >
              {{ tab.label }}
            </button>
          </nav>
        </div>
        <el-button type="primary" size="small" :loading="exporting" @click="exportPpt">导出 PPT</el-button>
      </header>

      <div class="qr-canvas">
        <!-- 1 研发费用-财务 -->
        <section v-show="activeTab === 'fee'" class="ppt-slide fee-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ fee.title }}</h2>
            <span class="ppt-unit">{{ fee.unit }}</span>
          </div>
          <div class="fee-row">
            <div class="fee-budget">
              <div class="fee-budget-year">{{ fee.yearLabel }}</div>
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
              <div class="fee-sec-title">产品组 {{ fee.monthRange }} 预算使用率</div>
              <div class="fee-gauges">
                <div v-for="g in fee.groups" :key="g.name" class="fee-gauge">
                  <div :ref="(el) => setChartRef('gauge_' + g.name, el)" class="chart-gauge" />
                  <div class="fee-gauge-name" :style="{ color: g.color }">{{ g.name }}</div>
                  <div class="fee-gauge-amt">{{ fmt(g.amount) }}</div>
                </div>
              </div>
            </div>
          </div>
          <div class="fee-dist">
            <div class="fee-sec-title">项目分布</div>
            <div class="fee-bars">
              <div
                v-for="block in fee.projectBars"
                :key="block.group"
                class="fee-bar-card"
                :style="{ borderTopColor: block.color }"
              >
                <div class="fee-bar-title">
                  <span class="fee-bar-dot" :style="{ background: block.color }" />
                  <span>{{ block.group }}</span>
                  <span v-if="block.top4" class="fee-bar-meta">TOP4 {{ block.top4 }}% · {{ fmt(block.total) }}</span>
                </div>
                <div :ref="(el) => setChartRef('feeBar_' + block.group, el)" class="chart-bar" />
              </div>
            </div>
          </div>
        </section>

        <!-- 2 研发价值分布 -->
        <section v-show="activeTab === 'value'" class="ppt-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ value.title }}</h2>
            <span class="ppt-unit">{{ value.unit }}</span>
          </div>
          <div class="value-body">
            <div class="value-main">
              <div ref="valueLine" class="chart-line" />
              <div class="ppt-table-wrap">
                <table class="ppt-table">
                  <thead>
                    <tr>
                      <th class="tl">项目</th>
                      <th>库存</th>
                      <th>OPO</th>
                      <th>WIP</th>
                      <th>Q1-Q3 DP</th>
                      <th>Q1-Q3 交付</th>
                      <th>Q4 DP</th>
                      <th class="tl">交付说明</th>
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
            <aside class="value-note">{{ value.note }}</aside>
          </div>
        </section>

        <!-- 3 OPO -->
        <section v-show="activeTab === 'opo'" class="ppt-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ opo.title }}</h2>
            <span class="ppt-unit">{{ opo.unit }}</span>
          </div>
          <div class="opo-kpis">
            <div class="opo-kpi">
              <b>{{ fmt(opo.total) }}</b>
              <em>环比 Q2 <span class="down">↓{{ Math.abs(opo.vsQ2) }}%</span></em>
            </div>
            <div class="opo-kpi">
              <b>{{ fmt(opo.strategy) }}</b>
              <em>策略金额</em>
            </div>
            <div class="opo-kpi">
              <b>{{ fmt(opo.nonStrategy) }}</b>
              <em>非策略金额</em>
            </div>
          </div>
          <div class="opo-grid">
            <div ref="opoPie" class="chart-pie" />
            <div class="opo-mid">
              <div class="fee-sec-title">主要分布：</div>
              <div class="ppt-table-wrap short">
                <table class="ppt-table">
                  <thead>
                    <tr>
                      <th class="tl">是否策略</th>
                      <th class="tl">品类</th>
                      <th>金额（万元）</th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="(row, idx) in opo.table" :key="idx">
                      <td class="tl">{{ row.strategy }}</td>
                      <td class="tl">{{ row.category }}</td>
                      <td>{{ fmt(row.amount) }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
              <p class="opo-note">{{ opo.note }}</p>
            </div>
            <div ref="opoBar" class="chart-hbar" />
          </div>
        </section>

        <!-- 4 原材料 -->
        <section v-show="activeTab === 'raw'" class="ppt-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ raw.title }}</h2>
            <span class="ppt-unit">{{ raw.unit }}</span>
          </div>
          <div class="stock-kpis">
            <div v-for="k in raw.kpis" :key="k.label" class="stock-kpi">
              <b>{{ k.value }}<small v-if="k.sub"> {{ k.sub }}</small></b>
              <em>{{ k.label }}</em>
            </div>
          </div>
          <div class="stock-tables">
            <div>
              <h3 class="stock-h">无法消耗明细（合计：5,755 万元）</h3>
              <div class="ppt-table-wrap">
                <table class="ppt-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>价值(万元)</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in raw.cannot" :key="'rc' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td>{{ fmt(r.value) }}</td>
                      <td class="tl">{{ r.reason }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
            <div>
              <h3 class="stock-h">缓慢消耗明细（合计：8,591 万元）</h3>
              <div class="ppt-table-wrap">
                <table class="ppt-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>价值(万元)</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in raw.slow" :key="'rs' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td>{{ fmt(r.value) }}</td>
                      <td class="tl">{{ r.reason }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </section>

        <!-- 5 成品&半成品 -->
        <section v-show="activeTab === 'fg'" class="ppt-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ fg.title }}</h2>
            <span class="ppt-unit">{{ fg.unit }}</span>
          </div>
          <div class="stock-kpis">
            <div v-for="k in fg.kpis" :key="k.label" class="stock-kpi">
              <b>{{ k.value }}<small v-if="k.sub"> {{ k.sub }}</small></b>
              <em>{{ k.label }}</em>
            </div>
          </div>
          <div class="stock-tables">
            <div>
              <h3 class="stock-h">{{ fg.cannotTitle }}</h3>
              <div class="ppt-table-wrap">
                <table class="ppt-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>半成品</th><th>成品</th><th>总金额</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in fg.cannot" :key="'fc' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td>{{ fmt(r.semi) }}</td>
                      <td>{{ fmt(r.fin) }}</td>
                      <td>{{ fmt(r.total) }}</td>
                      <td class="tl">{{ r.reason }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
            <div>
              <h3 class="stock-h">{{ fg.slowTitle }}</h3>
              <div class="ppt-table-wrap">
                <table class="ppt-table">
                  <thead>
                    <tr><th>序号</th><th class="tl">项目</th><th>半成品</th><th>成品</th><th>总金额</th><th class="tl">原因</th></tr>
                  </thead>
                  <tbody>
                    <tr v-for="r in fg.slow" :key="'fs' + r.no">
                      <td>{{ r.no }}</td>
                      <td class="tl">{{ r.project }}</td>
                      <td>{{ fmt(r.semi) }}</td>
                      <td>{{ fmt(r.fin) }}</td>
                      <td>{{ fmt(r.total) }}</td>
                      <td class="tl">{{ r.reason }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>
            </div>
          </div>
        </section>

        <!-- 6 WIP -->
        <section v-show="activeTab === 'wip'" class="ppt-slide">
          <div class="ppt-top">
            <h2 class="ppt-title">{{ wip.title }}</h2>
            <span class="ppt-unit">{{ wip.unit }}</span>
          </div>
          <div class="wip-grid">
            <div class="wip-card">
              <div class="wip-head">iCord WIP 总金额 <strong>{{ wip.icordTotal }}</strong></div>
              <div ref="icordBar" class="chart-wip" />
            </div>
            <div class="wip-card">
              <div class="wip-head">DO WIP 总金额 <strong>{{ wip.doTotal }}</strong></div>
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
  TABS,
  feeSlide,
  valueSlide,
  opoSlide,
  rawSlide,
  fgSlide,
  wipSlide
} from '../mockData'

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
      activeTab: 'fee',
      tabs: TABS,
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
    pageBgStyle() {
      const b = process.env.BASE_URL || '/'
      const normalized = b.endsWith('/') ? b : `${b}/`
      return `url("${normalized}quarterlyReport/innolight-page-bg.png")`
    }
  },
  mounted() {
    const q = new URLSearchParams(window.location.search)
    this.embedMode = q.get('embed') === '1'
    if (this.embedMode) document.documentElement.classList.add('ops-embed-root')
    const tab = q.get('tab')
    if (tab && this.tabs.some((x) => x.key === tab)) {
      this.activeTab = tab
    }
    this.$nextTick(() => {
      this.renderActiveCharts()
      window.addEventListener('resize', this.onResize)
    })
  },
  beforeUnmount() {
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
    setChartRef(key, el) {
      if (el) this.chartEls[key] = el
    },
    switchTab(key) {
      this.activeTab = key
      this.$nextTick(() => this.renderActiveCharts())
    },
    onResize() {
      Object.values(this.charts).forEach((c) => c.resize())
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
    },
    renderFee() {
      this.fee.groups.forEach((g) => {
        const chart = this.ensureChart('gauge_' + g.name, this.chartEls['gauge_' + g.name])
        if (!chart) return
        chart.setOption({
          series: [{
            type: 'gauge',
            startAngle: 210,
            endAngle: -30,
            min: 0,
            max: 200,
            radius: '95%',
            center: ['50%', '60%'],
            axisLine: {
              lineStyle: {
                width: 11,
                color: [[0.5, '#D9E6F0'], [1, g.color]]
              }
            },
            pointer: { show: false },
            axisTick: { show: false },
            splitLine: { show: false },
            axisLabel: { show: false },
            detail: {
              formatter: '{value}%',
              color: g.color,
              fontSize: 18,
              fontWeight: 700,
              offsetCenter: [0, '6%']
            },
            data: [{ value: Math.min(g.rate, 200) }]
          }]
        })
      })
      this.fee.projectBars.forEach((block) => {
        const chart = this.ensureChart('feeBar_' + block.group, this.chartEls['feeBar_' + block.group])
        if (!chart) return
        chart.setOption({
          grid: { left: 6, right: 6, top: 24, bottom: 36 },
          xAxis: {
            type: 'category',
            data: block.items.map((i) => i.name),
            axisLabel: { rotate: 30, fontSize: 10, color: C.muted },
            axisTick: { show: false },
            axisLine: { lineStyle: { color: C.line } }
          },
          yAxis: {
            type: 'value',
            splitLine: { lineStyle: { color: '#EEF2F5' } },
            axisLabel: { fontSize: 10, color: C.muted }
          },
          series: [{
            type: 'bar',
            data: block.items.map((i) => i.value),
            barWidth: 16,
            itemStyle: {
              color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
                { offset: 0, color: block.color || C.orange },
                { offset: 1, color: block.color || C.accent }
              ]),
              borderRadius: [2, 2, 0, 0]
            },
            label: { show: true, position: 'top', fontSize: 10, color: C.text }
          }]
        })
      })
    },
    renderValue() {
      const chart = this.ensureChart('valueLine', this.$refs.valueLine)
      if (!chart) return
      chart.setOption({
        color: this.value.line.series.map((s) => s.color),
        legend: { top: 0, textStyle: { color: C.text, fontSize: 12 } },
        grid: { left: 56, right: 16, top: 34, bottom: 28 },
        tooltip: { trigger: 'axis' },
        xAxis: {
          type: 'category',
          data: this.value.line.cats,
          axisLabel: { color: C.muted },
          axisLine: { lineStyle: { color: C.line } }
        },
        yAxis: {
          type: 'value',
          splitLine: { lineStyle: { color: '#EEF2F5' } },
          axisLabel: { color: C.muted }
        },
        series: this.value.line.series.map((s) => ({
          name: s.name,
          type: 'line',
          smooth: true,
          symbolSize: 7,
          data: s.data,
          lineStyle: { width: 2.5 }
        }))
      })
    },
    renderOpo() {
      const pie = this.ensureChart('opoPie', this.$refs.opoPie)
      if (pie) {
        pie.setOption({
          color: [C.accent, C.cyan, C.green, C.orange, '#8FB2D1'],
          tooltip: { trigger: 'item', formatter: '{b}<br/>{c} ({d}%)' },
          series: [{
            type: 'pie',
            radius: ['40%', '66%'],
            center: ['50%', '52%'],
            label: { formatter: '{b}\n{d}%', fontSize: 11, color: C.text },
            data: this.opo.pie
          }]
        })
      }
      const bar = this.ensureChart('opoBar', this.$refs.opoBar)
      if (bar) {
        bar.setOption({
          title: { text: 'OPO TOP 10', left: 0, top: 4, textStyle: { fontSize: 13, color: C.title, fontWeight: 600 } },
          grid: { left: 120, right: 48, top: 36, bottom: 16 },
          xAxis: {
            type: 'value',
            splitLine: { lineStyle: { color: '#EEF2F5' } },
            axisLabel: { color: C.muted, fontSize: 10 }
          },
          yAxis: {
            type: 'category',
            data: this.opo.topBar.cats.slice().reverse(),
            axisLabel: { fontSize: 10, color: C.text, width: 108, overflow: 'truncate' }
          },
          series: [{
            type: 'bar',
            data: this.opo.topBar.vals.slice().reverse(),
            barWidth: 11,
            itemStyle: {
              color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
                { offset: 0, color: '#8FD4F0' },
                { offset: 1, color: C.accent }
              ]),
              borderRadius: [0, 2, 2, 0]
            },
            label: { show: true, position: 'right', fontSize: 10, color: C.muted }
          }]
        })
      }
    },
    renderWip() {
      const mk = (key, ref, cats, vals, from, to) => {
        const chart = this.ensureChart(key, ref)
        if (!chart) return
        chart.setOption({
          grid: { left: 128, right: 48, top: 12, bottom: 20 },
          xAxis: {
            type: 'value',
            splitLine: { lineStyle: { color: '#EEF2F5' } },
            axisLabel: { color: C.muted, fontSize: 10 }
          },
          yAxis: {
            type: 'category',
            data: cats.slice().reverse(),
            axisLabel: { fontSize: 11, color: C.text, width: 116, overflow: 'truncate' }
          },
          series: [{
            type: 'bar',
            data: vals.slice().reverse(),
            barWidth: 13,
            itemStyle: {
              color: new echarts.graphic.LinearGradient(0, 0, 1, 0, [
                { offset: 0, color: from },
                { offset: 1, color: to }
              ]),
              borderRadius: [0, 2, 2, 0]
            },
            label: { show: true, position: 'right', fontSize: 10, color: C.muted }
          }]
        })
      }
      mk('icordBar', this.$refs.icordBar, this.wip.icord.cats, this.wip.icord.vals, '#9FD8EF', C.accent)
      mk('doBar', this.$refs.doBar, this.wip.dowip.cats, this.wip.dowip.vals, '#F0C878', C.orange)
    },
    async exportPpt() {
      if (this.exporting) return
      this.exporting = true
      try {
        const base = (process.env.BASE_URL || '/').replace(/([^:]\/)\/+/g, '$1')
        const url = `${base}quarterlyReport/quarterly-report.pptx`
        const res = await fetch(url)
        if (!res.ok) throw new Error('PPT 文件不存在')
        const blob = await res.blob()
        const stamp = new Date()
        const pad = (n) => String(n).padStart(2, '0')
        const name = `季度报告_${stamp.getFullYear()}${pad(stamp.getMonth() + 1)}${pad(stamp.getDate())}.pptx`
        const a = document.createElement('a')
        const obj = URL.createObjectURL(blob)
        a.href = obj
        a.download = name
        document.body.appendChild(a)
        a.click()
        a.remove()
        URL.revokeObjectURL(obj)
        ElMessage.success('PPT 已导出')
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
  background-color: #FFFFFF;
  background-repeat: no-repeat;
  background-position: center center;
  /* Stretch so % paddings map 1:1 to logo zone (~30% from right) */
  background-size: 100% 100%;
}

.qr-shell {
  height: 100%;
  min-height: 100%;
  padding: 8px 12px 12px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  position: relative;
  z-index: 1;
}

.qr-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin: 0 0 10px;
  /* Logo occupies ~30% of bg width from the right */
  padding: 8px 30% 8px 10px;
  box-sizing: border-box;
  position: relative;
  z-index: 2;
  background: rgba(255, 255, 255, 0.78);
  backdrop-filter: blur(6px);
  border: 1px solid rgba(215, 223, 231, 0.65);
  border-radius: 6px;
}

.qr-head-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
  flex: 1;
}

.qr-brand {
  margin: 0;
  font-size: 15px;
  font-weight: 700;
  color: #2D4F6E;
  white-space: nowrap;
  max-width: 42%;
  overflow: hidden;
  text-overflow: ellipsis;
}

.qr-tabs {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  min-width: 0;
}

.qr-tab {
  border: 1px solid #C8D5E0;
  background: #fff;
  color: #646464;
  font-size: 12px;
  padding: 6px 12px;
  border-radius: 4px;
  cursor: pointer;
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
  /* Innolight bg on .qr-page; keep canvas clear of logo / watermark */
  background-color: transparent;
  border: 1px solid rgba(215, 223, 231, 0.45);
  border-radius: 6px;
  /*
   * Safe zones measured from innolight-page-bg.png (1413x801):
   * - logo top-right ~30% width x ~17% height
   * - watermark bottom ~4% height
   * % padding is relative to canvas width (CSS), which matches bg when size is 100% 100%.
   */
  padding: 18px 30% 48px 20px;
  box-shadow: none;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  position: relative;
  z-index: 1;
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
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: 12px;
}

.ppt-title {
  margin: 0;
  display: inline-block;
  font-size: 18px;
  font-weight: 700;
  letter-spacing: 0.04em;
  color: #fff;
  background: linear-gradient(180deg, #1E5A8C 0%, #164A74 100%);
  padding: 8px 18px 8px 14px;
  border-radius: 2px;
  box-shadow: 0 1px 3px rgba(22, 74, 116, 0.35);
}

.ppt-unit {
  font-size: 12px;
  color: #646464;
  align-self: flex-end;
  padding-bottom: 4px;
}

.fee-sec-title,
.fee-bar-title,
.stock-h,
.wip-head {
  margin: 0 0 8px;
  font-size: 13px;
  font-weight: 600;
  color: #2D4F6E;
}

.fee-row {
  display: grid;
  grid-template-columns: minmax(220px, 0.9fr) minmax(0, 1.6fr);
  gap: 12px;
  margin-bottom: 10px;
  flex: 0 0 auto;
  min-width: 0;
}

.fee-usage,
.fee-budget,
.fee-bar-card,
.wip-card,
.value-note {
  background: rgba(255, 255, 255, 0.94);
  border: 1px solid #D7DFE7;
  border-radius: 6px;
  padding: 12px 14px;
  box-shadow: 0 1px 4px rgba(45, 79, 110, 0.04);
}

.fee-gauges {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
  min-width: 0;
}

.chart-gauge {
  height: 108px;
}

.fee-gauge-name,
.fee-gauge-amt {
  text-align: center;
  font-size: 12px;
}

.fee-gauge-name {
  font-weight: 600;
  color: #2D4F6E;
}

.fee-gauge-amt {
  color: #646464;
}

.fee-budget-year {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 10px;
  color: #2D4F6E;
}

.fee-budget-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px;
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
  font-size: 22px;
  line-height: 1.15;
  color: #216BA5;
}

.fee-metric.std b {
  color: #77A241;
}

.opo-kpi b {
  color: #C47A2C;
  font-size: 26px;
}

.fee-dist {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.fee-bars {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 10px;
}

.fee-bar-card {
  display: flex;
  flex-direction: column;
  min-height: 0;
  border-top: 3px solid #216BA5;
}

.fee-bar-title {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.fee-bar-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  flex: 0 0 auto;
}

.fee-bar-meta {
  margin-left: auto;
  font-size: 11px;
  font-weight: 600;
  color: #216BA5;
}

.chart-bar {
  flex: 1;
  min-height: 220px;
  height: auto;
}

.value-body {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(180px, 220px);
  gap: 12px;
}

.value-main {
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.chart-line {
  flex: 0 0 38%;
  min-height: 180px;
  border: 1px solid #E2E8EE;
  border-radius: 4px;
  margin-bottom: 8px;
  background: rgba(255,255,255,0.72);
}

.value-main .ppt-table-wrap {
  flex: 1;
  max-height: none;
}

.value-note {
  font-size: 13px;
  line-height: 1.55;
  white-space: pre-wrap;
  background: #F7FBFE;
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
  background: linear-gradient(180deg, #216BA5 0%, #1A5A8C 100%);
  color: #fff;
  font-weight: 600;
  z-index: 1;
  border-bottom: 1px solid #C8D5E0;
}

.ppt-table .tl {
  text-align: left;
}

.ppt-table tr.total td {
  font-weight: 700;
  background: #F3F7FA;
}

.opo-kpis,
.stock-kpis {
  display: grid;
  gap: 10px;
  margin-bottom: 12px;
}

.opo-kpis {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}

.stock-kpis {
  grid-template-columns: repeat(5, minmax(0, 1fr));
}

.opo-kpi,
.stock-kpi {
  border: 1px solid #D7DFE7;
  border-radius: 6px;
  padding: 12px 14px;
  background: rgba(255, 255, 255, 0.92);
  box-shadow: 0 1px 4px rgba(45, 79, 110, 0.04);
}

.opo-kpi .down {
  color: #C0392B;
}

.opo-grid {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 0.9fr) minmax(0, 1.1fr) minmax(0, 1.1fr);
  gap: 12px;
}

.chart-pie,
.chart-hbar {
  min-height: 0;
  height: 100%;
  border: 1px solid #E2E8EE;
  border-radius: 4px;
  background: rgba(255,255,255,0.75);
}

.opo-note {
  margin: 10px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #646464;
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

.stock-tables .ppt-table-wrap {
  flex: 1;
  max-height: none;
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

.chart-wip {
  flex: 1;
  min-height: 280px;
  height: auto;
}

.qr-page.is-embed .qr-shell {
  padding-top: 8px;
}

/* Keep proportional logo safe-zone at all widths; never collapse right pad to px that undershoot the logo */
@media (max-width: 1200px) {
  .qr-canvas {
    padding: 14px 28% 40px 14px;
  }
  .qr-head {
    padding-right: 28%;
  }
  .fee-row,
  .value-body,
  .opo-grid,
  .stock-tables,
  .wip-grid,
  .opo-kpis,
  .stock-kpis {
    grid-template-columns: 1fr;
  }

  .fee-gauges,
  .fee-bars {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 900px) {
  .qr-canvas {
    padding: 12px 26% 36px 12px;
  }
  .qr-head {
    padding-right: 26%;
    flex-wrap: wrap;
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

.opo-kpis,
.stock-kpis {
  background: rgba(255, 255, 255, 0.9);
  border: 1px solid #D7DFE7;
  border-radius: 6px;
  padding: 10px 14px;
  box-shadow: 0 1px 4px rgba(45, 79, 110, 0.05);
}

.fee-budget,
.fee-usage,
.fee-bar-card {
  backdrop-filter: blur(2px);
}
</style>
