<template>
  <MrpPageChrome
    title="库存查询"
    crumb="基础参数"
    desc="按 RD 物料库存数据模板合并 SAP、MES 禁用、库位归属和三张上传表。"
    :backend-ok="backendOk"
    :updated-at="updatedAt"
  >
    <template #header-extra>
      <a class="inv-link" href="/pvaMrpInvUpload/">上传原始表</a>
      <el-button size="small" @click="rulesOpen = true">规则说明</el-button>
    </template>
    <template #alert>
      <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable style="margin-bottom: 12px" @close="lastError = ''" />
    </template>
    <template #filters>
      <div class="wb-filter__row" @keydown.enter.prevent="search">
        <div class="wb-field wb-field--grow">
          <label>料号</label>
          <el-input v-model="materialNo" clearable placeholder="模糊搜索" />
        </div>
        <span class="wb-filter__spacer" />
        <div class="wb-filter__actions">
          <el-button type="primary" :loading="loading" @click="search">查询</el-button>
          <el-button :loading="exporting" @click="exportExcel">导出 Excel</el-button>
        </div>
      </div>
    </template>
    <template #kpis>
      <div class="wb-stat"><span class="wb-stat__k">SAP 版本</span><span class="wb-stat__v">{{ source.sapVersion || '—' }}</span></div>
      <div class="wb-stat"><span class="wb-stat__k">结果行数</span><span class="wb-stat__v">{{ total }}</span></div>
      <div class="wb-stat"><span class="wb-stat__k">临时料号库存</span><span class="wb-stat__v">{{ source.tempStockParts || 0 }}<span class="wb-stat__suffix">料号</span></span></div>
      <div class="wb-stat"><span class="wb-stat__k">PIC OPO</span><span class="wb-stat__v">{{ source.picParts || 0 }}<span class="wb-stat__suffix">料号</span></span></div>
    </template>
    <template #table-bar>
      <span>共 {{ total }} 行 · 列与库存数据模板一致</span>
    </template>

    <el-table :data="rows" border stripe height="100%" size="small" v-loading="loading" class="inv-table">
      <el-table-column
        v-for="col in columns"
        :key="col.key"
        :prop="col.key"
        :label="colLabel(col)"
        :fixed="col.key === 'materialNo' ? 'left' : false"
        :min-width="col.key === 'materialNo' ? 130 : 108"
        align="center"
        header-align="center"
        show-overflow-tooltip
      >
        <template #default="{ row }">{{ formatCell(row[col.key], col.key) }}</template>
      </el-table-column>
    </el-table>

    <template #footer>
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-size="size"
        :page-sizes="[50, 100, 200]"
        :current-page="page"
        @current-change="onPage"
        @size-change="onSize"
      />
    </template>

    <el-dialog v-model="rulesOpen" title="库存查询规则" width="720px">
      <p class="inv-rules-ver">规则更新日期 {{ rulesUpdated }}</p>
      <section v-for="sec in rules" :key="sec.id" class="inv-rules">
        <h3>{{ sec.title }}</h3>
        <p v-for="(line, i) in sec.body" :key="i" v-html="line" />
      </section>
    </el-dialog>
  </MrpPageChrome>
</template>

<script>
import { ElMessage } from 'element-plus'
import MrpPageChrome from '../../pvaMrpShared/MrpPageChrome.vue'
import { fetchMrpInvQuery, exportMrpInv, saveMrpInvBlob } from '../../pvaMrpShared/mrpInvApi'
import { mrpInvRulesSections, MRP_INV_RULES_UPDATED } from '../../pvaMrpShared/mrpInvRules'
import '../../pvaMrpShared/mrpWorkbench.css'

export default {
  name: 'PvaMrpInventoryHome',
  components: { MrpPageChrome },
  data() {
    return {
      backendOk: false,
      lastError: '',
      loading: false,
      exporting: false,
      materialNo: '',
      page: 1,
      size: 50,
      total: 0,
      rows: [],
      columns: [],
      source: {},
      updatedAt: '',
      rulesOpen: false,
      rules: mrpInvRulesSections,
      rulesUpdated: MRP_INV_RULES_UPDATED
    }
  },
  mounted() {
    this.load()
  },
  methods: {
    colLabel(col) {
      if (col.plant) return `${col.plant}/${col.storage}`
      return col.header
    },
    formatCell(v, key) {
      if (key === 'materialNo' || key === 'rdPnCheck') return v || ''
      if (v == null || v === '') return ''
      const n = Number(v)
      if (!Number.isFinite(n)) return v
      if (n === 0) return '0'
      return String(n)
    },
    async load() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await fetchMrpInvQuery({
          materialNo: this.materialNo,
          page: this.page,
          size: this.size
        })
        this.backendOk = true
        this.rows = data.rows || []
        this.columns = data.columns || []
        this.total = data.total || 0
        this.source = data.source || {}
        this.updatedAt = data.sapVersion ? `SAP ${data.sapVersion}` : ''
      } catch (e) {
        this.backendOk = false
        this.lastError = e.message || '查询失败'
      } finally {
        this.loading = false
      }
    },
    search() {
      this.page = 1
      this.load()
    },
    onPage(page) {
      this.page = page
      this.load()
    },
    onSize(size) {
      this.size = size
      this.page = 1
      this.load()
    },
    async exportExcel() {
      this.exporting = true
      try {
        const blob = await exportMrpInv(this.materialNo)
        saveMrpInvBlob(blob, `RD物料库存_${new Date().toISOString().slice(0, 10).replace(/-/g, '')}.xlsx`)
        ElMessage.success('已导出')
      } catch (e) {
        this.lastError = e.message || '导出失败'
      } finally {
        this.exporting = false
      }
    }
  }
}
</script>

<style scoped>
.inv-link { color: #3978d6; text-decoration: none; font-size: 13px; margin-right: 8px; }
.inv-table { width: 100%; flex: 1; }
.inv-rules-ver { color: #778397; margin: 0 0 12px; }
.inv-rules { margin-bottom: 14px; }
.inv-rules h3 { margin: 0 0 6px; font-size: 14px; }
.inv-rules p { margin: 0 0 4px; line-height: 1.55; color: #3d4756; }
</style>
