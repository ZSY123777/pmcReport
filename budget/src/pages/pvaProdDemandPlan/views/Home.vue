<template>
  <div class="pp-page">
    <header class="pp-header">
      <div class="pp-header-main">
        <h1 class="pp-title">{{ pageTitle }}</h1>
        <p class="pp-subtitle">{{ scopeLabel || '未登录' }} · 示例 {{ currentVersion }}</p>
      </div>
      <div class="pp-header-actions">
        <span class="pp-label">版本</span>
        <el-select v-model="versionNo" filterable class="pp-version-select" @change="onVersionChange">
          <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
        </el-select>
        <el-button
          v-if="isSummaryPage && canFullExport"
          type="primary"
          :loading="exporting"
          :disabled="!versionNo"
          @click="doExportWorkbook"
        >
          导出 Excel
        </el-button>
        <el-button
          v-if="isPersonalPage && canPcSubmit"
          type="primary"
          :loading="exportingPc"
          :disabled="!versionNo"
          @click="doExportWorkbook"
        >
          导出 Excel（含宏）
        </el-button>
        <el-button
          v-if="isPersonalPage && sheetGridEditable && pendingChangeCount"
          type="warning"
          :loading="gridSubmitting"
          :disabled="!versionNo"
          @click="submitGridChanges"
        >
          保存提交（{{ pendingChangeCount }}）
        </el-button>
        <el-upload
          v-if="isPersonalPage && canPcSubmit"
          :show-file-list="false"
          accept=".xlsx,.xlsm,.xls"
          :auto-upload="false"
          :disabled="submitting || !versionNo"
          :on-change="onSubmitFile"
        >
          <el-button type="warning" plain :loading="submitting" :disabled="!versionNo">Excel 导入提交</el-button>
        </el-upload>
        <template v-if="isSummaryPage && canFullUpload">
          <el-upload
            :key="uploadKey"
            ref="uploadRef"
            :auto-upload="false"
            :show-file-list="false"
            :limit="1"
            accept=".xlsx,.xls"
            :disabled="importing"
            :on-change="onFileChange"
            :on-exceed="onUploadExceed"
          >
            <el-button :disabled="importing">选文件</el-button>
          </el-upload>
          <el-button type="success" :loading="importing" :disabled="!selectedFile" @click="doImport">上传</el-button>
          <span v-if="selectedFileName" class="pp-selected-file" :title="selectedFileName">
            已选：{{ selectedFileName }}
          </span>
        </template>
        <el-button link type="primary" @click="diffDrawer = true">周次差异</el-button>
        <el-tag :type="backendOk ? 'success' : 'danger'" effect="light" round size="small">
          {{ backendOk ? 'API' : '8082' }}
        </el-tag>
      </div>
    </header>

    <el-alert
      v-if="lastImport || lastSubmit"
      type="success"
      :title="lastImport || lastSubmit"
      show-icon
      closable
      class="pp-flash"
      @close="lastImport = ''; lastSubmit = ''"
    />
    <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable class="pp-flash" @close="lastError = ''" />
    <el-alert
      v-if="isPersonalPage && !canPcSubmit"
      type="warning"
      show-icon
      :closable="false"
      class="pp-flash"
      title="当前账号无 PC 权限，无法个人填写；请联系管理员在角色中配置 PC。"
    />
    <el-alert
      v-if="isPersonalPage && canPcSubmit"
      type="info"
      show-icon
      :closable="false"
      class="pp-flash"
      title="导出 .xlsm 后仅在「计划输入」「良率」改 WEEK 数量；点表头「提交改动(JSON)」宏（需启用宏）。也可网页保存或 Excel 导入提交。无 PC 的良率行按计划输入中本人项目带出。"
    />
    <el-alert
      v-if="isSummaryPage"
      type="info"
      show-icon
      :closable="false"
      class="pp-flash"
      title="全员可浏览全版本数据（只读）；全量导出/整表上传仍仅上传或看全部账号。"
    />

    <section class="pp-workbook">
      <nav v-if="sheetTabs.length" class="pp-sheet-bar" aria-label="工作表">
        <button
          v-for="tab in sheetTabs"
          :key="tab.key"
          type="button"
          class="pp-sheet-tab"
          :class="{ 'pp-sheet-tab--active': tab.key === activeSheetKey }"
          :disabled="sheetLoading && tab.key !== activeSheetKey"
          @click="selectSheet(tab.key)"
        >
          {{ tab.name }}
        </button>
      </nav>
      <div v-if="activeSheetName" class="pp-sheet-title">
        <span class="pp-sheet-title-name">{{ activeSheetName }}</span>
        <div class="pp-sheet-title-meta">
          <span v-if="sheetUsesPaging && sheetTotalRows" class="pp-meta-chip">
            已加载 {{ sheetLineOffset }} / {{ sheetTotalRows }} 行
            <template v-if="sheetHasMore"> · 可滚动加载</template>
          </span>
          <span v-if="pastPeriodColumns.length" class="pp-meta-chip">
            查询日 {{ queryDateLabel }} 起 · 折叠 {{ pastFoldRangeLabel }}
          </span>
          <span v-if="sheetGridEditable" class="pp-meta-chip pp-meta-chip--edit">
            WEEK 可编辑 · 提交 {{ submitterName }}
          </span>
          <span v-else-if="activeSheetKind === 'yield' || activeSheetKind === 'detail'" class="pp-meta-chip">
            仅绑定 PC 的账号可网页编辑提交
          </span>
          <el-button
            v-if="sheetGridEditable"
            type="warning"
            size="small"
            class="pp-sheet-submit-btn"
            :loading="gridSubmitting"
            :disabled="!pendingChangeCount || !versionNo"
            @click="submitGridChanges"
          >
            一键提交<template v-if="pendingChangeCount">（{{ pendingChangeCount }}）</template>
          </el-button>
        </div>
      </div>
      <div class="pp-grid-wrap">
        <el-table
          ref="sheetTable"
          :key="activeSheetKey || 'empty'"
          v-loading="sheetLoading"
          :data="sheetRows"
          border
          stripe
          size="small"
          height="100%"
          class="pp-grid"
          empty-text="当前 Sheet 无数据"
          :header-cell-class-name="gridHeaderCellClass"
          :span-method="mergeGrid ? sheetSpanMethod : undefined"
        >
          <el-table-column
            v-for="col in fixedColumns"
            :key="col.key"
            :prop="col.key"
            :label="col.label"
            :min-width="col.width"
            fixed="left"
            show-overflow-tooltip
          />
          <el-table-column
            v-for="col in periodPrefixColumns"
            :key="'pre-' + col.key"
            :prop="col.key"
            :label="col.label"
            :min-width="periodColWidth(col)"
            align="right"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <input
                v-if="canEditPeriodCell(row, col)"
                class="pp-cell-input"
                :value="periodCellDraft(row, col)"
                @input="onPeriodCellChange(row, col, $event.target.value)"
              >
              <span v-else>{{ formatPeriodCell(row, col) }}</span>
            </template>
          </el-table-column>
          <el-table-column
            v-if="pastPeriodColumns.length"
            key="past-fold"
            :min-width="pastFoldWidth"
            align="center"
            header-align="center"
            class-name="pp-fold-anchor-cell"
          >
            <template #header>
              <span class="outline-cell col-outline pp-fold-head">
                <button type="button" class="outline-btn" @mousedown.prevent @click.prevent="togglePastPeriods">
                  {{ expandPastPeriods ? '−' : '+' }}
                </button>
                <span class="pp-fold-head-label" :title="pastFoldRangeLabel">{{ pastFoldRangeLabel }}</span>
              </span>
            </template>
            <template #default>
              <span v-if="!expandPastPeriods" class="pp-past-stub">…</span>
            </template>
          </el-table-column>
          <el-table-column
            v-for="col in displayPeriodDataColumns"
            :key="'pd-' + col.key"
            :prop="col.key"
            :label="col.label"
            :min-width="periodColWidth(col)"
            align="right"
            show-overflow-tooltip
          >
            <template #default="{ row }">
              <input
                v-if="canEditPeriodCell(row, col)"
                class="pp-cell-input"
                :value="periodCellDraft(row, col)"
                @input="onPeriodCellChange(row, col, $event.target.value)"
              >
              <span v-else>{{ formatPeriodCell(row, col) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
      <div
        v-if="sheetUsesPaging && sheetHasMore"
        ref="loadSentinel"
        class="pp-load-more"
      >
        <el-button type="primary" link :loading="sheetLoadingMore" @click="loadMoreSheetRows">
          加载更多（{{ sheetLineOffset }} / {{ sheetTotalRows }} 行）
        </el-button>
      </div>
      <p v-if="!sheetTabs.length && !sheetLoading && versionNo" class="pp-empty">暂无 Sheet，请先上传全量 Excel</p>
    </section>

    <el-drawer v-model="diffDrawer" title="投产明细 · 周次差异" size="88%" direction="rtl">
      <div class="pp-diff-drawer">
        <div class="pp-diff-control">
          <span class="pp-label">对比上一版</span>
          <el-select
            v-model="compareVersionNo"
            filterable
            clearable
            class="pp-version-select"
            placeholder="默认上一周次"
            @change="loadDiff"
          >
            <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
          </el-select>
        </div>
        <p v-if="diff && !diff.message" class="pp-diff-hint">
          与导出「较上一版变动差异」一致：全量 {{ diffRows.length }} 行（非网页 Sheet 分页）；Admin 全量导出含全部 PC，PC 导出仅本人。
        </p>
        <div v-if="diff" class="pp-summary">
          <div class="pp-summary-item pp-summary-cur">
            <span class="pp-summary-label">现版</span>
            <strong>{{ diff.currentVersion }}</strong>
          </div>
          <div class="pp-summary-item pp-summary-prev">
            <span class="pp-summary-label">上一版</span>
            <strong>{{ diff.compareVersion || diff.expectedCompareVersion || '—' }}</strong>
          </div>
          <div class="pp-summary-item">
            <span class="pp-summary-label">变动</span>
            <strong>{{ diff.totalChanged }}</strong>
          </div>
        </div>
        <p v-if="diff?.message" class="pp-empty">{{ diff.message }}</p>
        <el-table v-if="diffRows.length" :data="diffRows" border size="small" :max-height="520" class="pp-diff-table">
          <el-table-column
            v-for="mf in ppMetaFields"
            :key="mf.key"
            :prop="'meta.' + mf.key"
            :label="mf.label"
            :min-width="mf.key === 'ProjectName' ? 140 : 80"
            show-overflow-tooltip
            fixed="left"
          >
            <template #default="{ row }">{{ formatMetaVal(row.meta?.[mf.key], mf.numeric) }}</template>
          </el-table-column>
          <el-table-column prop="netDiff" label="净差值" width="100" align="right" fixed="right">
            <template #default="{ row }">
              <span :class="netClass(row.netDiff)">{{ formatNum(row.netDiff) }}</span>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-drawer>
  </div>
</template>

<script>
import { ElLoading, ElMessage } from 'element-plus'
import {
  checkPvaHealth,
  exportPpExcel,
  getPpDiff,
  getPpMeta,
  getPpPreview,
  getPpSheetData,
  getPpSheetTabs,
  importPpExcel,
  readPvaError,
  submitPpExcel,
  submitPpGrid
} from '../api/pva'
import { PP_DIFF_META_FIELDS } from '../ppDiffMeta'

/** 良率 / 投产明细：首屏分页 + 滚动加载。 */
const PAGED_SHEET_ROW_LIMIT = 60

/** 与 Excel 导出一致：PC～优先级竖向合并，不含 Item（同一制程块内 Plan/Real/Output 三行）。 */
const MERGE_COLUMN_KEYS = PP_DIFF_META_FIELDS.filter((f) => f.key !== 'Item').map((f) => f.key)

function excelMergeBlockKey(row) {
  return MERGE_COLUMN_KEYS.map((k) => String(row[k] ?? '').trim()).join('\u0001')
}

function carryDownRows(rows) {
  const carry = {}
  return rows.map((row) => {
    const out = { ...row }
    for (const k of MERGE_COLUMN_KEYS) {
      const v = out[k]
      if (v != null && String(v).trim() !== '') {
        carry[k] = out[k]
      } else if (carry[k] !== undefined) {
        out[k] = carry[k]
      }
    }
    return out
  })
}

/** 合并列只在块首行展示，避免三行重复同一项目信息。 */
function rowsForMergeDisplay(rows) {
  const spans = buildMergeSpans(rows, MERGE_COLUMN_KEYS)
  return rows.map((row, idx) => {
    const out = { ...row }
    for (const k of MERGE_COLUMN_KEYS) {
      if (spans[k] && spans[k][idx] === 0) {
        out[k] = ''
      }
    }
    return out
  })
}

function buildMergeSpans(rows, keys) {
  const map = {}
  for (const key of keys) {
    const spans = new Array(rows.length).fill(1)
    let i = 0
    while (i < rows.length) {
      const block = excelMergeBlockKey(rows[i])
      if (!block || !block.replace(/\u0001/g, '')) {
        i += 1
        continue
      }
      let j = i + 1
      while (j < rows.length && excelMergeBlockKey(rows[j]) === block) {
        j += 1
      }
      const len = j - i
      spans[i] = len
      for (let k = i + 1; k < j; k++) {
        spans[k] = 0
      }
      i = j
    }
    map[key] = spans
  }
  return map
}

export default {
  name: 'PvaProdDemandPlanHome',
  inject: {
    ppPageMode: { default: 'summary' }
  },
  data() {
    return {
      ppMetaFields: PP_DIFF_META_FIELDS,
      backendOk: false,
      currentVersion: '—',
      versionNo: '',
      versionOptions: [],
      projectTypes: [],
      projectType: '',
      preview: null,
      sheetTabs: [],
      activeSheetKey: '',
      activeSheetKind: '',
      activeSheetName: '',
      sheetLoadSeq: 0,
      fixedColumns: [],
      periodColumns: [],
      expandPastPeriods: false,
      sheetRows: [],
      mergeSpans: {},
      sheetTotalRows: 0,
      sheetLineOffset: 0,
      sheetHasMore: false,
      sheetLoadingMore: false,
      sheetLoading: false,
      selectedFile: null,
      selectedFileName: '',
      canFullUpload: false,
      canFullExport: false,
      canPcSubmit: false,
      restrictPc: '',
      submitterName: '',
      scopeLabel: '',
      pendingChanges: {},
      gridSubmitting: false,
      importing: false,
      exporting: false,
      exportingPc: false,
      submitting: false,
      lastImport: '',
      lastSubmit: '',
      lastError: '',
      uploadKey: 0,
      compareVersionNo: '',
      diff: null,
      diffDrawer: false,
      onlyChanged: true
    }
  },
  computed: {
    pageMode() {
      return this.ppPageMode === 'personal' ? 'personal' : 'summary'
    },
    isSummaryPage() {
      return this.pageMode === 'summary'
    },
    isPersonalPage() {
      return this.pageMode === 'personal'
    },
    pageTitle() {
      return this.isPersonalPage ? '投产需求个人填写' : '投产需求汇总'
    },
    diffRows() {
      return this.diff?.rows || []
    },
    mergeGrid() {
      return this.activeSheetKind === 'beta' || this.activeSheetKind === 'detail'
    },
    sheetUsesPaging() {
      return this.activeSheetKind === 'yield' || this.activeSheetKind === 'detail'
    },
    sheetGridEditable() {
      return this.isPersonalPage && this.canPcSubmit
        && (this.activeSheetKind === 'yield' || this.activeSheetKind === 'detail')
    },
    displayPeriodDataColumns() {
      const cols = []
      if (this.expandPastPeriods) {
        cols.push(...this.pastPeriodColumns)
      }
      cols.push(...this.periodSuffixColumns)
      return cols
    },
    pendingChangeCount() {
      return Object.keys(this.pendingChanges).length
    },
    queryAnchorMs() {
      const d = new Date()
      return new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime()
    },
    queryDateLabel() {
      const d = new Date(this.queryAnchorMs)
      const pad = (n) => String(n).padStart(2, '0')
      return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`
    },
    periodDisplaySplit() {
      const cols = this.periodColumns
      const prefix = []
      const pastWeeks = []
      const suffix = []
      let phase = 'prefix'
      for (const col of cols) {
        if (phase === 'prefix') {
          if (isWeekPeriodCol(col) && this.isPastPeriodCol(col)) {
            phase = 'past'
            pastWeeks.push(col)
          } else {
            prefix.push(col)
          }
        } else if (phase === 'past') {
          if (isWeekPeriodCol(col) && this.isPastPeriodCol(col)) {
            pastWeeks.push(col)
          } else {
            phase = 'suffix'
            suffix.push(col)
          }
        } else {
          suffix.push(col)
        }
      }
      // 无「查询日之前」的周列时，周列会全部落在 prefix；prefix 区曾只读会导致无法编辑
      if (!pastWeeks.length && prefix.length) {
        const pre = []
        const suf = [...suffix]
        for (const col of prefix) {
          if (isWeekPeriodCol(col)) {
            suf.push(col)
          } else {
            pre.push(col)
          }
        }
        return { prefix: pre, pastWeeks, suffix: suf }
      }
      return { prefix, pastWeeks, suffix }
    },
    periodPrefixColumns() {
      return this.periodDisplaySplit.prefix
    },
    pastPeriodColumns() {
      return this.periodDisplaySplit.pastWeeks
    },
    periodSuffixColumns() {
      return this.periodDisplaySplit.suffix
    },
    pastFoldStartLabel() {
      const cols = this.pastPeriodColumns
      return cols.length ? periodColDateLabel(cols[0]) : ''
    },
    pastFoldEndLabel() {
      const cols = this.pastPeriodColumns
      return cols.length ? periodColDateLabel(cols[cols.length - 1]) : ''
    },
    pastFoldRangeLabel() {
      const s = this.pastFoldStartLabel
      const e = this.pastFoldEndLabel
      if (!s && !e) return ''
      if (s === e) return s
      return `${s}～${e}`
    },
    pastFoldWidth() {
      const w = 38 + String(this.pastFoldRangeLabel).length * 7
      return Math.min(168, Math.max(96, w))
    }
  },
  watch: {
    diffDrawer(open) {
      if (open && this.versionNo) this.loadDiff()
    }
  },
  async mounted() {
    try {
      await checkPvaHealth()
      this.backendOk = true
    } catch (e) {
      this.backendOk = false
    }
    await this.loadMeta()
  },
  beforeUnmount() {
    this.detachGridScroll()
  },
  methods: {
    async loadMeta() {
      try {
        const res = await getPpMeta()
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const data = res.data?.data || {}
        this.currentVersion = data.currentVersion || '—'
        this.versionOptions = (data.versions || []).map((v) => ({
          value: v.VersionNo,
          label: `${v.VersionNo} · ${formatTime(v.UploadTime)}`
        }))
        this.projectTypes = data.projectTypes || []
        this.canFullUpload = !!data.canFullUpload
        this.canFullExport = !!data.canFullExport
        this.canPcSubmit = !!data.canPcSubmit
        this.restrictPc = data.restrictPc || ''
        this.submitterName = data.submitterName || data.scopeLabel || ''
        this.scopeLabel = data.scopeLabel || ''
        if (!this.versionNo && this.versionOptions.length) {
          this.versionNo = this.versionOptions[0].value
        }
        await this.loadPreview()
        await this.loadSheetTabs(true)
      } catch (e) {
        this.lastError = readPvaError(e)
      }
    },
    onVersionChange() {
      this.compareVersionNo = ''
      this.loadPreview()
      this.loadSheetTabs(true)
    },
    async loadPreview() {
      if (!this.versionNo) {
        this.preview = null
        return
      }
      try {
        const res = await getPpPreview(this.versionNo, this.isSummaryPage)
        if (res.data?.code === 200) this.preview = res.data?.data || null
      } catch {
        this.preview = null
      }
    },
    async loadSheetTabs(pickFirst) {
      if (!this.versionNo) {
        this.sheetTabs = []
        this.clearSheetGrid()
        return
      }
      try {
        const res = await getPpSheetTabs(this.versionNo, this.isSummaryPage)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        this.sheetTabs = res.data?.data || []
        if (pickFirst && this.sheetTabs.length) {
          const keep = this.sheetTabs.some((t) => t.key === this.activeSheetKey)
          await this.selectSheet(keep ? this.activeSheetKey : this.sheetTabs[0].key)
        } else if (!this.sheetTabs.length) {
          this.clearSheetGrid()
        }
      } catch (e) {
        this.sheetTabs = []
        this.clearSheetGrid()
        this.lastError = readPvaError(e)
      }
    },
    isPastPeriodCol(col) {
      if (!isWeekPeriodCol(col)) return false
      const d = parsePeriodColDate(col)
      if (!d) return false
      return d.getTime() < this.queryAnchorMs
    },
    periodColWidth(col) {
      const label = String(col?.label || '')
      return label.length > 8 ? 108 : 96
    },
    gridHeaderCellClass({ column }) {
      const prop = column?.property
      if (!prop) return 'pp-th-fold'
      if (this.fixedColumns.some((c) => c.key === prop)) return 'pp-th-fixed'
      return 'pp-th-period'
    },
    isWeekEditableCol(col) {
      return isWeekPeriodCol(col)
    },
    pcMatchesRow(row) {
      if (!this.restrictPc) return false
      const pc = String(row?.PC ?? '').trim()
      if (!pc) return false
      const mine = this.restrictPc.trim()
      return (
        mine.localeCompare(pc, undefined, { sensitivity: 'accent' }) === 0
        || normalizePcName(mine) === normalizePcName(pc)
      )
    },
    canEditPeriodCell(row, col) {
      if (!this.sheetGridEditable || !this.isWeekEditableCol(col)) return false
      if (this.activeSheetKind === 'detail') return true
      if (this.activeSheetKind === 'yield') return this.pcMatchesRow(row)
      return false
    },
    buildRowKey(row) {
      const o = {}
      for (const c of this.fixedColumns) {
        o[c.key] = row[c.key] ?? ''
      }
      return o
    },
    periodChangeKey(row, col) {
      return `${this.rowIdentityKey(row)}\u0001${col.key}`
    },
    rowIdentityKey(row) {
      return this.fixedColumns.map((c) => String(row[c.key] ?? '').trim()).join('\u0001')
    },
    periodCellDraft(row, col) {
      const k = this.periodChangeKey(row, col)
      if (Object.prototype.hasOwnProperty.call(this.pendingChanges, k)) {
        return this.pendingChanges[k].value
      }
      return this.formatPeriodCell(row, col)
    },
    formatPeriodCell(row, col) {
      const v = row[col.key]
      if (v == null || v === '') return ''
      return String(v)
    },
    onPeriodCellChange(row, col, raw) {
      const k = this.periodChangeKey(row, col)
      const trimmed = String(raw ?? '').trim()
      const orig = this.formatPeriodCell(row, col)
      if (trimmed === orig) {
        const next = { ...this.pendingChanges }
        delete next[k]
        this.pendingChanges = next
        return
      }
      this.pendingChanges = {
        ...this.pendingChanges,
        [k]: {
          rowKey: this.buildRowKey(row),
          periodKey: col.key,
          value: trimmed
        }
      }
      row[col.key] = trimmed
    },
    async submitGridChanges() {
      if (!this.pendingChangeCount || !this.versionNo) return
      this.gridSubmitting = true
      const changes = Object.values(this.pendingChanges)
      try {
        const res = await submitPpGrid(this.versionNo, this.activeSheetKind, changes)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const d = res.data?.data || {}
        this.lastSubmit = `网页提交：${d.submitter || this.submitterName} · 更新 ${d.cellsPatched || changes.length} 格`
        ElMessage.success('提交成功')
        this.pendingChanges = {}
        await this.selectSheet(this.activeSheetKey)
      } catch (e) {
        this.lastError = readPvaError(e)
        ElMessage.error(this.lastError)
      } finally {
        this.gridSubmitting = false
      }
    },
    togglePastPeriods() {
      const next = !this.expandPastPeriods
      this.expandPastPeriods = next
      this.$nextTick(() => {
        this.$refs.sheetTable?.doLayout?.()
        if (!next) {
          const wrap = this.tableScrollWrap()
          if (wrap) wrap.scrollLeft = 0
        }
      })
    },
    sheetPagingParams(kind, rowOffset) {
      if (kind !== 'yield' && kind !== 'detail') return undefined
      return { rowOffset: rowOffset || 0, rowLimit: PAGED_SHEET_ROW_LIMIT }
    },
    applySheetPayload(data, kind, append) {
      const k = kind || data.sheetKind || ''
      if (!append) {
        this.fixedColumns = data.fixedColumns || []
        this.periodColumns = data.periodColumns || []
        this.expandPastPeriods = false
        this.pendingChanges = {}
      }
      this.sheetTotalRows = data.totalRowCount != null ? data.totalRowCount : (data.rowCount || 0)
      this.sheetHasMore = !!data.hasMoreRows
      const raw = data.rows || []
      const pageLines = data.rowCount != null ? data.rowCount : raw.length
      if (append) {
        this.sheetLineOffset += pageLines
      } else {
        this.sheetLineOffset = pageLines
      }
      if (k === 'beta') {
        const filled = carryDownRows(raw)
        this.mergeSpans = buildMergeSpans(filled, MERGE_COLUMN_KEYS)
        this.sheetRows = rowsForMergeDisplay(filled)
      } else if (k === 'detail') {
        this.sheetRows = append ? this.sheetRows.concat(raw) : raw
        const filled = carryDownRows(this.sheetRows)
        this.mergeSpans = buildMergeSpans(filled, MERGE_COLUMN_KEYS)
        this.sheetRows = rowsForMergeDisplay(filled)
      } else if (k === 'yield') {
        this.sheetRows = append ? this.sheetRows.concat(raw) : raw
        this.mergeSpans = {}
      } else if (append) {
        this.sheetRows = this.sheetRows.concat(raw)
      } else {
        this.sheetRows = raw
      }
    },
    tableScrollWrap() {
      const table = this.$refs.sheetTable
      if (!table) return null
      const bw = table.$refs && table.$refs.bodyWrapper
      if (bw) return bw
      const sb = table.$refs && table.$refs.scrollBarRef
      if (sb && sb.wrapRef) return sb.wrapRef
      return table.$el ? table.$el.querySelector('.el-scrollbar__wrap') : null
    },
    attachGridScroll() {
      this.detachGridScroll()
      if (!this.sheetUsesPaging) return
      this.$nextTick(() => {
        const wrap = this.tableScrollWrap()
        if (wrap) {
          this._gridScrollEl = wrap
          wrap.addEventListener('scroll', this.onGridScroll, { passive: true })
        }
      })
    },
    detachGridScroll() {
      if (this._gridScrollEl) {
        this._gridScrollEl.removeEventListener('scroll', this.onGridScroll)
        this._gridScrollEl = null
      }
    },
    onGridScroll(e) {
      if (!this.sheetHasMore || this.sheetLoadingMore || this.sheetLoading) return
      const el = e.target
      if (el.scrollHeight - el.scrollTop - el.clientHeight < 160) {
        this.loadMoreSheetRows()
      }
    },
    async loadMoreSheetRows() {
      if (!this.sheetHasMore || !this.sheetUsesPaging || !this.versionNo) return
      this.sheetLoadingMore = true
      const seq = this.sheetLoadSeq
      const kind = this.activeSheetKind
      try {
        const res = await getPpSheetData(
          this.versionNo,
          this.activeSheetKey,
          this.sheetPagingParams(kind, this.sheetLineOffset),
          this.isSummaryPage
        )
        if (seq !== this.sheetLoadSeq) return
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        this.applySheetPayload(res.data?.data || {}, kind, true)
        this.$nextTick(() => this.attachGridScroll())
      } catch (e) {
        this.lastError = readPvaError(e)
      } finally {
        if (seq === this.sheetLoadSeq) this.sheetLoadingMore = false
      }
    },
    async selectSheet(key) {
      if (!key || !this.versionNo) return
      if (key === this.activeSheetKey && this.sheetRows.length && !this.sheetLoading) return
      const seq = ++this.sheetLoadSeq
      this.detachGridScroll()
      this.activeSheetKey = key
      const tab = this.sheetTabs.find((t) => t.key === key)
      this.activeSheetName = tab ? tab.name : key
      this.activeSheetKind = tab?.kind || sheetKindFromKey(key)
      this.sheetLoading = true
      this.sheetRows = []
      this.mergeSpans = {}
      this.sheetHasMore = false
      this.sheetTotalRows = 0
      this.sheetLineOffset = 0
      try {
        const kind = this.activeSheetKind
        const res = await getPpSheetData(this.versionNo, key, this.sheetPagingParams(kind, 0), this.isSummaryPage)
        if (seq !== this.sheetLoadSeq) return
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const data = res.data?.data || {}
        this.activeSheetKind = data.sheetKind || kind
        this.applySheetPayload(data, this.activeSheetKind, false)
        this.attachGridScroll()
      } catch (e) {
        if (seq !== this.sheetLoadSeq) return
        this.clearSheetGrid()
        this.lastError = readPvaError(e)
      } finally {
        if (seq === this.sheetLoadSeq) this.sheetLoading = false
      }
    },
    clearSheetGrid() {
      this.detachGridScroll()
      this.activeSheetKey = ''
      this.activeSheetKind = ''
      this.activeSheetName = ''
      this.fixedColumns = []
      this.periodColumns = []
      this.sheetRows = []
      this.mergeSpans = {}
      this.sheetHasMore = false
      this.sheetTotalRows = 0
      this.sheetLineOffset = 0
    },
    sheetSpanMethod({ column, rowIndex }) {
      const prop = column.property
      if (!prop || !this.mergeSpans[prop]) {
        return { rowspan: 1, colspan: 1 }
      }
      const rowspan = this.mergeSpans[prop][rowIndex]
      if (rowspan === 0) {
        return { rowspan: 0, colspan: 0 }
      }
      return { rowspan: rowspan || 1, colspan: 1 }
    },
    async loadDiff() {
      if (!this.versionNo) {
        this.diff = null
        return
      }
      try {
        const res = await getPpDiff(this.versionNo, this.compareVersionNo || undefined, this.isSummaryPage)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        this.diff = res.data?.data || null
        if (this.diff?.compareVersion && !this.compareVersionNo) {
          const has = this.versionOptions.some((o) => o.value === this.diff.compareVersion)
          if (has) this.compareVersionNo = this.diff.compareVersion
        }
      } catch (e) {
        this.diff = null
      }
    },
    async doExportWorkbook() {
      if (this.isSummaryPage && this.canFullExport) {
        this.exporting = true
        const loading = ElLoading.service({ lock: true, text: '正在生成 Excel（全量约 1～3 分钟）…' })
        try {
          await exportPpExcel(this.versionNo, this.projectType, 'full')
          ElMessage.success('已开始下载')
        } catch (e) {
          this.lastError = readPvaError(e)
          ElMessage.error(this.lastError)
        } finally {
          loading.close()
          this.exporting = false
        }
      } else if (this.isPersonalPage && this.canPcSubmit) {
        this.exportingPc = true
        const loading = ElLoading.service({ lock: true, text: '正在生成 Excel（含宏 .xlsm，约 1～2 分钟）…' })
        try {
          await exportPpExcel(this.versionNo, '', 'pc')
          ElMessage.success('已开始下载')
        } catch (e) {
          this.lastError = readPvaError(e)
          ElMessage.error(this.lastError)
        } finally {
          loading.close()
          this.exportingPc = false
        }
      }
    },
    formatMetaVal(val, numeric) {
      if (numeric) return this.formatNum(val)
      return val == null || val === '' ? '' : String(val)
    },
    onFileChange(file) {
      this.selectedFile = file?.raw || null
      this.selectedFileName = file?.name || (this.selectedFile && this.selectedFile.name) || ''
    },
    onUploadExceed(files) {
      const upload = this.$refs.uploadRef
      if (!upload || !files?.length) return
      upload.clearFiles()
      upload.handleStart(files[0])
      this.selectedFile = files[0]
      this.selectedFileName = files[0]?.name || ''
    },
    resetUpload() {
      this.selectedFile = null
      this.selectedFileName = ''
      this.uploadKey += 1
    },
    async doImport() {
      if (!this.selectedFile) return
      this.importing = true
      this.lastError = ''
      const loading = ElLoading.service({ lock: true, text: '正在导入…' })
      try {
        const res = await importPpExcel(this.selectedFile)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const data = res.data?.data || {}
        this.versionNo = data.versionNo || this.versionNo
        this.lastImport = `已写入版本 ${data.versionNo}`
        this.resetUpload()
        await this.loadMeta()
      } catch (e) {
        this.lastError = readPvaError(e)
        ElMessage.error(this.lastError)
      } finally {
        loading.close()
        this.importing = false
      }
    },
    async onSubmitFile(file) {
      const raw = file?.raw
      if (!raw || !this.versionNo) return
      this.submitting = true
      try {
        const res = await submitPpExcel(raw, this.versionNo)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const d = res.data?.data || {}
        this.lastSubmit = `提交：更新 ${d.updated} 行，${d.cellsPatched} 格`
        ElMessage.success('提交成功')
        await this.selectSheet(this.activeSheetKey)
        if (this.diffDrawer) await this.loadDiff()
      } catch (e) {
        this.lastError = readPvaError(e)
        ElMessage.error(this.lastError)
      } finally {
        this.submitting = false
      }
    },
    formatNum(val) {
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n)) return String(val)
      return Number.isInteger(n) ? String(n) : n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    },
    netClass(val) {
      if (val == null || Number(val) === 0) return ''
      return Number(val) > 0 ? 'diff-up' : 'diff-down'
    }
  }
}

function normalizePcName(s) {
  return String(s || '')
    .trim()
    .toLowerCase()
    .replace(/\s+/g, '')
}

function formatTime(t) {
  if (!t) return ''
  const s = String(t)
  return s.length >= 19 ? s.slice(0, 19).replace('T', ' ') : s
}

function sheetKindFromKey(key) {
  if (key === 'yield' || key === 'detail') return key
  if (key && String(key).startsWith('beta:')) return 'beta'
  return ''
}

function isWeekPeriodCol(col) {
  if (!col) return false
  const kind = col.kind || ''
  if (kind === 'WEEK') return true
  if (kind && kind !== 'WEEK') return false
  return !!parsePeriodColDate(col)
}

function periodColDateLabel(col) {
  if (!col) return ''
  const d = parsePeriodColDate(col)
  if (!d) return String(col.label || '').trim()
  return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`
}

/** 周列：查询日之前的折叠；无 periodDate 时从 label 如 2026/1/8 解析。 */
function parsePeriodColDate(col) {
  if (col.periodDate) {
    const p = String(col.periodDate).slice(0, 10)
    const t = Date.parse(p)
    if (!Number.isNaN(t)) return new Date(t)
  }
  const label = String(col.label || '').trim()
  const m = label.match(/^(\d{4})\/(\d{1,2})\/(\d{1,2})/)
  if (!m) return null
  return new Date(Number(m[1]), Number(m[2]) - 1, Number(m[3]))
}
</script>

<style scoped>
.pp-page {
  --pp-primary: #6b9fd4;
  --pp-primary-dark: #5a8fc4;
  --pp-primary-mid: #8eb5d9;
  --pp-primary-soft: #eef4fa;
  --pp-accent: #4a8fd4;
  --pp-border: #dce6f0;
  --pp-text: #3d5a73;
  --pp-title: #2f6fad;
  --pp-muted: #6b7f92;
  min-height: 100vh;
  width: 100%;
  max-width: 100%;
  background: #f3f6fa;
  padding: 16px 20px 20px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  gap: 12px;
  --el-table-header-bg-color: var(--pp-primary);
  --el-table-header-text-color: #fff;
  --el-table-row-hover-bg-color: var(--pp-primary-soft);
  --el-table-border-color: #d8e2ec;
}
.pp-header {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-end;
  justify-content: space-between;
  gap: 14px 20px;
  padding: 0;
  background: #fff;
  border: 1px solid var(--pp-border);
  border-radius: 12px;
  box-shadow: 0 2px 10px rgb(107 159 212 / 10%);
  overflow: hidden;
}
.pp-header-main {
  flex: 1;
  min-width: 200px;
  padding: 16px 20px 18px;
  background: linear-gradient(105deg, #eef5fc 0%, #f8fbfe 48%, #fff 100%);
  border-bottom: 3px solid rgb(107 159 212 / 35%);
}
.pp-title {
  margin: 0 0 6px;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.3px;
  color: var(--pp-title);
}
.pp-subtitle {
  margin: 0;
  font-size: 13px;
  color: var(--pp-muted);
  line-height: 1.45;
}
.pp-header-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 10px;
  padding: 12px 16px 14px;
  margin: 0;
  background: #fff;
  border-top: 1px solid #eef2f7;
}
@media (min-width: 900px) {
  .pp-header {
    flex-wrap: nowrap;
    align-items: stretch;
  }
  .pp-header-actions {
    flex: 0 1 auto;
    align-self: center;
    border-top: none;
    border-left: 1px solid #eef2f7;
    padding: 18px 18px 18px 16px;
  }
}
.pp-selected-file {
  max-width: 220px;
  font-size: 12px;
  color: var(--pp-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.pp-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--pp-muted);
}
.pp-version-select {
  width: 248px;
}
.pp-flash {
  flex-shrink: 0;
  border-radius: 8px;
}
.pp-workbook {
  flex: 1;
  min-height: calc(100vh - 132px);
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid var(--pp-border);
  border-radius: 10px;
  box-shadow: 0 2px 8px rgb(31 78 121 / 6%);
  overflow: hidden;
}
.pp-sheet-title {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px 12px;
  padding: 10px 16px;
  background: linear-gradient(90deg, #e8f2fa 0%, #f2f7fc 100%);
  border-bottom: 1px solid var(--pp-border);
}
.pp-sheet-title-name {
  font-size: 15px;
  font-weight: 700;
  color: var(--pp-title);
  letter-spacing: 0.2px;
}
.pp-sheet-title-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: flex-end;
  gap: 6px 8px;
  flex: 1;
  min-width: 0;
}
.pp-meta-chip {
  display: inline-block;
  padding: 3px 10px;
  font-size: 11px;
  font-weight: 500;
  line-height: 1.35;
  color: var(--pp-text);
  background: rgb(255 255 255 / 75%);
  border: 1px solid rgb(107 159 212 / 28%);
  border-radius: 999px;
  white-space: nowrap;
}
.pp-meta-chip--edit {
  background: #fff8ef;
  border-color: #f0d9b8;
  color: #8a5a28;
}
.pp-sheet-submit-btn {
  flex-shrink: 0;
  font-weight: 600;
}
.outline-cell {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  max-width: 100%;
  cursor: pointer;
}
.outline-btn {
  flex: none;
  width: 18px;
  height: 18px;
  padding: 0;
  border: 1px solid #8aa0b8;
  border-radius: 3px;
  background: #fff;
  color: #1b3c6b;
  font-size: 12px;
  line-height: 16px;
  cursor: pointer;
}
.col-outline {
  justify-content: center;
}
.pp-page :deep(.pp-grid th .outline-btn) {
  border-color: rgb(255 255 255 / 70%);
  background: #fff;
  color: var(--pp-accent);
}
.pp-past-stub {
  color: #9aa0a6;
  user-select: none;
}
.pp-fold-head {
  flex-wrap: nowrap;
  justify-content: center;
}
.pp-fold-head-label {
  font-size: 11px;
  font-weight: 600;
  line-height: 1.2;
  white-space: nowrap;
}
.pp-page :deep(.pp-fold-anchor-cell) {
  background: #f0f5fb !important;
}
.pp-grid-wrap {
  flex: 1;
  min-height: 0;
  padding: 10px 12px 12px;
  overflow: hidden;
  background: #fafbfc;
}
.pp-load-more {
  flex-shrink: 0;
  text-align: center;
  padding: 8px 12px 12px;
  border-top: 1px solid #e4ebf2;
  background: #f4f7fb;
}
.pp-grid {
  width: 100%;
  border-radius: 6px;
  overflow: hidden;
}
.pp-page :deep(.pp-grid.el-table) {
  font-size: 12px;
  --el-table-header-bg-color: var(--pp-primary);
}
.pp-page :deep(.pp-grid th.el-table__cell) {
  font-weight: 600;
  height: 36px;
  padding: 6px 8px;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-fixed) {
  background: #7aa3cc !important;
  color: #fff !important;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-period) {
  background: var(--pp-primary) !important;
  color: #fff !important;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-fold) {
  background: var(--pp-primary-mid) !important;
  color: #fff !important;
}
.pp-page :deep(.pp-grid td.el-table__cell) {
  padding: 4px 8px;
  height: 30px;
}
.pp-page :deep(.pp-grid .el-table__body tr.el-table__row--striped td.el-table__cell) {
  background: #f7fafd;
}
.pp-cell-input {
  width: 100%;
  box-sizing: border-box;
  border: 1px solid var(--pp-primary-mid);
  border-radius: 4px;
  padding: 3px 6px;
  font-size: 12px;
  text-align: right;
  background: #fff;
  transition: border-color 0.15s, box-shadow 0.15s;
}
.pp-cell-input:focus {
  outline: none;
  border-color: var(--pp-primary);
  box-shadow: 0 0 0 2px rgb(31 78 121 / 15%);
}
.pp-grid :deep(.el-table__cell) {
  vertical-align: middle;
}
.pp-sheet-bar {
  display: flex;
  flex-wrap: nowrap;
  overflow-x: auto;
  gap: 2px;
  background: #f0f4f9;
  border-bottom: 1px solid var(--pp-border);
  padding: 6px 8px 0;
  min-height: 38px;
  align-items: flex-end;
  flex-shrink: 0;
}
.pp-sheet-tab {
  flex-shrink: 0;
  border: 1px solid #d4e0ec;
  border-bottom: none;
  border-radius: 6px 6px 0 0;
  background: #e6eef6;
  color: var(--pp-muted);
  font-size: 12px;
  font-weight: 500;
  padding: 7px 16px 8px;
  cursor: pointer;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  transition: background 0.15s, color 0.15s;
}
.pp-sheet-tab:hover {
  background: #eef4fa;
  color: var(--pp-text);
}
.pp-sheet-tab--active {
  background: #fff;
  color: var(--pp-title);
  font-weight: 700;
  border-color: var(--pp-border);
  box-shadow: 0 -1px 0 #fff;
  margin-bottom: -1px;
  padding-bottom: 9px;
}
.pp-sheet-tab:disabled {
  opacity: 0.55;
  cursor: wait;
}
.pp-empty {
  padding: 32px;
  text-align: center;
  color: #5f6368;
}
.pp-diff-drawer {
  padding: 0 4px;
}
.pp-diff-control {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.pp-diff-hint {
  margin: 0 0 10px;
  font-size: 12px;
  color: #5f6368;
  line-height: 1.45;
}
.pp-summary {
  display: flex;
  gap: 10px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}
.pp-summary-item {
  padding: 10px 14px;
  border-radius: 8px;
  background: #f4f7fb;
  border: 1px solid #e4ebf2;
}
.pp-summary-label {
  display: block;
  font-size: 11px;
  font-weight: 600;
  color: var(--pp-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}
.pp-summary-cur {
  background: #e8f5ee;
  border-color: #b8dfc8;
}
.pp-summary-prev {
  background: #fef7e0;
  border-color: #f0dfa8;
}
.pp-diff-table :deep(.diff-up) {
  color: #137333;
  font-weight: 600;
}
.pp-diff-table :deep(.diff-down) {
  color: #c5221f;
  font-weight: 600;
}
</style>
