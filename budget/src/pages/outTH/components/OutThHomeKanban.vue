<template>
  <section
    class="out-board"
    :class="{ 'is-panel': panel }"
    role="button"
    tabindex="0"
    @click="onCardClick"
    @keydown.enter.prevent="onCardClick"
  >
    <header class="out-board-head">
      <div class="out-board-title-row">
        <h3 class="out-board-title">外发泰国</h3>
        <span class="out-board-scope">{{ scopeLabel }}</span>
      </div>
      <button
        v-if="actionKind"
        type="button"
        class="out-board-cta"
        @click.stop="onPrimaryAction"
      >
        {{ actionLabel }}
      </button>
    </header>

    <div class="out-board-chart-wrap" @click.stop>
      <div ref="chartEl" class="out-board-chart" />
      <div class="out-board-avg" :title="avgTitle">
        <span class="out-board-avg-label">均延</span>
        <strong v-if="averageDays == null">—</strong>
        <strong v-else>{{ averageDays }}<small>天</small></strong>
        <em v-if="ongoingCount > 0">延期中 {{ ongoingCount }}</em>
      </div>
    </div>

    <div v-if="!panel" class="out-board-kpis" v-loading="loading" @click.stop>
      <button
        v-for="card in statusCards"
        :key="card.key"
        type="button"
        class="out-board-kpi"
        :class="card.tone"
        :title="`筛选「${card.label}」`"
        @click.stop="$emit('filter-status', card.key)"
      >
        <span class="out-board-kpi-label">{{ card.label }}</span>
        <span class="out-board-kpi-value">{{ card.count }}</span>
      </button>
    </div>
  </section>
</template>

<script>
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'
import { buildStatusBoardCards, emptyStatusBoardCounts } from '../constants/statusBoard.js'

echarts.use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])

const ACCENT = '#2db8a8'

