<template>
  <el-dialog
    :model-value="modelValue"
    title="合单"
    width="760px"
    append-to-body
    class="out-th-form-op-dialog"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)">
    <p class="op-hint">
      以下 {{ forms.length }} 张单据将合并为一张新单。须状态一致且非结办。
    </p>
    <el-table :data="forms" border size="small" max-height="280">
      <el-table-column prop="formNo" label="单号" min-width="140" :resizable="true" />
      <el-table-column prop="status" label="状态" width="88" :resizable="true" />
      <el-table-column prop="lineCount" label="明细行" width="80" :resizable="true" />
      <el-table-column prop="actualSuzhouDate" label="出苏州日期" width="120" :resizable="true" />
      <el-table-column prop="createdBy" label="创建人" width="108" align="center" header-align="center" :resizable="true" />
    </el-table>
    <div class="op-preview-box">
      <div>合并后预计明细行：<b>{{ totalLines }}</b></div>
      <div>新单状态：<b>{{ mergedStatus }}</b></div>
      <div>出苏州日期取首张：<b>{{ forms[0]?.actualSuzhouDate || '—' }}</b></div>
      <div class="op-warn">将<strong>生成新单号</strong>（YYMMDD+三位），所选原单号全部作废并删除原单。</div>
    </div>
    <el-form label-width="72px" class="op-reason" @submit.prevent>
      <el-form-item label="原因">
        <el-input v-model="reason" placeholder="可选：合单原因" maxlength="200" show-word-limit />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button :disabled="saving || localBusy" @click="emit('update:modelValue', false)">取消</el-button>
      <el-button
        type="primary"
        :loading="saving || localBusy"
        :disabled="forms.length < 2 || !statusConsistent || saving || localBusy"
        @click="confirm">
        确认合单
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  forms: { type: Array, default: () => [] },
  saving: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue', 'confirm', 'guide'])

const reason = ref('')

const totalLines = computed(() => props.forms.reduce((n, f) => n + (Number(f.lineCount) || (f.lines?.length || 0)), 0))
const mergedStatus = computed(() => {
  if (!props.forms.length) return '—'
  return String(props.forms[0]?.status || '待办')
})
const statusConsistent = computed(() => {
  if (props.forms.length < 2) return false
  const set = new Set(props.forms.map(f => String(f.status || '待办')))
  return set.size === 1 && !set.has('结办')
})

watch(() => props.modelValue, (v) => { if (v) reason.value = '' })

const localBusy = ref(false)
watch(() => props.saving, (v) => { if (!v) localBusy.value = false })
watch(() => props.modelValue, (v) => { if (!v) localBusy.value = false })

function confirm() {
  if (props.saving || localBusy.value || !statusConsistent.value) return
  localBusy.value = true
  emit('confirm', {
    formIds: props.forms.map(f => f.id).filter(Boolean),
    reason: reason.value || ''
  })
}
</script>

<style scoped>
.op-hint { margin: 0 0 12px; color: #6b6458; font-size: 13px; }
.op-preview-box {
  margin-top: 12px;
  padding: 10px 12px;
  border-radius: 8px;
  background: #faf4ea;
  border: 1px solid #e8d9c0;
  font-size: 13px;
  color: #2c2820;
  display: grid;
  gap: 4px;
}
.op-preview-box b { color: #a67c52; }
.op-warn {
  margin-top: 4px;
  color: #a67c52;
  font-weight: 500;
}
.op-reason { margin-top: 12px; }
</style>
