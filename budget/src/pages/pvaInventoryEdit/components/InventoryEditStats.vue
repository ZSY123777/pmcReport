<template>
  <section class="inv-stats">
    <div class="inv-stat">
      <span class="inv-stat-value">{{ totalRows }}</span>
      <span class="inv-stat-label">总行数</span>
    </div>
    <div class="inv-stat">
      <span class="inv-stat-value">{{ filteredRows }}</span>
      <span class="inv-stat-label">筛选后</span>
    </div>
    <div class="inv-stat" :class="{ 'is-warn': dirtyCount > 0 }">
      <span class="inv-stat-value">{{ dirtyCount }}</span>
      <span class="inv-stat-label">未保存</span>
    </div>
    <div v-if="foreignSubmitCount" class="inv-stat is-alert">
      <span class="inv-stat-value">{{ foreignSubmitCount }}</span>
      <span class="inv-stat-label">他人改动</span>
    </div>
    <div class="inv-stat inv-stat-hint">
      <span class="inv-stat-label">本页 {{ visibleRows }} 条</span>
      <span v-if="!versionEditable" class="inv-stat-note">仅提交版本 {{ currentMonthVersion }} 可改（更早版本已锁）</span>
    </div>
    <div class="inv-stat inv-stat-legend">
      <span class="legend-swatch"></span>
      <span class="inv-stat-label">黄色列可修改</span>
    </div>
  </section>
</template>

<script>
export default {
  name: 'InventoryEditStats',
  props: {
    totalRows: { type: Number, default: 0 },
    filteredRows: { type: Number, default: 0 },
    dirtyCount: { type: Number, default: 0 },
    foreignSubmitCount: { type: Number, default: 0 },
    visibleRows: { type: Number, default: 0 },
    versionEditable: { type: Boolean, default: false },
    currentMonthVersion: { type: String, default: '' }
  }
}
</script>

<style scoped>
.inv-stats {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  flex-shrink: 0;
}

.inv-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 88px;
  padding: 8px 14px;
  border-radius: 10px;
  background: #fff;
  border: 1px solid #e6edf5;
}

.inv-stat-value {
  font-size: 20px;
  font-weight: 700;
  color: #2f5573;
  line-height: 1.1;
}

.inv-stat-label {
  font-size: 11px;
  color: #8a9bab;
}

.inv-stat.is-warn .inv-stat-value { color: #d48806; }
.inv-stat.is-alert .inv-stat-value { color: #d46b08; }
.inv-stat.is-alert { border-color: #ffd8bf; background: #fff7e6; }

.inv-stat-hint {
  margin-left: auto;
  justify-content: center;
  min-width: auto;
  background: transparent;
  border-color: transparent;
  padding-left: 0;
}

.inv-stat-note {
  font-size: 11px;
  color: #a0aec0;
}

.inv-stat-legend {
  flex-direction: row;
  align-items: center;
  gap: 8px;
  min-width: auto;
  background: #fffbe6;
  border-color: #ffe58f;
}

.legend-swatch {
  width: 14px;
  height: 14px;
  border-radius: 3px;
  background: #fff1b8;
  border: 1px solid #fadb14;
  flex-shrink: 0;
}

@media (max-width: 960px) {
  .inv-stat-hint { margin-left: 0; width: 100%; }
}
</style>
