<template>
  <MrpPageChrome
    title="BOM 维护"
    crumb="基础参数"
    :desc="pageDesc"
    :backend-ok="backendOk"
  >
    <template #header-extra>
      <div class="bom-scope">
        <button
          type="button"
          class="bom-scope__btn"
          :class="{ 'is-active': viewScope === 'self' }"
          :disabled="loading"
          @click="switchScope('self')"
        >
          我的 BOM
        </button>
        <button
          type="button"
          class="bom-scope__btn"
          :class="{ 'is-active': viewScope === 'all' }"
          :disabled="loading"
          @click="switchScope('all')"
        >
          全部 BOM
        </button>
      </div>
      <span class="bom-scope__who" :title="scopeLabel">{{ scopeLabel }}</span>
    </template>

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
    </template>

    <template v-if="ready && viewScope === 'all'" #filters>
      <div class="wb-filter__row" @keydown.enter.prevent>
        <div class="wb-field wb-field--grow">
          <label>机种</label>
          <el-input v-model="bomFilter.modelName" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--grow">
          <label>项目代码</label>
          <el-input v-model="bomFilter.projectCode" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--mat">
          <label>BOM 料号</label>
          <el-input v-model="bomFilter.bomMaterialNo" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--proj">
          <label>维护人</label>
          <el-input v-model="bomFilter.maintainUser" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <span class="wb-filter__spacer" />
        <div class="wb-filter__actions">
          <el-button @click="resetBomFilters">重置</el-button>
          <button type="button" class="wb-link" @click="moreFiltersOpen = !moreFiltersOpen">
            {{ moreFiltersOpen ? '收起' : '更多筛选' }}
          </button>
        </div>
      </div>
      <div v-show="moreFiltersOpen" class="wb-filter__more">
        <div class="wb-field wb-field--name">
          <label>项目组</label>
          <el-input v-model="bomFilter.projectGroup" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--made">
          <label>物料类型</label>
          <el-input v-model="bomFilter.materialType" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--grow">
          <label>制程/PCBA</label>
          <el-input v-model="bomFilter.processOrPcba" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--mat">
          <label>Top PN</label>
          <el-input v-model="bomFilter.topPn" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
        <div class="wb-field wb-field--mat">
          <label>Parent PN</label>
          <el-input v-model="bomFilter.parentPn" clearable placeholder="模糊" style="flex: 1; min-width: 0" />
        </div>
      </div>
    </template>

    <template v-if="ready && viewScope === 'all'" #kpis>
      <div class="wb-stat">
        <span class="wb-stat__k">BOM 行数</span>
        <span class="wb-stat__v">{{ rows.length }}<span class="wb-stat__suffix">全表</span></span>
      </div>
      <div class="wb-stat">
        <span class="wb-stat__k">当前匹配</span>
        <span class="wb-stat__v">{{ filteredAllCount }}<span class="wb-stat__suffix">筛选后</span></span>
      </div>
      <div class="wb-stat">
        <span class="wb-stat__k">本页机种</span>
        <span class="wb-stat__v">{{ pageModelCount }}<span class="wb-stat__suffix">去重</span></span>
      </div>
      <div class="wb-stat">
        <span class="wb-stat__k">本页项目</span>
        <span class="wb-stat__v">{{ pageProjectCount }}<span class="wb-stat__suffix">去重</span></span>
      </div>
    </template>

    <template v-if="ready" #table-bar>
      <div class="wb-card__title">
        <h2>{{ viewScope === 'all' ? '全部 BOM' : '我的 BOM' }}</h2>
        <span class="wb-card__count">
          <template v-if="viewScope === 'all'">
            共 {{ filteredAllCount }} 条
            <template v-if="versionNo"> · 版本 {{ versionNo }}</template>
          </template>
          <template v-else>
            {{ rows.length }} 行
            <template v-if="versionNo"> · 版本 {{ versionNo }}</template>
            <template v-if="dirty"> · <span class="bom-dirty">未保存</span></template>
          </template>
        </span>
      </div>
      <div class="wb-card__tools">
        <el-input
          v-if="viewScope === 'all'"
          v-model="bomGlobalKw"
          clearable
          placeholder="整表快速搜索"
          size="small"
          style="width: 190px"
          :prefix-icon="SearchIcon"
        />
        <el-button size="small" :loading="loading" @click="reload">刷新</el-button>
        <template v-if="viewScope === 'self'">
          <el-button size="small" type="primary" :loading="saving" @click="submit">提交保存</el-button>
          <el-button size="small" @click="addRows">插入空行</el-button>
          <FeishuUploadGate label="导入 Excel" type="default" size="small">
            <el-button size="small" :loading="importing" @click="pickImportFile">导入 Excel</el-button>
          </FeishuUploadGate>
        </template>
        <el-button
          size="small"
          type="primary"
          :icon="DownloadIcon"
          :loading="exporting"
          :disabled="viewScope === 'all' ? !filteredAllCount : !rows.length"
          @click="exportExcel"
        >
          导出 Excel
        </el-button>
      </div>
    </template>

    <MrpBomReadonlyGrid
      v-if="ready && viewScope === 'all'"
      ref="allGrid"
      :columns="columns"
      :rows="rows"
      :loading="loading"
      :global-kw="bomGlobalKw"
      :col-filters="bomFilter"
      :page="bomPage"
      :page-size="bomPageSize"
    />

    <div v-else-if="ready && viewScope === 'self'" class="bom-sheet-host">
      <input
        ref="importInput"
        type="file"
        accept=".xlsx,.xls"
        class="mp-file-input"
        @change="onImportFileChange"
      />
      <MpUniverSheet ref="sheet" :model="model" :data-epoch="dataEpoch" @change="onSheetChange" />
    </div>

    <template v-if="ready && viewScope === 'all'" #footer>
      <span class="wb-card__foot-hint">导出当前筛选结果 · 只读不可导入</span>
      <el-pagination
        v-model:current-page="bomPage"
        v-model:page-size="bomPageSize"
        background
        small
        layout="total, sizes, prev, pager, next, jumper"
        :total="filteredAllCount"
        :page-sizes="[50, 100, 200, 500]"
        @size-change="bomPage = 1"
      />
    </template>
  </MrpPageChrome>
