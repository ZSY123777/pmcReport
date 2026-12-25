<template>
  <div class="wb-grid bom-readonly-table">
    <MrpDataTable
      :columns="tableColumns"
      :rows="pagedRows"
      :loading="loading"
      :selectable="false"
      height="100%"
    />
  </div>
</template>

<script>
import MrpDataTable from './MrpDataTable.vue'
import { bomTableColumns, filterBomRows } from './bomReadonlyFilters'

export default {
  name: 'MrpBomReadonlyGrid',
  components: { MrpDataTable },
  props: {
    columns: { type: Array, default: () => [] },
    rows: { type: Array, default: () => [] },
    loading: { type: Boolean, default: false },
    globalKw: { type: String, default: '' },
    colFilters: { type: Object, default: () => ({}) },
    page: { type: Number, default: 1 },
    pageSize: { type: Number, default: 100 }
  },
  computed: {
    tableColumns() {
      return bomTableColumns(this.columns)
    },
    filteredRows() {
      return filterBomRows(this.rows, this.columns, this.globalKw, this.colFilters)
    },
    pagedRows() {
      const start = (this.page - 1) * this.pageSize
      return this.filteredRows.slice(start, start + this.pageSize)
    }
  },
  methods: {
    getExportRows() {
      return this.filteredRows
    },
    distinctCount(key) {
      const set = new Set()
      for (const row of this.pagedRows) {
        const v = String(row?.[key] ?? '').trim()
        if (v) set.add(v)
      }
      return set.size
    }
  }
}
</script>

<style scoped>
.bom-readonly-table {
  width: 100%;
  flex: 1;
  min-height: 360px;
  display: flex;
  flex-direction: column;
}
</style>