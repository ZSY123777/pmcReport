<template>
  <div class="web-fetch-page">
    <header class="page-header">
      <h1 class="title">工单统计 · 制程汇总（副本）</h1>
      <div v-if="loading" class="live-status">
        <span class="live-dot"></span>
        <span>{{ liveStatusText }}</span>
      </div>
    </header>

    <el-card shadow="never" class="input-card">
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="工单号" required>
          <div class="order-import">
            <div class="order-import-toolbar">
              <el-button type="primary" link :disabled="templateImporting" @click="downloadOrderNoTemplate">
                下载模板
              </el-button>
              <el-button type="primary" link :disabled="templateImporting" @click="downloadSampleExcel">
                下载示例
              </el-button>
              <FeishuUploadGate label="上传填写好的模板" type="success">
                <el-upload
                  :auto-upload="false"
                  :show-file-list="false"
                  accept=".xlsx,.xls"
                  :disabled="templateImporting"
                  :on-change="handleOrderNoTemplatePicked">
                  <el-button type="success" :loading="templateImporting">
                    上传填写好的模板
                  </el-button>
                </el-upload>
              </FeishuUploadGate>
              <span class="file-hint">{{ importedFileName || '未选择文件' }}</span>
            </div>
            <div class="hint">共 {{ orderCount }} 个（已去重）</div>
          </div>
        </el-form-item>

        <div class="form-actions">
          <el-button type="primary" :loading="loading" @click="handleFetch">
            {{ loadingLabel }}
          </el-button>
        </div>
      </el-form>
    </el-card>

    <el-card v-if="hasOutput" shadow="never" class="output-card">
      <el-table
        v-if="displayRows.length"
        :data="displayRows"
        row-key="orderNo"
        border
        stripe
        size="small"
        max-height="360"
      >
        <el-table-column type="index" label="#" width="48" align="center" />
        <el-table-column prop="orderNo" label="工单号" width="150" show-overflow-tooltip />
        <el-table-column prop="formId" label="FormID" width="100" align="center">
          <template #default="{ row }">{{ row.found ? row.formId : '—' }}</template>
        </el-table-column>
        <el-table-column label="访问地址" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">
            <a
              v-if="row.pageUrl"
              :href="row.pageUrl"
              class="page-url-link"
              target="_blank"
              rel="noopener noreferrer"
            >{{ row.pageUrl }}</a>
            <span v-else class="muted">—</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="88" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.fetchSuccess" type="success" size="small">成功</el-tag>
            <el-tag v-else-if="row.fetchError" type="danger" size="small">失败</el-tag>
            <el-tag v-else-if="row.found" size="small">待拉取</el-tag>
            <el-tag v-else type="danger" size="small">未找到</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="fetchError" label="备注" min-width="160" show-overflow-tooltip />
      </el-table>

      <div v-if="batchResults.length" class="fetch-summary">
        制程汇总：成功 {{ successCount }}/{{ batchResults.length }}，共 {{ allRows.length }} 行
      </div>

      <el-table
        v-if="allRows.length"
        :data="allRows"
        border
        stripe
        size="small"
        max-height="520"
      >
        <el-table-column prop="orderNo" label="工单号" width="140" fixed show-overflow-tooltip />
        <el-table-column prop="process" label="Process" min-width="200" show-overflow-tooltip />
        <el-table-column prop="type" label="Type" width="80" align="center" />
        <el-table-column prop="input" label="Input" width="88" align="center" />
        <el-table-column prop="output" label="OutPut" width="88" align="center" />
        <el-table-column prop="firstYield" label="1st Yield" width="100" align="center">
          <template #default="{ row }">{{ formatYield(row.firstYield) }}</template>
        </el-table-column>
        <el-table-column prop="finalYield" label="Final Yield" width="110" align="center">
          <template #default="{ row }">{{ formatYield(row.finalYield) }}</template>
        </el-table-column>
        <el-table-column prop="online" label="Online" width="80" align="center" />
        <el-table-column prop="ipr" label="IPR" width="72" align="center" />
        <el-table-column prop="ngOffline" label="NG Offline" width="100" align="center" />
        <el-table-column prop="excOutput" label="Exc OutPut" width="100" align="center" />
      </el-table>
    </el-card>

    <el-card shadow="never" class="history-card">
      <div class="history-head">
        <div class="history-title">历史记录</div>
        <el-button type="danger" link :disabled="historyRecords.length === 0" @click="handleClearHistory">
          清空历史
        </el-button>
      </div>

      <el-table
        v-if="historyRecords.length"
        :data="historyRecords"
        :row-class-name="historyRowClassName"
        border
        stripe
        size="small"
        max-height="360"
      >
        <el-table-column prop="createdAt" label="时间" width="180" align="center">
          <template #default="{ row }">
            {{ formatHistoryTime(row.createdAt) }}
          </template>
        </el-table-column>
        <el-table-column label="工单数" width="90" align="center">
          <template #default="{ row }">
            {{ historyOrderCount(row) }}
          </template>
        </el-table-column>
        <el-table-column label="上传清单" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            {{ historyOrderPreview(row) }}
          </template>
        </el-table-column>
        <el-table-column label="成功/失败" min-width="120" align="center">
          <template #default="{ row }">
            {{ `${row.successCount || 0}/${row.failCount || 0}` }}
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="historyStatusType(row.status)" size="small">{{ historyStatusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="statusMessage" label="说明" min-width="200" show-overflow-tooltip />
        <el-table-column label="操作" width="280" align="center" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="handleViewUploadList(row)">
              查看上传
            </el-button>
            <el-button
              size="small"
              type="primary"
              :loading="historyExportingId === row.id"
              @click="handleExportHistory(row)"
            >
              导出 Excel
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-else class="history-empty">暂无历史记录</div>
    </el-card>

    <el-dialog
      v-model="uploadListDialogVisible"
      title="上传工单清单（留档）"
      width="520px"
      destroy-on-close
    >
      <div class="upload-list-meta">共 {{ uploadListDialogOrders.length }} 个工单</div>
      <el-input
        type="textarea"
        :model-value="uploadListDialogOrders.join('\n')"
        :rows="14"
        readonly
      />
    </el-dialog>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import * as XLSX from 'xlsx'
import { aggregateRows, parseOrderNoLines } from '../utils/workOrderBatchFetch'
import { downloadWorkOrderExcel } from '../utils/workOrderExport'
import {
  getWorkOrderJobDetail,
  listWorkOrderJobHistory,
  submitWorkOrderJob
} from '../api/workOrderResolveApi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'WebFetch2Home',
  components: { FeishuUploadGate },
  data() {
    return {
      loading: false,
      loadingPhase: '',
      form: {
        orderNos: ''
      },
      listRows: [],
      batchResults: [],
      progress: { done: 0, total: 0 },

      templateImporting: false,
      importedFileName: '',
      historyRecords: [],
      historyExportingId: null,
      uploadListDialogVisible: false,
      uploadListDialogOrders: [],
      batchMeta: {
        currentBatch: 0,
        totalBatches: 0,
        currentBatchSize: 0,
        lastActiveAt: 0
      },
      currentStatusMessage: '',
      currentJobId: '',
      pollTimer: null
    }
  },
  async mounted() {
    await this.refreshHistory()
    const activeJob = this.historyRecords.find((row) => ['QUEUED', 'RUNNING'].includes(row.status))
    if (activeJob?.jobId) {
      this.startPolling(activeJob.jobId)
    }
  },
  beforeUnmount() {
    this.stopPolling()
  },
  computed: {
    orderCount() {
      return parseOrderNoLines(this.form.orderNos).length
    },
    displayRows() {
      const resultByOrder = {}
      ;(this.batchResults || []).forEach((r) => {
        resultByOrder[r.orderNo] = r
      })
      return (this.listRows || []).map((row) => {
        const fetched = resultByOrder[row.orderNo]
        return {
          ...row,
          pageUrl: row.pageUrl || '',
          fetchSuccess: Boolean(fetched?.success),
          fetchError: fetched && !fetched.success ? fetched.error : (!row.found ? '工单号未解析' : '')
        }
      })
    },
    allRows() {
      return aggregateRows(this.batchResults)
    },
    successCount() {
      return this.batchResults.filter((r) => r.success).length
    },
    hasOutput() {
      return this.listRows.length > 0 || this.batchResults.length > 0
    },
    loadingLabel() {
      if (!this.loading) return '批量拉取'
      if (this.loadingPhase === 'resolve') return '解析工单号…'
      return `拉取中 ${this.progress.done}/${this.progress.total}`
    },
    liveStatusText() {
      if (!this.loading) return ''
      if (this.currentStatusMessage) return this.currentStatusMessage
      if (this.loadingPhase === 'resolve') {
        return `正在解析工单号，已导入 ${this.orderCount} 个`
      }
      const { currentBatch, totalBatches, currentBatchSize } = this.batchMeta
      return `执行中：第 ${currentBatch}/${totalBatches} 批，本批 ${currentBatchSize} 个，累计 ${this.progress.done}/${this.progress.total}`
    }
  },
  methods: {
    async refreshHistory() {
      this.historyRecords = await listWorkOrderJobHistory('webFetch2', 50)
    },
    buildBatchResultsFromItems(items) {
      return (items || []).map((item) => ({
        pageUrl: item.pageUrl || '',
        formId: item.formId,
        orderNo: item.orderNo || '',
        rows: Array.isArray(item.rows) ? item.rows : [],
        success: Boolean(item.success),
        error: item.errorMessage || ''
      }))
    },
    applyJobSnapshot(job) {
      const items = Array.isArray(job?.items) ? job.items : []
      this.currentJobId = job?.jobId || ''
      this.currentStatusMessage = job?.statusMessage || ''
      this.batchResults = this.buildBatchResultsFromItems(items)
      this.listRows = items.map((item) => ({
        orderNo: item.orderNo || '',
        formId: item.formId,
        found: Boolean(item.found),
        pageUrl: item.pageUrl || ''
      }))
      this.progress = {
        done: Number(job?.finishedOrders || 0),
        total: Number(job?.totalOrders || 0)
      }
      this.loading = ['QUEUED', 'RUNNING'].includes(job?.status)
      this.loadingPhase = job?.status === 'QUEUED' ? 'resolve' : (this.loading ? 'fetch' : '')
      this.batchMeta = {
        currentBatch: Number(job?.currentBatch || 0),
        totalBatches: Number(job?.totalBatches || 0),
        currentBatchSize: 0,
        lastActiveAt: Date.now()
      }
    },
    async fetchAndApplyJob(jobId) {
      const detail = await getWorkOrderJobDetail(jobId)
      this.applyJobSnapshot(detail)
      await this.refreshHistory()
      if (!['QUEUED', 'RUNNING'].includes(detail?.status)) {
        this.stopPolling()
        this.loading = false
        this.loadingPhase = ''
        if (detail?.status === 'FAILED') {
          ElMessage.error(detail?.statusMessage || detail?.errorMessage || '批量拉取失败')
        }
      }
      return detail
    },
    startPolling(jobId) {
      if (!jobId) return
      this.stopPolling()
      this.currentJobId = jobId
      this.fetchAndApplyJob(jobId).catch((e) => {
        ElMessage.error(e.message || '读取后台任务失败')
      })
      this.pollTimer = window.setInterval(() => {
        this.fetchAndApplyJob(jobId).catch(() => {
          this.stopPolling()
        })
      }, 5000)
    },
    stopPolling() {
      if (this.pollTimer) {
        window.clearInterval(this.pollTimer)
        this.pollTimer = null
      }
    },
    downloadOrderNoTemplate() {
      const wb = XLSX.utils.book_new()
      const ws = XLSX.utils.aoa_to_sheet([['工单号']])
      XLSX.utils.book_append_sheet(wb, ws, '导入模板')
      XLSX.writeFile(wb, '工单号导入模板.xlsx')
      ElMessage.success('已下载模板')
    },
    downloadSampleExcel() {
      const wb = XLSX.utils.book_new()
      const wsOrders = XLSX.utils.aoa_to_sheet([
        ['工单号'],
        ['FO6841268L01'],
        ['FO6841269L01']
      ])
      XLSX.utils.book_append_sheet(wb, wsOrders, '工单号')
      const wsResult = XLSX.utils.aoa_to_sheet([
        ['工单号', 'Process', 'Type', 'Input', 'OutPut', '1st Yield', 'Final Yield', 'Online', 'IPR', 'NG Offline', 'Exc OutPut'],
        ['FO6841268L01', 'ASSY', 'Normal', 1000, 980, '98%', '97%', 20, 5, 3, 2],
        ['FO6841269L01', 'TEST', 'Normal', 800, 790, '99%', '98.5%', 10, 2, 1, 1]
      ])
      XLSX.utils.book_append_sheet(wb, wsResult, '示例结果')
      XLSX.writeFile(wb, '工单制程批量_示例.xlsx')
      ElMessage.success('已下载示例（含工单号与示例结果值）')
    },
    async handleOrderNoTemplatePicked(uploadFile) {
      const raw = uploadFile?.raw
      if (!raw) return
      this.templateImporting = true
      this.importedFileName = raw.name || ''
      try {
        const buf = await raw.arrayBuffer()
        const wb = XLSX.read(buf, { type: 'array', cellDates: true })
        const firstSheetName = wb.SheetNames?.[0]
        const ws = firstSheetName ? wb.Sheets[firstSheetName] : null
        if (!ws) {
          ElMessage.error('Excel 解析失败：未找到工作表')
          return
        }
        const rows = XLSX.utils.sheet_to_json(ws, { header: 1, defval: '' })
        if (!rows || !rows.length) {
          ElMessage.error('Excel 内容为空')
          return
        }
        const firstCell = String(rows[0]?.[0] ?? '').trim()
        const startIndex = firstCell.includes('工单') ? 1 : 0
        const orderNos = []
        for (let i = startIndex; i < rows.length; i += 1) {
          const cell = rows[i]?.[0]
          if (cell == null || cell === '') continue
          let text = String(cell).replace(/^\uFEFF/, '').trim()
          text = text.replace(/[０-９]/g, (ch) => String.fromCharCode(ch.charCodeAt(0) - 0xFEE0))
          if (!text) continue
          orderNos.push(text)
        }
        if (!orderNos.length) {
          ElMessage.error('未解析到工单号')
          return
        }
        this.form.orderNos = orderNos.join('\n')
        ElMessage.success(`模板解析完成：共 ${orderNos.length} 行`)
      } catch (e) {
        ElMessage.error(e?.message || '解析 Excel 失败')
      } finally {
        this.templateImporting = false
      }
    },
    formatHistoryTime(iso) {
      try {
        return new Date(iso).toLocaleString()
      } catch {
        return iso || ''
      }
    },
    historyOrderNos(row) {
      const list = Array.isArray(row?.orderNos) ? row.orderNos : []
      return list.map((x) => String(x || '').trim()).filter(Boolean)
    },
    historyOrderCount(row) {
      const list = this.historyOrderNos(row)
      return list.length || Number(row?.totalOrders || 0)
    },
    historyOrderPreview(row) {
      const list = this.historyOrderNos(row)
      if (!list.length) return '—'
      if (list.length <= 3) return list.join('、')
      return `${list.slice(0, 3).join('、')} 等 ${list.length} 个`
    },
    handleViewUploadList(row) {
      const list = this.historyOrderNos(row)
      if (!list.length) {
        ElMessage.warning('该任务没有上传工单留档')
        return
      }
      this.uploadListDialogOrders = list
      this.uploadListDialogVisible = true
    },
    historyStatusLabel(status) {
      if (status === 'DONE') return '成功'
      if (status === 'FAILED') return '失败'
      if (status === 'RUNNING') return '执行中'
      if (status === 'QUEUED') return '准备中'
      return status || '未知'
    },
    historyStatusType(status) {
      if (status === 'DONE') return 'success'
      if (status === 'FAILED') return 'danger'
      if (status === 'RUNNING') return 'warning'
      return 'info'
    },
    historyRowClassName({ row }) {
      return row?.status === 'FAILED' ? 'history-row-failed' : ''
    },
    async handleExportHistory(record) {
      const pageName = record?.pageType || 'webFetch2'
      const stamp = (record?.createdAt || '').slice(0, 10) || new Date().toISOString().slice(0, 10)
      const fileName = `${pageName}_历史_导出_${stamp}.xlsx`
      this.historyExportingId = record.id
      try {
        if (!record.jobId) {
          ElMessage.warning('历史记录缺少任务 ID')
          return
        }
        await downloadWorkOrderExcel(fileName, record.jobId)
        ElMessage.success('历史 Excel 已下载')
      } catch (e) {
        ElMessage.error(e?.message || '历史导出失败')
      } finally {
        this.historyExportingId = null
      }
    },
    async handleClearHistory() {
      ElMessage.warning('数据库历史暂不支持前端一键清空')
    },
    formatYield(value) {
      if (value === '' || value == null) return ''
      return `${value} %`
    },
    async handleFetch() {
      const orderNos = parseOrderNoLines(this.form.orderNos)
      if (!orderNos.length) {
        ElMessage.warning('请填写至少一个工单号')
        return
      }

      try {
        const job = await submitWorkOrderJob({
          pageType: 'webFetch2',
          orderNos
        })
        this.loading = true
        this.batchResults = []
        this.listRows = []
        this.progress = { done: 0, total: orderNos.length }
        this.loadingPhase = 'resolve'
        this.batchMeta = {
          currentBatch: 0,
          totalBatches: Number(job?.totalBatches || 0),
          currentBatchSize: 0,
          lastActiveAt: Date.now()
        }
        this.startPolling(job.jobId)
        ElMessage.success('后台任务已提交，关闭页面后服务端会继续执行')
      } catch (e) {
        ElMessage.error(e.message || '提交后台任务失败')
      }
    }
  }
}
</script>

<style scoped>
.web-fetch-page {
  max-width: 1280px;
  margin: 0 auto;
  padding: 24px 20px 40px;
}
.page-header { margin-bottom: 20px; }
.title { font-size: 22px; font-weight: 600; color: #1f2937; }
.live-status {
  margin-top: 10px;
  display: inline-flex;
  align-items: center;
  gap: 8px;
  color: #2563eb;
  font-size: 13px;
}
.live-dot {
  width: 8px;
  height: 8px;
  border-radius: 999px;
  background: #22c55e;
  box-shadow: 0 0 0 0 rgba(34, 197, 94, 0.55);
  animation: livePulse 1.4s infinite;
}
.hint { margin-top: 6px; font-size: 12px; color: #9ca3af; }
.form-actions {
  padding-left: 88px;
  display: flex;
  gap: 10px;
}
.output-card { margin-top: 16px; }
.history-card { margin-top: 16px; }
.history-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
}
.history-title { font-weight: 650; color: #2c2820; }
.history-empty { padding: 14px; text-align: center; color: #9a9286; }
.upload-list-meta { margin-bottom: 8px; color: #6b6458; font-size: 13px; }
.order-import-toolbar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
.file-hint {
  color: #9a9286;
  font-size: 12px;
}
.fetch-summary {
  margin: 16px 0 8px;
  font-size: 13px;
  color: #6b7280;
}
.page-url-link {
  color: #409eff;
  text-decoration: none;
  word-break: break-all;
}
.page-url-link:hover {
  text-decoration: underline;
}
.muted {
  color: #c0c4cc;
}
.history-card :deep(.history-row-failed) {
  --el-table-tr-bg-color: #fef2f2;
}
@keyframes livePulse {
  0% { box-shadow: 0 0 0 0 rgba(34, 197, 94, 0.55); }
  70% { box-shadow: 0 0 0 8px rgba(34, 197, 94, 0); }
  100% { box-shadow: 0 0 0 0 rgba(34, 197, 94, 0); }
}
</style>

