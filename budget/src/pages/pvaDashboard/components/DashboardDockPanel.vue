<template>

  <section

    :ref="panelRef"

    class="panel dock-panel hud-panel"

    :class="[dockClass, { 'panel-linked': linked, 'panel-front': isFront, 'panel-expanded': isExpanded, 'panel-back': isBack }]"

    :style="panelStyle"

    :data-module="moduleId"

    @click="onPanelClick"

  >

    <div class="dock-inner">

      <div
        class="panel-title dock-title sci-fi-title"
        :class="{ 'title-clickable': !isExpanded }"
        title="点击放大查看"
        @click.stop="onTitleClick"
      >

        <span class="title-scan"></span>

        <span class="title-led"></span>

        <span class="title-text">{{ title }}</span>

        <span class="title-line" aria-hidden="true"></span>

        <slot name="crumb" />

        <button v-if="isExpanded" type="button" class="title-close" title="关闭" @click.stop="$emit('collapse')">×</button>

      </div>

      <div

        class="dock-chart"

        :class="{ 'is-front': isFront, 'is-expanded': isExpanded }"

        :title="isExpanded ? '点击图表查看下一级明细' : '点击放大查看'"

        @click="onChartClick"

      >

        <slot name="chart" />

      </div>

    </div>

  </section>

</template>



<script>

export default {

  name: 'DashboardDockPanel',

  props: {

    moduleId: { type: String, required: true },

    title: { type: String, default: '' },

    linked: { type: Boolean, default: false },

    isFront: { type: Boolean, default: false },

    isExpanded: { type: Boolean, default: false },

    isBack: { type: Boolean, default: false },

    dockClass: { type: String, default: '' },

    panelRef: { type: String, default: '' },

    panelStyle: { type: Object, default: () => ({}) }

  },

  emits: ['expand', 'collapse'],
  methods: {
    onPanelClick(e) {
      if (this.isExpanded) return
      e.stopPropagation()
      const tag = e.target?.tagName
      if (tag === 'BUTTON') return
      if (e.target?.closest?.('.dock-chart')) return
      this.$emit('expand')
    },
    onChartClick(e) {
      if (this.isExpanded) return
      e.stopPropagation()
      if (!this.isFront) this.$emit('expand')
    },
    onTitleClick() {
      if (!this.isExpanded) this.$emit('expand')
    }
  }
}

</script>



<style scoped>

.dock-panel {
  position: relative;
  min-height: 0;
  overflow: hidden;
  border-radius: 14px;
  border: 1px solid rgba(255, 255, 255, 0.72);
  background:
    linear-gradient(155deg, rgba(255, 255, 255, 0.94) 0%, rgba(248, 252, 255, 0.82) 48%, rgba(236, 248, 255, 0.88) 100%);
  box-shadow:
    0 14px 40px rgba(26, 122, 168, 0.1),
    0 2px 8px rgba(40, 90, 130, 0.05),
    inset 0 1px 0 rgba(255, 255, 255, 0.95),
    inset 0 -1px 0 rgba(26, 163, 216, 0.06);
  backdrop-filter: blur(10px) saturate(1.15);
  -webkit-backdrop-filter: blur(10px) saturate(1.15);
  transition: box-shadow 0.28s ease, border-color 0.28s ease;
}

