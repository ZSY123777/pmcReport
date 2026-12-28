<template>
  <div class="ops-page">
    <header class="ops-header">
      <div class="ops-header__title">
        <h1>物料主数据</h1>
        <p>每周一同步 ZMMR001 · 仅 1000 工厂</p>
      </div>
      <div class="ops-header__actions">
        <span class="ops-chip" :class="{ 'ops-chip--ok': backendOk }">
          <span class="ops-dot" />
          {{ backendOk ? '服务已连接' : '服务未启动' }}
        </span>
      </div>
    </header>

    <main class="ops-main ops-main--stack">
      <section class="ops-panel">
        <div class="ops-panel__body">
          <el-form class="q-filters" @submit.prevent="search">
            <div class="q-pn-row">
              <el-input
                v-model="filters.materialNo"
                type="textarea"
                :rows="2"
                clearable
                placeholder="粘贴料号，多个可用换行、逗号或空格分隔"
              />
              <div class="q-pn-actions">
                <el-button type="primary" :loading="loading" @click="search">查询</el-button>
                <el-button :disabled="loading" @click="reset">重置</el-button>
                <el-button :loading="exporting" :disabled="loading" @click="exportRows">导出</el-button>
              </div>
            </div>
            <div v-if="parsedPnCount > 1" class="q-pn-hint">已识别 {{ parsedPnCount }} 个料号</div>
          </el-form>

          <p v-if="error" class="q-error">{{ error }}</p>

          <div class="ops-table-wrap">
            <el-table
              :data="rows"
              size="small"
              border
              stripe
              v-loading="loading"
              height="100%"
              class="q-table"
              :header-cell-style="headerCellStyle"
              :cell-style="bodyCellStyle"
            >
              <el-table-column prop="MaterialNo" label="料号" width="120" fixed align="center" header-align="center" />
              <el-table-column prop="MaterialRev" label="版次" width="70" align="center" header-align="center" />
              <el-table-column prop="MaterialDesc" label="物料描述" min-width="180" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="MaterialGroup" label="物料组" width="90" align="center" header-align="center" />
              <el-table-column prop="PurchaseGroupDesc" label="采购组" min-width="110" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="MrpControllerName" label="MRP控制者" width="110" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="Manufacturer" label="制造商" min-width="120" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="BaseUnit" label="单位" width="70" align="center" header-align="center" />
              <el-table-column prop="MinOrderQty" label="最小订购" width="90" align="center" header-align="center" />
              <el-table-column prop="MinPackQty" label="最小包装" width="90" align="center" header-align="center" />
              <el-table-column prop="DeliveryDays" label="交货天数" width="90" align="center" header-align="center" />
              <el-table-column prop="ReceiptProcessDays" label="收货处理" width="90" align="center" header-align="center" />
              <el-table-column prop="LeadTimeDays" label="提前期" width="80" align="center" header-align="center" />
              <el-table-column prop="CategoryL1" label="品类1" width="100" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="CategoryL2" label="品类2" width="100" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="CategoryL3" label="品类3" width="100" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="MaterialAttrDesc" label="物料属性" width="100" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="AssemblyScrapRate" label="装配损耗" width="90" align="center" header-align="center" />
              <el-table-column prop="InHouseMake" label="自制" width="70" align="center" header-align="center" />
              <el-table-column prop="PlantStatus" label="工厂状态" width="90" align="center" header-align="center" />
              <el-table-column prop="PriceControl" label="价格控制" width="90" align="center" header-align="center" />
              <el-table-column prop="EvalScope" label="评估范围" width="90" align="center" header-align="center" />
              <el-table-column prop="CreateDate" label="创建日期" width="110" align="center" header-align="center" />
            </el-table>
          </div>

          <div class="q-pager">
            <el-pagination
              background
              layout="total, sizes, prev, pager, next"
              :total="total"
              :page-size="filters.size"
              :current-page="filters.page"
              :page-sizes="[50, 100, 200]"
              @current-change="onPage"
              @size-change="onSize"
            />
          </div>
        </div>
      </section>
    </main>
    <footer class="q-foot">
      <span>总行数 {{ Number(status.rows || 0).toLocaleString() }}</span>
      <span>最近更新时间 {{ lastSyncText }}</span>
    </footer>
  </div>
</template>

