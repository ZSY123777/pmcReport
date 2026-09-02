<template>
  <div class="status-board" :class="{ 'status-board-in-header': inHeader }">
    <button
      v-for="card in cards"
      :key="card.key"
      type="button"
      class="status-board-card"
      :class="[{ active: activeKey === card.key }, card.tone]"
      @click="$emit('card-click', card)">
      <span class="status-board-icon">
        <el-icon><component :is="card.icon" /></el-icon>
      </span>
      <span class="status-board-meta">
        <span class="status-board-label">{{ card.label }}</span>
        <span class="status-board-value">{{ card.count }}</span>
        <span v-if="card.key === 'all'" class="status-board-sub">按单据数</span>
      </span>
    </button>
  </div>
</template>

<script setup>
defineProps({
  cards: { type: Array, required: true },
  activeKey: { type: String, default: '' },
  inHeader: { type: Boolean, default: true }
})

defineEmits(['card-click'])
</script>

<style scoped>
.status-board {
  display: flex;
  flex-wrap: nowrap;
  gap: 6px;
  align-items: center;
  min-width: 0;
}

.status-board-in-header {
  padding: 0;
  background: transparent;
  border: none;
  width: fit-content;
  max-width: 720px;
  margin-left: auto;
  margin-right: 0;
}

.status-board-card {
  flex: 1 1 0;
  min-width: 88px;
  max-width: 120px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 10px;
  border: 1px solid var(--out-border, #e8e0d4);
  border-radius: var(--out-radius-sm, 8px);
  background: var(--out-surface, #fffdf8);
  cursor: pointer;
  text-align: left;
  font-family: inherit;
  line-height: 1;
  transition: border-color 0.2s ease, box-shadow 0.2s ease, background 0.2s ease;
  box-shadow: none;
}

.status-board-card:hover {
  border-color: rgba(0, 0, 0, 0.12);
  box-shadow: 0 1px 3px rgba(80, 60, 30, 0.08);
}

.status-board-card:active {
  transform: scale(0.97);
}

.status-board-card.active {
  border-color: rgba(184, 149, 106, 0.35);
  background: var(--out-primary-soft, rgba(184, 149, 106, 0.12));
  box-shadow: 0 0 0 1px rgba(184, 149, 106, 0.18);
}

.status-board-icon {
  flex: 0 0 auto;
  width: 22px;
  height: 22px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  align-self: center;
  background: rgba(0, 0, 0, 0.04);
  color: var(--out-text-tertiary, #8a8278);
  font-size: 12px;
  line-height: 1;
}

.status-board-icon :deep(.el-icon) {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  line-height: 1;
}

.status-board-card.tone-pending .status-board-icon {
  background: rgba(255, 149, 0, 0.14);
  color: #ff9500;
}
.status-board-card.tone-processing .status-board-icon {
  background: var(--out-primary-soft, rgba(184, 149, 106, 0.12));
  color: var(--out-primary, #b8956a);
}
.status-board-card.tone-customs .status-board-icon {
  background: rgba(90, 200, 250, 0.18);
  color: #32ade6;
}
.status-board-card.tone-done .status-board-icon {
  background: rgba(52, 199, 89, 0.14);
  color: #34c759;
}
.status-board-card.tone-total .status-board-icon {
  background: rgba(0, 0, 0, 0.05);
  color: var(--out-text-secondary, #6b6458);
}

.status-board-meta {
  display: inline-flex;
  flex-direction: row;
  align-items: center;
  gap: 4px;
  min-width: 0;
  line-height: 1;
}

.status-board-label {
  font-size: 11px;
  color: var(--out-text-tertiary, #8a8278);
  line-height: 1;
  font-weight: 500;
  letter-spacing: 0.01em;
  white-space: nowrap;
}

.status-board-value {
  font-size: 17px;
  line-height: 1;
  font-weight: 670;
  letter-spacing: -0.03em;
  font-variant-numeric: tabular-nums;
  font-family: var(--out-font, inherit);
}

.status-board-sub {
  display: none;
}

.status-board-card.tone-total .status-board-value {
  color: var(--out-text, #3d3830);
}
.status-board-card.tone-pending .status-board-value {
  color: #c93400;
}
.status-board-card.tone-processing .status-board-value {
  color: var(--out-primary-strong, #a67c52);
}
.status-board-card.tone-customs .status-board-value {
  color: #0891b2;
}
.status-board-card.tone-done .status-board-value {
  color: #248a3d;
}
</style>
