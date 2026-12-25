<template>
  <div class="mq-page">
    <header class="mq-header">
      <h1>{{ title }}</h1>
      <div class="mq-actions">
        <el-button type="primary" :loading="querying" @click="handleQuery">查询</el-button>
        <el-button :loading="exporting" @click="handleExport">导出</el-button>
      </div>
    </header>

    <section class="mq-table-wrap">
      <el-table
        v-loading="querying"
        :data="rows"
        border
        size="small"
        height="100%"
        class="mq-table"
        empty-text="暂无数据"
      >
        <el-table-column
          v-for="col in columns"
          :key="col"
          :prop="col"
          :label="col"
          min-width="140"
          show-overflow-tooltip
        >
          <template #header>
            <div class="mq-col-header">
              <span class="mq-col-label" :title="col">{{ col }}</span>
              <el-popover
                placement="bottom-end"
                :width="280"
                trigger="click"
                @show="onFilterShow(col)"
              >
                <template #reference>
                  <span
                    class="mq-filter-trigger"
                    :class="{ 'is-active': isFilterActive(col) }"
                    @click.stop
                  >
                    <el-icon><Filter /></el-icon>
                  </span>
                </template>
                <div class="mq-filter-panel" @mousedown.stop>
                  <el-input
                    v-model="filterSearch"
                    size="small"
                    clearable
                    placeholder="输入筛选"
                    @input="onFilterSearchInput"
                  />
                  <div class="mq-filter-actions">
                    <el-button size="small" link @click="toggleSelectAll">全选</el-button>
                    <el-button size="small" type="primary" @click="applyFilter(col)">确定</el-button>
                    <el-button size="small" @click="clearFilter(col)">清除</el-button>
                  </div>
                  <p v-if="filterTruncated" class="mq-filter-tip">仅显示前 200 项，请继续输入缩小范围</p>
                  <div v-loading="filterLoading" class="mq-filter-list">
                    <el-checkbox-group v-model="filterDraft">
                      <div v-for="opt in filterOptions" :key="optKey(opt)" class="mq-filter-row">
                        <el-checkbox :label="toDraftValue(opt)">{{ displayOption(opt) }}</el-checkbox>
                      </div>
                    </el-checkbox-group>
                  </div>
                </div>
              </el-popover>
            </div>
          </template>
        </el-table-column>
      </el-table>
    </section>

    <footer class="mq-pager">
      <span>共 {{ total }} 条</span>
      <el-pagination
        background
        layout="sizes, prev, pager, next"
        :total="total"
        :page-size="pageSize"
        :current-page="page"
        :page-sizes="[100, 200, 500]"
        @size-change="onPageSizeChange"
        @current-change="onPageChange"
      />
    </footer>
  </div>
</template>

<script>
import { Filter } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import {
  downloadBlob,
  exportMirrorTable,
  queryMirrorOptions,
  queryMirrorTable,
  resolveFileNameFromDisposition
} from './api'

