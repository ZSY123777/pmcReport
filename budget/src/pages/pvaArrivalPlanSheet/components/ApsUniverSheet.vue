<template>
  <div class="apsu-shell" @contextmenu.prevent.stop>
    <div ref="host" class="apsu-host" />
  </div>
</template>

<script>
import { createUniver, LocaleType, mergeLocales } from '@univerjs/presets'
import { UniverSheetsCorePreset } from '@univerjs/preset-sheets-core'
import UniverPresetSheetsCoreZhCN from '@univerjs/preset-sheets-core/locales/zh-CN'
import { CalculationMode } from '@univerjs/sheets-formula'
import '@univerjs/preset-sheets-core/lib/index.css'
import '@univerjs/sheets/facade'
import '@univerjs/engine-formula/facade'
import '@univerjs/ui/facade'
import '@univerjs/sheets-ui/facade'
import {
  buildUniverCellData,
  colLetter,
  isArrivalPlanEditableRow,
  mergeRowWithCellPatch,
  modelColIndex
} from '../apsUniverData'

export default {
  name: 'ApsUniverSheet',
  props: {
    headers: { type: Array, default: () => [] },
    rows: { type: Array, default: () => [] },
    formulas: { type: Array, default: () => [] },
    rowNos: { type: Array, default: () => [] },
    merges: { type: Array, default: () => [] },
    headerRow: { type: Number, default: 8 },
    sheetName: { type: String, default: '到料计划' },
    loading: { type: Boolean, default: false },
    /** 每次后端拉取成功后 +1，驱动完整重建工作簿 */
    dataEpoch: { type: Number, default: 0 },
    styleCatalog: { type: Object, default: () => ({}) },
    /** 非管理员：C 列采购不可改（与飞书筛选视图一致） */
    lockOwnerCol: { type: Boolean, default: false }
  },
  emits: ['dirty', 'render-error', 'edit-rejected'],
  data () {
    return {
      _univer: null,
      _univerAPI: null,
      _disposed: false,
      _listener: null,
      _disposables: [],
      _edits: {},
      _ignore: false,
      _builtEpoch: -1,
      _rowNoByDisplay: {},
      _renderFailStreak: 0,
      _pendingEpoch: -1,
      _rowIndexByDisplay: {},
      _rejectToastAt: 0,
      /** 重建工作簿后的抑制窗口：此时间点前收到的 SheetValueChanged 一律忽略 */ 
      _suppressUntil: 0
    }
  },
  watch: {
    dataEpoch (n) {
      if (!this._univerAPI) {
        this._pendingEpoch = n
        return
      }
      this.$nextTick(() => this.buildWorkbook())
    }
  },
  mounted () {
    this.initUniver()
  },
  beforeUnmount () {
    this.destroyUniver()
  },
  methods: {
    initUniver () {
      if (this._disposed) return
      const el = this.$refs.host
      if (!el) return
      const { univer, univerAPI } = createUniver({
        locale: LocaleType.ZH_CN,
        locales: {
          [LocaleType.ZH_CN]: mergeLocales(UniverPresetSheetsCoreZhCN)
        },
        presets: [
          UniverSheetsCorePreset({
            container: el,
            toolbar: false,
            formulaBar: false,
            footer: true,
            formula: { initialFormulaComputing: CalculationMode.WHEN_EMPTY }
          })
        ]
      })
      this._univer = univer
      this._univerAPI = univerAPI
      this.bindEvents()
      this.$nextTick(() => {
        if (this._pendingEpoch >= 0) {
          const wait = this._pendingEpoch
          this._pendingEpoch = -1
          if (wait === this.dataEpoch) this.buildWorkbook()
        } else {
          this.buildWorkbook()
        }
      })
    },
    bindEvents () {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      const evt = univerAPI.Event?.SheetValueChanged
      if (evt) {
        this._disposables.push(univerAPI.addEvent(evt, (params) => {
          if (this._ignore) return
          this.onSheetValueChanged(params)
        }))
      }
    },
    onSheetValueChanged (params) {
      // 重建工作簿时，Univer 会把「程序写入的值」也派发成 SheetValueChanged（异步，晚于 set）。 
      // 不拦住的话，刷新/新增行后页面明明没动过，却会凭空出现「保存(n)」。
      if (Date.now() < this._suppressUntil) return
      const cellValue = params?.payload?.params?.cellValue
      if (!cellValue) return
      const edits = { ...this._edits }
      const ownerCol = 2
      for (const rKey of Object.keys(cellValue)) {
        // Univer 的行/列索引可能是小数（缩放、合并区边界），必须先取整：
        // 小数键查 _rowNoByDisplay 会落空 → 误报「未绑定飞书行号」；
        // 用小数进 colLetter 还会算出错误列名（A + 1.5 → B），保存时写到隔壁列。
        const r = Math.round(Number(rKey))
        if (!Number.isFinite(r)) continue
        const rowNo = this._rowNoByDisplay?.[r]
        const rowObj = cellValue[rKey]
        const colPatch = {}
        for (const cKey of Object.keys(rowObj)) {
          const c = Math.round(Number(cKey))
          if (!Number.isFinite(c)) continue
          const cell = rowObj[cKey]
          colPatch[c] = cell?.v == null ? '' : cell.v
        }
        if (!rowNo || rowNo < 9) {
          this.emitRowRejected(
            '该行未绑定飞书行号：请点工具栏「新增到料行」（勿在表内右键/快捷键插行），插入后刷新再编辑。'
          )
          continue
        }
        const ri = this._rowIndexByDisplay?.[r]
        const line = ri != null ? (this.rows[ri] || []) : []
        const mi = modelColIndex(this.headers)
        if (mi >= 0) {
          const mk = `${rowNo}:${colLetter(mi)}`
          if (edits[mk] != null && String(edits[mk]) !== '') {
            colPatch[mi] = edits[mk]
          }
        }
        const merged = mergeRowWithCellPatch(line, colPatch, this.headers)
        if (!isArrivalPlanEditableRow(merged, this.headers)) continue
        for (const cKey of Object.keys(rowObj)) {
          // 这里必须和上面一样取整：用小数算 colLetter 会把值写到相邻列
          const c = Math.round(Number(cKey))
          if (!Number.isFinite(c)) continue
          if (this.lockOwnerCol && c === ownerCol) continue
          edits[`${rowNo}:${colLetter(c)}`] = colPatch[c]
        }
      }
      this._edits = edits
      this.$emit('dirty', edits)
    },
    emitRowRejected (msg) {
      const now = Date.now()
      if (now - this._rejectToastAt < 4000) return
      this._rejectToastAt = now
      this.$emit('edit-rejected', msg)
    },
    getSelectedDataRowIndex () {
      try {
        const ws = this._univerAPI?.getActiveWorkbook?.()?.getActiveSheet?.()
        const rng = ws?.getActiveRange?.()
        if (!rng) return -1
        const row = typeof rng.getRow === 'function'
          ? rng.getRow()
          : (rng.getRange?.()?.startRow ?? -1)
        if (!Number.isFinite(row) || row < 1) return -1
        const ri = this._rowIndexByDisplay?.[row]
        return Number.isFinite(ri) ? ri : -1
      } catch {
        return -1
      }
    },
    lockSheetStructure () {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      const ws = wb?.getActiveSheet?.()
      if (!ws) return
      try {
        const WPt = univerAPI.Enum?.WorkbookPermissionPoint
        const SPt = univerAPI.Enum?.WorksheetPermissionPoint
        const wbPerm = wb.getWorkbookPermission?.()
        if (wbPerm && WPt) {
          wbPerm.setPoint(WPt.InsertRow, false)
          wbPerm.setPoint(WPt.DeleteRow, false)
          wbPerm.setPoint(WPt.InsertColumn, false)
          wbPerm.setPoint(WPt.DeleteColumn, false)
        }
        const wsPerm = ws.getWorksheetPermission?.()
        if (wsPerm && SPt) {
          wsPerm.setPoint(SPt.InsertRow, false)
          wsPerm.setPoint(SPt.DeleteRow, false)
          wsPerm.setPoint(SPt.InsertColumn, false)
          wsPerm.setPoint(SPt.DeleteColumn, false)
        }
      } catch (e) {
        console.warn('[ApsUniverSheet] lockSheetStructure', e)
      }
    },
    buildWorkbookPayload () {
      const built = buildUniverCellData({
        headers: this.headers,
        rows: this.rows,
        formulas: this.formulas,
        rowNos: this.rowNos,
        merges: this.merges,
        headerRow: this.headerRow,
        styleCatalog: this.styleCatalog,
        compact: true
      })
      this._rowNoByDisplay = built.rowNoByDisplay || {}
      this._rowIndexByDisplay = {}
      for (let i = 0; i < this.rows.length; i++) {
        const dr = 1 + i
        this._rowIndexByDisplay[dr] = i
      }
      const { cellData, mergeData, columnData, rowData } = built

      const rowCount = Math.max(this.rows.length + 4, 12)
      const colCount = Math.max(this.headers.length + 2, 12)

      return {
        id: 'aps-workbook',
        sheetOrder: ['aps-sheet'],
        sheets: {
          'aps-sheet': {
            id: 'aps-sheet',
            name: this.sheetName || '到料计划',
            rowCount,
            columnCount: colCount,
            cellData,
            mergeData: mergeData || [],
            columnData: columnData || {},
            rowData: rowData || {},
            defaultRowHeight: 26,
            defaultColumnWidth: 96,
            defaultStyle: {
              ff: '微软雅黑',
              fs: 10,
              vt: 2,
              ht: 1
            },
            showGridlines: 0,
            gridlinesColor: '#FFFFFF',
            freeze: {
              xSplit: 0,
              ySplit: 1,
              startRow: 1,
              startColumn: 0
            }
          }
        }
      }
    },
    disposeActiveWorkbook () {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      try {
        const wb = univerAPI.getActiveWorkbook?.()
        const id = wb?.getId?.()
        if (id) univerAPI.disposeUnit(id)
      } catch { /* 首次加载 */ }
    },
    buildWorkbook () {
      if (!this._univerAPI || this._disposed) return
      if (!this.headers.length && !this.rows.length) return
      if (this._builtEpoch === this.dataEpoch && this._univerAPI.getActiveWorkbook?.()) return

      try {
        this._ignore = true
        // Univer 的 SheetValueChanged 是异步派发的，`_ignore` 在 finally 里就复位了，
        // 拦不住稍后才到的事件。这里再开一个时间窗口兜底，避免刷新后凭空出现未保存改动。
        this._suppressUntil = Date.now() + 1000
        this._edits = {}
        this.disposeActiveWorkbook()
        this._univerAPI.createWorkbook(this.buildWorkbookPayload())
        try {
          const ws = this._univerAPI.getActiveWorkbook?.()?.getActiveSheet?.()
          if (ws?.setHiddenGridlines) ws.setHiddenGridlines(true)
        } catch { /* */ }
        this.$nextTick(() => this.lockSheetStructure())
        this._builtEpoch = this.dataEpoch
        this._renderFailStreak = 0
      } catch (e) {
        this._renderFailStreak += 1
        console.error('[ApsUniverSheet] createWorkbook failed', e)
        this.$emit('render-error', e)
        if (this._renderFailStreak < 2) {
          this.rebuildUniver()
        }
      } finally {
        this._ignore = false
      }
    },
    rebuildUniver () {
      if (this._disposed) return
      this.destroyUniver(false)
      this.$nextTick(() => {
        if (!this._disposed) this.initUniver()
      })
    },
    destroyUniver (markDisposed = true) {
      if (markDisposed) this._disposed = true
      if (this._listener) {
        try { this._listener.dispose?.() } catch { /* */ }
        this._listener = null
      }
      for (const d of this._disposables) {
        try { d?.dispose?.() } catch { /* */ }
      }
      this._disposables = []
      try {
        this._univer?.dispose?.()
      } catch { /* */ }
      this._univer = null
      this._univerAPI = null
      this._builtEpoch = -1
      const el = this.$refs.host
      if (el) el.innerHTML = ''
    }
  }
}
</script>

<style scoped>
.apsu-shell {
  display: flex;
  flex: 1;
  min-width: 0;
  min-height: 0;
  height: 100%;
  overflow: hidden;
}
.apsu-host {
  flex: 1;
  min-width: 0;
  min-height: 0;
  height: 100%;
  width: 100%;
}
</style>

<style>
/*
 * 兜底：物理屏蔽筛选入口（不影响 Ctrl+滚轮缩放，因为不依赖任何坐标/尺寸）。
 * 组件本身没加载 filter 插件，正常情况下这些元素根本不存在；
 * 这里加一层保护，防止未来误加插件后透出筛选按钮。
 */
.apsu-shell .univer-filter-button,
.apsu-shell .univer-sheets-filter-panel,
.apsu-shell [class*='filter-button'],
.apsu-shell [data-u-comp='sheet-filter'] {
  display: none !important;
  pointer-events: none !important;
}
</style>