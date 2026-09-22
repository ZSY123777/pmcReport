<template>
  <div class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div>
          <h1 class="pva-title">瓶颈明细</h1>
          <p class="pva-sub">
            上传时只入库 9 张源表（替代组、投产计划、BOM…）；文件里其他 Sheet（如 6.4T、瓶颈汇总格式）仅作版式参考，不会导入。
            导出时由系统重新生成「瓶颈汇总」+ 各机种 Sheet（版式对齐参考表），并附带 9 张源表。
            瓶颈汇总按 BOM 料号分块；每个料号展开需求汇总中该料号的全部机种（不限于投产计划机种），周量写原始值；总需求/缺口等行仍写公式。请先上传需求汇总。
          </p>
        </div>
        <div class="header-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
        </div>
      </header>

      <section class="toolbar">
        <el-upload
          :auto-upload="false"
          :show-file-list="true"
          :limit="1"
          accept=".xlsx,.xls"
          :on-change="onFileChange"
          :on-remove="onFileRemove"
        >
          <el-button type="primary">选择 Excel</el-button>
        </el-upload>
        <el-button type="success" :loading="importing" :disabled="!selectedFile" @click="doImport">
          {{ importing ? '导入中…' : '上传并替换我的数据' }}
        </el-button>
        <el-button :loading="exporting" @click="doExport">
          {{ exporting ? '生成中…' : '生成瓶颈并导出' }}
        </el-button>
        <el-select
          v-model="splitMonth"
          placeholder="拆月月份"
          clearable
          filterable
          style="width: 160px"
          :disabled="!splitMonthOptions.length && !prodPlanRows.length"
        >
          <el-option
            v-for="m in splitMonthOptions"
            :key="m"
            :label="m"
            :value="m"
          />
        </el-select>
        <el-button :loading="splitting" :disabled="!splitMonth" @click="doSplitMonth">
          {{ splitting ? '拆月中…' : '拆月成周' }}
        </el-button>
        <el-button text @click="loadProdPlan">刷新投产计划</el-button>
      </section>

      <h2 class="section-title">投产计划</h2>
      <div class="prod-plan-wrap">
        <el-table
          :data="prodPlanRows"
          border
          size="small"
          class="prod-plan-table"
          :row-class-name="prodPlanRowClass"
          empty-text="暂无投产计划，请先上传 Excel"
        >
          <el-table-column prop="factory" label="工厂" min-width="80" />
          <el-table-column prop="model" label="机种" min-width="220" show-overflow-tooltip />
          <el-table-column prop="processStage" label="制程" min-width="100" />
          <el-table-column v-if="viewAll" prop="uploadUser" label="提交人" min-width="100" />
          <el-table-column
            v-for="(period, idx) in prodPlanPeriods"
            :key="period"
            :label="period"
            width="96"
            align="right"
          >
            <template #default="{ row }">
              {{ formatQty(row.qty?.[idx]) }}
            </template>
          </el-table-column>
        </el-table>
      </div>

      <p v-if="lastImport" class="import-result">{{ lastImport }}</p>
      <el-alert
        v-if="lastError"
        class="import-error"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />
    </div>
  </div>
</template>

<script>
import { ElLoading, ElMessage, ElMessageBox } from 'element-plus'
import {
  applyBnSplitMonth,
  checkPvaHealth,
  exportBnExcel,
  formatBnDuration,
  getBnExportWarnings,
  getBnScope,
  getBnProdPlan,
  getBnSplitMonthMonths,
  importBnExcel,
  readPvaError,
  waitBnSplitMonthDone
} from '../api/pva'

function isBnMonthLabel(label) {
  if (!label) return false
  const t = String(label).trim()
  return /^\d{1,2}月-\d{2}$/.test(t) || /^(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)-\d{2}$/i.test(t)
}

