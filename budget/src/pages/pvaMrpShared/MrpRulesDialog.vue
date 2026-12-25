<template>
  <el-dialog
    :model-value="modelValue"
    width="920px"
    top="4vh"
    align-center
    append-to-body
    destroy-on-close
    class="mrp-rules-dialog"
    @update:model-value="$emit('update:modelValue', $event)"
  >
    <template #header="{ titleId, titleClass }">
      <span :id="titleId" :class="titleClass">MRP · 规则说明</span>
      <span class="mrp-rules-dialog__meta">更新 {{ updated }}</span>
    </template>
    <p class="mrp-rules-dialog__hint">
      与 Python 引擎口径一致；改运算逻辑时请同步改
      <code>budget/src/pages/pvaMrpShared/mrpRulesGuide.js</code>。
    </p>
    <nav class="mrp-rules-dialog__toc">
      <a
        v-for="s in sections"
        :key="s.id"
        href="#"
        @click.prevent="scrollTo(s.id)"
      >{{ s.title }}</a>
    </nav>
    <div ref="bodyRef" class="mrp-rules-dialog__body">
      <section
        v-for="s in sections"
        :id="`mrp-rule-${s.id}`"
        :key="s.id"
        class="mrp-rules-dialog__sec"
      >
        <h3>{{ s.title }}</h3>
        <ul>
          <li v-for="(p, i) in s.body" :key="i" v-html="p" />
        </ul>
      </section>
    </div>
  </el-dialog>
</template>

<script>
import { MRP_RULES_UPDATED, mrpRulesSections } from './mrpRulesGuide'

export default {
  name: 'MrpRulesDialog',
  props: {
    modelValue: { type: Boolean, default: false }
  },
  emits: ['update:modelValue'],
  data() {
    return {
      updated: MRP_RULES_UPDATED,
      sections: mrpRulesSections
    }
  },
  methods: {
    scrollTo(id) {
      const el = document.getElementById(`mrp-rule-${id}`)
      if (el) el.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }
  }
}
</script>

<style scoped>
.mrp-rules-dialog__meta {
  margin-left: 12px;
  font-size: 12px;
  font-weight: normal;
  color: #778397;
}
.mrp-rules-dialog__hint {
  margin: 0 0 12px;
  font-size: 12px;
  color: #778397;
  line-height: 1.5;
}
.mrp-rules-dialog__toc {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 14px;
}
.mrp-rules-dialog__toc a {
  font-size: 12px;
  padding: 4px 10px;
  border-radius: 6px;
  background: #eef4fd;
  color: #3978d6;
  text-decoration: none;
}
.mrp-rules-dialog__body {
  max-height: 62vh;
  overflow: auto;
  padding-right: 4px;
}
.mrp-rules-dialog__sec {
  margin-bottom: 20px;
}
.mrp-rules-dialog__sec h3 {
  margin: 0 0 8px;
  font-size: 14px;
  color: #202939;
}
.mrp-rules-dialog__sec ul {
  margin: 0;
  padding-left: 1.2em;
  font-size: 13px;
  line-height: 1.65;
  color: #394150;
}
.mrp-rules-dialog__sec li {
  margin-bottom: 6px;
}
.mrp-rules-dialog__sec :deep(code) {
  font-size: 12px;
  padding: 1px 4px;
  background: #f0f2f5;
  border-radius: 4px;
}
</style>