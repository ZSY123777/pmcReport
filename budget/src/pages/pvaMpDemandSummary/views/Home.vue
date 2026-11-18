<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">光学投产汇总</h1>
          <p class="mp-sub">
            MC 人员默认只加载本人数据，可提交；筛选他人时提交按钮置灰。非 MC 人员默认加载全部但只读；
            admin / 赵永晓 / 孙静 等全量账号可改可提交（权限同项目价值分析）。
          </p>
        </div>
        <div class="mp-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
          <el-tag v-if="submitDisabled" type="warning" effect="plain" size="small">只读</el-tag>
          <el-tag v-else-if="dirty" type="warning" effect="plain" size="small">有未提交修改</el-tag>
        </div>
      </header>

      <el-alert
        v-if="lastError"
        class="mp-alert"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />

      <section class="mp-toolbar">
        <el-button :loading="loading" @click="reload">刷新数据</el-button>
        <el-button
          :loading="saving"
          type="primary"
          :disabled="submitDisabled"
          @click="submit"
        >
          {{ saving ? '提交中…' : '提交保存' }}
        </el-button>
        <el-button v-if="!submitDisabled" text @click="addRows">插入空行</el-button>
        <span class="mp-hint">
          <template v-if="versionNo">本次版本号：<b>{{ versionNo }}</b>　</template>
          周区间：{{ periodHint }}
        </span>
      </section>

      <p v-if="submitDisabled" class="mp-readonly-tip">
        <template v-if="!mcPerson">
          当前账号「{{ selfMc }}」不在项目清单的 MC 名单中：仅可查看，不能修改或提交。
        </template>
        <template v-else>
          当前筛选的 MC 不是你本人，不能修改或提交。切换回「{{ selfMc }}（本人）」即可编辑提交。
        </template>
      </p>

      <MpUniverSheet
        v-if="ready"
        ref="sheet"
        :model="model"
        :data-epoch="dataEpoch"
        :readonly="submitDisabled"
        @change="dirty = true"
        @filter-state="onFilterState"
      />

      <p class="mp-foot">
        周区间按执行时间生成：今天所在那一周起，铺到第 13 个月最后一周；第 1 行年份、第 2 行区间、第 3 行起数据。
        每 3 行一组（销售预测 / 光学投产-DP / 瓶颈分配-物料），组末虚线分隔。
      </p>
    </div>
  </div>
</template>
<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import MpUniverSheet from '../../pvaMpShared/MpUniverSheet.vue'
import {
  getMpMcList,
  getMpPeriods,
  getMpVersionNo,
  loadMpDemand,
  readMpError,
  saveMpDemand
} from '../../pvaMpShared/mpApi'
import { loadMcScope } from '../../pvaShared/mc'
import { groupPeriodsByYear, normalizePeriods } from '../../pvaMpShared/mpPeriods'

const SHEET_ID = 'mp-demand'

