<template>
  <div class="pva-th-with-filter" @click.stop>
    <span class="pva-th-label">{{ label }}</span>
    <el-popover
      placement="bottom-end"
      :width="280"
      trigger="click"
      :focus-on-show="true"
      @show="onPopoverShow"
    >
      <template #reference>
        <span
          class="pva-th-filter-trigger"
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

<script>
import { Filter } from '@element-plus/icons-vue'
import { PVA_FILTER_EMPTY, pvaFilterDisplayLabel } from './pvaEditColumnFilter'

export default {
  name: 'PvaColumnHeaderFilter',
  components: { Filter },
  props: {
    columnField: { type: String, required: true },
    label: { type: String, default: '' },
    filterKeys: { type: Array, default: () => [] },
    selectedValues: { type: Array, default: () => [] },
    emptyToken: { type: String, default: PVA_FILTER_EMPTY }
  },
  emits: ['filter-commit'],
  data() {
    return {
      searchText: '',
      draft: new Set(),
      commitSuppressed: false
    }
  },
  computed: {
    isFilterIconActive() {
      return Array.isArray(this.selectedValues) && this.selectedValues.length > 0
    },
    draftAsArray: {
      get() {
        return Array.from(this.draft || [])
      },
      set(arr) {
        this.draft = new Set(arr || [])
      }
    },
    visibleOptions() {
      const keys = this.filterKeys || []
      const q = (this.searchText || '').trim().toLowerCase()
      if (!q) return keys
      return keys.filter((k) => this.displayKey(k).toLowerCase().includes(q))
    },
    isDraftAllSelected() {
      const full = this.filterKeys || []
      if (!full.length) return false
      const d = this.draft || new Set()
      if (d.size !== full.length) return false
      return full.every((k) => d.has(k))
    }
  },
  methods: {
    displayKey(k) {
      return pvaFilterDisplayLabel(k, this.emptyToken)
    },
    onPopoverShow() {
      this.commitSuppressed = true
      const full = this.filterKeys || []
      const sel = this.selectedValues || []
      if (!sel.length) {
        this.draft = new Set(full)
      } else {
        this.draft = new Set(sel)
      }
      this.searchText = ''
      this.$nextTick(() => {
        this.commitSuppressed = false
      })
    },
    commit() {
      if (this.commitSuppressed) return
      const full = this.filterKeys || []
      const d = this.draft || new Set()
      if (!full.length) {
        this.$emit('filter-commit', { field: this.columnField, values: null })
        return
      }
      if (d.size === 0 || (d.size === full.length && full.every((k) => d.has(k)))) {
        this.$emit('filter-commit', { field: this.columnField, values: null })
        return
      }
      this.$emit('filter-commit', { field: this.columnField, values: Array.from(d) })
    },
    onCheckboxChange() {
      this.commit()
    },
    toggleSelectAll() {
      const full = this.filterKeys || []
      if (this.isDraftAllSelected) {
        this.draft = new Set()
      } else {
        this.draft = new Set(full)
      }
      this.commit()
    }
  }
}
</script>

<style scoped>
.pva-th-with-filter {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  width: 100%;
  min-width: 0;
}
.pva-th-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
}
.pva-th-filter-trigger {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: 4px;
  cursor: pointer;
  color: #8c9bab;
}
.pva-th-filter-trigger:hover {
  background: rgba(53, 86, 111, 0.08);
  color: #35566f;
}
.pva-th-filter-trigger.is-active {
  color: #1890ff;
  background: rgba(24, 144, 255, 0.1);
}
.detail-header-filter-panel {
  max-width: 100%;
}
.detail-header-filter-search {
  margin-bottom: 8px;
}
.detail-header-filter-actions {
  margin-bottom: 6px;
}
.detail-header-filter-list {
  max-height: 240px;
  overflow: auto;
}
.detail-header-filter-row {
  padding: 2px 0;
}
</style>
