<template>
  <MrpPageChrome :title="title" :desc="subtitle" crumb="需求与供给" :backend-ok="backendOk" :updated-at="updatedAt">
    <template #header-extra>
      <el-tag v-if="runNo" effect="plain" size="small" round>批次 {{ runNo }}</el-tag>
      <el-tag effect="plain" size="small" round type="info">{{ scopeLabel }}</el-tag>
    </template>
    <template #alert>
      <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable style="margin-bottom:12px" @close="lastError=''" />
    </template>
    <template #kpis>
      <div class="wb-stat"><span class="wb-stat__k">项目</span><span class="wb-stat__v">{{ projectCount }}<span class="wb-stat__suffix">个</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">成品需求日</span><span class="wb-stat__v">{{ sourceDayCount }}<span class="wb-stat__suffix">个</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">需求行</span><span class="wb-stat__v">{{ totalDemandRows }}<span class="wb-stat__suffix">行</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">BOM 细需求</span><span class="wb-stat__v">{{ totalBomRows }}<span class="wb-stat__suffix">行 · 按需加载</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">运算版本</span><span class="wb-stat__v wb-stat__v--sm">{{ currentVersion || '—' }}</span></div>
    </template>
    <template #filters>
      <div class="wb-filter__row" @keydown.enter="onSearch">
        <div class="wb-field wb-field--run">
          <label>运算批次</label>
          <el-select v-model="runNo" filterable placeholder="选择批次" style="flex:1;min-width:0" @change="onRunChange">
            <el-option v-for="r in runOptions" :key="r.run_no" :label="runLabel(r)" :value="r.run_no" />
          </el-select>
        </div>
        <div class="wb-field"><label>项目代码</label><el-input v-model="projectCode" clearable placeholder="模糊" style="width:140px" /></div>
        <div class="wb-field"><label>物料/制程端</label><el-input v-model="materialNo" clearable placeholder="模糊" style="width:170px" /></div>
        <span class="wb-filter__spacer" />
        <div class="wb-filter__actions">
          <el-button @click="onReset">重置</el-button>
          <el-button type="primary" :icon="SearchIcon" :loading="loading" @click="onSearch">查询</el-button>
          <el-button :loading="loading" @click="reload">刷新</el-button>
          <el-button type="primary" plain :loading="running" @click="triggerVisible=true">执行 MRP 运算</el-button>
        </div>
      </div>
    </template>
    <template #table-bar>
      <div class="wb-card__title"><h2>需求层级</h2><span class="wb-card__count">{{ treeRows.length }} 个项目</span></div>
      <div class="wb-card__tools">
        <el-radio-group v-model="viewMode" size="small">
          <el-radio-button label="matrix">日期横展</el-radio-button>
          <el-radio-button label="tree">明细树</el-radio-button>
        </el-radio-group>
        <el-pagination
          v-if="viewMode === 'matrix' && matrixDatePageCount > 1"
          v-model:current-page="matrixDatePage"
          :page-size="matrixDatePageSize"
          :total="matrixDates.length"
          layout="prev, pager, next"
          small
          background
          style="margin:0 4px"
        />
        <el-input v-model="tableKw" clearable placeholder="本页筛选" size="small" style="width:180px" :prefix-icon="SearchIcon" />
        <el-button size="small" @click="rulesVisible = true">规则说明</el-button>
        <el-button size="small" :icon="DownloadIcon" :disabled="!filteredRows.length" @click="onExport">导出 Excel</el-button>
      </div>
    </template>

    <div
      ref="tableWrap"
      class="demand-tree__table demand-tree__table--matrix"
      @mouseleave="onChainHoverLeave"
    >
      <el-table
        v-if="viewMode === 'matrix'"
        v-loading="loading"
        :data="matrixRows"
        :height="tableHeight"
        row-key="key"
        border
        stripe
        size="small"
        :indent="20"
        :tree-props="{children:'children'}"
        :row-class-name="rowClassName"
        class="demand-matrix"
        @row-click="onRowClick"
        @expand-change="onExpandChange"
      >
        <el-table-column label="层级 / 需求" width="300" align="left" fixed="left" class-name="demand-tree__name-col">
          <template #default="{row}">
            <span class="demand-tree__dot" :class="`is-${row.nodeType}`" />
            <span class="demand-tree__label" :class="`is-${row.nodeType}`">{{ row.label }}</span>
            <span v-if="row.sub" class="demand-tree__sub" :class="{ 'is-project': row.nodeType === 'project' }">{{ row.sub }}</span>
          </template>
        </el-table-column>
        <el-table-column label="需求来源" width="130" align="center" fixed="left">
          <template #default="{row}">{{ row.parent_material_no || '' }}</template>
        </el-table-column>
        <el-table-column label="厂区" width="100" align="center" fixed="left">
          <template #default="{row}">{{ rowPlantText(row) }}</template>
        </el-table-column>
        <el-table-column label="投产比例" width="96" align="center" fixed="left">
          <template #default="{row}">{{ rowShareText(row) }}</template>
        </el-table-column>
        <el-table-column label="BOM用量" width="88" align="center" fixed="left">
          <template #default="{row}">{{ rowBomUsageText(row) }}</template>
        </el-table-column>
        <el-table-column
          v-for="day in visibleMatrixDates"
          :key="day"
          width="94"
          align="center"
          class-name="demand-matrix__date-col"
        >
          <template #header>
            <span class="demand-matrix__date-head">{{ fmtDateHeader(day) }}</span>
          </template>
          <template #default="{row}">
            <span
              v-if="cellQty(row, day) != null"
              class="demand-matrix__cell"
              :class="{
                'is-clickable': row.nodeType !== 'bom-root' && row.nodeType !== 'bom-material' && (row._trace || row.cellTraces?.[day]?.length),
                'is-chain-node': isChainPathCell(row, day),
                'is-chain-hover': isChainHoverCell(row, day),
                'is-chain-dim': chainHoverKey && !isChainPathCell(row, day)
              }"
              :style="cellSourceColorStyle(row, day)"
              :data-matrix-cell="matrixCellId(row.key, day)"
              @mouseenter="onChainCellEnter(row, day)"
              @click.stop="onCellClick(row, day)"
            >
              {{ fmtNum(cellQty(row, day)) }}
            </span>
            <span v-else class="demand-tree__muted">·</span>
          </template>
        </el-table-column>
      </el-table>
      <Teleport to="body">
        <svg
          v-if="viewMode === 'matrix' && chainLinkPaths.length"
          class="demand-chain-overlay-fixed"
          :width="chainOverlaySize.w"
          :height="chainOverlaySize.h"
          :style="chainOverlayFixedStyle"
        >
          <g>
            <path
              v-for="(d, i) in chainLinkPaths"
              :key="i"
              :d="d"
              class="demand-chain-stroke"
              fill="none"
              stroke-linecap="round"
              stroke-linejoin="round"
            />
          </g>
        </svg>
      </Teleport>
      <el-table
        v-if="viewMode !== 'matrix'"
        v-loading="loading"
        :data="treeRows"
        :height="tableHeight"
        row-key="key"
        border
        stripe
        size="small"
        :indent="20"
        :tree-props="{children:'children'}"
        :row-class-name="rowClassName"
        @row-click="onRowClick"
        @expand-change="onExpandChange"
      >
        <el-table-column label="层级 / 需求" min-width="300" align="left" fixed="left" class-name="demand-tree__name-col">
          <template #default="{row}">
            <span class="demand-tree__dot" :class="`is-${row.nodeType}`" />
            <span class="demand-tree__label" :class="`is-${row.nodeType}`">{{ row.label }}</span>
            <span v-if="row.sub" class="demand-tree__sub" :class="{ 'is-project': row.nodeType === 'project' }">{{ row.sub }}</span>
          </template>
        </el-table-column>
        <el-table-column label="需求日期" width="112" align="center">
          <template #default="{row}">{{ row.requirement_date || '—' }}</template>
        </el-table-column>
        <el-table-column label="数量" width="100" align="center">
          <template #default="{row}"><span class="demand-tree__num">{{ fmtNum(row.demand_qty) }}</span></template>
        </el-table-column>
        <el-table-column label="厂区" width="90" align="center"><template #default="{row}">{{ rowPlantText(row) }}</template></el-table-column>
        <el-table-column label="投产比例" width="96" align="center"><template #default="{row}">{{ rowShareText(row) }}</template></el-table-column>
        <el-table-column label="BOM用量" width="88" align="center"><template #default="{row}">{{ rowBomUsageText(row) }}</template></el-table-column>
        <el-table-column label="良率" width="82" align="center"><template #default="{row}">{{ fmtPct(row.yield_rate) }}</template></el-table-column>
        <el-table-column label="需求来源" min-width="190" align="center">
          <template #default="{row}">
            <template v-if="row.parent_material_no">
              {{ row.parent_material_no }}
              <span v-if="row.parent_date" class="demand-tree__muted"> · {{ row.parent_date }}</span>
              <span v-if="row.parent_qty != null" class="demand-tree__muted"> · {{ fmtNum(row.parent_qty) }}</span>
            </template>
          </template>
        </el-table-column>
        <el-table-column label="追溯" width="76" align="center" fixed="right">
          <template #default="{row}">
            <el-button v-if="row._trace" link type="primary" size="small" @click.stop="openTrace(row)">查看</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <template #footer>
      <el-pagination
        v-model:current-page="projectPage"
        v-model:page-size="projectPageSize"
        background
        small
        layout="total, prev, pager, next, sizes"
        :total="visibleProjectSummaries.length"
        :page-sizes="[10, 20, 50]"
        @current-change="onProjectPageChange"
        @size-change="onProjectPageSizeChange"
      />
    </template>

    <template #after>
      <el-dialog v-model="triggerVisible" title="执行 MRP 运算" width="480px" :close-on-click-modal="false">
        <el-form label-width="90px">
          <el-form-item label="运算版本"><el-select v-model="trigger.calcVersion" style="width:100%"><el-option v-for="v in calcVersions" :key="v" :label="v" :value="v" /></el-select></el-form-item>
          <el-form-item label="快照日"><el-date-picker v-model="trigger.snapshotDate" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
          <el-form-item label="计划起"><el-date-picker v-model="trigger.scopeStart" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
          <el-form-item label="计划止"><el-date-picker v-model="trigger.scopeEnd" type="date" value-format="YYYY-MM-DD" style="width:100%" /></el-form-item>
        </el-form>
        <template #footer><el-button @click="triggerVisible=false">取消</el-button><el-button type="primary" :loading="running" @click="onTrigger">开始运算</el-button></template>
      </el-dialog>

      <el-drawer v-model="traceVisible" title="需求来源追溯" size="1280px">
        <div v-if="traceRow" class="demand-trace">
          <p class="demand-trace__tip">{{ traceTip }}</p>
          <div v-if="traceCellDetail" class="demand-trace__detail">
            <span>当前单元格</span>
            <span>厂区 {{ traceCellDetail.plant || '—' }}</span>
            <span>投产比例 {{ traceCellDetail.share || '—' }}</span>
            <span>制程端 {{ traceCellDetail.material || '—' }}</span>
          </div>
          <el-table
            :data="traceMatrixRows"
            border
            size="small"
            :row-class-name="traceRowClassName"
            class="demand-trace__table demand-matrix"
          >
            <el-table-column label="层级 / 制程" width="220" align="center" fixed="left">
              <template #default="{row}">
                <span class="demand-tree__dot" :class="`is-${row.nodeType}`" />
                <span class="demand-tree__label" :class="`is-${row.nodeType}`">{{ row.label }}</span>
                <div v-if="row.sub" class="demand-trace__note">{{ row.sub }}</div>
              </template>
            </el-table-column>
            <el-table-column label="良率" width="82" align="center">
              <template #default="{row}">{{ row.yieldText || '—' }}</template>
            </el-table-column>
            <el-table-column label="制程周期" width="88" align="center">
              <template #default="{row}">{{ row.cycleText || '—' }}</template>
            </el-table-column>
            <el-table-column label="厂区" width="100" align="center">
              <template #default="{row}">{{ row.plantText || '—' }}</template>
            </el-table-column>
            <el-table-column label="投产比例" width="96" align="center">
              <template #default="{row}">{{ row.shareText || '—' }}</template>
            </el-table-column>
            <el-table-column
              v-for="day in traceMatrixDates"
              :key="day"
              width="94"
              align="center"
              class-name="demand-matrix__date-col"
            >
              <template #header>
                <span class="demand-matrix__date-head">{{ fmtDateHeader(day) }}</span>
              </template>
              <template #default="{row}">
                <span
                  v-if="traceCellQty(row, day) != null"
                  class="demand-matrix__cell"
                  :class="{ 'is-hit': traceHighlightDay === day, 'is-current-row': row.isCurrent }"
                  :style="traceCellSourceColorStyle(row, day)"
                  :title="traceCellSourceTitle(row, day)"
                >
                  {{ fmtNum(traceCellQty(row, day)) }}
                </span>
                <span v-else class="demand-tree__muted">·</span>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </el-drawer>
    </template>
    <MrpRulesDialog v-model="rulesVisible" />
  </MrpPageChrome>
