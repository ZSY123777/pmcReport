<template>
  <div class="order-container">
    <div class="top-toolbar">
      <div class="toolbar-content">
        <div class="toolbar-buttons-right">
          <el-button type="success" class="toolbar-btn" size="medium" @click="openCreateDialog">新增</el-button>
          <el-button type="warning" class="toolbar-btn" size="medium" :disabled="!currentRow" @click="openEditDialog">修改</el-button>
          <el-button type="danger" class="toolbar-btn" size="medium" :disabled="!currentRow" @click="removeRow">删除</el-button>
          <el-button type="warning" class="toolbar-btn" size="medium" @click="queryData">查询</el-button>
          <el-button type="warning" class="toolbar-btn" size="medium" @click="exportData">导出</el-button>
        </div>
      </div>
    </div>

    <div class="slicer-panel">
      <div
        v-for="field in SLICER_FIELDS"
        :key="field.key"
        class="slicer-group"
        :class="{ 'slicer-active': isSlicerActive(field.key) }">
        <div class="slicer-header">
          <span class="slicer-title">{{ field.label }}</span>
          <span class="slicer-header-icons">
            <span v-if="isSlicerActive(field.key)" class="slicer-clear-icon" @click.stop="clearSlicer(field.key)">✕</span>
            <span class="slicer-icon">≡</span>
            <span class="slicer-icon">▼</span>
          </span>
        </div>
        <div class="slicer-items" :style="{ 'grid-template-columns': `repeat(${getSlicerCols(slicerOptions[field.key])}, 1fr)` }">
          <button
            v-for="opt in slicerOptions[field.key]"
            :key="opt"
            class="slicer-btn"
            :class="{ active: !isSlicerActive(field.key) || slicerSelections[field.key].has(opt) }"
            @click="toggleSlicerItem(field.key, opt)">
            {{ opt }}
          </button>
        </div>
      </div>
    </div>

    <el-tabs v-model="activeTab" class="order-tabs" @tab-change="onTabChange">
      <el-tab-pane label="生产类" name="production">
        <div class="table-container">
          <el-table
            :data="pagedRows"
            class="order-table demand-plan-like-table"
            border
            height="calc(100vh - 320px)"
            highlight-current-row
            @current-change="onCurrentChange">
            <el-table-column type="index" width="72" label="序号" :index="indexMethod" />
            <el-table-column
              v-for="col in currentColumns"
              :key="col.prop"
              :prop="col.prop"
              :label="col.label"
              :min-width="col.width"
              :resizable="true"
              show-overflow-tooltip />
          </el-table>
          <div class="table-pagination">
            <el-pagination
              v-model:current-page="pagination[activeTab].pageNum"
              v-model:page-size="pagination[activeTab].pageSize"
              layout="total, sizes, prev, pager, next, jumper"
              :page-sizes="[20, 50, 100, 200]"
              :total="filteredRows.length" />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="项目" name="project">
        <div class="table-container">
          <el-table
            :data="pagedRows"
            class="order-table demand-plan-like-table"
            border
            height="calc(100vh - 320px)"
            highlight-current-row
            @current-change="onCurrentChange">
            <el-table-column type="index" width="72" label="序号" :index="indexMethod" />
            <el-table-column
              v-for="col in currentColumns"
              :key="col.prop"
              :prop="col.prop"
              :label="col.label"
              :min-width="col.width"
              :resizable="true"
              show-overflow-tooltip />
          </el-table>
          <div class="table-pagination">
            <el-pagination
              v-model:current-page="pagination[activeTab].pageNum"
              v-model:page-size="pagination[activeTab].pageSize"
              layout="total, sizes, prev, pager, next, jumper"
              :page-sizes="[20, 50, 100, 200]"
              :total="filteredRows.length" />
          </div>
        </div>
      </el-tab-pane>

      <el-tab-pane label="验证类" name="validation">
        <div class="table-container">
          <el-table
            :data="pagedRows"
            class="order-table demand-plan-like-table"
            border
            height="calc(100vh - 320px)"
            highlight-current-row
            @current-change="onCurrentChange">
            <el-table-column type="index" width="72" label="序号" :index="indexMethod" />
            <el-table-column
              v-for="col in currentColumns"
              :key="col.prop"
              :prop="col.prop"
              :label="col.label"
              :min-width="col.width"
              :resizable="true"
              show-overflow-tooltip />
          </el-table>
          <div class="table-pagination">
            <el-pagination
              v-model:current-page="pagination[activeTab].pageNum"
              v-model:page-size="pagination[activeTab].pageSize"
              layout="total, sizes, prev, pager, next, jumper"
              :page-sizes="[20, 50, 100, 200]"
              :total="filteredRows.length" />
          </div>
        </div>
      </el-tab-pane>
    </el-tabs>

    <el-dialog
      v-model="editDialogVisible"
      :title="dialogMode === 'create' ? `新增${activeTabLabel}` : `修改${activeTabLabel}`"
      width="760px"
      :close-on-click-modal="false">
      <el-form :model="editForm" label-width="96px" class="edit-form">
        <el-row :gutter="12">
          <el-col :span="12" v-for="col in currentColumns" :key="`form-${col.prop}`">
            <el-form-item :label="col.label">
              <el-input v-model="editForm[col.prop]" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
      <template #footer>
        <el-button @click="editDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="submitEdit">{{ dialogMode === 'create' ? '确认新增' : '确认修改' }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

