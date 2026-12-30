<template>
  <div class="ops-page">
    <header class="ops-header">
      <div class="ops-header__title">
        <h1>库存禁用</h1>
        <p>WMS 禁用导出（「WMS禁用合并」sheet）· 一人上传全量 · 可按料号在线查询并导出</p>
      </div>
      <div class="ops-header__actions">
        <span class="ops-chip" :class="{ 'ops-chip--ok': backendOk }">
          <span class="ops-dot" />
          {{ backendOk ? '服务已连接' : '服务未启动' }}
        </span>
      </div>
    </header>

    <main class="ops-main ops-main--stack">
      <section class="ops-panel ib-toolbar">
        <div class="ib-stats">
          <div class="ib-stat">
            <div class="ib-stat__num">{{ Number(status.globalRows || 0).toLocaleString() }}</div>
            <div class="ib-stat__label">当前禁用行数</div>
          </div>
          <div class="ib-stat">
            <div class="ib-stat__num ib-stat__num--sm">{{ lastUpload.time }}</div>
            <div class="ib-stat__label">最近更新</div>
          </div>
          <div class="ib-stat ib-stat--file">
            <div class="ib-stat__num ib-stat__num--sm">{{ originalAvailable ? original.fileName : '尚未留下原文件' }}</div>
            <div class="ib-stat__label">
              <template v-if="originalAvailable">
                {{ formatSize(original.size) }}
                <span v-if="original.savedAt"> · {{ original.savedAt }}</span>
              </template>
              <template v-else>上传一次后，其他人可在此下载原 Excel</template>
            </div>
          </div>
          <el-button
            v-if="originalAvailable"
            :loading="downloadingOriginal"
            @click="downloadOriginal"
          >下载原 Excel</el-button>
        </div>

        <div class="ib-gate">
          <FeishuUploadGate label="上传 WMS 禁用导出" block>
            <div class="ib-upload">
              <div
                class="ib-drop"
                :class="{ 'is-over': dragging, 'is-disabled': importing }"
                @dragover.prevent="dragging = true"
                @dragleave.prevent="dragging = false"
                @drop.prevent="onDrop"
                @click="$refs.fileInput.click()"
              >
                <span class="ib-drop__icon">⇪</span>
                <span class="ib-drop__text">
                  <template v-if="selectedFile">
                    已选择 <b>{{ selectedFile.name }}</b>
                    <span class="ib-drop__size">{{ formatSize(selectedFile.size) }}</span>
                  </template>
                  <template v-else>把「WMS禁用合并」xlsx 拖到这里，或点击选择</template>
                </span>
                <input
                  ref="fileInput"
                  type="file"
                  accept=".xlsx,.xls"
                  class="ib-drop__input"
                  :disabled="importing"
                  @change="onFileChange"
                />
              </div>
              <div class="ib-actions">
                <el-button
                  type="primary"
                  :loading="importing"
                  :disabled="!selectedFile"
                  @click="doUpload"
                >
                  {{ importing ? '替换中…' : '上传并全表替换' }}
                </el-button>
                <el-button :disabled="importing || !selectedFile" @click="clearFile">重选</el-button>
              </div>
            </div>
          </FeishuUploadGate>
        </div>
        <p class="ib-note">上传会覆盖上次全量。各人下次上传瓶颈表时，按本人 BOM 料号自动补齐。只读「WMS禁用合并」sheet，按表头名识别，列顺序无关。</p>
        <transition name="ib-fade">
          <div v-if="lastResult" class="ib-result ib-result--ok">
            <b>替换完成</b>{{ lastResult }}
          </div>
        </transition>
        <transition name="ib-fade">
          <div v-if="lastError" class="ib-result ib-result--err">
            <b>失败</b>{{ lastError }}
          </div>
        </transition>
      </section>

      <section class="ops-panel ib-query">
        <div class="ops-panel__head">
          <h2>在线查询</h2>
          <span class="ops-panel__meta">单个料号模糊匹配，多个料号精确筛选 · 导出当前结果</span>
        </div>
        <div class="ops-panel__body">
          <el-form class="ib-filters" @submit.prevent="search">
            <el-form-item label="料号" class="ib-filters__pn">
              <el-input
                v-model="filters.materialNo"
                type="textarea"
                :rows="2"
                clearable
                placeholder="可粘贴多个料号，换行、逗号或空格分隔"
              />
              <div v-if="parsedPnCount > 1" class="ib-pn-hint">已识别 {{ parsedPnCount }} 个料号</div>
            </el-form-item>
            <div class="ib-filters-row">
              <el-form-item label="工厂">
                <el-select v-model="filters.plant" clearable placeholder="全部工厂" style="width: 140px">
                  <el-option v-for="p in plants" :key="p" :label="p" :value="p" />
                </el-select>
              </el-form-item>
              <el-form-item label="库位">
                <el-input v-model="filters.storageLocation" clearable placeholder="库位" @keyup.enter="search" />
              </el-form-item>
              <el-form-item label="关键字">
                <el-input v-model="filters.keyword" clearable placeholder="描述 / 供应商 / 条码 / 批次" @keyup.enter="search" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="querying" @click="search">查询</el-button>
                <el-button :disabled="querying" @click="resetQuery">重置</el-button>
                <el-button :loading="exporting" :disabled="querying" @click="exportRows">导出</el-button>
              </el-form-item>
            </div>
          </el-form>
          <p v-if="queryError" class="ib-query-error">{{ queryError }}</p>
          <el-table
            :data="rows"
            size="small"
            border
            stripe
            v-loading="querying"
            height="420"
            :header-cell-style="headerCellStyle"
            :cell-style="bodyCellStyle"
          >
            <el-table-column prop="Plant" label="工厂" width="72" fixed align="center" header-align="center" />
            <el-table-column prop="MaterialNo" label="料号" width="120" fixed align="center" header-align="center" />
            <el-table-column prop="MaterialRev" label="版次" width="70" align="center" header-align="center" />
            <el-table-column prop="ShortDesc" label="短描述" min-width="160" show-overflow-tooltip align="center" header-align="center" />
            <el-table-column prop="StorageLocation" label="库位" width="90" align="center" header-align="center" />
            <el-table-column prop="Qty" label="数量" width="80" align="center" header-align="center" />
            <el-table-column prop="IsBlocked" label="是否禁用" width="90" align="center" header-align="center" />
            <el-table-column prop="Barcode" label="条码" min-width="120" show-overflow-tooltip align="center" header-align="center" />
            <el-table-column prop="BatchNo" label="批次" width="110" show-overflow-tooltip align="center" header-align="center" />
            <el-table-column prop="VendorName" label="供应商" min-width="120" show-overflow-tooltip align="center" header-align="center" />
            <el-table-column prop="OriginalFactoryName" label="原厂" min-width="110" show-overflow-tooltip align="center" header-align="center" />
            <el-table-column prop="MfrPn" label="制造商料号" min-width="120" show-overflow-tooltip align="center" header-align="center" />
            <el-table-column prop="StockInTime" label="入库时间" width="150" align="center" header-align="center" />
            <el-table-column prop="ValidityDate" label="有效期" width="110" align="center" header-align="center" />
          </el-table>
          <div class="ib-pager">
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

      <section class="ops-panel">
        <div class="ops-panel__head">
          <h2>最近上传</h2>
          <el-button text type="primary" size="small" :loading="loadingStatus" @click="loadStatus">刷新</el-button>
        </div>
        <div class="ops-panel__body ib-history">
          <el-table v-if="status.history.length" :data="status.history" size="small" border>
            <el-table-column label="上传时间" width="200">
              <template #default="{ row }">{{ formatBeijingTime(row.UploadTime) }}</template>
            </el-table-column>
            <el-table-column prop="ImportedRows" label="行数" width="140" align="right" />
            <el-table-column prop="SheetName" label="来源" />
          </el-table>
          <p v-else class="ib-empty">还没有上传记录。上传一次后这里会显示历史。</p>
        </div>
      </section>
    </main>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import {
  checkPvaHealth,
  datedExportName,
  downloadBlob,
  inventoryBlockExport,
  inventoryBlockOriginal,
  inventoryBlockQuery,
  inventoryBlockStatus,
  parseMaterialNos,
  readPvaError,
  uploadInventoryBlock
} from '../api/pva'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../../utils/feishuInAppBrowser'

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
  name: 'PvaInventoryBlockUploadHome',
  components: { FeishuUploadGate },
  data() {
    return {
      backendOk: false,
      selectedFile: null,
      dragging: false,
      importing: false,
      loadingStatus: false,
      lastResult: '',
      lastError: '',
      status: { globalRows: 0, history: [], original: { available: false } },
      downloadingOriginal: false,
      querying: false,
      exporting: false,
      queryError: '',
      plants: [],
      rows: [],
      total: 0,
      filters: {
        materialNo: '',
        plant: '',
        storageLocation: '',
        keyword: '',
        page: 1,
        size: 50
      }
    }
  },
  computed: {
    headerCellStyle() {
      return { textAlign: 'center', background: '#2e74a8', color: '#fff', fontWeight: '600' }
    },
    bodyCellStyle() {
      return { textAlign: 'center' }
    },
    original() {
      return this.status.original || { available: false }
    },
    originalAvailable() {
      return !!this.original.available
    },
    lastUpload() {
      const first = this.status.history[0] || {}
      return { rows: first.ImportedRows, time: formatBeijingTime(first.UploadTime) }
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
      this.loadingStatus = true
      try {
        const res = await inventoryBlockStatus()
        this.status = res.data?.data || { globalRows: 0, history: [], original: { available: false } }
      } catch (e) {
        /* 静默：状态面板失败不打扰上传 */
      } finally {
        this.loadingStatus = false
      }
    },
    onFileChange(e) {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      const file = e.target?.files?.[0]
      if (file) {
        this.selectedFile = file
        this.lastResult = ''
        this.lastError = ''
      }
    },
    onDrop(e) {
      this.dragging = false
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      if (this.importing) return
      const file = e.dataTransfer?.files?.[0]
      if (file && /\.xlsx?$/i.test(file.name)) {
        this.selectedFile = file
        this.lastResult = ''
        this.lastError = ''
      } else if (file) {
        ElMessage.warning('请选择 .xlsx / .xls 文件')
      }
    },
    clearFile() {
      this.selectedFile = null
      if (this.$refs.fileInput) this.$refs.fileInput.value = ''
    },
    async doUpload() {
      if (isFeishuInAppBrowser()) {
        await feishuRedirectUploadToSystemBrowser()
        return
      }
      if (!this.selectedFile || this.importing) return
      this.importing = true
      this.lastError = ''
      this.lastResult = ''
      try {
        const res = await uploadInventoryBlock(this.selectedFile)
        const data = res.data?.data || {}
        const missing = data.missingColumns ? `；未识别列：${data.missingColumns}` : ''
        this.lastResult = `${Number(data.rows || 0).toLocaleString()} 行已全表替换${missing}。各人下次上传瓶颈表时自动按 BOM 料号补齐。`
        ElMessage.success('库存禁用已全表替换')
        this.clearFile()
        await this.loadStatus()
        await this.loadRows()
      } catch (e) {
        this.lastError = readPvaError(e)
      } finally {
        this.importing = false
      }
    },
    async downloadOriginal() {
      this.downloadingOriginal = true
      try {
        const res = await inventoryBlockOriginal()
        downloadBlob(res.data, this.original.fileName || '库存禁用原表.xlsx')
      } catch (e) {
        ElMessage.error(readPvaError(e))
      } finally {
        this.downloadingOriginal = false
      }
    },
    search() {
      this.filters.page = 1
      this.loadRows()
    },
    resetQuery() {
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
      this.querying = true
      this.queryError = ''
      try {
        const res = await inventoryBlockQuery(this.queryPayload)
        const data = res.data?.data || {}
        this.rows = data.rows || []
        this.total = Number(data.total || 0)
        if (Array.isArray(data.plants)) this.plants = data.plants
      } catch (e) {
        this.rows = []
        this.total = 0
        this.queryError = readPvaError(e)
      } finally {
        this.querying = false
      }
    },
    async exportRows() {
      this.exporting = true
      this.queryError = ''
      try {
        const res = await inventoryBlockExport(this.queryPayload)
        downloadBlob(res.data, datedExportName('库存禁用查询'))
      } catch (e) {
        this.queryError = readPvaError(e)
      } finally {
        this.exporting = false
      }
    },
    formatSize(bytes) {
      if (!bytes) return ''
      return bytes > 1024 * 1024
        ? `${(bytes / 1024 / 1024).toFixed(1)} MB`
        : `${Math.max(1, Math.round(bytes / 1024))} KB`
    }
  }
}
</script>

