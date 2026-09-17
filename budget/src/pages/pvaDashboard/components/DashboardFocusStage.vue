<template>
  <section
    class="focus-stage"
    :class="{ 'is-visible': visible, 'is-swapping': swapping }"
    :style="stageStyle"
    :data-module="moduleId"
  >
    <div class="focus-frame hud-panel">
      <div class="panel-title focus-title">
        <span>{{ title }}</span>
        <slot name="crumb" />
      </div>
      <div ref="chart" class="focus-chart"></div>
    </div>
  </section>
</template>

<script>
export default {
  name: 'DashboardFocusStage',
  props: {
    visible: { type: Boolean, default: false },
    swapping: { type: Boolean, default: false },
    moduleId: { type: String, default: '' },
    title: { type: String, default: '' },
    depth: { type: Number, default: 0 }
  },
  computed: {
    stageStyle() {
      const t = Math.min(1, Math.max(0, this.depth))
      return {
        opacity: this.visible ? 0.72 + t * 0.28 : 0
      }
    }
  },
  methods: {
    getChartEl() {
      return this.$refs.chart
    }
  }
}
</script>

<style scoped>
.focus-stage {
  position: absolute;
  left: 31%;
  right: 31%;
  top: 40%;
  bottom: 34%;
  z-index: 8;
  pointer-events: none;
  opacity: 0;
  transition: opacity 0.7s ease;
}
.focus-stage.is-visible {
  pointer-events: auto;
}
.focus-stage.is-swapping .focus-frame {
  opacity: 0.42;
}
.focus-frame {
  height: 100%;
  min-height: 0;
  padding: 10px 12px 8px;
  border: 1px solid rgba(26, 163, 216, 0.38);
  border-radius: 10px;
  background: linear-gradient(165deg, rgba(255, 255, 255, 0.96), rgba(240, 250, 255, 0.9));
  box-shadow: 0 10px 28px rgba(26, 122, 168, 0.1);
  backdrop-filter: blur(10px);
  display: flex;
  flex-direction: column;
  transition: opacity 0.5s ease;
}
.focus-title {
  flex-shrink: 0;
  margin-bottom: 6px;
  font-size: 13px;
}
.focus-chart {
  flex: 1;
  min-height: 0;
  width: 100%;
}
</style>
