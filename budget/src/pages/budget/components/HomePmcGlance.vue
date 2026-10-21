<template>
  <div class="pmc-stack" v-loading="loading">
    <section class="pmc-card">
      <header class="pmc-glance-head">
        <h3>库存与消耗</h3>
        <span>{{ scopeLabel }}<template v-if="versionNo"> · {{ versionNo }}</template></span>
      </header>
      <div class="mix-list">
        <div v-for="item in stockForms" :key="item.name" class="mix-row">
          <span>{{ item.name }}</span>
          <span class="pmc-glance-bar"><i :style="{ width: item.width, background: item.color }" /></span>
          <strong>{{ item.text }}<small>亿</small></strong>
        </div>
      </div>
      <div class="consume-row">
        <div v-for="item in consumes" :key="item.name" class="consume-cell">
          <em>{{ item.name }}</em>
          <b>{{ item.text }}</b>
        </div>
      </div>
    </section>

    <section v-if="showTop" class="pmc-card pmc-top">
      <header class="pmc-glance-head">
        <h3>关联项目 TOP10</h3>
        <span>{{ scopeLabel }}</span>
      </header>
      <p v-if="error" class="pmc-glance-error">{{ error }}</p>
      <ol v-else class="pmc-glance-rank">
        <li v-for="(row, index) in top" :key="row.name">
          <div class="pmc-glance-row">
            <span class="pmc-glance-no">{{ index + 1 }}</span>
            <span class="pmc-glance-name" :title="row.name">{{ row.name }}</span>
            <strong>{{ formatYi(row.total) }}<small>亿</small></strong>
          </div>
          <span class="pmc-glance-bar"><i :style="{ width: barWidth(row.total) }" /></span>
        </li>
        <li v-if="!top.length" class="pmc-glance-empty">最新版本暂无项目价值</li>
      </ol>
    </section>
  </div>
</template>

<script>
import { getPvaStats, getReport } from '../../pvaDashboard/api/pva'
import { collectVersionOptions, isLeafProject } from '../../pvaShared/versions'
import { loadMcScope } from '../../pvaShared/mc'
import {
  COL_FIN, COL_NONE, COL_NORMAL, COL_OPO, COL_RAW, COL_SEMI, COL_SLOW, COL_STOCK, COL_TOTAL, COL_WIP
} from '../../pvaShared/analysisFields'

const YI = 100000000

function num(v) {
  const n = Number(v)
  return Number.isFinite(n) ? n : 0
}

export default {
  name: 'HomePmcGlance',
  props: {
    showTop: { type: Boolean, default: true },
    showStock: { type: Boolean, default: true },
    showOpo: { type: Boolean, default: true },
    showMetrics: { type: Boolean, default: true }
  },
  emits: ['open-inventory', 'open-opo', 'summary'],
  data() {
    return {
      loading: false,
      error: '',
      versionNo: '',
      viewAll: false,
      top: [],
      stock: 0,
      wip: 0,
      opo: 0,
      total: 0,
      raw: 0,
      semi: 0,
      fin: 0,
      none: 0,
      slow: 0,
      normal: 0,
      maxTotal: 0
    }
  },
  computed: {
    scopeLabel() {
      return this.viewAll ? '全部项目' : '本人范围'
    },
    stockForms() {
      const max = Math.max(this.raw, this.semi, this.fin, 1)
      return [
        { name: '原材料', value: this.raw, color: '#1aa3d8' },
        { name: '半成品', value: this.semi, color: '#2db8a8' },
        { name: '成品', value: this.fin, color: '#7c6cf0' }
      ].map((item) => ({
        ...item,
        text: this.formatYi(item.value),
        width: `${Math.max(4, (item.value / max) * 100)}%`
      }))
    },
    consumes() {
      return [
        { name: '无法消耗', value: this.none },
        { name: '缓慢消耗', value: this.slow },
        { name: '正常消耗', value: this.normal }
      ].map((item) => ({ ...item, text: this.formatYi(item.value) }))
    }
  },
  mounted() {
    this.load()
  },
  methods: {
    formatYi(v) {
      const y = num(v) / YI
      if (!Number.isFinite(y)) return '0.00'
      return y.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
    },
    emitSummary() {
      this.$emit('summary', {
        versionNo: this.versionNo,
        viewAll: this.viewAll,
        stockText: this.formatYi(this.stock),
        wipText: this.formatYi(this.wip),
        opoText: this.formatYi(this.opo),
        totalText: this.formatYi(this.total)
      })
    },
    barWidth(total) {
      if (!this.maxTotal) return '0%'
      return `${Math.max(4, (num(total) / this.maxTotal) * 100)}%`
    },
    async load() {
      this.loading = true
      this.error = ''
      try {
        const [stats, scope] = await Promise.all([getPvaStats(), loadMcScope()])
        this.viewAll = !!(scope && scope.viewAll)
        const { preferred } = collectVersionOptions(stats.data?.data || [])
        this.versionNo = preferred || ''
        if (!this.versionNo) {
          this.top = []
          this.emitSummary()
          return
        }
        const res = await getReport('analysisSummary', this.versionNo, 20000)
        const rows = (res.data?.data?.rows || []).filter(isLeafProject)
        const sum = { stock: 0, wip: 0, opo: 0, total: 0, raw: 0, semi: 0, fin: 0, none: 0, slow: 0, normal: 0 }
        const ranked = []
        rows.forEach((row) => {
          const name = String(row['项目清单'] || row['项目2-合并'] || '').trim()
          const total = num(row[COL_TOTAL])
          sum.stock += num(row[COL_STOCK])
          sum.wip += num(row[COL_WIP])
          sum.opo += num(row[COL_OPO])
          sum.total += total
          sum.raw += num(row[COL_RAW])
          sum.semi += num(row[COL_SEMI])
          sum.fin += num(row[COL_FIN])
          sum.none += num(row[COL_NONE])
          sum.slow += num(row[COL_SLOW])
          sum.normal += num(row[COL_NORMAL])
          if (name && total > 0) ranked.push({ name, total })
        })
        ranked.sort((a, b) => b.total - a.total)
        this.top = ranked.slice(0, 10)
        this.maxTotal = this.top[0]?.total || 0
        Object.assign(this, sum)
        this.emitSummary()
      } catch (e) {
        this.error = e.response?.data?.message || e.message || '读取最新版本失败'
      } finally {
        this.loading = false
      }
    }
  }
}
</script>

