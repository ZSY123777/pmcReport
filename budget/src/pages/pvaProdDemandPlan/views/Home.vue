<template>
  <div class="pp-page">
    <header class="pp-header">
      <div class="pp-header-main">
        <div class="pp-title-row">
          <h1 class="pp-title">{{ pageTitle }}</h1>
          <button
            v-if="isSummaryPage || isPersonalPage"
            type="button"
            class="pp-logic-btn"
            @click="logicOpen = true"
          >
            逻辑说明
          </button>
        </div>
        <p class="pp-subtitle">{{ scopeLabel || '未登录' }} · 示例 {{ currentVersion }}</p>
        <el-dialog
          v-model="logicOpen"
          :title="(isPersonalPage ? '个人' : '汇总') + ' · 填写逻辑'"
          width="860px"
          append-to-body
          class="pp-logic-dialog"
        >
          <p class="pp-logic-cap">默认有值填值，下面是没有手填值时的算法。</p>
          <table class="pp-logic-table">
            <colgroup>
              <col class="pp-logic-col-scope" />
              <col class="pp-logic-col-row" />
              <col />
            </colgroup>
            <thead>
              <tr>
                <th>范围</th>
                <th>行</th>
                <th>填写方式</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="(rule, i) in fillRules" :key="i">
                <td v-if="rule.span" :rowspan="rule.span">{{ rule.scope }}</td>
                <td>{{ rule.row }}</td>
                <td>{{ rule.how }}</td>
              </tr>
            </tbody>
          </table>
        </el-dialog>
      </div>
      <div class="pp-header-actions">
        <span class="pp-label">版本</span>
        <el-select v-model="versionNo" filterable class="pp-version-select" @change="onVersionChange">
          <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
        </el-select>
        <el-button
          v-if="isSummaryPage || (isPersonalPage && canPcSubmit)"
          type="primary"
          :loading="exporting || exportingPc"
          :disabled="!versionNo"
          @click="doExportWorkbook"
        >
          导出 Excel
        </el-button>
        <template v-if="isPersonalPage && versionEditable">
          <el-upload
            :key="personalImportKey"
            ref="personalUploadRef"
            :show-file-list="false"
            accept=".xlsx,.xls"
            :auto-upload="false"
            :limit="1"
            :disabled="submitting || !versionNo"
            :on-change="onPersonalImportPick"
            :on-exceed="onPersonalImportExceed"
          >
            <el-button :disabled="submitting || !versionNo">选文件</el-button>
          </el-upload>
          <el-button
            type="warning"
            :loading="submitting"
            :disabled="!personalSubmitFile || !versionNo"
            @click="doPersonalSubmit"
          >
            提交
          </el-button>
          <span v-if="personalSubmitFileName" class="pp-selected-file" :title="personalSubmitFileName">
            已选：{{ personalSubmitFileName }}
          </span>
        </template>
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
        <el-button v-if="isSummaryPage || isPersonalPage" link type="primary" @click="diffDrawer = true">周次差异</el-button>
        <el-tag :type="backendOk ? 'success' : 'danger'" effect="light" round size="small">
          {{ backendOk ? 'API' : '8082' }}
        </el-tag>
      </div>
    </header>

    <section v-if="isPersonalPage" class="pp-guide" aria-label="个人操作说明">
      <div class="pp-guide-row pp-guide-row--ops">
        <span class="pp-guide-tag">个人 · 操作</span>
        <ol class="pp-flow">
          <li v-for="(step, i) in guideOpsSteps" :key="'op-' + i" class="pp-flow-step">
            <span class="pp-flow-line">
              <span class="pp-flow-title">{{ step.title }}</span><span v-if="step.hint" class="pp-flow-hint"> · {{ step.hint }}</span>
            </span>
          </li>
        </ol>
      </div>
      <div class="pp-guide-row pp-guide-row--logic">
        <span class="pp-guide-tag pp-guide-tag--logic">个人 · 填写逻辑</span>
        <ol class="pp-flow pp-flow--logic">
          <li v-for="(step, i) in guideLogicSteps" :key="'lg-' + i" class="pp-flow-step pp-flow-step--logic">
            <span class="pp-flow-line">
              <span class="pp-flow-title">{{ step.title }}</span><span v-if="step.hint" class="pp-flow-hint"> · {{ step.hint }}</span>
            </span>
          </li>
        </ol>
      </div>
    </section>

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
      v-if="isPersonalPage && canPcSubmit && !versionEditable"
      type="warning"
      show-icon
      :closable="false"
      class="pp-flash"
      title="历史版本只读，仅供参考。切回最新版本后才能网页修改、导出或 Excel 导入提交。"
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
        <span v-if="sheetHint" class="pp-meta-chip">{{ sheetHint }}</span>
        <template v-if="activeSheetKind === 'diff' && isSummaryPage">
          <span class="pp-label pp-compare-inline">对比版</span>
          <el-select
            v-model="compareVersionNo"
            filterable
            clearable
            class="pp-version-select pp-compare-inline-select"
            placeholder="默认上一周次"
            @change="onCompareVersionChange"
          >
            <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
          </el-select>
        </template>
        <el-input
          v-model="sheetQuery"
          class="pp-sheet-search"
          clearable
          placeholder="模糊搜索项目、代码、厂区、PC、姓名"
          @input="onSheetQueryInput"
          @clear="onSheetQueryInput"
        />
        <div class="pp-sheet-title-meta">
          <span v-if="sheetUsesPaging && sheetTotalRows" class="pp-meta-chip">
            已加载 {{ sheetLineOffset }} / {{ sheetTotalRows }} 行
            <template v-if="sheetHasMore"> · 可滚动加载</template>
          </span>
          <span v-if="sheetGridEditable" class="pp-meta-chip pp-meta-chip--edit">
            {{ editableFromLabel }} 起可改 · 提交 {{ submitterName }}
          </span>
          <span v-else-if="isPersonalPage && canPcSubmit && (activeSheetKind === 'yield' || activeSheetKind === 'detail')" class="pp-meta-chip">
            历史版本只读
          </span>
          <span v-else-if="isSummaryPage && (activeSheetKind === 'yield' || activeSheetKind === 'detail')" class="pp-meta-chip">
            汇总只读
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
        <div
          v-if="showWeekFoldControl"
          class="pp-period-fold-strip"
          :style="{ paddingLeft: periodFoldStripPadPx + 'px' }"
        >
          <button
            type="button"
            class="pp-outline-btn-top"
            :title="(expandPastPeriods ? '收起 ' : '展开 ') + pastFoldRangeLabel"
            :aria-label="(expandPastPeriods ? '收起历史周列 ' : '展开历史周列 ') + pastFoldRangeLabel"
            @click="togglePastPeriods"
          >
            {{ expandPastPeriods ? '−' : '+' }}
          </button>
          <span v-if="pastFoldRangeLabel" class="pp-grid-fold-label">{{ pastFoldRangeLabel }}</span>
        </div>
        <el-table
          ref="sheetTable"
          :key="activeSheetKey || 'empty'"
          v-loading="sheetLoading"
          :data="sheetRows"
          border
          :stripe="!mergeGrid"
          :size="activeSheetKind === 'diff' ? 'default' : 'small'"
          height="100%"
          class="pp-grid"
          :class="{ 'pp-grid--diff': activeSheetKind === 'diff' }"
          empty-text="当前 Sheet 无数据"
          :header-cell-class-name="gridHeaderCellClass"
          :cell-class-name="gridBodyCellClass"
          :row-class-name="gridRowClassName"
          :span-method="mergeGrid ? sheetSpanMethod : undefined"
        >
          <el-table-column
            v-for="col in fixedColumns"
            :key="col.key"
            :prop="col.key"
            :label="col.label"
            :min-width="activeSheetKind === 'diff' ? diffFixedColWidth(col) : fixedColWidth(col)"
            :header-align="activeSheetKind === 'diff' ? 'left' : 'center'"
            :fixed="activeSheetKind === 'diff' ? false : 'left'"
            show-overflow-tooltip
          >
            <template v-if="activeSheetKind === 'diff'" #default="{ row }">
              {{ formatDiffMetaCell(row, col) }}
            </template>
          </el-table-column>
          <el-table-column
            v-for="col in periodPrefixColumns"
            :key="'pre-' + col.key"
            :prop="col.key"
            :label="col.label"
            :min-width="activeSheetKind === 'diff' ? diffColWidth(col) : periodColWidth(col)"
            header-align="center"
            align="right"
            :fixed="activeSheetKind === 'diff' ? false : 'left'"
            show-overflow-tooltip
          >
            <template #header>
              <span class="pp-period-head" :title="periodHeaderTitle(col)">{{ col.label }}</span>
            </template>
            <template #default="{ row }">
              <span
                v-if="activeSheetKind === 'diff'"
                class="pp-diff-num"
                :class="diffCellClass(col.key, row[col.key])"
              >{{ formatDiffGridCell(row, col) }}</span>
              <span
                v-else
                class="pp-cell"
                :class="{
                  'pp-cell--locked': isLockedFormulaCell(row, col),
                  'pp-cell--edit': canEditPeriodCell(row, col),
                }"
                :title="cellTitle(row, col)"
                @contextmenu="onCellContextMenu($event, row, col)"
              >
                <input
                  v-if="canEditPeriodCell(row, col)"
                  :key="periodInputKey(row, col)"
                  class="pp-cell-input"
                  :value="periodCellInputValue(row, col)"
                  @input="onPeriodCellInput(row, col, $event.target.value)"
                  @change="onPeriodCellCommit(row, col, $event.target.value)"
                  @keydown.enter.prevent="onPeriodCellEnter($event, row, col)"
                  @paste="onPeriodPaste($event, row, col)"
                >
                <span v-else :key="'f-' + detailLinkTick + '-' + col.key">{{ formatPeriodCell(row, col) }}</span>
                <i v-if="cellNote(row, col)" class="pp-note-mark">注</i>
              </span>
            </template>
          </el-table-column>
          <el-table-column
            v-for="col in displayPeriodDataColumns"
            :key="'pd-' + col.key"
            :prop="col.key"
            :label="col.label"
            :min-width="activeSheetKind === 'diff' ? diffColWidth(col) : periodColWidth(col)"
            header-align="center"
            align="right"
            show-overflow-tooltip
          >
            <template #header>
              <span class="pp-period-head" :title="periodHeaderTitle(col)">{{ col.label }}</span>
            </template>
            <template #default="{ row }">
              <span
                v-if="activeSheetKind === 'diff'"
                class="pp-diff-num"
                :class="diffCellClass(col.key, row[col.key])"
              >{{ formatDiffGridCell(row, col) }}</span>
              <span
                v-else
                class="pp-cell"
                :class="{
                  'pp-cell--locked': isLockedFormulaCell(row, col),
                  'pp-cell--edit': canEditPeriodCell(row, col),
                }"
                :title="cellTitle(row, col)"
                @contextmenu="onCellContextMenu($event, row, col)"
              >
                <input
                  v-if="canEditPeriodCell(row, col)"
                  :key="periodInputKey(row, col)"
                  class="pp-cell-input"
                  :value="periodCellInputValue(row, col)"
                  @input="onPeriodCellInput(row, col, $event.target.value)"
                  @change="onPeriodCellCommit(row, col, $event.target.value)"
                  @keydown.enter.prevent="onPeriodCellEnter($event, row, col)"
                  @paste="onPeriodPaste($event, row, col)"
                >
                <span v-else :key="'f-' + detailLinkTick + '-' + col.key">{{ formatPeriodCell(row, col) }}</span>
                <i v-if="cellNote(row, col)" class="pp-note-mark">注</i>
              </span>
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

    <el-dialog
      v-model="noteDialogVisible"
      title="增加批注"
      width="420px"
      append-to-body
      :close-on-click-modal="false"
      @opened="focusNoteBox"
    >
      <p class="pp-note-hint">回车或点确定后写入数据库。Shift+回车换行。批注可选；公式格也可直接改数后一键提交。</p>
      <textarea
        ref="noteBox"
        v-model="noteDraft"
        class="pp-note-box"
        rows="5"
        placeholder="填写批注"
        @keydown="onNoteKeydown"
      />
      <template #footer>
        <el-button @click="noteDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="noteSaving" @click="confirmNote">确定</el-button>
      </template>
    </el-dialog>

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
            @change="onCompareVersionChange"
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

