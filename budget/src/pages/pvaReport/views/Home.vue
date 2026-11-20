<template>
  <div class="report-page">
    <div class="report-shell">
      <header class="report-header">
        <div class="title-block">
          <h1>项目价值分析 · 数据查询</h1>
          <p>看板与报表都以分析汇总-PDM 为准（国内与 -TH 合成 A/TH 后再向上加总）。分类汇总列结构相同、不合并泰国。点「费用类-合计」「库存 正常消耗」表头 +/- 可展开明细。页面显示公式算出的值；导出为全量结果。</p>
        </div>
        <div class="toolbar">
          <label class="version-field">
            <span>版本</span>
            <el-select v-model="versionNo" filterable allow-create default-first-option placeholder="按上传快照 VersionNo">
              <el-option
                v-for="item in versionOptions"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </label>
          <el-tag effect="plain" size="small">{{ mcScope }}</el-tag>
          <el-button type="primary" :loading="loading" @click="query">查询</el-button>
          <el-button :loading="loading" @click="queryRefresh">重新加载</el-button>
          <el-button type="success" :loading="exporting" @click="exportAll">导出全部 Excel</el-button>
        </div>
      </header>

      <el-tabs v-model="activeKey" class="report-tabs" @tab-change="onTabChange">
        <el-tab-pane v-for="item in reports" :key="item.key" :label="item.label" :name="item.key" />
      </el-tabs>

      <section class="result-panel">
        <template v-if="isPivotReport">
          <section v-for="block in blocks" :key="block.name" class="pivot-block">
            <button type="button" class="pivot-toggle" @click="togglePivot(block.name)">
              <span>{{ block.name }}</span>
              <span class="pivot-meta">
                {{ rowCountText(block.rows.length) }}{{ openPivot === block.name ? '' : ' · 点击展开' }}
              </span>
            </button>
            <template v-if="openPivot === block.name">
            <div v-if="block.filterFields.length" class="filter-bar">
                <span class="filter-title">筛选</span>
              <div v-for="field in block.filterFields" :key="field" class="filter-item">
                <span>{{ field }}</span>
                <el-select
                  v-model="block.filters[field]"
                  multiple
                  collapse-tags
                  collapse-tags-tooltip
                  filterable
                  clearable
                  size="small"
                  :placeholder="`选择${field}`"
                >
                  <el-option
                    v-for="value in blockFilterOptions(block, field)"
                    :key="value"
                    :label="value"
                    :value="value"
                  />
                </el-select>
              </div>
              <el-button link type="primary" @click="clearBlockFilters(block)">清除筛选</el-button>
            </div>
              <el-table
                :data="blockFilteredRows(block)"
                border
                stripe
                height="460"
                :row-class-name="summaryRowClass"
                :cell-class-name="cellClassName"
              >
              <el-table-column
                v-for="column in block.columns"
                :key="column"
                :prop="column"
                :label="column"
                  :min-width="columnWidth(column, block.rows)"
                  :align="cellAlign(column)"
                  :header-align="columnHeaderAlign(column)"
                  :formatter="formatCell"
                show-overflow-tooltip
              />
            </el-table>
            </template>
          </section>
          <el-empty v-if="!loading && !blocks.length" description="暂无数据" />
        </template>
        <template v-else>
          <div class="result-head">
            <h2>{{ currentLabel }}</h2>
            <span>{{ rowCountText(displayRows.length) }}<span v-if="columns.length"> · {{ columns.length }} 列</span></span>
          </div>
          <div v-if="tableFilterFields.length || isOutlineReport || columnGroups.length" class="filter-bar">
            <template v-if="isOutlineReport">
              <span class="filter-title">展开到</span>
              <el-button
                v-for="item in outlineActions"
                :key="item.level"
                size="small"
                :type="rowOutlineLevel === item.level ? 'primary' : 'default'"
                @click="setRowOutlineLevel(item.level)"
              >{{ item.label }}</el-button>
            </template>
            <span v-if="columnGroups.length" class="filter-title">列分组：点汇总表头 +/- 折叠明细</span>
            <template v-if="tableFilterFields.length">
            <span class="filter-title">筛选</span>
            <div v-for="field in tableFilterFields" :key="field" class="filter-item">
              <span>{{ field }}</span>
              <el-select
                v-model="tableFilters[field]"
                multiple
                collapse-tags
                collapse-tags-tooltip
                filterable
                clearable
                size="small"
                :placeholder="`选择${field}`"
              >
                <el-option
                  v-for="value in (tableFilterOptionMap[field] || [])"
                  :key="value"
                  :label="value"
                  :value="value"
                />
              </el-select>
            </div>
            <el-button link type="primary" @click="clearTableFilters">清除筛选</el-button>
            </template>
          </div>
          <el-empty v-if="!loading && !displayRows.length" description="暂无数据" />
          <el-table
            v-else
            v-loading="loading"
            :data="displayRows"
            border
            stripe
            height="calc(100vh - 280px)"
            :row-class-name="summaryRowClass"
            :header-cell-class-name="headerCellClass"
            :cell-class-name="cellClassName"
          >
            <template v-for="node in columnNodes" :key="node.key">
              <el-table-column
                v-if="node.type === 'group'"
                :label="node.label"
                header-align="center"
              >
                <template #header>
                  <span class="outline-cell col-outline" @click.stop="toggleColGroup(node.id)">
                    <button
                      type="button"
                      class="outline-btn"
                      @click.stop="toggleColGroup(node.id)"
                    >{{ node.collapsed ? '+' : '−' }}</button>
                    <span>{{ node.label }}</span>
                  </span>
                </template>
                <template v-for="col in node.cols">
                  <el-table-column
                    v-if="!col.nested"
                    :key="col.prop"
                    :prop="col.prop"
                    :label="col.label"
                    :min-width="columnWidth(col.label, rows)"
                    :align="cellAlign(col.prop)"
                    :header-align="columnHeaderAlign(col.prop)"
                    show-overflow-tooltip
                  >
                    <template #default="{ row }">
                      <span class="cell-clip" :title="cellTitle(row, col.prop)">
                        {{ formatCell(row, { property: col.prop }, row[col.prop]) }}
                      </span>
                    </template>
                  </el-table-column>
                  <el-table-column
                    v-else
                    :key="col.key"
                    :label="col.label"
                    label-class-name="is-header-nested"
                    header-align="center"
                  >
                    <template #header>
                      <span class="outline-cell col-outline" @click.stop="toggleColGroup(col.id)">
                        <button
                          type="button"
                          class="outline-btn"
                          @click.stop="toggleColGroup(col.id)"
                        >{{ col.collapsed ? '+' : '−' }}</button>
                        <span>{{ col.label }}</span>
                      </span>
                    </template>
                    <el-table-column
                      v-for="child in col.cols"
                      :key="child.prop"
                      :prop="child.prop"
                      :label="child.label"
                      :min-width="columnWidth(child.label, rows)"
                      :align="cellAlign(child.prop)"
                      :header-align="columnHeaderAlign(child.prop)"
                      show-overflow-tooltip
                    >
                      <template #default="{ row }">
                        <span class="cell-clip" :title="cellTitle(row, child.prop)">
                          {{ formatCell(row, { property: child.prop }, row[child.prop]) }}
                        </span>
                      </template>
                    </el-table-column>
                  </el-table-column>
                </template>
              </el-table-column>
          <el-table-column
                v-else
                :prop="node.prop"
                :label="node.label"
                :min-width="columnWidth(node.prop, rows)"
                :align="cellAlign(node.prop)"
                :header-align="columnHeaderAlign(node.prop)"
            show-overflow-tooltip
              >
                <template #default="{ row }">
                  <span
                    v-if="isOutlineReport && node.prop === outlineLabelColumn"
                    class="outline-cell"
                    :title="cellTitle(row, node.prop)"
                  >
                    <button
                      v-if="hasRowChildren(row)"
                      type="button"
                      class="outline-btn"
                      @click.stop="toggleRowOutline(row)"
                    >{{ collapsedRowIds[row._id] ? '+' : '−' }}</button>
                    <span v-else class="outline-spacer" />
                    <span
                      class="cell-clip"
                      :style="{ paddingLeft: `${Math.max(0, Number(row._level || 1) - 1) * 18}px` }"
                    >
                      {{ formatCell(row, { property: node.prop }, row[node.prop]) }}
                    </span>
                  </span>
                  <span v-else class="cell-clip" :title="cellTitle(row, node.prop)">
                    {{ formatCell(row, { property: node.prop }, row[node.prop]) }}
                  </span>
                </template>
              </el-table-column>
            </template>
          </el-table>
        </template>
      </section>
    </div>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import { exportAllReports, exportReport, getPvaStats, getReport, getReports } from '../api/pva'
