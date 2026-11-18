<template>
  <div class="mline-root">
    <div
      class="mono"
      style="display: flex; flex-direction: column-reverse; justify-content: space-between; height: 100%; font-size: 9px; color: #8A9DA5; flex: none"
      :style="{ height: height + 'px' }"
    >
      <span v-for="t in ticks" :key="t">{{ t }}{{ unit }}</span>
    </div>
    <div style="flex: 1; min-width: 0">
      <svg
        :viewBox="'0 0 ' + W + ' ' + height"
        preserveAspectRatio="none"
        width="100%"
        :height="height"
        style="display: block; overflow: hidden; max-width: 100%"
      >
        <line
          v-for="t in ticks"
          :key="'g' + t"
          x1="0"
          :y1="tickY(t)"
          :x2="W"
          :y2="tickY(t)"
          stroke="rgba(47,124,246,.1)"
          stroke-width="1"
          vector-effect="non-scaling-stroke"
        />
        <g v-for="s in series" :key="s.name">
          <path v-if="area" :d="areaPath(s)" :fill="seriesColor(s.tone)" opacity="0.07" />
          <polyline
            :points="linePts(s)"
            fill="none"
            :stroke="seriesColor(s.tone)"
            stroke-width="1.7"
            stroke-linejoin="round"
            stroke-linecap="round"
            vector-effect="non-scaling-stroke"
          />
          <circle
            v-for="(p, i) in seriesPts(s)"
            :key="i"
            :cx="p[0]"
            :cy="p[1]"
            r="2"
            fill="#fff"
            :stroke="seriesColor(s.tone)"
            stroke-width="1.4"
            vector-effect="non-scaling-stroke"
          />
        </g>
      </svg>
      <div
        class="mono"
        style="display: flex; justify-content: space-between; margin-top: 5px; font-size: 9px; color: #8A9DA5"
      >
        <span v-for="l in labels" :key="l">{{ l }}</span>
      </div>
    </div>
  </div>
</template>

<script>
import { toneFg } from './mrpTones.js'

const W = 320

export default {
  name: 'MLineChart',
  props: {
    labels: { type: Array, default: () => [] },
    series: { type: Array, default: () => [] },
    height: { type: Number, default: 104 },
    yMax: { type: Number, default: 0 },
    ticks: { type: Array, default: () => [0, 25, 50, 75, 100] },
    unit: { type: String, default: '%' },
    area: { type: Boolean, default: true }
  },
  data() {
    return { W }
  },
  computed: {
    maxVal() {
      const all = (this.series || []).reduce((a, s) => a.concat(s.data || []), [])
      if (!all.length) return 100
      return this.yMax || Math.max(...all) * 1.15
    },
    tickTop() {
      const t = this.ticks || [100]
      return t[t.length - 1] || 100
    }
  },
  methods: {
    seriesColor(tone) {
      return toneFg(tone)
    },
    tickY(t) {
      const H = this.height
      return H - (t / this.tickTop) * H
    },
    seriesPts(s) {
      const H = this.height
      const data = s.data || []
      const max = this.maxVal
      return data.map((v, i) => [
        (i / (data.length - 1 || 1)) * W,
        H - (v / max) * H
      ])
    },
    linePts(s) {
      return this.seriesPts(s).map((p) => `${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' ')
    },
    areaPath(s) {
      const H = this.height
      const pts = this.seriesPts(s)
      const mid = pts.map((p) => `${p[0].toFixed(1)},${p[1].toFixed(1)}`).join(' L')
      return `M0,${H} L${mid} L${W},${H} Z`
    }
  }
}
</script>

<style scoped>
.mline-root {
  display: flex;
  gap: 7px;
  width: 100%;
  max-width: 100%;
  min-width: 0;
}
.mline-root > div:last-child {
  flex: 1;
  min-width: 0;
  max-width: 100%;
  overflow: hidden;
}
</style>
