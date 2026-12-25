<template>
  <MrpPageChrome
    title="MRP 运算触发"
    desc="配置版本与计划期后发起全量运算；结果在右侧批次列表与各专题查询页查看。"
    crumb="MRP运算"
    :backend-ok="backendOk"
    :updated-at="updatedAt"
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
      <el-alert
        v-if="lastSuccess"
        type="success"
        :title="lastSuccess"
        show-icon
        closable
        style="margin-bottom: 12px"
        @close="lastSuccess = ''"
      />
    </template>

    <template #kpis>
      <div class="wb-stat">
        <span class="wb-stat__k">历史批次</span>
        <span class="wb-stat__v">{{ runs.length }}<span class="wb-stat__suffix">最近 30</span></span>
      </div>
      <div class="wb-stat">
        <span class="wb-stat__k">最近状态</span>
        <span class="wb-stat__v wb-stat__v--sm">{{ latestStatus }}</span>
      </div>
      <div class="wb-stat">
        <span class="wb-stat__k">当前版本</span>
        <span class="wb-stat__v wb-stat__v--sm">{{ shortVersion }}</span>
      </div>
      <div class="wb-stat">
        <span class="wb-stat__k">计划跨度</span>
        <span class="wb-stat__v wb-stat__v--sm">{{ scopeShort }}</span>
      </div>
    </template>

    <template #after>
      <div class="wb-run-split">
        <section class="wb-card wb-run-panel">
          <div class="wb-run-panel__head">
            <h3 class="wb-run-panel__title">运算参数</h3>
            <el-button text type="primary" @click="rulesVisible = true">规则说明</el-button>
          </div>
          <el-form label-position="top">
            <el-form-item label="运算版本">
              <el-select v-model="form.calcVersion" style="width: 100%">
                <el-option v-for="v in calcVersions" :key="v" :label="v" :value="v" />
              </el-select>
            </el-form-item>
            <el-form-item label="快照日">
              <el-date-picker v-model="form.snapshotDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
            <el-form-item label="计划起">
              <el-date-picker v-model="form.scopeStart" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
            <el-form-item label="计划止">
              <el-date-picker v-model="form.scopeEnd" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
          </el-form>
          <el-button type="primary" style="width: 100%" :loading="running" @click="onRun">
            执行 MRP 运算
          </el-button>
          <el-button style="width: 100%; margin-top: 8px" :loading="runsLoading" @click="reloadRuns">
            刷新批次
          </el-button>
        </section>

        <section class="wb-card">
          <div class="wb-card__bar">
            <div class="wb-card__title">
              <h2>批次记录</h2>
              <span class="wb-card__count">共 {{ runs.length }} 条</span>
            </div>
          </div>
          <div class="wb-card__body" style="min-height: 360px">
            <el-table
              v-loading="runsLoading"
              class="mrp-data-table"
              :data="runs"
              border
              stripe
              size="small"
              height="100%"
              table-layout="fixed"
              style="width: 100%"
            >
              <el-table-column prop="run_no" label="批次" width="150" />
              <el-table-column prop="calc_version" label="版本" min-width="140" show-overflow-tooltip />
              <el-table-column prop="status" label="状态" width="90" align="center">
                <template #default="{ row }">
                  <el-tag
                    :type="row.status === '成功' || row.status === 'OK' ? 'success' : 'info'"
                    size="small"
                    effect="light"
                  >
                    {{ row.status }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="scope_start" label="计划起" width="110" />
              <el-table-column prop="scope_end" label="计划止" width="110" />
              <el-table-column prop="finished_at" label="完成时间" min-width="160" />
            </el-table>
          </div>
        </section>
      </div>

      <section class="wb-card wb-run-panel" style="margin-top: 12px">
        <h3 class="wb-run-panel__title">专题查询入口</h3>
        <div class="wb-quick-links">
          <a v-for="l in quickLinks" :key="l.href" class="wb-quick-link" :href="l.href" target="_blank">
            {{ l.label }}
          </a>
        </div>
      </section>
    </template>
    <MrpRulesDialog v-model="rulesVisible" />
  </MrpPageChrome>
</template>

<script>
import MrpPageChrome from '../../pvaMrpShared/MrpPageChrome.vue'
import MrpRulesDialog from '../../pvaMrpShared/MrpRulesDialog.vue'
import { fetchMrpMeta, fetchMrpRuns, runMrp, readMrpError } from '../../pvaMrpShared/mrpApi'
import { formatMrpClock } from '../../pvaMrpShared/mrpErpUtils'

function monday() {
  const d = new Date()
  const w = d.getDay() || 7
  d.setDate(d.getDate() - w + 1)
  return d.toISOString().slice(0, 10)
}

export default {
  components: { MrpPageChrome, MrpRulesDialog },
  data() {
    const s = monday()
    const e = new Date(s)
    e.setMonth(e.getMonth() + 12)
    return {
      backendOk: false,
      lastError: '',
      lastSuccess: '',
      calcVersions: [],
      form: {
        calcVersion: '6+6 组合执行版',
        snapshotDate: '',
        scopeStart: s,
        scopeEnd: e.toISOString().slice(0, 10)
      },
      running: false,
      runs: [],
      runsLoading: false,
      updatedAt: '',
      rulesVisible: false,
      quickLinks: [
        { href: '/pvaMrpPlanInput/', label: '计划输入' },
        { href: '/pvaMrpStockOpo/', label: '库存与在途' },
        { href: '/pvaMrpRouting/', label: '制程参数' },
        { href: '/pvaMrpDemandGrid/', label: '需求查询' },
        { href: '/pvaMrpResult/', label: '运算结果' },
        { href: '/pvaMrpDemand/', label: '需求明细' },
        { href: '/pvaMrpSupply/', label: '供给明细' },
        { href: '/pvaMrpNetting/', label: '净需求扣减' },
        { href: '/pvaMrpException/', label: '例外信息' },
        { href: '/pvaMrpPurchase/', label: '采购建议' },
        { href: '/pvaMrpProduction/', label: '生产建议' }
      ]
    }
  },
  computed: {
    latestStatus() {
      return this.runs[0]?.status || '—'
    },
    scopeShort() {
      if (!this.form.scopeStart) return '—'
      return `${this.form.scopeStart.slice(5)} ~ ${(this.form.scopeEnd || '').slice(5)}`
    },
    shortVersion() {
      const v = this.form.calcVersion || ''
      return v.length > 12 ? `${v.slice(0, 12)}…` : v || '—'
    }
  },
  async mounted() {
    const y = new Date()
    y.setDate(y.getDate() - 1)
    this.form.snapshotDate = y.toISOString().slice(0, 10)
    try {
      const m = await fetchMrpMeta()
      this.backendOk = true
      this.calcVersions = m.calcVersions || []
      if (m.defaultCalcVersion) this.form.calcVersion = m.defaultCalcVersion
    } catch (e) {
      this.lastError = readMrpError(e)
    }
    await this.reloadRuns()
  },
  methods: {
    async reloadRuns() {
      this.runsLoading = true
      try {
        this.runs = (await fetchMrpRuns(1, 30)).rows || []
        this.updatedAt = formatMrpClock()
      } catch (e) {
        this.lastError = readMrpError(e)
      } finally {
        this.runsLoading = false
      }
    },
    async onRun() {
      this.running = true
      this.lastError = ''
      this.lastSuccess = ''
      try {
        const out = await runMrp({
          calcVersion: this.form.calcVersion,
          snapshotDate: this.form.snapshotDate,
          scopeStart: this.form.scopeStart,
          scopeEnd: this.form.scopeEnd,
          runType: '全量'
        })
        this.lastSuccess = `运算完成：${out.runNo || ''}`
        this.updatedAt = formatMrpClock()
        await this.reloadRuns()
      } catch (e) {
        this.lastError = readMrpError(e)
      } finally {
        this.running = false
      }
    }
  }
}
</script>