export default {
  name: 'PvaBottleneckDetailHome',
  data() {
    return {
      backendOk: false,
      scopeLabel: '加载中…',
      prodPlanRows: [],
      prodPlanPeriods: [],
      viewAll: false,
      selectedFile: null,
      importing: false,
      exporting: false,
      splitting: false,
      splitMonthOptions: [],
      splitMonth: '',
      lastImport: '',
      lastError: ''
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    async bootstrap() {
      try {
        await checkPvaHealth()
        this.backendOk = true
      } catch (e) {
        this.backendOk = false
      }
      try {
        const res = await getBnScope()
        const data = res.data?.data || {}
        this.scopeLabel = data.label || `${data.mc || ''} · ${data.viewAll ? '可看全部' : '仅本人'}`
      } catch (e) {
        this.scopeLabel = '未登录'
      }
      await this.loadProdPlan()
      await this.loadSplitMonthOptions()
    },
    syncSplitMonthOptions(apiMonths, defaultMonth) {
      const merged = []
      const seen = new Set()
      const add = (m) => {
        if (!m || seen.has(m)) return
        seen.add(m)
        merged.push(m)
      }
      for (const m of apiMonths || []) add(m)
      for (const p of this.prodPlanPeriods || []) {
        if (isBnMonthLabel(p)) add(p)
      }
      this.splitMonthOptions = merged
      if (!this.splitMonth && defaultMonth) {
        this.splitMonth = defaultMonth
      } else if (!this.splitMonth && merged.length) {
        this.splitMonth = merged[0]
      } else if (this.splitMonth && merged.length && !merged.includes(this.splitMonth)) {
        this.splitMonth = merged[0]
      }
    },
    async loadSplitMonthOptions() {
      try {
        const res = await getBnSplitMonthMonths()
        if (res.data?.code !== 200) {
          this.syncSplitMonthOptions([], '')
          return
        }
        const data = res.data?.data || {}
        this.syncSplitMonthOptions(data.months, data.defaultMonth)
      } catch (e) {
        this.syncSplitMonthOptions([], '')
      }
    },
    prodPlanRowClass({ row }) {
      return row?.groupEnd ? 'group-end' : ''
    },
    formatQty(val) {
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n)) return String(val)
      return Number.isInteger(n) ? String(n) : n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    },
    async loadProdPlan() {
      try {
        const res = await getBnProdPlan()
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        const data = res.data?.data || {}
        this.viewAll = Boolean(data.viewAll)
        this.prodPlanPeriods = data.periods || []
        this.prodPlanRows = data.rows || []
        this.syncSplitMonthOptions(this.splitMonthOptions, this.splitMonth)
      } catch (e) {
        this.prodPlanRows = []
        this.prodPlanPeriods = []
        this.lastError = readPvaError(e)
      }
    },
    onFileChange(file) {
      this.selectedFile = file?.raw || null
    },
    onFileRemove() {
      this.selectedFile = null
    },
    showErrorDialog(title, message) {
      const text = message || '操作失败'
      this.lastError = text
      ElMessageBox.alert(text, title, {
        type: 'error',
        confirmButtonText: '知道了',
        customClass: 'bn-error-dialog',
        dangerouslyUseHTMLString: false
      }).catch(() => {})
      ElMessage.error(title)
    },
    async showSuccessDialog(title, message) {
      await ElMessageBox.alert(message, title, {
        type: 'success',
        confirmButtonText: '确定',
        customClass: 'bn-success-dialog',
        dangerouslyUseHTMLString: false
      }).catch(() => {})
    },
    async showUnmatchedModelsDialog(models) {
      if (!models?.length) return
      const text = models.map((m) => `机种 ${m} 未匹配到需求汇总`).join('\n')
      await ElMessageBox.alert(text, '需求汇总匹配提示', {
        type: 'warning',
        confirmButtonText: '知道了',
        customClass: 'bn-warning-dialog',
        dangerouslyUseHTMLString: false
      }).catch(() => {})
    },
    async doImport() {
      if (!this.selectedFile) return
      this.importing = true
      this.lastImport = ''
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在解析 Excel 并写入数据库，大文件需 1～3 分钟，请勿关闭页面…'
      })
      try {
        const res = await importBnExcel(this.selectedFile)
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        const data = res.data?.data || {}
        const detail = Object.keys(data)
          .map((k) => `${k}: ${data[k]} 行`)
          .join('\n')
        this.lastImport = detail.replace(/\n/g, '；')
        await this.loadProdPlan()
        await this.loadSplitMonthOptions()
        loading.close()
        loading = null
        await this.showSuccessDialog('上传成功', detail ? `数据已替换完成。\n\n${detail}` : '数据已替换完成。')
      } catch (e) {
        const msg = readPvaError(e)
        this.showErrorDialog('导入失败', msg)
      } finally {
        if (loading) loading.close()
        this.importing = false
      }
    },
    async doSplitMonth() {
      if (!this.splitMonth) return
      this.splitting = true
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在拆月成周并写入数据库，数据量大时可能需要 1～3 分钟，请勿关闭页面…'
      })
      try {
        const res = await applyBnSplitMonth(this.splitMonth)
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        loading.setText('拆月已在后台执行，正在等待完成…')
        const summary = await waitBnSplitMonthDone()
        await this.loadProdPlan()
        await this.loadSplitMonthOptions()
        loading.close()
        loading = null
        await this.showSuccessDialog(
          '拆月成周成功',
          `${summary}\n\n数据库已按周更新，可直接点「生成瓶颈并导出」。`
        )
      } catch (e) {
        this.showErrorDialog('拆月成周失败', readPvaError(e))
      } finally {
        if (loading) loading.close()
        this.splitting = false
      }
    },
    async doExport() {
      this.exporting = true
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在生成瓶颈汇总与各机种 Sheet，数据量大时可能需要 1～3 分钟，请勿关闭页面…'
      })
      try {
        const warnRes = await getBnExportWarnings()
        const unmatched = warnRes.data?.data || []
        const timing = await exportBnExcel()
        loading.close()
        loading = null
        await this.showUnmatchedModelsDialog(unmatched)
        const timingLines = []
        if (timing?.serverMs != null) {
          timingLines.push(`服务端生成：${formatBnDuration(timing.serverMs)}`)
        }
        if (timing?.clientMs != null) {
          timingLines.push(`总耗时（含下载）：${formatBnDuration(timing.clientMs)}`)
        }
        const timingText = timingLines.length ? `\n\n${timingLines.join('\n')}` : ''
        await this.showSuccessDialog(
          '导出成功',
          `Excel 已生成并开始下载。${timingText}\n\n若浏览器未弹出保存，请检查下载栏或是否被拦截。`
        )
      } catch (e) {
        const msg = readPvaError(e)
        this.showErrorDialog('导出失败', msg)
      } finally {
        if (loading) loading.close()
        this.exporting = false
      }
    }
  }
}
</script>

