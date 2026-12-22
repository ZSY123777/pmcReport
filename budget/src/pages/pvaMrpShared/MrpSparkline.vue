<template>
  <svg
    class="mrp-spark"
    :width="width"
    :height="height"
    :viewBox="`0 0 ${width} ${height}`"
    aria-hidden="true"
  >
    <polygon :points="areaPoints" :fill="color" opacity="0.14" />
    <polyline
      :points="linePoints"
      fill="none"
      :stroke="color"
      stroke-width="1.6"
      stroke-linecap="round"
      stroke-linejoin="round"
    />
  </svg>
</template>

<script>
export default {
  name: 'MrpSparkline',
  props: {
    values: { type: Array, default: () => [] },
    width: { type: Number, default: 76 },
    height: { type: Number, default: 24 },
    color: { type: String, default: '#1890ff' }
  },
  computed: {
    pts() {
      const vals = (this.values || []).map(Number).filter((v) => !Number.isNaN(v))
      if (vals.length < 2) return []
      const max = Math.max(...vals)
      const min = Math.min(...vals)
      const span = max - min || 1
      const pad = 3
      const w = this.width - pad * 2
      const h = this.height - pad * 2
      return vals.map((v, i) => [
        Math.round((pad + (i / (vals.length - 1)) * w) * 10) / 10,
        Math.round((pad + h - ((v - min) / span) * h) * 10) / 10
      ])
    },
    linePoints() {
      return this.pts.map((p) => p.join(',')).join(' ')
    },
    areaPoints() {
      if (!this.pts.length) return ''
      const first = this.pts[0]
      const last = this.pts[this.pts.length - 1]
      return `${first[0]},${this.height - 1} ${this.linePoints} ${last[0]},${this.height - 1}`
    }
  }
}
</script>