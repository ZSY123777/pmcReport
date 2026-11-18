<template>
  <div class="mp-univer-shell">
    <div class="mp-tip" v-if="readonly">
      只读：你正在查看其他人的数据，不能编辑或提交。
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
    /** {sheetId, sheetName, workbookId, workbookName, columns, rows, periods} */
    model: { type: Object, required: true },
    dataEpoch: { type: Number, default: 0 },
    readonly: { type: Boolean, default: false }
  },
  emits: ['change', 'filter-state'],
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
      if (!el) return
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
          // 表头筛选（MC / 机种 / 项目号 / PM / 工厂 / PIC / 类型 等列都可筛选）
          UniverSheetsFilterPreset()
        ]
      })
      this._univer = univer
      this._univerAPI = univerAPI
      this.buildWorkbook()
      this.bindEvents()
      this.applyReadonly(this.readonly)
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
            this.$emit('change')
          })
        )
      }
      // 兜底：在编辑容器上捕获输入/粘贴，确保任何编辑都能让页面知道「有改动」
      const el = this.$refs.host
      if (el) {
        const mark = () => {
          if (this._ignore || this.readonly) return
          this.$emit('change')
        }
        el.addEventListener('input', mark, true)
        el.addEventListener('paste', mark, true)
        el.addEventListener('keyup', mark, true)
        this._domHandlers = { el, mark }
      }
      // 监听表头筛选状态变化，把 MC 列当前筛选值回传给页面
      this._filterTimer = setInterval(() => this.emitFilterState(), 800)
      this.emitFilterState()
    },
    /** 读取当前筛选状态里 MC 列的取值，emit 给页面判断能否提交。
     *  未筛选 → null；筛选了 → 该列被勾选的值数组。 */
    emitFilterState() {
      const univerAPI = this._univerAPI
      const wb = univerAPI?.getActiveWorkbook?.()
      const sheetId = this.model?.sheetId
      const sheet = wb?.getSheetBySheetId?.(sheetId)
      if (!sheet) return
      const mcCol = (this.model?.columns || []).findIndex((c) => c.key === 'mc')
      if (mcCol < 0) {
        this.$emit('filter-state', { mc: null })
        return
      }
      let values = null
      try {
        const filter = sheet.getFilter?.()
        const criteria = filter?.getFilterCriteria?.() || filter?.getCriteria?.()
        if (criteria && typeof criteria === 'object') {
          // Univer 的筛选条件按列索引存
          const colCriteria = criteria[mcCol] || criteria[String(mcCol)]
          if (colCriteria) {
            const raw = colCriteria.filters || colCriteria.values || colCriteria
            if (Array.isArray(raw)) {
              values = raw.map((v) => (v && typeof v === 'object' ? v.v : v))
            }
          }
        }
      } catch (e) {
        values = null
      }
      this.$emit('filter-state', { mc: values })
    },
    buildWorkbook() {
      const univerAPI = this._univerAPI
      if (!univerAPI) return
      this._ignore = true
      try {
        const { workbook } = buildSingleSheetWorkbook(this.model)
        univerAPI.createWorkbook(workbook)
        this._builtEpoch = this.dataEpoch
      } finally {
        this._ignore = false
      }
    },
    rebuild() {
      if (!this._univerAPI || this._builtEpoch === this.dataEpoch) return
      this.destroyUniver()
      this.$nextTick(() => this.initUniver())
    },
    applyReadonly(flag) {
      try {
        this._univerAPI?.getActiveWorkbook?.()?.setEditable?.(!flag)
      } catch (e) {
        /* ignore */
      }
    },
    /** 读回编辑后的行（保留所有列 + qty 数组） */
    readRows() {
      const wb = this._univerAPI?.getActiveWorkbook?.()
      const model = this.model || {}
      const sheet = wb?.getSheetBySheetId?.(model.sheetId)
      if (!sheet?.getRange) return []
      const columns = model.columns || []
      const periods = model.periods || []
      const dataFirstRow0 = model.headerRows || (periods.length ? 2 : 1)
      const width = columns.length + periods.length
      if (width <= 0) return []
      const knownRows = (model.rows || []).length
      // 修复：原来下限 120 会把 300+ 行截断；改为按表格最大行扫描
      let maxRows = 0
      try {
        maxRows = Number(sheet.getMaxRows?.() || 0)
      } catch (e) {
        maxRows = 0
      }
      const scanRows = Math.max(maxRows, knownRows + 400, 3000) - dataFirstRow0
      const rows = []
      for (let r = dataFirstRow0; r < dataFirstRow0 + scanRows; r += 1) {
        let values
        try {
          values = sheet.getRange(r, 0, 1, width).getValues?.()?.[0] || []
        } catch (e) {
          values = []
        }
        const item = {}
        let hasValue = false
        columns.forEach((col, c) => {
          const v = this.normalize(values[c])
          item[col.key] = v
          if (v !== '') hasValue = true
        })
        if (periods.length) {
          const qty = []
          for (let i = 0; i < periods.length; i += 1) {
            const v = this.normalize(values[columns.length + i])
            qty.push(v)
            if (v !== '') hasValue = true
          }
          item.qty = qty
        }
        if (!hasValue) continue
        rows.push(item)
      }
      return rows
    },
    normalize(raw) {
      if (raw == null) return ''
      let v = raw
      if (typeof v === 'object') v = v.v != null ? v.v : ''
      return typeof v === 'string' ? v.trim() : v
    },
    destroyUniver() {
      if (this._filterTimer) {
        clearInterval(this._filterTimer)
        this._filterTimer = null
      }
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