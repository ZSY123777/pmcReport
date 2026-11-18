<template>
  <div class="gap-mini">
    <i :style="{ width: stockPct + '%', background: '#5797A9' }" />
    <i :style="{ width: transitPct + '%', background: '#8FB9C6' }" />
    <i :style="{ width: gapPct + '%', background: '#D9A05B' }" />
  </div>
</template>

<script>
export default {
  name: 'MGapMini',
  props: {
    stock: { type: Number, default: 0 },
    transit: { type: Number, default: 0 },
    gap: { type: Number, default: 0 }
  },
  computed: {
    total() {
      return this.stock + this.transit + this.gap || 1
    },
    stockPct() {
      return (this.stock / this.total) * 100
    },
    transitPct() {
      return (this.transit / this.total) * 100
    },
    gapPct() {
      return (this.gap / this.total) * 100
    }
  }
}
</script>
