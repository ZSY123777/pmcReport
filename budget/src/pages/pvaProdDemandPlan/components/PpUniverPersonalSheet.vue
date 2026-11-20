<template>
  <div class="pp-univer-shell">
    <div ref="host" class="pp-univer-host" />
    <div v-if="noteHint" class="pp-univer-note-bar" :title="noteHint">
      <span class="pp-univer-note-tag">注</span>
      <div class="pp-univer-note-body">
        <span v-if="noteSelectionLabel" class="pp-univer-note-where">{{ noteSelectionLabel }}</span>
        <span class="pp-univer-note-text">{{ noteHint }}</span>
      </div>
    </div>
  </div>
</template>

<script>
import { buildPpUniverWorkbookMulti } from '../ppBuildUniverWorkbook'
import { parseQtyNumber } from '../ppQtyFormat'
import { formatYieldDisplay, parseYieldForStore, parseYieldNumber } from '../ppYieldFormat'
import { createUniver, LocaleType, mergeLocales } from '@univerjs/presets'
import { UniverSheetsCorePreset } from '@univerjs/preset-sheets-core'
import UniverPresetSheetsCoreZhCN from '@univerjs/preset-sheets-core/locales/zh-CN'
import { UniverSheetsNotePreset } from '@univerjs/preset-sheets-note'
import UniverPresetSheetsNoteZhCN from '@univerjs/preset-sheets-note/locales/zh-CN'
import { UniverSheetsFilterPreset } from '@univerjs/preset-sheets-filter'
import UniverPresetSheetsFilterZhCN from '@univerjs/preset-sheets-filter/locales/zh-CN'
import { CalculationMode } from '@univerjs/sheets-formula'
import '@univerjs/preset-sheets-core/lib/index.css'
import '@univerjs/preset-sheets-note/lib/index.css'
import '@univerjs/preset-sheets-filter/lib/index.css'
import '@univerjs/sheets-filter/facade'
import '@univerjs/sheets/facade'
import '@univerjs/engine-formula/facade'
import '@univerjs/ui/facade'
import '@univerjs/sheets-ui/facade'
import {
  ResetScrollCommand,
  ScrollCommand,
  ScrollToCellCommand,
  ScrollToRangeOperation,
  SetScrollOperation,
  SetScrollRelativeCommand
} from '@univerjs/sheets-ui'