export default {
  name: 'MirrorQueryHome',
  components: { Filter },
  props: {
    tableKey: { type: String, required: true },
    title: { type: String, required: true }
  },
  data() {
    return {
      columns: [],
      rows: [],
      total: 0,
      page: 1,
      pageSize: 100,
      querying: false,
      exporting: false,
      filters: {},
      likes: {},
      filterColumn: '',
      filterSearch: '',
      filterOptions: [],
      filterDraft: [],
      filterLoading: false,
      filterTruncated: false,
      filterSearchTimer: null
    }
  },
  mounted() {
    this.handleQuery()
  },
  beforeUnmount() {
    if (this.filterSearchTimer) {
      clearTimeout(this.filterSearchTimer)
    }
  },
  methods: {
    payload() {
      return {
        page: this.page,
        pageSize: this.pageSize,
        filters: this.filters,
        likes: this.likes
      }
    },
    async handleQuery() {
      this.querying = true
      try {
        const res = await queryMirrorTable(this.tableKey, this.payload())
        if (res.data?.code !== 200) {
          throw new Error(res.data?.message || '查询失败')
        }
        const data = res.data.data || {}
        this.columns = data.columns || []
        this.rows = data.rows || []
        this.total = Number(data.total || 0)
        this.page = Number(data.page || this.page)
        this.pageSize = Number(data.pageSize || this.pageSize)
      } catch (e) {
        ElMessage.error(e.message || '查询失败')
      } finally {
        this.querying = false
      }
    },
    async handleExport() {
      this.exporting = true
      try {
        const res = await exportMirrorTable(this.tableKey, {})
        const name = resolveFileNameFromDisposition(
          res.headers?.['content-disposition'],
          `${this.title}.xlsx`
        )
        downloadBlob(res.data, name)
      } catch (e) {
        ElMessage.error(e.message || '导出失败')
      } finally {
        this.exporting = false
      }
    },
    onPageSizeChange(size) {
      this.pageSize = size
      this.page = 1
      this.handleQuery()
    },
    onPageChange(page) {
      this.page = page
      this.handleQuery()
    },
    isFilterActive(col) {
      return Array.isArray(this.filters[col]) || !!this.likes[col]
    },
    optKey(opt) {
      return opt === '' ? '__empty__' : String(opt)
    },
    displayOption(opt) {
      return opt === '' ? '(空白)' : String(opt)
    },
    toDraftValue(opt) {
      return opt === '' ? '__MQ_EMPTY__' : String(opt)
    },
    fromDraftValue(opt) {
      return opt === '__MQ_EMPTY__' ? '' : String(opt)
    },
    async onFilterShow(col) {
      this.filterColumn = col
      this.filterSearch = this.likes[col] || ''
      this.filterDraft = Array.isArray(this.filters[col])
        ? this.filters[col].map((v) => this.toDraftValue(v))
        : []
      await this.loadFilterOptions()
    },
    onFilterSearchInput() {
      if (this.filterSearchTimer) {
        clearTimeout(this.filterSearchTimer)
      }
      this.filterSearchTimer = setTimeout(() => {
        this.loadFilterOptions()
      }, 250)
    },
    async loadFilterOptions() {
      const col = this.filterColumn
      if (!col) return
      this.filterLoading = true
      try {
        const res = await queryMirrorOptions(this.tableKey, {
          column: col,
          search: this.filterSearch,
          filters: this.filters,
          likes: this.likes
        })
        if (res.data?.code !== 200) {
          throw new Error(res.data?.message || '筛选项读取失败')
        }
        const data = res.data.data || {}
        this.filterOptions = data.values || []
        this.filterTruncated = !!data.truncated
      } catch (e) {
        ElMessage.error(e.message || '筛选项读取失败')
      } finally {
        this.filterLoading = false
      }
    },
    toggleSelectAll() {
      const visible = this.filterOptions.map((opt) => this.toDraftValue(opt))
      const allSelected = visible.length > 0 && visible.every((opt) => this.filterDraft.includes(opt))
      if (allSelected) {
        this.filterDraft = this.filterDraft.filter((opt) => !visible.includes(opt))
      } else {
        const next = new Set(this.filterDraft)
        visible.forEach((opt) => next.add(opt))
        this.filterDraft = [...next]
      }
    },
    applyFilter(col) {
      const selected = this.filterDraft.map((v) => this.fromDraftValue(v))
      const visible = this.filterOptions
      const search = (this.filterSearch || '').trim()
      const allVisibleSelected = visible.length > 0
        && visible.every((opt) => selected.includes(opt))
      const nextFilters = { ...this.filters }
      const nextLikes = { ...this.likes }
      if (selected.length === 1) {
        nextFilters[col] = selected
        delete nextLikes[col]
      } else if (search) {
        nextLikes[col] = search
        delete nextFilters[col]
      } else if (selected.length === 0) {
        ElMessage.warning('请输入筛选，或勾选一项')
        return
      } else {
        ElMessage.warning('请输入筛选，或只勾选一项')
        return
      }
      this.filters = nextFilters
      this.likes = nextLikes
      this.page = 1
      this.handleQuery()
      document.body.click()
    },
    clearFilter(col) {
      const nextFilters = { ...this.filters }
      const nextLikes = { ...this.likes }
      delete nextFilters[col]
      delete nextLikes[col]
      this.filters = nextFilters
      this.likes = nextLikes
      this.page = 1
      this.handleQuery()
      document.body.click()
    }
  }
}
</script>

<style scoped>
.mq-page {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background: #f5f7fa;
  color: #303133;
}
.mq-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
}
.mq-header h1 {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
}
.mq-actions {
  display: flex;
  gap: 8px;
}
.mq-table-wrap {
  flex: 1;
  min-height: 0;
  padding: 12px 16px 0;
}
.mq-table {
  width: 100%;
  background: #fff;
}
.mq-col-header {
  display: flex;
  align-items: center;
  gap: 4px;
  min-width: 0;
}
.mq-col-label {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.mq-filter-trigger {
  display: inline-flex;
  cursor: pointer;
  color: #909399;
}
.mq-filter-trigger.is-active,
.mq-filter-trigger:hover {
  color: #409eff;
}
.mq-filter-actions {
  display: flex;
  gap: 8px;
  margin-top: 8px;
}
.mq-filter-tip {
  margin: 8px 0 0;
  font-size: 12px;
  color: #909399;
}
.mq-filter-list {
  max-height: 240px;
  overflow: auto;
  margin-top: 8px;
}
.mq-filter-row {
  line-height: 1.6;
}
.mq-pager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 16px 14px;
}
</style>