</template>

<script>
import { Search, Download } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import MrpPageChrome from '../../pvaMrpShared/MrpPageChrome.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../../utils/feishuInAppBrowser'
import MpUniverSheet from '../../pvaMpShared/MpUniverSheet.vue'
import MrpBomReadonlyGrid from '../../pvaMrpShared/MrpBomReadonlyGrid.vue'
import '../../pvaMrpShared/mrpWorkbench.css'
import { filterBomRows } from '../../pvaMrpShared/bomReadonlyFilters'
import { loadMrpBomRows, readMrpBomError, saveMrpBomRows, getMrpBomVersionNo, importMrpBomExcel } from '../../pvaMrpShared/mrpBomApi'
import { exportBomExcel, parseBomExcel } from '../../pvaMpShared/mpBomExcel'
import { loadMcScope } from '../../pvaShared/mc'

const SHEET_ID = 'mp-bom'
const META_KEYS = new Set(['maintainUser', 'uploadTime', 'rowNo'])
/** 导出 Excel 不包含元数据列 */
const EXPORT_OMIT_KEYS = new Set(['versionNo', 'maintainUser', 'uploadTime', 'rowNo'])

export default {
  name: 'MpBomMaintainHome',
  components: { MrpPageChrome, MpUniverSheet, MrpBomReadonlyGrid, FeishuUploadGate },
  data() {
    return {
      SearchIcon: Search,
      DownloadIcon: Download,
      backendOk: false,
      scopeLabel: '加载中…',
      viewScope: 'self',
      loading: false,
      saving: false,
      exporting: false,
      importing: false,
      dirty: false,
      ready: false,
      lastError: '',
      dataEpoch: 0,
      versionNo: '',
      columns: [],
      rows: [],
      bomGlobalKw: '',
      bomFilter: {},
      bomPage: 1,
      bomPageSize: 100,
      moreFiltersOpen: false
    }
  },
  computed: {
    pageDesc() {
      return this.viewScope === 'all'
        ? '全库只读浏览；支持筛选与导出，不可在线导入。'
        : '按项目清单 MC/PC 维护；提交时按「机种 + 项目代码」覆盖库内对应行。'
    },
    model() {
      return {
        sheetId: SHEET_ID,
        sheetName: 'BOM维护',
        workbookId: 'mp-bom-wb',
        workbookName: 'BOM维护',
        columns: this.columns,
        rows: this.rows,
        periods: [],
        columnWidthProfile: 'bom',
        groupBy: ['modelName', 'projectCode']
      }
    },
    filteredAllRows() {
      return filterBomRows(this.rows, this.columns, this.bomGlobalKw, this.bomFilter)
    },
    filteredAllCount() {
      return this.filteredAllRows.length
    },
    pageSliceRows() {
      const start = (this.bomPage - 1) * this.bomPageSize
      return this.filteredAllRows.slice(start, start + this.bomPageSize)
    },
    pageModelCount() {
      return distinctField(this.pageSliceRows, 'modelName')
    },
    pageProjectCount() {
      return distinctField(this.pageSliceRows, 'projectCode')
    }
  },
  watch: {
    bomGlobalKw() {
      this.bomPage = 1
    },
    bomFilter: {
      deep: true,
      handler() {
        this.bomPage = 1
      }
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    resetBomFilters() {
      this.bomGlobalKw = ''
      this.bomFilter = {}
      this.bomPage = 1
    },
    async bootstrap() {
      const scope = await loadMcScope()
      this.scopeLabel = scope.label
      try {
        const v = await getMrpBomVersionNo()
        this.versionNo = v?.versionNo || ''
      } catch (e) {
        this.versionNo = ''
      }
      await this.reload()
    },
    onSheetChange() {
      if (this.viewScope === 'self') this.dirty = true
    },
    async switchScope(next) {
      if (next === this.viewScope) return
      const prev = this.viewScope
      this.viewScope = next
      if (this.dirty && prev === 'self') {
        try {
          await ElMessageBox.confirm('切换将丢弃未提交修改，继续？', '提示', { type: 'warning' })
        } catch (e) {
          this.viewScope = prev
          return
        }
      }
      this.resetBomFilters()
      this.moreFiltersOpen = false
      await this.reload()
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await loadMrpBomRows({ scope: this.viewScope })
        this.columns = data?.columns || []
        this.rows = data?.rows || []
        this.dataEpoch += 1
        this.ready = true
        this.dirty = false
        this.backendOk = true
        this.bomPage = 1
      } catch (e) {
        this.lastError = readMrpBomError(e)
        this.backendOk = false
        this.ready = false
      } finally {
        this.loading = false
      }
    },
    /** Univer 读表：空数组时回退 readRowsAt / 内存 rows（避免 [] 被当成有效结果） */
    readSheetRows() {
      const sheet = this.$refs.sheet
      if (!sheet) return null
      const scanned = sheet.readRows?.()
      if (Array.isArray(scanned) && scanned.length) return scanned
      const n = (this.rows || []).length
      if (n > 0 && sheet.readRowsAt) {
        const at = sheet.readRowsAt(n)
        if (Array.isArray(at) && at.length) {
          const nonBlank = at.filter((row) =>
            Object.keys(row || {}).some((k) => String(row[k] ?? '').trim() !== '')
          )
          if (nonBlank.length) return nonBlank
        }
      }
      return null
    },
    addRows() {
      const current = this.readSheetRows() || this.rows
      const blank = () => {
        const row = {}
        for (const c of this.columns) row[c.key] = ''
        return row
      }
      this.rows = [...current, ...Array.from({ length: 5 }, blank)]
      this.dataEpoch += 1
      this.dirty = true
    },
    snapshotRows() {
      if (this.viewScope === 'all') {
        const fromGrid = this.$refs.allGrid?.getExportRows?.()
        if (Array.isArray(fromGrid) && fromGrid.length) return fromGrid
        return this.rows || []
      }
      return this.readSheetRows() || this.rows || []
    },
    rowsForSave(raw) {
      return (raw || []).map((row) => {
        const out = {}
        for (const c of this.columns) {
          if (META_KEYS.has(c.key)) continue
          out[c.key] = row?.[c.key]
        }
        return out
      })
    },
    async exportExcel() {
      if (this.exporting || this.loading) return
      this.exporting = true
      this.lastError = ''
      try {
        let data = this.snapshotRows()
        if (this.viewScope === 'self') data = this.rowsForSave(data)
        if (!data.length) {
          this.lastError = '没有可导出的数据'
          return
        }
        const exportCols = this.columns.filter((c) => !EXPORT_OMIT_KEYS.has(c.key))
        const res = await exportBomExcel({
          rows: data,
          columns: exportCols
        })
        ElMessage.success(`已导出 ${res.rows} 行`)
      } catch (e) {
        this.lastError = `导出失败：${e?.message || e}`
      } finally {
        this.exporting = false
      }
    },
    pickImportFile() {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      this.lastError = ''
      const el = this.$refs.importInput
      if (!el) return
      el.value = ''
      el.click()
    },
    shouldImportOnServer(file) {
      if (file?.size >= 200 * 1024) return true
      return /RD物料|总需求|整包/i.test(String(file?.name || ''))
    },
    async onImportFileChange(evt) {
      const file = evt?.target?.files?.[0]
      if (!file || this.importing) return
      this.importing = true
      this.lastError = ''
      try {
        const server = this.shouldImportOnServer(file)
        let parsed
        if (server) {
          parsed = await importMrpBomExcel(file, { preview: true })
        } else {
          parsed = parseBomExcel(await file.arrayBuffer())
        }
        await ElMessageBox.confirm(`确认导入并提交？约 ${parsed.rows?.length ?? parsed.rowCount ?? 0} 行`, '导入')
        this.saving = true
        const res = server
          ? await importMrpBomExcel(file, { preview: false })
          : await saveMrpBomRows(parseBomExcel(await file.arrayBuffer()).rows)
        if (res?.versionNo) this.versionNo = res.versionNo
        ElMessage.success('导入完成')
        this.dirty = false
        await this.reload()
      } catch (e) {
        if (String(e).indexOf('cancel') < 0) this.lastError = readMrpBomError(e)
      } finally {
        this.saving = false
        this.importing = false
        if (evt?.target) evt.target.value = ''
      }
    },
    async submit() {
      const current = this.rowsForSave(this.readSheetRows() || this.rows)
      try {
        await ElMessageBox.confirm('按「机种 + 项目代码」替换库内行，确定？', '提交')
      } catch (e) {
        return
      }
      this.saving = true
      try {
        const res = await saveMrpBomRows(current)
        ElMessage.success(`已提交 ${res?.rows ?? 0} 行`)
        if (res?.versionNo) this.versionNo = res.versionNo
        this.dirty = false
        await this.reload()
      } catch (e) {
        this.lastError = readMrpBomError(e)
      } finally {
        this.saving = false
      }
    }
  }
}