export default {
  name: 'PpUniverPersonalSheet',
  props: {
    workbookSheetDefs: { type: Array, default: () => [] },
    planBaseYear: { type: Number, default: 0 },
    sheetLoading: { type: Boolean, default: false },
    api: { type: Object, required: true },
    dataEpoch: { type: Number, default: 0 },
    expandPastPeriods: { type: Boolean, default: false }
  },
  emits: ['submit-request', 'active-sheet', 'context-note', 'negatives'],
  data() {
    return {
      _univer: null,
      _univerAPI: null,
      _disposables: [],
      _cellIndexBySheet: {},
      _editableBySheet: {},
      _sheetMeta: [],
      _activeSheetId: '',
      _booting: false,
      _ignoreChanges: false,
      _ignoreChangesUntil: 0,
      _userWrite: null,
      _onKeydown: null,
      _onHostPointer: null,
      _noteAtBySheet: {},
      _builtSig: '',
      _reloadTimer: null,
      noteHint: '',
      noteTotal: 0,
      noteSelectionLabel: '',
      _noteMenuDisposed: null,
      _noteCommitBound: false,
      _pendingPatch: false,
      _formulaBarLocked: null,
      _negScanTimer: null,
      _negHint: '',
      _formulaRecalc: false,
      _editingCell: null,
      _noteRefreshTimer: null,
      _editFlushTimer: null,
      _formulaBarEditLock: false,
      _flushSuppressUntil: null,
      _editLockUntil: 0,
      _onHostPointerDown: null,
      _scrollAnchor: null,
      _domScrollSnap: null,
      _scrollPinBound: false,
      _onScrollPin: null,
      _scrollCmdIds: null
    }
  },
  watch: {
    dataEpoch() {
      this.scheduleReload()
    },
    expandPastPeriods() {
      this.$nextTick(() => this.applyPastWeekColumnFold({ onlyActive: true }))
    }
  },
  mounted() {
    this.initUniver()
    this.reloadWorkbook()
    this._onKeydown = (e) => {
      if ((e.ctrlKey || e.metaKey) && String(e.key).toLowerCase() === 's') {
        e.preventDefault()
        this.$emit('submit-request')
      }
    }
    window.addEventListener('keydown', this._onKeydown)
  },
  beforeUnmount() {
    window.removeEventListener('keydown', this._onKeydown)
    this._onKeydown = null
    const el = this.$refs.host
    if (el && this._onHostPointer) {
      el.removeEventListener('mouseup', this._onHostPointer)
      el.removeEventListener('keyup', this._onHostPointer)
    }
    if (el && this._onHostPointerDown) {
      el.removeEventListener('pointerdown', this._onHostPointerDown, true)
    }
    this.unbindScrollPin()
    if (el && this._onHostContext) {
      el.removeEventListener('contextmenu', this._onHostContext)
    }
    this._onHostPointer = null
    this._onHostContext = null
    if (this._noteMenuDisposed) {
      try { this._noteMenuDisposed.dispose?.() } catch { /* */ }
      this._noteMenuDisposed = null
    }
    if (this._negScanTimer) clearTimeout(this._negScanTimer)
    this._negScanTimer = null
    if (this._noteRefreshTimer) clearTimeout(this._noteRefreshTimer)
    this._noteRefreshTimer = null
    if (this._editFlushTimer) clearTimeout(this._editFlushTimer)
    this._editFlushTimer = null
    this.teardownEvents()
    if (this._univer) {
      this._univer.dispose()
      this._univer = null
      this._univerAPI = null
    }
  },
  methods: {
    initUniver() {
      const el = this.$refs.host
      if (!el) return
      const { univer, univerAPI } = createUniver({
        locale: LocaleType.ZH_CN,
        locales: {
          [LocaleType.ZH_CN]: mergeLocales(
            UniverPresetSheetsCoreZhCN,
            UniverPresetSheetsNoteZhCN,
            UniverPresetSheetsFilterZhCN
          )
        },
        presets: [
          UniverSheetsCorePreset({
            container: el,
            toolbar: true,
            formulaBar: true,
            footer: true,
            // 值必须由公式算出来（填 100、良率 85% → 85），打开时也算
            formula: { initialFormulaComputing: CalculationMode.WHEN_EMPTY }
          }),
          UniverSheetsFilterPreset(),
          UniverSheetsNotePreset()
        ]
      })
      this._univer = univer
      this._univerAPI = univerAPI
      this.bindEvents()
      this.registerAddNoteContextMenu(univerAPI)
      this._onHostPointer = () => {
        if (this.isEditingCell()) return
        this.$nextTick(() => this.scheduleSelectionNoteRefresh())
      }
      this._onHostContext = () => {
        setTimeout(() => {
          this._ctxHit = this.getSelectionHit()
        }, 0)
      }
      el.addEventListener('mouseup', this._onHostPointer)
      el.addEventListener('keyup', this._onHostPointer)
      el.addEventListener('contextmenu', this._onHostContext)
      this._onHostPointerDown = () => {
        this._editLockUntil = Date.now() + 1500
        requestAnimationFrame(() => {
          const rc = this.getSelectionRc()
          if (!rc || this.isPeriodCellLocked(rc.r, rc.c)) return
          this._editingCell = { ...rc }
          this.lockFormulaBarForCellEdit(true)
          this.captureScrollAnchor()
          this.captureDomScrollSnap()
        })
      }
      el.addEventListener('pointerdown', this._onHostPointerDown, true)
      this.bindScrollPin()
    },
    registerAddNoteContextMenu(univerAPI) {
      // 批注入口：一个菜单搞定「添加 / 编辑」（点开时按格子是否已有批注带出原内容）。
      if (!univerAPI?.createMenu) {
        this.bindNoteCommit(univerAPI)
        return
      }
      if (this._noteMenuDisposed) {
        try { this._noteMenuDisposed.dispose?.() } catch { /* */ }
      }
      const vm = this
      const menu = univerAPI.createMenu({
        id: 'pp-personal-note',
        title: '添加/编辑批注',
        order: 4,
        action: () => {
          const hit = vm.getSelectionHit() || vm._ctxHit
          if (!hit?.row || !hit?.col) return
          vm.$emit('context-note', {
            row: hit.row,
            col: hit.col,
            sheetKind: hit.sheetKind || 'detail',
            existingNote: vm.selectedNoteText()
          })
        }
      })
      menu.appendTo(['contextMenu.mainArea', 'contextMenu.others'])
      this._noteMenuDisposed = menu
      this.bindNoteCommit(univerAPI)
    },
    /** Univer 批注保存（sheet.mutation.update-note）后写库；回车由编辑器自己触发保存。 */
    bindNoteCommit(univerAPI) {
      if (this._noteCommitBound) return
      const before = univerAPI?.Event?.BeforeCommandExecute
      if (!before) return
      const vm = this
      this._disposables.push(
        univerAPI.addEvent(before, (event) => {
          const id = String(event?.id || '')
          if (id !== 'sheet.mutation.update-note') return
          const p = event?.params || {}
          const rc = { r: Number(p.row), c: Number(p.col) }
          const hit = vm.hitAtRc(rc.r, rc.c)
          if (!hit?.row || !hit?.col) return
          const text = String(p.note?.note ?? '').trim()
          vm.api.onNoteCommit?.(hit.row, hit.col, text, hit.sheetKind || 'detail')
        })
      )
      this._noteCommitBound = true
    },
    /** 按 Univer 行列号找业务行/列。 */
    hitAtRc(r, c) {
      const sheetId = this.sheetIndexForActive()
      const cellIndex = this._cellIndexBySheet[sheetId]
      if (!cellIndex || !Number.isFinite(r) || !Number.isFinite(c)) return null
      return cellIndex.get(`${r},${c}`) || null
    },
    /** 当前选中格已有的批注文本：先取业务行 notes，再兜底读 Univer 批注模型。 */    selectedNoteText() {
      const hit = this.getSelectionHit() || this._ctxHit
      const fromRow = hit?.row && hit?.col && this.api?.cellNote
        ? String(this.api.cellNote(hit.row, hit.col) || '').trim()
        : (hit?.note ? String(hit.note).trim() : '')
      if (fromRow) return fromRow
      try {
        const sh = this._univerAPI?.getActiveWorkbook?.()?.getActiveSheet?.()
        const rc = this.getSelectionRc()
        if (sh && rc) {
          const noteObj = sh.getRange?.(rc.r, rc.c)?.getNote?.()
          const t = noteObj?.note == null ? '' : String(noteObj.note).trim()
          if (t) return t
        }
      } catch {
        /* facade optional */
      }
      return ''
    },
    /** 已有批注的格子也显示「添加批注」，点开后带出原内容再提交。 */
    selectionHasNote() {
      return this.selectedNoteText() !== ''
    },
    teardownEvents() {
      for (const d of this._disposables) {
        try { d?.dispose?.() } catch { /* */ }
      }
      this._disposables = []
    },
    bindEvents() {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      this.teardownEvents()
      const beforeEdit = univerAPI.Event?.BeforeCommandExecute
      if (beforeEdit) {
        this._disposables.push(
          univerAPI.addEvent(beforeEdit, (event) => {
            if (this._booting) return
            const id = String(event?.id || '')
            if (this.shouldBlockDetailNumfmtCommand(id)) {
              event.cancel = true
              return
            }
            // 批注入口已整体替换为我们的菜单（同 id 覆盖内置项），这里不再单独拦截。
            if (this.isEditStabilizeActive() && this.shouldFreezeViewportCommand(id)) {
              event.cancel = true
              return
            }
            if (this._ignoreChanges) return
            if (this.shouldBlockEditCommand(event)) {
              event.cancel = true
              return
            }
            this.captureEditSession(event)
            this.markUserWrite(event)
          })
        )
      }
      const editStartEv = univerAPI.Event?.SheetEditStarted || univerAPI.Event?.BeforeSheetEditStart
      const editEndEv = univerAPI.Event?.SheetEditEnded
      if (editStartEv) {
        this._disposables.push(
          univerAPI.addEvent(editStartEv, (params) => {
            const row = params?.row ?? params?.params?.row
            const col = params?.column ?? params?.params?.column
            if (row != null && col != null) {
              this._editingCell = { r: Number(row), c: Number(col) }
            } else {
              const rc = this.getSelectionRc()
              if (rc) this._editingCell = { ...rc }
            }
            this._ignoreChanges = true
            this.lockFormulaBarForCellEdit(true)
            this.captureScrollAnchor()
            this.captureDomScrollSnap()
          })
        )
      }
      const afterCmd = univerAPI.Event?.AfterCommandExecute || univerAPI.Event?.CommandExecuted
      if (afterCmd) {
        this._disposables.push(
          univerAPI.addEvent(afterCmd, (event) => {
            if (!this.isEditStabilizeActive() || !this._scrollAnchor) return
            const id = String(event?.id || event?.command?.id || '')
            this.initScrollCmdIds()
            if (!this._scrollCmdIds.has(id)) return
            this.$nextTick(() => this.restoreScrollAnchor())
          })
        )
      }
      if (editEndEv) {
        this._disposables.push(
          univerAPI.addEvent(editEndEv, () => {
            const rc = this._editingCell ? { ...this._editingCell } : this.getSelectionRc()
            this._ignoreChanges = false
            this._ignoreChangesUntil = 0
            this.flushEditCellToParent(rc)
            if (this._pendingPatch) {
              this._pendingPatch = false
              this.$nextTick(() => this.patchLiveSheetValues({ force: true }))
            }
            if (this._editFlushTimer) clearTimeout(this._editFlushTimer)
            this._editFlushTimer = setTimeout(() => {
              this._editFlushTimer = null
              this._editingCell = null
              this._scrollAnchor = null
              this._domScrollSnap = null
              this.lockFormulaBarForCellEdit(false)
              this._ignoreChangesUntil = Date.now() + 180
              this.scheduleSelectionNoteRefresh()
              this.scheduleNegativeScan()
            }, 100)
          })
        )
      }
      this._disposables.push(
        univerAPI.addEvent(univerAPI.Event.SheetValueChanged, (params) => {
          if (this._ignoreChanges || this._booting) return
          this.onSheetValueChanged(params)
        })
      )
      // 公式引擎算完会覆盖单元格值；用业务结果校正（仅在业务侧有明确值时）
      const formulaDone = univerAPI.getFormula?.()
      if (formulaDone?.calculationStart) {
        try {
          this._disposables.push(
            formulaDone.calculationStart(() => {
              if (this._booting) return
              this._formulaRecalc = true
            })
          )
        } catch {
          /* optional */
        }
      }
      if (formulaDone?.calculationEnd) {
        try {
          this._disposables.push(
            formulaDone.calculationEnd(() => {
              if (this._booting) return
              this._formulaRecalc = false
              if (this.isEditingCell()) return
              this.restoreDetailQtyNumfmt()
              this.scheduleNegativeScan()
            })
          )
        } catch {
          /* optional */
        }
      }
      const selectionEv = univerAPI.Event.SelectionChanged
        || univerAPI.Event.SelectionMoveEnd
        || univerAPI.Event.CellPointerUp
        || null
      if (selectionEv) {
        this._disposables.push(
          univerAPI.addEvent(selectionEv, () => {
            if (this.isEditingCell()) return
            this.scheduleSelectionNoteRefresh()
          })
        )
      }
      const ev = univerAPI.Event.ActiveSheetChanged || univerAPI.Event.SheetActivate || null
      if (ev) {
        this._disposables.push(
          univerAPI.addEvent(ev, () => {
            this.emitActiveSheet()
            if (this.isEditingCell()) return
            this.$nextTick(() => {
              this.applyPastWeekColumnFold({ onlyActive: true })
              this.scheduleSelectionNoteRefresh()
            })
          })
        )
      }
    },
    emitActiveSheet() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      const sid = sh?.getSheetId?.() || ''
      if (!sid || sid === this._activeSheetId) return
      this._activeSheetId = sid
      const meta = (this._sheetMeta || []).find((m) => m.id === sid)
      if (meta) this.$emit('active-sheet', { key: meta.key, kind: meta.kind, name: meta.name })
    },
    getSelectionRc() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      if (!sh) return null
      const range = sh.getSelection?.()?.getActiveRange?.()
        || sh.getActiveRange?.()
        || sh.getSelection?.()?.getCurrentCell?.()
      if (!range) return null
      const r = range.getRow?.() ?? range.startRow ?? range.row
      const c = range.getColumn?.() ?? range.startColumn ?? range.column
      if (r == null || c == null || !Number.isFinite(Number(r)) || !Number.isFinite(Number(c))) return null
      return { r: Number(r), c: Number(c) }
    },
    sheetIndexForActive() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      const sid = sh?.getSheetId?.() || ''
      if (sid && this._cellIndexBySheet[sid]) return sid
      const name = sh?.getSheetName?.() || ''
      const meta = (this._sheetMeta || []).find((m) => m.id === sid || m.name === name)
      return meta?.id || sid || this._sheetMeta[0]?.id || ''
    },
    isPeriodCellLocked(r, c) {
      const sheetId = this.sheetIndexForActive()
      const cellIndex = this._cellIndexBySheet[sheetId]
      const editable = this._editableBySheet[sheetId]
      if (!cellIndex) return false
      const key = `${r},${c}`
      if (!cellIndex.has(key)) return false
      return !(editable && editable.has(key))
    },
    isEditStabilizeActive() {
      return !!(this._editingCell || Date.now() < (this._editLockUntil || 0))
    },
    initScrollCmdIds() {
      if (this._scrollCmdIds) return
      this._scrollCmdIds = new Set([
        ScrollCommand?.id,
        ScrollToCellCommand?.id,
        SetScrollRelativeCommand?.id,
        ScrollToRangeOperation?.id,
        ResetScrollCommand?.id,
        SetScrollOperation?.id
      ].filter(Boolean))
    },
    activeFreezeCol0() {
      const sid = this.activeSheetId()
      const meta = (this._sheetMeta || []).find((m) => m.id === sid)
      return Number(meta?.freezeCol0) || 0
    },
    captureScrollAnchor() {
      const sh = this._univerAPI?.getActiveWorkbook?.()?.getActiveSheet?.()
      if (!sh?.getScrollState) return
      try {
        const st = sh.getScrollState()
        this._scrollAnchor = {
          sheetViewStartRow: st.sheetViewStartRow ?? 0,
          sheetViewStartColumn: st.sheetViewStartColumn ?? 0,
          offsetX: st.offsetX ?? 0,
          offsetY: st.offsetY ?? 0
        }
      } catch {
        /* optional facade */
      }
    },
    captureDomScrollSnap() {
      const root = this.$refs.host
      this._domScrollSnap = []
      if (!root) return
      root.querySelectorAll('div').forEach((el) => {
        if (el.scrollWidth > el.clientWidth + 2 || el.scrollHeight > el.clientHeight + 2) {
          this._domScrollSnap.push({
            el,
            left: el.scrollLeft,
            top: el.scrollTop
          })
        }
      })
    },
    /** 公式重算后 Univer 偶发套用百分比格式，会把 200 显示成 20000% */
    restoreDetailQtyNumfmt() {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      if (!wb || this._booting) return
      const metaById = new Map((this._sheetMeta || []).map((m) => [m.id, m]))
      this._ignoreChanges = true
      try {
        for (const [sheetId, cellIndex] of Object.entries(this._cellIndexBySheet || {})) {
          const meta = metaById.get(sheetId)
          if (!meta || meta.kind !== 'detail') continue
          const sh = wb.getSheetBySheetId?.(sheetId)
          if (!sh?.getRange) continue
          for (const [key, hit] of cellIndex.entries()) {
            const styleId = hit?.numStyleId
            if (!styleId || !hit?.formulaText) continue
            const [r, c] = key.split(',').map(Number)
            try {
              const range = sh.getRange(r, c)
              const cd = range.getCellData?.() || {}
              if (!cd.f && !hit.formulaText) continue
              const f = cd.f || hit.formulaText
              range.setValue?.({ f, s: styleId, v: cd.v, t: cd.t })
            } catch {
              /* skip */
            }
          }
        }
      } finally {
        this._ignoreChanges = false
      }
    },
    restoreScrollAnchor() {
      if (!this._scrollAnchor || !this._univerAPI || !ScrollCommand?.id) return
      const anchor = this._scrollAnchor
      const wb = this._univerAPI.getActiveWorkbook?.()
      const unitId = wb?.getId?.()
      const sh = wb?.getActiveSheet?.()
      const sheetId = sh?.getSheetId?.()
      try {
        this._univerAPI.executeCommand(ScrollCommand.id, {
          unitId,
          sheetId,
          sheetViewStartRow: anchor.sheetViewStartRow,
          sheetViewStartColumn: anchor.sheetViewStartColumn,
          offsetX: anchor.offsetX,
          offsetY: anchor.offsetY,
          duration: 0
        })
      } catch {
        /* */
      }
      for (const snap of this._domScrollSnap || []) {
        if (!snap?.el) continue
        if (snap.el.scrollLeft !== snap.left) snap.el.scrollLeft = snap.left
        if (snap.el.scrollTop !== snap.top) snap.el.scrollTop = snap.top
      }
    },
    bindScrollPin() {
      const host = this.$refs.host
      if (!host || this._scrollPinBound) return
      this._scrollPinBound = true
      this._onScrollPin = () => {
        if (!this.isEditStabilizeActive() || !this._scrollAnchor) return
        this.restoreScrollAnchor()
      }
      host.addEventListener('scroll', this._onScrollPin, true)
    },
    unbindScrollPin() {
      const host = this.$refs.host
      if (host && this._onScrollPin) {
        host.removeEventListener('scroll', this._onScrollPin, true)
      }
      this._scrollPinBound = false
      this._onScrollPin = null
    },
    activeSheetMeta() {
      const sid = this.activeSheetId()
      return (this._sheetMeta || []).find((m) => m.id === sid) || null
    },
    shouldBlockDetailNumfmtCommand(id) {
      if (!id) return false
      const low = id.toLowerCase()
      if (!low.includes('numfmt') && !low.includes('num-fmt') && !low.includes('number-format')) return false
      return this.activeSheetMeta()?.kind === 'detail'
    },
    shouldFreezeViewportCommand(id) {
      if (!id) return false
      this.initScrollCmdIds()
      if (this._scrollCmdIds.has(id)) return true
      if (id.includes('cell-edit') || id.includes('set-range-values') || id.includes('set-cell-edit')) return false
      if (id.includes('scroll') || id.includes('viewport')) return true
      if (id.includes('activate-worksheet') || id.includes('set-worksheet-activate')) return true
      return false
    },
    captureEditSession(event) {
      const id = String(event?.id || '')
      const opens = id.includes('cell-edit') || id.includes('set-cell-edit-visible')
        || id.includes('activate-cell-edit') || id.includes('start-editing')
      if (!opens) return
      if (id.includes('set-cell-edit-visible') && event?.params?.visible === false) return
      const rc = this.getSelectionRc()
      if (rc) this._editingCell = { ...rc }
      this._ignoreChanges = true
      this.lockFormulaBarForCellEdit(true)
      this.captureScrollAnchor()
      this.captureDomScrollSnap()
    },
    lockFormulaBarForCellEdit(lock) {
      if (lock === this._formulaBarEditLock) return
      this._formulaBarEditLock = !!lock
      const root = this.$refs.host
      if (!root) return
      const nodes = root.querySelectorAll('[contenteditable], input, textarea')
      nodes.forEach((el) => {
        const inBar = el.closest('[class*="formula"]') || el.closest('[data-u-comp*="formula"]')
        if (!inBar) return
        if (lock) {
          el.setAttribute('contenteditable', 'false')
          el.setAttribute('readonly', 'readonly')
        } else if (!this.selectionIsLocked()) {
          el.removeAttribute('readonly')
          el.setAttribute('contenteditable', 'true')
        }
      })
    },
    flushEditCellToParent(rc) {
      if (!rc || !Number.isFinite(rc.r) || !Number.isFinite(rc.c)) return
      const sheetId = this.sheetIndexForActive()
      const hit = this._cellIndexBySheet[sheetId]?.get(`${rc.r},${rc.c}`)
      if (!hit?.row || !hit?.col) return
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      if (!sh?.getRange) return
      let text = ''
      try {
        const cell = sh.getRange(rc.r, rc.c).getCellData?.()
          || sh.getRange(rc.r, rc.c).getValue?.()
        text = this.normalizeCellV(cell, hit)
      } catch {
        return
      }
      this._ignoreChanges = true
      try {
        if (hit.formulaText && !hit.manualOverride) {
          if (this.isFormulaCellUserEdit(hit, text, null)) {
            this.commitFormulaCellEdit(rc.r, rc.c, hit, text)
          }
        } else if (hit.sheetKind === 'yield') {
          this.commitYieldCellEdit(rc.r, rc.c, hit, text)
        } else if (hit.bizFormula && this.api.onUniverFormulaCellEdit) {
          this.api.onUniverFormulaCellEdit(hit.row, hit.col, text, hit.sheetKind, { userEdit: true })
        } else {
          this.api.onPeriodCellCommit?.(hit.row, hit.col, text, hit.sheetKind, { userEdit: true })
        }
      } finally {
        this._ignoreChanges = false
      }
      this._flushSuppressUntil = { r: rc.r, c: rc.c, until: Date.now() + 600 }
      this.markUserWrite({ id: 'sheet.command.set-range-values', params: { range: { startRow: rc.r, startColumn: rc.c } } })
    },
    shouldSkipFlushedCell(r, c) {
      const s = this._flushSuppressUntil
      if (!s) return false
      if (Date.now() > s.until) {
        this._flushSuppressUntil = null
        return false
      }
      return s.r === r && s.c === c
    },
    scheduleSelectionNoteRefresh() {
      if (this.isEditingCell()) return
      if (this._noteRefreshTimer) clearTimeout(this._noteRefreshTimer)
      this._noteRefreshTimer = setTimeout(() => {
        this._noteRefreshTimer = null
        if (this.isEditingCell()) return
        this.refreshSelectionNote()
      }, 80)
    },
    markUserWrite(event) {
      const id = String(event?.id || '')
      if (id !== 'sheet.command.set-range-values' && !id.includes('paste') && !id.includes('set-cell-edit')) return
      const range = event?.params?.range
      const rc = (range && range.startRow != null)
        ? { r: range.startRow, c: range.startColumn }
        : this.getSelectionRc()
      if (!rc || this.isPeriodCellLocked(rc.r, rc.c)) return
      this._userWrite = { r: rc.r, c: rc.c, at: Date.now() }
    },
    isRecentUserWrite(r, c) {
      const w = this._userWrite
      return !!(w && w.r === r && w.c === c && Date.now() - w.at < 2000)
    },
    selectionIsLocked() {
      const rc = this.getSelectionRc()
      if (!rc) return false
      return this.isPeriodCellLocked(rc.r, rc.c)
    },
    shouldBlockEditCommand(event) {
      const id = String(event?.id || '')
      if (!id) return false
      const opensEditor = id.includes('cell-edit') || id.includes('start-editing') || id.includes('toggle-editing')
      const writes = id === 'sheet.command.set-range-values' || id.includes('paste')
      if (!opensEditor && !writes) return false
      if (opensEditor) return this.selectionIsLocked()
      const range = event?.params?.range
      if (range && range.startRow != null && range.startColumn != null) {
        const r2 = range.endRow ?? range.startRow
        const c2 = range.endColumn ?? range.startColumn
        for (let r = range.startRow; r <= r2; r++) {
          for (let c = range.startColumn; c <= c2; c++) {
            if (this.isPeriodCellLocked(r, c)) return true
          }
        }
        return false
      }
      return this.selectionIsLocked()
    },
    syncFormulaBarLock() {
      if (this.isEditingCell() || this._formulaBarEditLock) return
      const locked = this.selectionIsLocked()
      // 状态没变就不碰 DOM，避免编辑时重排/抢焦点
      if (locked === this._formulaBarLocked) return
      this._formulaBarLocked = locked
      const root = this.$refs.host
      if (!root) return
      const nodes = root.querySelectorAll('[contenteditable], input, textarea')
      nodes.forEach((el) => {
        const inBar = el.closest('[class*="formula"]') || el.closest('[data-u-comp*="formula"]')
        if (!inBar) return
        if (locked) {
          el.setAttribute('contenteditable', 'false')
          el.setAttribute('readonly', 'readonly')
        } else {
          el.setAttribute('contenteditable', 'true')
          el.removeAttribute('readonly')
        }
      })
    },
    restoreLockedCell(r, c) {
      const sheetId = this.sheetIndexForActive()
      const hit = this._cellIndexBySheet[sheetId]?.get(`${r},${c}`)
      if (!hit) return
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      if (!sh?.getRange) return
      this._ignoreChanges = true
      try {
        const range = sh.getRange(r, c)
        range.setValue?.(hit.lockText ?? '')
      } catch {
        /* */
      } finally {
        this._ignoreChanges = false
      }
    },
    getSelectionHit() {
      const sheetId = this.sheetIndexForActive()
      const cellIndex = this._cellIndexBySheet[sheetId]
      if (!cellIndex) return null
      const rc = this.getSelectionRc()
      if (!rc) return null
      return cellIndex.get(`${rc.r},${rc.c}`) || null
    },
    refreshSelectionNote() {
      if (this.isEditingCell()) return
      this.syncFormulaBarLock()
      const hit = this.getSelectionHit()
      if (!hit) {
        this.noteHint = ''
        this.noteSelectionLabel = ''
        return
      }
      const row = hit.row
      const col = hit.col
      if (row && col && this.api?.periodHeaderTitle) {
        const item = row.Item != null ? String(row.Item) : ''
        const week = this.api.periodHeaderTitle(col)
        this.noteSelectionLabel = [item, week].filter(Boolean).join(' · ')
      } else {
        this.noteSelectionLabel = ''
      }
      let text = hit.note ? String(hit.note) : ''
      if (!text) {
        try {
          const wb = this._univerAPI?.getActiveWorkbook?.()
          const sh = wb?.getActiveSheet?.()
          const rc = this.getSelectionRc()
          if (sh && rc) {
            const range = sh.getRange?.(rc.r, rc.c) || sh.getRange?.(rc.r + 1, rc.c + 1)
            const noteObj = range?.getNote?.()
            text = noteObj?.note ? String(noteObj.note) : ''
          }
        } catch {
          /* facade optional */
        }
      }
      this.noteHint = text
    },
    contiguousCol0Groups(sorted) {
      if (!sorted?.length) return []
      const out = []
      let start = sorted[0]
      let end = sorted[0]
      for (let i = 1; i < sorted.length; i++) {
        if (sorted[i] === end + 1) {
          end = sorted[i]
        } else {
          out.push([start, end])
          start = sorted[i]
          end = sorted[i]
        }
      }
      out.push([start, end])
      return out
    },
    applyPastWeekColumnFold(opts = {}) {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      if (!wb || this._booting) return
      const onlyActive = opts.onlyActive !== false
      const activeId = this.activeSheetId()
      for (const meta of this._sheetMeta || []) {
        if (onlyActive && meta.id !== activeId) continue
        if (!meta.pastFoldWeekCol0s?.length) continue
        const expand = this.api?.expandPastForKind?.(meta.kind) ?? !!this.expandPastPeriods
        let sh = null
        try {
          sh = wb.getSheetBySheetId?.(meta.id)
        } catch {
          sh = null
        }
        if (!sh) continue
        const groups = this.contiguousCol0Groups(meta.pastFoldWeekCol0s)
        for (const [from, to] of groups) {
          const n = to - from + 1
          try {
            if (expand) sh.showColumns?.(from, n)
            else sh.hideColumns?.(from, n)
          } catch {
            /* optional */
          }
        }
      }
    },
    installDetailAutoFilter(sh, meta) {
      if (!sh || !meta) return false
      // 不要在这里 activate()：切换活动表会重置滚动位置，导致编辑框跳走
      try {
        const old = sh.getFilter?.()
        if (old) old.remove?.()
      } catch {
        /* */
      }
      const r0 = meta.filterHeaderRow0 ?? 0
      const nRows = meta.filterNumRows || 0
      const nCols = meta.filterNumCols || 0
      if (nRows > 0 && nCols > 0) {
        try {
          const range = sh.getRange(r0, 0, nRows, nCols)
          const f = range?.createFilter?.()
          if (f) return true
        } catch {
          /* */
        }
      }
      if (meta.filterRef) {
        try {
          const range = sh.getRange(meta.filterRef)
          return !!range?.createFilter?.()
        } catch {
          /* */
        }
      }
      return false
    },
    applyWorkbookFilters(sheetMeta) {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      if (!wb || !sheetMeta?.length) return
      for (const meta of sheetMeta) {
        if (meta.kind !== 'detail' && meta.kind !== 'yield') continue
        try {
          const sh = wb.getSheetBySheetId?.(meta.id) || wb.getSheetByName?.(meta.name)
          if (!sh) continue
          this.installDetailAutoFilter(sh, meta)
        } catch {
          /* filter plugin optional */
        }
      }
    },
    /**
     * 批注只走业务行 notes + 我们的弹窗（可编辑）。
     * 不写 Univer 批注模型：否则会出现两套批注（悬停一套 + 弹窗一套）、上下两个三角，
     * 且 Univer 自带编辑器保存的修改不落库。
     */
    applyWorkbookNotes() {
      /* 不写 Univer note 模型 */
    },
    /** 提交后把批注写进 Univer，悬停/点选可见。 */
    upsertVisibleNote(row, col, text) {
      try {
        const sheetId = this.sheetIndexForActive()
        const sh = this._univerAPI?.getActiveWorkbook?.()?.getActiveSheet?.()
        if (!sh || !row || !col) return false
        const hit = this.findCellHit(row, col)
        if (!hit) return false
        sh.getRange(hit.r, hit.c)?.createOrUpdateNote?.({
          id: `ppn-${sheetId}-${hit.r}-${hit.c}`,
          note: String(text || '').trim(),
          width: 260,
          height: 96,
          show: false
        })
        return true
      } catch {
        return false
      }
    },
    /** 按业务行/列找回 Univer 行列号。 */
    findCellHit(row, col) {
      const cellIndex = this._cellIndexBySheet[this.sheetIndexForActive()]
      if (!cellIndex || !row || !col) return null
      for (const [key, hit] of cellIndex) {
        if (hit?.row === row && hit?.col === col) {
          const parts = key.split(',')
          return { r: Number(parts[0]), c: Number(parts[1]) }
        }
      }
      return null
    },
    /** 联动后只回写发生变化的数据格，不重建工作簿（保持编辑器/选区位置）。 */
    /** 是否正在编辑某格（有可见编辑器）。 */
    isEditingCell() {
      if (this._editingCell) return true
      try {
        const bridge = this._univerAPI?.getInjector?.()?.get?.('IEditorBridgeService')
        if (bridge?.isVisible?.()?.visible) return true
        const st = bridge?.currentEditCellState
        if (st) return true
      } catch {
        /* optional */
      }
      const root = this.$refs.host
      if (root) {
        const ed = root.querySelector(
          '.univer-cell-editor [contenteditable="true"], [class*="cell-editor"] [contenteditable="true"]'
        )
        if (ed) {
          const inBar = ed.closest('[class*="formula"]') || ed.closest('[data-u-comp*="formula"]')
          if (!inBar) return true
        }
      }
      return false
    },
    /** 把单元格恢复成我们按业务逻辑算好的值（公式格只保留公式文本，值以计算为准）。 */
    restoreFormulaCache(r, c) {
      const sheetId = this.sheetIndexForActive()
      const hit = this._cellIndexBySheet[sheetId]?.get(`${r},${c}`)
      if (!hit || !hit.formulaText) return false
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      if (!sh?.getRange) return false
      const want = hit.lockText == null ? '' : String(hit.lockText)
      this._ignoreChanges = true
      try {
        sh.getRange(r, c).setValue?.(want === '-' ? '' : want)
      } catch {
        /* */
      } finally {
        this._ignoreChanges = false
      }
      return true
    },
    /** 把所有公式格的显示值校正为业务计算结果（消除公式引擎算出的 0）。 */
    restoreAllFormulaValues() {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      if (!wb || this._booting) return
      const metaById = new Map((this._sheetMeta || []).map((m) => [m.id, m]))
      this._ignoreChanges = true
      try {
        for (const [sheetId, cellIndex] of Object.entries(this._cellIndexBySheet || {})) {
          const meta = metaById.get(sheetId)
          if (!meta || meta.kind !== 'detail') continue
          const sh = wb.getSheetBySheetId?.(sheetId)
          if (!sh?.getRange) continue
          for (const [key, hit] of cellIndex.entries()) {
            if (!hit?.formulaText) continue
            const [r, c] = key.split(',').map(Number)
            const want = hit.lockText == null ? '' : String(hit.lockText)
            try {
              sh.getRange(r, c).setValue?.(want === '-' ? '' : want)
            } catch {
              /* skip */
            }
          }
        }
      } finally {
        this._ignoreChanges = false
      }
    },
    /** 按需触发公式计算（打开时不整表算，改数后才算），并把结果刷新到显示。 */
    recalcFormulas() {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      try {
        univerAPI.getFormula?.()?.executeCalculation?.()
      } catch {
        /* optional */
      }
    },
    scheduleNegativeScan() {
      if (this.isEditingCell()) return
      if (this._negScanTimer) clearTimeout(this._negScanTimer)
      this._negScanTimer = setTimeout(() => {
        this._negScanTimer = null
        this.publishNegatives()
      }, 500)
    },
    cellRawNumber(range) {
      let raw
      try {
        raw = range?.getValue?.()
      } catch {
        return null
      }
      if (raw != null && typeof raw === 'object') raw = raw.v != null ? raw.v : raw
      if (raw == null || raw === '' || raw === '-') return null
      const n = typeof raw === 'number' ? raw : Number(String(raw).replace(/,/g, ''))
      return Number.isFinite(n) ? n : null
    },
    isDetailQtyHit(hit) {
      if (!hit || hit.sheetKind !== 'detail' || !hit.col) return false
      const kind = String(hit.col.kind || '').toUpperCase()
      if (kind === 'WEEK' || kind === 'MONTH' || kind === 'YEAR' || kind === 'YEAR_TOTAL') return true
      const label = String(hit.col.label || '')
      if (/^\d{4}\/\d{1,2}\/\d{1,2}/.test(label)) return true
      if (/total/i.test(label) || /\d+\s*月/.test(label)) return true
      return false
    },
    /** 手填和公式算出来的负数都算。返回给提交拦截和页面提醒。 */
    negativeBlockMessage() {
      const hits = []
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      if (!wb) return ''
      const metaById = new Map((this._sheetMeta || []).map((m) => [m.id, m]))
      for (const [sheetId, cellIndex] of Object.entries(this._cellIndexBySheet || {})) {
        const meta = metaById.get(sheetId)
        if (!meta || meta.kind !== 'detail') continue
        const sh = wb.getSheetBySheetId?.(sheetId)
        if (!sh?.getRange) continue
        for (const [key, hit] of cellIndex.entries()) {
          if (!this.isDetailQtyHit(hit)) continue
          const [r, c] = key.split(',').map(Number)
          let n = null
          try {
            n = this.cellRawNumber(sh.getRange(r, c))
          } catch {
            n = null
          }
          if (n == null || n >= 0) continue
          const rowNo = (hit.rowIndex ?? 0) + (meta?.dataFirstRow0 ?? 3) + 1
          const proj = [hit.row?.ProjectName, hit.row?.Item].filter(Boolean).join(' / ')
          const week = this.api?.periodHeaderTitle?.(hit.col) || hit.col?.label || ''
          hits.push([`第${rowNo}行`, proj, week].filter(Boolean).join(' · '))
          if (hits.length >= 4) break
        }
        if (hits.length >= 4) break
      }
      if (!hits.length) return ''
      const more = hits.length >= 4 ? ' 等' : ''
      return `有负数，不能提交：${hits.slice(0, 3).join('、')}${more}`
    },
    publishNegatives() {
      const text = this.negativeBlockMessage()
      if (text === this._negHint) return
      this._negHint = text
      this.$emit('negatives', text)
    },
    patchLiveSheetValues(opts) {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      if (!wb || this._booting) return
      // 正在编辑时不回写，避免把输入框挤走；记下来等编辑结束再应用
      if (!opts?.force && this.isEditingCell()) {
        this._pendingPatch = true
        return
      }
      const metaById = new Map((this._sheetMeta || []).map((m) => [m.id, m]))
      const skipKind = opts?.skipSheetKind || ''
      this._ignoreChanges = true
      try {
        for (const [sheetId, cellIndex] of Object.entries(this._cellIndexBySheet || {})) {
          const meta = metaById.get(sheetId)
          if (!meta || (skipKind && meta.kind === skipKind)) continue
          // 只回写明细表联动结果；良率是手填值，任何自动逻辑都不得改写
          if (meta.kind !== 'detail') continue
          const sh = wb.getSheetBySheetId?.(sheetId)
          if (!sh?.getRange) continue
          for (const [key, hit] of cellIndex.entries()) {
            if (!hit) continue
            // 公式格的显示就是公式算出来的值。回写 setValue 会把公式清掉，刷新后整表变成 "-"
            if (hit.formulaText && !hit.manualOverride) continue
            const [r, c] = key.split(',').map(Number)
            const row = hit.row
            const col = hit.col
            if (!row || !col) continue
            const next = this.api?.formatPeriodCell?.(row, col, hit.sheetKind) ?? ''
            const text = next == null ? '' : String(next)
            if (text === String(hit.lockText ?? '')) continue
            hit.lockText = text
            try {
              const range = sh.getRange(r, c)
              // 联动结果写入缓存值；公式格保留公式，改数后由 recalcFormulas 统一重算
              range.setValue?.(text === '-' ? '' : text)
            } catch {
              /* skip bad cell */
            }
          }
        }
      } finally {
        this._ignoreChanges = false
      }
    },
    /** 手改公式格后重建，让格子只显示数值、公式栏不再是公式 */
    forceWorkbookRefresh() {
      this._builtSig = ''
      this.scheduleReload()
    },
    scheduleReload() {
      if (this._reloadTimer) clearTimeout(this._reloadTimer)
      this._reloadTimer = setTimeout(() => {
        this._reloadTimer = null
        this.reloadWorkbook()
      }, 60)
    },
    reloadWorkbook() {
      const univerAPI = this._univerAPI
      const el = this.$refs.host
      const defs = (this.workbookSheetDefs || []).filter((d) => d && (d.sheetRows || []).length)
      if (!univerAPI || !el || this.sheetLoading || !defs.length) return
      // 只在数据真正变化时重建，切换 sheet 不触发
      const sig = defs.map((d) => `${d.id}:${d.activeSheetKind}:${(d.sheetRows || []).length}:${d.sheetName}`).join('|')
      const styleSig = 'excel-slim-rows-freeze-v1'
      if (`${sig}|${styleSig}` === this._builtSig && univerAPI.getActiveWorkbook?.()) {
        return
      }
      this._builtSig = `${sig}|${styleSig}`
      this._booting = true
      this._ignoreChanges = true
      this.noteHint = ''
      try {
        const wb = univerAPI.getActiveWorkbook?.()
        if (wb) {
          const id = wb.getId?.()
          if (id) univerAPI.disposeUnit(id)
        }
      } catch {
        /* first load */
      }
      const built = buildPpUniverWorkbookMulti({
        workbookId: 'pp-wb-personal',
        planBaseYear: this.planBaseYear || new Date().getFullYear(),
        api: this.api,
        sheetDefs: defs.map((d) => ({
          id: d.id || `pp-${d.activeSheetKind || 'sheet'}`,
          sheetKey: d.sheetKey,
          sheetName: d.sheetName,
          activeSheetKind: d.activeSheetKind,
          sheetRows: d.sheetRows,
          fixedColumns: d.fixedColumns,
          periodPrefixColumns: d.periodPrefixColumns,
          displayPeriodDataColumns: d.displayPeriodDataColumns,
          periodColumns: d.periodColumns,
          pastFoldWeekKeys: d.pastFoldWeekKeys,
          foldPastWeeks: d.foldPastWeeks,
          mergeGrid: d.mergeGrid,
          mergeSpans: d.mergeSpans
        }))
      })
      this._cellIndexBySheet = built.cellIndexBySheet
      this._editableBySheet = built.editableBySheet
      this._sheetMeta = built.sheetMeta
      this._noteAtBySheet = built.noteAtBySheet || {}
      this.noteTotal = 0
      for (const list of Object.values(built.noteAtBySheet || {})) {
        this.noteTotal += (list || []).length
      }
      univerAPI.createWorkbook(built.workbook)
      this.$nextTick(() => {
        this._booting = false
        this._ignoreChanges = false
        this._ignoreChangesUntil = Date.now() + 800
        this._userWrite = null
        // 库里的批注写进 Univer（悬停可见），再把右键入口接上。
        this.applyWorkbookNotes(this._noteAtBySheet)
        this.emitActiveSheet()
        this.scheduleSelectionNoteRefresh()
        requestAnimationFrame(() => {
          this.applyWorkbookFilters(built.sheetMeta)
          this.applyPastWeekColumnFold({ onlyActive: false })
        })
        this.scheduleNegativeScan()
      })
    },
    activeSheetId() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      return sh?.getSheetId?.() || this._sheetMeta[0]?.id || ''
    },
    normalizeCellV(cell, hit) {
      if (!cell) return ''
      const m = cell.m != null ? String(cell.m).trim() : ''
      if (m && (hit?.sheetKind === 'yield' ? m.includes('%') : false)) {
        return m.replace(/\s*注\s*$/u, '').replace(/\s*※\s*$/u, '').trim()
      }
      let raw = cell.v
      if (raw != null && typeof raw === 'object') {
        raw = raw.v != null ? raw.v : (raw.m != null ? raw.m : '')
      }
      let text = String(raw == null ? '' : raw)
        .replace(/\s*注\s*$/u, '')
        .replace(/\s*※\s*$/u, '')
        .trim()
      if (hit?.sheetKind === 'yield' && text !== '' && text !== '-') {
        const n = parseYieldNumber(text)
        if (n != null) text = formatYieldDisplay(n)
      }
      return text
    },
    displayedValueForHit(hit) {
      const row = hit?.row
      const col = hit?.col
      if (!row || !col) return ''
      const input = this.api.periodCellInputValue?.(row, col)
      if (input != null && String(input).trim() !== '') {
        return String(input).trim()
      }
      const shown = this.api.formatPeriodCell?.(row, col, hit.sheetKind)
      return String(shown == null ? '' : shown).trim()
    },
    isFormulaCellUserEdit(hit, text, cell) {
      if (!hit?.formulaText || hit.manualOverride) return false
      if (text === '' || text === '-') return true
      if (cell && !cell.f) return true
      const shown = this.displayedValueForHit(hit)
      if (text === shown) return false
      const nt = parseQtyNumber(text)
      const ns = parseQtyNumber(shown)
      if (nt != null && ns != null && nt === ns) return false
      return true
    },
    isUserCellEdit(hit, text, cell) {
      if (cell?.f) return false
      const shown = this.displayedValueForHit(hit)
      if (text === shown) return false
      if (text === '' && (shown === '' || shown === '-')) return false
      if (hit.sheetKind === 'yield') {
        const nt = parseYieldNumber(text)
        const ns = parseYieldNumber(shown)
        if (nt != null && ns != null && Math.abs(nt - ns) < 1e-9) return false
        return true
      }
      const nt = parseQtyNumber(text)
      const ns = parseQtyNumber(shown)
      if (nt != null && ns != null && Math.abs(nt - ns) < 1e-9) return false
      return true
    },
    commitYieldCellEdit(r, c, hit, text) {
      const parsed = parseYieldForStore(text)
      const clearing = text === '' || text === '-' || parsed.clearing
      const commitRaw = clearing ? '' : (parsed.value != null ? formatYieldDisplay(parsed.value) : text)
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      this._ignoreChanges = true
      try {
        if (clearing) {
          hit.lockText = ''
          if (sh?.getRange) sh.getRange(r, c).setValue({ v: '', s: 'pp-yield-pct', f: null, p: null })
        } else if (parsed.value != null) {
          const v = Number(parsed.value)
          if (Number.isFinite(v) && sh?.getRange) {
            hit.lockText = formatYieldDisplay(parsed.value)
            sh.getRange(r, c).setValue({ v, t: 2, s: 'pp-yield-pct', f: null, p: null })
          }
        }
      } catch {
        /* 编辑器已写入时保持显示 */
      } finally {
        this._ignoreChanges = false
      }
      this.api.onPeriodCellCommit?.(hit.row, hit.col, commitRaw, hit.sheetKind, { userEdit: true })
    },
    commitFormulaCellEdit(r, c, hit, text) {
      const clearing = text === '' || text === '-'
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sh = wb?.getActiveSheet?.()
      this._ignoreChanges = true
      try {
        if (clearing) {
          const restoreF = String(hit._formulaRestore || hit.formulaText || '').trim()
          hit.manualOverride = false
          hit.bizFormula = !!restoreF
          hit.formulaText = restoreF
          if (sh?.getRange && restoreF) {
            sh.getRange(r, c).setValue({ v: null, f: restoreF, p: null })
          }
        } else {
          hit.manualOverride = true
          hit.bizFormula = false
          hit.formulaText = ''
          hit.lockText = text
          const n = Number(String(text).replace(/,/g, ''))
          const v = Number.isFinite(n) ? n : text
          if (sh?.getRange) {
            sh.getRange(r, c).setValue({
              v,
              f: null,
              p: null,
              ...(Number.isFinite(n) ? { t: 2 } : {})
            })
          }
        }
      } catch {
        /* 编辑器已经写入时，清公式失败也不要把手填值冲掉 */
      } finally {
        this._ignoreChanges = false
      }
      if (clearing) {
        this.api.onPeriodCellCommit?.(hit.row, hit.col, '', hit.sheetKind, { userEdit: true })
      } else if (this.api.onUniverFormulaCellEdit) {
        this.api.onUniverFormulaCellEdit(hit.row, hit.col, text, hit.sheetKind, { userEdit: true })
      } else {
        this.api.onPeriodCellCommit?.(hit.row, hit.col, text, hit.sheetKind, { userEdit: true })
      }
      const vm = this
      vm.$nextTick(() => vm.api?.onUniverManualCell?.(hit.row, hit.col, hit.sheetKind))
    },
    isSpareAppendRow(sheetId, r) {
      const meta = (this._sheetMeta || []).find((m) => m.id === sheetId)
      if (!meta || (meta.kind !== 'detail' && meta.kind !== 'yield')) return false
      const start = (meta.dataFirstRow0 || 1) + (meta.dataRowCount || 0)
      return r >= start && r < start + 40
    },
    spareCellHasText(cell) {
      const text = this.normalizeCellV(cell, null)
      return text != null && String(text).trim() !== ''
    },
    /** 数据区下方粘贴的新行：有项目名称/代码和 Item 才算新增，空行忽略。 */
    collectAppendedRows() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      if (!wb) return []
      const out = []
      for (const meta of this._sheetMeta || []) {
        if (meta.kind !== 'detail' && meta.kind !== 'yield') continue
        const sh = wb.getSheetBySheetId?.(meta.id) || wb.getSheetByName?.(meta.name)
        if (!sh?.getRange) continue
        const cols = meta.columns || []
        const start = (meta.dataFirstRow0 || 1) + (meta.dataRowCount || 0)
        for (let r = start; r < start + 40; r++) {
          const rowKey = {}
          const cells = []
          let any = false
          for (let c = 0; c < cols.length; c++) {
            const col = cols[c]
            if (!col?.key) continue
            let text = ''
            try {
              const cell = sh.getRange(r, c).getCellData?.()
              text = this.normalizeCellV(cell, { sheetKind: meta.kind })
            } catch {
              continue
            }
            const v = String(text ?? '').trim()
            if (!v || v === '-') continue
            any = true
            if (col.fixed) rowKey[col.key] = v
            else if (col.week) cells.push({ periodKey: col.key, value: v })
          }
          if (!any) continue
          const name = String(rowKey.ProjectName || '').trim()
          const code = String(rowKey.ProjectCode || '').trim()
          const item = String(rowKey.Item || '').trim()
          if ((!name && !code) || !item) continue
          out.push({ sheetKind: meta.kind, rowKey, cells })
        }
      }
      return out
    },
    onSheetValueChanged(params) {
      const payload = params?.payload
      if (!payload || payload.id !== 'sheet.mutation.set-range-values') return
      if (this._booting || this._ignoreChanges || this._formulaRecalc
        || Date.now() < this._ignoreChangesUntil) return
      const cellValue = payload.params?.cellValue
      if (!cellValue) return
      const sheetId = this.sheetIndexForActive()
      const cellIndex = this._cellIndexBySheet[sheetId]
      const editable = this._editableBySheet[sheetId]
      if (!cellIndex) return
      for (const rKey of Object.keys(cellValue)) {
        const r = Number(rKey)
        const rowObj = cellValue[rKey]
        if (!rowObj || !Number.isFinite(r)) continue
        for (const cKey of Object.keys(rowObj)) {
          const c = Number(cKey)
          if (!Number.isFinite(c)) continue
          const key = `${r},${c}`
          const hit = cellIndex.get(key)
          if (!hit) {
            if (this.isSpareAppendRow(sheetId, r) && this.spareCellHasText(cell)) {
              this.api.onAppendedDraft?.()
            }
            continue
          }
          if (this.shouldSkipFlushedCell(r, c)) continue
          if (!editable || !editable.has(key)) {
            if (this.isRecentUserWrite(r, c)) this.restoreLockedCell(r, c)
            continue
          }
          const cell = rowObj[cKey]
          const text = this.normalizeCellV(cell, hit)
          // 手改公式格：去掉 f，落库手填值（formula:false）。公式引擎重算不带 isRecentUserWrite，跳过。
          if (hit.formulaText && !hit.manualOverride) {
            const formulaGone = cell && !cell.f
            const userEdit = this.isRecentUserWrite(r, c) || formulaGone
            if (userEdit && this.isFormulaCellUserEdit(hit, text, cell)) {
              this.commitFormulaCellEdit(r, c, hit, text)
            }
            continue
          }
          if (hit.manualOverride && hit.formulaText) {
            hit.formulaText = ''
          }
          if (!this.isRecentUserWrite(r, c)) continue
          if (cell?.f) continue
          const userEdit = this.isUserCellEdit(hit, text, cell)
          if (!userEdit) continue
          if (hit.sheetKind === 'yield') {
            this.commitYieldCellEdit(r, c, hit, text)
          } else if (hit.bizFormula && this.api.onUniverFormulaCellEdit) {
            this.api.onUniverFormulaCellEdit(hit.row, hit.col, text, hit.sheetKind, { userEdit: true })
          } else {
            this.api.onPeriodCellCommit?.(hit.row, hit.col, text, hit.sheetKind, { userEdit: true })
          }
        }
      }
      this.scheduleNegativeScan()
    }
  }
}
</script>

