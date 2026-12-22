<template>
  <div v-loading="loading" class="mrp-plan-sheet">
    <div class="mrp-plan-sheet__scroll">
      <table class="mrp-plan-sheet__table" cellspacing="0" cellpadding="0">
        <thead>
          <tr class="mrp-plan-sheet__head-row">
            <th
              v-for="col in fixedColumns"
              :key="col.prop"
              class="mrp-plan-sheet__th mrp-plan-sheet__th--fixed"
              :style="thStyle(col)"
            >
              {{ col.label }}
            </th>
            <th
              v-if="metricColumn"
              class="mrp-plan-sheet__th mrp-plan-sheet__th--metric"
              :style="thStyle(metricColumn)"
            >
              {{ metricColumn.label }}
            </th>
            <th
              v-for="(w, wi) in weeks"
              :key="w.key"
              class="mrp-plan-sheet__th mrp-plan-sheet__th--week"
              :class="[weekMonthBandClass(w), { 'is-month-start': isMonthBlockStart(weeks, wi) }]"
              :style="thStyle({ width: 80 })"
            >
              <div class="mrp-plan-sheet__week-label">{{ weekTitle(w) }}</div>
              <div v-if="weekSubTitle(w)" class="mrp-plan-sheet__week-range">{{ weekSubTitle(w) }}</div>
            </th>
          </tr>
        </thead>
        <tbody>
          <tr
            v-for="(row, ri) in rows"
            :key="rowKey(row)"
            class="mrp-plan-sheet__data-row"
            :class="{
              'is-suite-head': isSuiteHeadRow(ri),
              'is-suite-last': isSuiteLastRow(ri),
              'is-suite-mid': !isSuiteHeadRow(ri) && !isSuiteLastRow(ri)
            }"
          >
            <template v-for="col in fixedColumns" :key="col.prop">
              <td
                v-if="isMergeCol(col) ? isSuiteHeadRow(ri) : true"
                class="mrp-plan-sheet__td mrp-plan-sheet__td--fixed"
                :rowspan="isMergeCol(col) ? suiteRowSpan(ri) : 1"
                :style="tdStyle(col)"
                :title="fieldText(isMergeCol(col) ? displayRow(ri) : row, col.prop)"
              >
                {{ fieldText(isMergeCol(col) ? displayRow(ri) : row, col.prop) }}
              </td>
            </template>
            <td
              v-if="metricColumn"
              class="mrp-plan-sheet__td mrp-plan-sheet__td--metric"
              :style="tdStyle(metricColumn)"
              :title="fieldText(row, metricField)"
            >
              {{ fieldText(row, metricField) }}
            </td>
            <td
              v-for="(w, wi) in weeks"
              :key="w.key + '-' + ri"
              class="mrp-plan-sheet__td mrp-plan-sheet__td--week"
              :class="[weekMonthBandClass(w), { 'is-month-start': isMonthBlockStart(weeks, wi) }]"
              :title="cellText(row, w.key)"
            >
              {{ formatPlanCellValue(cellText(row, w.key), { percent: isPercentRow(row) }) }}
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</template>

<script>
import {
  PLAN_SHEET_FIXED_COLUMNS,
  PLAN_SHEET_METRIC_COLUMN
} from './planSheetColumns'
import {
  weekTitle,
  weekSubTitle,
  weekMonthBandClass,
  isMonthBlockStart,
  formatPlanCellValue,
  fieldText,
  isPercentMetric,
  suiteGroupId,
  isSalesForecastMetric
} from './mpsPlanSheetFormat'

export default {
  name: 'MrpPlanSheetGrid',
  props: {
    weeks: { type: Array, default: () => [] },
    rows: { type: Array, default: () => [] },
    loading: { type: Boolean, default: false },
    fixedColumnsProp: { type: Array, default: null },
    metricColumnProp: { type: Object, default: null },
    groupKey: { type: String, default: 'suite_seq' },
    metricField: { type: String, default: 'metric' },
    /** 需要按组纵向合并的列 prop；为空表示合并全部固定列（计划输入页行为）。 */
    mergeProps: { type: Array, default: null }
  },
  data() {
    return {
      fixedColumns: this.fixedColumnsProp || PLAN_SHEET_FIXED_COLUMNS,
      metricColumn: this.metricColumnProp === null
        ? (this.fixedColumnsProp ? null : PLAN_SHEET_METRIC_COLUMN)
        : this.metricColumnProp
    }
  },
  methods: {
    weekTitle,
    weekSubTitle,
    weekMonthBandClass,
    isMonthBlockStart,
    formatPlanCellValue,
    fieldText,
    isPercentRow(row) {
      return isPercentMetric(row && row.metric)
    },
    rowKey(row) {
      return row.excel_row != null ? `r${row.excel_row}` : JSON.stringify(row)
    },
    /** 该列是否按组纵向合并（制程页只合并机种/项目名称/项目代码）。 */
    isMergeCol(col) {
      if (!this.mergeProps || !this.mergeProps.length) return true
      return this.mergeProps.indexOf(col.prop) >= 0
    },
    groupId(ri) {
      const row = this.rows[ri]
      return suiteGroupId(row, this.fixedColumns)
    },
    /** 新套起始行：套 id 变化处（固定列只在这一行渲染并 rowspan） */
    isSuiteHeadRow(ri) {
      if (ri === 0) return true
      return this.groupId(ri) !== this.groupId(ri - 1)
    },
    isSuiteLastRow(ri) {
      if (ri >= this.rows.length - 1) return true
      return this.groupId(ri) !== this.groupId(ri + 1)
    },
    suiteCount() {
      let n = 0
      for (let i = 0; i < this.rows.length; i += 1) {
        if (this.isSuiteHeadRow(i)) n += 1
      }
      return Math.max(1, n)
    },
    /** 套首行：固定列合并，单元格垂直居中（与 Excel 合并区一致） */
    suiteHeadIndex(ri) {
      let i = ri
      while (i > 0 && !this.isSuiteHeadRow(i)) i -= 1
      return i
    },
    suiteRowSpan(headRi) {
      let n = 1
      const gid = this.groupId(headRi)
      for (let i = headRi + 1; i < this.rows.length; i += 1) {
        if (this.groupId(i) !== gid) break
        n += 1
      }
      return n
    },
    /** 合并区展示用行：优先本套「销售预测」行（与 Excel 套首一致） */
    displayRow(headRi) {
      const gid = this.groupId(headRi)
      for (let i = headRi; i < this.rows.length; i += 1) {
        if (this.groupId(i) !== gid) break
        if (isSalesForecastMetric(this.rows[i].metric)) {
          return this.rows[i]
        }
      }
      return this.rows[headRi]
    },
    thStyle(col) {
      const w = col.width || 88
      return { width: `${w}px`, minWidth: `${w}px`, maxWidth: `${w}px` }
    },
    tdStyle(col) {
      return this.thStyle(col)
    },
    cellText(row, weekKey) {
      if (!row || !row.cells) return ''
      const v = row.cells[weekKey]
      return v == null ? '' : String(v)
    }
  }
}
</script>

