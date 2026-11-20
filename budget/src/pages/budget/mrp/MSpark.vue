<template>
  <svg :width="w" :height="h" :viewBox="'0 0 ' + w + ' ' + h" style="display: block">
    <path :d="areaD" :fill="color" opacity="0.1" />
    <polyline :points="linePts" fill="none" :stroke="color" stroke-width="1.4" stroke-linejoin="round" stroke-linecap="round" />
  </svg>
</template>

<script>
import { toneFg } from './mrpTones.js'

export default {
  name: 'MSpark',
  props: {
    data: { type: Array, default: () => [] },
    tone: { type: String, default: 'blue' },
    w: { type: Number, default: 62 },
    h: { type: Number, default: 24 }
  },
  computed: {
    color() {
      return toneFg(this.tone)
    },
    pts() {
      const data = this.data || []
      if (!data.length) return []
      const min = Math.min(...data)
      const max = Math.max(...data)
      const span = max - min || 1
      const w = this.w
      const h = this.h
      return data.map((v, i) => [
        (i / (data.length - 1 || 1)) * w,
        h - 2 - ((v - min) / span) * (h - 5)
      ])
    },
    linePts() {
      return this.pts.map((p) => `${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' ')
    },
    areaD() {
      const w = this.w
      const h = this.h
      const mid = this.pts.map((p) => `${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' L')
      return `M0,${h} L${mid} L${w},${h} Z`
    }
  }
}
</script>
