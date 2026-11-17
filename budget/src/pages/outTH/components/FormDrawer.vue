<template>
  <el-drawer
    :model-value="modelValue"
    direction="rtl"
    size="52%"
    append-to-body
    class="out-th-detail-drawer out-th-form-drawer"
    :with-header="false"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)">
    <div v-if="form" class="fd-body">
      <header class="fd-head">
        <div class="fd-head-left">
          <div class="fd-title">{{ form.formNo || '—' }}</div>
          <div v-if="form.inTodo" class="fd-sub">
            <span class="fd-todo">重点待办</span>
          </div>
        </div>
        <button type="button" class="fd-close" title="关闭" @click="emit('update:modelValue', false)">×</button>
      </header>

      <section class="fd-section">
        <div class="fd-section-title">状态流转</div>
        <div v-loading="logsLoading" class="fd-status-panel">
          <div class="fd-status-steps">
            <template v-for="(step, idx) in STATUS_STEPS" :key="step">
              <div
                class="fd-status-step"
                :class="{
                  'is-active': step === currentStatus,
                  'is-done': statusStepRank(step) < statusStepRank(currentStatus)
                }">
                <span class="fd-status-step-dot" />
                <span class="fd-status-step-label">{{ step }}</span>
              </div>
              <span
                v-if="idx < STATUS_STEPS.length - 1"
                class="fd-status-step-line"
                :class="{ 'is-filled': statusStepRank(STATUS_STEPS[idx + 1]) <= statusStepRank(currentStatus) }" />
            </template>
          </div>
          <div v-if="statusHistory.length" class="fd-status-history">
            <div v-for="(item, idx) in statusHistory" :key="item.id || idx" class="fd-status-hist-item">
              <span class="fd-status-hist-change">{{ item.fromStatus }} → {{ item.toStatus }}</span>
              <span class="fd-status-hist-meta">{{ formatTime(item.createdAt) }} · {{ item.username || '—' }}</span>
              <span v-if="item.reason" class="fd-status-hist-reason">{{ item.reason }}</span>
            </div>
          </div>
          <p v-else-if="!logsLoading" class="fd-status-note">
            尚未发生状态变更，当前为「{{ currentStatus }}」
          </p>
        </div>
      </section>

      <section class="fd-section">
        <div class="fd-section-title">
          物料清单
          <em>{{ materialRows.length }} 行（含重复料号）</em>
        </div>
        <el-table
          :data="materialRows"
          border
          size="small"
          class="fd-material-table"
          max-height="320"
          empty-text="暂无物料明细">
          <el-table-column type="index" label="#" width="48" align="center" />
          <el-table-column prop="model" label="料号" min-width="140" show-overflow-tooltip />
          <el-table-column prop="project" label="项目名" min-width="160" show-overflow-tooltip />
        </el-table>
      </section>

      <section class="fd-section fd-section-trace">
        <div class="fd-section-title">
          单号追溯
          <em v-if="form.formNo">当前 {{ form.formNo }}</em>
        </div>
        <FormNoTracePanel
          :trace="formNoTrace"
          :loading="formNoTraceLoading"
          :current-form-no="form.formNo" />
      </section>

      <section v-if="showOpLogs" class="fd-section">
        <div class="fd-section-title">
          操作记录
          <em>添加 / 修改 / 删除</em>
        </div>
        <FormOpLogPanel :rows="opLogs" :loading="opLogsLoading" />
      </section>
    </div>
  </el-drawer>
</template>

<script setup>
import { computed } from 'vue'
import FormNoTracePanel from './FormNoTracePanel.vue'
import FormOpLogPanel from './FormOpLogPanel.vue'
import { formatOutThDateTime } from '../formUtils'

const STATUS_STEPS = ['待办', '已外发', '结案']

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  form: { type: Object, default: null },
  logs: { type: Array, default: () => [] },
  logsLoading: { type: Boolean, default: false },
  opLogs: { type: Array, default: () => [] },
  opLogsLoading: { type: Boolean, default: false },
  showOpLogs: { type: Boolean, default: false },
  formNoTrace: { type: Object, default: null },
  formNoTraceLoading: { type: Boolean, default: false },
  normalizeStatus: { type: Function, required: true }
})

const emit = defineEmits(['update:modelValue', 'guide'])