const TAB_CONFIG = {
  production: {
    label: '生产类',
    columns: [
      { prop: 'project', label: '项目', width: 150 },
      { prop: 'level2', label: '二级', width: 130 },
      { prop: 'startTime', label: '开始时间', width: 140 },
      { prop: 'endTime', label: '结束时间', width: 140 },
      { prop: 'lineName', label: '产线', width: 130 },
      { prop: 'wip', label: 'WIP', width: 100 },
      { prop: 'top5', label: 'Top5问题', width: 220 }
    ],
    rows: [
      { id: 1, project: 'A项目', level2: '组装', startTime: '2026/04/25', endTime: '2026/04/29', lineName: 'L1', wip: '120', top5: '治具切换慢' },
      { id: 2, project: 'B项目', level2: '包装', startTime: '2026/04/24', endTime: '2026/04/30', lineName: 'L2', wip: '95', top5: '来料不齐' }
    ]
  },
  project: {
    label: '项目',
    columns: [
      { prop: 'project', label: '项目', width: 150 },
      { prop: 'level2', label: '二级', width: 130 },
      { prop: 'startTime', label: '开始时间', width: 140 },
      { prop: 'endTime', label: '结束时间', width: 140 },
      { prop: 'difference', label: '差异', width: 120 },
      { prop: 'lineName', label: '投入产线', width: 140 },
      { prop: 'wip', label: 'WIP', width: 100 }
    ],
    rows: [
      { id: 3, project: 'C项目', level2: '试产', startTime: '2026/04/26', endTime: '2026/05/02', difference: '延期1天', lineName: 'L3', wip: '68', top5: '人力不足' },
      { id: 4, project: 'D项目', level2: '量产', startTime: '2026/04/22', endTime: '2026/04/28', difference: '正常', lineName: 'L1', wip: '143', top5: '设备点检超时' }
    ]
  },
  validation: {
    label: '验证类',
    columns: [
      { prop: 'validationType', label: '验证类', width: 140 },
      { prop: 'workStation', label: '工位', width: 120 },
      { prop: 'inQty', label: 'IN', width: 100 },
      { prop: 'human', label: '人', width: 100 },
      { prop: 'machine', label: '机', width: 100 },
      { prop: 'material', label: '料', width: 100 },
      { prop: 'method', label: '法', width: 100 },
      { prop: 'environment', label: '环', width: 100 },
      { prop: 'measure', label: '测', width: 100 },
      { prop: 'lineName', label: '线别', width: 120 },
      { prop: 'wip', label: 'WIP', width: 100 },
      { prop: 'top5', label: 'Top5问题', width: 220 }
    ],
    rows: [
      { id: 5, validationType: '可靠性', workStation: 'V-01', inQty: '300', human: '2', machine: '1', material: 'OK', method: 'SOP-A', environment: '常温', measure: 'PASS', lineName: 'V1', wip: '43', top5: '治具复测次数多' },
      { id: 6, validationType: '功能验证', workStation: 'V-02', inQty: '260', human: '3', machine: '2', material: 'OK', method: 'SOP-B', environment: '恒温', measure: 'PASS', lineName: 'V2', wip: '57', top5: '软件版本切换慢' }
    ]
  }
}

const SLICER_FIELDS = [
  { key: 'top5', label: 'top5' },
  { key: 'wip', label: 'wip' },
  { key: 'lineName', label: '线别' }
]

const activeTab = ref('production')
const tableData = reactive({
  production: TAB_CONFIG.production.rows.map(row => ({ ...row })),
  project: TAB_CONFIG.project.rows.map(row => ({ ...row })),
  validation: TAB_CONFIG.validation.rows.map(row => ({ ...row }))
})
const pagination = reactive({
  production: { pageNum: 1, pageSize: 50 },
  project: { pageNum: 1, pageSize: 50 },
  validation: { pageNum: 1, pageSize: 50 }
})
const slicerSelections = reactive({
  top5: new Set(),
  wip: new Set(),
  lineName: new Set()
})
const slicerOptions = reactive({
  top5: [],
  wip: [],
  lineName: []
})
const currentRow = ref(null)
const editDialogVisible = ref(false)
const dialogMode = ref('create')
const editIndex = ref(-1)
const editForm = reactive({})

