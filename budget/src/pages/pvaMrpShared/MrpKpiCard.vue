<template>
  <div class="mrp-kpi" :class="`mrp-kpi--${tone}`">
    <div class="mrp-kpi__top">
      <span class="mrp-kpi__label">{{ label }}</span>
      <span class="mrp-kpi__icon" aria-hidden="true">{{ icon }}</span>
    </div>
    <div class="mrp-kpi__value">{{ displayValue }}</div>
    <div class="mrp-kpi__foot">
      <span v-if="hint" class="mrp-kpi__hint">{{ hint }}</span>
      <MrpSparkline v-if="spark && spark.length >= 2" :values="spark" :color="sparkColor" />
    </div>
  </div>
</template>

<script>
import MrpSparkline from './MrpSparkline.vue'

const TONE_COLOR = {
  blue: '#1890ff',
  green: '#52c41a',
  orange: '#fa8c16',
  red: '#ff4d4f'
}

export default {
  name: 'MrpKpiCard',
  components: { MrpSparkline },
  props: {
    label: { type: String, required: true },
    value: { type: [String, Number], required: true },
    hint: { type: String, default: '' },
    icon: { type: String, default: '○' },
    tone: {
      type: String,
      default: 'blue',
      validator: (v) => ['blue', 'green', 'orange', 'red'].includes(v)
    },
    spark: { type: Array, default: () => [] }
  },
  computed: {
    displayValue() {
      const v = this.value
      if (typeof v === 'number') {
        if (v < 0) return '—'
        return v.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
      }
      return v
    },
    sparkColor() {
      return TONE_COLOR[this.tone] || TONE_COLOR.blue
    }
  }
}
</script>