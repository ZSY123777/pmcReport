<template>
  <div class="ops-page">
    <header class="ops-header">
      <div class="ops-header__title">
        <h1>库存 / OPO 数据查询</h1>
        <p>每天同步 ZPPR041 · 含各工厂库存与 OPO</p>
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
        <div class="ops-panel__head">
          <h2>查询</h2>
          <span class="ops-panel__meta">按料号 / 工厂 / 库位筛选</span>
        </div>
        <div class="ops-panel__body">
          <el-form class="q-filters" @submit.prevent="search">
            <el-form-item label="料号">
              <el-input
                v-model="filters.materialNo"
                type="textarea"
                :rows="2"
                clearable
                placeholder="可粘贴多个料号，换行、逗号或空格分隔。单个料号按模糊匹配，多个按完整料号精确筛选"
              />
              <div v-if="parsedPnCount > 1" class="q-pn-hint">已识别 {{ parsedPnCount }} 个料号</div>
            </el-form-item>
            <div class="q-filters-row">
              <el-form-item label="工厂">
                <el-select v-model="filters.plant" clearable placeholder="全部工厂" style="width: 140px">
                  <el-option v-for="p in status.plants" :key="p" :label="p" :value="p" />
                </el-select>
              </el-form-item>
              <el-form-item label="库位">
                <el-input v-model="filters.storageLocation" clearable placeholder="库位" @keyup.enter="search" />
              </el-form-item>
              <el-form-item label="关键字">
                <el-input v-model="filters.keyword" clearable placeholder="描述 / 机种 / 库位描述" @keyup.enter="search" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="loading" @click="search">查询</el-button>
                <el-button :disabled="loading" @click="reset">重置</el-button>
                <el-button :loading="exporting" :disabled="loading" @click="exportRows">导出</el-button>
              </el-form-item>
            </div>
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
              <el-table-column prop="Plant" label="工厂" width="72" fixed align="center" header-align="center" />
              <el-table-column prop="MaterialNo" label="料号" width="120" fixed align="center" header-align="center" />
              <el-table-column prop="MaterialRev" label="版次" width="70" align="center" header-align="center" />
              <el-table-column prop="MaterialDesc" label="物料描述" min-width="180" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="ModelName" label="机种" width="120" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="StorageLocation" label="库位" width="90" align="center" header-align="center" />
              <el-table-column prop="StorageDesc" label="库位描述" min-width="120" show-overflow-tooltip align="center" header-align="center" />
              <el-table-column prop="StockQty" label="库存数量" width="100" align="center" header-align="center" />
              <el-table-column prop="StockTotal" label="库存汇总" width="100" align="center" header-align="center" />
              <el-table-column prop="PrPoInReview" label="审核中PR/PO" width="110" align="center" header-align="center" />
              <el-table-column prop="PoInExecution" label="执行中PO" width="100" align="center" header-align="center" />
              <el-table-column prop="OpoTotal" label="OPO汇总" width="100" align="center" header-align="center" />
              <el-table-column prop="RdOpr" label="RD OPR" width="90" align="center" header-align="center" />
              <el-table-column prop="MesQcStock" label="MES质检" width="90" align="center" header-align="center" />
              <el-table-column prop="LineSide" label="线边" width="80" align="center" header-align="center" />
              <el-table-column prop="Site" label="地点" width="90" align="center" header-align="center" />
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
  inventoryExport,
  inventoryQuery,
  inventoryStatus,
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
  name: 'MpStockOpoQueryHome',
  data() {
    return {
      backendOk: false,
      loading: false,
      exporting: false,
      error: '',
      status: { rows: 0, plants: [], lastSync: {} },
      filters: {
        materialNo: '',
        plant: '',
        storageLocation: '',
        keyword: '',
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
        plant: this.filters.plant,
        storageLocation: this.filters.storageLocation,
        keyword: this.filters.keyword,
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
        const res = await inventoryStatus()
        this.status = res.data?.data || { rows: 0, plants: [], lastSync: {} }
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
      this.filters.plant = ''
      this.filters.storageLocation = ''
      this.filters.keyword = ''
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
        const res = await inventoryQuery(this.queryPayload)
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
        const res = await inventoryExport(this.queryPayload)
        downloadBlob(res.data, datedExportName('库存OPO查询'))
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
.q-filters-row {
  display: flex;
  flex-wrap: wrap;
  gap: 0 12px;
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
