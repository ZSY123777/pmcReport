<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">光学投产汇总</h1>
          <p class="mp-sub">
            个人视图只能看本人数据、可编辑提交；切到「全部」为只读汇总，可看版本号。
            提交按「机种 + 项目号 + 类型」主键覆盖，只提交筛选后的行，没提交的行保持原样。
          </p>
        </div>
        <div class="mp-tags">
          <!-- 视图切换：个人 / 全部 -->
          <el-radio-group
            v-model="viewMode"
            size="small"
            :disabled="loading || viewSwitching"
            @change="onViewModeChange"
          >
            <el-radio-button value="self">个人</el-radio-button>
            <el-radio-button value="all">全部</el-radio-button>
          </el-radio-group>
          <!-- 版本号在「全部」视图是表格第一列；个人视图完全不显示 -->
          <el-tag v-if="showVersion" type="info" effect="plain" size="small">
            本周版本号：{{ versionNo || '—' }}
          </el-tag>
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="pvaReachable ? 'success' : 'danger'" effect="plain" size="small">
            {{ pvaReachable ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
          <el-tag v-if="!canEditHere" type="warning" effect="plain" size="small">只读</el-tag>
          <el-tag v-else-if="dirty" type="warning" effect="plain" size="small">有未提交修改</el-tag>
        </div>
      </header>

      <el-alert
        v-if="lastError"
        class="mp-alert"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />

      <section class="mp-toolbar">
        <el-button :loading="loading" @click="reload">刷新数据</el-button>
        <el-button
          v-if="canEditHere"
          :loading="saving"
          type="primary"
          :disabled="!canEditHere"
          @click="submit"
        >
          {{ saving ? '提交中…' : '提交保存' }}
        </el-button>
        <el-button v-if="canEditHere" text @click="addRows">插入空行</el-button>
        <!-- 导出：个人视图导出本人；全部视图导出全部人的数据（含版本号） -->
        <el-button
          :loading="exporting"
          :title="viewMode === 'all' ? '导出全部 MC 的数据' : '导出我自己的全部数据'"
          @click="exportExcel"
        >
          {{ exporting ? '导出中…' : (viewMode === 'all' ? '导出全部' : '导出我的') }}
        </el-button>
        <!-- 导入：只在个人视图（可编辑）出现 -->
        <FeishuUploadGate v-if="canEditHere" label="导入 Excel" type="default">
          <el-button :loading="importing" @click="pickImportFile">
            {{ importing ? '导入中…' : '导入 Excel' }}
          </el-button>
        </FeishuUploadGate>
        <input
          ref="importInput"
          type="file"
          accept=".xlsx,.xls"
          class="mp-file-input"
          @change="onImportFileChange"
        />
        <span class="mp-hint">
          共 {{ allRows.length }} 行<template v-if="filtered">，筛选后 {{ rows.length }} 行</template>
          ：{{ periodHint }}
        </span>
      </section>

      <!-- 第二行：筛选条（提交只提交这里筛出来的行） -->
      <section class="mp-filterbar">
        <el-input
          v-model="keyword"
          class="mp-kw"
          size="small"
          clearable
          placeholder="搜索机种 / 项目号 / PIC"
          :prefix-icon="Search"
        />
        <el-select
          v-for="f in filterDefs"
          :key="f.key"
          v-model="filters[f.key]"
          class="mp-f"
          size="small"
          multiple
          clearable
          collapse-tags
          collapse-tags-tooltip
          filterable
          :placeholder="f.label"
          @change="applyFilters"
        >
          <el-option v-for="opt in optionsOf(f.key)" :key="opt" :label="opt" :value="opt" />
        </el-select>
        <el-button size="small" text :disabled="!filtered" @click="resetFilters">重置筛选</el-button>
        <span class="mp-filter-hint">
          <template v-if="canEditHere">
            提交范围 = 当前筛选后的 <b>{{ submitCandidateCount }}</b> 行
          </template>
          <template v-else>当前为只读视图</template>
        </span>
      </section>

      <p v-if="!canEditHere" class="mp-readonly-tip">
        <template v-if="!canSubmit">
          当前账号「{{ selfMc }}」不在项目清单的 MC 名单中：只能查看，不能修改或提交。
        </template>
        <template v-else>「全部」视图只供查看（可导出）：切回「个人」即可编辑、提交和导入。</template>
      </p>

      <p v-if="ready && !rows.length" class="mp-empty-tip">
        <template v-if="filtered">当前筛选条件下没有数据，点「重置筛选」恢复。</template>
        <template v-else-if="viewMode === 'self'">
          你（{{ selfMc }}）在这张表里还没有数据。可点「插入空行」自己录，或切到「全部」看别人的汇总。
        </template>
        <template v-else>当前没有数据。</template>
      </p>

      <MpUniverSheet
        v-if="ready"
        ref="sheet"
        :model="model"
        :data-epoch="dataEpoch"
        :readonly="!canEditHere"
        @change="onSheetChange"
        @error="onSheetError"
      />

      <p class="mp-foot">
        周区间按执行时间生成：今天所在那一周起，铺到第 13 个月最后一周；第 1 行年份、第 2 行区间、第 3 行起数据。
        同一个「机种 + 项目号」的行是一组，组末用双横线分隔（每组行数不固定，后续从 3 行变 4 行也不影响）。
        已经过去的周区间不再显示，提交时也会一并清掉这些过期记录。版本号每周只有一个（如 202611W49），
        提交后旧周的版本自动清掉，两张表都只留当周版本。
        第二个页签「BOM维护」与光学投产一起提交：光学投产有的机种 BOM 可以没有；
        BOM 里出现光学投产没有的机种会被拒绝（新增机种请先在光学投产汇总页签里加）。
      </p>
    </div>
  </div>
</template>

<script>
import { Search } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import MpUniverSheet from '../../pvaMpShared/MpUniverSheet.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../../utils/feishuInAppBrowser'
import {
  getMpPeriods,
  loadMpDemand,
  loadMpBom,
  readMpError,
  saveMpAll
} from '../../pvaMpShared/mpApi'
import { loadMcScope } from '../../pvaShared/mc'
import { groupPeriodsByYear, normalizePeriods } from '../../pvaMpShared/mpPeriods'
import { exportDemandExcel, parseDemandExcel, validateImportOwnership } from '../../pvaMpShared/mpDemandExcel'

const SHEET_ID = 'mp-demand'
const BOM_SHEET_ID = 'mp-bom'

export default {
  name: 'MpDemandSummaryHome',
  components: { MpUniverSheet, FeishuUploadGate },
  data() {
    return {
      Search,
      /** 能连上 pva（含 401）；仅网络断开 / 无响应时为 false */
      pvaReachable: false,
      scopeLabel: '加载中…',
      selfMc: '',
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
      periods: [],
      /** 服务端返回的全集（个人视图=本人；全部视图=所有人） */
      allRows: [],
      /** 当前展示（已按筛选条过滤）的行 */
      rows: [],
      /** BOM维护（第二个 Sheet） */
      bomColumns: [],
      bomAllRows: [],
      bomRows: [],
      /** rows[i] 在 allRows 里的下标，用于筛选切换时把编辑写回 */
      rowIndexes: [],
      readonly: true,
      canEditAll: false,
      isMcPerson: false,
      /** self=个人视图（可提交）| all=全部视图（只读，含版本号）。默认进个人 */
      viewMode: 'self',
      viewSwitching: false,
      /** 本次改过哪些表（sheetId 列表）；空数组 = 未知，按光学投产处理 */
      editedSheets: [],
      keyword: '',
      filters: {
        modelName: [],
        projectCode: [],
        pm: [],
        mc: [],
        factory: [],
        pic: [],
        materialType: []
      }
    }
  },
  computed: {
    /** 是否在项目清单 MC 名单里（后端为准，前端只用于提示文案） */
    mcPerson() {
      return this.canEditAll || this.isMcPerson
    },
    /** 账号本身有没有编辑权限（个人视图是否可提交由这里决定） */
    canSubmit() {
      if (this.readonly) return false
      return true
    },
    /**
     * 当前视图能不能编辑：只有「个人」视图可编辑；
     * 「全部」视图一律只读（提交/导入按钮都隐藏，只留导出）。
     */
    canEditHere() {
      if (this.viewMode !== 'self') return false
      return this.canSubmit
    },
    /** 版本号只在「全部」视图展示（个人视图完全不给看） */
    showVersion() {
      return this.viewMode === 'all'
    },
    /**
     * 当前表格里是否含多个 MC 的数据：
     * 「全部」视图有，白名单账号的「个人」视图也有（他们看到的是全表）。
     * 用来决定要不要显示 MC 筛选列、以及分组是否要带 MC。
     */
    showMcDimension() {
      if (this.viewMode === 'all') return true
      return this.canEditAll
    },
    /** 筛选条要显示哪些 */
    filterDefs() {
      const base = [
        { key: 'modelName', label: '机种' },
        { key: 'projectCode', label: '项目号' },
        { key: 'pm', label: 'PM' }
      ]
      if (this.showMcDimension) base.push({ key: 'mc', label: 'MC' })
      base.push({ key: 'factory', label: '工厂' }, { key: 'pic', label: 'PIC' })
      base.push({ key: 'materialType', label: '类型' })
      return base
    },
    filtered() {
      if (this.keyword) return true
      return Object.values(this.filters).some((v) => Array.isArray(v) && v.length > 0)
    },
    /** 提交候选行数（不含空行） */
    submitCandidateCount() {
      return this.rows.filter((r) => this.hasBusinessKey(r)).length
    },
    /** 光学投产里的机种（BOM 只允许用这些机种） */
    demandModels() {
      const set = new Set()
      for (const row of this.allRows || []) {
        const m = String(row?.modelName == null ? '' : row.modelName).trim()
        if (m) set.add(m)
      }
      return Array.from(set).sort((a, b) => a.localeCompare(b, 'zh-CN'))
    },
    model() {
      return {
        sheetId: SHEET_ID,
        sheetName: '光学投产汇总',
        workbookId: 'mp-demand-wb',
        workbookName: '光学投产汇总 + BOM维护',
        columns: this.columns,
        rows: this.rows,
        periods: this.periods,
        // 列宽按全量数据算，筛选后列宽不会忽宽忽窄
        autofitRows: this.allRows,
        // 月汇总列只在「全部」视图出现（周列前面），个人视图不显示
        monthSummary: this.monthSummaryEnabled,
        // 读回数据时靠它跳过月汇总块，找到真正的周列
        monthCount: this.monthCount,
        headerRows: (this.periods || []).length ? 2 : 1,
        // 同一「机种 + 项目号」为一组，组末画双横线；行数变了也不会错位
        // 含多个 MC 时（全部视图 / 白名单账号的个人视图）先按 MC 分组，避免同名机种跨 MC 混组
        groupBy: this.showMcDimension
          ? ['mc', 'modelName', 'projectCode']
          : ['modelName', 'projectCode'],
        // 第二张表：BOM维护（按机种分组）
        secondSheet: this.bomModel
      }
    },
    /** 第二个 Sheet：BOM维护（机种列限制为光学投产里已有的机种） */
    bomModel() {
      const cols = this.bomColumns || []
      if (!cols.length) return null
      return {
        sheetId: BOM_SHEET_ID,
        sheetName: 'BOM维护',
        columns: cols,
        rows: this.bomRows,
        autofitRows: this.bomAllRows,
        groupBy: ['modelName']
      }
    },
    periodHint() {
      const ps = this.periods || []
      if (!ps.length) return '—'
      const groups = groupPeriodsByYear(ps)
      const ranges = groups.map(
        (g) => `${g.year}：${g.periods[0].label} → ${g.periods[g.periods.length - 1].label}`
      )
      return `${ps.length} 列；${ranges.join('；')}`
    },
    /**
     * 月汇总列数：与 mpBuildWorkbook 的 monthlyBuckets 同算法（按年到月去重）。
     * 页面的 model 里需要它，读回数据时才知道周列从第几列开始。
     */
    monthCount() {
      if (!this.monthSummaryEnabled) return 0
      const seen = new Set()
      for (const p of this.periods || []) {
        const start = String(p?.label || '').split('`')[0]
        const slash = start.indexOf('/')
        const month = slash > 0 ? Number(start.slice(0, slash)) : 0
        const year = Number(p?.year) || 0
        if (month && year) seen.add(`${year}-${month}`)
      }
      return seen.size
    },
    /** 月汇总只在「全部」视图出现 */
    monthSummaryEnabled() {
      return this.viewMode === 'all'
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    async bootstrap() {
      const scope = await loadMcScope()
      this.scopeLabel = scope.label
      this.selfMc = scope.mc || ''
      this.versionNo = ''
      await this.reload()
    },
    /** 切换「个人 / 全部」：重新按视图取数，并清掉筛选 */
    async onViewModeChange(mode) {
      if (this.dirty) {
        try {
          await ElMessageBox.confirm('切换视图会丢弃当前未提交的修改，确定继续？', '切换视图', {
            type: 'warning',
            confirmButtonText: '继续',
            cancelButtonText: '取消'
          })
        } catch (e) {
          this.viewMode = mode === 'all' ? 'self' : 'all'
          return
        }
      }
      this.resetFilters()
      await this.reload()
    },
    /** 渲染层报错：把真实原因显示出来，避免只剩白板 */
    onSheetError(msg) {
      this.lastError = `表格渲染失败：${msg}（详见浏览器控制台）`
    },
    /** 记录改过哪些表（多 Sheet 时只提交真正改过的那张） */
    onSheetChange(sheetId) {
      this.dirty = true
      if (sheetId && !this.editedSheets.includes(sheetId)) {
        this.editedSheets = [...this.editedSheets, sheetId]
      }
    },
    optionsOf(key) {
      const set = new Set()
      for (const row of this.allRows || []) {
        const v = String(row?.[key] == null ? '' : row[key]).trim()
        if (v) set.add(v)
      }
      return Array.from(set).sort((a, b) => a.localeCompare(b, 'zh-CN'))
    },
    hasBusinessKey(row) {
      return ['modelName', 'projectCode', 'materialType'].some(
        (k) => String(row?.[k] == null ? '' : row[k]).trim() !== ''
      )
    },
    /**
     * 把表格里当前编辑写回 allRows（按展示顺序逐行对位），
     * 这样切换筛选条件不会丢掉未提交的修改。
     */
    captureEdits() {
      if (!this.canEditHere) return
      const shown = this.$refs.sheet?.readRowsAt?.(this.rows.length)
      if (!Array.isArray(shown) || shown.length !== this.rows.length) return
      shown.forEach((row, i) => {
        const at = this.rowIndexes[i]
        if (at == null) return
        this.allRows[at] = { ...this.allRows[at], ...row }
      })
    },
    applyFilters() {
      this.captureEdits()
      this.rows = this.filteredRows()
      this.dataEpoch += 1
    },
    resetFilters() {
      this.captureEdits()
      this.keyword = ''
      Object.keys(this.filters).forEach((k) => {
        this.filters[k] = []
      })
      this.rows = this.filteredRows()
      this.dataEpoch += 1
    },
    /** 只清筛选状态 + 重算展示行，不读表格（重建数据时用） */
    resetFilterState() {
      this.keyword = ''
      Object.keys(this.filters).forEach((k) => {
        this.filters[k] = []
      })
      this.rows = this.filteredRows()
    },
    /** 按筛选条过滤 allRows；空主键的新行不受筛选影响，避免刚插入就消失 */
    filteredRows() {
      const kw = String(this.keyword || '').trim().toLowerCase()
      const active = {}
      Object.keys(this.filters).forEach((k) => {
        const list = (this.filters[k] || []).map((v) => String(v).trim())
        if (list.length) active[k] = new Set(list)
      })
      const out = []
      const indexes = []
      ;(this.allRows || []).forEach((row, i) => {
        if (!this.hasBusinessKey(row)) {
          out.push(row)
          indexes.push(i)
          return
        }
        for (const key of Object.keys(active)) {
          const v = String(row?.[key] == null ? '' : row[key]).trim()
          if (!active[key].has(v)) return
        }
        if (kw) {
          const hay = ['modelName', 'projectCode', 'pic']
            .map((k) => String(row?.[k] == null ? '' : row[k]).toLowerCase())
            .join('\u0001')
          if (!hay.includes(kw)) return
        }
        out.push(row)
        indexes.push(i)
      })
      this.rowIndexes = indexes
      return out
    },
    /**
     * 排序：让同一个「机种 + 项目号」的行连续（分组线才有意义），组内保持原始顺序。
     * 全部视图先按 MC，避免不同人的同名机种混到一组。
     */
    sortRows(list) {
      const text = (v) => String(v == null ? '' : v).trim()
      const fields = this.showMcDimension
        ? ['mc', 'modelName', 'projectCode']
        : ['modelName', 'projectCode']
      return (list || [])
        .map((row, i) => ({ row, i }))
        .sort((a, b) => {
          for (const f of fields) {
            const c = text(a.row[f]).localeCompare(text(b.row[f]), 'zh-CN')
            if (c) return c
          }
          return a.i - b.i
        })
        .map((x) => x.row)
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        // 默认进「个人」：首次加载显式传 self，之后按当前视图取数。
        // （以前不传 scope 由服务端决定，非 MC 账号会被落到只读的全部视图）
        const data = await loadMpDemand(this.viewMode || 'self')
        this.columns = data?.columns || []
        this.canEditAll = data?.canEditAll === true
        this.isMcPerson = data?.isMcPerson === true
        this.readonly = data?.canEdit !== true
        this.versionNo = data?.versionNo || ''
        const rawRows = data?.rows || []
        // 须先写入 canEditAll / viewMode，再算 showMcDimension 后排序
        this.allRows = this.showMcDimension ? this.sortRows(rawRows) : rawRows
        let periods = normalizePeriods(data?.periods || [])
        if (!periods.length) {
          periods = normalizePeriods(await getMpPeriods())
        }
        this.periods = periods
        // BOM 维护作为第二个 Sheet 一起加载：光学投产里没有的机种 BOM 不允许存在
        await this.reloadBom()
        this.resetFilterState()
        this.ready = true
        this.dirty = false
        this.pvaReachable = true
        // 强制重建表格：列/行都在这里换了，不重建会留着旧画布
        this.dataEpoch += 1
      } catch (e) {
        this.lastError = readMpError(e)
        const status = e?.response?.status
        const noResponse = e?.code === 'ERR_NETWORK' || !e?.response
        this.pvaReachable = !noResponse
        if ((status === 401 || status === 403) && !this.lastError) {
          this.lastError = '请先登录后再访问（建议从系统门户进入）'
        }
        this.ready = false
      } finally {
        this.loading = false
      }
    },
    /** 读 BOM维护（第二个 Sheet）：个人视图只取本人机种的行 */
    async reloadBom() {
      try {
        const bom = await loadMpBom()
        this.bomColumns = bom?.columns || []
        const all = bom?.rows || []
        if (this.viewMode === 'all' || this.canEditAll) {
          this.bomAllRows = all
          this.bomRows = all
          return
        }
        const allowed = new Set(
          (this.allRows || [])
            .map((r) => String(r?.modelName == null ? '' : r.modelName).trim())
            .filter(Boolean)
        )
        const mine = all.filter((r) =>
          allowed.has(String(r?.modelName == null ? '' : r.modelName).trim())
        )
        this.bomAllRows = mine
        this.bomRows = mine
      } catch (e) {
        // BOM 读不到不影响光学投产主表，只在控制台记一笔
        console.warn('[mp] BOM 读取失败', e)
        this.bomColumns = []
        this.bomAllRows = []
        this.bomRows = []
      }
    },
    /**
     * 导出 Excel。
     * - 个人视图：导出我自己的全部数据（不带版本号）
     * - 全部视图：导出全部 MC 的数据（带版本号）
     * 导出内容始终取「当前表里的最新编辑」，不受筛选影响（否则改完导出会少行）。
     */
    async exportExcel() {
      if (this.exporting || this.loading) return
      this.exporting = true
      this.lastError = ''
      try {
        const base = this.snapshotRows()
        // 个人视图只导自己的；全部视图导出全部人
        const me = String(this.selfMc || '').trim().toLowerCase()
        const data = this.viewMode === 'all' || this.canEditAll
          ? base
          : base.filter((row) => {
            const mc = String(row?.mc == null ? '' : row.mc).trim().toLowerCase()
            return !mc || mc === me
          })
        if (!data.length) {
          this.lastError = this.viewMode === 'all'
            ? '当前没有可导出的数据'
            : `没有属于你（${this.selfMc}）的数据可导出`
          return
        }
        const res = await exportDemandExcel({
          periods: this.periods,
          rows: data,
          includeVersion: this.viewMode === 'all',
          versionNo: this.versionNo,
          // 月汇总列（全部视图才有），放在周列前面，与页面一致
          monthSummary: this.monthSummaryEnabled,
          // 组末画粗线，和页面上的分组一致
          groupBy: this.showMcDimension
            ? ['mc', 'modelName', 'projectCode']
            : ['modelName', 'projectCode']
        })
        ElMessage.success(`已导出 ${res.rows} 行到 ${res.fileName}`)
      } catch (e) {
        this.lastError = `导出失败：${e?.message || e}`
      } finally {
        this.exporting = false
      }
    },
    /**
     * 当前表里的最新数据：先读回画布，再把筛选外的行补回，保证是「完整数据集」。
     */
    snapshotRows() {
      const shown = this.$refs.sheet?.readRowsAt?.(this.rows.length)
      if (!Array.isArray(shown) || shown.length !== this.rows.length) {
        return this.allRows || []
      }
      const merged = [...(this.allRows || [])]
      shown.forEach((row, i) => {
        const at = this.rowIndexes[i]
        if (at == null) return
        merged[at] = { ...merged[at], ...row }
      })
      return merged
    },
    pickImportFile() {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      if (!this.canEditHere) return
      this.lastError = ''
      const el = this.$refs.importInput
      if (!el) return
      el.value = ''
      el.click()
    },
    /**
     * 导入 Excel：按「年份 + 区间文案」对齐周列，读回后直接写入表格并提交。
     * 提交后后端自动生成新版本号，页面随之刷新。
     */
    async onImportFileChange(evt) {
      const file = evt?.target?.files?.[0]
      if (!file || this.importing) return
      if (!this.canEditHere) {
        this.lastError = '当前视图只读，不能导入'
        return
      }
      this.importing = true
      this.lastError = ''
      try {
        const buf = await file.arrayBuffer()
        const parsed = parseDemandExcel(buf, this.periods)
        if (!parsed.rows.length) {
          this.lastError = 'Excel 里没有可导入的数据行'
          return
        }
        // 归属校验：MC 人员只能导入自己的行，出现别人的 MC 直接拦下
        const ownership = validateImportOwnership(parsed, {
          selfMc: this.selfMc,
          canEditAll: this.canEditAll
        })
        if (!ownership.ok) {
          await ElMessageBox.alert(
            ownership.message,
            '导入被拒绝：含其他 MC 的数据',
            {
              type: 'error',
              confirmButtonText: '我知道了',
              dangerouslyUseHTMLString: false,
              // 长列表允许滚动查看
              customClass: 'mp-import-error-box'
            }
          ).catch(() => {})
          this.lastError = `导入被拒绝：有 ${ownership.foreign.length} 行的 MC 不是你本人（${this.selfMc}）`
          return
        }
        const tips = [`共 ${parsed.rows.length} 行`]
        if (parsed.ignoredColumns) tips.push(`忽略 ${parsed.ignoredColumns} 个对不上的周列`)
        if (parsed.skippedRows) tips.push(`跳过 ${parsed.skippedRows} 个空行`)
        tips.push(`对齐 ${parsed.matchedColumns} 个周区间`)
        if (ownership.blankMc) tips.push(`${ownership.blankMc} 行 MC 为空，提交时按你本人归属`)
        if (!parsed.hasMcColumn) tips.push('文件没有 MC 列，全部按你本人归属')
        let confirm = true
        try {
          await ElMessageBox.confirm(
            `${tips.join('；')}。导入会覆盖同「机种 + 项目号 + 类型」的现有数据，`
              + '并生成新的版本号，确定继续？',
            '确认导入',
            { type: 'warning', confirmButtonText: '导入并提交', cancelButtonText: '取消' }
          )
        } catch (e) {
          confirm = false
        }
        if (!confirm) return

        this.saving = true
        const res = await saveMpAll({ demandRows: parsed.rows, periods: this.periods })
        const demandRes = res?.demand || {}
        if (demandRes.versionNo) this.versionNo = demandRes.versionNo
        const parts = [`已导入并提交 ${demandRes.rows ?? parsed.rows.length} 行`]
        if (demandRes.duplicated) parts.push(`合并重复主键 ${demandRes.duplicated} 行`)
        if (demandRes.purged) parts.push(`清理过期区间 ${demandRes.purged} 条`)
        ElMessage.success(parts.join('，'))
        this.dirty = false
        await this.reload()
      } catch (e) {
        const msg = readMpError(e)
        this.lastError = `导入失败：${msg}`
        if (/不是\s*你本人|含其他 MC|第\s*\d+\s*行/.test(msg)) {
          await ElMessageBox.alert(msg, '导入被拒绝', {
            type: 'error',
            confirmButtonText: '我知道了',
            customClass: 'mp-import-error-box'
          }).catch(() => {})
        }
      } finally {
        this.saving = false
        this.importing = false
        if (evt?.target) evt.target.value = ''
      }
    },
    addRows() {
      if (!this.canEditHere) return

      const blank = () => {
        const row = {}
        for (const c of this.columns) row[c.key] = ''
        if (this.columns.some((c) => c.key === 'mc')) row.mc = this.selfMc
        row.qty = new Array(this.periods.length).fill('')
        return row
      }
      this.captureEdits()
      this.allRows = [...this.allRows, ...Array.from({ length: 5 }, blank)]
      this.rows = this.filteredRows()
      this.dataEpoch += 1
      this.dirty = true
    },
    async submit() {
      if (!this.canEditHere) {
        this.lastError = this.canSubmit
          ? '「全部」视图只读，切回「个人」视图再提交'
          : '当前账号不在项目清单 MC 名单中，只能查看，不能提交'
        return
      }
      const shown = this.$refs.sheet?.readRowsAt?.(this.rows.length)
      if (!Array.isArray(shown)) {
        this.lastError = '表格尚未就绪'
        return
      }
      // 表头筛选（Univer 自带）隐藏掉的行不提交
      const hidden = this.$refs.sheet?.filteredOutDataRows?.() || new Set()
      const me = String(this.selfMc || '').trim()
      const payload = []
      let skipped = 0
      shown.forEach((row, i) => {
        if (hidden.has(i)) {
          skipped++
          return
        }
        if (!this.hasBusinessKey(row)) return // 空行不提交
        if (!this.canEditAll && me) {
          const mc = String(row?.mc == null ? '' : row.mc).trim()
          if (mc && mc.toLowerCase() !== me.toLowerCase()) {
            skipped++
            return
          }
          if (!mc) row.mc = me
        }
        payload.push(row)
      })
      if (!payload.length) {
        this.lastError = '筛选后没有可提交的数据行（机种 / 项目号 / 类型 至少填一个）'
        return
      }
      const scopeTip = this.filtered
        ? `本次只提交筛选后的 ${payload.length} 行，其余行保持不动`
        : `本次提交全部 ${payload.length} 行`
      try {
        await ElMessageBox.confirm(
          `${scopeTip}${skipped ? `（已跳过 ${skipped} 行：被表头筛选隐藏或不属于你）` : ''}。` +
            '按「机种 + 项目号 + 类型」主键覆盖，确定继续？',
          '确认提交',
          { type: 'warning', confirmButtonText: '确定提交', cancelButtonText: '取消' }
        )
      } catch (e) {
        return
      }
      // 只提交实际改过的表：
      // - 改过 BOM 页签 → 提交 BOM（后端按机种覆盖）
      // - 改过光学投产页签，或无法判断 → 提交光学投产
      // - 两张都改过 → 一起提交（后端先落光学投产，新增的机种才能被 BOM 引用）
      // 光学投产里有的机种，BOM 可以没有；但 BOM 多出的机种后端会拒绝。
      const touched = this.editedSheets || []
      const submitBom = touched.includes(BOM_SHEET_ID)
      const submitDemand = touched.length === 0 || touched.includes(SHEET_ID)
      const bomPayload = submitBom
        ? (this.$refs.sheet?.readSecondRows?.() || [])
        : null

      this.saving = true
      this.lastError = ''
      try {
        const res = await saveMpAll({
          demandRows: submitDemand ? payload : null,
          periods: submitDemand ? this.periods : null,
          bomRows: bomPayload
        })
        const demandRes = res?.demand || {}
        const bomRes = res?.bom || {}
        if (demandRes.versionNo || bomRes.versionNo) {
          this.versionNo = demandRes.versionNo || bomRes.versionNo
        }
        const parts = []
        if (submitDemand) {
          parts.push(`已提交光学投产 ${demandRes.rows ?? payload.length} 行`)
          if (demandRes.duplicated) parts.push(`合并重复主键 ${demandRes.duplicated} 行`)
          if (demandRes.purged) parts.push(`清理过期区间 ${demandRes.purged} 条`)
        }
        if (submitBom) parts.push(`已提交 BOM ${bomRes.rows ?? bomPayload.length} 行`)
        const ver = demandRes.versionNo || bomRes.versionNo
        if (ver) parts.push(`版本 ${ver}`)
        ElMessage.success(parts.join('，'))
        this.dirty = false
        this.editedSheets = []
        await this.reload()
      } catch (e) {
        const msg = readMpError(e)
        this.lastError = msg
        // 后端会逐行报「哪些行的 MC 不是你本人」/「BOM 机种不存在」，多行时用弹窗完整展示
        if (/不是\s*你本人|不能提交[\s\S]*第\s*\d+\s*行|含其他 MC|机种在「光学投产汇总」里不存在/.test(msg)) {
          await ElMessageBox.alert(msg, '提交被拒绝', {
            type: 'error',
            confirmButtonText: '我知道了',
            customClass: 'mp-import-error-box'
          }).catch(() => {})
        }
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style scoped>
.mp-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 20px 28px 32px;
}
.mp-shell { width: 100%; max-width: none; }
.mp-header { display: flex; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
.mp-title { font-size: 24px; margin: 0 0 8px; }
.mp-sub { margin: 0; font-size: 13px; line-height: 1.6; color: #52616f; }
.mp-tags { display: flex; flex-direction: column; gap: 8px; align-items: flex-end; }
.mp-alert { margin-bottom: 12px; }
.mp-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 10px; flex-wrap: wrap; }
.mp-hint { font-size: 12px; color: #6b7c8f; }
/* 第二行筛选条 */
.mp-filterbar {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 12px;
  padding: 8px 10px;
  background: #fff;
  border: 1px solid #dde6ef;
  border-radius: 6px;
}
.mp-kw { width: 220px; }
.mp-f { width: 160px; }
.mp-filter-hint { margin-left: auto; font-size: 12px; color: #5a6b7c; }
/* 触发系统选文件的 input，只在点按钮时用，不显示在界面上 */
.mp-file-input { display: none; }

.mp-readonly-tip {
  margin: 0 0 10px;
  padding: 6px 10px;
  font-size: 12px;
  color: #8a5a00;
  background: #fff7e6;
  border: 1px solid #ffe0a3;
  border-radius: 4px;
}
.mp-foot { margin-top: 10px; font-size: 12px; color: #7a8a99; line-height: 1.6; }
.mp-empty-tip {
  margin: 0 0 10px;
  padding: 6px 10px;
  font-size: 12px;
  color: #2c5d8f;
  background: #eef6ff;
  border: 1px solid #c9e0f7;
  border-radius: 4px;
}
</style>

<style>
/* 导入校验失败弹窗：行数多时能滚动看完整列表 */
.mp-import-error-box {
  max-width: 620px;
}
.mp-import-error-box .el-message-box__message {
  max-height: 52vh;
  overflow-y: auto;
  white-space: pre-wrap;
  line-height: 1.65;
  font-size: 13px;
  word-break: break-word;
}
</style>
