<template>
  <div class="mps-cap-grid">
    <el-table
      border
      class="paper-table"
      size="small"
      :data="pageRows"
      :span-method="spanMethod"
      :max-height="560"
      empty-text="这个版本还没有产能行"
    >
      <el-table-column prop="plant" label="厂别名称" width="110" show-overflow-tooltip />
      <el-table-column prop="project_no" label="项目号" width="120" show-overflow-tooltip />
      <el-table-column prop="major_model" label="大机种" width="120" show-overflow-tooltip />
      <el-table-column prop="model" label="机种-DP/MRP" min-width="140" show-overflow-tooltip />
      <el-table-column prop="customer" label="客户" width="110" show-overflow-tooltip />
      <el-table-column prop="config" label="配置" width="110" show-overflow-tooltip />
      <el-table-column prop="category" label="类别" width="140" show-overflow-tooltip />
      <el-table-column
        v-for="header in weekHeaders"
        :key="'week-' + header"
        :label="header"
        min-width="88"
        align="right"
      >
        <template #default="{ row }">{{ row.weeks?.[header] || '' }}</template>
      </el-table-column>
    </el-table>
    <div v-if="rows.length" class="mps-cap-pager">
      <el-pagination
        v-model:current-page="page"
        v-model:page-size="pageSize"
        :page-sizes="[100, 200, 500]"
        :total="rows.length"
        layout="total, sizes, prev, pager, next"
        small
        background
      />
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  rows: { type: Array, default: () => [] },
  weekHeaders: { type: Array, default: () => [] }
})

const KEYS = ['plant', 'project_no', 'major_model', 'model', 'customer', 'config']

const page = ref(1)
const pageSize = ref(100)

watch(() => props.rows, () => {
  page.value = 1
})

watch(pageSize, () => {
  page.value = 1
})

const pageRows = computed(() => {
  const size = pageSize.value
  const start = (page.value - 1) * size
  return props.rows.slice(start, start + size)
})

const spans = computed(() => {
  const list = pageRows.value
  const out = new Array(list.length).fill(1)
  let i = 0
  while (i < list.length) {
    const key = suiteKey(list[i])
    let j = i + 1
    if (key) {
      while (j < list.length && suiteKey(list[j]) === key) j += 1
    }
    const span = j - i
    out[i] = span
    for (let t = i + 1; t < j; t += 1) out[t] = 0
    i = j
  }
  return out
})

function suiteKey(row) {
  const parts = KEYS.map((key) => String(row?.[key] ?? '').trim())
  if (parts.every((part) => !part)) return ''
  return parts.join('\u0001')
}

function spanMethod({ column, rowIndex }) {
  if (!KEYS.includes(column.property)) return { rowspan: 1, colspan: 1 }
  const span = spans.value[rowIndex] ?? 1
  if (span <= 0) return { rowspan: 0, colspan: 0 }
  return { rowspan: span, colspan: 1 }
}
</script>

<style scoped>
.mps-cap-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 10px;
}

.mps-cap-grid :deep(.el-table .el-table__cell) {
  vertical-align: middle;
}
</style>
