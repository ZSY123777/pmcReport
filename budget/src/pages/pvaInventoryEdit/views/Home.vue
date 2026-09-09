<template>
  <div class="inv-page">
    <div
      class="inv-shell"
      v-loading="pageBusy"
      :element-loading-text="busyText"
      element-loading-background="rgba(255, 255, 255, 0.72)"
    >
      <header class="inv-header">
        <div>
          <h1>项目价值分析 · SAP 库存明细</h1>
          <p>
            在线维护或导出 Excel：仅可改黄色列；<strong>仅当月 VersionNo 可编辑</strong>，上月及更早版本只读。
            「提交改动」只上传有改动的行；「全部提交」也只上传有改动的黄色列，但会把本 MC 全部库存写入提交人/时间并标为已更新（Y）。
          </p>
        </div>
        <div class="toolbar">
          <el-tag effect="plain" size="small">{{ mcScope }}</el-tag>
          <el-select
            v-model="versionNo"
            filterable
            size="small"
            class="ver"
            placeholder="VersionNo"
            :disabled="pageBusy"
            @change="load"
          >
            <el-option v-for="v in versionOptions" :key="v" :label="v" :value="v" />
          </el-select>
          <el-input
            v-model="keyword"
            clearable
            size="small"
            placeholder="搜索物料号 / 项目 / 仓库"
            class="search"
            :disabled="pageBusy"
          />
          <el-button type="primary" size="small" :loading="loading" :disabled="pageBusy && !loading" @click="load">
            刷新
          </el-button>
          <el-button
            size="small"
            type="primary"
            plain
            :loading="exporting"
            :disabled="!rows.length || (pageBusy && !exporting)"
            @click="exportExcel"
          >
            导出 Excel
          </el-button>
          <el-upload
            v-if="effectiveCanEdit"
            :show-file-list="false"
            accept=".xlsx,.xlsm,.xls"
            :auto-upload="false"
            :disabled="pageBusy"
            :on-change="onImportPick"
          >
            <el-button size="small" type="warning" :loading="importing" :disabled="pageBusy && !importing">
              Excel 导入
            </el-button>
          </el-upload>
          <el-button
            v-if="effectiveCanEdit"
            size="small"
            type="success"
            :loading="markingAll"
            :disabled="!rows.length || (pageBusy && !markingAll)"
            @click="markAll"
          >
            全部提交
          </el-button>
        </div>
      </header>
      <p v-if="error" class="inv-error">{{ error }}</p>
      <p class="inv-meta">
        {{ visibleRows.length }} / {{ filteredRows.length }} 条（共 {{ rows.length }}）
        <span v-if="dirtyCount"> · {{ dirtyCount }} 行未保存</span>
        · {{ effectiveCanEdit ? '黄色列可编辑' : versionEditable ? '当前账号只读' : '历史版本只读' }}
        · 仅可改黄色列；Excel 导入仅 UPDATE 已有行，禁止新增行或改非黄色列
        <span v-if="!versionEditable"> · 仅 {{ currentMonthVersion }} 可修改/提交</span>
        <span v-if="foreignSubmitCount"> · <span class="foreign-hint">{{ foreignSubmitCount }} 行他人改到本 MC（橙底置顶）</span></span>
        · VersionNo {{ versionNo || '—' }}
      </p>
      <p v-if="lastImport" class="inv-import-result">
        最近导入：匹配 {{ lastImport.matched }} 行，更新 {{ lastImport.updated }} 行，跳过 {{ lastImport.skipped }} 行
      </p>
      <div v-loading="loading && !pageBusy" class="inv-grid-wrap">
        <table class="inv-grid">
          <thead>
            <tr>
              <th
                v-for="col in displayColumns"
                :key="col.field"
                :class="['th-' + col.field, { sticky: isStickyCol(col.field), editable: col.editable }]"
              >
                {{ col.label }}
              </th>
              <th class="th-act sticky-right" v-if="effectiveCanEdit">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="row in visibleRows"
              :key="row._key"
              :class="{ 'is-dirty': row._dirty, 'is-foreign-submit': row.foreignSubmit }"
            >
              <td
                v-for="col in displayColumns"
                :key="col.field"
                :class="['td-' + col.field, { sticky: isStickyCol(col.field), editable: col.editable }]"
                @click="col.editable && beginEdit(row, col)"
              >
                <input
                  v-if="isEditing(row, col)"
                  ref="editInput"
                  class="cell-input"
                  :value="row[col.field] == null ? '' : row[col.field]"
                  @input="onEditInput(row, col, $event)"
                  @blur="endEdit"
                  @keydown.enter.prevent="endEdit"
                  @click.stop
                />
                <span v-else class="cell-text">{{ formatCell(row[col.field], col.field) }}</span>
              </td>
              <td class="td-act sticky-right" v-if="effectiveCanEdit">
                <button type="button" class="save-btn" :disabled="!row._dirty || row._saving" @click="save(row)">
                  {{ row._saving ? '…' : '保存' }}
                </button>
              </td>
            </tr>
            <tr v-if="!visibleRows.length && !loading">
              <td class="empty" :colspan="displayColumns.length + (effectiveCanEdit ? 1 : 0)">暂无数据</td>
            </tr>
          </tbody>
        </table>
      </div>
      <div v-if="filteredRows.length > pageSize" class="inv-pager">
        <el-pagination
          background
          layout="prev, pager, next, total"
          :total="filteredRows.length"
          :page-size="pageSize"
          :current-page="page"
          @current-change="(p) => { page = p }"
        />
      </div>
    </div>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  exportInventoryEdit,
  getPvaStats,
  importInventoryEdit,
  listInventoryEdit,
  markAllInventoryEdit,
  saveInventoryEdit
} from '../api/pva'
import { currentMc, loadMcScope } from '../../pvaShared/mc'
import { collectVersionOptions, currentMonthVersion, isEditableInventoryVersion } from '../../pvaShared/versions'
import { filenameFromResponse, inventoryXlsmFallbackName, inventoryXlsxFallbackName } from '../../pvaShared/download'