const activeTabLabel = computed(() => TAB_CONFIG[activeTab.value].label)
const currentColumns = computed(() => TAB_CONFIG[activeTab.value].columns)
const currentRows = computed(() => tableData[activeTab.value])

const filteredRows = computed(() => {
  let out = currentRows.value
  SLICER_FIELDS.forEach(field => {
    const selected = slicerSelections[field.key]
    if (!selected || selected.size === 0) return
    out = out.filter(row => selected.has(String(row[field.key] ?? '')))
  })
  return out
})

const pagedRows = computed(() => {
  const pageState = pagination[activeTab.value]
  const start = (pageState.pageNum - 1) * pageState.pageSize
  return filteredRows.value.slice(start, start + pageState.pageSize)
})

function initSlicerOptions() {
  SLICER_FIELDS.forEach(field => {
    const options = Array.from(new Set(currentRows.value.map(row => String(row[field.key] ?? '')).filter(Boolean)))
    slicerOptions[field.key] = options
    slicerSelections[field.key] = new Set()
  })
}

function indexMethod(index) {
  const pageState = pagination[activeTab.value]
  return (pageState.pageNum - 1) * pageState.pageSize + index + 1
}

function onCurrentChange(row) {
  currentRow.value = row
}

function onTabChange() {
  currentRow.value = null
  initSlicerOptions()
}

function getSlicerCols(options) {
  const size = (options || []).length
  if (size <= 1) return 1
  if (size <= 4) return 2
  return Math.ceil(size / 2)
}

function isSlicerActive(key) {
  const selected = slicerSelections[key]
  const options = slicerOptions[key] || []
  return selected && selected.size > 0 && selected.size < options.length
}

function clearSlicer(key) {
  slicerSelections[key] = new Set()
  pagination[activeTab.value].pageNum = 1
}

function toggleSlicerItem(key, value) {
  if (!slicerSelections[key]) slicerSelections[key] = new Set()
  const set = slicerSelections[key]
  if (set.has(value)) set.delete(value)
  else set.add(value)
  pagination[activeTab.value].pageNum = 1
}

function queryData() {
  pagination[activeTab.value].pageNum = 1
  initSlicerOptions()
  ElMessage.success('查询完成')
}

function makeEmptyForm() {
  Object.keys(editForm).forEach(key => delete editForm[key])
  currentColumns.value.forEach(col => {
    editForm[col.prop] = ''
  })
}

function openCreateDialog() {
  dialogMode.value = 'create'
  editIndex.value = -1
  makeEmptyForm()
  editDialogVisible.value = true
}

function openEditDialog() {
  if (!currentRow.value) {
    ElMessage.warning('请先选中要修改的数据')
    return
  }
  dialogMode.value = 'edit'
  editIndex.value = currentRows.value.findIndex(item => item.id === currentRow.value.id)
  makeEmptyForm()
  currentColumns.value.forEach(col => {
    editForm[col.prop] = currentRow.value[col.prop] ?? ''
  })
  editDialogVisible.value = true
}

function submitEdit() {
  const targetRows = tableData[activeTab.value]
  if (dialogMode.value === 'create') {
    targetRows.unshift({
      id: Date.now(),
      ...editForm
    })
    ElMessage.success('新增成功')
  } else if (editIndex.value > -1) {
    targetRows.splice(editIndex.value, 1, {
      ...targetRows[editIndex.value],
      ...editForm
    })
    ElMessage.success('修改成功')
  }
  editDialogVisible.value = false
  initSlicerOptions()
  currentRow.value = null
}

async function removeRow() {
  if (!currentRow.value) {
    ElMessage.warning('请先选中要删除的数据')
    return
  }
  try {
    await ElMessageBox.confirm('确认删除当前选中记录吗？', '删除确认', {
      type: 'warning',
      confirmButtonText: '确认删除',
      cancelButtonText: '取消'
    })
    const targetRows = tableData[activeTab.value]
    const index = targetRows.findIndex(item => item.id === currentRow.value.id)
    if (index > -1) targetRows.splice(index, 1)
    currentRow.value = null
    initSlicerOptions()
    ElMessage.success('删除成功')
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(error?.message || '删除失败')
  }
}

