<template>
  <div class="apb-page">
    <header class="apb-head">
      <div>
        <h1 class="apb-title">{{ pageTitle }}</h1>
        <p class="apb-sub">
          固定<strong>12 个月</strong>周表头（每月 4 段）；同步按<strong>年份 + 归属时间</strong>（表里特殊处理后的区间）填入对应列，无数据也保留空列。
          周列之后自动追加<strong>月度汇总</strong>列（如 Dec-26），取该月四周合计，<strong>直接写值、不写公式</strong>。
        </p>
      </div>
      <div class="apb-tags">
        <el-tag v-if="lastSyncText" type="info" effect="plain" size="small">{{ lastSyncText }}</el-tag>
        <el-tag effect="plain" size="small">明细 {{ rawRowCount }} 行 · 料号 {{ rowCount }} 个</el-tag>
      </div>
    </header>

    <el-alert
      v-if="errorText"
      class="apb-alert"
      type="error"
      :title="errorText"
      show-icon
      closable
      @close="errorText = ''"
    />

    <section class="apb-manual">
      <div class="apb-manual-text">
        <span class="apb-manual-kicker">手工提取</span>
        <p>从飞书<strong>全量拉取</strong>料号 / 年份 / 归属时间 / 到料数量；数量写入表内<strong>归属时间</strong>对应周列（如 4/15~4/21）；归属时间为空时才按到料日期推算。</p>
        <p class="apb-manual-meta">
          自动：仅正式服务器每天 08:00、12:00 全量同步；仅 08:00 成功后向群推送 Excel（到料明细-结果yyyyMMdd01.xlsx）。本地不跑定时。
        </p>
      </div>
      <div class="apb-manual-actions">
        <el-button
          type="primary"
          size="large"
          :loading="syncing"
          @click="doSync"
        >
          {{ syncing ? '提取中…' : '手工全量提取' }}
        </el-button>
        <el-button :loading="loading" @click="reload">刷新矩阵</el-button>
        <el-button :loading="exporting" @click="doExport">导出 Excel</el-button>
        <div v-if="showSourceTool || sourceUrl" class="apb-source-links">
          <a
            v-if="showSourceTool"
            class="apb-source-link apb-source-link--tool"
            :href="sourceToolUrl"
            target="_blank"
            rel="noopener noreferrer"
          >同步工具</a>
          <a
            v-if="sourceUrl"
            class="apb-source-link"
            :href="sourceUrl"
            target="_blank"
            rel="noopener noreferrer"
          >同步来源</a>
        </div>
      </div>
      <p v-if="lastPullSummary" class="apb-pull-log">{{ lastPullSummary }}</p>
    </section>

    <main v-loading="loading" class="apb-table-wrap">
      <table v-if="periods.length" class="apb-grid">
        <thead>
          <tr class="apb-tr-year">
            <th rowspan="2" class="apb-frozen">辅助列</th>
            <th rowspan="2" class="apb-frozen apb-frozen-2">料号</th>
            <th
              v-for="(grp, gi) in weekYearGroups"
              :key="'y' + gi"
              :colspan="grp.count"
              class="apb-year"
            >
              {{ grp.year }}
            </th>
            <th
              v-if="monthPeriods.length"
              :colspan="monthPeriods.length"
              class="apb-year apb-year-month"
            >
              月度汇总
            </th>
          </tr>
          <tr class="apb-tr-week">
            <th v-for="p in weekPeriods" :key="p.key" class="apb-week">{{ p.displayLabel }}</th>
            <th
              v-for="p in monthPeriods"
              :key="p.key"
              class="apb-week apb-week-month"
            >
              {{ p.displayLabel }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="(row, ri) in rows" :key="ri">
            <td class="apb-frozen apb-aux">{{ row.aux }}</td>
            <td class="apb-frozen apb-frozen-2 apb-pn">{{ row.partNo }}</td>
            <td
              v-for="p in weekPeriods"
              :key="p.key"
              class="apb-num"
            >
              {{ formatCell(row, p.key) }}
            </td>
            <td
              v-for="p in monthPeriods"
              :key="p.key"
              class="apb-num apb-num-month"
            >
              {{ formatCell(row, p.key) }}
            </td>
          </tr>
        </tbody>
      </table>
      <el-empty v-else-if="!loading && !rows.length" description="暂无料号数据，请先同步；表头为固定 12 个月周列 + 月度汇总列" />
    </main>
  </div>
</template>

<script>
import { fetchMatrix, fetchStatus, syncNow, exportXlsx, readError } from '../api'
import { currentMc } from '../../pvaShared/mc'
import { catalogItemDisplay } from '@/shared/menuConfig'

const SOURCE_TOOL_URL = 'https://zj-innolight.feishuapp.com/app/app_17k4akznz53'
const SOURCE_TOOL_USERS = new Set(['admin', '孙静', '赵永晓', '李敏'].map((n) => n.toLowerCase()))

export default {
  name: 'ArrivalPlanBitableHome',
  data () {
    return {
      loading: false,
      syncing: false,
      exporting: false,
      errorText: '',
      periods: [],
      rows: [],
      rowCount: 0,
      rawRowCount: 0,
      lastSync: null,
      status: {},
      lastPullSummary: ''
    }
  },
  computed: {
    pageTitle () {
      return catalogItemDisplay('pvaArrivalPlanBitable') || '到料计划'
    },
    weekPeriods () {
      return this.periods.filter(p => !this.isMonthPeriod(p))
    },
    monthPeriods () {
      return this.periods.filter(p => this.isMonthPeriod(p))
    },
    weekYearGroups () {
      const groups = []
      let cur = null
      for (const p of this.weekPeriods) {
        const y = String(p.year)
        if (!cur || cur.year !== y) {
          cur = { year: y, count: 0 }
          groups.push(cur)
        }
        cur.count++
      }
      return groups
    },
    sourceUrl () {
      return this.status.sourceUrl || ''
    },
    sourceToolUrl () {
      return SOURCE_TOOL_URL
    },
    showSourceTool () {
      const name = String(currentMc() || '').trim().toLowerCase()
      return SOURCE_TOOL_USERS.has(name)
    },
    lastSyncText () {
      if (!this.lastSync || !this.lastSync.FinishedAt && !this.lastSync.finishedAt) {
        return ''
      }
      const st = this.lastSync.Status || this.lastSync.status || ''
      const stored = this.lastSync.RowStored ?? this.lastSync.rowStored ?? 0
      const t = this.lastSync.FinishedAt || this.lastSync.finishedAt
      return st === 'OK' ? `最近同步 ${t} · 写入 ${stored} 行` : `最近同步失败 ${t}`
    }
  },
  mounted () {
    document.title = this.pageTitle
    this.loadStatus()
    this.reload()
  },
  methods: {
    isMonthPeriod (p) {
      return p && (p.kind === 'month' || String(p.key || '').includes('|M'))
    },
    async loadStatus () {
      try {
        const res = await fetchStatus()
        this.status = res?.data?.data ?? res?.data ?? {}
        this.lastSync = this.status.lastSync || this.lastSync
      } catch (e) {
        /* 状态接口失败不挡页面 */
      }
    },
    async reload () {
      this.loading = true
      this.errorText = ''
      try {
        const res = await fetchMatrix()
        const data = res?.data?.data ?? res?.data ?? {}
        this.periods = data.periods || []
        this.rows = (data.rows || []).map(r => ({
          aux: r.aux,
          partNo: r.partNo,
          values: r.values || {}
        }))
        this.rowCount = data.rowCount || this.rows.length
        this.rawRowCount = data.rawRowCount || 0
        this.lastSync = data.lastSync || null
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.loading = false
      }
    },
    async doSync () {
      this.syncing = true
      this.errorText = ''
      try {
        const res = await syncNow()
        const body = res?.data?.data ?? res?.data ?? {}
        const msg = body.message || '提取完成'
        const fetched = body.rowFetched ?? 0
        const stored = body.rowStored ?? 0
        const skipped = body.rowSkipped ?? 0
        const ms = body.durationMs ?? 0
        this.lastPullSummary = `本次手工提取：飞书 ${fetched} 条 → 入库 ${stored} 条，跳过 ${skipped} 条，耗时 ${ms}ms`
        this.$message.success(`${msg}（入库 ${stored} 行）`)
        await this.loadStatus()
        await this.reload()
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.syncing = false
      }
    },
    async doExport () {
      this.exporting = true
      try {
        const res = await exportXlsx()
        const blob = res.data
        const url = URL.createObjectURL(blob)
        const a = document.createElement('a')
        a.href = url
        const cd = res.headers && (res.headers['content-disposition'] || res.headers['Content-Disposition'])
        let dl = '到料明细-结果.xlsx'
        if (cd) {
          const m = /filename\*=UTF-8''([^;]+)/i.exec(cd) || /filename="([^"]+)"/i.exec(cd)
          if (m && m[1]) dl = decodeURIComponent(m[1])
        }
        a.download = dl
        a.click()
        URL.revokeObjectURL(url)
      } catch (e) {
        this.errorText = readError(e)
      } finally {
        this.exporting = false
      }
    },
    formatCell (row, key) {
      const v = row.values[key]
      if (v === null || v === undefined || v === '' || Number(v) === 0) return ''
      const n = Number(v)
      if (Number.isNaN(n)) return String(v)
      return Math.round(n).toLocaleString('zh-CN', { maximumFractionDigits: 0 })
    }
  }
}
</script>

