<template>
  <div class="form-no-trace">
    <div v-if="loading" class="fnt-muted">加载单号追溯…</div>
    <div v-else-if="!trace" class="fnt-muted">暂无追溯数据</div>
    <template v-else>
      <div v-if="!events.length" class="fnt-muted">暂无合单/拆单记录，当前单号 {{ currentFormNo || '—' }}</div>
      <el-table
        v-else
        :data="tableRows"
        border
        size="small"
        class="fnt-table"
        :row-class-name="rowClassName"
        empty-text="暂无记录">
        <el-table-column label="原表单" min-width="180">
          <template #default="{ row }">
            <template v-if="row.fromNos.length">
              <template v-for="(no, i) in row.fromNos" :key="`f-${row.key}-${i}`">
                <span v-if="i > 0" class="fnt-plus">+</span>
                <span class="fnt-chip">
                  <span
                    class="fnt-no"
                    :class="{ 'is-current-no': no === currentFormNo, 'is-void': isVoidNo(no) }">
                    {{ no }}
                  </span>
                  <span
                    v-if="!isVoidNo(no) && chipBadge(no).text"
                    class="fnt-badge"
                    :class="`is-${chipBadge(no).kind}`"
                    :title="chipBadge(no).title">
                    {{ chipBadge(no).text }}
                  </span>
                </span>
              </template>
            </template>
            <span v-else class="fnt-empty">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ row }">
            <span class="fnt-type" :class="`is-${row.eventType}`">{{ row.opLabel }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结果表单" min-width="240">
          <template #default="{ row }">
            <template v-if="row.toNos.length">
              <template v-for="(no, i) in row.toNos" :key="`t-${row.key}-${i}`">
                <span v-if="i > 0" class="fnt-plus">+</span>
                <span class="fnt-chip">
                  <span
                    class="fnt-no"
                    :class="{ 'is-current-no': no === currentFormNo, 'is-void': isVoidNo(no) }">
                    {{ no }}
                  </span>
                  <span
                    v-if="!isVoidNo(no) && chipBadge(no).text"
                    class="fnt-badge"
                    :class="`is-${chipBadge(no).kind}`"
                    :title="chipBadge(no).title">
                    {{ chipBadge(no).text }}
                  </span>
                </span>
              </template>
            </template>
            <span v-else class="fnt-empty">—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作时间" prop="createdAt" width="168" align="center">
          <template #default="{ row }">
            <span class="fnt-time">{{ row.createdAt || '—' }}</span>
          </template>
        </el-table-column>
      </el-table>
    </template>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  trace: { type: Object, default: null },
  loading: { type: Boolean, default: false },
  currentFormNo: { type: String, default: '' }
})

const events = computed(() => (Array.isArray(props.trace?.events) ? props.trace.events : []))
const currentFormNo = computed(() => String(props.currentFormNo || props.trace?.currentFormNo || '').trim())
const formStatusByNo = computed(() => {
  const raw = props.trace?.formStatusByNo
  return raw && typeof raw === 'object' ? raw : {}
})

const tableRows = computed(() => events.value.map((ev, idx) => {
  const fromNos = Array.isArray(ev?.fromFormNos) ? ev.fromFormNos.filter(Boolean) : []
  const toNos = displayToFormNos(ev)
  return {
    key: ev.id || idx,
    eventType: String(ev?.eventType || 'other'),
    opLabel: eventLabel(ev?.eventType),
    fromNos,
    toNos,
    createdAt: String(ev?.createdAt || '').trim(),
    isCurrent: isCurrentEvent(ev)
  }
}))

function eventLabel(t) {
  const map = { create: '创建', merge: '合单', split: '拆单' }
  return map[String(t || '')] || (t || '变更')
}

/** 拆单结果侧：原单 + 新单（兼容后端旧数据只返回新单） */
function displayToFormNos(ev) {
  const to = Array.isArray(ev?.toFormNos) ? ev.toFormNos : []
  const from = Array.isArray(ev?.fromFormNos) ? ev.fromFormNos : []
  if (String(ev?.eventType || '') !== 'split') return to
  const out = []
  for (const no of [...from, ...to]) {
    const t = String(no || '').trim()
    if (t && !out.includes(t)) out.push(t)
  }
  return out.length ? out : to
}

