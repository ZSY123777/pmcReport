<template>
  <div class="inv-page">
    <div
      class="inv-shell"
      v-loading="pageBusy"
      :element-loading-text="busyText"
      element-loading-background="rgba(248, 251, 255, 0.82)"
    >
      <InventoryEditHeader
        :mc-scope="mcScope"
        :edit-status-type="editStatusType"
        :edit-status-label="editStatusLabel"
        :version-no="versionNo"
      />

      <el-tabs v-model="activeTab" class="inv-tabs">
        <el-tab-pane label="库存明细" name="inventory">
          <InventoryEditToolbar
            v-model:version-no="versionNo"
            v-model:keyword="keyword"
            :version-options="versionOptions"
            :page-busy="pageBusy"
            :loading="loading"
            :exporting="exporting"
            :importing="importing"
            :marking-all="markingAll"
            :submitting-modified="submittingModified"
            :modified-count="modifiedCount"
            :has-rows="rows.length > 0"
            :can-edit="effectiveCanEdit"
            @load="load"
            @export="exportExcel"
            @import="onImportPick"
            @submit-modified="submitModified"
            @mark-all="markAll"
          />

          <InventoryEditStats
            :total-rows="rows.length"
            :filtered-rows="filteredRows.length"
            :dirty-count="dirtyCount"
            :foreign-submit-count="foreignSubmitCount"
            :visible-rows="visibleRows.length"
            :version-editable="versionEditable"
            :current-month-version="currentMonthVersion"
          />

          <el-alert v-if="error" class="inv-alert" type="error" :title="error" show-icon :closable="false" />
          <el-alert
            v-if="lastImport"
            class="inv-alert"
            type="success"
            show-icon
            :closable="false"
            :title="importResultTitle"
          />

          <InventoryEditGrid
            ref="grid"
            :columns="displayColumns"
            :rows="visibleRows"
            :filter-keys-map="columnFilterKeysMap"
            :column-filters="columnFilters"
            :can-edit="effectiveCanEdit"
            :edit-key="editKey"
            :loading="loading"
            :page-busy="pageBusy"
            @begin-edit="beginEdit"
            @edit-input="onEditInput"
            @select-input="onSelectInput"
            @end-edit="endEdit"
            @save="save"
            @filter-commit="onColumnFilterCommit"
          />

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
        </el-tab-pane>

        <el-tab-pane label="项目清单" name="projects" lazy>
          <InventoryProjectListPanel />
        </el-tab-pane>
      </el-tabs>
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
  saveInventoryEdit,
  submitModifiedInventoryEdit
} from '../api/pva'
import { isEditableColumnField } from '../constants/editableColumns'
import {
  findIntroducedAdviceRuleConflicts,
  findLegacyUnfixedAdviceRuleConflicts
} from '../constants/fieldOptions'
import { currentMc, loadMcScope } from '../../pvaShared/mc'
import { collectVersionOptions, currentMonthVersion, isEditableInventoryVersion } from '../../pvaShared/versions'
import { filenameFromResponse, inventoryXlsmFallbackName, inventoryXlsxFallbackName } from '../../pvaShared/download'
import { isProjectListNameError, showPvaSubmitError, showPvaSubmitErrorText } from '../../pvaShared/pvaSubmitError'
import {
  collectChangedProjectNames,
  firstInvalidProjectName,
  inventoryProjectListNameSet
} from '../../pvaShared/projectListSubmitValidate'
import InventoryEditHeader from './InventoryEditHeader.vue'
import InventoryEditToolbar from './InventoryEditToolbar.vue'
import InventoryEditStats from './InventoryEditStats.vue'
import InventoryEditGrid from './InventoryEditGrid.vue'
import InventoryProjectListPanel from './InventoryProjectListPanel.vue'
import {
  applyPvaColumnFilters,
  attachRowFilterKeys,
  buildColumnFilterKeysMap,
  pruneColumnFilters,
  touchRowFilterKey
} from '../../pvaShared/pvaEditColumnFilter'

