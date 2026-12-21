<template>
  <div class="mrp-wb" :class="{ 'is-fullscreen': fullscreen }">
    <div class="mrp-wb__inner">
      <!-- 页头 -->
      <header class="wb-head">
        <div class="wb-head__main">
          <h1 class="wb-head__title">MRP 需求查询</h1>
          <p class="wb-head__sub">查看物料的需求计划与缺口情况 · 数据来自所选运算批次的逐周扣减结果</p>
        </div>
        <div class="wb-head__meta">
          <div class="wb-meta-item">
            <span class="wb-meta-item__k">运算版本</span>
            <span class="wb-meta-item__v">{{ runInfo.calc_version || '—' }}</span>
          </div>
          <div class="wb-meta-item">
            <span class="wb-meta-item__k">计划期</span>
            <span class="wb-meta-item__v">{{ scopeText }}</span>
          </div>
          <div class="wb-meta-item">
            <span class="wb-meta-item__k">最近运算</span>
            <span class="wb-meta-item__v">{{ runTimeText }}</span>
          </div>
          <span class="wb-dot" :class="{ 'is-bad': !backendOk }">
            {{ backendOk ? '数据已更新' : '服务未连接' }}
          </span>
        </div>
      </header>

      <el-alert
        v-if="lastError"
        type="error"
        :title="lastError"
        show-icon
        closable
        style="margin-bottom: 12px"
        @close="lastError = ''"
      />

      <!-- 查询条 -->
      <section class="wb-filter" @keydown.enter="onSearch">
        <div class="wb-filter__row">
          <div class="wb-field wb-field--run">
            <label>运算批次</label>
            <el-select
              v-model="form.runNo"
              filterable
              placeholder="选择批次"
              style="flex: 1; min-width: 0"
              @change="onSearch"
            >
              <el-option
                v-for="r in runOptions"
                :key="r.run_no"
                :label="`${r.run_no} · ${r.calc_version || ''}`"
                :value="r.run_no"
              />
            </el-select>
          </div>
          <div class="wb-field wb-field--mat">
            <label>物料编码</label>
            <el-input v-model="form.materialNo" clearable placeholder="模糊匹配" style="flex: 1" />
          </div>
          <div class="wb-field wb-field--name">
            <label>物料名称</label>
            <el-input v-model="form.materialName" clearable placeholder="模糊匹配" style="flex: 1" />
          </div>
          <div class="wb-field wb-field--week">
            <label>需求周</label>
            <el-select v-model="form.weekFrom" clearable placeholder="起始" style="width: 124px">
              <el-option v-for="w in weekOptions" :key="w.key" :label="w.label" :value="w.key">
                <span>{{ w.label }}</span>
                <span style="float: right; color: #9aa4b2; font-size: 11px">{{ w.range }}</span>
              </el-option>
            </el-select>
            <span class="wb-tilde">~</span>
            <el-select v-model="form.weekTo" clearable placeholder="结束" style="width: 124px">
              <el-option v-for="w in weekOptions" :key="w.key" :label="w.label" :value="w.key">
                <span>{{ w.label }}</span>
                <span style="float: right; color: #9aa4b2; font-size: 11px">{{ w.range }}</span>
              </el-option>
            </el-select>
          </div>

          <span class="wb-filter__spacer" />

          <button type="button" class="wb-link" @click="advanced = !advanced">
            {{ advanced ? '收起' : '高级' }}
            <el-icon class="wb-link__icon" :class="{ 'is-open': advanced }"><ArrowDown /></el-icon>
          </button>
          <div class="wb-filter__actions">
            <el-button @click="onReset">重置</el-button>
            <el-button type="primary" :icon="SearchIcon" :loading="loading" @click="onSearch">
              查询
            </el-button>
          </div>
        </div>

        <div v-show="advanced" class="wb-filter__more">
          <div class="wb-field wb-field--sm">
            <label>工厂</label>
            <el-select v-model="form.plant" clearable placeholder="全部" style="flex: 1">
              <el-option v-for="p in plants" :key="p" :label="p" :value="p" />
            </el-select>
          </div>
          <div class="wb-field wb-field--sm">
            <label>物料类型</label>
            <el-select v-model="form.madeType" clearable placeholder="全部" style="flex: 1">
              <el-option label="厂内自制" value="是" />
              <el-option label="外购" value="否" />
            </el-select>
          </div>
          <div class="wb-field wb-field--sm">
            <label>项目代码</label>
            <el-input v-model="form.projectCode" clearable placeholder="模糊匹配" style="flex: 1" />
          </div>
          <el-checkbox v-model="form.gapOnly" label="仅看有缺口的物料" size="small" />
        </div>
      </section>

      <!-- 指标条 -->
      <section class="wb-stats">
        <div class="wb-stat">
          <span class="wb-stat__k">物料总数</span>
          <span class="wb-stat__v">{{ fmtInt(summary.materials) }}<span class="wb-stat__suffix">项</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">有需求物料</span>
          <span class="wb-stat__v">{{ fmtInt(summary.demandMaterials) }}<span class="wb-stat__suffix">项</span></span>
        </div>
        <div class="wb-stat wb-stat--danger">
          <span class="wb-stat__k">缺料物料</span>
          <span class="wb-stat__v">{{ fmtInt(summary.shortageMaterials) }}<span class="wb-stat__suffix">项</span></span>
        </div>
        <div class="wb-stat wb-stat--warn">
          <span class="wb-stat__k">例外物料</span>
          <span class="wb-stat__v">{{ fmtInt(summary.exceptionMaterials) }}<span class="wb-stat__suffix">项</span></span>
        </div>
        <div class="wb-stat">
          <span class="wb-stat__k">周桶范围</span>
          <span class="wb-stat__v wb-stat__v--sm">
            {{ weeks.length }}<span class="wb-stat__suffix">{{ weekRangeText }}</span>
          </span>
        </div>
      </section>

      <!-- 计划矩阵 -->
      <section class="wb-card">
        <div class="wb-card__bar">
          <div class="wb-card__title">
            <h2>MRP 需求明细</h2>
            <span class="wb-card__count">共 {{ fmtInt(total) }} 条记录</span>
          </div>
          <div class="wb-card__tools">
            <el-input
              v-model="quickKw"
              clearable
              placeholder="物料编码 / 名称"
              style="width: 170px"
              :prefix-icon="SearchIcon"
            />
            <el-dropdown trigger="click">
              <el-button :icon="SettingIcon" size="small">列设置</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <div class="wb-colset">
                    <el-checkbox-group v-model="visibleCols">
                      <el-checkbox v-for="c in optionalCols" :key="c.prop" :label="c.prop">
                        {{ c.label }}
                      </el-checkbox>
                    </el-checkbox-group>
                  </div>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
            <el-button
              :icon="DownloadIcon"
              size="small"
              :disabled="!flatRows.length"
              @click="onExport"
            >
              导出 Excel
            </el-button>
            <el-button :icon="FullScreenIcon" size="small" @click="fullscreen = !fullscreen" />
          </div>
        </div>

        <div ref="gridWrap" class="wb-card__body wb-grid">
          <el-table
            v-loading="loading"
            :data="tableRows"
            :height="tableHeight"
            row-key="material_no"
            :row-class-name="rowClass"
            :cell-class-name="cellClass"
            :tree-props="{ children: 'children' }"
            :indent="12"
            default-expand-all
            size="small"
            border
          >
            <el-table-column prop="level" label="层级" width="60" align="center" fixed="left">
              <template #default="{ row }">
                <span class="wb-level">{{ row.level || '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="material_no" label="物料编码" width="148" fixed="left">
              <template #default="{ row }">
                <span class="wb-mat" @click="openDetail(row)">{{ row.material_no }}</span>
              </template>
            </el-table-column>
            <el-table-column
              prop="description"
              label="物料名称"
              min-width="186"
              show-overflow-tooltip
              fixed="left"
            >
              <template #default="{ row }">{{ row.description || '—' }}</template>
            </el-table-column>
            <el-table-column
              v-if="colOn('typeLabel')"
              prop="typeLabel"
              label="物料类型"
              width="90"
              align="center"
            >
              <template #default="{ row }">
                <span v-if="row.typeLabel" class="wb-type" :class="row.typeClass">{{ row.typeLabel }}</span>
                <span v-else class="wb-dash">—</span>
              </template>
            </el-table-column>
            <el-table-column v-if="colOn('lt_days')" prop="lt_days" label="提前期" width="76" align="right">
              <template #default="{ row }">
                <span class="wb-num">{{ row.lt_days ? `${row.lt_days} 天` : '—' }}</span>
              </template>
            </el-table-column>
            <el-table-column v-if="colOn('unit')" prop="unit" label="单位" width="58" align="center">
              <template #default="{ row }">{{ row.unit || '—' }}</template>
            </el-table-column>
            <el-table-column v-if="colOn('on_hand')" prop="on_hand" label="现有库存" width="94" align="right">
              <template #default="{ row }">
                <span class="wb-num" :class="{ 'wb-num--zero': !row.on_hand }">
                  {{ fmtQty(row.on_hand) }}
                </span>
              </template>
            </el-table-column>

            <el-table-column
              v-for="w in weeks"
              :key="w.key"
              :label="w.label"
              width="86"
              align="right"
            >
              <template #header>
                <div class="wb-th-week" :class="{ 'is-current': w.current }">
                  <span class="wb-th-week__w">{{ w.label }}</span>
                  <span class="wb-th-week__r">{{ w.range }}</span>
                </div>
              </template>
              <template #default="{ row }">
                <div class="wb-cell-stack">
                  <span class="wb-num" :class="cellNumClass(row, w.key)">{{ cellMain(row, w.key) }}</span>
                  <span v-if="cellGap(row, w.key)" class="wb-cell-stack__sub">
                    −{{ fmtQty(cellGap(row, w.key)) }}
                  </span>
                </div>
              </template>
            </el-table-column>

            <el-table-column
              v-if="colOn('total_net')"
              prop="total_net"
              label="净需求合计"
              width="104"
              align="right"
            >
              <template #default="{ row }">
                <span class="wb-num">{{ fmtQty(row.total_net) }}</span>
              </template>
            </el-table-column>
            <el-table-column
              v-if="colOn('total_gap')"
              prop="total_gap"
              label="缺口合计"
              width="96"
              align="right"
            >
              <template #default="{ row }">
                <span
                  class="wb-num"
                  :class="{ 'wb-num--gap': row.total_gap > 0, 'wb-num--zero': !row.total_gap }"
                >
                  {{ fmtQty(row.total_gap) }}
                </span>
              </template>
            </el-table-column>
            <el-table-column v-if="colOn('status')" prop="status" label="状态" width="78" align="center">
              <template #default="{ row }">
                <span class="wb-status" :class="statusClass(row.status)">{{ row.status }}</span>
              </template>
            </el-table-column>
          </el-table>

          <div v-if="!loading && !tableRows.length" class="wb-empty">
            {{ form.runNo ? '当前筛选条件下没有数据' : '请选择运算批次后查询' }}
          </div>
        </div>

        <div class="wb-card__foot">
          <span class="wb-card__foot-hint">
            点击物料编码查看详情 · 表头固定，周桶可横向滚动
          </span>
          <el-pagination
            v-model:current-page="page"
            v-model:page-size="pageSize"
            background
            layout="total, prev, pager, next, sizes"
            :total="total"
            :page-sizes="[30, 50, 100, 200]"
            @current-change="reload"
            @size-change="onSizeChange"
          />
        </div>
      </section>
    </div>

    <!-- 物料详情抽屉 -->
    <el-drawer v-model="drawerOpen" :with-header="false" size="580px" class="wb-drawer" append-to-body>
      <div v-if="current" class="wb-drawer__body">
        <div class="wb-drawer__hero">
          <div>
            <div class="wb-drawer__code">{{ current.material_no }}</div>
            <div class="wb-drawer__desc">{{ current.description || '（无物料描述）' }}</div>
          </div>
          <span class="wb-status" :class="statusClass(current.status)">{{ current.status }}</span>
        </div>

        <div class="wb-drawer__section">
          <h3>物料基本信息</h3>
          <div class="wb-kv">
            <div class="wb-kv__item">
              <span class="wb-kv__k">物料类型</span>
              <span class="wb-kv__v">{{ current.typeLabel || '—' }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">基本单位</span>
              <span class="wb-kv__v">{{ current.unit || '—' }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">BOM 层级</span>
              <span class="wb-kv__v">{{ current.level ?? '—' }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">物料组</span>
              <span class="wb-kv__v">{{ current.material_group || '—' }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">项目代码</span>
              <span class="wb-kv__v">{{ current.project_code || '—' }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">状态</span>
              <span class="wb-kv__v">{{ current.status }}</span>
            </div>
          </div>
        </div>

        <div class="wb-drawer__section">
          <h3>提前期与库存</h3>
          <div class="wb-kv">
            <div class="wb-kv__item">
              <span class="wb-kv__k">交货时间</span>
              <span class="wb-kv__v">{{ current.delivery_days ?? '—' }} 天</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">收货处理</span>
              <span class="wb-kv__v">{{ current.gr_days ?? '—' }} 天</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">合计提前期</span>
              <span class="wb-kv__v">{{ current.lt_days ?? 0 }} 天</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">现有库存</span>
              <span class="wb-kv__v">{{ fmtQty(current.on_hand) }}</span>
            </div>
          </div>
        </div>

        <div class="wb-drawer__section">
          <h3>BOM 上下级关系</h3>
          <div class="wb-kv">
            <div class="wb-kv__item">
              <span class="wb-kv__k">上级父件</span>
              <span class="wb-kv__v">{{ current.parent_no || '无（顶层物料）' }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">下级子件数</span>
              <span class="wb-kv__v">{{ childrenOfCurrent.length }}</span>
            </div>
          </div>
          <div v-if="childrenOfCurrent.length" class="wb-chip-list">
            <span v-for="c in childrenOfCurrent" :key="c.material_no" class="wb-chip">
              {{ c.material_no }}
              <em>{{ c.description || '' }}</em>
            </span>
          </div>
        </div>

        <div class="wb-drawer__section">
          <h3>需求来源 · 周度扣减明细</h3>
          <table class="wb-mini-table">
            <thead>
              <tr>
                <th>周次</th>
                <th>毛需求</th>
                <th>供给</th>
                <th>净需求</th>
                <th>计划订单</th>
                <th>缺口</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="w in weeksWithData" :key="w.key">
                <td>
                  {{ w.label }}
                  <span class="wb-mini-table__muted">{{ w.range }}</span>
                </td>
                <td>{{ fmtQty(w.cell.gross) }}</td>
                <td>{{ fmtQty(w.cell.supply) }}</td>
                <td>{{ fmtQty(w.cell.net) }}</td>
                <td>{{ fmtQty(w.cell.planned) }}</td>
                <td :class="{ 'is-gap': w.cell.gap > 0 }">{{ fmtQty(w.cell.gap) }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="!weeksWithData.length" class="wb-empty-hint">该物料在选定周范围内没有扣减记录</div>
        </div>

        <div v-if="gapWeeks.length" class="wb-drawer__section">
          <h3>缺料原因</h3>
          <div class="wb-chip-list">
            <span v-for="w in gapWeeks" :key="w.key" class="wb-chip wb-chip--danger">
              {{ w.label }} 缺 {{ fmtQty(w.cell.gap) }}
            </span>
          </div>
          <div class="wb-empty-hint">
            缺口取 mrp_netting.shortage_qty（该周净需求未被供给打平的部分），未做任何重算。
          </div>
        </div>

        <div v-if="current.exception_code" class="wb-drawer__section">
          <h3>例外信息</h3>
          <div class="wb-kv">
            <div class="wb-kv__item">
              <span class="wb-kv__k">例外类型</span>
              <span class="wb-kv__v">{{ current.exception_code }}</span>
            </div>
            <div class="wb-kv__item">
              <span class="wb-kv__k">建议动作</span>
              <span class="wb-kv__v">{{ current.action_type || '—' }}</span>
            </div>
          </div>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script>
import { markRaw } from 'vue'
import { Search, Download, Setting, FullScreen, ArrowDown } from '@element-plus/icons-vue'
import { loadMcScope } from '../pvaShared/mc'
import { fetchMrpGrid, fetchMrpRuns, fetchMrpMeta, readMrpError } from './mrpApi'
import { exportMrpExcel } from './mrpErpUtils'

const OPTIONAL_COLS = [
  { prop: 'typeLabel', label: '物料类型' },
  { prop: 'lt_days', label: '提前期' },
  { prop: 'unit', label: '单位' },
  { prop: 'on_hand', label: '现有库存' },
  { prop: 'total_net', label: '净需求合计' },
  { prop: 'total_gap', label: '缺口合计' },
  { prop: 'status', label: '状态' }
]

export default {
  name: 'MrpPlanningGrid',
  setup() {
    return {
      SearchIcon: markRaw(Search),
      DownloadIcon: markRaw(Download),
      SettingIcon: markRaw(Setting),
      FullScreenIcon: markRaw(FullScreen),
      ArrowDown: markRaw(ArrowDown)
    }
  },
  data() {
    return {
      backendOk: false,
      loading: false,
      lastError: '',
      scopeLabel: '',
      runOptions: [],
      weekOptions: [],
      weeks: [],
      plants: [],
      runInfo: {},
      summary: {
        materials: 0,
        demandMaterials: 0,
        shortageMaterials: 0,
        exceptionMaterials: 0
      },
      rows: [],
      total: 0,
      page: 1,
      pageSize: 50,
      quickKw: '',
      advanced: false,
      fullscreen: false,
      tableHeight: 420,
      form: {
        runNo: '',
        materialNo: '',
        materialName: '',
        projectCode: '',
        madeType: '',
        plant: '',
        weekFrom: '',
        weekTo: '',
        gapOnly: false
      },
      optionalCols: OPTIONAL_COLS,
      visibleCols: OPTIONAL_COLS.map((c) => c.prop),
      drawerOpen: false,
      current: null
    }
  },
  computed: {
    scopeText() {
      const s = this.runInfo.scope_start || ''
      const e = this.runInfo.scope_end || ''
      return s || e ? `${s} ~ ${e}` : '—'
    },
    runTimeText() {
      const t = this.runInfo.finished_at || ''
      if (!t) return '—'
      return t.replace('T', ' ').slice(0, 19)
    },
    weekRangeText() {
      if (!this.weeks.length) return ''
      return `${this.weeks[0].label} - ${this.weeks[this.weeks.length - 1].label}`
    },
    decoratedRows() {
      return (this.rows || []).map((r) => {
        const made = String(r.made || '')
        let typeLabel = ''
        let typeClass = 'wb-type--other'
        if (made === '是') {
          typeLabel = '自制件'
          typeClass = 'wb-type--semi'
        } else if (made === '否') {
          typeLabel = '外购件'
          typeClass = 'wb-type--finished'
        } else if (r.material_group) {
          typeLabel = r.material_group
        }
        return { ...r, typeLabel, typeClass }
      })
    },
    filteredRows() {
      const kw = this.quickKw.trim().toLowerCase()
      if (!kw) return this.decoratedRows
      return this.decoratedRows.filter(
        (r) =>
          String(r.material_no || '').toLowerCase().includes(kw) ||
          String(r.description || '').toLowerCase().includes(kw)
      )
    },
    tableRows() {
      return this.buildTree(this.filteredRows)
    },
    flatRows() {
      const out = []
      const walk = (nodes) => {
        ;(nodes || []).forEach((n) => {
          out.push(n)
          if (n.children) walk(n.children)
        })
      }
      walk(this.tableRows)
      return out
    },
    childrenOfCurrent() {
      if (!this.current) return []
      return (this.rows || []).filter((r) => r.parent_no === this.current.material_no)
    },
    weeksWithData() {
      if (!this.current) return []
      return this.weeks
        .map((w) => ({ ...w, cell: (this.current.weeks || {})[w.key] }))
        .filter((w) => w.cell && !w.cell.empty)
    },
    gapWeeks() {
      return this.weeksWithData.filter((w) => Number(w.cell.gap) > 0)
    }
  },
  mounted() {
    this.loadAll()
    window.addEventListener('resize', this.measure)
    if (typeof ResizeObserver !== 'undefined') {
      this._ro = new ResizeObserver(() => this.measure())
      this.$nextTick(() => {
        if (this.$refs.gridWrap) this._ro.observe(this.$refs.gridWrap.parentElement || this.$refs.gridWrap)
      })
    }
  },
  beforeUnmount() {
    window.removeEventListener('resize', this.measure)
    if (this._ro) this._ro.disconnect()
  },
  watch: {
    fullscreen() {
      this.$nextTick(this.measure)
    }
  },
  methods: {
    async loadAll() {
      try {
        await fetchMrpMeta()
        this.backendOk = true
      } catch (e) {
        this.lastError = readMrpError(e)
      }
      const scope = await loadMcScope().catch(() => null)
      if (scope) this.scopeLabel = scope.label
      try {
        const runs = await fetchMrpRuns(1, 50)
        this.runOptions = runs.rows || []
        if (!this.form.runNo && runs.latestRunNo) this.form.runNo = runs.latestRunNo
      } catch (e) {
        this.lastError = readMrpError(e)
      }
      if (this.form.runNo) {
        await this.reload()
      } else {
        this.measure()
      }
    },
    measure() {
      this.$nextTick(() => {
        const el = this.$refs.gridWrap
        if (!el) return
        let h = el.clientHeight
        if (!h || h < 220) {
          const top = el.getBoundingClientRect().top
          h = Math.max(280, window.innerHeight - top - 56)
        }
        this.tableHeight = Math.max(240, Math.round(h))
      })
    },
    onSearch() {
      this.page = 1
      this.reload()
    },
    onReset() {
      this.form.materialNo = ''
      this.form.materialName = ''
      this.form.projectCode = ''
      this.form.madeType = ''
      this.form.plant = ''
      this.form.weekFrom = ''
      this.form.weekTo = ''
      this.form.gapOnly = false
      this.quickKw = ''
      this.page = 1
      this.reload()
    },
    onSizeChange() {
      this.page = 1
      this.reload()
    },
    async reload() {
      if (!this.form.runNo) {
        this.lastError = '请先选择运算批次；下拉为空时请先到「MRP运算」页执行一次运算'
        return
      }
      this.loading = true
      this.lastError = ''
      try {
        const data = await fetchMrpGrid({
          runNo: this.form.runNo,
          materialNo: this.form.materialNo || undefined,
          materialName: this.form.materialName || undefined,
          projectCode: this.form.projectCode || undefined,
          madeType: this.form.madeType || undefined,
          plant: this.form.plant || undefined,
          weekFrom: this.form.weekFrom || undefined,
          weekTo: this.form.weekTo || undefined,
          gapOnly: this.form.gapOnly || undefined,
          page: this.page,
          pageSize: this.pageSize
        })
        this.rows = data.rows || []
        this.weeks = data.weeks || []
        if (data.weekOptions && data.weekOptions.length) this.weekOptions = data.weekOptions
        if (data.plants) this.plants = data.plants
        if (data.runInfo) this.runInfo = data.runInfo
        this.total = data.total || 0
        this.summary = {
          materials: data.materials || 0,
          demandMaterials: data.demandMaterials || 0,
          shortageMaterials: data.shortageMaterials || 0,
          exceptionMaterials: data.exceptionMaterials || 0
        }
        this.backendOk = true
        this.measure()
      } catch (e) {
        this.lastError = readMrpError(e)
        this.rows = []
        this.total = 0
      } finally {
        this.loading = false
      }
    },
    buildTree(list) {
      const map = new Map()
      list.forEach((r) => map.set(r.material_no, { ...r, children: [] }))
      const roots = []
      map.forEach((node) => {
        const p = node.parent_no
        if (p && map.has(p) && p !== node.material_no) {
          map.get(p).children.push(node)
        } else {
          roots.push(node)
        }
      })
      const clean = (nodes) =>
        nodes.map((n) => {
          const copy = { ...n }
          if (n.children && n.children.length) {
            copy.children = clean(n.children)
          } else {
            delete copy.children
          }
          return copy
        })
      return clean(roots)
    },
    rowClass({ row }) {
      return row.children && row.children.length ? 'wb-parent-row' : ''
    },
    cellClass({ column }) {
      const cur = this.weeks.find((w) => w.current)
      return cur && column.label === cur.label ? 'wb-col-current' : ''
    },
    colOn(prop) {
      return this.visibleCols.indexOf(prop) >= 0
    },
    cellMain(row, key) {
      const c = (row.weeks || {})[key]
      if (!c || c.empty) return ''
      const net = Number(c.net) || 0
      if (net !== 0) return this.fmtQty(net)
      const gross = Number(c.gross) || 0
      if (gross !== 0) return this.fmtQty(gross)
      return ''
    },
    cellNumClass(row, key) {
      const c = (row.weeks || {})[key]
      if (!c || c.empty) return 'wb-num--zero'
      const net = Number(c.net) || 0
      if (net > 0 && Number(c.gap) > 0) return 'wb-num--short'
      return net > 0 ? '' : 'wb-num--zero'
    },
    cellGap(row, key) {
      const c = (row.weeks || {})[key]
      if (!c || c.empty) return 0
      const g = Number(c.gap) || 0
      if (g <= 0) return 0
      const net = Number(c.net) || 0
      if (net > 0 && Math.abs(net - g) < 0.005) return 0
      return g
    },
    statusClass(s) {
      if (s === '缺料') return 'wb-status--danger'
      if (s === '异常') return 'wb-status--warn'
      return 'wb-status--normal'
    },
    openDetail(row) {
      const full = (this.rows || []).find((r) => r.material_no === row.material_no) || row
      this.current = { ...full }
      this.drawerOpen = true
    },
    fmtInt(v) {
      const n = Number(v)
      return Number.isFinite(n) ? n.toLocaleString('zh-CN') : '—'
    },
    fmtQty(v) {
      const n = Number(v)
      if (!Number.isFinite(n) || n === 0) return '—'
      return n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    },
    onExport() {
      const cols = [
        { prop: 'level', label: '层级' },
        { prop: 'material_no', label: '物料编码' },
        { prop: 'description', label: '物料名称' },
        { prop: 'typeLabel', label: '物料类型' },
        { prop: 'lt_days', label: '提前期(天)' },
        { prop: 'unit', label: '单位' },
        { prop: 'on_hand', label: '现有库存' }
      ]
      this.weeks.forEach((w) => cols.push({ prop: `w_${w.key}`, label: `${w.label}(${w.range})` }))
      cols.push(
        { prop: 'total_net', label: '净需求合计' },
        { prop: 'total_gap', label: '缺口合计' },
        { prop: 'status', label: '状态' }
      )
      const flat = this.flatRows.map((n) => {
        const out = { ...n }
        this.weeks.forEach((w) => {
          const c = (n.weeks || {})[w.key]
          out[`w_${w.key}`] = c && !c.empty ? Number(c.net) || 0 : ''
        })
        return out
      })
      exportMrpExcel(`MRP需求明细_${this.form.runNo}.xlsx`, flat, cols, 'MRP需求明细')
    }
  }
}
</script>