const PP_COMPARE_BY_VERSION_KEY = 'ppProdDemandCompareByVersion'
import { parseQtyNumber, qtyDisplay, qtyExact, qtyTitle } from '../ppQtyFormat'
import {
  editableFromMs,
  foldCutMsFromGridMeta,
  isWeekOpenForPersonalEdit,
  isRollupBandCol,
  isWeekPeriodCol,
  normalizePeriodColumns,
  numOf,
  parseIsoLocalMs,
  parsePeriodColDate,
  periodColDateLabel,
  refreshDetailRollups,
  rollupBodyClass,
  rollupHeaderClass
} from '../ppPeriodGrid'

/** 良率 / 投产明细：首屏分页 + 滚动加载。 */
const PAGED_SHEET_ROW_LIMIT = 60

/** 三行一组：项目+厂区+线别+制程 相同才合并；制程周期不合并。 */
const TRIO_KEYS = ['PC', 'ProductFamily', 'PM', 'ProjectName', 'ProjectCode', 'BatchQty', 'LineType', 'ProcessStage']
const PROJECT_CARRY_KEYS = ['PC', 'ProductFamily', 'PM', 'ProjectName', 'ProjectCode', 'PriorityLevel']
const MERGE_COLUMN_KEYS = TRIO_KEYS.concat(['PriorityLevel'])

function trioKey(row) {
  return TRIO_KEYS.map((k) => String(row?.[k] ?? '').trim()).join('\u0001')
}

function trioMergeFilled(key) {
  const parts = String(key || '').split('\u0001')
  if (parts.length < 8) return false
  const projectName = parts[3]
  const projectCode = parts[4]
  const batchQty = parts[5]
  const lineType = parts[6]
  const process = parts[7]
  return !!(projectName || projectCode) && !!batchQty && !!lineType && !!process
}

function trioFilled(key) {
  return String(key || '').split('\u0001').every((part) => part !== '')
}

function carryIdentity(rows) {
  const carry = {}
  return rows.map((row) => {
    const out = { ...row }
    for (const k of PROJECT_CARRY_KEYS) {
      const v = String(out[k] ?? '').trim()
      if (v !== '') carry[k] = out[k]
      else if (carry[k] !== undefined) out[k] = carry[k]
    }
    return out
  })
}

function buildTrioSpans(rows) {
  const map = {}
  for (const key of MERGE_COLUMN_KEYS) map[key] = new Array(rows.length).fill(1)
  let i = 0
  while (i < rows.length) {
    const key = trioKey(rows[i])
    let j = i + 1
    while (j < rows.length && trioKey(rows[j]) === key) j += 1
    if (trioMergeFilled(key) && j - i >= 2) {
      for (const col of MERGE_COLUMN_KEYS) {
        map[col][i] = j - i
        for (let k = i + 1; k < j; k++) map[col][k] = 0
      }
    }
    i = j
  }
  return map
}

const DIFF_META_KEYS = new Set(PP_DIFF_META_FIELDS.map((f) => f.key))