<style scoped>
.pva-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 20px 28px 32px;
}

.pva-shell {
  width: 100%;
  max-width: none;
  margin: 0;
}

.pva-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.pva-title {
  font-size: 24px;
  margin-bottom: 8px;
}

.pva-sub {
  color: #64748b;
  line-height: 1.6;
  max-width: 960px;
}

.header-tags {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-end;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.section-title {
  font-size: 16px;
  font-weight: 600;
  margin: 0 0 10px;
  color: #334155;
}

.prod-plan-wrap {
  overflow-x: auto;
}

.prod-plan-table {
  background: #fff;
  min-width: 100%;
  width: 100%;
  --el-table-border-color: #cbd5e1;
}

.prod-plan-table :deep(.el-table__header-wrapper th.el-table__cell) {
  background: linear-gradient(180deg, #e8eef5 0%, #dce4ed 100%) !important;
  color: #0f172a;
  font-weight: 700;
  font-size: 13px;
  border-bottom: 2px solid #94a3b8 !important;
}

.prod-plan-table :deep(.el-table__header-wrapper th.el-table__cell .cell) {
  font-weight: 700;
}

.prod-plan-table :deep(.el-table__body td.el-table__cell) {
  border-color: #e2e8f0;
}

.prod-plan-table :deep(tr.group-end td.el-table__cell) {
  border-bottom: 3px double #475569 !important;
}

.prod-plan-table :deep(.el-table__body tr:hover > td.el-table__cell) {
  background-color: #f1f5f9;
}

.import-result {
  margin-top: 12px;
  color: #334155;
  font-size: 13px;
}

.import-error {
  margin-top: 12px;
}

.import-error :deep(.el-alert__title) {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.5;
}
</style>