function distinctField(rows, key) {
  const set = new Set()
  for (const row of rows || []) {
    const v = String(row?.[key] ?? '').trim()
    if (v) set.add(v)
  }
  return set.size
}
</script>

<style scoped>
.bom-scope {
  display: inline-flex;
  align-items: center;
  gap: 0;
  padding: 2px;
  background: var(--wb-line, #e9edf3);
  border-radius: var(--wb-radius-sm, 6px);
}

.bom-scope__btn {
  border: 0;
  margin: 0;
  padding: 5px 14px;
  font-size: 12px;
  font-weight: 500;
  color: var(--wb-text-2, #778397);
  background: transparent;
  border-radius: 4px;
  cursor: pointer;
}

.bom-scope__btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.bom-scope__btn.is-active {
  color: var(--wb-text, #202939);
  background: #fff;
  box-shadow: 0 1px 2px rgba(32, 41, 57, 0.08);
}

.bom-scope__who {
  max-width: 160px;
  font-size: 12px;
  color: var(--wb-text-2, #778397);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.bom-sheet-host {
  width: 100%;
  flex: 1;
  min-height: calc(100vh - 280px);
  display: flex;
  flex-direction: column;
}

.bom-dirty {
  color: var(--wb-warn, #e6a23c);
}

.mp-file-input {
  display: none;
}
</style>