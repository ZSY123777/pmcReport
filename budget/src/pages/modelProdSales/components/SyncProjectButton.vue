<template>
  <button
    v-if="row && row.file_id"
    type="button"
    class="paper-btn mps-row-btn mps-row-btn--edit"
    :disabled="disabled"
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
  disabled: { type: Boolean, default: false }
})

const openProjectEdit = inject('openProjectEdit', null)

function edit(row) {
  if (typeof openProjectEdit === 'function') openProjectEdit(row)
}
</script>