function currentVersion() {
  const now = new Date()
  now.setDate(1)
  now.setMonth(now.getMonth() - 1)
  return `${now.getFullYear()}${String(now.getMonth() + 1).padStart(2, '0')}`
}

export default {
  name: 'PvaInventoryEditHome',
  data() {
    return {
      loading: false,
      exporting: false,
      importing: false,
      markingAll: false,
      error: '',
      keyword: '',
      keywordQ: '',
      versionNo: currentVersion(),
      versionOptions: [],
      columns: [],
      rows: [],
      mcScope: '',
      canEdit: false,
      viewAll: false,
      lastImport: null,
      editKey: '',
      _searchTimer: null,
      page: 1,
      pageSize: 100,
      foreignSubmitCount: 0,
      currentMonthVersion: currentMonthVersion()
    }
  },
    computed: {
    versionEditable() {
      return isEditableInventoryVersion(this.versionNo)
    },
    effectiveCanEdit() {
      return this.canEdit && this.versionEditable
    },
    displayColumns() {
      const order = ['Plant', 'MaterialNo', 'MaterialDesc', 'StorageLocation', 'StockQty', 'GroupTotalAmt', 'ProjectName']
      const rank = (field) => {
        const i = order.indexOf(field)
        return i === -1 ? order.length : i
      }
      return [...this.columns].sort((a, b) => rank(a.field) - rank(b.field))
    },
    filteredRows() {
      const q = this.keywordQ
      const base = q ? this.rows.filter((row) => row._search.includes(q)) : this.rows
      return [...base].sort((a, b) => {
        const fa = !!a.foreignSubmit
        const fb = !!b.foreignSubmit
        if (fa === fb) return 0
        return fa ? -1 : 1
      })
    },
    visibleRows() {
      const start = (this.page - 1) * this.pageSize
      return this.filteredRows.slice(start, start + this.pageSize)
    },
    dirtyCount() {
      return this.rows.filter((row) => row._dirty).length
    },
    pageBusy() {
      return this.loading || this.exporting || this.importing || this.markingAll
    },
    busyText() {
      if (this.exporting) return '正在生成 Excel，请稍候…'
      if (this.importing) return '正在导入 Excel…'
      if (this.markingAll) return '正在全部提交…'
      if (this.loading) return '正在加载数据…'
      return '处理中…'
    }
  },
  watch: {
    keyword() {
      clearTimeout(this._searchTimer)
      this._searchTimer = setTimeout(() => {
        this.keywordQ = this.keyword.trim().toLowerCase()
        this.page = 1
      }, 200)
    },
    filteredRows() {
      const maxPage = Math.max(1, Math.ceil(this.filteredRows.length / this.pageSize))
      if (this.page > maxPage) this.page = maxPage
    }
  },
  mounted() {
    this.refreshMcScope()
    this.loadVersions().then(() => this.load())
  },
  beforeUnmount() {
    clearTimeout(this._searchTimer)
  },
  methods: {
    async readApiError(e) {
      const data = e?.response?.data
      if (!data) return e?.message || '请求失败'
      if (typeof data === 'string') return data
      if (data.message) return data.message
      if (data instanceof Blob) {
        try {
          const text = await data.text()
          const json = JSON.parse(text)
          return json.message || text
        } catch {
          return '导出失败'
        }
      }
      return e?.message || '请求失败'
    },
    downloadBlob(blob, filename) {
      const url = URL.createObjectURL(blob)
      const a = document.createElement('a')
      a.href = url
      a.download = filename
      a.style.display = 'none'
      document.body.appendChild(a)
      a.click()
      document.body.removeChild(a)
      setTimeout(() => URL.revokeObjectURL(url), 1500)
    },
    formatCell(v, field) {
      if (field === 'LastSubmitTime' && v != null && v !== '') {
        const text = String(v)
        if (/^\d{4}-\d{2}-\d{2}T/.test(text)) {
          const d = new Date(text)
          if (!Number.isNaN(d.getTime())) {
            const pad = (n) => String(n).padStart(2, '0')
            return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
          }
        }
      }
      return v == null ? '' : v
    },
    isStickyCol(field) {
      return field === 'Plant' || field === 'MaterialNo' || field === 'MaterialDesc' || field === 'StorageLocation'
    },
    isEditing(row, col) {
      return this.editKey === `${row._key}:${col.field}`
    },
    beginEdit(row, col) {
      if (!this.effectiveCanEdit || !col.editable) return
      this.editKey = `${row._key}:${col.field}`
      this.$nextTick(() => {
        const el = this.$refs.editInput
        const input = Array.isArray(el) ? el[0] : el
        if (input) {
          input.focus()
          input.select()
        }
      })
    },
    onEditInput(row, col, e) {
      row[col.field] = e.target.value
      row._dirty = true
    },
    endEdit() {
      this.editKey = ''
    },
    async refreshMcScope() {
      const scope = await loadMcScope()
      this.mcScope = scope.label
      this.canEdit = !!scope.canEdit
      this.viewAll = !!scope.viewAll
    },
    async loadVersions() {
      try {
        const res = await getPvaStats()
        const picked = collectVersionOptions(res.data?.data || [])
        this.versionOptions = (picked.options || []).map((o) => o.value)
        if (picked.preferred) this.versionNo = picked.preferred
        else if (!this.versionNo) this.versionNo = currentVersion()
      } catch {
        this.versionOptions = this.versionNo ? [this.versionNo] : [currentVersion()]
      }
    },
    async load() {
        this.loading = true
        this.error = ''
        this.editKey = ''
        this.page = 1
        try {
        const res = await listInventoryEdit(this.versionNo)
        const data = res.data?.data || {}
        this.columns = data.columns || []
        this.canEdit = !!data.canEdit
        if (data.viewAll != null) this.viewAll = !!data.viewAll
        if (data.versionNo) this.versionNo = data.versionNo
        this.foreignSubmitCount = Number(data.foreignSubmitCount) || 0
        this.rows = (data.rows || []).map((row, idx) => {
          const baseline = {}
          this.columns.forEach((col) => {
            if (col.editable) baseline[col.field] = row[col.field] == null ? '' : row[col.field]
          })
          return {
            ...row,
            foreignSubmit: !!row.foreignSubmit,
            _key: row._rowKey || `${idx}`,
            _dirty: false,
            _saving: false,
            _baseline: baseline,
            _search: [
              row.MaterialNo,
              row.MaterialDesc,
              row.StorageLocation,
              row.ProjectName,
              row.ProjectNo,
              row.Mc,
              row.LastSubmitUser,
              row.Pm,
              row.Pdm
            ]
              .map((v) => String(v || '').toLowerCase())
              .join(' ')
          }
        })
        if (!currentMc()) {
          this.error = '未登录，请先登录后再维护库存明细'
        }
      } catch (e) {
        this.error = e.response?.data?.message || e.message || '读取库存明细失败'
        this.columns = []
        this.rows = []
      } finally {
        this.loading = false
      }
    },
    buildSaveFields(row) {
      const changed = this.buildChangedFields(row)
      if (changed.ProjectName != null && row._baseline) {
        changed.OriginProjectName = row._baseline.ProjectName == null ? '' : row._baseline.ProjectName
      }
      return changed
    },
    buildChangedFields(row) {
      const fields = {}
      this.columns.forEach((col) => {
        if (!col.editable) return
        const cur = row[col.field] == null ? '' : row[col.field]
        const base = row._baseline && row._baseline[col.field] != null ? row._baseline[col.field] : cur
        if (String(cur) !== String(base)) fields[col.field] = row[col.field]
      })
      return fields
    },
    syncRowBaseline(row) {
      if (!row._baseline) row._baseline = {}
      this.columns.forEach((col) => {
        if (col.editable) row._baseline[col.field] = row[col.field] == null ? '' : row[col.field]
      })
      row._dirty = false
    },
    buildMarkAllRow(row) {
      const changed = this.buildChangedFields(row)
      if (changed.ProjectName != null && row._baseline) {
        changed.OriginProjectName = row._baseline.ProjectName == null ? '' : row._baseline.ProjectName
      }
      return {
        Plant: row.Plant == null ? '' : row.Plant,
        MaterialNo: row.MaterialNo == null ? '' : row.MaterialNo,
        StorageLocation: row.StorageLocation == null ? '' : row.StorageLocation,
        ...changed
      }
    },
    applyDerived(row, data) {
      if (data.projectName != null) row.ProjectName = data.projectName
      if (data.projectNo != null) row.ProjectNo = data.projectNo
      if (data.projectPhase != null) row.ProjectPhase = data.projectPhase
      if (data.pm != null) row.Pm = data.pm
      if (data.pdm != null) row.Pdm = data.pdm
      if (data.mc != null) row.Mc = data.mc
      if (data.strategyFlag != null) row.StrategyFlag = data.strategyFlag
      if (data.lastSubmitUser != null) row.LastSubmitUser = data.lastSubmitUser
      if (data.lastSubmitTime != null) row.LastSubmitTime = data.lastSubmitTime
      if (data.updatedFlag != null) row.UpdatedFlag = data.updatedFlag
      const fields = ['ProjectName', 'MaterialBelong', 'Advice', 'SharedType', 'Remark', 'ConsumeRule', 'ConsumeRemark']
      fields.forEach((field) => {
        if (data[field] != null) row[field] = data[field]
      })
    },
    async saveDirtyRows() {
      const dirty = this.rows.filter((row) => row._dirty)
      for (const row of dirty) {
        if (!row._rowKey) continue
        const res = await saveInventoryEdit(this.versionNo, row._rowKey, this.buildSaveFields(row))
        this.applyDerived(row, res.data?.data || {})
        this.syncRowBaseline(row)
      }
    },
    async markAll() {
      const mc = currentMc()
      if (!mc) {
        ElMessage.warning('未登录，无法全部提交')
        return
      }
      const count = this.rows.length
      try {
        await ElMessageBox.confirm(
          `VersionNo ${this.versionNo} 下当前 MC「${mc}」共 ${count} 条：` +
            '只上传有改动的黄色列；全部行都会写入提交人/提交时间并标为已更新 = Y。',
          '全部提交',
          { type: 'warning', confirmButtonText: '全部提交', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      this.markingAll = true
      try {
        const dirtyRows = this.rows.filter(
          (row) => row._dirty || Object.keys(this.buildChangedFields(row)).length > 0
        )
        const payload = dirtyRows.map((row) => this.buildMarkAllRow(row))
        const res = await markAllInventoryEdit(this.versionNo, payload.length ? payload : null)
        const data = res.data?.data || {}
        const importN = data.import?.updated ?? 0
        const markN = data.updated ?? 0
        const importErrs = data.import?.errors || []
        if (importErrs.length) {
          ElMessage.warning(importErrs.slice(0, 3).join('；') + (importErrs.length > 3 ? '…' : ''))
        }
        ElMessage.success(`已更新 ${importN} 行改动，${markN} 条标为已更新`)
        await this.load()
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '全部提交失败')
      } finally {
        this.markingAll = false
      }
    },
    async save(row) {
      if (!row._rowKey) {
        ElMessage.warning('无法识别行主键，请刷新后重试')
        return
      }
      row._saving = true
      try {
        await saveInventoryEdit(this.versionNo, row._rowKey, this.buildSaveFields(row))
        ElMessage.success('已保存')
        await this.load()
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '保存失败')
      } finally {
        row._saving = false
      }
    },
    async exportExcel() {
      if (this.exporting || !this.rows.length) return
      try {
        if (this.dirtyCount > 0) {
          try {
            await ElMessageBox.confirm(
              `有 ${this.dirtyCount} 行未保存。导出前会先保存这些改动，是否继续？`,
              '导出 Excel',
              { type: 'warning', confirmButtonText: '保存并导出', cancelButtonText: '取消' }
            )
          } catch {
            return
          }
          this.exporting = true
          await this.saveDirtyRows()
        } else {
          this.exporting = true
        }
        ElMessage.info(this.versionEditable
          ? '正在生成 Excel，数据量大时可能需要 1～2 分钟，请稍候'
          : '正在生成只读 Excel（历史版本不含提交按钮）')
        const res = await exportInventoryEdit(this.versionNo)
        const blob = res.data
        const contentType = String(res.headers?.['content-type'] || blob?.type || '')
        if (contentType.includes('application/json') || (blob.size < 2048 && contentType.includes('text'))) {
          const msg = await this.readApiError({ response: { data: blob } })
          throw new Error(msg || '导出失败')
        }
        const macro = this.versionEditable
        this.downloadBlob(
          new Blob([blob], {
            type: macro
              ? 'application/vnd.ms-excel.sheet.macroEnabled.12'
              : 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
          }),
          filenameFromResponse(res, macro ? inventoryXlsmFallbackName() : inventoryXlsxFallbackName())
        )
        ElMessage.success('Excel 已下载')
      } catch (e) {
        ElMessage.error(await this.readApiError(e))
      } finally {
        this.exporting = false
      }
    },
    async onImportPick(upload) {
      const file = upload?.raw
      if (!file) return
      this.importing = true
      try {
        const res = await importInventoryEdit(this.versionNo, file)
        const data = res.data?.data || {}
        this.lastImport = data
        const errs = data.errors || []
        ElMessage.success(`导入完成：更新 ${data.updated || 0} 行，匹配 ${data.matched || 0} 行，跳过 ${data.skipped || 0} 行`)
        if (errs.length) {
          ElMessage.warning(errs.slice(0, 3).join('；') + (errs.length > 3 ? '…' : ''))
        }
        await this.load()
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '导入失败')
      } finally {
        this.importing = false
      }
    }
  }
}
</script>