.dock-panel::before {
  content: '';
  position: absolute;
  inset: 0;
  border-radius: inherit;
  pointer-events: none;
  z-index: 0;
  background:
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) left 10px top 10px / 14px 2px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) left 10px top 10px / 2px 14px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) right 10px top 10px / 14px 2px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) right 10px top 10px / 2px 14px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) left 10px bottom 10px / 14px 2px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) left 10px bottom 10px / 2px 14px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) right 10px bottom 10px / 14px 2px no-repeat,
    linear-gradient(var(--title-accent, #1aa3d8), var(--title-accent, #1aa3d8)) right 10px bottom 10px / 2px 14px no-repeat;
  opacity: 0.42;
}

.dock-panel.panel-front:not(.panel-expanded) {
  border-color: rgba(255, 255, 255, 0.88);
  box-shadow:
    0 18px 48px rgba(26, 122, 168, 0.14),
    0 0 0 1px rgba(26, 163, 216, 0.1),
    inset 0 1px 0 rgba(255, 255, 255, 0.98);
}

.dock-panel.panel-front:not(.panel-expanded):hover {
  box-shadow:
    0 22px 52px rgba(26, 122, 168, 0.18),
    0 0 28px rgba(26, 163, 216, 0.08),
    0 0 0 1px rgba(26, 163, 216, 0.16),
    inset 0 1px 0 rgba(255, 255, 255, 1);
}

.dock-panel.panel-expanded {
  border-radius: 18px;
  border-color: rgba(255, 255, 255, 0.9);
  box-shadow:
    0 24px 64px rgba(26, 122, 168, 0.16),
    0 0 0 1px rgba(26, 163, 216, 0.14),
    inset 0 1px 0 rgba(255, 255, 255, 1);
}

.dock-inner {
  position: relative;
  z-index: 1;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding-top: 2px;
}

.sci-fi-title {
  flex-shrink: 0;
  margin: 5px 7px 7px !important;
  padding: 7px 14px 7px 22px !important;
  font-size: 17px !important;
  letter-spacing: 0.4px !important;
  border: 1px solid rgba(26, 163, 216, 0.12) !important;
  border-radius: 10px;
  background:
    linear-gradient(90deg, rgba(230, 246, 255, 0.82), rgba(255, 255, 255, 0.92) 42%, rgba(248, 252, 255, 0.86)) !important;
  box-shadow:
    inset 0 1px 0 rgba(255, 255, 255, 0.9),
    0 2px 10px rgba(26, 163, 216, 0.05);
  overflow: hidden;
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
}

.panel-front .sci-fi-title {

  font-size: 21px !important;

}

.panel-expanded .sci-fi-title {

  font-size: 34px !important;

  padding: 14px 24px 14px 34px !important;

  margin: 8px 12px 14px !important;

}

.panel-expanded .title-text {

  max-width: 88%;

  line-height: 1.4;

}

.panel-expanded .title-led {

  left: 14px;

  width: 11px;

  height: 11px;

}

.panel-expanded .title-close {

  width: 36px;

  height: 36px;

  font-size: 26px;

}

.title-scan {

  position: absolute;

  left: 0;

  top: 0;

  bottom: 0;

  width: 3px;

  background: linear-gradient(180deg, transparent, rgba(26, 163, 216, 0.6), transparent);

  animation: scan-pulse 2.4s ease-in-out infinite;

}

.title-led {

  position: absolute;

  left: 11px;

  top: 50%;

  width: 8px;

  height: 8px;

  transform: translateY(-50%) rotate(45deg);

  background: var(--title-accent, #1aa3d8);

  box-shadow: 0 0 8px var(--title-accent, #1aa3d8);

}

.title-clickable {

  cursor: pointer;

}

.title-text {

  font-weight: 700;

  color: #0a3042;

  text-shadow: 0 0 1px rgba(255, 255, 255, 0.9);

  white-space: nowrap;

  overflow: hidden;

  text-overflow: ellipsis;

  max-width: 70%;

  line-height: 1.35;

}

.title-line {

  flex: 1;

  height: 1px;

  margin: 0 8px;

  min-width: 16px;

  background: linear-gradient(90deg, rgba(26, 163, 216, 0.45), transparent);

}

.title-close {

  flex-shrink: 0;

  width: 26px;

  height: 26px;

  border: 1px solid rgba(26, 163, 216, 0.45);

  border-radius: 4px;

  background: rgba(255, 255, 255, 0.9);

  color: #1488b8;

  font-size: 18px;

  line-height: 1;

  cursor: pointer;

  margin-left: 6px;

}

.title-close:hover {

  background: rgba(236, 248, 255, 0.95);

}

.dock-panel[data-module="consume"] { --title-accent: #e05460; }

.dock-panel[data-module="top"] { --title-accent: #1488c4; }

.dock-panel[data-module="group"] { --title-accent: #1aa3d8; }

.dock-panel[data-module="budget"] { --title-accent: #d4a017; }

.dock-panel[data-module="stockForm"] { --title-accent: #22b87a; }

.dock-panel[data-module="month"] { --title-accent: #7c5ce7; }

.dock-panel[data-module="fee"] { --title-accent: #d44890; }

.dock-chart {

  flex: 1;

  min-height: 0;

  width: 100%;

  opacity: 1;

  cursor: pointer;

}

.dock-chart.is-expanded {

  opacity: 1;

  cursor: default;

}

.dock-chart.is-front {

  opacity: 1;

  cursor: pointer;

}

.dock-chart {
  margin: 0 7px 7px;
  border-radius: 10px;
  overflow: hidden;
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.62), rgba(248, 252, 255, 0.38));
  border: 1px solid rgba(26, 163, 216, 0.08);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.7);
}

.dock-chart :deep(.chart) {

  width: 100%;

  height: 100%;

  min-height: 100px;

}

.panel-expanded .dock-chart {

  margin: 0 12px 12px;

}

.panel-expanded .dock-chart :deep(.chart) {

  min-height: 420px;

  pointer-events: auto !important;

}

.panel-expanded.panel-back .dock-chart :deep(.chart) {

  min-height: 420px;

  pointer-events: auto !important;

}

.panel-back {
  border-color: rgba(255, 255, 255, 0.55);
  box-shadow:
    0 6px 20px rgba(40, 90, 130, 0.07),
    inset 0 1px 0 rgba(255, 255, 255, 0.75) !important;
  backdrop-filter: blur(6px);
  -webkit-backdrop-filter: blur(6px);
  background: linear-gradient(160deg, rgba(255, 255, 255, 0.8), rgba(240, 248, 255, 0.72));
}

.panel-back::before {
  opacity: 0.22;
}

.panel-back .sci-fi-title {

  margin: 2px 4px 4px !important;

  padding: 4px 8px 4px 14px !important;

  font-size: 11px !important;

}

.panel-back .title-scan,

.panel-back .title-line,

.panel-back .title-led {

  display: none;

}

.panel-back .title-text {

  max-width: 100%;

  font-size: 11px !important;

}

.panel-back .dock-chart {

  margin: 0 4px 4px;

}

.panel-back .dock-chart :deep(.chart) {

  min-height: 48px;

  pointer-events: none;

}

@keyframes scan-pulse {

  0%, 100% { opacity: 0.4; }

  50% { opacity: 1; }

}

</style>