<style scoped>
.pp-univer-shell {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.pp-univer-note-bar {
  flex-shrink: 0;
  display: flex;
  align-items: flex-start;
  gap: 8px;
  margin: 0;
  padding: 6px 10px;
  min-height: 32px;
  max-height: 74px;
  overflow: auto;
  border-top: 1px solid #f0d4b0;
  background: #fff8ef;
  font-size: 12px;
  line-height: 1.4;
  color: #5c4a36;
}
.pp-univer-note-bar--dim {
  background: #f8fafc;
  border-color: #e2e8f0;
  color: #64748b;
}
.pp-univer-note-tag {
  flex: none;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 20px;
  height: 20px;
  border-radius: 4px;
  background: #c47b2b;
  color: #fff;
  font-size: 11px;
  font-weight: 700;
}
.pp-univer-note-body {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-width: 0;
}
.pp-univer-note-where {
  font-size: 12px;
  color: #8b6914;
  font-weight: 600;
}
.pp-univer-note-text {
  white-space: pre-wrap;
  word-break: break-word;
}
.pp-univer-note-tri {
  display: inline-block;
  width: 0;
  height: 0;
  margin-top: 2px;
  border-style: solid;
  border-width: 0 0 9px 9px;
  border-color: transparent transparent #c47b2b transparent;
  flex: none;
}
.pp-univer-host {
  flex: 1;
  min-height: 420px;
  width: 100%;
  overflow: hidden;
  border-radius: 0 0 8px 8px;
}
</style>