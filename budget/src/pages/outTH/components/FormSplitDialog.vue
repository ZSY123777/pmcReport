<template>
  <el-dialog
    :model-value="modelValue"
    title="拆单"
    width="760px"
    append-to-body
    class="out-th-form-op-dialog"
    :close-on-click-modal="false"
    @update:model-value="emit('update:modelValue', $event)">
    <el-table
      ref="tableRef"
      :data="lines"
      border
      size="small"
      max-height="360"
      @selection-change="onSelectionChange">
      <el-table-column type="selection" width="42" :selectable="() => true" :resizable="true" />
      <el-table-column prop="lineNo" label="#" width="48" :resizable="true" />
      <el-table-column prop="model" label="料号" min-width="120" show-overflow-tooltip :resizable="true" />
      <el-table-column prop="customsInfo" label="报关资料" width="100" :resizable="true">
        <template #default="{ row }">
          {{ row.customsInfo || '无' }}
        </template>
      </el-table-column>
      <el-table-column prop="project" label="项目" min-width="100" show-overflow-tooltip :resizable="true" />
      <el-table-column prop="projectNo" label="项目号" min-width="100" show-overflow-tooltip :resizable="true" />
      <el-table-column prop="quantityPc" label="数量" width="80" :resizable="true" />
    </el-table>

    <el-form label-width="72px" class="op-reason" @submit.prevent>
      <el-form-item label="原因">
        <el-input v-model="reason" placeholder="可选：拆单原因" maxlength="200" show-word-limit />
      </el-form-item>
    </el-form>

    <p class="op-preview">{{ previewText }}</p>

    <template #footer>
      <el-button :disabled="saving || localBusy" @click="emit('update:modelValue', false)">取消</el-button>
      <el-button
        type="primary"
        :loading="saving || localBusy"
        :disabled="!canConfirm || saving || localBusy"
        @click="confirm">
        确认拆单
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  form: { type: Object, default: null },
  saving: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue', 'confirm', 'guide'])

const tableRef = ref(null)
const selected = ref([])
const reason = ref('')
const localBusy = ref(false)

const lines = computed(() => (Array.isArray(props.form?.lines) ? props.form.lines : []))
const remainCount = computed(() => Math.max(0, lines.value.length - selected.value.length))
const canConfirm = computed(() =>
  selected.value.length >= 1 && selected.value.length < lines.value.length
)

const previewText = computed(() => {
  const n = selected.value.length
  if (!n) return '请勾选要拆出的明细行。'
  return `将拆出 ${n} 行到 1 张新单，原单保留 ${remainCount.value} 行。`
})

watch(() => props.modelValue, (v) => {
  if (v) {
    selected.value = []
    reason.value = ''
    localBusy.value = false
  } else {
    localBusy.value = false
  }
})
watch(() => props.saving, (v) => {
  if (!v) localBusy.value = false
})

function onSelectionChange(rows) {
  selected.value = Array.isArray(rows) ? rows : []
}

function confirm() {
  if (props.saving || localBusy.value) return
  if (!canConfirm.value) {
    ElMessage.error('请勾选部分明细行（不能全选）')
    return
  }
  localBusy.value = true
  emit('confirm', {
    formId: props.form?.id,
    lineIds: selected.value.map(r => r.id).filter(Boolean),
    mode: 'group',
    reason: reason.value || '拆单'
  })
}
</script>

<style scoped>
.op-reason { margin-top: 14px; }
.op-preview { margin: 8px 0 0; font-size: 13px; color: #2c2820; }
</style>