export default {
  name: 'InventoryEditPage',
  components: {
    InventoryEditHeader,
    InventoryEditToolbar,
    InventoryEditStats,
    InventoryEditGrid,
    InventoryProjectListPanel
  },
  data() {
    return {
      activeTab: 'inventory',
      loading: false,
      exporting: false,
      savingBeforeExport: false,
      exportSaveCount: 0,
      importing: false,
      markingAll: false,
      submittingModified: false,
      error: '',
      keyword: '',
      keywordQ: '',
      versionNo: currentMonthVersion(),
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
      currentMonthVersion: currentMonthVersion(),
      columnFilters: {}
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
      const order = ['Plant', 'MaterialNo', 'MaterialDesc', 'MaterialCategory', 'StorageLocation', 'StockQty', 'GroupTotalAmt', 'ProjectNo', 'ProjectName']
      const rank = (field) => {
        const i = order.indexOf(field)
        return i === -1 ? order.length : i
      }
      return [...this.columns].sort((a, b) => rank(a.field) - rank(b.field))
    },
    keywordFilteredRows() {
      const q = this.keywordQ
      return q ? this.rows.filter((row) => row._search.includes(q)) : this.rows
    },
    filteredRows() {
      const base = applyPvaColumnFilters(this.keywordFilteredRows, this.columnFilters)
      let hasForeign = false
      for (let i = 0; i < base.length; i++) {
        if (base[i].foreignSubmit) {
          hasForeign = true
          break
        }
      }
      if (!hasForeign) return base
      const foreign = []
      const normal = []
      for (let i = 0; i < base.length; i++) {
        const row = base[i]
        if (row.foreignSubmit) foreign.push(row)
        else normal.push(row)
      }
      return foreign.concat(normal)
    },
    columnFilterKeysMap() {
      const fields = this.displayColumns.map((c) => c.field)
      return buildColumnFilterKeysMap(this.keywordFilteredRows, this.columnFilters, fields)
    },
    visibleRows() {
      const start = (this.page - 1) * this.pageSize
      return this.filteredRows.slice(start, start + this.pageSize)
    },
    dirtyCount() {
      return this.rows.filter((row) => row._dirty).length
    },
    modifiedCount() {
      return this.rows.filter((row) => Object.keys(this.buildChangedFields(row)).length > 0).length
    },
    importResultTitle() {
      const data = this.lastImport || {}
      const updated = data.updated || 0
      const submitted = data.submitted ?? updated
      const foreign = data.skippedForeign || 0
      return `最近导入：修改 ${updated} 行，提交 ${submitted} 行`
        + (foreign ? `，${foreign} 个黄列因他人已提交未覆盖` : '')
    },
    editStatusLabel() {
      if (this.effectiveCanEdit) return '可编辑'
      if (this.versionEditable) return '账号只读'
      return '历史只读'
    },
    editStatusType() {
      if (this.effectiveCanEdit) return 'success'
      if (this.versionEditable) return 'warning'
      return 'info'
    },
    pageBusy() {
      return this.exporting || this.savingBeforeExport || this.importing || this.markingAll || this.submittingModified
    },
    busyText() {
      if (this.savingBeforeExport) {
        return `正在保存 ${this.exportSaveCount} 行改动，请稍候…`
      }
      if (this.exporting) return '正在生成 Excel，请稍候…'
      if (this.importing) return '正在导入 Excel…'
      if (this.submittingModified) return '正在提交修改…'
      if (this.markingAll) return '正在提交全部…'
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
    },
    versionNo() {
      // 版本切换由 toolbar @change 触发 load
    }
  },
  mounted() {
    const tab = new URLSearchParams(window.location.search).get('tab')
    if (tab === 'projects') this.activeTab = 'projects'
    Promise.all([this.refreshMcScope(), this.loadVersions()]).then(() => this.load())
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
    onColumnFilterCommit({ field, values }) {
      const next = { ...this.columnFilters }
      if (values == null) {
        delete next[field]
      } else {
        next[field] = values
      }
      this.columnFilters = pruneColumnFilters(this.keywordFilteredRows, next)
      this.page = 1
    },
    beginEdit(row, col) {
      if (!this.effectiveCanEdit || !isEditableColumnField(col.field)) return
      this.editKey = `${row._key}:${col.field}`
      this.$refs.grid?.focusEditInput()
    },
    onEditInput(row, col, e) {
      row[col.field] = e.target.value
      row._dirty = true
      touchRowFilterKey(row, col.field)
    },
    onSelectInput(row, col, value) {
      row[col.field] = value == null ? '' : value
      row._dirty = true
      touchRowFilterKey(row, col.field)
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
        else if (!this.versionNo) this.versionNo = currentMonthVersion()
      } catch {
        this.versionOptions = this.versionNo ? [this.versionNo] : [currentMonthVersion()]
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
        const filterFields = (this.columns || []).map((c) => c.field)
        this.rows = (data.rows || []).map((row, idx) => {
          const baseline = {}
          this.columns.forEach((col) => {
            if (isEditableColumnField(col.field)) {
              baseline[col.field] = row[col.field] == null ? '' : row[col.field]
            }
          })
          const rk = row._rowKey || row.rowKey || ''
          const item = {
            ...row,
            _rowKey: rk,
            rowKey: rk,
            foreignSubmit: !!row.foreignSubmit,
            _key: rk || `${idx}`,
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
              row.Pc
            ]
              .map((v) => String(v || '').toLowerCase())
              .join(' ')
          }
          attachRowFilterKeys(item, filterFields)
          return item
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
        if (!isEditableColumnField(col.field)) return
        const cur = row[col.field] == null ? '' : row[col.field]
        const base = row._baseline && row._baseline[col.field] != null ? row._baseline[col.field] : cur
        if (String(cur) !== String(base)) fields[col.field] = row[col.field]
      })
      return fields
    },
    syncRowBaseline(row) {
      if (!row._baseline) row._baseline = {}
      this.columns.forEach((col) => {
        if (isEditableColumnField(col.field)) {
          row._baseline[col.field] = row[col.field] == null ? '' : row[col.field]
        }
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
      if (data.pm != null) row.Pm = data.pm
      if (data.mc != null) row.Mc = data.mc
      if (data.pc != null) row.Pc = data.pc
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
      const dirty = this.rows.filter((row) => row._dirty && row._rowKey)
      if (!dirty.length) return
      await Promise.all(dirty.map(async (row) => {
        const res = await saveInventoryEdit(this.versionNo, row._rowKey, this.buildSaveFields(row))
        this.applyDerived(row, res.data?.data || {})
        this.syncRowBaseline(row)
      }))
    },
    rowsWithFieldChanges() {
      return this.rows.filter((row) => Object.keys(this.buildChangedFields(row)).length > 0)
    },
    async precheckSubmitProjectNames(rows) {
      const items = collectChangedProjectNames(rows, (r) => this.buildChangedFields(r))
      if (!items.length) return true
      const nameSet = await inventoryProjectListNameSet()
      const err = firstInvalidProjectName(items, nameSet)
      if (err) {
        await showPvaSubmitErrorText(err, '项目名称校验')
        return false
      }
      return true
    },
    /**
     * 当前筛选条件摘要；没筛选返回空串。
     * 「提交全部」作用于全表，不看筛选，所以有筛选时要提示。
     */
    activeFilterHint() {
      const parts = []
      const kw = String(this.keywordQ || '').trim()
      if (kw) parts.push(`搜索「${kw}」`)
      const cols = this.columnFilters || {}
      const colCount = Object.keys(cols).filter((k) => Array.isArray(cols[k])).length
      if (colCount) parts.push(`${colCount} 个列筛选`)
      if (!parts.length) return ''
      return `${parts.join(' + ')}，筛出 ${this.filteredRows.length} 行`
    },
    /**
     * 防呆：先拦本次改出来的矛盾，再要求库内历史矛盾须全部一并改正。
     */
    async precheckAdviceRuleConflict({ changedRows = [], scopeRows = null } = {}) {
      const changedFieldsOf = (r) => this.buildChangedFields(r)
      const introduced = findIntroducedAdviceRuleConflicts(changedRows, changedFieldsOf)
      if (introduced.length) {
        const shown = introduced.slice(0, 5).map((c) => {
          const who = c.label ? `物料号 ${c.label}` : '某行'
          return `${who}：处理建议「${c.advice}」+ 消耗规则「${c.rule}」`
        })
        const more = introduced.length > 5 ? `\n…共 ${introduced.length} 行` : ''
        await showPvaSubmitErrorText(
          `有 ${introduced.length} 行自相矛盾：处理建议填了「继续使用」，消耗规则却选了「无法消耗」。\n`
            + `请把消耗规则改成「缓慢消耗」，或把处理建议改成「待报废」等其他值。\n\n`
            + shown.join('\n')
            + more,
          '消耗规则校验'
        )
        return false
      }
      const legacyScope = scopeRows == null ? this.rows : scopeRows
      const legacy = findLegacyUnfixedAdviceRuleConflicts(legacyScope, changedFieldsOf)
      if (!legacy.length) return true
      const shown = legacy.slice(0, 8).map((c) => {
        const who = c.label ? `物料号 ${c.label}` : '某行'
        return `${who}：仍为「${c.advice}」+「${c.rule}」`
      })
      const more = legacy.length > 8 ? `\n…共 ${legacy.length} 行` : ''
      await showPvaSubmitErrorText(
        `库内仍有 ${legacy.length} 行历史数据是「继续使用 + 无法消耗」，须在本次提交中全部改正后才能提交。\n`
          + `可改消耗规则为「缓慢消耗」，或改处理建议为「待报废」等。\n\n`
          + shown.join('\n')
          + more,
        '消耗规则校验'
      )
      return false
    },
    async submitModified() {
      const mc = currentMc()
      if (!mc) {
        ElMessage.warning('未登录，无法提交')
        return
      }
      const changedRows = this.rowsWithFieldChanges()
      if (!changedRows.length) {
        ElMessage.warning('没有未提交的修改（黄列与加载时一致）')
        return
      }
      // 提交修改：保持原有的「每次都先校验」，另加消耗规则防呆
      if (!(await this.precheckAdviceRuleConflict({ changedRows }))) return
      if (!(await this.precheckSubmitProjectNames(changedRows))) return
      try {
        await ElMessageBox.confirm(
          `将提交 ${changedRows.length} 行已修改的黄列，并仅将这些行标为「已更新」。`,
          '提交修改',
          { type: 'info', confirmButtonText: '提交', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      this.submittingModified = true
      try {
        const payload = changedRows.map((row) => this.buildMarkAllRow(row))
        const res = await submitModifiedInventoryEdit(this.versionNo, payload)
        const data = res.data?.data || {}
        const importN = data.import?.submitted
          ?? ((data.import?.updated ?? 0) + (data.import?.flagged ?? 0))
          ?? data.updated
          ?? 0
        const fieldN = data.import?.updated ?? 0
        const importUnchanged = data.import?.unchanged ?? 0
        const updatedRows = data.import?.updatedRows || []
        const updatedHint = updatedRows.length
          ? `（${updatedRows.slice(0, 8).join('、')}${updatedRows.length > 8 ? '…' : ''}）`
          : ''
        if (payload.length > 0 && importN === 0) {
          ElMessage.warning(
            `提交 0 行改动（${importUnchanged || payload.length} 行与数据库一致）。` +
              '若项目不对，请确认黄列「项目」已改且您仍是原项目 MC/PC。'
          )
        } else if (fieldN < importN && fieldN >= 0) {
          ElMessage.success(`已提交 ${importN} 行（落库 ${fieldN} 行，其余已标为已更新）${updatedHint}`)
        } else {
          ElMessage.success(`已提交 ${importN} 行修改${updatedHint}`)
        }
        await this.load()
      } catch (e) {
        await showPvaSubmitError(e, '提交修改失败')
      } finally {
        this.submittingModified = false
      }
    },
    async markAll() {
      const mc = currentMc()
      if (!mc) {
        ElMessage.warning('未登录，无法提交全部')
        return
      }
      const count = this.rows.length

      const changedRows = this.rows.filter(
        (row) => Object.keys(this.buildChangedFields(row)).length > 0
      )
      const dirtyOnly = this.rows.filter(
        (row) => row._dirty && Object.keys(this.buildChangedFields(row)).length === 0
      )
      if (dirtyOnly.length && !changedRows.length) {
        ElMessage.warning(
          `有 ${dirtyOnly.length} 行界面仍标黄，但没有可提交的字段变更（黄列与加载时一致）。请重新改「项目」等黄列后再提交。`
        )
        return
      }

      const filterHint = this.activeFilterHint()

      if (!(await this.precheckAdviceRuleConflict({ changedRows }))) return
      if (changedRows.length && !(await this.precheckSubmitProjectNames(changedRows))) return

      try {
        await ElMessageBox.confirm(
          `VersionNo ${this.versionNo} 下当前 MC「${mc}」共 ${count} 条：` +
            '提交全部将全表写入提交人/提交时间并标为已更新；有改动的黄色列会一并上传。'
            + (filterHint && changedRows.length ? `\n本次改动 ${changedRows.length} 行，已通过校验。` : '')
            + (filterHint ? `\n\n注意：当前有筛选（${filterHint}），但提交全部仍作用于全表 ${count} 条，不是筛选结果。` : ''),
          '提交全部',
          { type: 'warning', confirmButtonText: '提交全部', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      this.markingAll = true
      try {
        const payload = changedRows.map((row) => this.buildMarkAllRow(row))
        const res = await markAllInventoryEdit(this.versionNo, payload.length ? payload : null)
        const data = res.data?.data || {}
        const importN = data.import?.updated ?? 0
        const importUnchanged = data.import?.unchanged ?? 0
        const updatedRows = data.import?.updatedRows || []
        const markN = data.updated ?? 0
        const importErrs = data.import?.errors || []
        const updatedHint = updatedRows.length
          ? `（${updatedRows.slice(0, 8).join('、')}${updatedRows.length > 8 ? '…' : ''}）`
          : ''
        if (importErrs.length) {
          const joined = importErrs.join('\n')
          if (importErrs.some((line) => isProjectListNameError(line))) {
            await showPvaSubmitErrorText(joined, '提交全部失败')
          } else {
            ElMessage.warning(importErrs.slice(0, 3).join('；') + (importErrs.length > 3 ? '…' : ''))
          }
        }
        const tip = res.data?.message || '提交全部完成'
        if (importErrs.some((line) => isProjectListNameError(line))) {
          await this.load()
          return
        }
        if (payload.length > 0 && importN === 0) {
          ElMessage.warning(
            `${tip}：改动 0 行（${importUnchanged || payload.length} 行与数据库一致，项目可能已在库里）。` +
              `标已更新 ${markN} 条。若项目不对，请确认黄列「项目」已改且您仍是原项目 MC。`
          )
        } else {
          ElMessage.success(`${tip}：改动 ${importN} 行${updatedHint}，标已更新 ${markN} 条`)
        }
        await this.load()
      } catch (e) {
        await showPvaSubmitError(e, '提交全部失败')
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
        const res = await saveInventoryEdit(this.versionNo, row._rowKey, this.buildSaveFields(row))
        this.applyDerived(row, res.data?.data || {})
        this.syncRowBaseline(row)
        ElMessage.success(res.data?.message || '已保存')
        await this.load()
      } catch (e) {
        await showPvaSubmitError(e, '保存失败')
      } finally {
        row._saving = false
      }
    },
    async exportExcel() {
      if (this.exporting || this.savingBeforeExport || !this.rows.length) return
      try {
        const dirty = this.rows.filter((row) => row._dirty && row._rowKey)
        if (dirty.length) {
          this.savingBeforeExport = true
          this.exportSaveCount = dirty.length
          try {
            await this.saveDirtyRows()
          } finally {
            this.savingBeforeExport = false
            this.exportSaveCount = 0
          }
        }
        this.exporting = true
        ElMessage.info(this.versionEditable
          ? '正在生成 Excel，数据量大时可能需要 1～2 分钟，请稍候'
          : '正在生成只读 Excel（历史版本不含提交按钮）')
        const hasColFilter = Object.keys(this.columnFilters || {}).length > 0
        const hasKw = !!this.keywordQ
        const narrowed = this.filteredRows.length < this.rows.length
        const exportSubset = hasColFilter || hasKw || narrowed
        const res = await exportInventoryEdit(this.versionNo, exportSubset ? {
          displayRows: this.filteredRows.map((r) => ({
            plant: r.Plant == null ? '' : r.Plant,
            materialNo: r.MaterialNo == null ? '' : r.MaterialNo,
            storageLocation: r.StorageLocation == null ? '' : r.StorageLocation
          })),
          columnFilters: { ...this.columnFilters },
          keyword: this.keywordQ || ''
        } : null)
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
        const foreign = data.skippedForeign || 0
        ElMessage.success(
          `导入完成：修改 ${data.updated || 0} 行，提交 ${data.submitted ?? data.updated ?? 0} 行`
          + (foreign ? `，${foreign} 个黄列因他人已提交未覆盖` : '')
        )
        if (errs.length) {
          if (errs.some((line) => isProjectListNameError(line))) {
            await showPvaSubmitErrorText(errs.join('\n'), '导入失败')
          } else {
            ElMessage.warning(errs.slice(0, 3).join('；') + (errs.length > 3 ? '…' : ''))
          }
        }
        await this.load()
      } catch (e) {
        await showPvaSubmitError(e, '导入失败')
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
  background:
    radial-gradient(ellipse 80% 50% at 50% -10%, rgba(64, 158, 255, 0.1), transparent 55%),
    linear-gradient(180deg, #eef4fb 0%, #f6f9fc 42%, #f3f6fa 100%);
  color: #1e3a4c;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}

.inv-shell {
  width: 100%;
  max-width: none;
  margin: 0;
  padding: 12px 14px 10px;
  display: flex;
  flex-direction: column;
  height: 100vh;
  box-sizing: border-box;
  gap: 10px;
}

.inv-tabs {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.inv-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}

.inv-tabs :deep(.el-tab-pane) {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.inv-alert { flex-shrink: 0; }

.inv-pager {
  display: flex;
  justify-content: flex-end;
  padding: 4px 0 2px;
  flex-shrink: 0;
}

@media (max-width: 960px) {
  .inv-shell { padding: 14px 12px 10px; }
}
</style>