</template>

<script>
import { Search, Download } from '@element-plus/icons-vue'
import { markRaw } from 'vue'
import MrpPageChrome from './MrpPageChrome.vue'
import MrpRulesDialog from './MrpRulesDialog.vue'
import { loadMcScope } from '../pvaShared/mc'
import { fetchMrpDemandBom, fetchMrpDemandProjects, fetchMrpDemandRough, fetchMrpMeta, fetchMrpRuns, readMrpError, runMrp } from './mrpApi'
import { exportMrpExcel, formatMrpClock, formatMrpNum } from './mrpErpUtils'

const EXPORT_COLUMNS = [
  { prop: 'demand_no', label: '需求号' }, { prop: 'project_code', label: '项目' },
  { prop: 'source_date', label: '成品需求日' }, { prop: 'source_metric', label: '最上层来源' },
  { prop: 'source_qty', label: '成品需求数量' }, { prop: 'level', label: '层级' },
  { prop: 'process_stage', label: '大制程' }, { prop: 'material_no', label: '物料/制程端' },
  { prop: 'process_plant', label: '厂区' }, { prop: 'cycle_weeks', label: '周期(周)' },
  { prop: 'plant_share', label: '投产比例' }, { prop: 'yield_rate', label: '良率' },
  { prop: 'parent_material_no', label: '需求来源' }, { prop: 'parent_date', label: '父阶需求日期' },
  { prop: 'parent_qty', label: '父阶需求数量' }, { prop: 'requirement_date', label: '需求日期' },
  { prop: 'demand_qty', label: '需求数量' }, { prop: 'demand_type', label: '类型' }
]

/** 成品需求日：步长 11 跳槽；SEQ 按「相邻成品日」实际看到的顺序排色，避免紫贴紫 */
const SOURCE_DATE_PALETTE_SIZE = 20
const SOURCE_DATE_PALETTE_STEP = 11
const SOURCE_DATE_WALK_SLOTS = [0, 11, 2, 13, 4, 15, 6, 17, 8, 19, 10, 1, 12, 3, 14, 5, 16, 7, 18, 9]
const SOURCE_DATE_SEQ = [
  [217, 78, 54], [24, 90, 50], [168, 68, 40], [48, 86, 48], [342, 76, 54],
  [132, 58, 42], [199, 78, 46], [8, 82, 50], [275, 62, 52], [32, 88, 56],
  [205, 72, 58], [98, 48, 44], [295, 68, 50], [172, 62, 40], [14, 80, 52],
  [54, 85, 50], [248, 55, 48], [118, 52, 42], [308, 70, 54], [184, 70, 44]
]
/** 与粗需求 source_metric 一致，如「销售预测（5000）」→ 5000 */
const SALES_FORECAST_PLANT_RE = /^销售预测\s*[（(]([^)）]+)[)）]/
const SOURCE_DATE_PALETTE = (() => {
  const pal = new Array(SOURCE_DATE_PALETTE_SIZE)
  SOURCE_DATE_WALK_SLOTS.forEach((slot, k) => { pal[slot] = SOURCE_DATE_SEQ[k] })
  return pal
})()