import { loadMcScope } from '../../pvaShared/mc'
import {
  CONSUME_CHILDREN,
  FEE_TOTAL_CHILDREN,
  ISSUE_TOTAL_CHILDREN,
  MONTH_DETAIL_COLS,
  SPECIAL_TOTAL_CHILDREN,
  STOCK_TOTAL_CHILDREN,
  VALUE_TOTAL_CHILDREN
} from '../../pvaShared/analysisFields'
import { collectVersionOptions, currentMonthVersion } from '../../pvaShared/versions'

const PREVIEW_LIMIT_HINT = '因浏览器缓存限制，页面只展示前两百行，导出Excel可以查询全部结果'
const PARENT_HEADER_LABELS = new Set([
  '价值合计 （库存+OPO+WIP）',
  '库存总价值',
  '物耗财务-合计',
  '物耗-合计 1月~6月',
  '费用类-合计',
  '物耗内部-合计',
  '专项类-合计'
])

function currentVersion() {
  return currentMonthVersion()
}

export default {
  name: 'PvaReportHome',
  data() {
    return {
      reports: [],
      activeKey: '',
      versionNo: currentVersion(),
      versionOptions: [],
      limit: 200,
      columns: [],
      rows: [],
      blocks: [],
      filters: {},
      tableFilterFields: [],
      tableFilters: {},
      tableFilterOptionMap: {},
      openPivot: '',
      collapsedRowIds: {},
      collapsedColGroups: {},
      rowOutlineLevel: 2,
      loading: false,
      exporting: false,
      mcScope: ''
    }
  },
  computed: {
    currentLabel() {
      const item = this.reports.find((report) => report.key === this.activeKey)
      return item ? item.label : '报表'
    },
    isPivotReport() {
      return ['consumeAnalysis'].includes(this.activeKey)
    },
    isOutlineReport() {
      return this.activeKey === 'analysisSummary' || this.activeKey === 'classificationSummary'
    },
    outlineLabelColumn() {
      return '产品组'
    },
    outlineActions() {
      return [
        { level: 1, label: '只看非相干/相干' },
        { level: 2, label: '看到产品组' },
        { level: 3, label: '展开全部项目' }
      ]
    },
    columnGroups() {
      if (!this.isOutlineReport) return []
      const present = (name) => this.columns.includes(name)
      const pick = (names) => names.filter(present)
      const analysis = this.activeKey === 'analysisSummary' || this.activeKey === 'classificationSummary'
      const groups = []
      const push = (id, parent, children, collapsed) => {
        const cols = pick(children).filter((col) => col !== parent)
        if (!parent || !present(parent) || !cols.length) return
        groups.push({
          id,
          label: parent,
          parent,
          columns: cols,
          stubProp: '',
          defaultCollapsed: collapsed
        })
      }
      if (analysis) {
        push('months', '物耗财务-合计', MONTH_DETAIL_COLS, true)
        push('issue', '物耗内部-合计', ISSUE_TOTAL_CHILDREN, true)
        push('value', '价值合计 （库存+OPO+WIP）',
          VALUE_TOTAL_CHILDREN.concat(STOCK_TOTAL_CHILDREN).concat(CONSUME_CHILDREN), false)
      } else {
        push('value', '价值合计 （库存+OPO+WIP）',
          VALUE_TOTAL_CHILDREN.concat(STOCK_TOTAL_CHILDREN).concat(CONSUME_CHILDREN), false)
        push('months', '物耗-合计 1月~6月', MONTH_DETAIL_COLS, true)
        push('special', '专项类-合计', SPECIAL_TOTAL_CHILDREN, true)
      }
      return groups
    },
    columnNodes() {
      const parentToGroup = {}
      const childToGroup = {}
      this.columnGroups.forEach((group) => {
        if (group.parent) parentToGroup[group.parent] = group
        group.columns.forEach((col) => {
          childToGroup[col] = group
        })
      })
      const seen = {}
      const nodes = []
      const mark = (col) => { seen[col] = true }
      const pushGroup = (group) => {
        const collapsed = !!this.collapsedColGroups[group.id]
        const parent = group.parent && this.columns.includes(group.parent) ? group.parent : ''
        const kids = group.columns.filter((col) => this.columns.includes(col) && col !== parent)
        let props
        if (parent) {
          props = collapsed ? [parent] : [parent].concat(kids)
        } else if (collapsed) {
          props = group.stubProp ? [group.stubProp] : []
        } else {
          props = kids
        }
        if (!props.length) return
        const nestedFee = group.id === 'issue' && !collapsed
          ? {
              nested: true,
              key: 'nested-fee',
              id: 'fee',
              label: '费用类-合计',
              collapsed: !!this.collapsedColGroups.fee,
              cols: (this.collapsedColGroups.fee
                ? ['费用类-合计']
                : ['费用类-合计'].concat(FEE_TOTAL_CHILDREN))
                .filter((prop) => this.columns.includes(prop))
                .map((prop) => ({ prop, label: prop }))
            }
          : null
        const nestedProduction = group.id === 'issue' && !collapsed
          ? {
              nested: true,
              key: 'nested-production-issue',
              id: 'productionIssue',
              label: '生产类-发料值',
              collapsed: !!this.collapsedColGroups.productionIssue,
              cols: (this.collapsedColGroups.productionIssue
                ? ['生产类-发料值']
                : ['生产类-发料值', '生产类-发料', 'SAP工单-发料'])
                .filter((prop) => this.columns.includes(prop))
                .map((prop) => ({ prop, label: prop }))
            }
          : null
        const nestedStock = group.id === 'value' && !collapsed
          ? {
              nested: true,
              key: 'nested-stock',
              id: 'stock',
              label: '库存总价值',
              collapsed: this.collapsedColGroups.stock !== false,
              cols: (this.collapsedColGroups.stock !== false
                ? ['库存总价值']
                : ['库存总价值'].concat(STOCK_TOTAL_CHILDREN))
                .filter((prop) => this.columns.includes(prop))
                .map((prop) => ({ prop, label: prop }))
            }
          : null
        const nestedConsume = group.id === 'value' && !collapsed
          ? {
              nested: true,
              key: 'nested-consume',
              id: 'consume',
              label: '库存 正常消耗',
              collapsed: this.collapsedColGroups.consume !== false,
              cols: (this.collapsedColGroups.consume !== false
                ? ['库存 正常消耗']
                : CONSUME_CHILDREN)
                .filter((prop) => this.columns.includes(prop))
                .map((prop) => ({ prop, label: prop }))
            }
          : null
        nodes.push({
          type: 'group',
          key: 'g-' + group.id,
          id: group.id,
          label: group.label,
          collapsed,
          cols: props
            .filter((prop) => !(nestedFee && FEE_TOTAL_CHILDREN.includes(prop)))
            .filter((prop) => !(nestedProduction && ['生产类-发料', 'SAP工单-发料'].includes(prop)))
            .filter((prop) => !(nestedStock && STOCK_TOTAL_CHILDREN.includes(prop)))
            .filter((prop) => !(nestedConsume && CONSUME_CHILDREN.includes(prop)
              && prop !== '库存 正常消耗'))
            .map((prop) => nestedProduction && prop === '生产类-发料值'
              ? nestedProduction
              : nestedFee && prop === '费用类-合计'
                ? nestedFee
                : nestedStock && prop === '库存总价值'
                  ? nestedStock
                  : nestedConsume && prop === '库存 正常消耗'
                    ? nestedConsume
              : ({
                  prop,
                  label: (!parent && collapsed && prop === group.stubProp) ? group.label : prop
                }))
        })
      }
      this.columns.forEach((col) => {
        if (seen[col]) return
        const asParent = parentToGroup[col]
        if (asParent) {
          pushGroup(asParent)
          mark(col)
          asParent.columns.forEach(mark)
          return
        }
        const asChild = childToGroup[col]
        if (asChild) {
          if (!asChild.parent) {
            pushGroup(asChild)
            asChild.columns.forEach(mark)
            if (asChild.stubProp) mark(asChild.stubProp)
            return
          }
          mark(col)
          return
        }
        mark(col)
        nodes.push({ type: 'leaf', key: 'c-' + col, prop: col, label: col })
      })
      return nodes
    },
    displayRows() {
      let rows = this.rows
      if (this.tableFilterFields.length) {
        rows = rows.filter((row) => this.tableFilterFields.every((field) => {
          const selected = this.tableFilters[field] || []
          return !selected.length || selected.includes(String(row[field] ?? ''))
        }))
      }
      if (this.isOutlineReport) {
        rows = rows.filter((row) => !this.isRowCollapsedAway(row))
      }
      return rows
    }
  },
  async mounted() {
    try {
      await this.refreshMcScope()
      await this.loadVersions()
      const res = await getReports()
      this.reports = res.data?.data || []
      this.activeKey = this.reports[0]?.key || ''
      if (this.activeKey) await this.query()
    } catch (e) {
      ElMessage.error(e.response?.data?.message || e.message || '读取报表列表失败')
    }
  },
  methods: {
    async refreshMcScope() {
      const scope = await loadMcScope()
      this.mcScope = scope.label
    },
    async loadVersions() {
      try {
        const res = await getPvaStats()
        const picked = collectVersionOptions(res.data?.data || [])
        this.versionOptions = picked.options
        if (picked.preferred) {
          this.versionNo = picked.preferred
        }
      } catch (e) {
        this.versionOptions = this.versionNo ? [{ value: this.versionNo, label: this.versionNo }] : []
      }
    },
    isInternalColumn(column) {
      const name = String(column || '').trim()
      return /^(UploadTime|VersionNo|上传时间)$/i.test(name) || name.startsWith('_')
    },
    isNumericColumn(column) {
      const name = String(column || '')
      if (/工厂|序号|代码|编号|单号|物料号|料号/i.test(name)
          && !/金额|数量|价值|总额/i.test(name)) {
        return false
      }
      return /价值|数量|总额|金额|单价|预算|使用率|物耗|损耗|发料|领料|报废|待入库|原材料|半成品|成品|总计|消耗|TLL|Amt|Qty|本位币|未清/i.test(name)
    },
    isPercentColumn(column) {
      return String(column || '').includes('使用率')
    },
    /** 分析/分类汇总：行标签列，左对齐；其余金额与费用明细列右对齐 */
    isDimensionColumn(column) {
      const name = String(column || '').trim()
      if (!name || name.startsWith('_')) return true
      return /^(产品组|转产状态|项目清单|项目2-合并|项目号|项目|MC|PM|PDM)$/.test(name)
    },
    cellAlign(column) {
      if (this.isOutlineReport) {
        return this.isDimensionColumn(column) ? 'left' : 'right'
      }
      return this.isNumericColumn(column) ? 'right' : 'left'
    },
    columnHeaderAlign(column) {
      if (this.isOutlineReport) {
        return this.isDimensionColumn(column) ? 'center' : 'right'
      }
      return this.isNumericColumn(column) ? 'right' : 'center'
    },
    isHeaderChildColumn(column) {
      const prop = String(column || '')
      if (!prop || PARENT_HEADER_LABELS.has(prop)) return false
      return this.columnGroups.some((group) => group.columns.includes(prop) && group.parent !== prop)
    },
    headerCellClass({ column }) {
      const prop = column && column.property
      if (!prop) return 'is-header-group'
      return this.isHeaderChildColumn(prop) ? 'is-header-child' : 'is-header-parent'
    },
    cellClassName({ row, column }) {
      const prop = column && column.property
      if (!prop) return ''
      const value = row ? row[prop] : null
      if (value === null || value === undefined || value === '') return ''
      const numeric = this.isOutlineReport
        ? this.isLikelyNumericValue(value)
        : this.isNumericColumn(prop)
      if (!numeric) return ''
      const num = Number(String(value).replace(/,/g, ''))
      return !Number.isNaN(num) && num < 0 ? 'is-negative' : ''
    },
    columnWidth(column, rows) {
      const label = String(column || '')
      if (/^物耗-\d+月/.test(label) || label === '物耗财务-合计' || label === '物耗-合计 1月~6月') {
        return 140
      }
      if (label === '产品组') return 108
      if (label === '转产状态') return 88
      if (label === '项目号') return 102
      if (label === 'MC' || label === 'PM') return 72
      if (label === 'PDM') return 80
      if (label === '预算使用率' || label === '2026预算' || label === '物耗预算 Y26') return 118
      if (/项目2-合并|项目清单|项目名称/.test(label) || label === '项目') {
        return 232
      }
      let width = this.textWidth(label)
      const sample = rows && rows.length ? rows : this.rows
      const limit = Math.min(sample.length, 80)
      for (let i = 0; i < limit; i++) {
        const shown = this.formatCell(sample[i], { property: column }, sample[i]?.[column])
        if (shown) width = Math.max(width, this.textWidth(shown))
      }
      if (/物料号|料号|物料组描述|品类/.test(label)) {
        width = Math.max(width, 176)
      } else if (/价值|金额|总额|预算/.test(label)) {
        width = Math.max(width, 140)
      }
      return Math.min(200, Math.max(100, width))
    },
    textWidth(text) {
      let width = 28
      for (const ch of String(text || '')) {
        width += /[\u4e00-\u9fff]/.test(ch) ? 15 : 8
      }
      return width
    },
    rowCountText(count) {
      return count === 200 ? PREVIEW_LIMIT_HINT : `${count} 行`
    },
    summaryRowClass({ row }) {
      const level = Number(row?._level)
      const listLabel = String(row?.项目清单 || row?.['项目2-合并'] || '').trim()
      if (this.activeKey === 'analysisSummary' && listLabel === 'CD-其他') {
        return 'is-level-2'
      }
      if (level === 1) return 'is-level-1'
      if (level === 2 && this.hasRowChildren(row)) return 'is-level-2'
      const label = String(row?.产品组 || row?.项目清单 || '')
      return /汇总$/.test(label) && this.hasRowChildren(row) ? 'is-level-2' : ''
    },
    cellTitle(row, column) {
      return String(this.formatCell(row, { property: column }, row?.[column]) ?? '')
    },
    uniqueOptions(rows, field) {
      const seen = {}
      const values = []
      rows.forEach((row) => {
        const value = String(row[field] ?? '')
        if (value && !seen[value]) {
          seen[value] = true
          values.push(value)
        }
      })
      values.sort()
      return values
    },
    clearTableFilters() {
      this.tableFilters = {}
    },
    /** 纯数字单元格（费用明细列名不含「价值/物耗」等关键字，也需格式化） */
    isLikelyNumericValue(cellValue) {
      if (typeof cellValue === 'number') return Number.isFinite(cellValue)
      const s = String(cellValue ?? '').trim().replace(/,/g, '')
      if (!s) return false
      return /^-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?$/.test(s)
    },
    formatCell(row, column, cellValue) {
      if (cellValue === null || cellValue === undefined || cellValue === '') return ''
      const prop = column && column.property
      if (this.isPercentColumn(prop) && !Number.isNaN(Number(cellValue))) {
        const num = Number(cellValue)
        if (num === 0) return ''
        // 显示整数四舍五入：86.5% → 87%
        return `${Math.round(num * 100).toLocaleString('zh-CN')}%`
      }
      const numeric = this.isLikelyNumericValue(cellValue)
      if (this.isOutlineReport && numeric && !this.isPercentColumn(prop)) {
        const num = Number(String(cellValue).replace(/,/g, ''))
        if (num === 0) return ''
        return Math.round(num).toLocaleString('zh-CN')
      }
      if (this.isNumericColumn(prop) && numeric) {
        const num = Number(String(cellValue).replace(/,/g, ''))
        if (num === 0) return ''
        if (Math.abs(num - Math.round(num)) < 1e-9) {
          return Math.round(num).toLocaleString('zh-CN')
        }
        return num.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })
      }
      return cellValue
    },
    blockFilterOptions(block, field) {
      return (block.options && block.options[field]) || []
    },
    togglePivot(name) {
      this.openPivot = this.openPivot === name ? '' : name
    },
    hasRowChildren(row) {
      const id = row && row._id
      if (!id) return false
      return this.rows.some((item) => item._parent === id)
    },
    isRowCollapsedAway(row) {
      let parent = row && row._parent
      const seen = {}
      while (parent) {
        if (this.collapsedRowIds[parent]) return true
        if (seen[parent]) break
        seen[parent] = true
        const found = this.rows.find((item) => item._id === parent)
        parent = found ? found._parent : ''
      }
      return false
    },
    toggleRowOutline(row) {
      if (!row || !row._id) return
      this.collapsedRowIds = {
        ...this.collapsedRowIds,
        [row._id]: !this.collapsedRowIds[row._id]
      }
      this.rowOutlineLevel = 0
    },
    setRowOutlineLevel(level) {
      const collapsed = {}
      this.rows.forEach((row) => {
        if (!this.hasRowChildren(row)) return
        if (level <= 1) collapsed[row._id] = true
        else if (level === 2 && row._id !== 'non-coherent') collapsed[row._id] = true
      })
      this.collapsedRowIds = collapsed
      this.rowOutlineLevel = level
    },
    resetOutline() {
      const colState = {}
      this.columnGroups.forEach((group) => {
        colState[group.id] = !!group.defaultCollapsed
      })
      if (this.isOutlineReport) {
        colState.stock = true
        colState.wip = true
        colState.fee = true
        colState.consume = true
      }
      this.collapsedColGroups = colState
      if (this.isOutlineReport) this.setRowOutlineLevel(2)
      else {
        this.collapsedRowIds = {}
        this.rowOutlineLevel = 2
      }
    },
    toggleColGroup(id) {
      this.collapsedColGroups = {
        ...this.collapsedColGroups,
        [id]: !this.collapsedColGroups[id]
      }
    },
    blockFilteredRows(block) {
      return block.rows.filter((row) => block.filterFields.every((field) => {
        const selected = block.filters[field] || []
        return !selected.length || selected.includes(String(row[field] ?? ''))
      }))
    },
    clearBlockFilters(block) {
      block.filters = {}
    },
    clearFilters() {
      this.blocks.forEach((block) => this.clearBlockFilters(block))
    },
    async onTabChange() {
      this.clearFilters()
      await this.query()
    },
    async query() {
      return this.loadReport(false)
    },
    /** 清服务端分析缓存后重查（改项目清单产品组4 / 预算后用；日常点「查询」仍走缓存） */
    async queryRefresh() {
      return this.loadReport(true)
    },
    async loadReport(refresh) {
      if (!this.activeKey) return
      this.loading = true
      try {
        const res = await getReport(this.activeKey, this.versionNo, this.limit, refresh)
        const data = res.data?.data || {}
        this.columns = (data.columns || []).filter((column) => !this.isInternalColumn(column))
        this.rows = data.rows || []
        this.tableFilterFields = data.filterFields || []
        this.tableFilters = {}
        const optionMap = {}
        this.tableFilterFields.forEach((field) => {
          optionMap[field] = this.uniqueOptions(this.rows, field)
        })
        this.tableFilterOptionMap = optionMap
        this.blocks = (data.blocks || []).map((block) => {
          const columns = (block.columns || []).filter((column) => !this.isInternalColumn(column))
          const options = {}
          ;(block.filterFields || []).forEach((field) => {
            options[field] = this.uniqueOptions(block.rows || [], field)
          })
          return { ...block, filters: {}, columns, options }
        })
        this.openPivot = this.blocks[0]?.name || ''
        this.clearFilters()
        this.resetOutline()
        if (refresh) {
          ElMessage.success('已清缓存并重新加载')
        }
      } catch (e) {
        this.columns = []
        this.rows = []
        this.blocks = []
        this.tableFilterFields = []
        this.tableFilters = {}
        this.tableFilterOptionMap = {}
        this.openPivot = ''
        this.collapsedRowIds = {}
        this.collapsedColGroups = {}
        ElMessage.error(e.response?.data?.message || e.message || '查询失败')
      } finally {
        this.loading = false
      }
    },
    async exportCurrent() {
      try {
        const res = await exportReport(this.activeKey, this.versionNo, this.limit)
        const url = URL.createObjectURL(res.data)
        const link = document.createElement('a')
        link.href = url
        link.download = `${this.currentLabel}.xlsx`
        link.click()
        URL.revokeObjectURL(url)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '导出失败')
      }
    },
    async exportAll() {
      this.exporting = true
      try {
        const res = await exportAllReports(this.versionNo)
        const url = URL.createObjectURL(res.data)
        const link = document.createElement('a')
        link.href = url
        link.download = '项目价值分析查询结果.xlsx'
        link.click()
        URL.revokeObjectURL(url)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '导出全部报表失败')
      } finally {
        this.exporting = false
      }
    }
  }
}
</script>

