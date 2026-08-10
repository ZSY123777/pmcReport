<template>
  <el-dialog
    :model-value="modelValue"
    title="操作说明书"
    width="680px"
    class="arrive-guide-dialog"
    append-to-body
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="guide-body">
      <section id="g-flow">
        <h3>流程</h3>
        <ol>
          <li>上传含 sheet「瓶颈+订单看板」的 Excel。</li>
          <li>识别表头：物料号/料号、替代组、项目、周表头。</li>
          <li>有替代组 → sheet「到料计划」：组内每个物料号一行，周值相同（原逻辑）。</li>
          <li>无替代组 → sheet「到料计划2」：仅「到料计划」且本行有物料号、替代组为空；不跨行继承。</li>
          <li>两表表头相同：物料号、替代组 + 日期列（周/月）。</li>
        </ol>
      </section>

      <section id="g-rule">
        <h3>规则</h3>
        <ul>
          <li>替代组相同（D1、D2…）的物料号为同一组；合并单元格会向下继承。</li>
          <li>组内通常只有一行「到料计划」；展开后该组每个物料号都带同一套周数据。</li>
          <li>无替代组时物料号也可向下继承到「到料计划」行。</li>
        </ul>
      </section>

      <section id="g-note">
        <h3>注意</h3>
        <p class="guide-note">原「瓶颈+订单看板」不改；新增/覆盖「到料计划」「到料计划2」后下载整本。</p>
      </section>
    </div>
  </el-dialog>
</template>

<script setup>
defineProps({
  modelValue: { type: Boolean, default: false }
})
const emit = defineEmits(['update:modelValue'])
</script>

<style scoped>
.guide-body {
  max-height: min(70vh, 560px);
  overflow: auto;
  padding-right: 4px;
  color: #2c2820;
  font-size: 14px;
  line-height: 1.65;
}

.guide-body h3 {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 600;
  color: #a67c52;
}

.guide-body section + section {
  margin-top: 18px;
}

.guide-body ol,
.guide-body ul {
  margin: 0;
  padding-left: 1.25em;
}

.guide-body li + li {
  margin-top: 4px;
}

.guide-note {
  margin: 0;
  color: #6b6458;
  font-size: 13px;
}
</style>
