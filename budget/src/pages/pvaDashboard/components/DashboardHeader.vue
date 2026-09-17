<template>
  <div class="dash-head-wrap">
    <header class="dash-head">
      <div class="head-side">
        <span class="clock">{{ clock }}</span>
        <span class="chip">版本 {{ versionNo || '—' }}</span>
        <span class="chip">{{ mcScope }}</span>
      </div>
      <h1 class="dash-title">
        <span class="title-wing" aria-hidden="true"></span>
        <span class="title-plaque">项目价值分析</span>
        <span class="title-wing title-wing-r" aria-hidden="true"></span>
      </h1>
      <div class="head-side head-right">
        <el-select
          :model-value="versionNo"
          filterable
          size="small"
          class="ver-select"
          @update:model-value="$emit('update:versionNo', $event)"
          @change="$emit('change-version')"
        >
          <el-option v-for="item in versionOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-button type="primary" size="small" :loading="loading" @click="$emit('refresh')">刷新</el-button>
      </div>
    </header>
    <DashboardKpiHub v-if="kpi" :kpi="kpi" />
  </div>
</template>
<script>
import DashboardKpiHub from './DashboardKpiHub.vue'

export default {
  name: 'DashboardHeader',
  components: { DashboardKpiHub },
  props: {
    clock: { type: String, default: '' },
    versionNo: { type: String, default: '' },
    versionOptions: { type: Array, default: () => [] },
    mcScope: { type: String, default: '' },
    loading: { type: Boolean, default: false },
    kpi: { type: Object, default: null }
  },
  emits: ['update:versionNo', 'change-version', 'refresh']
}
</script>
<style scoped>
.dash-head-wrap {
  margin-bottom: 2px;
  border: 1px solid rgba(26, 163, 216, 0.2);
  border-radius: 10px;
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.78), rgba(236, 248, 255, 0.52));
  box-shadow:
    0 10px 28px rgba(40, 100, 140, 0.09),
    inset 0 1px 0 rgba(255, 255, 255, 0.9);
  backdrop-filter: blur(8px);
  -webkit-backdrop-filter: blur(8px);
  position: relative;
  z-index: 12;
  overflow: hidden;
}
.dash-head {
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 12px;
  padding: 4px 16px;
  margin-bottom: 0;
  border: none;
  background: transparent;
  box-shadow: none;
}
</style>