export default {
  name: 'OutThHomeKanban',
  props: {
    loading: { type: Boolean, default: false },
    scope: { type: String, default: 'mine' },
    /** '' | 'addMaterial' | 'extendedEntry' */
    actionKind: { type: String, default: '' },
    formCounts: { type: Object, default: () => emptyStatusBoardCounts() },
    /** 放进工作台图表格时隐藏底部数字，改由顶栏指标卡展示 */
    panel: { type: Boolean, default: false },
    delay: {
      type: Object,
      default: () => ({ buckets: [], sampleCount: 0, averageDays: null })
    }
  },
  emits: ['open-module', 'add-material', 'extended-entry', 'filter-status'],
  data() {
    return { chart: null }
  },
  computed: {
    scopeLabel() {
      return this.scope === 'all' ? '全部单据' : '本人创建'
    },
    actionLabel() {
      if (this.actionKind === 'extendedEntry') return '录入'
      if (this.actionKind === 'addMaterial') return '新增物料'
      return ''
    },
    statusCards() {
      return buildStatusBoardCards(this.formCounts || {})
    },
    averageDays() {
      const v = this.delay?.averageDays
      return v == null || v === '' ? null : Number(v)
    },
    sampleCount() {
      return Number(this.delay?.sampleCount) || 0
    },
    ongoingCount() {
      return Number(this.delay?.ongoingCount) || 0
    },
    avgTitle() {
      const parts = [
        this.scope === 'all' ? '统计范围：全部单据' : '统计范围：本人创建',
        '出苏州→已外发；仍待办未外发/结案的按今天计为延期中'
      ]
      if (this.sampleCount) parts.push(`样本 ${this.sampleCount} 单`)
      if (this.ongoingCount) parts.push(`延期中 ${this.ongoingCount}`)
      return parts.join('；')
    },
    buckets() {
      const list = Array.isArray(this.delay?.buckets) ? this.delay.buckets : []
      if (list.length) return list
      return [
        { label: '0–5', count: 0 },
        { label: '6–10', count: 0 },
        { label: '11–15', count: 0 },
        { label: '15+', count: 0 }
      ]
    }
  },
  watch: {
    buckets: {
      deep: true,
      handler() {
        this.$nextTick(() => this.renderChart())
      }
    },
    loading(v) {
      if (!v) this.$nextTick(() => this.renderChart())
    }
  },
  mounted() {
    this.renderChart()
    window.addEventListener('resize', this.onResize)
  },
  beforeUnmount() {
    window.removeEventListener('resize', this.onResize)
    this.chart?.dispose()
    this.chart = null
  },
  methods: {
    onCardClick() {
      this.$emit('open-module')
    },
    onPrimaryAction() {
      if (this.actionKind === 'extendedEntry') this.$emit('extended-entry')
      else if (this.actionKind === 'addMaterial') this.$emit('add-material')
    },
    onResize() {
      this.chart?.resize()
    },
    renderChart() {
      const el = this.$refs.chartEl
      if (!el) return
      if (!this.chart) this.chart = echarts.init(el)
      const labels = this.buckets.map((b) => String(b.label || '').replace('天', '').replace('以上', '+'))
      const values = this.buckets.map((b) => Number(b.count) || 0)
      this.chart.setOption({
        grid: { left: 36, right: 16, top: 16, bottom: 28 },
        tooltip: {
          trigger: 'axis',
          backgroundColor: '#fff',
          borderColor: '#e8eef8',
          borderWidth: 1,
          extraCssText: 'box-shadow:0 8px 20px rgba(47,111,237,0.12);border-radius:10px;',
          textStyle: { color: '#334155', fontSize: 11 },
          axisPointer: {
            type: 'line',
            lineStyle: { color: 'rgba(47, 111, 237, 0.28)', width: 1 }
          },
          formatter: (params) => {
            const p = Array.isArray(params) ? params[0] : params
            return `${p?.name || ''}天：${p?.value ?? 0}`
          }
        },
        xAxis: {
          type: 'category',
          boundaryGap: false,
          data: labels,
          axisTick: { show: false },
          axisLine: { show: false },
          axisLabel: { color: '#94a3b8', fontSize: 10, fontWeight: 600, interval: 0 }
        },
        yAxis: {
          type: 'value',
          minInterval: 1,
          splitNumber: 3,
          splitLine: { lineStyle: { color: '#eef2f7', type: 'dashed' } },
          axisLabel: { color: '#b0bac8', fontSize: 9 }
        },
        series: [
          {
            type: 'line',
            data: values,
            smooth: 0.45,
            symbol: 'circle',
            symbolSize: 7,
            showSymbol: true,
            lineStyle: { width: 2.6, color: ACCENT },
            itemStyle: {
              color: '#fff',
              borderColor: ACCENT,
              borderWidth: 2
            },
            areaStyle: {
              color: {
                type: 'linear',
                x: 0,
                y: 0,
                x2: 0,
                y2: 1,
                colorStops: [
                  { offset: 0, color: 'rgba(45, 184, 168, 0.28)' },
                  { offset: 1, color: 'rgba(45, 184, 168, 0.02)' }
                ]
              }
            }
          }
        ]
      }, true)
      this.$nextTick(() => this.chart?.resize())
    }
  }
}
</script>

<style scoped>
.out-board {
  --ob-blue: #2db8a8;
  --ob-ink: #1e293b;
  --ob-muted: #94a3b8;

  height: auto;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  gap: 10px;
  min-width: 0;
  overflow: hidden;
  padding: 12px;
  border-radius: 18px;
  border: 0;
  background: #fff;
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.06);
  cursor: pointer;
  outline: none;
  transition: transform 0.15s ease, box-shadow 0.15s ease;
}

.out-board:hover {
  transform: translateY(-1px);
  box-shadow: 0 8px 24px rgba(45, 184, 168, 0.14);
}

.out-board:focus-visible {
  box-shadow: 0 0 0 3px rgba(47, 111, 237, 0.25);
}