<style scoped>
.ops-header__title h1 {
  color: #2e74a8;
}

.ops-panel__meta {
  font-size: 12px;
  color: var(--ops-text-muted);
}

.ib-toolbar {
  padding: 14px 16px 12px;
}

.ib-stats {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 16px 28px;
  margin-bottom: 12px;
}

.ib-stat__num {
  font-size: 22px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  color: var(--ops-text);
  line-height: 1.2;
}

.ib-stat__num--sm {
  font-size: 14px;
  font-weight: 600;
  max-width: 360px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ib-stat__label {
  margin-top: 2px;
  font-size: 12px;
  color: var(--ops-text-muted);
}

.ib-stat--file {
  min-width: 0;
  flex: 1;
}

.ib-gate :deep(.feishu-upload-gate.is-block) {
  display: block;
  width: 100%;
}

.ib-upload {
  display: flex;
  flex-wrap: wrap;
  align-items: stretch;
  gap: 8px;
}

.ib-drop {
  position: relative;
  flex: 1 1 280px;
  display: flex;
  align-items: center;
  gap: 10px;
  min-height: 40px;
  border: 1px dashed var(--ops-border);
  border-radius: var(--ops-radius-sm);
  background: #f7f9fc;
  padding: 8px 12px;
  cursor: pointer;
}

.ib-drop:hover,
.ib-drop.is-over {
  border-color: var(--ops-primary);
  background: var(--ops-primary-soft);
}

.ib-drop.is-disabled {
  opacity: 0.6;
  pointer-events: none;
}

.ib-drop__icon {
  flex-shrink: 0;
  color: var(--ops-primary);
  font-size: 16px;
  line-height: 1;
}

.ib-drop__text {
  min-width: 0;
  font-size: 13px;
  color: var(--ops-text);
}

.ib-drop__text b {
  font-weight: 600;
}

.ib-drop__size {
  margin-left: 8px;
  font-size: 12px;
  color: var(--ops-text-muted);
}

.ib-drop__input {
  position: absolute;
  inset: 0;
  opacity: 0;
  cursor: pointer;
}

.ib-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.ib-note {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--ops-text-muted);
}