<style scoped>
.report-page {
  min-height: 100vh;
  width: 100%;
  padding: 20px 24px 28px;
  background: #eef2f6;
  overflow-x: auto;
  --el-table-header-bg-color: #1f4e79;
  --el-table-header-text-color: #fff;
  --el-table-row-hover-bg-color: #e8f0f8;
  --el-table-border-color: #c5d0dc;
}
.report-shell { max-width: 1680px; margin: 0 auto; }
.report-header {
  display: flex;
  justify-content: space-between;
  gap: 20px;
  align-items: flex-end;
  padding: 4px 2px 16px;
}
.title-block h1 {
  margin: 0;
  color: #1b3c6b;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: 0.2px;
}
.title-block p {
  margin: 6px 0 0;
  color: #5b6b7c;
  font-size: 13px;
}
.toolbar { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; }
.version-field {
  display: flex;
  align-items: center;
  gap: 8px;
  color: #3d4d5c;
  font-size: 13px;
}
.version-field .el-input,
.version-field .el-select { width: 168px; }
.report-tabs { margin-bottom: 12px; }
.report-tabs :deep(.el-tabs__item) {
  font-size: 13px;
  height: 40px;
  line-height: 40px;
}
.report-tabs :deep(.el-tabs__item.is-active) {
  font-weight: 600;
  color: #1f4e79;
}
.report-tabs :deep(.el-tabs__active-bar) { background: #1f4e79; }
.result-panel {
  padding: 16px 16px 8px;
  background: #fff;
  border: 1px solid #d5dee8;
  border-radius: 8px;
  overflow-x: auto;
  overflow-y: visible;
}
.pivot-block {
  margin-bottom: 28px;
  padding-bottom: 20px;
  border-bottom: 1px solid #e4ebf2;
}
.pivot-block:last-child { margin-bottom: 0; border-bottom: 0; padding-bottom: 8px; }
.pivot-toggle {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
  margin: 0 0 10px;
  padding: 0;
  border: 0;
  background: transparent;
  color: #1b3c6b;
  font-size: 16px;
  font-weight: 700;
  text-align: left;
  cursor: pointer;
}
.pivot-meta {
  color: #5b6b7c;
  font-size: 12px;
  font-weight: 400;
  max-width: 72%;
  line-height: 1.45;
  text-align: right;
}
.pivot-block h2,
.result-head h2 {
  margin: 0 0 10px;
  color: #1b3c6b;
  font-size: 16px;
  font-weight: 700;
}
.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  margin-bottom: 12px;
  padding: 10px 12px;
  background: #f4f7fb;
  border: 1px solid #e4ebf2;
  border-radius: 6px;
}
.filter-title { color: #1b3c6b; font-weight: 600; font-size: 13px; }
.filter-item { display: flex; align-items: center; gap: 6px; color: #5b6b7c; font-size: 13px; }
.filter-item .el-select { width: 180px; }
.result-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16px;
  margin-bottom: 10px;
  color: #5b6b7c;
  font-size: 13px;
}
.result-head > span {
  text-align: right;
  max-width: 62%;
  line-height: 1.5;
}
.report-page :deep(.el-table) {
  font-size: 13px;
  --el-table-header-bg-color: #1f4e79;
}
.report-page :deep(.el-table th.el-table__cell) {
  background: #1f4e79 !important;
  color: #fff !important;
  font-weight: 600;
  height: 38px;
  padding: 6px 10px;
}
.report-page :deep(.el-table th.el-table__cell.is-header-group),
.report-page :deep(.el-table th.el-table__cell.is-header-parent) {
  background: #1f4e79 !important;
  color: #fff !important;
}
.report-page :deep(.el-table th.el-table__cell.is-header-child) {
  background: #7ba3c9 !important;
  color: #fff !important;
  font-weight: 600;
}
.report-page :deep(.el-table th.el-table__cell.is-header-nested) {
  background: #4f81ad !important;
  color: #fff !important;
  font-weight: 700;
}
.report-page :deep(.el-table td.el-table__cell) {
  padding: 5px 10px;
  height: 32px;
  line-height: 22px;
}
.report-page :deep(.el-table td.el-table__cell.is-negative),
.report-page :deep(.el-table td.el-table__cell.is-negative .cell),
.report-page :deep(.el-table td.el-table__cell.is-negative .cell-clip) {
  color: #c00000 !important;
  font-weight: 600;
}
.report-page :deep(.el-table--striped .el-table__body tr.el-table__row--striped td.el-table__cell) {
  background: #f4f8fc;
}
.report-page :deep(.el-table .cell) {
  line-height: 22px;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.cell-clip {
  display: block;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.outline-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
  max-width: 100%;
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
  color: #fff;
  cursor: pointer;
}
.report-page :deep(.el-table th .outline-btn) {
  border-color: #c5d8eb;
  background: #fff;
  color: #1f4e79;
}
.report-page :deep(.el-table .is-level-1 td.el-table__cell) {
  font-size: 14px;
  font-weight: 700;
  color: #6b4e00 !important;
  background: #f0c040 !important;
}
.report-page :deep(.el-table .is-level-1 td.el-table__cell .outline-btn) {
  border-color: #c9a227;
  color: #6b4e00;
}
.report-page :deep(.el-table .is-level-2 td.el-table__cell) {
  font-size: 13px;
  font-weight: 600;
  color: #7a5b00 !important;
  background: #fff3c4 !important;
}
.report-page :deep(.el-table .is-level-2 td.el-table__cell .outline-btn) {
  border-color: #e0c56a;
  color: #7a5b00;
}
.report-page :deep(.el-table--striped .el-table__body tr.is-level-1 td.el-table__cell),
.report-page :deep(.el-table .is-level-1.el-table__row--striped td.el-table__cell),
.report-page :deep(.el-table .is-level-1:hover td.el-table__cell) {
  color: #6b4e00 !important;
  background: #f0c040 !important;
}
.report-page :deep(.el-table--striped .el-table__body tr.is-level-2 td.el-table__cell),
.report-page :deep(.el-table .is-level-2.el-table__row--striped td.el-table__cell),
.report-page :deep(.el-table .is-level-2:hover td.el-table__cell) {
  color: #7a5b00 !important;
  background: #fff3c4 !important;
}
.report-page :deep(.el-table .is-level-1 td.el-table__cell.is-negative),
.report-page :deep(.el-table .is-level-1 td.el-table__cell.is-negative .cell),
.report-page :deep(.el-table .is-level-1 td.el-table__cell.is-negative .cell-clip),
.report-page :deep(.el-table .is-level-2 td.el-table__cell.is-negative),
.report-page :deep(.el-table .is-level-2 td.el-table__cell.is-negative .cell),
.report-page :deep(.el-table .is-level-2 td.el-table__cell.is-negative .cell-clip) {
  color: #c00000 !important;
}
.report-page :deep(.el-table .is-summary td.el-table__cell) {
  font-weight: 700;
  background: #e8f0f8 !important;
}
@media (max-width: 900px) {
  .report-header { display: block; }
  .toolbar { margin-top: 12px; }
}
</style>
