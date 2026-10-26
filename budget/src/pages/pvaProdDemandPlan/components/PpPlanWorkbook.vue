<template>
  <!-- 工作簿主体：表格与 Sheet 逻辑在 ppPeriodGrid / 本组件 script，Home 只保留顶栏 -->
  <section class="pp-workbook">
    <slot />
  </section>
</template>

<script>
/** 占位：逐步把 Home.vue 中 section.pp-workbook 内模板迁入此文件。 */
export default {
  name: 'PpPlanWorkbook'
}
</script>