export default {
  name: 'MpDemandSummaryHome',
  components: { MpUniverSheet },
  data() {
    return {
      backendOk: false,
      scopeLabel: '加载中…',
      selfMc: '',
      loading: false,
      saving: false,
      dirty: false,
      ready: false,
      lastError: '',
      dataEpoch: 0,
      versionNo: '',
      mcOptions: [],
      columns: [],
      periods: [],
      rows: [],
      readonly: true,
      canEditAll: false,
      isMcPerson: false,
      /** MC 列当前表头筛选值：null=未筛选，数组=已筛 */
      mcFilterView: null
    }
  },
  computed: {
    /** 前端也判断一次：登录名命中 MC 列表即视为 MC 人员（兼容新人）。
     *  后端 isMcPerson 为准，这里做双保险，避免接口未更新时误判。 */
    mcPerson() {
      if (this.canEditAll) return true
      if (this.isMcPerson) return true
      const me = String(this.selfMc || '').trim().toLowerCase()
      if (!me) return false
      return (this.mcOptions || []).some((n) => String(n || '').trim().toLowerCase() === me)
    },
    /** 提交按钮是否置灰：
     *  - 全量账号（admin/赵永晓/孙静）：始终可提交
     *  - 非 MC 人员：始终置灰
     *  - MC 人员：表格里 MC 列筛选后若只含本人则可提交，否则置灰 */
    submitDisabled() {
      if (this.canEditAll) return false
      if (!this.mcPerson) return true
      if (this.mcFilterView === null) return false // 尚未筛选 → 默认本人数据可提交
      const me = String(this.selfMc || '').trim().toLowerCase()
      if (!me) return true
      const set = this.mcFilterView
      if (!set.length) return true
      return !set.every((v) => String(v || '').trim().toLowerCase() === me)
    },
    model() {
      return {
        sheetId: SHEET_ID,
        sheetName: '光学投产汇总',
        workbookId: 'mp-demand-wb',
        workbookName: '光学投产汇总',
        columns: this.columns,
        rows: this.rows,
        periods: this.periods,
        groupSize: 3
      }
    },
    periodHint() {
      const ps = this.periods || []
      if (!ps.length) return '—'
      const groups = groupPeriodsByYear(ps)
      const ranges = groups.map(
        (g) => `${g.year}：${g.periods[0].label} → ${g.periods[g.periods.length - 1].label}`
      )
      return `${ps.length} 列；${ranges.join('；')}`
    }
  },
  async mounted() {
    await this.bootstrap()
  },
methods: {
    async bootstrap() {
      const scope = await loadMcScope()
      this.scopeLabel = scope.label
      this.selfMc = scope.mc || ''
      try {
        const v = await getMpVersionNo()
        this.versionNo = v?.versionNo || ''
      } catch (e) {
        this.versionNo = ''
      }
      try {
        this.mcOptions = (await getMpMcList()) || []
      } catch (e) {
        this.mcOptions = []
      }
      await this.reload()
    },
    /** 接收表格内 MC 列筛选状态 */
    onFilterState(payload) {
      const mc = payload?.mc
      this.mcFilterView = Array.isArray(mc) && mc.length ? mc : null
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await loadMpDemand('')
        this.columns = data?.columns || []
        this.rows = data?.rows || []
        let periods = normalizePeriods(data?.periods || [])
        if (!periods.length) {
          periods = normalizePeriods(await getMpPeriods())
        }
        this.periods = periods
        this.canEditAll = data?.canEditAll === true
        this.isMcPerson = data?.isMcPerson === true
        this.mcFilterView = null
        this.readonly = data?.canEdit !== true
        this.dataEpoch += 1
        this.ready = true
        this.dirty = false
        this.backendOk = true
      } catch (e) {
        this.lastError = readMpError(e)
        this.backendOk = false
        this.ready = false
      } finally {
        this.loading = false
      }
    },
    addRows() {
      if (this.readonly) return
      const current = this.$refs.sheet?.readRows?.() || this.rows
      const blank = () => {
        const row = {}
        for (const c of this.columns) row[c.key] = ''
        if (this.columns.some((c) => c.key === 'mc')) row.mc = this.selfMc
        row.qty = new Array(this.periods.length).fill('')
        return row
      }
      this.rows = [...current, ...Array.from({ length: 5 }, blank)]
      this.dataEpoch += 1
      this.dirty = true
    },
    async submit() {
      if (this.submitDisabled) {
        this.lastError = this.mcPerson
          ? '当前筛选的 MC 不是你本人，不能提交'
          : '当前账号不在项目清单 MC 名单中，只能查看，不能提交'
        return
      }
      const current = this.$refs.sheet?.readRows?.()
      if (!current) {
        this.lastError = '表格尚未就绪'
        return
      }
      // 只提交属于本人的行（全量账号不限）
      const me = String(this.selfMc || '').trim()
      let payload = current
      let skipped = 0
      if (!this.canEditAll && me) {
        payload = current.filter((row) => {
          const mc = String(row?.mc ?? '').trim()
          if (!mc) {
            row.mc = me
            return true
          }
          return mc.toLowerCase() === me.toLowerCase()
        })
        skipped = current.length - payload.length
        if (!payload.length) {
          this.lastError = `表格里没有属于你的行（MC=${me}）可提交。`
          return
        }
      }
      try {
        const tip = skipped > 0
          ? `本次只提交属于你的 ${payload.length} 行，另有 ${skipped} 行属于他人（已自动跳过）。确定继续？`
          : `提交将替换「${this.selfMc}」名下的全部数据，确定继续？`
        await ElMessageBox.confirm(tip, '确认提交', {
          type: 'warning',
          confirmButtonText: '确定提交',
          cancelButtonText: '取消'
        })
      } catch (e) {
        return
      }
      this.saving = true
      this.lastError = ''
      try {
        const res = await saveMpDemand(payload, this.periods)
        if (res?.versionNo) this.versionNo = res.versionNo
        ElMessage.success(
          skipped > 0
            ? `已提交 ${res?.rows ?? 0} 行（跳过他人 ${skipped} 行），版本号 ${res?.versionNo || ''}`
            : `已提交 ${res?.rows ?? 0} 行，版本号 ${res?.versionNo || ''}`
        )
        this.dirty = false
        await this.reload()
      } catch (e) {
        this.lastError = readMpError(e)
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style scoped>
.mp-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 20px 28px 32px;
}
.mp-shell { width: 100%; max-width: none; }
.mp-header { display: flex; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
.mp-title { font-size: 24px; margin: 0 0 8px; }
.mp-sub { margin: 0; font-size: 13px; line-height: 1.6; color: #52616f; }
.mp-tags { display: flex; flex-direction: column; gap: 8px; align-items: flex-end; }
.mp-alert { margin-bottom: 12px; }
.mp-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
.mp-hint { font-size: 12px; color: #6b7c8f; }
.mp-readonly-tip {
  margin: 0 0 10px;
  padding: 6px 10px;
  font-size: 12px;
  color: #8a5a00;
  background: #fff7e6;
  border: 1px solid #ffe0a3;
  border-radius: 4px;
}
.mp-foot { margin-top: 10px; font-size: 12px; color: #7a8a99; line-height: 1.6; }
</style>