.ib-result {
  margin-top: 10px;
  padding: 8px 12px;
  border-radius: var(--ops-radius-sm);
  font-size: 13px;
  line-height: 1.5;
}

.ib-result b {
  margin-right: 8px;
  font-weight: 600;
}

.ib-result--ok {
  background: var(--ops-success-soft);
  color: var(--ops-success);
  border: 1px solid rgba(31, 122, 77, 0.25);
}

.ib-result--err {
  background: var(--ops-danger-soft);
  color: var(--ops-danger);
  border: 1px solid rgba(192, 57, 43, 0.25);
}

.ib-fade-enter-active {
  transition: opacity 0.18s ease;
}

.ib-fade-enter-from {
  opacity: 0;
}

.ib-empty {
  font-size: 13px;
  color: var(--ops-text-muted);
  margin: 0;
}

.ib-filters {
  margin-bottom: 12px;
}

.ib-filters__pn {
  margin-bottom: 8px;
}

.ib-filters-row {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  gap: 0 12px;
}

.ib-pn-hint {
  margin-top: 4px;
  color: var(--ops-text-muted);
  font-size: 12px;
}

.ib-query-error {
  color: var(--ops-danger);
  margin: 0 0 8px;
}

.ib-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}

@media (max-width: 720px) {
  .ib-actions {
    width: 100%;
  }
}
</style>