function exportData() {
  const columns = currentColumns.value
  const headers = columns.map(col => col.label)
  const content = filteredRows.value.map(row => columns.map(col => `"${String(row[col.prop] ?? '').replace(/"/g, '""')}"`).join(','))
  const csv = [headers.join(','), ...content].join('\n')
  const blob = new Blob([`\uFEFF${csv}`], { type: 'text/csv;charset=utf-8;' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${activeTabLabel.value}_order.csv`
  document.body.appendChild(link)
  link.click()
  document.body.removeChild(link)
  URL.revokeObjectURL(url)
}

initSlicerOptions()
</script>

<style scoped>
.order-container { padding: 8px 10px 12px; background: #f5f6f8; height: 100%; box-sizing: border-box; }
.top-toolbar {
  margin-bottom: 6px;
  background: #fff;
  border: 1px solid #d8dde6;
  border-radius: 2px;
  padding: 3px 8px;
}
.toolbar-content { display: flex; justify-content: flex-end; align-items: center; flex-wrap: wrap; gap: 8px; }
.toolbar-buttons-right { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.toolbar-btn {
  min-width: 84px;
  font-size: 13px;
  font-weight: 600;
  height: 30px;
  padding: 0 12px;
}

.slicer-panel {
  display: flex;
  flex-wrap: nowrap;
  gap: 12px;
  overflow-x: auto;
  margin-bottom: 8px;
  padding: 4px 2px 6px;
  background: #fff;
  border: 1px solid #d8dde6;
  border-radius: 2px;
}
.slicer-group {
  border: 1px solid #9bb7d6;
  background: #d7e6f6;
  flex: 0 0 auto;
  width: 220px;
  box-shadow: 0 1px 2px rgba(15, 45, 90, 0.08);
}
.slicer-group.slicer-active {
  border-color: #4472c4;
  background: #c8d8ea;
}
.slicer-header {
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  color: #1f3864;
  padding: 0 8px 0 10px;
  background: linear-gradient(180deg, #dce6f0 0%, #c5d4e4 100%);
  border-bottom: 1px solid #9bb7d6;
}
.slicer-group.slicer-active .slicer-header {
  background: linear-gradient(180deg, #c8d8ea 0%, #a8bed6 100%);
  border-bottom-color: #4472c4;
}
.slicer-title { font-weight: 700; font-size: 12px; }
.slicer-header-icons { display: inline-flex; align-items: center; gap: 6px; }
.slicer-clear-icon { cursor: pointer; font-size: 11px; color: #e74c3c; font-weight: 700; }
.slicer-icon { font-size: 11px; color: #5b7a9d; }
.slicer-items {
  display: grid;
  min-height: 56px;
  grid-template-rows: repeat(2, minmax(28px, auto));
}
.slicer-btn {
  min-height: 29px;
  border: 0.5px solid #c4d4e4;
  background: #fff;
  color: #1f3864;
  cursor: pointer;
  font-size: 11px;
  text-align: left;
  padding: 0 8px;
}
.slicer-btn:hover { background: #dce6f0; }
.slicer-btn.active { background: #c5d9ed; font-weight: 600; border-color: #8faacc; }
.slicer-group.slicer-active .slicer-btn:not(.active) {
  background: #f0f0f0;
  color: #a0a0a0;
  border-color: #ddd;
}

.order-tabs {
  background: #fff;
  border: 1px solid #d8dde6;
  border-radius: 2px;
  padding: 0 6px 8px;
}
.order-tabs :deep(.el-tabs__header) {
  margin-bottom: 8px;
  border-bottom: 1px solid #d8dde6;
  padding-left: 6px;
}
.order-tabs :deep(.el-tabs__nav-wrap::after) {
  background-color: transparent;
}
.order-tabs :deep(.el-tabs__item) {
  height: 34px;
  line-height: 34px;
  font-size: 13px;
  font-weight: 600;
  color: #606266;
  padding: 0 14px;
}
.order-tabs :deep(.el-tabs__item.is-active) {
  color: #2f5d2f;
}
.order-tabs :deep(.el-tabs__active-bar) {
  background-color: #6aa84f;
  height: 3px;
}
.table-container {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: #fff;
  border: 1px solid #d8dde6;
  border-radius: 2px;
  padding: 6px 6px 8px;
}
.table-pagination {
  margin-top: 10px;
  display: flex;
  justify-content: flex-end;
  border-top: 1px solid #e3e7ee;
  padding-top: 8px;
}

::deep(.demand-plan-like-table) {
  --el-table-font-size: 11px;
}
::deep(.demand-plan-like-table .el-table__header th) {
  background: #e6e8eb !important;
  color: #303133 !important;
  font-size: 11px !important;
  font-weight: 700 !important;
  border-color: #c2c8d2 !important;
  border-bottom: 1px solid #b8bfcb !important;
}
::deep(.demand-plan-like-table .el-table__body td) {
  font-size: 11px !important;
  color: #303133;
  background: #fff;
  border-color: #d6dbe4 !important;
}
::deep(.demand-plan-like-table .el-table__body tr:nth-child(3n) > td) {
  background: #f3f4f6;
}
::deep(.demand-plan-like-table) {
  border: 1px solid #cfd5df !important;
}
::deep(.el-pagination .el-pager li.is-active) {
  background: #5b9bd5;
  color: #fff;
}
.edit-form {
  max-height: 58vh;
  overflow: auto;
  padding: 0 4px;
}
</style>