<script>
import {
  checkPvaHealth,
  datedExportName,
  downloadBlob,
  materialMasterExport,
  materialMasterQuery,
  materialMasterStatus,
  parseMaterialNos,
  readPvaError
} from '../api/pva'

function formatBeijingTime(value) {
  if (value == null || value === '') return '—'
  const d = value instanceof Date ? value : new Date(value)
  if (Number.isNaN(d.getTime())) return String(value)
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Shanghai',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
    hour12: false
  }).formatToParts(d)
  const get = (type) => (parts.find((p) => p.type === type) || {}).value || ''
  return `${get('year')}-${get('month')}-${get('day')} ${get('hour')}:${get('minute')}:${get('second')}`
}

export default {
  name: 'MpBasicDataHome',
  data() {
    return {
      backendOk: false,
      loading: false,
      exporting: false,
      error: '',
      status: { rows: 0, groups: [], lastSync: {} },
      filters: {
        materialNo: '',
        page: 1,
        size: 50
      },
      rows: [],
      total: 0
    }
  },
  computed: {
    headerCellStyle() {
      return { textAlign: 'center', background: '#2e74a8', color: '#fff', fontWeight: '600' }
    },
    bodyCellStyle() {
      return { textAlign: 'center' }
    },
    lastSyncText() {
      const t = this.status.lastSync && (this.status.lastSync.UploadTime || this.status.lastSync.uploadTime)
      return formatBeijingTime(t)
    },
    parsedPnCount() {
      return parseMaterialNos(this.filters.materialNo).length
    },
    queryPayload() {
      return {
        materialNo: this.filters.materialNo,
        page: this.filters.page,
        size: this.filters.size
      }
    }
  },
  async mounted() {
    await Promise.all([this.checkBackend(), this.loadStatus()])
    await this.loadRows()
  },
  methods: {
    async checkBackend() {
      try {
        await checkPvaHealth()
        this.backendOk = true
      } catch (e) {
        this.backendOk = false
      }
    },
    async loadStatus() {
      try {
        const res = await materialMasterStatus()
        this.status = res.data?.data || { rows: 0, groups: [], lastSync: {} }
      } catch (e) {
        this.error = readPvaError(e)
      }
    },
    search() {
      this.filters.page = 1
      this.loadRows()
    },
    reset() {
      this.filters.materialNo = ''
      this.filters.page = 1
      this.loadRows()
    },
    onPage(page) {
      this.filters.page = page
      this.loadRows()
    },
    onSize(size) {
      this.filters.size = size
      this.filters.page = 1
      this.loadRows()
    },
    async loadRows() {
      this.loading = true
      this.error = ''
      try {
        const res = await materialMasterQuery(this.queryPayload)
        const data = res.data?.data || {}
        this.rows = data.rows || []
        this.total = Number(data.total || 0)
      } catch (e) {
        this.rows = []
        this.total = 0
        this.error = readPvaError(e)
      } finally {
        this.loading = false
      }
    },
    async exportRows() {
      this.exporting = true
      this.error = ''
      try {
        const res = await materialMasterExport(this.queryPayload)
        downloadBlob(res.data, datedExportName('物料主数据查询'))
      } catch (e) {
        this.error = readPvaError(e)
      } finally {
        this.exporting = false
      }
    }
  }
}
</script>

<style scoped>
.ops-header__title h1 {
  color: #2e74a8;
}
.ops-main {
  flex: 1;
  min-height: 0;
}
.ops-panel {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.ops-panel__body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.ops-table-wrap {
  flex: 1;
  min-height: 280px;
}
.q-filters {
  margin-bottom: 12px;
}
.q-pn-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}
.q-pn-row .el-textarea,
.q-pn-row .el-input {
  flex: 1;
}
.q-pn-actions {
  display: flex;
  flex-shrink: 0;
  gap: 8px;
  padding-top: 2px;
}
.q-pn-hint {
  margin-top: 4px;
  color: var(--ops-text-muted);
  font-size: 12px;
}
.q-error {
  color: var(--ops-danger);
  margin: 0 0 8px;
}
.q-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.q-foot {
  display: flex;
  justify-content: flex-end;
  gap: 24px;
  margin-top: 8px;
  color: var(--ops-text-muted);
  font-size: 12px;
}
</style>