function isCurrentEvent(ev) {
  const no = currentFormNo.value
  if (!no) return false
  return displayToFormNos(ev).includes(no) || ev.formNo === no
}

function isVoidNo(no) {
  const cur = currentFormNo.value
  if (!cur || no === cur) return false
  return (events.value || []).some(ev => {
    if (ev.eventType !== 'merge') return false
    return (ev.fromFormNos || []).includes(no) && !(ev.toFormNos || []).includes(no)
  })
}

function chipBadge(no) {
  if (isVoidNo(no)) return { text: '', kind: 'void', title: '' }
  const status = String(formStatusByNo.value[no] || '').trim()
  if (no === currentFormNo.value) {
    return {
      text: status ? `当前·${status}` : '当前',
      kind: 'current',
      title: status ? `当前单据，状态：${status}` : '当前单据'
    }
  }
  if (status) {
    return {
      text: status,
      kind: statusKind(status),
      title: `仍在库，状态：${status}`
    }
  }
  return {
    text: '已删除',
    kind: 'gone',
    title: '库中已无此单（未走合单作废）'
  }
}

function statusKind(status) {
  if (status === '待办') return 'todo'
  if (status === '已外发') return 'sent'
  if (status === '结案') return 'done'
  return 'alive'
}

function rowClassName({ row }) {
  return row.isCurrent ? 'fnt-row-current' : ''
}
</script>

<style scoped>
.form-no-trace {
  font-size: 12px;
  color: #5c564c;
  line-height: 1.5;
}
.fnt-muted {
  padding: 10px 12px;
  text-align: center;
  color: #9a9286;
  background: #fffcf6;
  border: 1px dashed #e6ddd0;
  border-radius: 8px;
}
.fnt-table {
  width: 100%;
}
.fnt-table :deep(.el-table__cell) {
  vertical-align: middle;
}
.fnt-table :deep(.fnt-row-current > td.el-table__cell) {
  background: #fff7f0 !important;
}
.fnt-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin: 2px 0;
  vertical-align: middle;
}
.fnt-no {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #d4c4a8;
  font-family: ui-monospace, monospace;
  font-size: 12px;
  font-weight: 600;
  color: #2c2820;
}
.fnt-no.is-current-no {
  border-color: #b8956a;
  background: #fff7f0;
  color: #8b6914;
}
.fnt-no.is-void {
  text-decoration: line-through;
  color: #9a9286;
  border-style: dashed;
}
.fnt-badge {
  display: inline-block;
  padding: 0 5px;
  border-radius: 4px;
  font-size: 10px;
  font-weight: 650;
  line-height: 16px;
  white-space: nowrap;
  border: 1px solid transparent;
}
.fnt-badge.is-current {
  color: #8b6914;
  background: #fff3df;
  border-color: #e2c48a;
}
.fnt-badge.is-todo {
  color: #6a5a2e;
  background: #f7f1e3;
  border-color: #e0d4bc;
}
.fnt-badge.is-sent {
  color: #2f6b8f;
  background: #eef6fb;
  border-color: #b7d3e6;
}
.fnt-badge.is-done {
  color: #3d6b45;
  background: #eef6ef;
  border-color: #b7d4bc;
}
.fnt-badge.is-alive {
  color: #5c564c;
  background: #f4f1ea;
  border-color: #ddd4c4;
}
.fnt-badge.is-gone {
  color: #9a5b3c;
  background: #fbf0e8;
  border-color: #e6c4ae;
}
.fnt-plus {
  color: #9a9286;
  font-weight: 700;
  padding: 0 4px;
}
.fnt-empty {
  color: #9a9286;
}
.fnt-type {
  font-weight: 650;
  color: #a67c52;
}
.fnt-type.is-merge { color: #a67c52; }
.fnt-type.is-split { color: #5a8f5a; }
.fnt-type.is-create { color: #8b6914; }
.fnt-time {
  color: #6b6458;
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
}
</style>