<style scoped>
.mrp-plan-sheet {
  flex: 1;
  min-height: 360px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.mrp-plan-sheet__scroll {
  flex: 1;
  min-height: 0;
  overflow: auto;
  border: 1px solid #7f7f7f;
  background: #fff;
}
.mrp-plan-sheet__table {
  width: max-content;
  min-width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
  font-size: 12px;
}
.mrp-plan-sheet__th,
.mrp-plan-sheet__td {
  box-sizing: border-box;
  /* 默认只留竖线，横线由「组间粗 / 组内细」规则覆盖 */
  border-left: 1px solid #cfd8e3;
  border-right: 1px solid #cfd8e3;
  border-top: 1px solid #e3e8ef;
  border-bottom: 1px solid #e3e8ef;
  padding: 4px 6px;
  text-align: center;
  vertical-align: middle;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  line-height: 1.35;
}
.mrp-plan-sheet__head-row {
  position: sticky;
  top: 0;
  z-index: 3;
}
.mrp-plan-sheet__th {
  font-weight: 600;
  color: #12304f;
  background: #a8c8e8;
  height: auto;
  min-height: 34px;
  white-space: normal;
}
.mrp-plan-sheet__th--fixed,
.mrp-plan-sheet__th--metric {
  background: #95bbdf;
}
.mrp-plan-sheet__th--metric {
  border-left: 2px solid #7f7f7f;
}
.mrp-plan-sheet__th--week.is-month-a {
  background: #a8c8e8;
}
.mrp-plan-sheet__th--week.is-month-b {
  background: #c0d8ef;
}
.mrp-plan-sheet__th--week.is-month-start {
  border-left: 2px solid #7f7f7f;
}
.mrp-plan-sheet__week-label {
  font-weight: 600;
  font-size: 12px;
}
.mrp-plan-sheet__week-range {
  margin-top: 2px;
  font-size: 10px;
  font-weight: 400;
  color: #606266;
}
.mrp-plan-sheet__td--fixed {
  background: #ececec;
  color: #303133;
  vertical-align: middle;
}
.mrp-plan-sheet__td--metric {
  background: #fff;
  border-left: 2px solid #7f7f7f;
  text-align: center;
  white-space: normal;
  line-height: 1.25;
}
.mrp-plan-sheet__td--week {
  background: #fff;
  font-variant-numeric: tabular-nums;
}
.mrp-plan-sheet__td--week.is-month-a {
  background: #fff;
}
.mrp-plan-sheet__td--week.is-month-b {
  background: #fafdfb;
}
.mrp-plan-sheet__td--week.is-month-start {
  border-left: 1px solid #cfd8e3;
}
/* 组与组之间：粗实线 */
.mrp-plan-sheet__data-row.is-suite-head .mrp-plan-sheet__td {
  border-top: 3px solid #4a6b8f;
}
.mrp-plan-sheet__data-row.is-suite-head .mrp-plan-sheet__td--fixed {
  background: #dce8f5;
  font-weight: 600;
}
.mrp-plan-sheet__data-row.is-suite-last .mrp-plan-sheet__td {
  border-bottom: 3px solid #4a6b8f;
}
/* 组内部：细实线 */
.mrp-plan-sheet__data-row:not(.is-suite-head) .mrp-plan-sheet__td {
  border-top: 1px solid #e3e8ef;
}
.mrp-plan-sheet__data-row.is-suite-mid .mrp-plan-sheet__td--metric,
.mrp-plan-sheet__data-row.is-suite-mid .mrp-plan-sheet__td--week {
  border-top: 1px solid #e3e8ef;
}
</style>