.out-board-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  flex-shrink: 0;
}

.out-board-title-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  min-width: 0;
}

.out-board-title {
  margin: 0;
  font-size: 14px;
  font-weight: 750;
  color: var(--ob-ink);
}

.out-board-scope {
  display: inline-flex;
  align-items: center;
  height: 18px;
  padding: 0 8px;
  border-radius: 999px;
  font-size: 10px;
  font-weight: 700;
  color: var(--ob-blue);
  background: rgba(47, 111, 237, 0.1);
}

.out-board-cta {
  height: 28px;
  padding: 0 14px;
  border: 0;
  border-radius: 999px;
  cursor: pointer;
  font-family: inherit;
  font-size: 12px;
  font-weight: 720;
  color: #fff;
  background: var(--ob-blue);
  box-shadow: 0 6px 14px rgba(47, 111, 237, 0.28);
  flex-shrink: 0;
  transition: filter 0.15s ease, transform 0.15s ease;
}

.out-board-cta:hover {
  filter: brightness(1.05);
  transform: translateY(-1px);
}

.out-board-chart-wrap {
  position: relative;
  flex: 0 0 auto;
  height: 168px;
  border-radius: 14px;
  background: #f7f9fd;
  padding: 8px 8px 36px;
  display: flex;
  flex-direction: column;
}

.out-board-chart {
  width: 100%;
  height: 124px;
}

.out-board-avg {
  position: absolute;
  right: 10px;
  bottom: 8px;
  z-index: 2;
  display: flex;
  flex-direction: row;
  align-items: baseline;
  gap: 8px;
  padding: 4px 10px;
  border-radius: 999px;
  background: #fff;
  box-shadow: 0 4px 12px rgba(47, 111, 237, 0.08);
  line-height: 1.1;
  white-space: nowrap;
}

.out-board-avg-label {
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--ob-muted);
}

.out-board-avg strong {
  font-size: 14px;
  font-weight: 780;
  font-variant-numeric: tabular-nums;
  color: var(--ob-blue);
}

.out-board-avg strong small {
  margin-left: 1px;
  font-size: 10px;
  font-weight: 700;
}

.out-board-avg em {
  font-style: normal;
  font-size: 10px;
  font-weight: 700;
  color: #ef5b6a;
}

.out-board-kpis {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px;
  flex-shrink: 0;
}

.out-board-kpi {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  min-width: 0;
  padding: 8px 8px;
  border-radius: 12px;
  border: 0;
  background: #f5f8fd;
  color: inherit;
  cursor: pointer;
  text-align: left;
  font-family: inherit;
  transition: background 0.15s ease, transform 0.15s ease;
}

.out-board-kpi:hover {
  transform: translateY(-1px);
  background: #ebf2ff;
}

.out-board-kpi-label {
  font-size: 9px;
  font-weight: 700;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: var(--ob-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  max-width: 100%;
}

.out-board-kpi-value {
  font-size: 18px;
  font-weight: 780;
  font-variant-numeric: tabular-nums;
  color: var(--ob-ink);
  line-height: 1;
}

.out-board-kpi.tone-pending .out-board-kpi-value {
  color: #ef5b6a;
}
.out-board-kpi.tone-processing .out-board-kpi-value {
  color: var(--ob-blue);
}
.out-board-kpi.tone-done .out-board-kpi-value {
  color: #22a06b;
}

.out-board.is-panel {
  height: 100%;
  min-height: 300px;
}

.out-board.is-panel .out-board-chart-wrap {
  flex: 1 1 auto;
  height: auto;
  min-height: 0;
  background: transparent;
  border-radius: 0;
  padding: 0 0 28px;
}

.out-board.is-panel .out-board-chart {
  height: 100%;
  min-height: 0;
}

@media (max-width: 1100px) {
  .out-board-kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

:deep(.el-loading-mask) {
  border-radius: 12px;
  background: rgba(255, 255, 255, 0.7);
}
</style>
