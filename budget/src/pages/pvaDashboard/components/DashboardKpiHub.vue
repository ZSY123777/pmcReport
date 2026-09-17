<template>
  <div class="kpi-strip">
    <div class="kpi-main">
      <span class="kpi-label">价值合计</span>
      <span class="kpi-value">{{ formatYi(kpi.total) }}</span>
      <span class="kpi-unit">百万元</span>
    </div>
    <span class="kpi-divider" aria-hidden="true"></span>
    <div class="kpi-item kpi-stock">
      <em>库存</em>
      <b>{{ formatYi(kpi.stock) }}</b>
    </div>
    <div class="kpi-item kpi-wip">
      <em>WIP</em>
      <b>{{ formatYi(kpi.wip) }}</b>
    </div>
    <div class="kpi-item kpi-opo">
      <em>OPO</em>
      <b>{{ formatYi(kpi.opo) }}</b>
    </div>
  </div>
</template>

<script>
import { formatValue as formatYi } from '../dashboard/utils'

export default {
  name: 'DashboardKpiHub',
  props: {
    kpi: { type: Object, required: true }
  },
  methods: { formatYi }
}
</script>

<style scoped>
.kpi-strip {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 14px 18px;
  padding: 6px 20px 8px;
  border-top: 1px solid rgba(26, 163, 216, 0.14);
  background:
    linear-gradient(180deg, rgba(255, 255, 255, 0.62), rgba(236, 248, 255, 0.38));
}
.kpi-main {
  display: flex;
  align-items: baseline;
  gap: 8px;
  padding: 2px 4px;
}
.kpi-label {
  font-size: 13px;
  color: #3d6d86;
  letter-spacing: 1.5px;
  font-weight: 500;
}
.kpi-value {
  font-size: 28px;
  font-weight: 800;
  color: #c8860a;
  font-variant-numeric: tabular-nums;
  line-height: 1;
  text-shadow: 0 0 28px rgba(200, 134, 10, 0.22);
}
.kpi-unit {
  font-size: 12px;
  color: #7a96a8;
  letter-spacing: 0.5px;
}
.kpi-divider {
  width: 1px;
  height: 30px;
  background: linear-gradient(180deg, transparent, rgba(26, 163, 216, 0.4), transparent);
}
.kpi-item {
  display: flex;
  align-items: baseline;
  gap: 6px;
  min-width: 0;
  padding: 4px 14px;
  border-radius: 20px;
  border: 1px solid rgba(26, 163, 216, 0.14);
  background: rgba(255, 255, 255, 0.55);
  box-shadow: inset 0 1px 0 rgba(255, 255, 255, 0.85);
}
.kpi-item em {
  font-size: 11px;
  color: #5a8aa3;
  font-style: normal;
  letter-spacing: 0.5px;
}
.kpi-item b {
  font-size: 15px;
  font-weight: 700;
  font-variant-numeric: tabular-nums;
}
.kpi-stock b { color: #1aa3d8; }
.kpi-wip b { color: #d4a017; }
.kpi-opo b { color: #e26a2c; }
</style>