export default {
  name: 'MrpDemandTree',
  components: { MrpPageChrome, MrpRulesDialog },
  props: {
    title: { type: String, default: '需求明细' },
    subtitle: { type: String, default: '计划输入与制程参数展开的粗需求' }
  },
  setup() { return { SearchIcon: markRaw(Search), DownloadIcon: markRaw(Download) } },
  data() {
    return {
      backendOk: false, scopeLabel: '加载中…', loading: false, running: false,
      lastError: '', runNo: '', runOptions: [], projectCode: '', materialNo: '',
      tableKw: '', rows: [], projectSummaries: [], loadedProjects: {}, loadingProjects: {},
      projectPage: 1, projectPageSize: 10,
      total: null, updatedAt: '', tableHeight: 520,
      viewMode: 'matrix',
      triggerVisible: false, rulesVisible: false, traceVisible: false, traceRow: null,
      bomLoaded: {}, bomLoading: {},
      matrixDatePage: 1, matrixDatePageSize: 26,
      traceHighlightDay: null, traceScopeSourceDate: null,
      chainPathKeys: [], chainSegments: [], chainHoverKey: '', chainLinkPaths: [],
      chainOverlaySize: { w: 0, h: 0 },
      chainOverlayBox: { left: 0, top: 0, width: 0, height: 0 },
      chainLeaveTimer: null,
      calcVersions: ['6+6 组合执行版', '光学投产-DP', '瓶颈分配-物料'],
      trigger: { calcVersion: '6+6 组合执行版', snapshotDate: '', scopeStart: '', scopeEnd: '' }
    }
  },
  computed: {
    currentVersion() { return this.runOptions.find((x) => x.run_no === this.runNo)?.calc_version || '' },
    visibleProjectSummaries() {
      const kw = this.projectCode.trim().toLowerCase()
      if (!kw) return this.projectSummaries
      return this.projectSummaries.filter((p) => String(p.project_code || '').toLowerCase().includes(kw))
    },
    pagedProjectSummaries() {
      const start = (this.projectPage - 1) * this.projectPageSize
      return this.visibleProjectSummaries.slice(start, start + this.projectPageSize)
    },
    projectCount() { return this.visibleProjectSummaries.length },
    sourceDayCount() {
      return this.visibleProjectSummaries.reduce((sum, p) => sum + Number(p.source_days || 0), 0)
    },
    totalDemandRows() {
      return this.visibleProjectSummaries.reduce((sum, p) => sum + Number(p.row_count || 0), 0)
    },
    totalBomRows() {
      return this.visibleProjectSummaries.reduce((sum, p) => sum + Number(p.bom_row_count || 0), 0)
    },
    loadedRows() {
      return Object.values(this.loadedProjects).flat()
    },
    filteredRows() {
      const rows = this.loadedRows
      const kw = this.tableKw.trim().toLowerCase()
      const mat = this.materialNo.trim().toLowerCase()
      if (!kw && !mat) return rows
      const match = (r) => {
        if (mat && !String(r.material_no || '').toLowerCase().includes(mat)) return false
        if (kw) {
          const blob = `${r.material_no}|${r.process_stage}|${r.project_code}|${r.source_metric}|${r.demand_no}`
          if (!blob.toLowerCase().includes(kw)) return false
        }
        return true
      }
      const keyOf = (r) => `${r.project_code}|${r.machine_model || ''}|${r.source_date || ''}`
      const matched = new Set(); const all = new Set()
      rows.forEach((r) => {
        if (!match(r)) return
        const k = keyOf(r); matched.add(k)
        if (r.level === 0) all.add(k)
      })
      return rows.filter((r) => {
        const k = keyOf(r)
        if (all.has(k)) return true
        if (!matched.has(k)) return false
        return r.level === 0 || match(r)
      })
    },
    treeRows() {
      return this.buildTreeRows()
    },
    matrixDates() {
      const days = new Set()
      this.filteredRows.forEach((r) => {
        if (r.requirement_date) days.add(r.requirement_date)
        if (r.level === 0 && r.source_date) days.add(r.source_date)
      })
      return Array.from(days).sort()
    },
    matrixDatePageCount() {
      return Math.max(1, Math.ceil(this.matrixDates.length / this.matrixDatePageSize))
    },
    /** 实际渲染的日期列：只渲染当前窗口，避免一次铺上百列 */
    visibleMatrixDates() {
      const all = this.matrixDates
      const size = this.matrixDatePageSize
      if (all.length <= size) return all
      const start = (this.matrixDatePage - 1) * size
      return all.slice(start, start + size)
    },
    matrixRows() {
      const built = this.toMatrixRows(this.treeRows)
      built.forEach((n) => this.decorateMatrixDisplay(n))
      return built
    },
    sourceDateList() {
      const days = new Set()
      this.filteredRows.forEach((r) => {
        if (r.source_date) days.add(r.source_date)
      })
      return Array.from(days).sort()
    },
    traceScopeRows() {
      const t = this.traceRow
      if (!t?.project_code) return []
      const all = this.loadedProjects[t.project_code] || []
      const sd = this.traceScopeSourceDate
      if (!sd) return all
      const cust = String(t.machine_model || '').trim()
      return all.filter((r) => {
        if (cust && String(r.machine_model || '').trim() !== cust) return false
        return r.source_date === sd || (r.level === 0 && (r.source_date || r.requirement_date) === sd)
      })
    },
    traceStageOrder() {
      const order = []
      const rows = this.traceScopeRows
      if (rows.some((r) => r.level === 0)) {
        const m = rows.find((r) => r.level === 0)
        order.push({
          key: 'finished',
          nodeType: 'finished',
          label: '成品需求',
          level: 0,
          sub: m?.source_metric || ''
        })
      }
      const seen = new Set()
      rows
        .filter((r) => r.level > 0)
        .sort((a, b) => Number(a.level) - Number(b.level) || String(a.process_stage).localeCompare(String(b.process_stage)))
        .forEach((r) => {
          const stage = r.process_stage || r.parent_material_no || '未命名制程'
          const key = `${r.level}|${stage}`
          if (seen.has(key)) return
          seen.add(key)
          order.push({
            key,
            nodeType: 'stage',
            label: stage,
            level: r.level,
            sub: `L${r.level}`
          })
        })
      return order
    },
    traceChainStages() {
      const t = this.traceRow
      if (!t) return []
      const order = this.traceStageOrder
      if (t.level === 0) return order.slice(0, 1)
      const stage = t.process_stage || t.parent_material_no || ''
      const level = Number(t.level)
      let cut = -1
      order.forEach((s, i) => {
        if (s.key !== 'finished' && s.label === stage && Number(s.level) === level) cut = i
      })
      if (cut < 0) {
        order.forEach((s, i) => {
          if (s.key !== 'finished' && s.label === stage) cut = i
        })
      }
      return cut >= 0 ? order.slice(0, cut + 1) : order
    },
    traceMatrixRows() {
      const rows = this.traceScopeRows
      const chain = this.traceChainStages
      const lastKey = chain[chain.length - 1]?.key
      return chain.map((seg) => {
        const segRows = seg.key === 'finished'
          ? rows.filter((r) => r.level === 0)
          : rows.filter((r) => r.level > 0 && `${r.level}|${r.process_stage || r.parent_material_no || '未命名制程'}` === seg.key)
        const cells = {}
        const cellSources = {}
        segRows.forEach((r) => {
          const day = seg.key === 'finished' ? (r.source_date || r.requirement_date) : r.requirement_date
          if (!day) return
          cells[day] = (cells[day] || 0) + Number(r.demand_qty || 0)
          if (r.source_date && !cellSources[day]) cellSources[day] = r.source_date
        })
        const yieldText = this.fmtStageParam(segRows, 'yield_rate', (v) => this.fmtPct(v))
        const cycleText = this.fmtStageParam(segRows, 'cycle_weeks', (v) => this.fmtWeeks(v))
        const plantText = this.fmtStageParam(segRows, 'process_plant', (v) => String(v || '').trim())
        const shareText = this.fmtStageParam(segRows, 'plant_share', (v) => this.fmtPct(v))
        return {
          ...seg,
          cells,
          cellSources,
          yieldText,
          cycleText,
          plantText,
          shareText,
          isCurrent: seg.key === lastKey
        }
      })
    },
    traceSourceDateList() {
      const days = new Set()
      this.traceScopeRows.forEach((r) => {
        if (r.source_date) days.add(r.source_date)
      })
      return Array.from(days).sort()
    },
    traceMatrixDates() {
      const days = new Set()
      this.traceMatrixRows.forEach((row) => {
        Object.keys(row.cells || {}).forEach((d) => days.add(d))
      })
      return Array.from(days).sort()
    },
    traceCellDetail() {
      const t = this.traceRow
      if (!t || !this.traceVisible) return null
      return {
        plant: String(t.process_plant || '').trim() || '—',
        share: this.fmtPct(t.plant_share),
        material: t.material_no || '—'
      }
    },
    chainOverlayFixedStyle() {
      const b = this.chainOverlayBox
      return {
        position: 'fixed',
        left: `${b.left}px`,
        top: `${b.top}px`,
        width: `${b.width}px`,
        height: `${b.height}px`,
        zIndex: 1,
        pointerEvents: 'none',
        overflow: 'hidden'
      }
    },
    traceTip() {
      const t = this.traceRow
      if (!t) return ''
      const n = this.traceChainStages.length
      const anchor = t.level === 0 ? '成品需求' : (t.process_stage || t.material_no || '当前制程')
      const scope = this.traceScopeSourceDate
        ? `成品需求日 ${this.traceScopeSourceDate} 这一条链路`
        : '本项目全部成品需求日'
      if (n <= 1) return `从 ${anchor} 展开：仅最上层一行，日期横向对照（${scope}）。`
      return `从 ${anchor} 向上追溯 ${n} 层（成品 → … → 当前），同一组日期列横向对照（${scope}）。`
    }
  },
  watch: {
    pagedProjectSummaries() {
      this.$nextTick(() => this.loadVisibleProjects())
    },
    viewMode() {
      this.clearChainHover()
      this.$nextTick(() => this.bindChainScroll())
    },
    matrixRows() {
      if (this.chainSegments.length) this.$nextTick(() => this.schedulePaintChainLinks())
    }
  },
  mounted() {
    this.init()
    window.addEventListener('resize', this.onChainResize)
    this.$nextTick(() => {
      this.measure()
      this.bindChainScroll()
    })
  },
  beforeUnmount() {
    window.removeEventListener('resize', this.onChainResize)
    this.unbindChainScroll()
    if (this.chainLeaveTimer) clearTimeout(this.chainLeaveTimer)
    if (this._chainEnterTimer) clearTimeout(this._chainEnterTimer)
    if (this._chainPaintRaf) cancelAnimationFrame(this._chainPaintRaf)
  },
  methods: {
    buildTreeRows() {
      return this.pagedProjectSummaries.map((p) => {
        const project = p.project_code
        const loaded = this.loadedProjects[project]
        let children
        let finished = null
        if (loaded) {
          const byCustomer = this.groupBy(
            loaded,
            (r) => String(r.machine_model || '').trim() || '（未分客户）'
          )
          children = Array.from(byCustomer.entries()).map(([cust, custRows]) => {
            const finishedRows = custRows.filter((r) => r.level === 0)
            const roughRows = custRows.filter((r) => r.demand_type !== 'BOM需求')
            const custChildren = []
            if (finishedRows.length) {
              custChildren.push(this.buildFinishedSummaryNode(finishedRows))
            }
            custChildren.push(...this.buildProjectChildren(roughRows))
            const bomNode = this.buildBomSectionNode(project, cust, [], p)
            if (bomNode) custChildren.push(bomNode)
            return {
              key: `customer|${project}|${cust}`,
              nodeType: 'customer',
              label: cust,
              sub: '',
              project_code: project,
              machine_model: cust,
              level: 0,
              children: custChildren
            }
          })
          if (children.length === 1 && children[0].children?.length) {
            const only = children[0]
            if (only.nodeType === 'customer' && only.label === '（未分客户）') {
              children = only.children
            }
          }
          if (byCustomer.size <= 1) {
            const allFinished = loaded.filter((r) => r.level === 0)
            if (allFinished.length) finished = this.buildFinishedSummaryNode(allFinished)
          }
        } else {
          children = [{
            key: `loading|${project}`,
            nodeType: 'loading',
            label: this.loadingProjects[project] ? '正在加载需求…' : '等待加载需求…',
            sub: '',
            _placeholder: true
          }]
        }
        return {
          key: `project|${project}`,
          nodeType: 'project',
          label: this.projectTitle(p),
          sub: project,
          project_code: project,
          source_metric: finished?.source_metric,
          level: 0,
          process_stage: '成品需求',
          cells: finished?.cells,
          cellTraces: finished?.cellTraces,
          _trace: finished?._trace,
          children
        }
      })
    },
    async init() {
      const scope = await loadMcScope().catch(() => null)
      if (scope) this.scopeLabel = scope.label
      this.initTriggerDates()
      try {
        const meta = await fetchMrpMeta()
        this.backendOk = true
        if (meta.calcVersions?.length) this.calcVersions = meta.calcVersions
        if (meta.defaultCalcVersion) this.trigger.calcVersion = meta.defaultCalcVersion
      } catch (e) { this.backendOk = false; this.lastError = readMrpError(e) }
      await this.loadRuns()
      if (this.runNo) await this.reload()
    },
    measure() {
      this.$nextTick(() => {
        const el = this.$refs.tableWrap
        if (!el) return
        const top = el.getBoundingClientRect().top
        this.tableHeight = Math.max(320, Math.round(window.innerHeight - top - 86))
      })
    },
    runLabel(r) { return `${r.run_no} · ${r.calc_version || ''} · ${r.status || ''}` },
    projectTitle(p) {
      const name = String(p?.project_name || '').trim()
      if (name) return name
      const model = String(p?.machine_model || '').trim()
      return model || String(p?.project_code || '').trim()
    },
    initTriggerDates() {
      const d = new Date(); const y = new Date(d); y.setDate(y.getDate() - 1)
      const day = d.getDay() || 7; d.setDate(d.getDate() - day + 1)
      const end = new Date(d); end.setMonth(end.getMonth() + 12)
      this.trigger.snapshotDate = y.toISOString().slice(0, 10)
      this.trigger.scopeStart = d.toISOString().slice(0, 10)
      this.trigger.scopeEnd = end.toISOString().slice(0, 10)
    },
    async loadRuns() {
      try {
        const data = await fetchMrpRuns(1, 50)
        this.runOptions = data.rows || []
        if (!this.runNo && data.latestRunNo) this.runNo = data.latestRunNo
      } catch (e) { this.lastError = readMrpError(e) }
    },
    onRunChange() { this.projectPage = 1; this.reload() },
    onSearch() { this.projectPage = 1; this.reload() },
    onReset() {
      this.projectCode = ''; this.materialNo = ''; this.tableKw = ''
      this.projectPage = 1; this.reload()
    },
    onProjectPageChange(page) { this.projectPage = page },
    onProjectPageSizeChange(size) { this.projectPageSize = size; this.projectPage = 1 },
    async reload() {
      if (!this.runNo) { this.lastError = '请先选择运算批次，或先执行一次 MRP 运算'; return }
      this.loading = true; this.lastError = ''
      try {
        const data = await fetchMrpDemandProjects({
          runNo: this.runNo,
          materialNo: this.materialNo || undefined
        })
        this.projectSummaries = data.rows || []
        this.loadedProjects = {}
        this.loadingProjects = {}
        this.bomLoaded = {}
        this.bomLoading = {}
        this.clearChainGraphCache()
        this.projectPage = 1
        this.matrixDatePage = 1
        this.updatedAt = formatMrpClock(); this.backendOk = true; this.measure()
        this.loading = false
        await this.$nextTick()
        this.loadVisibleProjects()
      } catch (e) {
        this.lastError = readMrpError(e)
        this.projectSummaries = []
        this.loading = false
      }
    },
    async loadVisibleProjects() {
      const codes = this.pagedProjectSummaries
        .map((p) => p.project_code)
        .filter(Boolean)
        .filter((code) => !this.loadedProjects[code] && !this.loadingProjects[code])
      if (!codes.length) return
      const batchSize = 2
      for (let i = 0; i < codes.length; i += batchSize) {
        const batch = codes.slice(i, i + batchSize)
        await Promise.all(batch.map((code) => this.loadProject(code)))
      }
    },
    async loadProject(project) {
      if (!project || this.loadedProjects[project] || this.loadingProjects[project]) return
      this.loadingProjects = { ...this.loadingProjects, [project]: true }
      try {
        const data = await fetchMrpDemandRough({ runNo: this.runNo, projectCode: project })
        this.loadedProjects = { ...this.loadedProjects, [project]: data.rows || [] }
        this.clearChainGraphCache(project)
        this.updatedAt = formatMrpClock()
      } catch (e) {
        this.lastError = readMrpError(e)
      } finally {
        const next = { ...this.loadingProjects }
        delete next[project]
        this.loadingProjects = next
      }
    },
    /** BOM 细需求：按客户 / 制程阶段懒加载，展开节点时才请求。 */
    async loadBomDemand(project, customer, stage) {
      const key = this.bomKey(project, customer, stage)
      if (this.bomLoading[key] || this.bomLoaded[key]) return
      this.bomLoading = { ...this.bomLoading, [key]: true }
      try {
        const data = await fetchMrpDemandBom({
          runNo: this.runNo,
          projectCode: project,
          machineModel: customer || undefined,
          processStage: stage || undefined,
          limit: 200
        })
        this.bomLoaded = { ...this.bomLoaded, [key]: data }
        this.updatedAt = formatMrpClock()
      } catch (e) {
        this.lastError = readMrpError(e)
      } finally {
        const next = { ...this.bomLoading }
        delete next[key]
        this.bomLoading = next
      }
    },
    bomKey(project, customer, stage) {
      return `${project}|${customer || ''}|${stage || ''}`
    },
    onBomNodeExpand(node, expanded) {
      if (!expanded || node.nodeType !== 'bom-root') return
      this.loadBomDemand(node.project_code, node.machine_model, node.process_stage)
    },
    onExpandChange(row, expanded) {
      const open = expanded === true || (Array.isArray(expanded) && expanded.includes(row))
      if (!open) {
        if (this.chainSegments.length) this.schedulePaintChainLinks()
        return
      }
      if (row.nodeType === 'project') this.loadProject(row.project_code)
      if (row.nodeType === 'bom-root') this.onBomNodeExpand(row, true)
      if (row.nodeType === 'stage' || row.nodeType === 'stage-leaf') {
        this.loadBomDemand(row.project_code, row.machine_model, row.process_stage)
      }
      if (this.chainSegments.length) this.schedulePaintChainLinks()
    },
    clearChainGraphCache(projectCode) {
      if (!this._chainGraphCache) return
      if (!projectCode) {
        this._chainGraphCache.clear()
        return
      }
      const prefix = `${this.runNo}|${projectCode}|`
      ;[...this._chainGraphCache.keys()].forEach((k) => {
        if (k.startsWith(prefix)) this._chainGraphCache.delete(k)
      })
    },
    decorateMatrixDisplay(node) {
      if (!node) return
      const fmtPlant = (v) => String(v || '').trim()
      const shareFrom = (n) => {
        const vals = new Set()
        const add = (v) => {
          if (v == null || v === '') return
          const t = this.fmtPct(v)
          if (t && t !== '—') vals.add(t)
        }
        add(n.plant_share)
        Object.values(n.cellTraces || {}).forEach((list) => {
          ;(list || []).forEach((r) => add(r.plant_share))
        })
        return [...vals].join(' / ') || ''
      }
      const plantFromSelf = (n) => {
        const vals = new Set()
        const add = (v) => {
          const t = fmtPlant(v)
          if (t) vals.add(t)
        }
        add(n.process_plant)
        Object.values(n.cellTraces || {}).forEach((list) => {
          ;(list || []).forEach((r) => add(r.process_plant))
        })
        return vals
      }
      if (node.nodeType === 'project') {
        const p = this.parseSalesForecastPlant(node.source_metric)
        node._plantText = p || ''
        node._shareText = p ? '100%' : ''
      } else if (node.nodeType === 'material' || node.nodeType === 'stage-leaf') {
        node._plantText = [...plantFromSelf(node)].join(' / ') || ''
        node._shareText = shareFrom(node)
      } else if (node.nodeType === 'stage') {
        const plants = plantFromSelf(node)
        ;(node.children || []).forEach((ch) => {
          plantFromSelf(ch).forEach((v) => plants.add(v))
        })
        node._plantText = [...plants].join(' / ') || ''
        const shares = new Set()
        const addShareNode = (n) => {
          const t = shareFrom(n)
          if (t) shares.add(t)
        }
        addShareNode(node)
        ;(node.children || []).forEach(addShareNode)
        node._shareText = [...shares].join(' / ') || ''
      }
      ;(node.children || []).forEach((ch) => this.decorateMatrixDisplay(ch))
    },
    normDay(v) {
      if (v == null || v === '') return ''
      const s = String(v).trim()
      return s.length >= 10 ? s.slice(0, 10) : s
    },
    cellDayKey(row, day) {
      const want = this.normDay(day)
      if (!row?.cells) return want
      if (row.cells[want] != null) return want
      const hit = Object.keys(row.cells).find((k) => this.normDay(k) === want)
      return hit || want
    },
    matrixCellId(rowKey, day) {
      return `${rowKey}@@${this.normDay(day)}`
    },
    parseMatrixCellId(id) {
      const i = String(id || '').lastIndexOf('@@')
      if (i < 0) return { rowKey: '', day: '' }
      return { rowKey: id.slice(0, i), day: id.slice(i + 2) }
    },
    projectMatrixRow(projectCode) {
      return (this.matrixRows || []).find(
        (r) => r.nodeType === 'project' && r.project_code === projectCode
      )
    },
    matrixRowPath(root, targetKey, acc = []) {
      if (!root) return null
      const next = [...acc, root]
      if (root.key === targetKey) return next
      for (const ch of root.children || []) {
        const found = this.matrixRowPath(ch, targetKey, next)
        if (found) return found
      }
      return null
    },
    primaryCellTrace(row, day) {
      const key = this.cellDayKey(row, day)
      const list = row?.cellTraces?.[key]
      if (list?.length) return list[0]
      const alt = Object.keys(row?.cellTraces || {}).find((k) => this.normDay(k) === this.normDay(day))
      const list2 = alt ? row.cellTraces[alt] : null
      return list2?.length ? list2[0] : null
    },
    chainRecordKey(r) {
      return r?.demand_no || [
        r?.project_code, r?.level, r?.process_stage,
        r?.material_no, r?.requirement_date, r?.process_plant
      ].join('|')
    },
    /** 制程端格子优先于大制程汇总（子节点先登记，避免 OB 等只锚在汇总行） */
    chainRecordLocator(root) {
      const loc = new Map()
      const walk = (node) => {
        if (!node) return
        ;(node.children || []).forEach(walk)
        Object.keys(node.cellTraces || {}).forEach((day) => {
          ;(node.cellTraces[day] || []).forEach((r) => {
            const k = this.chainRecordKey(r)
            if (!loc.has(k)) {
              loc.set(k, {
                rowKey: node.key,
                day: this.cellDayKey(node, day),
                nodeType: node.nodeType
              })
            }
          })
        })
      }
      walk(root)
      return loc
    },
    /** 矩阵树：每个有数量的格子都进链路（汇总行 + 制程端子行） */
    ingestMatrixChainPoints(node, sourceDate, addPoint, customer = '') {
      if (!node) return
      if (node.nodeType === 'bom-root' || node.nodeType === 'bom-material') return
      const sd = this.normDay(sourceDate)
      const wantCust = String(customer || '').trim()
      const custOk = (r) => !wantCust || String(r?.machine_model || '').trim() === wantCust
      Object.keys(node.cells || {}).forEach((day) => {
        if (node.cells[day] == null) return
        const dk = this.cellDayKey(node, day)
        const raw = node.cellTraces?.[dk] || node.cellTraces?.[day] || []
        const matched = raw.filter((r) => this.normDay(r.source_date) === sd && custOk(r))
        if (matched.length) {
          matched.forEach((r) => addPoint(node.key, dk, node.nodeType, r))
          return
        }
        if (
          node.nodeType === 'project'
          && node._trace
          && this.normDay(node._trace.source_date) === sd
          && custOk(node._trace)
        ) {
          addPoint(node.key, dk, node.nodeType, node._trace)
        }
      })
      ;(node.children || []).forEach((ch) =>
        this.ingestMatrixChainPoints(ch, sourceDate, addPoint, customer)
      )
    },
    chainAnchorOnDay(list, day) {
      const want = this.normDay(day)
      return (list || []).find((p) => this.normDay(p.day) === want) || null
    },
    chainNearestAnchor(list, day) {
      const want = this.normDay(day)
      let best = null
      let dist = Infinity
      ;(list || []).forEach((p) => {
        const d = Math.abs(
          (new Date(`${p.day}T00:00:00`).getTime() - new Date(`${want}T00:00:00`).getTime())
          / 86400000
        )
        if (Number.isFinite(d) && d < dist) {
          dist = d
          best = p
        }
      })
      return best
    },
    chainStageAnchors(list) {
      return (list || []).filter((p) => p.nodeType !== 'material')
    },
    timelineWalkStageMaterial(node, pointMap, addSegment) {
      if (!node) return
      const isStage = node.nodeType === 'stage' || node.nodeType === 'stage-leaf'
      let stagePts = []
      if (isStage) {
        pointMap.forEach((pt) => {
          if (pt.rowKey === node.key) stagePts.push(pt)
        })
        stagePts = this.chainStageAnchors(stagePts)
      }
      ;(node.children || []).forEach((child) => {
        if (child.nodeType === 'material' && stagePts.length) {
          pointMap.forEach((cpt) => {
            if (cpt.rowKey !== child.key) return
            const anchor = this.chainAnchorOnDay(stagePts, cpt.day)
              || this.chainNearestAnchor(stagePts, cpt.day)
            if (anchor) addSegment(anchor, cpt)
          })
        }
        this.timelineWalkStageMaterial(child, pointMap, addSegment)
      })
    },
    /**
     * 整条链路：成品 → Module → 大制程汇总 → 各制程端 → 再上一级大制程…
     * 制程端行先接到本阶大制程汇总，再沿 parent_material_no 往上游接，不跨层乱跳。
     */
    buildFullChain(root, sourceDate, customer = '') {
      const empty = { nodes: [], segments: [] }
      if (!root) return empty
      const sd = this.normDay(sourceDate)
      const wantCust = String(customer || '').trim()
      const records = (this.loadedProjects[root.project_code] || [])
        .filter((r) => {
          if (r.demand_type === 'BOM需求') return false
          if (this.normDay(r.source_date) !== sd) return false
          if (wantCust && String(r.machine_model || '').trim() !== wantCust) return false
          return true
        })
      if (!records.length) return empty

      const pointMap = new Map()
      const addPoint = (rowKey, day, nodeType, rec) => {
        const key = this.matrixCellId(rowKey, day)
        let pt = pointMap.get(key)
        if (!pt) {
          pt = { rowKey, day: this.normDay(day), nodeType, records: [] }
          pointMap.set(key, pt)
        }
        if (rec && !pt.records.some((x) => this.chainRecordKey(x) === this.chainRecordKey(rec))) {
          pt.records.push(rec)
        }
        return pt
      }
      this.ingestMatrixChainPoints(root, sd, addPoint, wantCust)

      const anchorByStageDay = new Map()
      const anchorsByStage = new Map()
      const anchorsByStagePart = new Map()
      pointMap.forEach((pt) => {
        if (pt.nodeType === 'material') return
        pt.records.forEach((r) => {
          const stage = r.process_stage || r.parent_material_no || '未命名制程'
          const sk = `${stage}@@${pt.day}`
          if (!anchorByStageDay.has(sk)) anchorByStageDay.set(sk, [])
          if (!anchorByStageDay.get(sk).includes(pt)) anchorByStageDay.get(sk).push(pt)
          if (!anchorsByStage.has(stage)) anchorsByStage.set(stage, [])
          if (!anchorsByStage.get(stage).includes(pt)) anchorsByStage.get(stage).push(pt)
          // 大制程 + 具体制程端：同阶有多颗料（OB/OE/Preform）时用它精确区分
          const pe = String(r.material_no || '').trim()
          if (pe && pe !== '成品需求') {
            const pk = `${stage}@@${pe}`
            if (!anchorsByStagePart.has(pk)) anchorsByStagePart.set(pk, [])
            if (!anchorsByStagePart.get(pk).includes(pt)) anchorsByStagePart.get(pk).push(pt)
          }
        })
      })

      const finishedAnchors = []
      pointMap.forEach((pt) => {
        if (pt.nodeType === 'project' || pt.nodeType === 'finished') finishedAnchors.push(pt)
      })

      const resolveParents = (pt) => {
        const parents = []
        if (pt.nodeType === 'material') {
          const stages = new Set(
            pt.records.map((r) => r.process_stage).filter(Boolean)
          )
          stages.forEach((stage) => {
            const anchors = this.chainStageAnchors(anchorsByStage.get(stage) || [])
            const near = this.chainNearestAnchor(anchors, pt.day)
            if (near && (near.rowKey !== pt.rowKey || near.day !== pt.day)) parents.push(near)
          })
          return parents
        }
        pt.records.forEach((r) => {
          const level = Number(r.level)
          if (level <= 0) return
          const pStage = r.parent_material_no || ''
          const pDay = this.normDay(r.parent_date)
          if (!pStage) return

          // 1) parent_material_no 是具体制程端料号 → 直接命中那一行，最精确
          let found = []
          anchorsByStagePart.forEach((pts, pk) => {
            const pe = pk.split('@@')[1]
            if (pe !== pStage) return
            pts.forEach((p) => {
              if (this.normDay(p.day) === pDay) found.push(p)
            })
          })

          // 2) parent_material_no 是大制程名（Module / BOSA / CB）：
          //    只认该大制程的**汇总行**，不落到同阶兄弟制程端（OB ↔ OE 歧义）
          if (!found.length) {
            const anchors = this.chainStageAnchors(anchorsByStage.get(pStage) || [])
            const exact = anchors.filter((p) => this.normDay(p.day) === pDay)
            if (exact.length) {
              found = exact
            } else {
              const near = this.chainNearestAnchor(anchors, pDay || pt.day)
              if (near) found = [near]
            }
          }

          if (!found.length && pStage === '成品需求') {
            const near = this.chainNearestAnchor(finishedAnchors, pDay || pt.day)
            if (near) found = [near]
          }

          // 同阶多颗制程端时，不把自己当自己的父
          if (found.length > 1) {
            found = found.filter((p) => p.rowKey !== pt.rowKey)
          }
          found.forEach((p) => {
            if (p.rowKey !== pt.rowKey || p.day !== pt.day) parents.push(p)
          })
        })
        return parents
      }

      const nodes = [...pointMap.values()].map((p) => ({ rowKey: p.rowKey, day: p.day }))
      const segSeen = new Set()
      const segments = []
      const addSegment = (parent, child) => {
        const key = `${parent.rowKey}@@${parent.day}>${child.rowKey}@@${child.day}`
        if (segSeen.has(key)) return
        segSeen.add(key)
        segments.push({
          from: { rowKey: parent.rowKey, day: parent.day },
          to: { rowKey: child.rowKey, day: child.day }
        })
      }
      pointMap.forEach((pt) => {
        resolveParents(pt).forEach((parent) => addSegment(parent, pt))
      })
      this.timelineWalkStageMaterial(root, pointMap, addSegment)
      return { nodes, segments }
    },
    buildFullChainCached(root, sd, customer = '') {
      if (!root?.project_code) return { nodes: [], segments: [] }
      if (!this._chainGraphCache) this._chainGraphCache = new Map()
      const key = `${this.runNo}|${root.project_code}|${sd}|${customer || ''}`
      let hit = this._chainGraphCache.get(key)
      if (!hit) {
        hit = this.buildFullChain(root, sd, customer)
        this._chainGraphCache.set(key, hit)
      }
      return hit
    },
    chainActiveSubset(hoverKey, segments) {
      if (!hoverKey || !segments?.length) {
        return { segments: [], nodeKeys: [] }
      }
      const up = new Map()
      const down = new Map()
      const list = []
      segments.forEach((seg) => {
        const fk = this.matrixCellId(seg.from.rowKey, seg.from.day)
        const tk = this.matrixCellId(seg.to.rowKey, seg.to.day)
        list.push({ fk, tk, seg })
        if (!up.has(tk)) up.set(tk, [])
        up.get(tk).push(fk)
        if (!down.has(fk)) down.set(fk, [])
        down.get(fk).push(tk)
      })
      const keys = new Set([hoverKey])
      const stack = [hoverKey]
      while (stack.length) {
        const k = stack.pop()
        ;(up.get(k) || []).forEach((p) => {
          if (!keys.has(p)) {
            keys.add(p)
            stack.push(p)
          }
        })
        ;(down.get(k) || []).forEach((c) => {
          if (!keys.has(c)) {
            keys.add(c)
            stack.push(c)
          }
        })
      }
      return {
        segments: list.filter(({ fk, tk }) => keys.has(fk) && keys.has(tk)).map((x) => x.seg),
        nodeKeys: keys
      }
    },
    setChainHighlight(nodeKeys, segments, hoverKey) {
      this.chainHoverKey = hoverKey
      this.chainSegments = segments
      this.chainPathKeys = [...nodeKeys]
      this._chainPathSet = nodeKeys instanceof Set ? nodeKeys : new Set(nodeKeys)
    },
    schedulePaintChainLinks() {
      if (this._chainPaintRaf) return
      this._chainPaintRaf = requestAnimationFrame(() => {
        this._chainPaintRaf = null
        this.paintChainLinks()
      })
    },
    onChainCellEnter(row, day) {
      if (this.cellQty(row, day) == null) return
      if (row.nodeType === 'bom-root' || row.nodeType === 'bom-material') return
      if (this.chainLeaveTimer) {
        clearTimeout(this.chainLeaveTimer)
        this.chainLeaveTimer = null
      }
      const dayKey = this.cellDayKey(row, day)
      const hoverKey = this.matrixCellId(row.key, dayKey)
      if (hoverKey === this.chainHoverKey && this.chainLinkPaths.length) return
      const sd = this.normDay(this.cellSourceDate(row, day))
      const root = this.projectMatrixRow(row.project_code)
      const customer = String(row.machine_model || '').trim()
      if (this._chainEnterTimer) clearTimeout(this._chainEnterTimer)
      this._chainEnterPending = { root, sd, hoverKey, customer }
      this._chainEnterTimer = setTimeout(() => {
        this._chainEnterTimer = null
        const pending = this._chainEnterPending
        if (!pending) return
        const full = this.buildFullChainCached(pending.root, pending.sd, pending.customer)
        const sub = this.chainActiveSubset(pending.hoverKey, full.segments)
        this.setChainHighlight(sub.nodeKeys, sub.segments, pending.hoverKey)
        this.schedulePaintChainLinks()
      }, 48)
    },
    onChainHoverLeave() {
      if (this.chainLeaveTimer) clearTimeout(this.chainLeaveTimer)
      this.chainLeaveTimer = setTimeout(() => this.clearChainHover(), 120)
    },
    clearChainHover() {
      if (this._chainEnterTimer) {
        clearTimeout(this._chainEnterTimer)
        this._chainEnterTimer = null
      }
      this._chainEnterPending = null
      this.chainPathKeys = []
      this.chainSegments = []
      this.chainHoverKey = ''
      this.chainLinkPaths = []
      this._chainPathSet = null
    },
    onChainResize() {
      this.measure()
      if (this.chainSegments.length) this.schedulePaintChainLinks()
    },
    bindChainScroll() {
      this.unbindChainScroll()
      const wrap = this.$refs.tableWrap
      if (!wrap) return
      const nodes = wrap.querySelectorAll(
        '.demand-matrix .el-scrollbar__wrap, .demand-matrix .el-table__body-wrapper'
      )
      this._chainScrollEls = [...nodes]
      this._onChainScroll = () => this.schedulePaintChainLinks()
      this._chainScrollEls.forEach((el) => {
        el.addEventListener('scroll', this._onChainScroll, { passive: true })
      })
    },
    unbindChainScroll() {
      ;(this._chainScrollEls || []).forEach((el) => {
        el.removeEventListener('scroll', this._onChainScroll)
      })
      this._chainScrollEls = null
    },
    cellRectPx(box, wrap, rowKey, day) {
      const id = this.matrixCellId(rowKey, day)
      const esc = typeof CSS !== 'undefined' && CSS.escape ? CSS.escape(id) : id.replace(/"/g, '\\"')
      const els = wrap.querySelectorAll(`[data-matrix-cell="${esc}"]`)
      let best = null
      let bestArea = 0
      els.forEach((el) => {
        const r = el.getBoundingClientRect()
        const area = r.width * r.height
        if (area > bestArea) {
          bestArea = area
          best = r
        }
      })
      if (!best) return null
      const left = best.left - box.left
      const top = best.top - box.top
      return {
        cx: left + best.width / 2,
        cy: top + best.height / 2,
        top,
        bottom: top + best.height,
        left,
        right: left + best.width
      }
    },
    /** 矩形边界上、朝目标方向的那一点（用于让线从框边出来，不穿框内数字） */
    rectEdgePoint(rect, toward, gap = 1) {
      const dx = toward.x - rect.cx
      const dy = toward.y - rect.cy
      if (!dx && !dy) return { x: rect.cx, y: rect.cy }
      const hw = Math.max(1, (rect.right - rect.left) / 2)
      const hh = Math.max(1, (rect.bottom - rect.top) / 2)
      const tx = dx ? hw / Math.abs(dx) : Infinity
      const ty = dy ? hh / Math.abs(dy) : Infinity
      const t = Math.min(tx, ty)
      return {
        x: rect.cx + dx * t + (dx > 0 ? gap : dx < 0 ? -gap : 0),
        y: rect.cy + dy * t + (dy > 0 ? gap : dy < 0 ? -gap : 0)
      }
    },
    /**
     * 柔和 S 曲线：从父格底边中间出，平滑过渡到子格顶边中间。
     * 曲线只在行间空隙里弯，不压数字。
     */
    pairSegmentPathD(parentRect, childRect) {
      if (!parentRect || !childRect) return ''
      const parent = parentRect.cy <= childRect.cy ? parentRect : childRect
      const child = parentRect.cy <= childRect.cy ? childRect : parentRect
      const n = (v) => Math.round(v * 10) / 10
      const sx = parent.cx
      const sy = parent.bottom
      const ex = child.cx
      const ey = child.top
      const dy = ey - sy
      const dx = Math.abs(ex - sx)
      if (dx < 28 && dy > 0 && dy < 120) {
        const midY = sy + dy * 0.45
        return `M ${n(sx)} ${n(sy)} C ${n(sx)} ${n(midY)}, ${n(ex)} ${n(midY)}, ${n(ex)} ${n(ey)}`
      }
      if (dy <= 1) {
        const midX = (sx + ex) / 2
        return `M ${n(sx)} ${n(sy)} C ${n(sx)} ${n(sy + 12)}, ${n(ex)} ${n(ey - 12)}, ${n(ex)} ${n(ey)}`
      }
      // 在行间空隙内完成横向过渡：控制点取在空隙的 1/3 与 2/3 处
      const c1y = sy + dy * 0.34
      const c2y = ey - dy * 0.34
      return `M ${n(sx)} ${n(sy)} C ${n(sx)} ${n(c1y)}, ${n(ex)} ${n(c2y)}, ${n(ex)} ${n(ey)}`
    },
    paintChainLinks() {
      const wrap = this.$refs.tableWrap
      if (!wrap || !this.chainSegments.length) {
        this.chainLinkPaths = []
        return
      }
      const wr = wrap.getBoundingClientRect()
      const box = {
        left: wr.left,
        top: wr.top,
        width: Math.max(1, wr.width),
        height: Math.max(1, wr.height)
      }
      this.chainOverlayBox = box
      this.chainOverlaySize = {
        w: Math.ceil(box.width),
        h: Math.ceil(box.height)
      }
      const needed = new Set()
      this.chainSegments.forEach((seg) => {
        needed.add(this.matrixCellId(seg.from.rowKey, seg.from.day))
        needed.add(this.matrixCellId(seg.to.rowKey, seg.to.day))
      })
      const rectCache = new Map()
      wrap.querySelectorAll('[data-matrix-cell]').forEach((el) => {
        const id = el.getAttribute('data-matrix-cell')
        if (!id || !needed.has(id)) return
        const r = el.getBoundingClientRect()
        if (!r.width || !r.height) return
        const left = r.left - box.left
        const top = r.top - box.top
        rectCache.set(id, {
          cx: left + r.width / 2,
          cy: top + r.height / 2,
          top,
          bottom: top + r.height,
          left,
          right: left + r.width
        })
      })
      const segPaths = []
      this.chainSegments.forEach((seg) => {
        const from = rectCache.get(this.matrixCellId(seg.from.rowKey, seg.from.day))
        const to = rectCache.get(this.matrixCellId(seg.to.rowKey, seg.to.day))
        const d = this.pairSegmentPathD(from, to)
        if (d) segPaths.push(d)
      })
      this.chainLinkPaths = segPaths
    },
    isChainPathCell(row, day) {
      const set = this._chainPathSet
      if (!set?.size) return false
      return set.has(this.matrixCellId(row.key, this.cellDayKey(row, day)))
    },
    isChainHoverCell(row, day) {
      return this.chainHoverKey === this.matrixCellId(row.key, day)
    },
    async onTrigger() {
      this.running = true; this.lastError = ''
      try {
        const out = await runMrp({
          calcVersion: this.trigger.calcVersion, snapshotDate: this.trigger.snapshotDate,
          scopeStart: this.trigger.scopeStart, scopeEnd: this.trigger.scopeEnd, runType: '全量'
        })
        this.triggerVisible = false
        await this.loadRuns()
        if (out.runNo) this.runNo = out.runNo
        await this.reload()
      } catch (e) { this.lastError = readMrpError(e) } finally { this.running = false }
    },
    buildBomSectionNode(project, customer, rows, summary, stage) {
      const key = this.bomKey(project, customer, stage)
      const loaded = this.bomLoaded[key]
      const loading = !!this.bomLoading[key]
      const bomRowCount = Number(summary?.bom_row_count || 0)
      if (!loaded && !stage && !bomRowCount) return null
      const stageLabel = stage ? `${stage} BOM` : 'BOM 细需求'
      if (loaded) {
        const mats = loaded.materials || []
        const byMat = new Map()
        ;(loaded.rows || []).forEach((r) => {
          const k = r.material_no || ''
          if (!byMat.has(k)) byMat.set(k, [])
          byMat.get(k).push(r)
        })
        return {
          key: `bom|${key}`,
          nodeType: 'bom-root',
          label: stageLabel,
          sub: `${mats.length} 个料号（Top 200）· 无链路连线`,
          project_code: project,
          machine_model: customer,
          process_stage: stage,
          chainRoughOnly: true,
          bomLoaded: true,
          children: mats.map((m) => this.buildBomMaterialNode(
            m, byMat.get(m.material_no || '') || [], project, customer
          ))
        }
      }
      return {
        key: `bom|${key}`,
        nodeType: 'bom-root',
        label: stageLabel,
        sub: loading
          ? '正在加载…'
          : (stage
            ? '展开加载该阶段 BOM 料号（Top 200）'
            : `共 ${bomRowCount} 行 · 展开后加载（Top 200 料号）`),
        project_code: project,
        machine_model: customer,
        process_stage: stage,
        chainRoughOnly: true,
        bomLoaded: false,
        children: []
      }
    },
    /** 某制程阶段下的 BOM 料号：展开该阶就直接列出来，不再多套一层「Module BOM」。 */
    stageBomChildren(project, customer, stage) {
      const key = this.bomKey(project, customer, stage)
      const loaded = this.bomLoaded[key]
      const loading = !!this.bomLoading[key]
      if (!loaded) {
        return [{
          key: `bom-wait|${key}`,
          nodeType: 'loading',
          label: loading ? '正在加载该阶 BOM 料号…' : '展开后加载该阶 BOM 料号',
          sub: '',
          project_code: project,
          machine_model: customer,
          process_stage: stage,
          children: []
        }]
      }
      const mats = loaded.materials || []
      if (!mats.length) {
        return [{
          key: `bom-empty|${key}`,
          nodeType: 'loading',
          label: '该阶没有匹配到 BOM 料号',
          sub: '',
          children: []
        }]
      }
      const byMat = new Map()
      ;(loaded.rows || []).forEach((r) => {
        const k = r.material_no || ''
        if (!byMat.has(k)) byMat.set(k, [])
        byMat.get(k).push(r)
      })
      return mats.map((m) => this.buildBomMaterialNode(
        m, byMat.get(m.material_no || '') || [], project, customer, stage
      ))
    },
    buildBomMaterialNode(meta, rows, project, customer, stage) {
      const cells = {}
      const cellTraces = {}
      rows.forEach((r) => {
        const day = r.requirement_date
        if (!day) return
        const qty = Number(r.demand_qty || 0)
        cells[day] = (cells[day] || 0) + qty
        ;(cellTraces[day] ||= []).push({
          project_code: project,
          machine_model: customer,
          material_no: meta.material_no,
          process_stage: meta.process_stage,
          requirement_date: day,
          demand_qty: qty,
          demand_type: 'BOM需求'
        })
      })
      return {
        key: `bom-mat|${project}|${customer}|${stage || meta.process_stage || ''}|${meta.material_no}`,
        nodeType: 'bom-material',
        label: meta.material_no,
        sub: `${stage || meta.process_stage || ''} · 合计 ${this.fmtNum(meta.total_qty)}`,
        project_code: project,
        machine_model: customer,
        process_stage: stage || meta.process_stage,
        parent_material_no: meta.parent_material_no,
        bom_usage: meta.bom_usage,
        cells,
        cellTraces,
        children: []
      }
    },
    buildProjectChildren(rows) {
      const projectRows = (rows || []).filter((r) => r.demand_type !== 'BOM需求')
      const children = []
      const stages = this.groupBy(
        projectRows.filter((r) => r.level > 0),
        (r) => `${r.level}|${r.process_stage || r.parent_material_no || '未命名制程'}`
      )
      Array.from(stages.keys())
        .sort((a, b) => Number(a.split('|')[0]) - Number(b.split('|')[0]))
        .forEach((k) => {
          const stageRows = stages.get(k)
          const first = stageRows[0]
          children.push(this.buildStageSummaryNode(
            first.process_stage || first.parent_material_no || '未命名制程',
            stageRows
          ))
        })
      return children
    },
    buildFinishedSummaryNode(rows) {
      const first = rows[0]
      const cells = {}
      const cellTraces = {}
      rows.forEach((r) => {
        const day = r.source_date || r.requirement_date
        if (!day) return
        cells[day] = (cells[day] || 0) + Number(r.demand_qty || 0)
        ;(cellTraces[day] ||= []).push(r)
      })
      return {
        key: `finished|${first.project_code}|${first.machine_model || ''}`,
        nodeType: 'finished',
        label: '成品需求',
        sub: first.source_metric || '—',
        project_code: first.project_code,
        machine_model: first.machine_model,
        source_metric: first.source_metric,
        cells,
        cellTraces,
        _trace: first,
        children: []
      }
    },
    buildStageSummaryNode(stage, rows) {
      const first = rows[0]
      const byMaterial = this.groupBy(rows, (r) => r.material_no || '未命名')
      const materials = Array.from(byMaterial.keys()).sort()
      const hasNegCycle = rows.some((r) => Number(r.cycle_weeks) < 0)
      const stagePosRows = rows.filter((r) => Number(r.cycle_weeks) >= 0)
      const upstreamParent = (
        (stagePosRows.find((r) => r.parent_material_no) || stagePosRows[0] || first).parent_material_no
      )
      const base = {
        key: `stage|${first.project_code}|${first.machine_model || ''}|${first.level}|${stage}`,
        nodeType: 'stage',
        label: stage,
        sub: '',
        project_code: first.project_code,
        machine_model: first.machine_model,
        process_stage: stage,
        level: first.level,
        parent_material_no: upstreamParent,
        source_metric: first.source_metric,
        children: []
      }
      if (stagePosRows.length) {
        const stageLeaf = this.buildMaterialSummaryNode(stage, stagePosRows, stage)
        Object.assign(base, {
          cells: stageLeaf.cells,
          cellTraces: stageLeaf.cellTraces,
          _trace: stageLeaf._trace,
          yield_rate: stageLeaf.yield_rate,
          plant_share: stageLeaf.plant_share,
          process_plant: stageLeaf.process_plant
        })
      }
      const bomChildren = this.stageBomChildren(
        first.project_code, first.machine_model, stage
      )
      if (materials.length === 1 && !hasNegCycle) {
        const leaf = this.buildMaterialSummaryNode(materials[0], byMaterial.get(materials[0]), stage)
        return {
          ...base,
          ...leaf,
          key: base.key,
          nodeType: 'stage-leaf',
          label: materials[0] === stage ? stage : `${stage} / ${materials[0]}`,
          sub: '',
          children: bomChildren
        }
      }
      base.children = materials.map((m) => this.buildMaterialSummaryNode(m, byMaterial.get(m), stage))
      base.children.push(...bomChildren)
      return base
    },
    buildMaterialSummaryNode(material, rows, stage) {
      const first = rows[0]
      const cells = {}
      const cellTraces = {}
      rows.forEach((r) => {
        const day = r.requirement_date
        if (!day) return
        cells[day] = (cells[day] || 0) + Number(r.demand_qty || 0)
        ;(cellTraces[day] ||= []).push(r)
      })
      return {
        key: `material|${first.project_code}|${first.machine_model || ''}|${first.level}|${stage}|${material}`,
        nodeType: 'material',
        label: material,
        sub: `${Object.keys(cells).length} 个日期`,
        project_code: first.project_code,
        machine_model: first.machine_model,
        source_metric: first.source_metric,
        process_stage: stage,
        level: first.level,
        parent_material_no: first.parent_material_no,
        process_plant: first.process_plant,
        yield_rate: first.yield_rate,
        plant_share: first.plant_share,
        cells,
        cellTraces,
        _trace: first,
        children: []
      }
    },
    toMatrixRows(nodes) {
      return (nodes || []).map((node) => {
        const copy = { ...node, cells: { ...(node.cells || {}) } }
        if (!node.cells) {
          if (node.nodeType === 'finished') {
            const day = node.source_date || node.requirement_date
            if (day) copy.cells[day] = node.demand_qty
          } else if (node.nodeType === 'leaf' || node.nodeType === 'stage-leaf') {
            if (node.requirement_date) copy.cells[node.requirement_date] = node.demand_qty
          }
        }
        if (node.children?.length) copy.children = this.toMatrixRows(node.children)
        return copy
      })
    },
    cellQty(row, day) {
      if (!row?.cells) return null
      const key = this.cellDayKey(row, day)
      if (row.cells[key] == null) return null
      return row.cells[key]
    },
    onCellClick(row, day) {
      if (this.cellQty(row, day) == null) return
      const traces = row.cellTraces?.[day]
      const pick = (list) => {
        if (!list?.length) return null
        const withPlant = list.find((r) => String(r.process_plant || '').trim())
        return withPlant || list[0]
      }
      if (traces?.length) {
        this.openTrace(pick(traces), day)
      } else if (row._trace) {
        this.openTrace(row._trace, day)
      }
    },
    fmtDateHeader(day) {
      const [y, m, d] = String(day || '').split('-')
      if (!y || !m || !d) return day
      return `${y}/${Number(m)}/${Number(d)}`
    },
    sourceDateStyleIndex(sourceDate, list) {
      if (!sourceDate) return -1
      return (list || this.sourceDateList).indexOf(sourceDate)
    },
    sourceDateColorStyle(sourceDate, list) {
      const idx = this.sourceDateStyleIndex(sourceDate, list)
      if (idx < 0) return null
      const slot = (idx * SOURCE_DATE_PALETTE_STEP) % SOURCE_DATE_PALETTE_SIZE
      const lap = Math.floor(idx / SOURCE_DATE_PALETTE_SIZE)
      const [hue, satBase, lightBase] = SOURCE_DATE_PALETTE[slot]
      const satBar = Math.min(88, satBase + (lap ? 5 : 0))
      const lightBar = lap > 0 ? Math.max(38, lightBase - 12) : lightBase
      const lightFill = 94 - lap * 4
      return {
        backgroundColor: `hsla(${hue}, 42%, ${lightFill}%, 0.96)`,
        borderLeft: `3px solid hsla(${hue}, ${satBar}%, ${lightBar}%, 0.88)`,
        borderTop: `1px solid hsla(${hue}, 32%, 78%, 0.35)`,
        borderRight: `1px solid hsla(${hue}, 32%, 78%, 0.35)`,
        borderBottom: `1px solid hsla(${hue}, 32%, 78%, 0.35)`,
        color: '#152535',
        boxShadow: '0 1px 2px rgba(18, 42, 68, 0.04)'
      }
    },
    traceCellSourceDate(row, day) {
      return row.cellSources?.[day] || this.traceScopeSourceDate || null
    },
    traceCellSourceTitle(row, day) {
      const sd = this.traceCellSourceDate(row, day)
      if (!sd) return ''
      return `成品需求日 ${sd}`
    },
    cellSourceDate(row, day) {
      const key = this.cellDayKey(row, day)
      const traces = row.cellTraces?.[key] || row.cellTraces?.[day]
      if (traces?.length) return traces[0].source_date || null
      if (row.nodeType === 'project' && this.cellQty(row, day) != null) return this.normDay(day)
      return null
    },
    cellSourceColorStyle(row, day) {
      if (this.cellQty(row, day) == null) return undefined
      return this.sourceDateColorStyle(this.cellSourceDate(row, day)) || undefined
    },
    traceCellSourceColorStyle(row, day) {
      if (this.traceCellQty(row, day) == null) return undefined
      const sd = row.cellSources?.[day] || this.traceScopeSourceDate
      return this.sourceDateColorStyle(sd, this.traceSourceDateList) || undefined
    },
    groupBy(rows, keyFn) {
      const map = new Map()
      ;(rows || []).forEach((r) => { const k = keyFn(r); if (!map.has(k)) map.set(k, []); map.get(k).push(r) })
      return map
    },
    traceCellQty(row, day) {
      if (!row?.cells || row.cells[day] == null) return null
      return row.cells[day]
    },
    fmtStageParam(segRows, field, fmt) {
      const vals = [...new Set((segRows || []).map((r) => fmt(r[field])).filter((v) => v && v !== '—'))]
      return vals.join(' / ') || '—'
    },
    parseSalesForecastPlant(sourceMetric) {
      const m = SALES_FORECAST_PLANT_RE.exec(String(sourceMetric || '').trim())
      return m ? m[1].trim() : ''
    },
    rowPlantText(row) {
      if (row?._plantText != null) return row._plantText === '—' ? '' : row._plantText
      if (row?.nodeType === 'project') {
        return this.parseSalesForecastPlant(row.source_metric) || ''
      }
      return String(row?.process_plant || '').trim()
    },
    rowShareText(row) {
      if (row?._shareText != null) return row._shareText === '—' ? '' : row._shareText
      if (row?.nodeType === 'project' && this.parseSalesForecastPlant(row.source_metric)) {
        return '100%'
      }
      const text = this.fmtPct(row?.plant_share)
      return text === '—' ? '' : text
    },
    rowBomUsageText(row) {
      if (row?.nodeType !== 'bom-material') return ''
      if (row.bom_usage == null || row.bom_usage === '') return ''
      const text = this.fmtNum(row.bom_usage)
      return text === '—' ? '' : text
    },
    traceRowClassName({ row }) {
      const base = `demand-trace__row is-${row.nodeType || 'stage'}`
      return row.isCurrent ? `${base} is-current` : base
    },
    rowClassName({ row }) { return `demand-row-${row.nodeType || 'leaf'}` },
    onRowClick(row) {
      if (row.nodeType === 'stage' || row.nodeType === 'stage-leaf') {
        this.loadBomDemand(row.project_code, row.machine_model, row.process_stage)
      }
      if (row.nodeType === 'bom-material') return
      if (row._trace) this.openTrace(row._trace)
    },
    openTrace(record, highlightDay) {
      const t = record?._trace || record
      if (!t) return
      this.traceRow = t
      this.traceHighlightDay = highlightDay || null
      const sd = t.source_date || null
      this.traceScopeSourceDate = (highlightDay && sd) ? sd : null
      this.traceVisible = true
    },
    fmtNum(v) { return v == null || v === '' ? '—' : formatMrpNum(v) },
    fmtPct(v) {
      if (v == null || v === '') return '—'
      const n = Number(v)
      return Number.isFinite(n) ? `${(n * 100).toFixed(2).replace(/\.00$/, '')}%` : '—'
    },
    fmtWeeks(v) {
      if (v == null || v === '') return '—'
      return `${v} 周`
    },
    onExport() {
      if (this.viewMode !== 'matrix') {
        exportMrpExcel(`MRP需求明细_${this.runNo || 'batch'}.xlsx`, this.filteredRows, EXPORT_COLUMNS, 'MRP需求明细')
        return
      }
      const cols = [
        { prop: 'path', label: '层级/需求' },
        { prop: 'bom_usage', label: 'BOM用量' },
        ...this.visibleMatrixDates.map((d) => ({ prop: `d_${d}`, label: this.fmtDateHeader(d) }))
      ]
      const flat = []
      const walk = (nodes, depth) => {
        ;(nodes || []).forEach((n) => {
          const row = {
            path: `${'　'.repeat(depth)}${n.label}`,
            bom_usage: n.nodeType === 'bom-material' ? (n.bom_usage ?? '') : ''
          }
          this.visibleMatrixDates.forEach((d) => { row[`d_${d}`] = this.cellQty(n, d) ?? '' })
          flat.push(row)
          if (n.children?.length) walk(n.children, depth + 1)
        })
      }
      walk(this.matrixRows, 0)
      exportMrpExcel(`MRP需求明细_日期横展_${this.runNo || 'batch'}.xlsx`, flat, cols, 'MRP需求明细')
    }
  }
}
</script>

<style scoped>
/* 页面基底：浅灰蓝工作台 + 柔和光晕 */
:deep(.mrp-wb) {
  min-height: 100vh;
  background:
    radial-gradient(900px 360px at 8% -8%, rgba(64, 126, 201, 0.12), transparent 62%),
    radial-gradient(760px 320px at 96% 0%, rgba(38, 166, 154, 0.09), transparent 58%),
    #f4f7fb;
}
:deep(.wb-head) { margin-bottom: 18px; }
:deep(.wb-head__title) {
  font-size: 27px;
  letter-spacing: -0.4px;
  color: #142a43;
}
:deep(.wb-head__desc) { color: #6c7d90; font-size: 13px; }
:deep(.wb-crumb) { color: #8292a5; letter-spacing: 0.3px; }
:deep(.wb-head .el-tag) {
  border: 1px solid rgba(46, 94, 148, 0.16);
  background: rgba(255, 255, 255, 0.72);
  color: #34526f;
  backdrop-filter: blur(8px);
}

/* 筛选与 KPI 卡片 */
:deep(.wb-panel) {
  padding: 0;
  border: 0;
  background: transparent;
  box-shadow: none;
}
:deep(.wb-filter) {
  padding: 16px 18px;
  border: 1px solid #e5ebf3;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.9);
  box-shadow: 0 8px 26px rgba(30, 55, 85, 0.05);
  backdrop-filter: blur(10px);
}
:deep(.wb-filter__row) { gap: 12px; flex-wrap: wrap; }
:deep(.wb-field label) { color: #6c7d90; font-weight: 600; font-size: 12px; }
:deep(.wb-filter .el-input__wrapper),
:deep(.wb-filter .el-select__wrapper) {
  border-radius: 9px;
  box-shadow: 0 0 0 1px #dfe6ef inset;
  background: #fbfcfe;
}
:deep(.wb-filter .el-input__wrapper.is-focus),
:deep(.wb-filter .el-select__wrapper.is-focused) {
  box-shadow: 0 0 0 1px #4c84c4 inset, 0 0 0 3px rgba(76, 132, 196, 0.12);
}
:deep(.wb-stats) {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-top: 14px;
}
:deep(.wb-stat) {
  position: relative;
  overflow: hidden;
  padding: 17px 18px 15px;
  border: 1px solid #e6ecf3;
  border-radius: 15px;
  background: linear-gradient(145deg, #ffffff 0%, #f9fbfd 100%);
  box-shadow: 0 8px 24px rgba(30, 55, 85, 0.055);
}
:deep(.wb-stat::before) {
  content: '';
  position: absolute;
  inset: 0 auto 0 0;
  width: 4px;
  background: linear-gradient(180deg, #4c84c4, #6aa5df);
}
:deep(.wb-stat:nth-child(2)::before) { background: linear-gradient(180deg, #2a9d8f, #58b8aa); }
:deep(.wb-stat:nth-child(3)::before) { background: linear-gradient(180deg, #7c68b8, #a28bd6); }
:deep(.wb-stat:nth-child(4)::before) { background: linear-gradient(180deg, #d38a45, #e7ad72); }
:deep(.wb-stat__k) { color: #7a8a9b; font-size: 12px; letter-spacing: 0.4px; }
:deep(.wb-stat__v) { color: #18344f; font-size: 26px; font-weight: 700; letter-spacing: -0.4px; }
:deep(.wb-stat__v--sm) { font-size: 16px; letter-spacing: 0; }
:deep(.wb-stat__suffix) { color: #96a4b3; font-size: 12px; font-weight: 500; margin-left: 5px; }

/* 主表格卡片 */
:deep(.wb-card) {
  border: 1px solid #e3eaf2;
  border-radius: 17px;
  background: #fff;
  box-shadow: 0 14px 38px rgba(30, 55, 85, 0.07);
  overflow: hidden;
}
:deep(.wb-card__bar) { padding: 15px 18px; border-bottom: 1px solid #edf1f6; }
:deep(.wb-card__title h2) { color: #17334f; font-size: 16px; letter-spacing: 0.2px; }
:deep(.wb-card__count) { color: #8a99a9; }
:deep(.wb-card__foot) { border-top: 1px solid #edf1f6; background: #fbfcfe; }
:deep(.wb-card__foot-hint) { color: #8493a3; }

.demand-tree__table { width: 100%; height: 100%; min-height: 0; }
:deep(.demand-tree__table .el-table) {
  --el-table-border-color: #edf1f6;
  --el-table-header-bg-color: #203b59;
  color: #2b3f52;
  font-size: 13px;
}
:deep(.demand-tree__table .el-table__header-wrapper th.el-table__cell) {
  background: linear-gradient(180deg, #274765 0%, #1f3a56 100%);
  color: #f3f7fc;
  font-weight: 600;
  height: 44px;
  border-bottom: 0;
}
:deep(.demand-tree__table .el-table__header-wrapper th .cell) { color: #f3f7fc; text-align: center; }
:deep(.demand-tree__table .el-table__body td.el-table__cell .cell) { text-align: center; }
:deep(.demand-tree__table .el-table__header-wrapper th.demand-tree__name-col .cell),
:deep(.demand-tree__table .el-table__body td.demand-tree__name-col .cell) { text-align: left; }
:deep(.demand-trace__table .el-table__header-wrapper th .cell),
:deep(.demand-trace__table .el-table__body td.el-table__cell .cell) { text-align: center; }
:deep(.demand-tree__table .el-table__body tr > td.el-table__cell) {
  padding: 9px 0;
  border-bottom-color: #f0f3f7;
  transition: background 0.16s ease;
}
:deep(.demand-tree__table .el-table__body tr:hover > td.el-table__cell) {
  background: #f3f8fd !important;
}
:deep(.demand-tree__table .el-table__row--level-0 > td.el-table__cell) { background: #f8fbff; }
:deep(.demand-row-project > td.el-table__cell) {
  background: linear-gradient(90deg, #eef5fc, #f7fbff) !important;
  font-weight: 600;
}
:deep(.demand-row-finished > td.el-table__cell) { background: #f7faff !important; }
:deep(.demand-row-stage > td.el-table__cell),
:deep(.demand-row-stage-leaf > td.el-table__cell) { background: #fcfdff !important; }
:deep(.demand-row-material > td.el-table__cell) { background: #fff !important; }
:deep(.demand-tree__table .el-table__expand-icon) { color: #5b7fa6; }
:deep(.demand-tree__table .el-table__placeholder) { width: 14px; }

.demand-tree__dot {
  display: inline-block;
  width: 8px;
  height: 8px;
  margin-right: 8px;
  border-radius: 50%;
  background: #a5b4c4;
  box-shadow: 0 0 0 3px rgba(165, 180, 196, 0.16);
  vertical-align: 1px;
}
.demand-tree__dot.is-project { background: #2e6da4; box-shadow: 0 0 0 3px rgba(46, 109, 164, 0.15); }
.demand-tree__dot.is-finished { background: #4f46a5; box-shadow: 0 0 0 3px rgba(79, 70, 165, 0.14); }
.demand-tree__dot.is-stage,
.demand-tree__dot.is-stage-leaf { background: #2a9d8f; box-shadow: 0 0 0 3px rgba(42, 157, 143, 0.14); }
.demand-tree__dot.is-material { background: #d38a45; box-shadow: 0 0 0 3px rgba(211, 138, 69, 0.14); }
.demand-tree__label { font-weight: 500; color: #2a3d50; }
.demand-tree__label.is-project { color: #153957; font-weight: 700; font-size: 13px; }
.demand-tree__sub.is-project { display: block; margin: 1px 0 0 18px; font-size: 11px; line-height: 1.2; text-align: left; }
.demand-tree__label.is-finished { color: #37327c; font-weight: 700; }
.demand-tree__label.is-stage,
.demand-tree__label.is-stage-leaf { color: #1e6f74; font-weight: 650; }
.demand-tree__sub { margin-left: 9px; color: #93a1b0; font-size: 12px; font-weight: 400; }
.demand-tree__muted { color: #93a1b0; font-size: 12px; }
.demand-tree__num { font-variant-numeric: tabular-nums; color: #173e60; font-weight: 650; }

/* 日期横展矩阵 */
:deep(.wb-card__tools) { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
:deep(.wb-card__tools .el-radio-button__inner) {
  border-color: #dbe4ef;
  color: #61758a;
  background: #fbfcfe;
  box-shadow: none;
}
:deep(.wb-card__tools .el-radio-button__original-radio:checked + .el-radio-button__inner) {
  background: linear-gradient(135deg, #3d79b8, #2f6298);
  border-color: #2f6298;
  color: #fff;
  box-shadow: 0 4px 12px rgba(47, 98, 152, 0.18);
}
:deep(.demand-matrix .el-table__header-wrapper th.el-table__cell) { white-space: nowrap; }
:deep(.demand-matrix .demand-matrix__date-col .cell) { font-size: 12px; font-weight: 600; }
.demand-matrix__date-head { display: block; white-space: nowrap; }
.demand-tree__table--matrix { position: relative; }
.demand-chain-overlay-fixed {
  display: block;
  overflow: visible;
}
.demand-chain-stroke {
  stroke: rgba(56, 132, 214, 0.62);
  stroke-width: 2;
}
.demand-matrix__cell {
  display: block;
  position: relative;
  z-index: 21;
  padding: 5px 9px;
  border-radius: 8px;
  border: 1px solid transparent;
  font-size: 12px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  text-align: center;
  line-height: 1.35;
  min-height: 26px;
  box-sizing: border-box;
  transition: opacity 0.18s ease, box-shadow 0.18s ease, transform 0.18s ease, filter 0.18s ease;
}
.demand-matrix__cell.is-clickable { cursor: pointer; }
.demand-matrix__cell.is-chain-dim { opacity: 0.42; filter: saturate(0.75); }
.demand-matrix__cell.is-chain-node {
  opacity: 1;
  z-index: 22;
  filter: saturate(1.05);
  box-shadow: 0 2px 8px rgba(18, 42, 68, 0.07);
}
.demand-matrix__cell.is-chain-hover {
  opacity: 1;
  z-index: 23;
  transform: translateY(-1px);
  box-shadow: 0 0 0 1px rgba(74, 143, 212, 0.5), 0 4px 16px rgba(47, 98, 152, 0.16);
}
.demand-matrix__cell.is-clickable:hover:not(.is-chain-dim) {
  filter: brightness(0.98);
  box-shadow: 0 2px 6px rgba(18, 42, 68, 0.06);
}
.demand-matrix__cell.is-hit { box-shadow: 0 0 0 2px #d4a017; }

/* 按钮 */
:deep(.wb-filter__actions .el-button--primary),
:deep(.wb-card__tools .el-button--primary) {
  border: 0;
  background: linear-gradient(135deg, #3d79b8, #2f6298);
  box-shadow: 0 5px 14px rgba(47, 98, 152, 0.2);
}
:deep(.wb-filter__actions .el-button--primary.is-plain) { background: #eef5fc; color: #2f6298; box-shadow: none; }

/* 追溯抽屉：按点击层级累加 + 日期横展 */
.demand-trace { padding: 2px 2px 20px; }
.demand-trace__tip { margin: 0 0 12px; color: #6c7d90; font-size: 13px; line-height: 1.5; }
.demand-trace__detail {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 18px;
  margin: 0 0 12px;
  padding: 10px 14px;
  border: 1px solid #e0e8f2;
  border-radius: 10px;
  background: #f7fafd;
  font-size: 13px;
  color: #2a4056;
}
.demand-trace__detail > span:first-child { font-weight: 650; color: #173e60; }
.demand-trace__note { margin: 4px 0 0 22px; color: #8b99a8; font-size: 12px; }
:deep(.demand-trace__table .el-table__header-wrapper th.el-table__cell) {
  background: #f2f6fb;
  color: #52687d;
  font-weight: 650;
  white-space: nowrap;
}
:deep(.demand-trace__table .el-table__cell .cell) { line-height: 1.45; }
:deep(.demand-trace__table .demand-trace__row.is-finished > td.el-table__cell) { background: #f7faff; }
:deep(.demand-trace__table .demand-trace__row.is-stage > td.el-table__cell) { background: #fcfdff; }
:deep(.demand-trace__table .demand-trace__row.is-current > td.el-table__cell) {
  background: #eef5fc !important;
  box-shadow: inset 0 0 0 1px rgba(47, 98, 152, 0.12);
}
.demand-matrix__cell.is-hit {
  background: #ffe9a8;
  color: #5a4200;
  font-weight: 700;
}

@media (max-width: 1100px) {
  :deep(.wb-stats) { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>