const currentStatus = computed(() => props.normalizeStatus(props.form?.status))
const statusHistory = computed(() => [...(props.logs || [])].reverse())

/** 表单明细：料号 + 项目名；按行原样展示，不去重（同料号多行都保留） */
const materialRows = computed(() => {
  const lines = Array.isArray(props.form?.lines) ? props.form.lines : []
  return lines.map((line, idx) => ({
    key: line?.id ?? line?._lineId ?? line?.legacyDetailId ?? `line-${idx}`,
    model: String(line?.model ?? '').trim() || '—',
    project: String(line?.project ?? '').trim() || '—'
  }))
})

function formatTime(v) {
  return formatOutThDateTime(v) || '—'
}

function statusStepRank(status) {
  const idx = STATUS_STEPS.indexOf(String(status || ''))
  return idx < 0 ? 0 : idx
}
</script>

<style scoped>
.fd-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
  min-height: 100%;
  color: #2c2820;
}
.fd-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding-bottom: 12px;
  border-bottom: 1px solid #e6ddd0;
}
.fd-head-left { flex: 1; min-width: 0; }
.fd-title {
  font-size: 18px;
  font-weight: 650;
  letter-spacing: 0.02em;
  line-height: 1.3;
  word-break: break-all;
}
.fd-sub {
  margin-top: 4px;
  font-size: 12px;
  color: #6b6458;
}
.fd-todo {
  color: #a67c52;
  font-weight: 600;
}
.fd-close {
  border: none;
  background: transparent;
  font-size: 22px;
  line-height: 1;
  color: #9a9286;
  cursor: pointer;
  padding: 0 2px;
}
.fd-close:hover { color: #2c2820; }

.fd-section { display: flex; flex-direction: column; gap: 8px; }
.fd-section-title {
  display: flex;
  align-items: baseline;
  gap: 10px;
  font-size: 13px;
  font-weight: 650;
  color: #2c2820;
}
.fd-section-title em {
  font-style: normal;
  font-weight: 400;
  font-size: 12px;
  color: #9a9286;
}

.fd-material-table {
  width: 100%;
  border-radius: 8px;
  overflow: hidden;
}
.fd-material-table :deep(.el-table__header th) {
  background: #fffcf6;
  color: #6b6458;
  font-weight: 600;
}
.fd-material-table :deep(.el-table__body td) {
  color: #2c2820;
}

.fd-status-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 12px;
  background: #fffcf6;
  border: 1px solid #e6ddd0;
  border-radius: 10px;
}
.fd-status-steps {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 4px;
}
.fd-status-step {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
  flex: 0 0 auto;
}
.fd-status-step-dot {
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #fff;
  border: 2px solid #d4c8b8;
  transition: all 0.15s ease;
}
.fd-status-step-label {
  font-size: 12px;
  color: #9a9286;
  font-weight: 500;
  white-space: nowrap;
}
.fd-status-step.is-done .fd-status-step-dot {
  border-color: #b8956a;
  background: #eadfce;
}
.fd-status-step.is-done .fd-status-step-label { color: #6b6458; }
.fd-status-step.is-active .fd-status-step-dot {
  border-color: #a67c52;
  background: #a67c52;
  box-shadow: 0 0 0 3px rgba(166, 124, 82, 0.18);
}
.fd-status-step.is-active .fd-status-step-label {
  color: #2c2820;
  font-weight: 650;
}
.fd-status-step-line {
  flex: 1;
  height: 2px;
  margin-bottom: 22px;
  background: #e6ddd0;
  border-radius: 1px;
}
.fd-status-step-line.is-filled { background: #c4b49a; }
.fd-status-history {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding-top: 4px;
  border-top: 1px dashed #e6ddd0;
}
.fd-status-hist-item {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 10px;
  font-size: 12px;
  line-height: 1.45;
}
.fd-status-hist-change { font-weight: 600; color: #2c2820; }
.fd-status-hist-meta { color: #9a9286; font-size: 11px; }
.fd-status-hist-reason {
  flex: 1 1 100%;
  color: #6b6458;
  font-size: 11px;
}
.fd-status-note {
  margin: 0;
  font-size: 12px;
  color: #9a9286;
  text-align: center;
}

.fd-section-trace {
  margin-bottom: 0;
}
</style>
