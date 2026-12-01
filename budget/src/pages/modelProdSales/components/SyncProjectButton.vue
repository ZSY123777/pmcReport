<template>
  <button
    v-if="row && row.file_id"
    type="button"
    class="paper-btn mps-row-btn mps-row-btn--sync"
    :disabled="disabled || busy"
    title="解析该文件「项目」表，整份放入项目信息区，并记为一个新版本"
    @click="$emit('sync', row)"
  >
    {{ busy ? '同步中...' : '同步项目' }}
  </button>
  <button
    v-if="row && row.file_id"
    type="button"
    class="paper-btn mps-row-btn mps-row-btn--edit"
    :disabled="disabled || busy"
    title="打开这份 Excel 的项目表，改完写回文件"
    @click="edit(row)"
  >
    项目修改
  </button>
</template>

<script setup>
import { inject } from 'vue'

defineProps({
  row: { type: Object, default: null },
  disabled: { type: Boolean, default: false },
  busy: { type: Boolean, default: false }
})
defineEmits(['sync'])

const openProjectEdit = inject('openProjectEdit', null)

function edit(row) {
  if (typeof openProjectEdit === 'function') openProjectEdit(row)
}
</script>
