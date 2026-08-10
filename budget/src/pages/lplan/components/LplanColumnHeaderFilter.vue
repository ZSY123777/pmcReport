<template>
  <div class="lplan-th-with-filter" @click.stop>
    <span class="lplan-th-label" @click="onSortAreaClick">
      <template v-if="Array.isArray(label)">
        <div v-for="(line, idx) in label" :key="idx">{{ line }}</div>
      </template>
      <template v-else>{{ label }}</template>
    </span>
    <span
      class="lplan-th-sort-marker"
      :class="`is-${sortOrder || 'none'}`"
      @click="onSortAreaClick"
    >
      <span class="sort-arrow up">▲</span>
      <span class="sort-arrow down">▼</span>
    </span>
    <el-popover
      placement="bottom-end"
      :width="280"
      trigger="click"
      :focus-on-show="true"
      @show="onPopoverShow"
    >
      <template #reference>
        <span
          class="lplan-th-filter-trigger"
          :class="{ 'is-active': isFilterIconActive }"
          @click.stop
        >
          <el-icon><Filter /></el-icon>
        </span>
      </template>
      <div class="detail-header-filter-panel" @mousedown.stop>
        <el-input
          v-model="searchText"
          size="small"
          clearable
          placeholder="搜索值"
          class="detail-header-filter-search"
        />
        <div class="detail-header-filter-actions" @mousedown.stop.prevent @click.stop>
          <el-button
            size="small"
            :type="isDraftAllSelected ? 'success' : 'default'"
            :link="!isDraftAllSelected"
            @mousedown.prevent
            @click.stop.prevent="toggleSelectAll"
          >全选</el-button>
        </div>
        <div class="detail-header-filter-list">
          <el-checkbox-group v-model="draftAsArray" @change="onCheckboxChange">
            <div
              v-for="opt in visibleOptions"
              :key="String(opt)"
              class="detail-header-filter-row"
            >
              <el-checkbox :label="opt">{{ displayKey(opt) }}</el-checkbox>
            </div>
          </el-checkbox-group>
        </div>
      </div>
    </el-popover>
  </div>
</template>

<script setup>
import { ref, computed, nextTick } from 'vue'
import { Filter } from '@element-plus/icons-vue'

const props = defineProps({
  columnProp: { type: String, required: true },
  label: { type: [String, Array], default: '' },
  /** 已排序的唯一筛选项（含空白占位 token） */
  filterKeys: { type: Array, default: () => [] },
  /** 当前已提交的筛选值；空数组表示该列未筛选 */
  selectedValues: { type: Array, default: () => [] },
  sortOrder: { type: String, default: null },
  /** 与父组件 LPLAN_HEADER_FILTER_EMPTY 一致 */
  emptyToken: { type: String, required: true }
})

const emit = defineEmits(['sort-click', 'filter-commit'])

const searchText = ref('')
const draft = ref(new Set())
const commitSuppressed = ref(false)

const isFilterIconActive = computed(() => {
  const v = props.selectedValues
  return Array.isArray(v) && v.length > 0
})

const draftAsArray = computed({
  get () {
    return Array.from(draft.value || [])
  },
  set (arr) {
    draft.value = new Set(arr || [])
  }
})

const visibleOptions = computed(() => {
  const keys = props.filterKeys || []
  const q = (searchText.value || '').trim().toLowerCase()
  if (!q) return keys
  return keys.filter((k) => displayKey(k).toLowerCase().includes(q))
})

function displayKey (k) {
  return k === props.emptyToken ? '(空白)' : String(k)
}

function onPopoverShow () {
  commitSuppressed.value = true
  const full = props.filterKeys || []
  const sel = props.selectedValues || []
  if (!sel.length) {
    draft.value = new Set(full)
  } else {
    draft.value = new Set(sel)
  }
  searchText.value = ''
  nextTick(() => {
    commitSuppressed.value = false
  })
}

const isDraftAllSelected = computed(() => {
  const full = props.filterKeys || []
  if (!full.length) return false
  const d = draft.value || new Set()
  if (d.size !== full.length) return false
  return full.every((k) => d.has(k))
})

function commit () {
  if (commitSuppressed.value) return
  const full = props.filterKeys || []
  const d = draft.value || new Set()
  if (!full.length) {
    emit('filter-commit', { prop: props.columnProp, values: null })
    return
  }
  if (d.size === 0 || (d.size === full.length && full.every((k) => d.has(k)))) {
    emit('filter-commit', { prop: props.columnProp, values: null })
    return
  }
  emit('filter-commit', { prop: props.columnProp, values: Array.from(d) })
}

function onCheckboxChange () {
  commit()
}

function toggleSelectAll () {
  const full = props.filterKeys || []
  if (isDraftAllSelected.value) {
    draft.value = new Set()
  } else {
    draft.value = new Set(full)
  }
  commit()
}

function onSortAreaClick (e) {
  e.stopPropagation()
  emit('sort-click')
}
</script>

<style scoped>
.lplan-th-with-filter {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  width: 100%;
  min-width: 0;
}
.lplan-th-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  cursor: pointer;
}
.lplan-th-sort-marker {
  flex-shrink: 0;
  display: inline-flex;
  flex-direction: column;
  justify-content: center;
  gap: 0;
  margin-left: 2px;
  color: #c0c4cc;
  line-height: 12px;
  font-size: 13px;
  user-select: none;
  cursor: pointer;
}
.lplan-th-sort-marker .sort-arrow {
  display: block;
  height: 12px;
}
.lplan-th-sort-marker.is-asc .sort-arrow.up {
  color: #409eff;
}
.lplan-th-sort-marker.is-desc .sort-arrow.down {
  color: #409eff;
}
.lplan-th-filter-trigger {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  cursor: pointer;
  padding: 1px;
  border-radius: 2px;
  color: #909399;
  line-height: 1;
}
.lplan-th-filter-trigger:hover {
  color: #409eff;
  background: rgba(64, 158, 255, 0.08);
}
.lplan-th-filter-trigger.is-active {
  color: #409eff;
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