<style scoped>
.inv-page {
  min-height: 100vh;
  background: #f4f7fb;
  color: #1e3a4c;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.inv-shell { padding: 16px 18px 12px; display: flex; flex-direction: column; height: 100vh; box-sizing: border-box; }
.inv-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  align-items: flex-start;
  margin-bottom: 8px;
  flex-shrink: 0;
}
.inv-header h1 { margin: 0 0 6px; font-size: 22px; }
.inv-header p { margin: 0; color: #5b7384; font-size: 13px; max-width: 820px; }
.toolbar { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.search { width: 220px; }
.ver { width: 120px; }
.inv-error { color: #c43d48; margin: 0 0 6px; font-size: 13px; }
.inv-import-result { margin: 0 0 6px; color: #4a6275; font-size: 12px; }
.inv-meta { margin: 0 0 6px; color: #7a8d9b; font-size: 12px; flex-shrink: 0; }
.inv-pager { display: flex; justify-content: flex-end; padding: 8px 0 4px; flex-shrink: 0; }
.inv-grid-wrap {
  flex: 1;
  min-height: 0;
  overflow: auto;
  background: #fff;
  border: 1px solid #d7e1ea;
  border-radius: 6px;
}
.inv-grid {
  border-collapse: separate;
  border-spacing: 0;
  width: max-content;
  min-width: 100%;
  font-size: 12px;
}
.inv-grid th,
.inv-grid td {
  border-bottom: 1px solid #e8eef3;
  border-right: 1px solid #eef3f7;
  padding: 0 8px;
  height: 34px;
  white-space: nowrap;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  background: #fff;
}
.inv-grid thead th {
  position: sticky;
  top: 0;
  z-index: 3;
  background: #f3f7fb;
  font-weight: 600;
  color: #3d5566;
  text-align: left;
}
.inv-grid thead th.editable { background: #fff8dc; }
.th-Plant, .td-Plant { width: 72px; min-width: 72px; }
.th-MaterialNo, .td-MaterialNo { width: 110px; min-width: 110px; }
.th-MaterialDesc, .td-MaterialDesc { width: 160px; min-width: 160px; }
.th-StorageLocation, .td-StorageLocation { width: 72px; min-width: 72px; }
.th-Plant.sticky, .td-Plant.sticky { position: sticky; left: 0; z-index: 2; }
.th-MaterialNo.sticky, .td-MaterialNo.sticky { position: sticky; left: 72px; z-index: 2; }
.th-MaterialDesc.sticky, .td-MaterialDesc.sticky { position: sticky; left: 182px; z-index: 2; }
.th-StorageLocation.sticky, .td-StorageLocation.sticky { position: sticky; left: 342px; z-index: 2; }
.inv-grid thead .sticky { z-index: 5; background: #f3f7fb; }
.th-act, .td-act { width: 64px; min-width: 64px; max-width: 64px; }
.sticky-right { position: sticky; right: 0; z-index: 2; }
.inv-grid thead .sticky-right { z-index: 5; background: #f3f7fb; }
.is-dirty td { background: #fff8e8; }
.is-foreign-submit td { background: #ffe8d0; }
.is-foreign-submit.is-dirty td { background: #ffd9b8; }
.foreign-hint { color: #c45a11; font-weight: 600; }
.td-LastSubmitUser.is-foreign-cell,
.is-foreign-submit .td-LastSubmitUser { color: #b45309; font-weight: 600; }
.editable { cursor: text; }
.editable:hover { outline: 1px solid #9ec3df; outline-offset: -1px; }
.cell-text { display: block; overflow: hidden; text-overflow: ellipsis; }
.cell-input {
  width: 100%;
  height: 26px;
  border: 1px solid #3d8fd1;
  border-radius: 3px;
  padding: 0 4px;
  font: inherit;
  box-sizing: border-box;
}
.save-btn {
  border: 0;
  background: none;
  color: #1d6fa8;
  cursor: pointer;
  padding: 0;
  font-size: 12px;
}
.save-btn:disabled { color: #b7c3cc; cursor: default; }
.empty { text-align: center; color: #8a9bab; }
</style>
