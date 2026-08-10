<template>
  <div class="page">
    <header class="header">
      <h1>工单号 ↔ FormID</h1>
      <p>输入工单号，解析 OrderNo 与 FormID</p>
    </header>

    <el-card shadow="never">
      <el-form label-width="88px" @submit.prevent>
        <el-form-item label="Cookies">
          <el-input v-model="form.cookies" type="textarea" :rows="3" class="cookie-input" />
          <div class="hint">{{ cookieHint }}；仅查新工单号时需要</div>
        </el-form-item>

        <el-form-item label="工单号" required>
          <el-input v-model="form.orderNos" type="textarea" :rows="6" placeholder="每行一个工单号" />
          <div class="hint">共 {{ orderCount }} 个</div>
        </el-form-item>

        <div class="actions">
          <el-button type="primary" :loading="resolving" @click="handleResolve">
            {{ resolving ? '罗列中…' : '罗列' }}
          </el-button>
          <el-button :disabled="!displayRows.length" @click="handleCopyList">复制</el-button>
        </div>
      </el-form>

      <el-table
        v-if="displayRows.length"
        :data="displayRows"
        border
        stripe
        size="small"
        max-height="520"
        class="result-table"
      >
        <el-table-column type="index" label="#" width="48" align="center" />
        <el-table-column prop="orderNo" label="OrderNo" min-width="150" />
        <el-table-column prop="formId" label="FormID" width="100" align="center">
          <template #default="{ row }">{{ row.found ? row.formId : '—' }}</template>
        </el-table-column>
        <el-table-column label="来源" width="72" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.found && row.source === 'cache'" type="info" size="small">缓存</el-tag>
            <el-tag v-else-if="row.found" type="success" size="small">远端</el-tag>
            <el-tag v-else type="danger" size="small">×</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="pageUrl" label="URL" min-width="200" show-overflow-tooltip />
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
import { attachPageUrlsToMappings } from '../../webFetch/utils/workOrderExtract'
import { parseOrderNoLines, resolveOrderMappings } from '../../webFetch/utils/workOrderBatchFetch'

export default {
  name: 'WorkOrderFetchHome',
  data() {
    return {
      resolving: false,
      form: {
        cookies: COOKIE_FIELD_TEMPLATE,
        orderNos: ''
      },
      listRows: [],
      cookieHint: COOKIE_FILL_HINT
    }
  },
  computed: {
    orderCount() {
      return parseOrderNoLines(this.form.orderNos).length
    },
    displayRows() {
      return this.listRows || []
    },
    listText() {
      return this.displayRows
        .filter((r) => r.found)
        .map((r) => `${r.orderNo}\t${r.formId}\t${r.pageUrl}`)
        .join('\n')
    }
  },
  methods: {
    async handleResolve() {
      const orderNos = parseOrderNoLines(this.form.orderNos)
      if (!orderNos.length) {
        ElMessage.warning('请填写至少一个工单号')
        return
      }
      const cookies = isCookieIncomplete(this.form.cookies)
        ? ''
        : normalizeCookieInput(this.form.cookies)

      this.resolving = true
      try {
        const mappings = await resolveOrderMappings(orderNos, cookies)
        this.listRows = attachPageUrlsToMappings(mappings)
        const found = mappings.filter((m) => m.found).length
        ElMessage.success(`已罗列 ${found}/${orderNos.length} 条`)
      } catch (e) {
        ElMessage.error(e.message || '罗列失败')
      } finally {
        this.resolving = false
      }
    },
    async handleCopyList() {
      if (!this.listText) return
      try {
        await navigator.clipboard.writeText(this.listText)
        ElMessage.success('已复制')
      } catch {
        ElMessage.error('复制失败')
      }
    }
  }
}
</script>

<style scoped>
.page { max-width: 1100px; margin: 0 auto; padding: 24px 20px 40px; }
.header { margin-bottom: 20px; }
.header h1 { font-size: 22px; font-weight: 600; }
.header p { margin-top: 6px; color: #6b7280; font-size: 14px; }
.hint { margin-top: 6px; font-size: 12px; color: #9ca3af; }
.cookie-input :deep(textarea) { font-family: Consolas, monospace; font-size: 13px; }
.actions { padding-left: 88px; display: flex; gap: 10px; margin-bottom: 12px; }
.result-table { margin-top: 8px; }
</style>