function splitDiffColumns(fixedCols, periodCols) {
  const fromFixed = fixedCols || []
  const fromPeriod = periodCols || []
  if (fromPeriod.length) {
    return { fixed: fromFixed, period: fromPeriod }
  }
  const fixed = []
  const period = []
  for (const col of fromFixed) {
    if (DIFF_META_KEYS.has(col.key)) fixed.push(col)
    else period.push(col)
  }
  return { fixed, period }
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
      sheetQuery: '',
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
      sheetHint: '',
      periodFoldFrom: '',
      periodFoldEnabled: true,
      editableFromApi: '',
      versionWeekStart: '',
      sheetHasMore: false,
      sheetLoadingMore: false,
      sheetLoading: false,
      selectedFile: null,
      selectedFileName: '',
      canFullUpload: false,
      canFullExport: false,
      canPcSubmit: false,
      latestVersion: '',
      restrictPc: '',
      submitterName: '',
      scopeLabel: '',
      pendingChanges: {},
      detailLinkTick: 0,
      yieldRates: {},
      detailProjectNames: [],
      detailProjectCodes: [],
      gridSubmitting: false,
      fillRules: FILL_RULES,
      logicOpen: false,
      noteDialogVisible: false,
      noteDraft: '',
      noteSaving: false,
      noteTarget: null,
      importing: false,
      exporting: false,
      exportingPc: false,
      submitting: false,
      personalSubmitFile: null,
      personalSubmitFileName: '',
      personalImportKey: 0,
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
    guideOpsSteps() {
      return PERSONAL_OPS_STEPS
    },
    guideLogicSteps() {
      return PERSONAL_LOGIC_STEPS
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
    versionEditable() {
      if (!this.isPersonalPage || !this.canPcSubmit || !this.versionNo) return false
      const latest = this.latestVersion || (this.versionOptions[0] && this.versionOptions[0].value) || ''
      return this.versionNo === latest
    },
    editableCutMs() {
      const fromApi = parseIsoLocalMs(this.editableFromApi)
      if (fromApi != null) return fromApi
      return editableFromMs()
    },
    planBaseYear() {
      const v = String(this.versionNo || '').trim()
      const m = v.match(/^(20\d{2})/)
      return m ? Number(m[1]) : new Date().getFullYear()
    },
    editableFromLabel() {
      const d = new Date(this.editableCutMs)
      return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`
    },
    sheetGridEditable() {
      return this.versionEditable
        && (this.activeSheetKind === 'yield' || this.activeSheetKind === 'detail')
    },
    periodFoldCutMs() {
      if (this.activeSheetKind === 'yield' || this.activeSheetKind === 'detail') {
        const fb = foldCutMsFromGridMeta(
          { periodFoldFrom: this.periodFoldFrom, periodFoldEnabled: this.periodFoldEnabled },
          this.excelKeepMs
        )
        if (this.isPersonalPage && this.versionEditable) {
          return this.editableCutMs
        }
        return fb
      }
      return this.excelKeepMs
    },
    detailLinkAnchorMs() {
      if (this.isPersonalPage && this.versionEditable) return this.editableCutMs
      const v = parseIsoLocalMs(this.versionWeekStart)
      if (v != null) return v
      return this.queryAnchorMs
    },
    showWeekFoldControl() {
      if (!this.pastPeriodColumns.length) return false
      return this.activeSheetKind === 'detail' || this.activeSheetKind === 'yield'
    },
    /** 左侧固定元数据列总宽，用于把「+」对齐到 Total/周列上方（非表头行内）。 */
    periodFoldStripPadPx() {
      if (this.activeSheetKind === 'diff') return 0
      let w = 0
      for (const col of this.fixedColumns || []) {
        w += Number(this.fixedColWidth(col)) || Number(col.width) || 72
      }
      for (const col of this.periodPrefixColumns || []) {
        w += Number(this.periodColWidth(col)) || 72
      }
      return Math.max(0, w - 36)
    },
    displayPeriodDataColumns() {
      if (this.activeSheetKind === 'diff') {
        return this.periodColumns || []
      }
      const cols = []
      const cut = this.periodFoldCutMs
      if (this.expandPastPeriods) {
        cols.push(...this.pastPeriodColumns)
      }
      for (const col of this.periodSuffixColumns) {
        if (!this.expandPastPeriods && isWeekPeriodCol(col)) {
          const d = parsePeriodColDate(col)
          if (d && d.getTime() < cut) continue
        }
        cols.push(col)
      }
      return cols
    },
    pendingChangeCount() {
      return Object.keys(this.pendingChanges).length
    },
    queryAnchorMs() {
      const d = new Date()
      return new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime()
    },
    excelKeepMs() {
      const d = new Date()
      return new Date(d.getFullYear(), d.getMonth() - 1, 1).getTime()
    },
    queryDateLabel() {
      const d = new Date(this.queryAnchorMs)
      const pad = (n) => String(n).padStart(2, '0')
      return `${d.getFullYear()}/${d.getMonth() + 1}/${d.getDate()}`
    },
    periodDisplaySplit() {
      const cols = this.periodColumns || []
      const cut = this.periodFoldCutMs
      let firstWeek = -1
      let firstKeep = -1
      cols.forEach((col, i) => {
        if (!isWeekPeriodCol(col)) return
        const dt = parsePeriodColDate(col)
        if (!dt) return
        if (firstWeek < 0) firstWeek = i
        if (firstKeep < 0 && dt.getTime() >= cut) firstKeep = i
      })
      if (firstWeek < 0) {
        return { prefix: cols, pastWeeks: [], suffix: [] }
      }
      if (firstKeep < 0) firstKeep = cols.length
      if (firstKeep <= firstWeek) {
        return { prefix: cols.slice(0, firstWeek), pastWeeks: [], suffix: cols.slice(firstWeek) }
      }
      return {
        prefix: cols.slice(0, firstWeek),
        pastWeeks: cols.slice(firstWeek, firstKeep),
        suffix: cols.slice(firstKeep)
      }
    },
    periodPrefixColumns() {
      if (this.activeSheetKind === 'diff') return []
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
    }
  },
  watch: {
    diffDrawer(open) {
      if (open && this.versionNo) {
        this.loadDiff()
      } else if (!open && this.versionNo && this.activeSheetKind === 'diff') {
        this.selectSheet(this.activeSheetKey, true)
      }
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
    window.addEventListener('resize', this.onPageResize)
  },
  beforeUnmount() {
    window.removeEventListener('resize', this.onPageResize)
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
        this.latestVersion = data.latestVersion || (this.versionOptions[0] && this.versionOptions[0].value) || ''
        this.restrictPc = data.restrictPc || ''
        this.submitterName = data.submitterName || data.scopeLabel || ''
        this.scopeLabel = data.scopeLabel || ''
        if (!this.versionNo && this.versionOptions.length) {
          this.versionNo = this.versionOptions[0].value
        }
        this.compareVersionNo = this.readStoredCompare(this.versionNo)
        await this.loadPreview()
        await this.loadSheetTabs(true)
      } catch (e) {
        this.lastError = readPvaError(e)
      }
    },
    onVersionChange() {
      this.compareVersionNo = this.readStoredCompare(this.versionNo)
      this.sheetQuery = ''
      this.loadPreview()
      this.loadSheetTabs(true)
    },
    onSheetQueryInput() {
      clearTimeout(this._sheetQueryTimer)
      this._sheetQueryTimer = setTimeout(() => {
        if (this.activeSheetKey) this.selectSheet(this.activeSheetKey, true)
      }, 280)
    },
    sheetRequestParams(kind, rowOffset) {
      const paging = this.sheetPagingParams(kind, rowOffset) || {}
      const q = String(this.sheetQuery || '').trim()
      if (q) paging.q = q
      if (kind === 'diff' && this.compareVersionNo) {
        paging.compareVersionNo = this.compareVersionNo
      }
      return Object.keys(paging).length ? paging : undefined
    },
    readStoredCompare(versionNo) {
      if (!versionNo) return ''
      try {
        const raw = localStorage.getItem(PP_COMPARE_BY_VERSION_KEY)
        if (!raw) return ''
        const map = JSON.parse(raw)
        const hit = map && map[versionNo]
        return hit && this.versionOptions.some((o) => o.value === hit) ? hit : ''
      } catch {
        return ''
      }
    },
    saveStoredCompare(versionNo, compareVersionNo) {
      if (!versionNo) return
      try {
        const raw = localStorage.getItem(PP_COMPARE_BY_VERSION_KEY)
        const map = raw ? JSON.parse(raw) : {}
        if (compareVersionNo) {
          map[versionNo] = compareVersionNo
        } else {
          delete map[versionNo]
        }
        localStorage.setItem(PP_COMPARE_BY_VERSION_KEY, JSON.stringify(map))
      } catch {
        /* ignore quota */
      }
    },
    onCompareVersionChange() {
      this.saveStoredCompare(this.versionNo, this.compareVersionNo)
      this.loadDiff()
      if (this.activeSheetKind === 'diff') {
        this.selectSheet(this.activeSheetKey, true)
      }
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
          // 导入/切版本后必须强制重拉，否则同 sheet 会因缓存直接 return
          await this.selectSheet(keep ? this.activeSheetKey : this.sheetTabs[0].key, true)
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
      const cut = this.isPersonalPage && this.versionEditable ? this.editableCutMs : this.queryAnchorMs
      return d.getTime() < cut
    },
    periodColWidth(col) {
      const label = String(col?.label || '')
      return label.length > 8 ? 108 : 96
    },
    gridHeaderCellClass({ column }) {
      const prop = column?.property || column?.columnKey
      if (!prop) return 'pp-th-fold'
      if (this.fixedColumns.some((c) => c.key === prop)) return 'pp-th-fixed'
      const col = (this.periodColumns || []).find((c) => c.key === prop)
      const rollup = col ? rollupHeaderClass(col, this.planBaseYear) : ''
      if (rollup) return rollup
      return 'pp-th-period'
    },
    /** 表格级 cell-class-name（列上的函数不生效），与导出分色一致。 */
    gridBodyCellClass({ row, column }) {
      const prop = column?.property || column?.columnKey
      if (!prop) return ''
      if (this.fixedColumns.some((c) => c.key === prop)) {
        return this.fixedBodyCellClass({ row, column: { property: prop } })
      }
      return this.periodBodyCellClass({ row, column: { property: prop } })
    },
    isWeekEditableCol(col) {
      return isWeekPeriodCol(col)
    },
    fixedColWidth(col) {
      if (col?.key === 'PC') return 56
      if (col?.key === 'ProductFamily') return 64
      if (col?.key === 'ProjectCode') return 72
      if (col?.key === 'ProcessSub') return 56
      if (col?.key === 'PriorityLevel') return 56
      return col?.width
    },
    pcMatchesRow(row) {
      if (!this.restrictPc) return false
      const pc = String(row?.PC ?? '').trim()
      if (!pc) return false
      const mine = this.restrictPc.trim()
      const a = normalizePcName(mine)
      const b = normalizePcName(pc)
      return a === b || (b.length >= 2 && a.endsWith(b))
    },
    /** 与后端 yieldRowVisible 一致：PC 匹配，或项目名/代码在本人投产明细中。 */
    canEditYieldRow(row) {
      if (this.pcMatchesRow(row)) return true
      return this.yieldRowLinkedToMyDetail(row)
    },
    yieldRowLinkedToMyDetail(row) {
      const names = this.detailProjectNames || []
      const codes = this.detailProjectCodes || []
      const matchName = (label) => {
        const pn = String(label || '').trim()
        if (!pn) return false
        return names.some((d) => {
          const t = String(d || '').trim()
          if (!t) return false
          return pn === t || normalizePcName(pn) === normalizePcName(t)
            || pn.toLowerCase() === t.toLowerCase()
        })
      }
      if (matchName(row?.ProjectName)) return true
      const code = String(row?.ProjectCode ?? '').trim()
      if (!code) return false
      return codes.some((d) => {
        const t = String(d || '').trim()
        if (!t) return false
        return code === t || normalizePcName(code) === normalizePcName(t)
          || code.toLowerCase() === t.toLowerCase()
      })
    },
    canEditPeriodCell(row, col) {
      if (!this.sheetGridEditable || !this.isWeekEditableCol(col)) return false
      if (this.isPersonalPage && this.versionEditable) {
        if (!isWeekOpenForPersonalEdit(col, this.editableCutMs)) return false
      }
      if (this.activeSheetKind === 'yield') return this.canEditYieldRow(row)
      if (this.activeSheetKind === 'detail') {
        if (this.isPersonalPage && !this.pcMatchesRow(row)) return false
        const kind = itemKind(row?.Item)
        if (!isDetailQtyItem(kind)) return false
        return true
      }
      return false
    },
    isFormulaLogicCell(row) {
      return isFormulaLogicRow(row, this.sheetRows)
    },
    isLockedFormulaCell(row, col) {
      return false
    },
    canOpenNote(row, col) {
      if (!this.isPersonalPage || !this.sheetGridEditable || this.activeSheetKind !== 'detail') return false
      if (!this.isWeekEditableCol(col)) return false
      const d = parsePeriodColDate(col)
      if (!isWeekOpenForPersonalEdit(col, this.editableCutMs)) return false
      if (this.isFormulaLogicCell(row)) return true
      const kind = itemKind(row?.Item)
      return isDetailQtyItem(kind)
    },
    periodHeaderTitle(col) {
      if (!col) return ''
      return col.labelFull || col.label || ''
    },
    cellTitle(row, col) {
      const note = this.cellNote(row, col)
      if (note) return note
      if (this.activeSheetKind === 'detail' && col?.key) {
        const exact = qtyTitle(row[col.key])
        if (exact) return exact
      }
      if (this.isFormulaLogicCell(row) && !isManualWeek(row, col)) return '联动值；直接改数并提交即按手填落库'
      if (this.canOpenNote(row, col)) return '右键可添加批注（可选）'
      return ''
    },
    onCellContextMenu(e, row, col) {
      if (!this.canOpenNote(row, col)) return
      e.preventDefault()
      this.noteTarget = { row, col }
      this.noteDraft = this.cellNote(row, col)
      this.noteDialogVisible = true
    },
    focusNoteBox() {
      const el = this.$refs.noteBox
      if (el && el.focus) el.focus()
    },
    onNoteKeydown(e) {
      if (e.key !== 'Enter' || e.shiftKey) return
      e.preventDefault()
      this.confirmNote()
    },
    async confirmNote() {
      const target = this.noteTarget
      const text = String(this.noteDraft || '').trim()
      if (!target || this.noteSaving) return
      if (!text) {
        ElMessage.warning('请填写批注')
        return
      }
      const { row, col } = target
      const unlock = this.isLockedFormulaCell(row, col)
      const manual = isManualWeek(row, col) || !this.isFormulaLogicCell(row)
      const value = manual ? String(row[col.key] ?? '').trim() : ''
      this.noteSaving = true
      try {
        const res = await submitPpGrid(this.versionNo, 'detail', [{
          rowKey: this.buildRowKey(row),
          periodKey: col.key,
          value: manual ? value : '',
          note: text,
          formula: !manual || value === '' || value === '-'
        }])
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        row.notes = { ...(row.notes || {}), [col.key]: text }
        const next = { ...this.pendingChanges }
        delete next[this.periodChangeKey(row, col)]
        this.pendingChanges = next
        this.noteDialogVisible = false
        this.noteTarget = null
        ElMessage.success(unlock ? '批注已提交，可以填写这个格子' : '批注已提交')
      } catch (err) {
        this.lastError = readPvaError(err)
        ElMessage.error(this.lastError)
      } finally {
        this.noteSaving = false
      }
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
    periodInputKey(row, col) {
      return `${this.rowIdentityKey(row)}\u0001${col.key}\u0001${this.detailLinkTick}`
    },
    periodCellInitial(row, col) {
      const k = this.periodChangeKey(row, col)
      const pending = this.pendingChanges[k]
      if (pending && pending.value != null && pending.value !== '') return String(pending.value)
      if (this.activeSheetKind === 'detail') {
        const raw = row[col.key]
        return raw == null || raw === '' ? '' : qtyExact(raw)
      }
      if (this.activeSheetKind === 'yield') {
        const raw = row[col.key]
        return raw == null || raw === '' ? '' : formatYieldEdit(raw)
      }
      return this.formatPeriodCell(row, col)
    },
    /** 可编辑周格须用 :value；default-value 在原生 input 上不会显示库内数。 */
    periodCellInputValue(row, col) {
      const k = this.periodChangeKey(row, col)
      const pending = this.pendingChanges[k]
      if (pending && pending._draft !== false && pending.value != null) {
        return String(pending.value)
      }
      return this.periodCellInitial(row, col)
    },
    formatPeriodCell(row, col) {
      const v = row[col.key]
      if (v == null || v === '') return ''
      if (this.activeSheetKind === 'yield') return formatYieldDisplay(v)
      if (this.activeSheetKind === 'detail') return qtyDisplay(v)
      return formatDisplayNumber(v)
    },
    cellNote(row, col) {
      const notes = row?.notes
      if (!notes || !col) return ''
      const text = notes[col.key]
      return text == null ? '' : String(text)
    },
    editablePeriodCols(row) {
      const cols = []
      const push = (col) => {
        if (col && this.canEditPeriodCell(row, col)) cols.push(col)
      }
      this.periodPrefixColumns.forEach(push)
      this.displayPeriodDataColumns.forEach(push)
      return cols
    },
    gridRowClassName({ rowIndex }) {
      if (!this.mergeGrid) return ''
      const span = this.mergeSpans && this.mergeSpans.PC
      if (!span) return ''
      let group = 0
      for (let i = 0; i <= rowIndex; i++) {
        if (span[i] > 1) group += 1
      }
      if (!group) return ''
      const start = span[rowIndex] > 1
      const end = !start && (rowIndex + 1 >= span.length || span[rowIndex + 1] > 1)
      const pos = start ? 'pp-group-start' : (end ? 'pp-group-end' : 'pp-group-mid')
      return pos
    },
    /** 与导出 {@code PpExportSheetStyles#itemFill} 一致：Item 列及周期列按 Item 分色。 */
    itemTintCellClass(row, columnKey) {
      if (this.activeSheetKind !== 'detail' && this.activeSheetKind !== 'beta') return ''
      const key = columnKey || ''
      const itemIdx = this.fixedColumns.findIndex((c) => c.key === 'Item')
      const colIdx = this.fixedColumns.findIndex((c) => c.key === key)
      const isPeriod = (this.periodColumns || []).some((c) => c.key === key)
      if (!isPeriod && (itemIdx < 0 || colIdx < itemIdx)) return ''
      return itemTintForKind(itemKind(row?.Item))
    },
    fixedBodyCellClass({ row, column }) {
      const prop = column?.property
      const parts = []
      if (prop === 'ProcessSub') parts.push('pp-cycle-cell')
      const tint = this.itemTintCellClass(row, prop)
      if (tint) parts.push(tint)
      return parts.join(' ')
    },
    periodBodyCellClass({ row, column }) {
      const col = (this.periodColumns || []).find((c) => c.key === column?.property)
      if (!col) return ''
      const monthBand = isRollupBandCol(col)
      const parts = [
        this.diffPeriodCellClass(col),
        monthBand ? rollupBodyClass(col, this.planBaseYear) : ''
      ]
      // 仅月汇总 JAN-yy 等整列绿/桃；年 Total 与周列相同按 Item 分色
      if (!monthBand) parts.push(this.itemTintCellClass(row, col.key))
      return parts.filter(Boolean).join(' ')
    },
    onPeriodPaste(e, row, col) {
      const cells = readPasteRow(e)
      if (!cells || cells.length < 2) return
      e.preventDefault()
      const values = stripLeadingLabels(cells)
      const editable = this.editablePeriodCols(row)
      const allWeeks = (this.periodColumns || []).filter((c) => isWeekPeriodCol(c))
      if (!editable.length || !values.length) return
      const write = (list, cols) => {
        let n = 0
        cols.forEach((target, i) => {
          if (!target || list[i] == null) return
          if (!this.canEditPeriodCell(row, target)) return
          this.onPeriodCellChange(row, target, list[i])
          n += 1
        })
        if (n) ElMessage.success(`已替换本行 ${n} 个可填格子，记得一键提交`)
      }
      if (allWeeks.length && values.length >= allWeeks.length) {
        const extra = values.length - allWeeks.length
        const dropLeft = extra > 0 ? 1 : 0
        const dropRight = Math.max(0, extra - dropLeft)
        const weekValues = values.slice(dropLeft, values.length - dropRight)
        write(weekValues, allWeeks)
        return
      }
      if (values.length >= editable.length) {
        write(values.slice(values.length - editable.length), editable)
        return
      }
      let start = editable.findIndex((c) => c.key === col.key)
      if (start < 0) start = 0
      write(values, editable.slice(start))
    },
    onPeriodCellInput(row, col, raw) {
      this.applyPeriodCellDraft(row, col, raw, false)
    },
    onPeriodCellCommit(row, col, raw) {
      this.applyPeriodCellDraft(row, col, raw, true)
    },
    onPeriodCellEnter(e, row, col) {
      const el = e && e.target
      if (el && typeof el.blur === 'function') el.blur()
      this.onPeriodCellCommit(row, col, el ? el.value : '')
    },
    applyPeriodCellDraft(row, col, raw, relink) {
      const k = this.periodChangeKey(row, col)
      const isYield = this.activeSheetKind === 'yield'
      let text = String(raw ?? '')
      let trimmed = text.trim()
      let clearing = trimmed === '' || trimmed === '-'
      const server = row._server ? String(row._server[col.key] ?? '').trim() : ''
      const serverShown = isYield
        ? (server ? formatYieldDisplay(server) : '')
        : (server ? formatDisplayNumber(server) : '')
      const sameAsServer = !clearing && (
        trimmed === server
        || trimmed === serverShown
        || (isYield && formatYieldDisplay(trimmed) === serverShown)
      )
      const backToFormula = clearing && (server === '' || server === '-')

      if (!isYield && !clearing && this.activeSheetKind === 'detail') {
        const n = parseQtyNumber(trimmed)
        if (n != null && n < 0) {
          ElMessage.warning(`${String(row?.Item || '行').trim()} · ${col.label}：数量不能为负，请修改`)
          return
        }
      }
      if (isYield && !clearing) {
        const parsed = parseYieldForStore(trimmed)
        if (parsed.value != null) {
          const n = Number(parsed.value)
          if (Number.isFinite(n) && n < 0) {
            ElMessage.warning(`${String(row?.ProjectName || '行').trim()} · ${col.label}：良率不能为负`)
            return
          }
        }
      }

      if (!relink) {
        const prev = this.pendingChanges[k]
        if (sameAsServer || backToFormula) {
          if (prev !== undefined) {
            const next = { ...this.pendingChanges }
            delete next[k]
            this.pendingChanges = next
          }
          return
        }
        if (prev && prev._draft && prev.value === text) return
        const next = { ...this.pendingChanges }
        next[k] = {
          rowKey: this.buildRowKey(row),
          periodKey: col.key,
          value: text,
          note: this.cellNote(row, col),
          formula: false,
          _draft: true
        }
        this.pendingChanges = next
        return
      }

      if (!row._manual) row._manual = {}
      if (clearing) {
        row._manual[col.key] = false
        row[col.key] = ''
      } else if (isYield) {
        const parsed = parseYieldForStore(trimmed)
        if (parsed.clearing) {
          row._manual[col.key] = false
          row[col.key] = ''
        } else if (parsed.value != null) {
          row._manual[col.key] = true
          const shown = formatYieldDisplay(parsed.value)
          row[col.key] = shown
          trimmed = shown
          text = parsed.value
        } else {
          row._manual[col.key] = true
          row[col.key] = trimmed
        }
      } else {
        row._manual[col.key] = true
        row[col.key] = trimmed
      }
      const next = { ...this.pendingChanges }
      if (sameAsServer || backToFormula) {
        delete next[k]
      } else {
        const formulaRow = this.isFormulaLogicCell(row)
        next[k] = {
          rowKey: this.buildRowKey(row),
          periodKey: col.key,
          value: clearing ? '' : trimmed,
          note: this.cellNote(row, col),
          formula: clearing || (formulaRow && !row._manual[col.key])
        }
      }
      this.pendingChanges = next
      if (this.activeSheetKind === 'detail') this.scheduleRelink(row)
    },
    onPeriodCellChange(row, col, raw) {
      this.applyPeriodCellDraft(row, col, raw, true)
    },
    scheduleRelink(fromRow) {
      this._relinkFromRow = fromRow || this._relinkFromRow || null
      clearTimeout(this._relinkTimer)
      this._relinkTimer = setTimeout(() => this.relinkDetailRows(), 120)
    },
    relinkDetailRows() {
      const weeks = (this.periodColumns || []).filter((col) => isWeekPeriodCol(col))
      const fromRow = this._relinkFromRow
      this._relinkFromRow = null
      const scope = fromRow
        ? { trioKey: trioKey(fromRow), projectLine: projectLineKey(fromRow) }
        : null
      linkDetailGrid(this.sheetRows, weeks, this.yieldRates, this.detailLinkAnchorMs, scope)
      for (const row of this.sheetRows) {
        if (!isFormulaLogicRow(row, this.sheetRows)) continue
        if (!row._server) row._server = {}
        for (const col of weeks) {
          if (row._manual && row._manual[col.key]) continue
          const v = row[col.key]
          row._server[col.key] = v == null || v === '' ? '' : String(v)
        }
      }
      const lineKey = fromRow ? projectLineKey(fromRow) : null
      if (lineKey) {
        for (const row of this.sheetRows) {
          if (projectLineKey(row) === lineKey) refreshDetailRollups(row, this.periodColumns)
        }
      } else {
        for (const row of this.sheetRows) refreshDetailRollups(row, this.periodColumns)
      }
      this.detailLinkTick += 1
    },
    yieldAt(row, date) {
      return yieldAtRow(row, date, this.yieldRates)
    },
    findNegativePendingChange() {
      for (const c of Object.values(this.pendingChanges || {})) {
        if (!c || c._draft === false) continue
        const text = String(c.value ?? '').trim()
        if (!text || text === '-') continue
        if (this.activeSheetKind === 'yield') {
          const p = parseYieldForStore(text)
          const n = p.value == null ? NaN : Number(p.value)
          if (Number.isFinite(n) && n < 0) return `良率不能为负：${text}`
          continue
        }
        if (this.activeSheetKind === 'detail' && !c.formula) {
          const n = parseQtyNumber(text)
          if (n != null && n < 0) return `数量不能为负：${text}（请先改格子再提交）`
        }
      }
      return ''
    },
    async submitGridChanges() {
      if (!this.pendingChangeCount || !this.versionNo) return
      const active = document.activeElement
      if (active && active.classList && active.classList.contains('pp-cell-input') && active.blur) {
        active.blur()
        await this.$nextTick()
      }
      const neg = this.findNegativePendingChange()
      if (neg) {
        ElMessage.warning(neg)
        return
      }
      this.gridSubmitting = true
      const changes = Object.values(this.pendingChanges).map((c) => {
        if (!c._draft) return c
        const value = String(c.value ?? '').trim()
        const clearing = value === '' || value === '-'
        return {
          rowKey: c.rowKey,
          periodKey: c.periodKey,
          value: clearing ? '' : value,
          note: c.note,
          formula: clearing ? true : c.formula
        }
      })
      try {
        const res = await submitPpGrid(this.versionNo, this.activeSheetKind, changes)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const d = res.data?.data || {}
        this.lastSubmit = `网页提交：${d.submitter || this.submitterName} · 更新 ${d.cellsPatched || changes.length} 格`
        ElMessage.success('提交成功')
        this.pendingChanges = {}
        await this.selectSheet(this.activeSheetKey, true)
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
      const limit = kind === 'detail' ? 120 : PAGED_SHEET_ROW_LIMIT
      return { rowOffset: rowOffset || 0, rowLimit: limit }
    },
    applySheetPayload(data, kind, append) {
      const k = kind || data.sheetKind || ''
      if (!append) {
        const incomingKind = k || data.sheetKind || ''
        if (incomingKind === 'diff') {
          const split = splitDiffColumns(data.fixedColumns, data.periodColumns)
          this.fixedColumns = split.fixed
          this.periodColumns = split.period || []
        } else {
          this.fixedColumns = data.fixedColumns || []
          this.periodColumns = normalizePeriodColumns(data.periodColumns || [])
        }
        this.periodFoldFrom = data.periodFoldFrom || ''
        this.periodFoldEnabled = data.periodFoldEnabled !== false
        this.editableFromApi = data.editableFrom || ''
        this.versionWeekStart = data.versionWeekStart || ''
        this.yieldRates = data.yieldRates || {}
        if (Array.isArray(data.detailProjectNames)) {
          this.detailProjectNames = data.detailProjectNames
        }
        if (Array.isArray(data.detailProjectCodes)) {
          this.detailProjectCodes = data.detailProjectCodes
        }
        this.expandPastPeriods = false
        this.pendingChanges = {}
      } else if (data.yieldRates) {
        this.yieldRates = { ...this.yieldRates, ...data.yieldRates }
      }
      this.sheetTotalRows = data.totalRowCount != null ? data.totalRowCount : (data.rowCount || 0)
      this.sheetHasMore = !!data.hasMoreRows
      this.sheetHint = data.sheetHint || ''
      const raw = data.rows || []
      const pageLines = data.rowCount != null ? data.rowCount : raw.length
      if (append) {
        this.sheetLineOffset += pageLines
      } else {
        this.sheetLineOffset = pageLines
      }
      if (k === 'detail') {
        const base = k === 'detail' && append ? this.sheetRows.concat(raw) : raw
        const filled = carryIdentity(base)
        stampManualWeeks(
          filled,
          this.periodColumns,
          parseIsoLocalMs(data.versionWeekStart) ?? this.detailLinkAnchorMs
        )
        this.mergeSpans = buildTrioSpans(filled)
        this.sheetRows = filled.map((row) => {
          const out = { ...row, _g: trioKey(row) }
          if (itemKind(out.Item) !== ITEM.planOutput) out.ProcessSub = ''
          return out
        })
        if (k === 'detail' && append) {
          this.$nextTick(() => requestAnimationFrame(() => this.relinkDetailRows()))
        }
      } else if (k === 'diff') {
        this.mergeSpans = {}
        this.sheetRows = raw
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
      this.$nextTick(() => {
        this.$refs.sheetTable?.doLayout?.()
        if (!this.sheetUsesPaging) return
        const wrap = this.tableScrollWrap()
        if (wrap) {
          this._gridScrollEl = wrap
          wrap.addEventListener('scroll', this.onGridScroll, { passive: true })
        }
      })
    },
    onPageResize() {
      this.$refs.sheetTable?.doLayout?.()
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
          this.sheetRequestParams(kind, this.sheetLineOffset),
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
    async selectSheet(key, force) {
      if (!key || !this.versionNo) return
      if (!force && key === this.activeSheetKey && this.sheetRows.length && !this.sheetLoading) return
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
        const res = await getPpSheetData(this.versionNo, key, this.sheetRequestParams(kind, 0), this.isSummaryPage)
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
          if (has) {
            this.compareVersionNo = this.diff.compareVersion
            this.saveStoredCompare(this.versionNo, this.compareVersionNo)
          }
        }
      } catch (e) {
        this.diff = null
      }
    },
    async doExportWorkbook() {
      if (this.isSummaryPage) {
        this.exporting = true
        const loading = ElLoading.service({ lock: true, text: '正在生成 Excel（全量约 1～3 分钟）…' })
        try {
          await exportPpExcel(this.versionNo, this.projectType, 'full', this.compareVersionNo || undefined)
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
        const loading = ElLoading.service({ lock: true, text: '正在生成 Excel（约 1～2 分钟）…' })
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
    onPersonalImportPick(file) {
      const raw = file?.raw
      if (!raw) return
      const name = (raw.name || '').toLowerCase()
      if (name.endsWith('.xlsm')) {
        ElMessage.error('个人提交不支持 .xlsm，请用网页导出的 .xlsx')
        this.resetPersonalImport()
        return
      }
      if (!name.endsWith('.xlsx') && !name.endsWith('.xls')) {
        ElMessage.error('仅支持 .xlsx / .xls')
        this.resetPersonalImport()
        return
      }
      this.personalSubmitFile = raw
      this.personalSubmitFileName = raw.name || ''
      this.lastError = ''
    },
    onPersonalImportExceed(files) {
      const upload = this.$refs.personalUploadRef
      if (!upload || !files?.length) return
      upload.clearFiles()
      upload.handleStart(files[0])
      this.onPersonalImportPick(files[0])
    },
    resetPersonalImport() {
      this.personalSubmitFile = null
      this.personalSubmitFileName = ''
      this.personalImportKey += 1
    },
    async doPersonalSubmit() {
      const raw = this.personalSubmitFile
      if (!raw || !this.versionNo) return
      this.submitting = true
      this.lastError = ''
      const loading = ElLoading.service({ lock: true, text: '正在提交 Excel…' })
      try {
        const res = await submitPpExcel(raw, this.versionNo)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const d = res.data?.data || {}
        const skipped = d.skippedClosed != null && d.skippedClosed > 0
          ? `；${d.skippedClosed} 格早于 ${this.editableFromLabel} 未写库`
          : ''
        const yld = d.yieldCells > 0 ? `；良率 ${d.yieldCells} 格` : ''
        const ins = d.inserted > 0 ? `；新增项目 ${d.inserted} 组` : ''
        this.lastSubmit = `提交：${this.editableFromLabel} 起共更新 ${d.cellsPatched || 0} 格（${d.updated || 0} 行）${ins}${yld}${skipped}`
        ElMessage.success('提交成功')
        this.resetPersonalImport()
        await this.loadPreview()
        await this.selectSheet(this.activeSheetKey, true)
        if (this.diffDrawer) await this.loadDiff()
      } catch (e) {
        this.lastError = readPvaError(e)
        ElMessage.error(this.lastError)
      } finally {
        loading.close()
        this.submitting = false
      }
    },

    diffFixedColWidth(col) {
      const w = Number(col?.width)
      if (Number.isFinite(w) && w > 0) return w
      const key = String(col?.key || '')
      if (key === 'ProjectName') return 112
      if (key === 'ProjectCode') return 72
      return 56
    },
    diffColWidth(col) {
      const key = String(col?.key || '')
      if (key === 'netDiff') return 64
      if (key.startsWith('d_')) return 58
      return 76
    },
    diffPeriodCellClass(col) {
      if (this.activeSheetKind !== 'diff') return ''
      const key = String(col?.key || '')
      if (key === 'netDiff' || key.startsWith('d_')) return 'pp-diff-d-cell'
      return 'pp-diff-q-cell'
    },
    diffCellClass(colKey, val) {
      if (!String(colKey || '').startsWith('d_') && colKey !== 'netDiff') return ''
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n) || n === 0) return ''
      return n > 0 ? 'diff-up' : 'diff-down'
    },
    formatDiffMetaCell(row, col) {
      const key = col?.key
      if (!key) return ''
      const mf = this.ppMetaFields.find((f) => f.key === key)
      return this.formatMetaVal(row[key], mf?.numeric)
    },
    formatDiffGridCell(row, col) {
      return this.formatNum(row[col?.key])
    },
    formatNum(val) {
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n)) return String(val)
      return formatDisplayNumber(n)
    },
    netClass(val) {
      if (val == null || Number(val) === 0) return ''
      return Number(val) > 0 ? 'diff-up' : 'diff-down'
    }
  }
}

const PERSONAL_OPS_STEPS = [
  { title: '最新版本', hint: '旧版只读参考' },
  { title: '计划输入', hint: '本人 PC · 可编辑周格' },
  { title: '良率', hint: '填写百分比' },
  { title: '一键提交', hint: '或选 Excel 提交' },
  { title: '导出', hint: '仅导出本人 PC' }
]

const PERSONAL_LOGIC_STEPS = [
  { title: '有值用手填', hint: '优先库内与你提交的数' },
  { title: '光学', hint: 'Plan Input / Real Input 手填' },
  { title: 'Plan Output', hint: '未发生周联动' },
  { title: 'Module', hint: '光学 Plan Output · Module Plan Input' },
  { title: '良率', hint: '与 Plan Output 乘算一致' }
]

const PAST_WEEK_ACTUAL =
  '版本 INPUT 周及之前（已发生周）：Plan Input / Real Input / Plan Output 在网页与导出 Excel 均只显示库内实际值，不用公式重算。'
const OUTPUT_FORMULA =
  'Plan Output 未发生周（目标格日期晚于 INPUT 周）：按制程周期偏移联动（源周已过 → Real Input，源周未到 → Plan Input × 良率）。'
  + '制程周期只写在 Plan Output 行。2026 Total = 当年周列显示值之和。'
const FILL_RULES = [
  { scope: '全部', span: 1, row: '过去周', how: PAST_WEEK_ACTUAL },
  { scope: '1000 厂光学', span: 3, row: 'Plan Input', how: '手填。' },
  { row: 'Real Input', how: '手填。' },
  { row: 'Plan Output', how: OUTPUT_FORMULA },
  { scope: '只有一个厂区的 Module', span: 3, row: 'Plan Input', how: '等于制程周期偏移后光学的 Plan Output。同厂区不偏移。' },
  { row: 'Real Input', how: '手填。' },
  { row: 'Plan Output', how: OUTPUT_FORMULA },
  { scope: '两个厂区的 Module', span: 4, row: '1000 厂 Plan Input', how: '手填。两个厂区都不填时，光学 Plan Output 全部给同厂区 Module 的 Plan Input。同厂区不偏移，不同厂区按制程周期偏移。' },
  { row: '另一个厂 Plan Input', how: '有值手填。只填了 1000 厂时，等于偏移后的光学 Plan Output 减 1000 厂 Module Plan Input。同厂区不偏移，不同厂区按制程周期偏移。' },
  { row: 'Real Input', how: '手填。' },
  { row: 'Plan Output', how: OUTPUT_FORMULA }
]

function formatYieldDisplay(v) {
  const n = parseYieldNumber(v)
  if (n == null) {
    const s = String(v ?? '').trim()
    return s
  }
  const pct = n * 100
  const text = Math.abs(pct - Math.round(pct)) < 1e-6
    ? String(Math.round(pct))
    : pct.toFixed(2).replace(/0+$/, '').replace(/\.$/, '')
  return `${text}%`
}

/** 良率输入框展示：与 Excel 一致带 %（粘贴 85% / 85 均可，提交时后端去 %）。 */
function formatYieldEdit(v) {
  return formatYieldDisplay(v)
}

function parseYieldForStore(raw) {
  const t = String(raw ?? '').trim()
  if (!t || t === '-') return { clearing: true }
  const s = t.replace(/%/g, '').replace(/,/g, '').trim()
  const n = Number(s)
  if (!Number.isFinite(n)) return { clearing: false, value: null }
  const frac = Math.abs(n) > 1 && Math.abs(n) <= 100 ? n / 100 : n
  return { clearing: false, value: String(frac) }
}

function formatDisplayNumber(v) {
  const s = String(v).trim()
  if (!s || s === '-' || s.endsWith('%')) return s
  const n = Number(s.replace(/,/g, ''))
  if (!Number.isFinite(n)) return s
  if (n === 0) return '-'
  const neg = n < 0
  const abs = Math.abs(n)
  const whole = Math.abs(abs - Math.round(abs)) < 1e-6
  const intText = Math.round(whole ? abs : Math.trunc(abs)).toLocaleString('en-US')
  if (whole) return (neg ? '-' : '') + intText
  const frac = abs.toFixed(2).replace(/0+$/, '').replace(/\.$/, '')
  const dot = frac.indexOf('.')
  return (neg ? '-' : '') + intText + (dot >= 0 ? frac.slice(dot) : '')
}

const ITEM = {
  planInput: 'Plan Input',
  realInput: 'Real Input',
  planOutput: 'Plan Output',
  realOutput: 'Real Output'
}

function itemKind(item) {
  const t = String(item || '').toLowerCase()
  if (t.includes('real') && t.includes('output')) return ITEM.realOutput
  if (t.includes('plan') && t.includes('output')) return ITEM.planOutput
  if (t.includes('real') && t.includes('input')) return ITEM.realInput
  if (t.includes('plan') && t.includes('input')) return ITEM.planInput
  return ''
}

function isDetailQtyItem(kind) {
  return kind === ITEM.planInput || kind === ITEM.realInput
    || kind === ITEM.planOutput || kind === ITEM.realOutput
}

function itemTintForKind(kind) {
  if (kind === ITEM.planInput) return 'pp-tint-pi'
  if (kind === ITEM.realInput) return 'pp-tint-ri'
  if (kind === ITEM.planOutput) return 'pp-tint-po'
  if (kind === ITEM.realOutput) return 'pp-tint-ro'
  return 'pp-tint-ot'
}

function processKind(stage) {
  const t = String(stage || '').trim().toLowerCase()
  if (t === '模块' || t.includes('module')) return 'MOD'
  if (t.includes('光学') || t.includes('optical')) return 'OPT'
  return ''
}

function cycleOf(row) {
  const s = String(row?.ProcessSub ?? '').replace(/,/g, '').replace(/−/g, '-').trim()
  if (!s) return null
  const n = Number(s)
  return Number.isFinite(n) ? n : null
}

function cycleOfGroup(list, po) {
  const own = cycleOf(po)
  if (own != null) return own
  for (const row of list || []) {
    const n = cycleOf(row)
    if (n != null) return n
  }
  return 0
}

function isBaselineFactory(factory) {
  const s = String(factory || '').trim()
  return s === '1000' || s.toLowerCase() === '1000-xjy'
}

function sameFactory(a, b) {
  const x = String(a || '').trim()
  const y = String(b || '').trim()
  if (!x || !y) return false
  if (x.toLowerCase() === y.toLowerCase()) return true
  return isBaselineFactory(x) && isBaselineFactory(y)
}

function projectLineKey(row) {
  return [row?.ProjectName, row?.ProjectCode, String(row?.LineType || '').trim().toLowerCase()].join('|')
}

function isQtyToken(raw) {
  const t = String(raw || '').trim()
  if (!t || t === '-' || t === '—' || t === '－') return true
  return /^-?[\d,]+(\.\d+)?%?$/.test(t)
}

function readPasteRow(e) {
  const data = e && e.clipboardData
  if (!data) return null
  const html = data.getData('text/html')
  if (html && html.indexOf('<t') >= 0) {
    const doc = new DOMParser().parseFromString(html, 'text/html')
    const tr = doc.querySelector('tr')
    if (tr) {
      const cells = Array.from(tr.querySelectorAll('td,th')).map((td) => (td.textContent || '').trim())
      if (cells.length > 1) return cells
    }
  }
  const text = data.getData('text/plain') || data.getData('text') || ''
  const line = text.replace(/\r/g, '').split('\n').find((s) => s !== '') || ''
  if (line.indexOf('\t') < 0) return null
  return line.split('\t').map((s) => s.trim())
}

function stripLeadingLabels(cells) {
  const values = cells.slice()
  while (values.length && !isQtyToken(values[0])) values.shift()
  return values
}

function isManualWeek(row, col) {
  return !!(row && row._manual && row._manual[col.key])
}

function weekHasNote(row, col) {
  const notes = row && row.notes
  if (!notes || !col) return false
  const t = notes[col.key]
  return t != null && String(t).trim() !== ''
}

/** 首屏：库里有数或批注的公式格视为手填，其余周仍联动。 */
function stampManualWeeks(rows, periodColumns, anchorMs) {
  const weeks = (periodColumns || []).filter(isWeekPeriodCol)
  for (const row of rows) {
    if (row._manual) continue
    row._manual = {}
    row._server = {}
    const formulaRow = isFormulaLogicRow(row, rows)
    for (const col of weeks) {
      const raw = row[col.key]
      row._server[col.key] = raw == null ? '' : String(raw)
      const n = numOf(row, col)
      if (formulaRow) {
        if (weekHasNote(row, col) || n != null) row._manual[col.key] = true
      } else if (n != null) {
        row._manual[col.key] = true
      }
    }
  }
}

function isFormulaLogicRow(row, rows) {
  const kind = itemKind(row?.Item)
  if (kind === ITEM.planOutput) return true
  if (kind !== ITEM.planInput || processKind(row?.ProcessStage) !== 'MOD') return false
  const list = (rows || []).filter((r) => projectLineKey(r) === projectLineKey(row))
  const modules = list.filter((r) => processKind(r.ProcessStage) === 'MOD' && itemKind(r.Item) === ITEM.planInput)
  const optical = list.find((r) => processKind(r.ProcessStage) === 'OPT' && itemKind(r.Item) === ITEM.planOutput
    && isBaselineFactory(r.BatchQty))
  if (!optical || modules.length === 0 || modules.length > 2) return false
  if (modules.length === 1) return true
  const base = modules.find((r) => isBaselineFactory(r.BatchQty))
  return !!(base && row !== base)
}

function setIfFormula(row, col, val) {
  if (!row || !col || isManualWeek(row, col)) return
  row[col.key] = val
}

function linkQty(n) {
  if (n == null) return ''
  if (n === 0) return '-'
  return n
}

function linkDetailGrid(rows, weeks, yieldRates, todayMs, scope) {
  const trioFilter = scope && scope.trioKey
  const lineFilter = scope && scope.projectLine
  const groups = new Map()
  for (const row of rows || []) {
    const key = row._g || trioKey(row)
    if (!groups.has(key)) groups.set(key, [])
    groups.get(key).push(row)
  }
  const writePo = () => {
    for (const [gKey, list] of groups.entries()) {
      if (trioFilter && gKey !== trioFilter) continue
      const pi = list.find((r) => itemKind(r.Item) === ITEM.planInput)
      const ri = list.find((r) => itemKind(r.Item) === ITEM.realInput)
      const po = list.find((r) => itemKind(r.Item) === ITEM.planOutput)
      if (!po) continue
      const cycle = cycleOfGroup(list, po)
      weeks.forEach((col, i) => {
        const destDate = parsePeriodColDate(col)
        if (destDate != null && destDate.getTime() <= todayMs) return
        const src = weeks[i + cycle]
        const srcDate = src ? parsePeriodColDate(src) : null
        let val = '-'
        if (src && srcDate) {
          // 以源周是否已过 INPUT 周为准；源周已填 Real Input 可映射到后续 Plan Output 并参与 Total
          if (srcDate.getTime() <= todayMs) {
            const n = numOf(ri, src)
            val = linkQty(n)
          } else {
            const n = numOf(pi, src)
            const y = yieldAtRow(po, srcDate, yieldRates)
            val = n == null || y == null ? '-' : linkQty(n * y)
          }
        }
        setIfFormula(po, col, val)
      })
    }
  }
  writePo()
  linkModuleInputs(rows, weeks, todayMs, lineFilter)
  writePo()
}

function linkModuleInputs(rows, weeks, todayMs, lineFilter) {
  const buckets = new Map()
  for (const row of rows || []) {
    const key = projectLineKey(row)
    if (!buckets.has(key)) buckets.set(key, [])
    buckets.get(key).push(row)
  }
  for (const [key, list] of buckets.entries()) {
    if (lineFilter && key !== lineFilter) continue
    const modules = list.filter((r) => processKind(r.ProcessStage) === 'MOD' && itemKind(r.Item) === ITEM.planInput)
    const optical = list.find((r) => processKind(r.ProcessStage) === 'OPT' && itemKind(r.Item) === ITEM.planOutput
      && isBaselineFactory(r.BatchQty))
    if (!optical || !modules.length || modules.length > 2) continue
    const base = modules.find((r) => isBaselineFactory(r.BatchQty))
    for (const mod of modules) {
      const modPo = list.find((r) => processKind(r.ProcessStage) === 'MOD' && itemKind(r.Item) === ITEM.planOutput
        && sameFactory(r.BatchQty, mod.BatchQty))
      const cycle = cycleOf(modPo || mod)
      if (modules.length === 1) {
        weeks.forEach((col, i) => {
          const destDate = parsePeriodColDate(col)
          if (destDate != null && destDate.getTime() <= todayMs) return
          let val = '-'
          if (sameFactory(mod.BatchQty, optical.BatchQty)) {
            const n = numOf(optical, col)
            val = linkQty(n)
          } else {
            const src = weeks[i + cycle]
            const n = src ? numOf(optical, src) : null
            val = linkQty(n)
          }
          setIfFormula(mod, col, val)
        })
      } else if (base && modules.length === 2) {
        const other = modules.find((r) => r !== base)
        weeks.forEach((col, i) => {
          const destDate = parsePeriodColDate(col)
          if (destDate != null && destDate.getTime() <= todayMs) return
          const baseManual = isManualWeek(base, col)
          const otherManual = other && isManualWeek(other, col)
          if (!baseManual && other && !otherManual && sameFactory(base.BatchQty, optical.BatchQty)) {
            const n = numOf(optical, col)
            setIfFormula(base, col, linkQty(n))
          }
          if (other && mod === other && baseManual) {
            let opticalQty = null
            if (sameFactory(other.BatchQty, optical.BatchQty)) {
              opticalQty = numOf(optical, col)
            } else {
              const otherPo = list.find((r) => processKind(r.ProcessStage) === 'MOD' && itemKind(r.Item) === ITEM.planOutput
                && sameFactory(r.BatchQty, other.BatchQty))
              const cycle = cycleOf(otherPo) == null ? cycleOfGroup(list, other) : cycleOf(otherPo)
              const src = weeks[i + cycle]
              opticalQty = src ? numOf(optical, src) : null
            }
            const b = numOf(base, col)
            setIfFormula(other, col, opticalQty == null || b == null ? '-' : opticalQty - b)
          }
        })
      }
    }
  }
}

function parseYieldNumber(raw) {
  if (raw == null || raw === '') return null
  const s = String(raw).trim().replace(/%/g, '').replace(/,/g, '')
  if (!s || s === '-') return null
  const n = Number(s)
  if (!Number.isFinite(n)) return null
  if (Math.abs(n) > 1 && Math.abs(n) <= 100) return n / 100
  return n
}

function yieldPrefixes(row) {
  const out = []
  const projectName = String(row?.ProjectName || '').trim()
  if (projectName) out.push(`B:${projectName}|`)
  const factory = String(row?.BatchQty ?? '').trim()
  out.push(`F:${row?.ProjectName}|${row?.ProjectCode}|${factory}|`)
  out.push(`L:${row?.ProjectName}|${row?.ProjectCode}|${row?.ProcessStage}|`)
  return out
}

function yieldAtRow(row, date, yieldRates) {
  if (!yieldRates || !date) return null
  const day = isoDate(date)
  for (const prefix of yieldPrefixes(row)) {
    const exact = parseYieldNumber(yieldRates[prefix + day])
    if (exact != null) return exact
    let bestDay = ''
    let best = null
    for (const key of Object.keys(yieldRates)) {
      if (!key.startsWith(prefix)) continue
      const d = key.slice(prefix.length)
      if (d && d <= day && d > bestDay) {
        bestDay = d
        best = yieldRates[key]
      }
    }
    const parsed = parseYieldNumber(best)
    if (parsed != null) return parsed
  }
  return null
}

function isoDate(d) {
  const p = (n) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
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
  height: 100%;
  max-height: 100%;
  overflow: hidden;
  width: 100%;
  max-width: 100%;
  background: #f3f6fa;
  padding: 16px 20px 20px;
  box-sizing: border-box;
  display: flex;
  flex-direction: column;
  gap: 12px;
  --el-table-header-bg-color: #cfe2f3;
  --el-table-header-text-color: #1a1a1a;
  --el-table-row-hover-bg-color: #eef4fa;
  --el-table-border-color: #d8e2ec;
  --pp-excel-header: #cfe2f3;
  --pp-excel-pi: #f9e8d9;
  --pp-excel-po: #c6efce;
  --pp-excel-ro: #bdd7ee;
  --pp-excel-ot: #f5f7fa;
  --pp-excel-rollup-base: #d9ead3;
  --pp-excel-rollup-next: #fce4d6;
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
.pp-title-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 6px;
}
.pp-title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.3px;
  color: var(--pp-title);
}
.pp-logic-btn {
  flex: none;
  border: 1px solid #8eb5d9;
  background: #fff;
  color: #2f6fad;
  border-radius: 999px;
  padding: 4px 14px;
  font-size: 13px;
  font-weight: 600;
  line-height: 20px;
  cursor: pointer;
}
.pp-logic-btn:hover {
  background: #eef4fa;
}
.pp-guide {
  margin: 0 0 8px;
  padding: 6px 10px 7px;
  background: linear-gradient(180deg, #f8fbff 0%, #fff 100%);
  border: 1px solid #d8e6f2;
  border-radius: 8px;
  box-shadow: 0 1px 2px rgb(15 23 42 / 4%);
}
.pp-guide-row {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.pp-guide-row--ops,
.pp-guide-row--logic {
  height: 28px;
}
.pp-guide-row + .pp-guide-row {
  margin-top: 4px;
  padding-top: 4px;
  border-top: 1px dashed #e2eaf2;
}
.pp-logic-cap {
  margin: 0 0 8px;
  color: #5c6b7a;
  font-size: 12px;
  line-height: 1.45;
}
.pp-logic-table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 12px;
  line-height: 1.45;
  color: #3d5a73;
  background: #fff;
}
.pp-logic-col-scope {
  width: 120px;
}
.pp-logic-col-row {
  width: 128px;
}
.pp-logic-table th,
.pp-logic-table td {
  border: 1px solid #d5e0ea;
  padding: 6px 8px;
  vertical-align: top;
  text-align: left;
  word-break: break-word;
}
.pp-logic-table th {
  background: #6b9fd4;
  color: #fff;
  font-weight: 600;
}
.pp-guide-tag {
  flex: none;
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 700;
  line-height: 18px;
  color: #1e4a72;
  background: #e3eef8;
  white-space: nowrap;
}
.pp-guide-tag--logic {
  color: #3d5a40;
  background: #e8f3ea;
}
.pp-flow {
  display: flex;
  flex: 1;
  flex-wrap: nowrap;
  align-items: center;
  gap: 0;
  margin: 0;
  padding: 0 2px 0 0;
  list-style: none;
  min-width: 0;
  overflow-x: auto;
  overflow-y: hidden;
  scrollbar-width: thin;
}
.pp-flow-step {
  position: relative;
  flex: none;
  display: flex;
  align-items: center;
  padding: 2px 20px 2px 8px;
  border: 1px solid #c5d9eb;
  border-radius: 6px;
  background: #fff;
  box-sizing: border-box;
  white-space: nowrap;
}
.pp-flow-line {
  display: inline-flex;
  align-items: baseline;
  white-space: nowrap;
  line-height: 20px;
}
.pp-flow-step:not(:last-child) {
  margin-right: 18px;
}
.pp-flow-step:not(:last-child)::after {
  content: '→';
  position: absolute;
  right: -14px;
  top: 50%;
  transform: translateY(-50%);
  font-size: 12px;
  font-weight: 700;
  color: #7aa3c7;
  pointer-events: none;
}
.pp-flow-step--logic {
  border-color: #c8dcc9;
}
.pp-flow--logic .pp-flow-step:not(:last-child)::after {
  color: #7aab7e;
}
.pp-flow-title {
  font-size: 11px;
  font-weight: 700;
  color: #1e3a5f;
}
.pp-flow-hint {
  font-size: 10px;
  font-weight: 400;
  color: #64748b;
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
  min-height: 0;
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
.pp-sheet-search {
  width: 260px;
  max-width: 100%;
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
.pp-outline-btn-top {
  flex: none;
  width: 22px;
  height: 22px;
  padding: 0;
  margin: 0 2px;
  border: 1px solid #8aa0b8;
  border-radius: 3px;
  background: #fff;
  color: #1b3c6b;
  font-size: 14px;
  font-weight: 700;
  line-height: 20px;
  cursor: pointer;
  box-shadow: 0 1px 0 rgb(0 0 0 / 6%);
}
.pp-outline-btn-top:hover {
  background: #e8f1fa;
  border-color: #3d7ab5;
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
.pp-page .pp-grid--diff :deep(.el-table__body-wrapper) {
  overflow-x: auto;
}
.pp-page :deep(.pp-grid td.pp-diff-q-cell),
.pp-page :deep(.pp-grid td.pp-diff-d-cell) {
  font-variant-numeric: tabular-nums;
}
.pp-page :deep(.pp-grid td.pp-diff-d-cell) {
  background: #f8fafc;
}
.pp-diff-num {
  display: block;
  width: 100%;
  text-align: right;
}
.pp-grid-wrap {
  flex: 1;
  min-height: 0;
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 10px 12px 12px;
  overflow: hidden;
  background: #fff;
}
.pp-period-fold-strip {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 24px;
  padding-right: 4px;
}
.pp-grid-fold-label {
  font-size: 11px;
  color: #5a6d82;
  line-height: 1.3;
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
  position: relative;
  flex: 1;
  min-height: 0;
  width: 100%;
  height: auto !important;
  font-size: 12px;
  --el-table-header-bg-color: var(--pp-excel-header);
  --el-table-header-text-color: #1a1a1a;
}
.pp-page :deep(.pp-grid th.el-table__cell) {
  font-weight: 600;
  height: 36px;
  padding: 6px 8px;
  color: #1a1a1a;
  background-color: var(--pp-excel-header) !important;
}
.pp-page :deep(.pp-grid .el-table__header-wrapper th.el-table__cell),
.pp-page :deep(.pp-grid .el-table-fixed-column--left th.el-table__cell),
.pp-page :deep(.pp-grid .el-table-fixed__header-wrapper th.el-table__cell) {
  background-color: var(--pp-excel-header) !important;
  color: #1a1a1a !important;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-fixed .cell),
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-period .cell),
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-fold .cell) {
  text-align: center;
  justify-content: center;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-fixed),
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-period),
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-fold) {
  background: var(--pp-excel-header) !important;
  color: #1a1a1a !important;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-rollup-base),
.pp-page :deep(.pp-grid .el-table-fixed-column--left th.el-table__cell.pp-th-rollup-base),
.pp-page :deep(.pp-grid .el-table__header-wrapper th.el-table__cell.pp-th-rollup-base) {
  background: var(--pp-excel-rollup-base) !important;
  color: #1a1a1a !important;
}
.pp-page :deep(.pp-grid th.el-table__cell.pp-th-rollup-next),
.pp-page :deep(.pp-grid .el-table__header-wrapper th.el-table__cell.pp-th-rollup-next) {
  background: var(--pp-excel-rollup-next) !important;
  color: #1a1a1a !important;
}
.pp-page :deep(.pp-grid th .pp-period-head) {
  display: block;
  width: 100%;
  text-align: center;
  font-weight: 600;
  font-size: 12px;
  letter-spacing: 0.02em;
}
.pp-page :deep(.pp-grid td.pp-rollup-base-cell) {
  background: var(--pp-excel-rollup-base) !important;
}
.pp-page :deep(.pp-grid td.pp-rollup-next-cell) {
  background: var(--pp-excel-rollup-next) !important;
}
.pp-page :deep(.pp-grid td.pp-rollup-base-cell[class*='pp-tint-']) {
  background: var(--pp-excel-rollup-base) !important;
}
.pp-page :deep(.pp-grid td.pp-rollup-next-cell[class*='pp-tint-']) {
  background: var(--pp-excel-rollup-next) !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-rollup-base-cell[class*='pp-tint-']) {
  background: #cce5c4 !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-rollup-next-cell[class*='pp-tint-']) {
  background: #f9dcc8 !important;
}
.pp-page :deep(.pp-grid td.pp-tint-pi) {
  background: var(--pp-excel-pi) !important;
}
.pp-page :deep(.pp-grid td.pp-tint-po) {
  background: var(--pp-excel-po) !important;
}
.pp-page :deep(.pp-grid td.pp-tint-ro) {
  background: var(--pp-excel-ro) !important;
}
.pp-page :deep(.pp-grid td.pp-tint-ri) {
  background: #fff !important;
}
.pp-page :deep(.pp-grid td.pp-tint-ot) {
  background: var(--pp-excel-ot) !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-tint-pi) {
  background: #f5e0d0 !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-tint-po) {
  background: #b8e6c0 !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-tint-ro) {
  background: #aecae6 !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-tint-ri) {
  background: #f5f8fa !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-tint-ot) {
  background: #ebeff3 !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-rollup-base-cell) {
  background: #cce5c4 !important;
}
.pp-page :deep(.pp-grid tr:hover > td.pp-rollup-next-cell) {
  background: #f9dcc8 !important;
}
.pp-page :deep(.pp-grid td.el-table__cell) {
  padding: 4px 8px;
  height: 32px;
  border-color: #d5e0ea;
  background-color: #fff;
}
.pp-page :deep(.pp-grid .el-table-fixed-column--left td.el-table__cell) {
  background-color: #fff;
}
.pp-page :deep(.pp-grid td.pp-cycle-cell) {
  border-left: 1px solid #c5d4e3 !important;
  border-right: 1px solid #c5d4e3 !important;
}
.pp-page :deep(.pp-grid tr.pp-group-start > td.pp-cycle-cell) {
  border-top: 2px solid #3d7ab5 !important;
  border-bottom: none !important;
}
.pp-page :deep(.pp-grid tr.pp-group-mid > td.pp-cycle-cell) {
  border-top: none !important;
  border-bottom: none !important;
}
.pp-page :deep(.pp-grid tr.pp-group-end > td.pp-cycle-cell) {
  border-top: none !important;
  border-bottom: 1px solid #c5d4e3 !important;
}
.pp-page :deep(.pp-grid tr.pp-group-start > td.el-table__cell) {
  border-top: 2px solid #3d7ab5 !important;
}
.pp-page :deep(.pp-grid tr.pp-group-start > td.el-table__cell:first-child) {
  box-shadow: inset 3px 0 0 #3d7ab5;
}
.pp-page :deep(.pp-grid .el-table__body tr:hover > td.el-table__cell:not([class*='pp-tint-']):not([class*='pp-rollup-'])) {
  background: #f5f8fa !important;
}
.pp-cell {
  display: inline-flex;
  align-items: center;
  justify-content: flex-end;
  gap: 2px;
  width: 100%;
}
.pp-cell--edit {
  position: relative;
}
.pp-cell--locked {
  cursor: context-menu;
  color: #6b7f92;
}
.pp-note-hint {
  margin: 0 0 10px;
  color: #5c6b7a;
  font-size: 13px;
  line-height: 1.5;
}
.pp-note-box {
  width: 100%;
  box-sizing: border-box;
  min-height: 96px;
  border: 1px solid #dce6f0;
  border-radius: 8px;
  padding: 8px 10px;
  font: inherit;
  resize: vertical;
}
.pp-note-box:focus {
  outline: none;
  border-color: #6b9fd4;
  box-shadow: 0 0 0 2px rgb(107 159 212 / 20%);
}
.pp-note-mark {
  flex: none;
  color: #c47b2b;
  font-style: normal;
  font-size: 10px;
  line-height: 1;
}
.pp-cell-input {
  flex: 1;
  min-width: 0;
  width: 100%;
  box-sizing: border-box;
  margin: 0;
  padding: 0;
  border: none;
  border-radius: 0;
  outline: none;
  box-shadow: none;
  appearance: none;
  font: inherit;
  font-size: inherit;
  line-height: inherit;
  text-align: right;
  color: inherit;
  background: transparent;
}
.pp-cell-input:focus {
  outline: none;
  box-shadow: none;
}
.pp-cell--edit .pp-note-mark {
  position: absolute;
  top: 0;
  left: 0;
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
