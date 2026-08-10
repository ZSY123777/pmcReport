<template>
  <div class="web-fetch-page">
    <header class="page-header">
      <h1 class="title">工单统计 · Pit Time / Outbound</h1>
    </header>

    <el-card shadow="never" class="input-card">
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="Cookies" required>
          <el-input v-model="form.cookies" type="textarea" :rows="3" class="cookie-input" />
          <div class="hint">{{ cookieHint }}</div>
        </el-form-item>

        <el-form-item label="工单号" required>
          <el-input
            v-model="form.orderNos"
            type="textarea"
            :rows="6"
            placeholder="每行一个工单号"
          />
          <div class="hint">共 {{ orderCount }} 个</div>
        </el-form-item>

        <div class="form-actions">
          <el-button type="primary" :loading="loading" @click="handleFetch">
            {{ loadingLabel }}
          </el-button>
          <el-button type="success" :disabled="!batchResults.length" @click="handleExport">
            导出 Excel
          </el-button>
        </div>
      </el-form>
    </el-card>

    <el-card v-if="hasOutput" shadow="never" class="output-card">
      <el-table
        v-if="displayRows.length"
        :data="displayRows"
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
        Pit Time / Outbound：成功 {{ successCount }}/{{ batchResults.length }}，共 {{ allRows.length }} 行
      </div>

      <el-table
        v-if="allRows.length"
        :data="allRows"
        border
        stripe
        size="small"
        max-height="480"
      >
        <el-table-column prop="orderNo" label="工单号" width="130" fixed />
        <el-table-column prop="process" label="Process" min-width="140" show-overflow-tooltip />
        <el-table-column prop="subProcess" label="Sub process" min-width="120" show-overflow-tooltip />
        <el-table-column prop="pitTime" label="Pit Time" width="110" align="center" />
        <el-table-column prop="outbound" label="Outbound" width="110" align="center" />
      </el-table>
    </el-card>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import {
  COOKIE_FIELD_TEMPLATE,
  COOKIE_FILL_HINT,
  isCookieIncomplete,
  normalizeCookieInput
} from '@/shared/cookieTemplate'
import {
  aggregateRows,
  fetchMultipleByMappings,
  parseOrderNoLines,
  resolveOrderMappings
} from '../utils/workOrderBatchFetch'
import { downloadWorkOrderExcel } from '../utils/workOrderExport'
import { attachPageUrlsToMappings } from '../utils/workOrderExtract'

export default {
  name: 'WebFetchHome',
  data() {
    return {
      loading: false,
      loadingPhase: '',
      form: {
        cookies: COOKIE_FIELD_TEMPLATE,
        orderNos: ''
      },
      listRows: [],
      batchResults: [],
      progress: { done: 0, total: 0 },
      cookieHint: COOKIE_FILL_HINT
    }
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
    }
  },
  methods: {
    async handleFetch() {
      const orderNos = parseOrderNoLines(this.form.orderNos)
      if (!orderNos.length) {
        ElMessage.warning('请填写至少一个工单号')
        return
      }
      if (isCookieIncomplete(this.form.cookies)) {
        ElMessage.warning('请填写 Cookies')
        return
      }

      const cookies = normalizeCookieInput(this.form.cookies)
      this.loading = true
      this.batchResults = []
      this.listRows = []
      this.progress = { done: 0, total: 0 }

      try {
        this.loadingPhase = 'resolve'
        const mappings = await resolveOrderMappings(orderNos, cookies)
        this.listRows = attachPageUrlsToMappings(mappings)

        const fetchable = this.listRows.filter((m) => m.found && m.formId != null)
        const notFound = mappings.filter((m) => !m.found).length
        if (!fetchable.length) {
          ElMessage.warning(notFound ? '所有工单号均未找到' : '没有可拉取的工单')
          return
        }

        this.loadingPhase = 'fetch'
        this.progress = { done: 0, total: fetchable.length }
        const results = await fetchMultipleByMappings(
          fetchable,
          { cookies, bootstrapSession: true, prcsAloneOverride: 'auto' },
          ({ index, total }) => {
            this.progress = { done: index, total }
          }
        )
        this.batchResults = results
        const ok = results.filter((r) => r.success).length
        ElMessage.success(`完成：解析 ${fetchable.length}/${orderNos.length}，拉取 ${ok}/${fetchable.length}`)
      } catch (e) {
        ElMessage.error(e.message || '批量拉取失败')
      } finally {
        this.loading = false
        this.loadingPhase = ''
      }
    },
    handleExport() {
      const stamp = new Date().toISOString().slice(0, 10)
      downloadWorkOrderExcel(`工单批量_PitTime_Outbound_${stamp}.xlsx`, this.batchResults)
      ElMessage.success('Excel 已下载')
    }
  }
}
</script>

<style scoped>
.web-fetch-page {
  max-width: 1100px;
  margin: 0 auto;
  padding: 24px 20px 40px;
}
.page-header { margin-bottom: 20px; }
.title { font-size: 22px; font-weight: 600; color: #1f2937; }
.hint { margin-top: 6px; font-size: 12px; color: #9ca3af; }
.cookie-input :deep(textarea) {
  font-family: Consolas, "Courier New", monospace;
  font-size: 13px;
}
.form-actions {
  padding-left: 88px;
  display: flex;
  gap: 10px;
}
.output-card { margin-top: 16px; }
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
</style>
