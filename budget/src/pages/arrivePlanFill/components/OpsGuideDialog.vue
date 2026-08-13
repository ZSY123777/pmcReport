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
          <li>读成行号数组；合并格取值摊平；公式只落成值（不写公式）。</li>
          <li>「到料计划-整」：完整五件套（含后续空项目续行）整行堆叠。</li>
          <li>「到料计划-非整」：其余行顺序写出；连续空行压缩为 1 行空行（不保原行号）。</li>
          <li>「到料计划」：按成套展开 —— 料号 × 替代组 × 到料计划周/月值。</li>
        </ol>
      </section>

      <section id="g-rule">
        <h3>成套与窄表</h3>
        <ul>
          <li>已知标签仅五项，且须连续、按序：量产需求 → 研发需求 → 到料计划 → 库存缺口 → 订单缺口。</li>
          <li>其后：非上述五项（空、0、#N/A、红底空格等）继续并入该套，直到下一已知标签或表尾。</li>
          <li>窄表「到料计划」表头：料号、替代组、周/月/年表头。</li>
          <li>套内料号各出一行，周值取自该套「到料计划」行。</li>
          <li>替代组：套内统一用非空值；全空则填 AA1、AA2…</li>
        </ul>
      </section>

      <section id="g-note">
        <h3>注意</h3>
        <p class="guide-note">原「瓶颈+订单看板」不改；覆盖写出上述三张结果 sheet 后下载整本。</p>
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