<style scoped>
.apb-page {
  padding: 20px 24px 32px;
  min-height: 100vh;
  background: #f4f6f9;
}

.apb-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 16px;
}

.apb-title {
  font-size: 22px;
  font-weight: 600;
  color: #1a1a2e;
}

.apb-sub {
  margin-top: 6px;
  font-size: 13px;
  color: #5c6370;
  max-width: 640px;
  line-height: 1.5;
}

.apb-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  justify-content: flex-end;
  flex-shrink: 0;
}

.apb-alert {
  margin-bottom: 12px;
}

.apb-manual {
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 16px 18px;
  margin-bottom: 14px;
}

.apb-manual-kicker {
  font-size: 12px;
  color: #1a56db;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.apb-manual-text p {
  margin-top: 6px;
  font-size: 13px;
  color: #5c6370;
  line-height: 1.5;
}

.apb-manual-meta {
  font-size: 12px !important;
  color: #909399 !important;
}

.apb-manual-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 12px;
  align-items: center;
}

.apb-source-links {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.apb-source-link {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-height: 32px;
  padding: 8px 15px;
  font-size: 14px;
  font-weight: 500;
  color: #fff;
  background: #409eff;
  border: 1px solid #409eff;
  border-radius: 4px;
  text-decoration: none;
  transition: background 0.15s ease, border-color 0.15s ease;
  box-sizing: border-box;
}

.apb-source-link--tool {
  color: #409eff;
  background: #fff;
}

.apb-source-link--tool:hover {
  color: #fff;
  background: #409eff;
  border-color: #409eff;
}

.apb-source-link:hover {
  background: #66b1ff;
  border-color: #66b1ff;
  color: #fff;
}

.apb-pull-log {
  margin-top: 10px;
  font-size: 12px;
  color: #303133;
  background: #f0f9eb;
  border: 1px solid #e1f3d8;
  border-radius: 4px;
  padding: 8px 10px;
}

.apb-table-wrap {
  background: #fff;
  border-radius: 8px;
  border: 1px solid #e4e7ed;
  overflow: auto;
  max-height: calc(100vh - 200px);
}

.apb-grid {
  border-collapse: collapse;
  font-size: 12px;
  min-width: 100%;
}

.apb-grid th,
.apb-grid td {
  border: 1px solid #a8b8cc;
  padding: 6px 10px;
  white-space: nowrap;
}

.apb-tr-year th,
.apb-tr-week th {
  background: #5b9bd5;
  color: #fff;
  font-weight: 600;
  text-align: center;
  border-color: #4a86b8;
}

.apb-frozen.apb-year,
.apb-tr-week .apb-frozen {
  background: #5b9bd5;
  color: #fff;
}

.apb-year-month,
.apb-week-month {
  background: #3f7fbf;
  border-left: 2px solid #ffffff;
}

.apb-num-month {
  background: #eef4fb;
  font-weight: 600;
  border-left: 2px solid #c6d9ee;
}

tbody tr:nth-child(even) td.apb-num-month {
  background: #e3ecf7;
}

.apb-frozen {
  position: sticky;
  left: 0;
  z-index: 2;
  background: #fff;
  min-width: 140px;
  max-width: 200px;
}

.apb-frozen-2 {
  left: 140px;
  min-width: 100px;
}

.apb-aux {
  color: #606266;
}

.apb-pn {
  font-weight: 600;
}

.apb-num {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

tbody tr:nth-child(even) td {
  background: #fafbfc;
}

tbody tr:nth-child(even) td.apb-frozen {
  background: #f5f7fa;
}
</style>