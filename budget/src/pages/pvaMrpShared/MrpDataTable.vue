<template>
  <div class="mrp-data-table">
    <el-table
      ref="tableRef"
      v-loading="loading"
      :data="data"
      border
      stripe
      :height="height"
      size="small"
      row-key="_rowKey"
      table-layout="fixed"
      style="width: 100%"
      @selection-change="onSel"
    >
      <el-table-column v-if="selectable" type="selection" width="42" fixed="left" />
      <el-table-column
        v-for="col in layoutColumns"
        :key="col.prop"
        :prop="col.prop"
        :label="col.label"
        :width="col._width"
        :min-width="col._minWidth"
        :align="alignFor(col)"
        show-overflow-tooltip
      >
        <template #default="{ row }">
          <el-tag
            v-if="col.cell === 'tag'"
            :type="tagType(row[col.prop])"
            effect="light"
            size="small"
          >
            {{ row[col.prop] || '—' }}
          </el-tag>
          <span v-else :class="cellClass(col, row)">
            {{ displayCell(col, row) }}
          </span>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script>
import { formatMrpNum } from './mrpErpUtils'

const MATERIAL_PROPS = new Set([
  'material_no',
  'parent_material_no',
  'process_end_part',
  'bom_pn'
])

const GAP_PROPS = new Set(['gap_qty', 'shortage_qty'])
const WARN_PROPS = new Set(['net_req_qty', 'exception_code'])
const NUMERIC_PROPS = new Set([
  'plan_qty',
  'demand_qty',
  'supply_qty',
  'available_qty',
  'opening_inventory',
  'gross_req_qty',
  'planned_order_qty',
  'suggest_qty',
  'stock_summary',
  'in_transit_qty',
  'cycle_weeks'
])
const CENTER_PROPS = new Set(['level', 'item_type', 'demand_type', 'status', 'severity'])

export default {
  name: 'MrpDataTable',
  props: {
    columns: { type: Array, default: () => [] },
    rows: { type: Array, default: () => [] },
    loading: { type: Boolean, default: false },
    height: { type: [String, Number], default: '100%' },
    selectable: { type: Boolean, default: true }
  },
  emits: ['selection-change'],
  computed: {
    data() {
      return (this.rows || []).map((r, i) => ({
        ...r,
        _rowKey: r.id || `${r.material_no || ''}-${r.week_start || ''}-${i}`
      }))
    },
    /** 最后一列用 min-width 吃掉剩余宽度，表头/表体铺满容器 */
    layoutColumns() {
      const cols = this.columns || []
      return cols.map((c, i) => {
        const last = i === cols.length - 1
        if (last) {
          return { ...c, _width: undefined, _minWidth: c.minWidth || c.width || 140 }
        }
        return { ...c, _width: c.width, _minWidth: c.minWidth || (c.width ? undefined : 100) }
      })
    }
  },
  watch: {
    data() {
      this.$nextTick(() => this.layout())
    },
    columns: {
      deep: true,
      handler() {
        this.$nextTick(() => this.layout())
      }
    }
  },
  mounted() {
    this.layout()
    this._ro =
      typeof ResizeObserver !== 'undefined' ? new ResizeObserver(() => this.layout()) : null
    if (this._ro && this.$el) this._ro.observe(this.$el)
  },
  beforeUnmount() {
    if (this._ro) this._ro.disconnect()
  },
  methods: {
    layout() {
      this.$refs.tableRef?.doLayout?.()
    },
    onSel(v) {
      this.$emit('selection-change', v)
    },
    alignFor(col) {
      if (col.align) return col.align
      // MRP 全站统一居中
      return 'center'
    },
    displayCell(col, row) {
      const v = row[col.prop]
      if (col.cell === 'num') return formatMrpNum(v)
      if (v == null || v === '') return '—'
      return v
    },
    cellClass(col, row) {
      const v = row[col.prop]
      const n = Number(v)
      if (col.cell === 'material' || MATERIAL_PROPS.has(col.prop)) return 'mrp-link'
      if ((col.cell === 'gap' || GAP_PROPS.has(col.prop)) && n > 0) return 'mrp-cell-gap'
      if ((col.cell === 'warn' || WARN_PROPS.has(col.prop)) && n > 0) return 'mrp-cell-warn'
      if (col.prop === 'level' && v != null) return 'mrp-link'
      if (['num', 'gap', 'warn'].includes(col.cell) || NUMERIC_PROPS.has(col.prop)) return 'mrp-num'
      return ''
    },
    tagType(v) {
      const s = String(v || '')
      if (/Plan Input/i.test(s)) return 'primary'
      if (/Real/i.test(s)) return 'success'
      if (/短缺|Shortage|逾期/i.test(s)) return 'danger'
      if (/瓶颈|Bottleneck/i.test(s)) return 'warning'
      return 'info'
    }
  }
}
</script>

<style scoped>
.mrp-data-table {
  width: 100%;
  height: 100%;
  min-height: 0;
  flex: 1;
  display: flex;
  flex-direction: column;
}

.mrp-data-table :deep(.el-table) {
  flex: 1;
}

/* 标题行：统一标题蓝，与正文白底区分 */
.mrp-data-table :deep(.el-table__header-wrapper th.el-table__cell) {
  background: #a8c8e8;
  color: #12304f;
  font-weight: 600;
}

.mrp-data-table :deep(.el-table__header-wrapper th.el-table__cell .cell) {
  color: #12304f;
}

.mrp-data-table :deep(.el-table__header-wrapper) {
  border-bottom: 1px solid #7fa8d4;
}

.mrp-data-table :deep(.el-table__header-wrapper),
.mrp-data-table :deep(.el-table__body-wrapper) {
  width: 100% !important;
}
</style>