<style scoped>
.pmc-stack {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.pmc-card {
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px 16px 16px;
  border-radius: 18px;
  background: #fff;
  box-shadow: 0 4px 14px rgba(15, 23, 42, 0.06);
}

.pmc-top {
  flex: 1;
  min-height: 220px;
}

.pmc-glance-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.pmc-glance-head h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 750;
  color: #1e293b;
}

.pmc-glance-head span {
  font-size: 12px;
  font-weight: 650;
  color: #64748b;
}

.pmc-glance-error,
.pmc-glance-empty {
  margin: 0;
  font-size: 13px;
  color: #94a3b8;
}

.pmc-glance-rank {
  list-style: none;
  margin: 0;
  padding: 0;
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.pmc-glance-rank li {
  display: flex;
  flex-direction: column;
  gap: 4px;
  font-size: 12px;
  color: #334155;
}

.pmc-glance-row {
  display: grid;
  grid-template-columns: 18px minmax(0, 1fr) auto;
  align-items: center;
  gap: 8px;
}

.pmc-glance-no {
  font-weight: 750;
  color: #2db8a8;
}

.pmc-glance-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pmc-glance-bar {
  height: 8px;
  border-radius: 999px;
  background: #eef2f6;
  overflow: hidden;
}

.pmc-glance-bar i {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: linear-gradient(90deg, #3dd4c4, #2db8a8);
}

.pmc-glance-row strong {
  font-variant-numeric: tabular-nums;
  color: #0f172a;
  font-weight: 750;
}

.pmc-glance-row strong small {
  margin-left: 2px;
  font-size: 10px;
  font-weight: 650;
  color: #94a3b8;
}

.mix-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.mix-row {
  display: grid;
  grid-template-columns: 52px minmax(0, 1fr) 72px;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: #334155;
}

.mix-row strong {
  text-align: right;
  font-variant-numeric: tabular-nums;
  color: #0f172a;
}

.mix-row small {
  margin-left: 2px;
  font-size: 10px;
  color: #94a3b8;
}

.consume-row {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 8px;
}

.consume-cell {
  padding: 8px 10px;
  border-radius: 10px;
  background: #f4f7fb;
}

.consume-cell em {
  display: block;
  font-style: normal;
  font-size: 11px;
  font-weight: 650;
  color: #64748b;
}

.consume-cell b {
  display: block;
  margin-top: 2px;
  font-size: 16px;
  color: #0f172a;
  font-variant-numeric: tabular-nums;
}

.pmc-glance-metrics {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
}

.pmc-metric {
  text-align: left;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #f8fafc;
  padding: 12px 14px;
  cursor: pointer;
}

.pmc-metric:hover {
  border-color: #99f6e4;
}

.pmc-metric span {
  display: block;
  font-size: 12px;
  font-weight: 650;
  color: #64748b;
}

.pmc-metric strong {
  display: block;
  margin-top: 4px;
  font-size: 22px;
  font-weight: 750;
  color: #0f172a;
  font-variant-numeric: tabular-nums;
}

.pmc-metric small {
  margin-left: 4px;
  font-size: 12px;
  font-weight: 650;
  color: #64748b;
}
</style>
