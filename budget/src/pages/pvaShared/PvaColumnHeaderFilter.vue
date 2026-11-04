<template>
  <div class="pva-th-with-filter" @click.stop>
    <span class="pva-th-label">{{ label }}</span>
    <el-popover
      v-model:visible="popoverVisible"
      placement="bottom-end"
      :width="300"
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
      <div class="detail-header-filter-panel" @mousedown.stop @keydown.esc.stop="cancelAndClose">
        <el-input
          ref="searchInput"
          v-model="searchText"
          size="small"
          clearable
          placeholder="搜索选项；回车按当前列表应用"
          class="detail-header-filter-search"
          @keyup.enter.prevent="applySearchAndCommit"
        />
        <div class="detail-header-filter-list">
          <div class="detail-header-filter-row select-all-row" @mousedown.stop.prevent>
            <el-checkbox
              :model-value="visibleAllChecked"
              :indeterminate="visibleAllIndeterminate"
              @change="onVisibleSelectAllChange"
            >
              (全选)
            </el-checkbox>
          </div>
          <el-checkbox-group v-model="draftAsArray" @change="onDraftChange">
            <div
              v-for="opt in visibleOptions"
              :key="String(opt)"
              class="detail-header-filter-row"
            >
              <el-checkbox :label="opt">{{ displayKey(opt) }}</el-checkbox>
            </div>
          </el-checkbox-group>
        </div>
        <p v-if="filterOptionsTruncated" class="detail-header-filter-hint">
          共 {{ filterKeys.length }} 项，已展示前 400 项，请用上方搜索缩小
        </p>
        <div class="detail-header-filter-footer" @mousedown.stop.prevent @click.stop>
          <el-button size="small" @mousedown.prevent @click.stop="clearColumnFilter">清除筛选</el-button>
          <el-button size="small" type="primary" @mousedown.prevent @click.stop="closePanel">关闭</el-button>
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
    /** null=该列未筛；[]=筛完无结果；非空数组=只保留这些值 */
    selectedValues: { type: Array, default: null },
    emptyToken: { type: String, default: PVA_FILTER_EMPTY }
  },
  emits: ['filter-commit'],
  beforeUnmount() {
    clearTimeout(this._commitTimer)
  },
  data() {
    return {
      popoverVisible: false,
      searchText: '',
      draft: new Set(),
      snapshotDraft: new Set(),
      _commitTimer: null,
      commitSuppressed: false
    }
  },
  computed: {
    isFilterIconActive() {
      return this.selectedValues !== null && this.selectedValues !== undefined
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
      if (q) {
        return keys.filter((k) => this.displayKey(k).toLowerCase().includes(q))
      }
      if (keys.length > 400) {
        return keys.slice(0, 400)
      }
      return keys
    },
    filterOptionsTruncated() {
      const keys = this.filterKeys || []
      return !(this.searchText || '').trim() && keys.length > 400
    },
    visibleAllChecked() {
      const vis = this.visibleOptions
      if (!vis.length) return false
      const d = this.draft || new Set()
      return vis.every((k) => d.has(k))
    },
    visibleAllIndeterminate() {
      const vis = this.visibleOptions
      if (!vis.length) return false
      const d = this.draft || new Set()
      let n = 0
      for (let i = 0; i < vis.length; i++) {
        if (d.has(vis[i])) n++
      }
      return n > 0 && n < vis.length
    }
  },
  methods: {
    displayKey(k) {
      return pvaFilterDisplayLabel(k, this.emptyToken)
    },
    onPopoverShow() {
      this.commitSuppressed = true
      const full = this.filterKeys || []
      const sel = this.selectedValues
      if (sel === null || sel === undefined) {
        this.draft = new Set(full)
      } else {
        this.draft = new Set(sel)
      }
      this.snapshotDraft = new Set(this.draft)
      this.searchText = ''
      this.$nextTick(() => {
        this.commitSuppressed = false
        this.$refs.searchInput?.focus?.()
      })
    },
    scheduleCommit() {
      if (this.commitSuppressed) return
      clearTimeout(this._commitTimer)
      this._commitTimer = setTimeout(() => this.commitNow(), 50)
    },
    commitNow() {
      const full = this.filterKeys || []
      const d = this.draft || new Set()
      if (!full.length) {
        this.$emit('filter-commit', { field: this.columnField, values: null })
        return
      }
      if (d.size === 0) {
        this.$emit('filter-commit', { field: this.columnField, values: [] })
        return
      }
      if (d.size === full.length && full.every((k) => d.has(k))) {
        this.$emit('filter-commit', { field: this.columnField, values: null })
        return
      }
      this.$emit('filter-commit', {
        field: this.columnField,
        values: Array.from(d)
      })
    },
    onDraftChange() {
      this.scheduleCommit()
    },
    onVisibleSelectAllChange(checked) {
      const vis = this.visibleOptions || []
      const next = new Set(this.draft || [])
      if (checked) {
        for (const k of vis) next.add(k)
      } else {
        for (const k of vis) next.delete(k)
      }
      this.draft = next
      this.scheduleCommit()
    },
    /** 搜索后回车：只保留当前列表里勾选的值并立刻筛表 */
    applySearchAndCommit() {
      const q = (this.searchText || '').trim()
      if (q) {
        const vis = this.visibleOptions || []
        if (vis.length) {
          this.draft = new Set(vis)
        }
      }
      this.commitNow()
    },
    clearColumnFilter() {
      const full = this.filterKeys || []
      this.draft = new Set(full)
      this.searchText = ''
      this.commitNow()
    },
    closePanel() {
      this.commitNow()
      this.popoverVisible = false
    },
    cancelAndClose() {
      this.commitSuppressed = true
      this.draft = new Set(this.snapshotDraft)
      this.popoverVisible = false
      this.$nextTick(() => {
        this.commitSuppressed = false
      })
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
.detail-header-filter-list {
  max-height: 260px;
  overflow: auto;
  border: 1px solid #eef2f6;
  border-radius: 4px;
  padding: 4px 8px;
}
.detail-header-filter-row {
  padding: 2px 0;
}
.select-all-row {
  border-bottom: 1px solid #eef2f6;
  margin-bottom: 4px;
  padding-bottom: 6px;
  font-weight: 500;
}
.detail-header-filter-hint {
  margin: 8px 0 0;
  font-size: 12px;
  color: #8c9bab;
  line-height: 1.4;
}
.detail-header-filter-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 10px;
}
</style>
