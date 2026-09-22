<template>
  <div class="form-op-log">
    <div v-if="loading" class="fol-muted">加载操作记录…</div>
    <div v-else-if="!rows.length" class="fol-muted">暂无添加 / 修改 / 删除记录</div>
    <el-table
      v-else
      :data="rows"
      border
      size="small"
      class="fol-table"
      max-height="360"
      empty-text="暂无记录">
      <el-table-column label="时间" width="158" align="center">
        <template #default="{ row }">
          <span class="fol-time">{{ formatTime(row.createdAt) }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="88" align="center">
        <template #default="{ row }">
          <span class="fol-type" :class="`is-${row.opType || 'other'}`">{{ row.opTypeLabel || row.opType || '操作' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作人" prop="username" width="96" show-overflow-tooltip />
      <el-table-column v-if="showFormNo" label="单号" prop="formNo" min-width="120" show-overflow-tooltip />
      <el-table-column label="内容" min-width="280">
        <template #default="{ row }">
          <div class="fol-summary">{{ shortSummary(row) }}</div>
          <div v-if="groupedChanges(row).length" class="fol-groups">
            <div
              v-for="(g, gi) in groupedChanges(row)"
              :key="`${row.id}-g-${gi}`"
              class="fol-group">
              <div class="fol-group-title" :class="{ 'is-header': g.isHeader }">
                {{ g.title }}
              </div>
              <div class="fol-changes">
                <div
                  v-for="(c, i) in g.items"
                  :key="`${row.id}-g-${gi}-c-${i}`"
                  class="fol-change-row">
                  <span class="fol-change-label">{{ c.label || '字段' }}</span>
                  <span class="fol-change-before" :title="c.before || '（空）'">{{ displayVal(c.before) }}</span>
                  <span class="fol-change-arrow">→</span>
                  <span class="fol-change-after" :title="c.after || '（空）'">{{ displayVal(c.after) }}</span>
                </div>
              </div>
            </div>
          </div>
          <div v-else-if="row.detail" class="fol-detail">{{ row.detail }}</div>
        </template>
      </el-table-column>
    </el-table>
  </div>
</template>

<script setup>
import { formatOutThDateTime } from '../formUtils'

defineProps({
  rows: { type: Array, default: () => [] },
  loading: { type: Boolean, default: false },
  showFormNo: { type: Boolean, default: false }
})

function formatTime(v) {
  return formatOutThDateTime(v) || '—'
}

function displayVal(v) {
  const t = String(v ?? '').trim()
  return t || '（空）'
}

function shortSummary(row) {
  const changes = Array.isArray(row?.changes) ? row.changes : []
  if (!changes.length) return String(row?.detail || '—').trim() || '—'
  const op = String(row?.opTypeLabel || row?.opType || '').trim()
  const groups = groupedChanges(row)
  const materialGroups = groups.filter(g => !g.isHeader && String(g.title || '').includes('料号'))
  if (materialGroups.length) {
    return `${op || '修改'} · ${materialGroups.length} 处物料`
  }
  if (groups.length) {
    return `${op || '修改'} · ${groups.length} 项`
  }
  return `${op || '修改'} · ${changes.length} 个字段`
}

/** 按 groupKey/scope 分组：同料号不同行（第n行/第n处）各自独立，不合并 */
function groupedChanges(row) {
  const changes = Array.isArray(row?.changes) ? row.changes : []
  if (!changes.length) return []
  const order = []
  const map = new Map()
  for (const c of changes) {
    const key = String(c?.groupKey || c?.scope || '').trim() || '其他'
    if (!map.has(key)) {
      map.set(key, [])
      order.push(key)
    }
    map.get(key).push(c)
  }
  return order.map(key => ({
    title: key,
    isHeader: key === '单头',
    items: map.get(key) || []
  }))
}
</script>

<style scoped>
.form-op-log {
  font-size: 12px;
  color: #5c564c;
  line-height: 1.45;
}
.fol-muted {
  padding: 10px 12px;
  text-align: center;
  color: #9a9286;
  background: #fffcf6;
  border: 1px dashed #e6ddd0;
  border-radius: 8px;
}
.fol-table {
  width: 100%;
}
.fol-table :deep(.el-table__cell) {
  vertical-align: top;
}
.fol-time {
  color: #6b6458;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
.fol-type {
  display: inline-block;
  padding: 1px 8px;
  border-radius: 999px;
  font-weight: 650;
  font-size: 11px;
  border: 1px solid transparent;
}
.fol-type.is-create {
  color: #3d6b45;
  background: #eef6ef;
  border-color: #b7d4bc;
}
.fol-type.is-update {
  color: #8b6914;
  background: #fff7f0;
  border-color: #e2c48a;
}
.fol-type.is-delete {
  color: #a0452c;
  background: #fbf0e8;
  border-color: #e6c4ae;
}
.fol-type.is-status,
.fol-type.is-split,
.fol-type.is-merge,
.fol-type.is-todo_add,
.fol-type.is-todo_remove,
.fol-type.is-extended_batch,
.fol-type.is-other {
  color: #5a6a8f;
  background: #eef2fb;
  border-color: #c5d0e8;
}
.fol-summary {
  color: #6b6458;
  margin-bottom: 6px;
  font-weight: 600;
}
.fol-detail {
  white-space: pre-wrap;
  word-break: break-word;
  color: #2c2820;
}
.fol-groups {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.fol-group {
  border: 1px solid #e8dfd0;
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
}
.fol-group-title {
  padding: 4px 8px;
  font-weight: 700;
  font-size: 12px;
  color: #5a4a2e;
  background: #f7f1e3;
  border-bottom: 1px solid #e8dfd0;
  font-family: ui-monospace, Consolas, monospace;
}
.fol-group-title.is-header {
  color: #3d5a6b;
  background: #eef4f7;
}
.fol-changes {
  display: flex;
  flex-direction: column;
  gap: 0;
}
.fol-change-row {
  display: grid;
  grid-template-columns: minmax(72px, 96px) minmax(0, 1fr) 16px minmax(0, 1fr);
  gap: 6px;
  align-items: start;
  padding: 5px 8px;
  border-top: 1px solid #f0e9de;
}
.fol-change-row:first-child {
  border-top: none;
}
.fol-change-label {
  font-weight: 650;
  color: #6b6458;
}
.fol-change-before {
  color: #9a5b3c;
  text-decoration: line-through;
  text-decoration-color: #e0b8a0;
  word-break: break-word;
}
.fol-change-arrow {
  color: #9a9286;
  text-align: center;
  font-weight: 700;
}
.fol-change-after {
  color: #3d6b45;
  font-weight: 600;
  word-break: break-word;
}
</style>
