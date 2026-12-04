<template>
  <div class="mp-univer-shell">
    <div class="mp-tip" v-if="readonly">
      只读：当前视图不能编辑或提交。
    </div>
    <div ref="host" class="mp-univer-host" />
  </div>
</template>

<script>
import { buildSingleSheetWorkbook } from './mpBuildWorkbook'
import { createUniver, LocaleType, mergeLocales } from '@univerjs/presets'
import { UniverSheetsCorePreset } from '@univerjs/preset-sheets-core'
import UniverPresetSheetsCoreZhCN from '@univerjs/preset-sheets-core/locales/zh-CN'
import { UniverSheetsFilterPreset } from '@univerjs/preset-sheets-filter'
import UniverPresetSheetsFilterZhCN from '@univerjs/preset-sheets-filter/locales/zh-CN'
import '@univerjs/preset-sheets-core/lib/index.css'
import '@univerjs/preset-sheets-filter/lib/index.css'
import '@univerjs/sheets-filter/facade'
import '@univerjs/sheets/facade'
import '@univerjs/sheets-ui/facade'
import '@univerjs/ui/facade'

export default {
  name: 'MpUniverSheet',
  props: {
    /** {sheetId, sheetName, workbookId, workbookName, columns, rows, periods, groupBy} */
    model: { type: Object, required: true },
    dataEpoch: { type: Number, default: 0 },
    readonly: { type: Boolean, default: false }
  },
  emits: ['change', 'error'],
  data() {
    return {
      _univer: null,
      _univerAPI: null,
      _disposables: [],
      _ignore: false,
      _builtEpoch: -1,
      _domHandlers: null
    }
  },
  watch: {
    dataEpoch() {
      this.rebuild()
    },
    readonly(v) {
      this.applyReadonly(v)
    }
  },
  mounted() {
    this.initUniver()
  },
  beforeUnmount() {
    this.destroyUniver()
  },
  methods: {
    initUniver() {
      const el = this.$refs.host
      if (!el) {
        console.error('[MpUniverSheet] host 元素不存在，无法初始化')
        return
      }
      const rect = el.getBoundingClientRect()
      console.warn('[MpUniverSheet] initUniver host 尺寸', {
        w: rect.width, h: rect.height,
        offsetW: el.offsetWidth, offsetH: el.offsetHeight,
        readonly: this.readonly
      })
      try {
        const { univer, univerAPI } = createUniver({
          locale: LocaleType.ZH_CN,
          locales: {
            [LocaleType.ZH_CN]: mergeLocales(
              UniverPresetSheetsCoreZhCN,
              UniverPresetSheetsFilterZhCN
            )
          },
          presets: [
            UniverSheetsCorePreset({
              container: el,
              toolbar: !this.readonly,
              formulaBar: false,
              footer: true
            }),
            // 表头筛选（机种 / 项目号 / PM / MC / 工厂 / PIC / 类型 等列都可筛选）
            UniverSheetsFilterPreset()
          ]
        })
        this._univer = univer
        this._univerAPI = univerAPI
        this.buildWorkbook()
        this.bindEvents()
        this.applyReadonly(this.readonly)
      } catch (e) {
        console.error('[MpUniverSheet] initUniver failed', e)
        this.$emit('error', 'Univer 初始化失败：' + (e?.message || e))
      }
    },
    bindEvents() {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      // 与投产个人填写页一致：用 SheetValueChanged 事件，而不是 onCommandExecuted
      const evt = univerAPI.Event?.SheetValueChanged
      if (evt) {
        this._disposables.push(
          univerAPI.addEvent(evt, () => {
            if (this._ignore || this.readonly) return
            // 带上是哪张表改的：多 Sheet 页面只提交真正改过的那张
            this.$emit('change', this.activeSheetId())
          })
        )
      }
      // 兜底：在编辑容器上捕获输入/粘贴，确保任何编辑都能让页面知道「有改动」
      const el = this.$refs.host
      if (el) {
        const mark = () => {
          if (this._ignore || this.readonly) return
          this.$emit('change', this.activeSheetId())
        }
        el.addEventListener('input', mark, true)
        el.addEventListener('paste', mark, true)
        el.addEventListener('keyup', mark, true)
        this._domHandlers = { el, mark }
      }
    },
    /** 构建工作簿；「全部」视图月汇总块异常时自动退回无月汇总版。 */
    buildWorkbookPayload() {
      try {
        return buildSingleSheetWorkbook(this.model)
      } catch (e) {
        if (Number(this.model?.monthCount) > 0) {
          console.warn('[MpUniverSheet] 退回「不带月汇总」的模型重试…', e)
          const fallback = { ...this.model, monthSummary: false, monthCount: 0 }
          const ret = buildSingleSheetWorkbook(fallback)
          ret._monthSummaryFallback = e
          return ret
        }
        throw e
      }
    },
    buildWorkbook() {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      this._ignore = true
      try {
        const built = this.buildWorkbookPayload()
        univerAPI.createWorkbook(built.workbook)
        this._builtEpoch = this.dataEpoch
        if (built._monthSummaryFallback) {
          const e = built._monthSummaryFallback
          this.$emit('error', '月汇总列渲染失败，已自动退回不含月汇总的表格：' + (e?.message || e))
        }
      } catch (e) {
        console.error('[MpUniverSheet] buildWorkbook failed', e, {
          model: this.model,
          columns: this.model?.columns?.length,
          rows: this.model?.rows?.length,
          periods: this.model?.periods?.length,
          monthCount: this.model?.monthCount
        })
        this.$emit('error', e?.message || String(e))
      } finally {
        this._ignore = false
      }
    },
    rebuild() {
      if (!this._univerAPI || this._builtEpoch === this.dataEpoch) return
      // 只替换工作簿，不销毁 Univer 实例。
      // 以前是 destroyUniver() + $nextTick(initUniver)：销毁后 host 尺寸瞬间归零，
      // 重建时 Univer 拿不到容器尺寸就画出空白（页面只剩白色区域）。
      this.replaceWorkbook()
    },
    /** 在同一个 Univer 实例里换掉工作簿（保留容器、事件、工具栏）。 */
    replaceWorkbook() {
      const univerAPI = this._univerAPI
      if (!univerAPI) {
        this.initUniver()
        return
      }
      this._ignore = true
      try {
        const old = univerAPI.getActiveWorkbook?.()
        const built = this.buildWorkbookPayload()
        if (old && typeof old.dispose === 'function') {
          old.dispose()
        }
        univerAPI.createWorkbook(built.workbook)
        this._builtEpoch = this.dataEpoch
        if (built._monthSummaryFallback) {
          const e = built._monthSummaryFallback
          this.$emit('error', '月汇总列渲染失败，已自动退回不含月汇总的表格：' + (e?.message || e))
        }
      } catch (e) {
        console.error('[MpUniverSheet] replaceWorkbook failed', e)
        // 换不动就整块重建（至少还能恢复）
        this.destroyUniver()
        this.$nextTick(() => this.initUniver())
      } finally {
        this._ignore = false
      }
    },
    applyReadonly(flag) {
      try {
        this._univerAPI?.getActiveWorkbook?.()?.setEditable?.(!flag)
      } catch (e) {
        /* ignore */
      }
    },
    /** 当前表最大行数；取 max(工作表行数, 兜底下限) */
    sheetMaxRows(sheet, fallback) {
      let maxRows = 0
      try {
        maxRows = Number(sheet.getMaxRows?.() || 0)
      } catch (e) {
        maxRows = 0
      }
      return Math.max(maxRows, Number(fallback) || 0)
    },
    /** 一次读回整块数据，避免逐行 getRange 造成上千次往返（提交慢的主因）。 */
    readMatrix(sheet, firstRow, rows, width) {
      if (rows <= 0 || width <= 0) return []
      try {
        return sheet.getRange(firstRow, 0, rows, width).getValues?.() || []
      } catch (e) {
        return []
      }
    },
    /** 表格宽度：固定列 +（可选月汇总列）+ 周列 */
    sheetWidth(columns, periods) {
      const monthCount = Number(this.model?.monthCount) || 0
      return (columns || []).length + monthCount + (periods || []).length
    },
    /** 当前活动的表 id（多 Sheet 时用来判断改的是哪张表） */
    activeSheetId() {
      try {
        return this._univerAPI?.getActiveSheet?.()?.getSheetId?.() || ''
      } catch (e) {
        return ''
      }
    },
    /** 第二张表（BOM维护）的读取：单行表头 */
    readSecondRows() {
      const second = this.model?.secondSheet
      if (!second || !second.columns?.length) return []
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sheet = wb?.getSheetBySheetId?.(second.sheetId)
      if (!sheet?.getRange) return []
      const columns = second.columns
      const knownRows = (second.rows || []).length
      const maxRows = this.sheetMaxRows(sheet, knownRows + 1 + 200)
      const scanRows = Math.max(maxRows - 1, knownRows + 200, 1)
      const matrix = this.readMatrix(sheet, 1, scanRows, columns.length)
      const rows = []
      for (const values of matrix) {
        const item = {}
        let hasValue = false
        columns.forEach((col, c) => {
          const v = this.normalize((values || [])[c])
          item[col.key] = v
          if (v !== '') hasValue = true
        })
        if (!hasValue) continue
        rows.push(item)
      }
      return rows
    },
    /** 第二张表的行数（不含表头），用于按位置回读 */
    readSecondRowsAt(count) {
      const second = this.model?.secondSheet
      if (!second || !second.columns?.length) return []
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const sheet = wb?.getSheetBySheetId?.(second.sheetId)
      if (!sheet?.getRange) return []
      const need = Math.max(Number(count) || 0, 0)
      if (need <= 0) return []
      const matrix = this.readMatrix(sheet, 1, need, second.columns.length)
      return matrix.map((values) => {
        const item = {}
        second.columns.forEach((col, c) => {
          item[col.key] = this.normalize((values || [])[c])
        })
        return item
      })
    },
    /** 周列在矩阵里的起始下标（跳过月汇总块） */
    weekOffset0(columns) {
      return (columns || []).length + (Number(this.model?.monthCount) || 0)
    },
    rowFromValues(values, columns, periods) {
      const item = {}
      let hasValue = false
      columns.forEach((col, c) => {
        const v = this.normalize(values[c])
        item[col.key] = v
        if (v !== '') hasValue = true
      })
      if (periods.length) {
        const week0 = this.weekOffset0(columns)
        const qty = []
        for (let i = 0; i < periods.length; i += 1) {
          const v = this.normalize(values[week0 + i])
          qty.push(v)
          if (v !== '') hasValue = true
        }
        item.qty = qty
      }
      return { item, hasValue }
    },
    /** 读回编辑后的行（保留所有列 + qty 数组），自动跳过完全空白的行 */
    readRows() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const model = this.model || {}
      // 有第二张表时，按 sheetId 取不到「当前活动表」，这里强制用第一张表的 id
      const sheet = wb?.getSheetBySheetId?.(model.sheetId)
      if (!sheet?.getRange) return []
      const columns = model.columns || []
      const periods = model.periods || []
      const dataFirstRow0 = model.headerRows || (periods.length ? 2 : 1)
      const width = this.sheetWidth(columns, periods)
      if (width <= 0) return []
      const knownRows = (model.rows || []).length
      const maxRows = this.sheetMaxRows(sheet, knownRows + dataFirstRow0 + 200)
      const scanRows = Math.max(maxRows - dataFirstRow0, knownRows + 200, 1)
      const matrix = this.readMatrix(sheet, dataFirstRow0, scanRows, width)
      const rows = []
      for (const values of matrix) {
        const { item, hasValue } = this.rowFromValues(values || [], columns, periods)
        if (!hasValue) continue
        rows.push(item)
      }
      return rows
    },
    /**
     * 按位置读回前 count 行（含空白行），用于「筛选前把编辑写回完整数据集」。
     * 比整表扫描快，也不会把筛选后不可见的行重复算进来。
     */
    readRowsAt(count) {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const model = this.model || {}
      const sheet = wb?.getSheetBySheetId?.(model.sheetId)
      if (!sheet?.getRange) return null
      const columns = model.columns || []
      const periods = model.periods || []
      const dataFirstRow0 = model.headerRows || (periods.length ? 2 : 1)
      const width = this.sheetWidth(columns, periods)
      const need = Math.max(Number(count) || 0, 0)
      if (width <= 0 || need <= 0) return []
      const matrix = this.readMatrix(sheet, dataFirstRow0, need, width)
      if (!matrix.length) return null
      return matrix.map((values) => this.rowFromValues(values || [], columns, periods).item)
    },
    /**
     * 表头筛选隐藏掉的数据行下标（0-based，相对数据首行）。
     * 提交时用：筛选后只提交看得到的行。
     */
    filteredOutDataRows() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const model = this.model || {}
      const sheet = wb?.getSheetBySheetId?.(model.sheetId)
      const periods = model.periods || []
      const dataFirstRow0 = model.headerRows || (periods.length ? 2 : 1)
      const out = new Set()
      if (!sheet?.getFilter) return out
      let filteredOut = []
      try {
        filteredOut = sheet.getFilter?.()?.getFilteredOutRows?.() || []
      } catch (e) {
        filteredOut = []
      }
      for (const r of filteredOut) {
        const idx = Number(r)
        if (!Number.isFinite(idx)) continue
        if (idx >= dataFirstRow0) out.add(idx - dataFirstRow0)
      }
      return out
    },
    normalize(raw) {
      if (raw == null) return ''
      let v = raw
      if (typeof v === 'object') v = v.v != null ? v.v : ''
      return typeof v === 'string' ? v.trim() : v
    },
    destroyUniver() {
      if (this._domHandlers) {
        const { el, mark } = this._domHandlers
        try {
          el.removeEventListener('input', mark, true)
          el.removeEventListener('paste', mark, true)
          el.removeEventListener('keyup', mark, true)
        } catch (e) {
          /* ignore */
        }
        this._domHandlers = null
      }
      for (const d of this._disposables) {
        try {
          d?.dispose?.()
        } catch (e) {
          /* ignore */
        }
      }
      this._disposables = []
      try {
        this._univer?.dispose?.()
      } catch (e) {
        /* ignore */
      }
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
.mp-univer-shell {
  position: relative;
  width: 100%;
  height: 70vh;
  min-height: 460px;
  border: 1px solid #d7e0ea;
  border-radius: 6px;
  overflow: hidden;
  background: #fff;
}

.mp-univer-host {
  width: 100%;
  height: 100%;
}

.mp-tip {
  position: absolute;
  z-index: 5;
  top: 0;
  left: 0;
  right: 0;
  padding: 4px 10px;
  font-size: 12px;
  color: #8a5a00;
  background: #fff7e6;
  border-bottom: 1px solid #ffe0a3;
}
</style>
