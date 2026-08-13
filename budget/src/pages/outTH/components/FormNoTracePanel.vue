<template>
  <div class="form-no-trace">
    <div v-if="loading" class="fnt-muted">加载单号追溯…</div>
    <div v-else-if="!trace" class="fnt-muted">暂无追溯数据</div>
    <template v-else>
      <div v-if="lineageSummary" class="fnt-summary">
        <span class="fnt-summary-label">链条</span>
        <span class="fnt-summary-val">{{ lineageSummary }}</span>
      </div>
      <div v-if="!events.length" class="fnt-muted">暂无合单/拆单记录，当前单号 {{ currentFormNo || '—' }}</div>
      <div v-else class="fnt-timeline">
        <div
          v-for="(ev, idx) in events"
          :key="ev.id || idx"
          class="fnt-item"
          :class="[`is-${ev.eventType || 'other'}`, { 'is-current': isCurrentEvent(ev) }]">
          <div class="fnt-dot" />
          <div class="fnt-body">
            <div class="fnt-flow">
              <template v-if="ev.fromFormNos?.length">
                <template v-for="(no, i) in ev.fromFormNos" :key="`f-${idx}-${i}`">
                  <span v-if="i > 0" class="fnt-plus">+</span>
                  <span
                    class="fnt-no"
                    :class="{ 'is-void': isVoidNo(no) }">
                    {{ no }}
                  </span>
                </template>
                <span class="fnt-arrow">→</span>
              </template>
              <template v-for="(no, i) in displayToFormNos(ev)" :key="`t-${idx}-${i}`">
                <span v-if="i > 0" class="fnt-plus">+</span>
                <span
                  class="fnt-no"
                  :class="{ 'is-current-no': no === currentFormNo, 'is-void': isVoidNo(no) }">
                  {{ no }}
                </span>
              </template>
              <span v-if="!ev.fromFormNos?.length && !displayToFormNos(ev).length" class="fnt-no">{{ ev.formNo || '—' }}</span>
            </div>
            <div class="fnt-meta">
              <span class="fnt-type">{{ eventLabel(ev.eventType) }}</span>
              <span>{{ ev.createdAt || '—' }}</span>
              <span>{{ ev.username || '—' }}</span>
            </div>
            <div v-if="ev.summary && ev.summary !== displaySummary(ev)" class="fnt-detail">{{ ev.summary }}</div>
          </div>
        </div>
      </div>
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
const lineageSummary = computed(() => String(props.trace?.lineageSummary || '').trim())
const currentFormNo = computed(() => String(props.currentFormNo || props.trace?.currentFormNo || '').trim())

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

function displaySummary(ev) {
  return String(ev?.summary || '').trim()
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
.fnt-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 10px;
  align-items: baseline;
  margin-bottom: 10px;
  padding: 8px 10px;
  background: #fff8ee;
  border: 1px solid #eadfce;
  border-radius: 8px;
}
.fnt-summary-label {
  font-size: 11px;
  font-weight: 650;
  color: #a67c52;
}
.fnt-summary-val {
  font-weight: 600;
  color: #2c2820;
  word-break: break-all;
}
.fnt-timeline {
  display: flex;
  flex-direction: column;
  gap: 0;
  padding-left: 4px;
}
.fnt-item {
  display: flex;
  gap: 10px;
  padding: 8px 0 8px 0;
  position: relative;
}
.fnt-item:not(:last-child)::before {
  content: '';
  position: absolute;
  left: 5px;
  top: 22px;
  bottom: -2px;
  width: 2px;
  background: #eadfce;
}
.fnt-dot {
  flex: 0 0 12px;
  width: 12px;
  height: 12px;
  margin-top: 4px;
  border-radius: 50%;
  background: #fff;
  border: 2px solid #b8956a;
  z-index: 1;
}
.fnt-item.is-merge .fnt-dot { border-color: #c9a87c; background: #faf4eb; }
.fnt-item.is-split .fnt-dot { border-color: #8fad8a; background: #f3faf5; }
.fnt-item.is-create .fnt-dot { border-color: #a67c52; }
.fnt-item.is-current .fnt-body {
  background: #fff7f0;
  border-radius: 8px;
  padding: 6px 8px;
  margin: -6px -8px;
}
.fnt-body { flex: 1; min-width: 0; }
.fnt-flow {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
  font-weight: 600;
  color: #2c2820;
}
.fnt-no {
  padding: 2px 8px;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #d4c4a8;
  font-family: ui-monospace, monospace;
  font-size: 12px;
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
.fnt-arrow {
  color: #b8956a;
  font-weight: 700;
}
.fnt-plus {
  color: #9a9286;
  font-weight: 700;
  padding: 0 1px;
}
.fnt-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 10px;
  margin-top: 4px;
  font-size: 11px;
  color: #9a9286;
}
.fnt-type {
  color: #a67c52;
  font-weight: 600;
}
.fnt-detail {
  margin-top: 4px;
  font-size: 11px;
  color: #6b6458;
}
</style>
