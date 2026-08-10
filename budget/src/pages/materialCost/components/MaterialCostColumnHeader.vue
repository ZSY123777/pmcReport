<template>
  <div class="detail-col-header">
    <span class="detail-col-header-label">{{ label }}</span>
    <span class="detail-col-sort-marker" :class="`is-${sortOrder || 'none'}`">
      <span class="sort-arrow up">▲</span>
      <span class="sort-arrow down">▼</span>
    </span>
    <el-popover
      placement="bottom-end"
      :width="280"
      trigger="click"
      :focus-on-show="true"
      @show="$emit('filter-show', columnProp)"
    >
      <template #reference>
        <span
          class="detail-col-filter-trigger"
          :class="{ 'is-active': filterActive }"
          @click.stop
        >
          <el-icon><Filter /></el-icon>
        </span>
      </template>
      <div class="detail-header-filter-panel" @mousedown.stop>
        <el-input
          :model-value="filterSearch"
          size="small"
          clearable
          placeholder="搜索值"
          class="detail-header-filter-search"
          @update:model-value="$emit('update:filterSearch', $event)"
        />
        <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
          <el-button
            size="small"
            :type="draftAllSelected ? 'success' : 'default'"
            :link="!draftAllSelected"
            @mousedown.prevent
            @click.stop.prevent="$emit('toggle-select-all', columnProp)"
          >全选</el-button>
        </div>
        <div class="detail-header-filter-list">
          <el-checkbox-group
            :model-value="draftValues"
            @update:model-value="$emit('update:draftValues', $event)"
            @change="$emit('filter-change', columnProp)"
          >
            <div
              v-for="opt in visibleOptions"
              :key="String(opt)"
              class="detail-header-filter-row"
            >
              <el-checkbox :label="opt">{{ displayFilterKey(opt) }}</el-checkbox>
            </div>
          </el-checkbox-group>
        </div>
      </div>
    </el-popover>
  </div>
</template>

<script setup>
import { Filter } from '@element-plus/icons-vue'

const props = defineProps({
  columnProp: { type: String, required: true },
  label: { type: String, default: '' },
  sortOrder: { type: String, default: '' },
  filterActive: { type: Boolean, default: false },
  filterSearch: { type: String, default: '' },
  draftValues: { type: Array, default: () => [] },
  visibleOptions: { type: Array, default: () => [] },
  draftAllSelected: { type: Boolean, default: false },
  emptyToken: { type: String, required: true }
})

defineEmits([
  'filter-show',
  'update:filterSearch',
  'update:draftValues',
  'filter-change',
  'toggle-select-all'
])

function displayFilterKey(k) {
  return k === props.emptyToken ? '(空白)' : String(k)
}
</script>

<style scoped>
.detail-col-header {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 2px;
  width: 100%;
  min-width: 0;
}
.detail-col-header-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.detail-col-sort-marker {
  flex-shrink: 0;
  display: inline-flex;
  flex-direction: column;
  justify-content: center;
  gap: 0;
  margin-left: 2px;
  color: #606266;
  line-height: 8px;
  font-size: 10px;
  user-select: none;
}
.detail-col-sort-marker .sort-arrow {
  display: block;
  height: 8px;
  font-size: 10px;
  transform: scale(0.85);
  transform-origin: center;
  color: #606266;
}
.detail-col-sort-marker.is-asc .sort-arrow.up {
  color: #1677ff;
}
.detail-col-sort-marker.is-desc .sort-arrow.down {
  color: #1677ff;
}
.detail-col-filter-trigger {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 0 1px;
  border-radius: 2px;
  color: #606266;
  line-height: 1;
}
.detail-col-filter-trigger .el-icon {
  font-size: 12px;
  color: #606266;
}
.detail-col-filter-trigger:hover {
  color: #1677ff;
  background: rgba(22, 119, 255, 0.12);
}
.detail-col-filter-trigger:hover .el-icon {
  color: #1677ff;
}
.detail-col-filter-trigger.is-active {
  color: #1677ff;
}
.detail-col-filter-trigger.is-active .el-icon {
  color: #1677ff;
}
.detail-header-filter-panel {
  padding: 0 2px;
}
.detail-header-filter-search {
  width: 100%;
}
.detail-header-filter-actions {
  display: flex;
  justify-content: flex-start;
  gap: 12px;
  margin-top: 8px;
}
.detail-header-filter-list {
  max-height: 260px;
  overflow: auto;
  margin: 8px 0;
  padding-right: 4px;
}
.detail-header-filter-row {
  line-height: 1.5;
}
</style>
