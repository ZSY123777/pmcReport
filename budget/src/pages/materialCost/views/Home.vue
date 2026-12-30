<template>
  <div class="materialcost-container">
    <!-- 顶部工具栏 -->
    <div class="top-toolbar">
      <div class="toolbar-content">
        <div class="toolbar-section">
          <span class="label">年月：</span>
          <el-date-picker
            v-model="queryYearMonth"
            type="month"
            size="small" 
            format="YYYY-MM"
            value-format="YYYY-MM"
            placeholder="年月"
            style="width: 120px;"
            @change="handleYearMonthChange"
            clearable>
          </el-date-picker>
          <span class="label" style="margin-left: 8px;">版本：</span>
          <el-select 
            v-model="selectedVersion" 
            size="small" 
            style="width: 280px;"
            placeholder="版本"
            clearable
            @change="onVersionPick">
            <el-option
              v-for="item in importVersionOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value">
              <div class="ver-option">
                <span>{{ item.label }}</span>
                <span class="ver-option-meta">人为上传</span>
                <el-button
                  size="small"
                  text
                  type="danger"
                  @click.stop="handleDeleteVersion(item.importId, item.version)">
                  <el-icon><Close /></el-icon>
                </el-button>
              </div>
            </el-option>
            <el-option v-if="pdmOption" :label="pdmOption.label" :value="pdmOption.value">
              <div class="ver-option">
                <span>{{ pdmOption.label }}</span>
                <span class="ver-option-meta">自动生成</span>
              </div>
            </el-option>
          </el-select>
        </div>
        
        <span class="toolbar-divider">|</span>
        
        <div class="toolbar-section">
          <el-button type="primary" size="small" @click="showColumnSelector">
            <el-icon><Setting /></el-icon>
            列设置
          </el-button>
          <span class="label" style="margin-left: 8px;">分组：</span>
          <el-select 
            v-model="currentGroupId" 
            size="small" 
            style="width: 160px;" 
            @change="applyGroup"
            clearable
            placeholder="分组">
            <el-option
              v-for="group in columnGroups"
              :key="group.id"
              :label="group.name"
              :value="group.id">
              <div class="group-option-item">
                <span class="group-option-name">{{ group.name }}</span>
                <span class="group-option-meta">({{ getGroupColumnCount(group) }}列)</span>
                <el-button
                  v-if="!group.builtin"
                  size="small"
                  text
                  type="danger"
                  class="group-delete-btn"
                  @click.stop="handleDeleteGroup(group.id)">
                  <el-icon><Close /></el-icon>
                </el-button>
              </div>
            </el-option>
          </el-select>
          <span class="group-description" v-if="currentGroup" style="margin-left: 8px; max-width: 120px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap;">
            {{ currentGroup.description }}
          </span>
        </div>
        
        <div class="toolbar-buttons-right">
          <el-button size="small" @click="toggleAllGroups">
            <el-icon><component :is="isAllExpanded ? 'ArrowDown' : 'ArrowRight'" /></el-icon>
            {{ isAllExpanded ? '全部折叠' : '全部展开' }}
          </el-button>
          <el-button type="success" size="small" @click="openImportDialog">
            <el-icon><Upload /></el-icon>
            导入
          </el-button>
          <el-button type="info" size="small" @click="showExportOptionDialog">
            <el-icon><Download /></el-icon>
            导出
          </el-button>
          <el-tooltip 
            content="在新标签页中查看Excel文件" 
            placement="bottom"
            :disabled="!!currentVersionFileId">
            <span>
              <el-button 
                type="success" 
                size="small" 
                :disabled="!currentVersionFileId"
                @click="viewOriginalFile">
                <el-icon><View /></el-icon>
                查看原文件
              </el-button>
            </span>
          </el-tooltip>
        </div>
      </div>
    </div>

    <!-- 数据表格 -->
    <div class="table-container" v-loading="isLoading" element-loading-text="加载中...">
      <el-table
        class="table-detail-data"
        :data="displayData"
        border
        height="100%"
        scrollbar-always-on
        :header-cell-style="getHeaderCellStyle"
        :cell-style="getCellStyleFunc"
        :row-class-name="getRowClassName"
        @row-click="handleRowClick"
        @header-click="handleHeaderClickSort"
        table-layout="fixed"
        :show-overflow-tooltip="true"
        style="width: 100%;">
        
        <!-- 产品组（默认分组等模式下固定最前；全部列按导入顺序展示） -->
        <el-table-column
          v-if="productGroupColumn && showPinnedProductGroupColumn"
          :prop="productGroupColumn"
          :label="getColumnLabel(productGroupColumn)"
          :width="productGroupDisplayWidth"
          :min-width="productGroupDisplayWidth"
          fixed="left"
          align="center"
          sortable="custom"
          show-overflow-tooltip>
          <template #header>
            <MaterialCostColumnHeader
              :column-prop="productGroupColumn"
              :label="getColumnLabel(productGroupColumn)"
              :sort-order="getHeaderSortOrder(productGroupColumn)"
              :filter-active="isHeaderFilterActive(productGroupColumn)"
              v-model:filter-search="headerFilterSearch"
              :draft-values="headerFilterDraftAsArray"
              :visible-options="headerFilterVisibleOptions"
              :draft-all-selected="headerFilterPopoverProp === productGroupColumn && isHeaderFilterDraftAllSelected(productGroupColumn)"
              :empty-token="MATERIAL_COST_EMPTY_FILTER_KEY"
              @filter-show="onHeaderFilterPopoverShow"
              @update:draft-values="onHeaderFilterDraftArrayChange"
              @filter-change="onHeaderCheckboxChange"
              @toggle-select-all="toggleHeaderFilterDraft"
            />
          </template>
          <template #default="{ row }">
            <span v-if="row._isSubtotal" style="font-weight: bold; cursor: pointer; display: inline-flex; align-items: center; gap: 4px;">
              {{ formatGroupDisplayName(row[productGroupColumn]) }} ({{ row._count }})
              <el-icon v-if="row._groupKey" style="font-size: 14px; color: #409EFF; flex-shrink: 0;">
                <ArrowRight v-if="row._isSummaryTotal ? isSummaryCollapsed : collapsedGroups[row._groupKey]" />
                <ArrowDown v-else />
              </el-icon>
            </span>
            <span v-else>{{ formatValue(productGroupColumn, row[productGroupColumn], row) }}</span>
          </template>
        </el-table-column>

        <!-- 动态列（Excel 导入顺序，单层表头） -->
        <el-table-column
          v-for="col in tableVisibleColumns"
          :key="col.prop"
          :prop="col.prop"
          :label="col.label"
          :width="col.width || col.minWidth"
          :fixed="col.fixed"
          :align="getColumnAlign(col)"
          sortable="custom"
          show-overflow-tooltip>
          <template #header>
            <MaterialCostColumnHeader
              :column-prop="col.prop"
              :label="col.label"
              :sort-order="getHeaderSortOrder(col.prop)"
              :filter-active="isHeaderFilterActive(col.prop)"
              v-model:filter-search="headerFilterSearch"
              :draft-values="headerFilterDraftAsArray"
              :visible-options="headerFilterVisibleOptions"
              :draft-all-selected="headerFilterPopoverProp === col.prop && isHeaderFilterDraftAllSelected(col.prop)"
              :empty-token="MATERIAL_COST_EMPTY_FILTER_KEY"
              @filter-show="onHeaderFilterPopoverShow"
              @update:draft-values="onHeaderFilterDraftArrayChange"
              @filter-change="onHeaderCheckboxChange"
              @toggle-select-all="toggleHeaderFilterDraft"
            />
          </template>
          <template #default="{ row }">
            <span v-if="row._isSubtotal && col.prop === productGroupColumn" style="font-weight: bold; cursor: pointer; display: inline-flex; align-items: center; gap: 4px;">
              {{ formatGroupDisplayName(row[col.prop]) }} ({{ row._count }})
              <el-icon v-if="row._groupKey" style="font-size: 14px; color: #409EFF; flex-shrink: 0;">
                <ArrowRight v-if="row._isSummaryTotal ? isSummaryCollapsed : collapsedGroups[row._groupKey]" />
                <ArrowDown v-else />
              </el-icon>
            </span>
            <span v-else-if="row._isSubtotal" :class="['subtotal-value', getCellClass(col.prop, row[col.prop])]" style="cursor: pointer;">
              {{ formatSubtotalValue(col.prop, row[col.prop], row) }}
            </span>
            <span v-else-if="isStatusColumn(col.prop) && !row._isSubtotal" :class="getStatusClassForDisplay(col.prop, row[col.prop])">
              {{ formatStatusValue(row[col.prop]) }}
            </span>
            <span v-else :class="getCellClass(col.prop, row[col.prop])">
              {{ formatValue(col.prop, row[col.prop], row) }}
            </span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 列选择器对话框 -->
    <el-dialog
      title="列设置"
      v-model="columnSelectorVisible"
      width="900px"
      :close-on-click-modal="false">
      <div class="column-selector-transfer">
        <!-- 左侧：可用列列表 -->
        <div class="transfer-left">
          <div class="transfer-header">
            <span>可用列</span>
            <el-input
              v-model="columnSearchText"
              placeholder="搜索列名"
              size="small"
              style="width: 200px;"
              clearable>
              <template #prefix>
                <el-icon><Search /></el-icon>
              </template>
            </el-input>
          </div>
          <div class="transfer-list">
            <div
              v-for="col in availableColumns"
              :key="col.prop"
              class="transfer-item"
              @click="addColumn(col.prop)">
              <span>{{ col.label }}</span>
              <el-icon class="add-icon"><Plus /></el-icon>
            </div>
            <el-empty v-if="availableColumns.length === 0" description="暂无可用列" :image-size="80" />
          </div>
        </div>
        
        <!-- 中间：操作按钮 -->
        <div class="transfer-center">
          <el-button
            type="primary"
            circle
            @click="addAllColumns"
            :disabled="availableColumns.length === 0"
            title="全部添加">
            <el-icon><ArrowRight /></el-icon>
          </el-button>
          <el-button
            type="danger"
            circle
            @click="removeAllColumns"
            :disabled="tempSelectedColumns.length === 0"
            title="全部移除">
            <el-icon><ArrowLeft /></el-icon>
          </el-button>
        </div>
        
        <!-- 右侧：已选列列表（可排序） -->
        <div class="transfer-right">
          <div class="transfer-header">
            <span>已选列（可拖拽调整顺序）</span>
            <span class="column-count">{{ tempSelectedColumns.length }} 列</span>
          </div>
          <div class="transfer-list sortable-list" ref="sortableListRef">
            <div
              v-for="(prop, index) in tempSelectedColumns"
              :key="prop"
              class="transfer-item sortable-item"
              :data-index="index">
              <el-icon class="drag-handle"><Rank /></el-icon>
              <span style="flex: 1;">{{ getColumnLabel(prop) }}</span>
              <el-icon class="remove-icon" @click.stop="removeColumn(prop)"><Close /></el-icon>
            </div>
            <el-empty v-if="tempSelectedColumns.length === 0" description="请从左侧选择列" :image-size="80" />
          </div>
        </div>
      </div>
      <template #footer>
        <div style="display: flex; justify-content: space-between; align-items: center; width: 100%;">
          <el-button type="success" @click="showSaveGroupDialog" :disabled="tempSelectedColumns.length === 0">
            <el-icon><Plus /></el-icon>
            保存为分组
          </el-button>
          <div>
            <el-button @click="cancelColumnSelection">取消</el-button>
            <el-button type="primary" @click="applyColumnSelection">确定</el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <!-- 保存分组对话框 -->
    <el-dialog
      title="保存为分组"
      v-model="saveGroupDialogVisible"
      width="500px"
      :close-on-click-modal="false">
      <el-form :model="newGroupForm" label-width="80px" size="default">
        <el-form-item label="分组名称" required>
          <el-input v-model="newGroupForm.name" placeholder="请输入分组名称" />
        </el-form-item>
        <el-form-item label="分组说明">
          <el-input
            v-model="newGroupForm.description"
            type="textarea"
            :rows="3"
            placeholder="请输入分组说明（可选）" />
        </el-form-item>
        <el-form-item label="已选列">
          <div style="color: #909399; font-size: 12px;">
            共 {{ tempSelectedColumns.length }} 列
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="saveGroupDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="saveGroupFromColumnSelector">保存</el-button>
      </template>
    </el-dialog>

    <!-- 导入对话框 -->
    <el-dialog 
      title="📊 导入物耗数据" 
      v-model="importDialogVisible"
      width="520px"
      :close-on-click-modal="false"
      custom-class="import-dialog">
      <div class="import-content">
        <el-form :model="importForm" :rules="importRules" ref="importFormRef" label-width="90px" class="import-form">
          <div class="form-section">
            <el-form-item label="Excel文件" prop="file" class="file-item">
              <FeishuUploadGate label="选择文件">
                <el-upload
                  ref="upload"
                  :auto-upload="false"
                  :limit="1"
                  :on-change="handleFileChange"
                  :on-remove="handleFileRemove"
                  :file-list="fileList"
                  accept=".xlsx,.xls"
                  class="upload-demo">
                  <el-button type="primary" size="medium">
                    <el-icon><Upload /></el-icon> 选择文件
                  </el-button>
                </el-upload>
              </FeishuUploadGate>
              <div class="file-tip">
                <el-icon><InfoFilled /></el-icon> 支持 .xlsx / .xls
  </div>
            </el-form-item>

            <el-form-item label="年月" prop="yearMonth">
              <el-date-picker
                v-model="importForm.yearMonth"
                type="month"
                format="YYYY-MM"
                value-format="YYYY-MM"
                placeholder="选择年月"
                style="width: 100%;"
                clearable>
              </el-date-picker>
              <div class="field-tip">版本号将根据年月自动生成（如：v1, v2, v3...）</div>
            </el-form-item>
            
            <el-form-item label="备注说明">
              <el-input 
                v-model="importForm.remark" 
                placeholder="选填，如：2025年Q1物耗数据"
                clearable>
              </el-input>
            </el-form-item>
          </div>
        </el-form>
        
        <div class="import-note">
          <el-icon><WarningFilled /></el-icon>
          <span>📋 将自动解析Excel数据并保存到数据库</span>
        </div>
      </div>
      
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="closeImportDialog" size="medium">取消</el-button>
          <el-button 
            type="primary" 
            @click="submitImport"
            :loading="isAnalyzing"
            size="medium">
            <el-icon v-if="!isAnalyzing"><Check /></el-icon>
            {{ isAnalyzing ? '导入中...' : '确认导入' }}
          </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- HTML日志展示对话框 - 已移除，不再生成日志文件 -->

    <!-- 版本详情对话框 -->
    <el-dialog 
      title="版本详情" 
      v-model="versionDetailDialogVisible"
      width="500px">
      <div class="version-detail-content" v-if="currentVersionInfo">
        <el-descriptions :column="1" border>
          <el-descriptions-item label="年月">
            <span style="font-weight: bold;">{{ currentVersionInfo.year }}年{{ currentVersionInfo.month }}月</span>
          </el-descriptions-item>
          <el-descriptions-item label="版本号">
            <span style="font-weight: bold; font-size: 16px;">{{ currentVersionInfo.version }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="备注说明">
            <div style="white-space: pre-wrap; line-height: 1.6;">{{ currentVersionInfo.remarks || '无' }}</div>
          </el-descriptions-item>
          <el-descriptions-item label="创建时间" v-if="currentVersionInfo.createdAt">
            {{ formatDateTime(currentVersionInfo.createdAt) }}
          </el-descriptions-item>
        </el-descriptions>
      </div>
      <template #footer>
        <el-button type="primary" @click="versionDetailDialogVisible = false">确 定</el-button>
      </template>
    </el-dialog>

    <!-- 导出选项对话框 -->
    <el-dialog 
      title="选择导出方式" 
      v-model="exportOptionDialogVisible"
      width="450px"
      :close-on-click-modal="false">
      <div class="export-option-content">
        <div class="export-option-item" @click="handleExportOriginalFile">
          <div class="export-option-icon">
            <el-icon size="32"><Document /></el-icon>
          </div>
          <div class="export-option-info">
            <div class="export-option-title">导出原文件</div>
            <div class="export-option-desc">下载当前版本对应的原始Excel文件</div>
          </div>
          <div class="export-option-arrow">
            <el-icon><ArrowRight /></el-icon>
          </div>
        </div>
        <div class="export-option-item" @click="handleExportCurrentData">
          <div class="export-option-info">
            <div class="export-option-title">导出当前展示数据</div>
            <div class="export-option-desc">导出当前表格中显示的所有数据（包括筛选、分组后的数据）</div>
          </div>
          <div class="export-option-arrow">
            <el-icon><ArrowRight /></el-icon>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button @click="exportOptionDialogVisible = false">取消</el-button>
      </template>
    </el-dialog>

  </div>
</template>

<script setup>
import { ref, reactive, computed, onMounted, watch, nextTick } from 'vue'
import { ElMessage, ElLoading, ElMessageBox } from 'element-plus'
import { Setting, Download, Plus, Search, ArrowDown, ArrowRight, ArrowLeft, Rank, Close, ArrowUp, Upload, InfoFilled, WarningFilled, Check, View, Document, Refresh } from '@element-plus/icons-vue'
import Sortable from 'sortablejs'
import * as XLSX from 'xlsx'
import MaterialCostColumnHeader from '../components/MaterialCostColumnHeader.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { importMaterialCost, getMaterialCostVersionList, deleteMaterialCostImport, getMaterialCostData, saveMaterialCostSettings, getMaterialCostSettings, downloadExcelFile } from '../api/poi'
import { getAnalysisSummaryVersions } from '../api/pva'
import {
  MATERIAL_COST_GROUP_ALL,
  MATERIAL_COST_GROUP_ALL_META,
  MATERIAL_COST_DEFAULT_GROUP_ID,
  MATERIAL_COST_DEFAULT_GROUP_META,
  MATERIAL_COST_DEFAULT_GROUP_MATCHERS,
  MATERIAL_COST_PROJECT_LIST_MAX_WIDTH,
  MATERIAL_COST_PRODUCT_GROUP_MIN_WIDTH,
  MATERIAL_COST_PRODUCT_GROUP_MAX_WIDTH,
  calcMaterialCostColumnWidthByLabel,
  isMaterialCostBuiltinGroup,
  isMaterialCostDefaultGroupMatcherHit,
  normalizeMaterialCostHeaderName
} from '../config/defaultColumnGroup'

// 所有列定义（动态生成，从JSON数据的key中提取）
const allColumns = ref([])

// 表格数据（初始为空，通过导入功能加载数据）
const tableData = ref([])

// 折叠状态
const collapsedGroups = ref({})
// "非相干 汇总"：false=展示各产品组合计行；true=仅保留汇总行并隐藏各非相干分组行
const isSummaryCollapsed = ref(false)

// 可见列
const selectedColumnProps = ref([])
/** Excel 导入的列顺序（当前版本） */
const importColumnOrder = ref([])
/** Excel 表头背景色（列 prop -> #RRGGBB） */
const headerColors = ref({})
const columnSelectorVisible = ref(false)
const columnSearchText = ref('')
const tempSelectedColumns = ref([])
const sortableListRef = ref(null)
let sortableInstance = null

// 分组管理
const columnGroups = ref([])
const currentGroupId = ref(MATERIAL_COST_DEFAULT_GROUP_ID)

// 保存分组对话框
const saveGroupDialogVisible = ref(false)
const newGroupForm = ref({
  name: '',
  description: ''
})

// 加载状态
const isLoading = ref(false)

// 导入相关
const importDialogVisible = ref(false)
const pvaVersionNos = ref([])
const latestPvaVersion = ref('')
const logDialogVisible = ref(false)
const isAnalyzing = ref(false)
const htmlLogContent = ref('')
const fileList = ref([])
const importForm = ref({
  file: null,
  yearMonth: '',
  remark: ''
})
const importRules = {
  file: [
    { required: true, message: '请选择要导入的文件', trigger: 'change' }
  ],
  yearMonth: [
    { required: true, message: '请选择年月', trigger: 'change' }
  ]
}

// 版本管理相关
const versionList = ref([])
const selectedVersion = ref('')
const versionDetailDialogVisible = ref(false)
const currentVersionInfo = ref(null)
const loadedVersionMeta = ref(null)
const queryYearMonth = ref('')

// 导出选项对话框
const exportOptionDialogVisible = ref(false)

// 版本下拉跟当前选的年月走
const isAutoParsed = (item) => String(item?.remarks || '').startsWith('AUTO_PDM:')

const filteredVersionList = computed(() => {
  const manuals = versionList.value.filter((item) => !isAutoParsed(item))
  if (!queryYearMonth.value) {
    return manuals
  }
  const [year, month] = queryYearMonth.value.split('-').map(Number)
  return manuals.filter((item) => item.year === year && item.month === month)
})

const monthKeyOfVersion = (versionNo) => {
  const value = String(versionNo || '')
  if (!/^\d{6}$/.test(value)) return ''
  return `${value.slice(0, 4)}-${value.slice(4, 6)}`
}

const pdmOption = computed(() => {
  const month = queryYearMonth.value
  if (!month) return null
  const versionNo = pvaVersionNos.value.find((item) => monthKeyOfVersion(item) === month)
  if (!versionNo) return null
  const year = Number(versionNo.slice(0, 4))
  const monthNum = Number(versionNo.slice(4, 6))
  return {
    value: `pdm:${versionNo}`,
    label: '分析汇总-PDM',
    meta: `${year}年${monthNum}月`
  }
})

const importVersionOptions = computed(() => {
  return [...filteredVersionList.value]
    .sort((a, b) => b.importId - a.importId)
    .map((version) => ({
      value: version.importId,
      label: version.version,
      importId: version.importId,
      version: version.version
    }))
})

const VERSION_PIN_KEY = 'material-cost-version-pin'

const readVersionPins = () => {
  try {
    const parsed = JSON.parse(localStorage.getItem(VERSION_PIN_KEY) || '{}')
    return parsed && typeof parsed === 'object' ? parsed : {}
  } catch (error) {
    return {}
  }
}

const rememberVersionPin = (month, value) => {
  if (!month || value == null || value === '') return
  const pins = readVersionPins()
  pins.byMonth = pins.byMonth || {}
  pins.byMonth[month] = String(value)
  pins.last = { month, value: String(value) }
  localStorage.setItem(VERSION_PIN_KEY, JSON.stringify(pins))
}

const forgetVersionPin = (importId) => {
  const pins = readVersionPins()
  const id = String(importId)
  const byMonth = pins.byMonth || {}
  Object.keys(byMonth).forEach((month) => {
    if (byMonth[month] === id) delete byMonth[month]
  })
  if (pins.last && pins.last.value === id) delete pins.last
  pins.byMonth = byMonth
  localStorage.setItem(VERSION_PIN_KEY, JSON.stringify(pins))
}

const latestManualOfMonth = (month) => {
  return versionList.value
    .filter((item) => !isAutoParsed(item) && `${item.year}-${String(item.month).padStart(2, '0')}` === month)
    .sort((a, b) => b.importId - a.importId)[0]
}

const choiceStillExists = (month, value) => {
  const text = String(value || '')
  if (!text || !month) return false
  if (text.startsWith('pdm:')) {
    return monthKeyOfVersion(text.slice(4)) === month && pvaVersionNos.value.includes(text.slice(4))
  }
  return versionList.value.some((item) => String(item.importId) === text
    && `${item.year}-${String(item.month).padStart(2, '0')}` === month)
}

const resolveChoiceForMonth = (month) => {
  const pinned = readVersionPins().byMonth?.[month]
  if (choiceStillExists(month, pinned)) return String(pinned)
  const manual = latestManualOfMonth(month)
  if (manual) return String(manual.importId)
  const versionNo = pvaVersionNos.value.find((item) => monthKeyOfVersion(item) === month)
  return versionNo ? `pdm:${versionNo}` : ''
}

// 当前版本的文件ID（与当前选中/已加载版本一致）
const currentVersionFileId = computed(() => {
  if (loadedVersionMeta.value?.fileId != null) {
    return loadedVersionMeta.value.fileId
  }
  if (!selectedVersion.value) {
    return null
  }
  const selectedId = Number(selectedVersion.value)
  const version = versionList.value.find(v => Number(v.importId) === selectedId)
  return version?.fileId ?? null
})

// 排序
const sortColumn = ref('')
const sortOrder = ref('') // 'asc' | 'desc' | ''

// 表头列筛选（与投产需求计划一致：Popover + 搜索 + 全选 + 勾选）
const MATERIAL_COST_EMPTY_FILTER_KEY = '__EMPTY__'
const headerFilterAllowed = reactive({})
const headerFilterPopoverDraft = ref(new Set())
const headerFilterPopoverProp = ref('')
const headerFilterSearch = ref('')
const headerFilterCommitSuppressed = ref(false)

const headerFilterDraftAsArray = computed({
  get() {
    return Array.from(headerFilterPopoverDraft.value || [])
  },
  set(arr) {
    headerFilterPopoverDraft.value = new Set(arr || [])
  }
})

const headerFilterVisibleOptions = computed(() => {
  const prop = headerFilterPopoverProp.value
  if (!prop) return []
  const all = getColumnFilterKeys(prop)
  const q = (headerFilterSearch.value || '').trim().toLowerCase()
  if (!q) return all
  return all.filter((k) => {
    const label = k === MATERIAL_COST_EMPTY_FILTER_KEY ? '(空白)' : String(k)
    return label.toLowerCase().includes(q)
  })
})

const onHeaderFilterPopoverShow = (prop) => {
  headerFilterCommitSuppressed.value = true
  headerFilterPopoverProp.value = prop
  const full = getColumnFilterKeys(prop)
  const allowed = headerFilterAllowed[prop]
  headerFilterPopoverDraft.value = allowed ? new Set(allowed) : new Set(full)
  headerFilterSearch.value = ''
  nextTick(() => {
    headerFilterCommitSuppressed.value = false
  })
}

const onHeaderFilterDraftArrayChange = (arr) => {
  headerFilterDraftAsArray.value = arr
}

const commitHeaderColumnFilter = (colProp) => {
  const full = getColumnFilterKeys(colProp)
  const draft = headerFilterPopoverDraft.value
  if (draft.size === full.length) {
    delete headerFilterAllowed[colProp]
  } else {
    headerFilterAllowed[colProp] = new Set(draft)
  }
}

const onHeaderCheckboxChange = (colProp) => {
  if (headerFilterCommitSuppressed.value) return
  commitHeaderColumnFilter(colProp)
}

const isHeaderFilterDraftAllSelected = (colProp) => {
  if (!colProp) return false
  const full = getColumnFilterKeys(colProp)
  if (!full.length) return false
  const d = headerFilterPopoverDraft.value || new Set()
  if (d.size !== full.length) return false
  return full.every((k) => d.has(k))
}

const toggleHeaderFilterDraft = (colProp) => {
  if (isHeaderFilterDraftAllSelected(colProp)) {
    headerFilterPopoverDraft.value = new Set()
  } else {
    headerFilterPopoverDraft.value = new Set(getColumnFilterKeys(colProp))
  }
  commitHeaderColumnFilter(colProp)
}

const isHeaderFilterActive = (prop) => !!headerFilterAllowed[prop]

const clearHeaderFilters = () => {
  Object.keys(headerFilterAllowed).forEach((key) => {
    delete headerFilterAllowed[key]
  })
  headerFilterPopoverProp.value = ''
  headerFilterPopoverDraft.value = new Set()
  headerFilterSearch.value = ''
}

const hasActiveHeaderFilters = () => Object.keys(headerFilterAllowed).length > 0

const handleHeaderClickSort = (column) => {
  const prop = column?.property
  if (!prop) return
  if (column?.sortable === false) return
  if (sortColumn.value !== prop) {
    sortColumn.value = prop
    sortOrder.value = 'asc'
  } else if (sortOrder.value === 'asc') {
    sortOrder.value = 'desc'
  } else {
    sortColumn.value = ''
    sortOrder.value = ''
  }
}

const getHeaderSortOrder = (prop) => {
  if (!prop || sortColumn.value !== prop) return ''
  return sortOrder.value || ''
}

// 固定左侧列（产品组之后）：转产状态 → PM → MC
const FIXED_LEFT_COLUMN_MATCHERS = [
  { match: (h) => h === '转产状态' || h.includes('转产状态'), fixed: 'left', width: 88 },
  { match: (h) => h === 'PM', fixed: 'left', width: 72 },
  { match: (h) => h === 'MC', fixed: 'left', width: 72 }
]

const AFTER_FIXED_COLUMN_MATCHERS = [
  { match: (h) => h === 'PDM', width: 72 },
  { match: (h) => h.includes('项目清单'), align: 'left' }
]

// 计算属性
const mergeColumnOrder = (preferredOrder, allProps) => {
  if (!Array.isArray(allProps) || allProps.length === 0) return []
  if (!Array.isArray(preferredOrder) || preferredOrder.length === 0) {
    return filterHiddenEmptyMonthlyMaterialColumns([...allProps])
  }
  const allSet = new Set(allProps)
  const merged = preferredOrder.filter((p) => allSet.has(p))
  for (const p of allProps) {
    if (!merged.includes(p)) merged.push(p)
  }
  return filterHiddenEmptyMonthlyMaterialColumns(merged)
}

const visibleColumns = computed(() => {
  const byProp = new Map(allColumns.value.map((c) => [c.prop, c]))
  return selectedColumnProps.value
    .map((prop) => byProp.get(prop))
    .filter((col) => col && !shouldHideEmptyMonthlyMaterialColumn(col.prop))
})

// 表格展示列（产品组已单独固定在最前）
const visibleHeaderColumnCount = computed(() => {
  return visibleColumns.value.length
})

const calcLabelBasedColumnWidth = (label, options = {}) => {
  return calcMaterialCostColumnWidthByLabel(label, options)
}

const projectListColumnWidth = (label) => {
  return calcMaterialCostColumnWidthByLabel(label, { max: MATERIAL_COST_PROJECT_LIST_MAX_WIDTH }) * 2
}

const calcProductGroupColumnWidth = () => {
  const pg = productGroupColumn.value
  if (!pg) return MATERIAL_COST_PRODUCT_GROUP_MIN_WIDTH

  let maxTextLen = normalizeMaterialCostHeaderName(getColumnLabel(pg)).length
  const groupCounts = new Map()

  tableData.value.forEach((item) => {
    let group = item[pg]
    if (group != null && typeof group === 'string') group = group.trim()
    if (!group || group === '') group = '未分组'
    groupCounts.set(group, (groupCounts.get(group) || 0) + 1)
  })

  groupCounts.forEach((count, group) => {
    const display = `${formatGroupDisplayName(group)} (${count})`
    maxTextLen = Math.max(maxTextLen, display.length)
  })

  // 非相干汇总行：「非相干 (N)」
  let nonCoherentCount = 0
  groupCounts.forEach((count, group) => {
    const g = String(group || '')
    if (!g.includes('相干')) nonCoherentCount += count
  })
  if (nonCoherentCount > 0) {
    maxTextLen = Math.max(maxTextLen, `非相干 (${nonCoherentCount})`.length)
  }

  const width = Math.max(
    MATERIAL_COST_PRODUCT_GROUP_MIN_WIDTH,
    Math.min(MATERIAL_COST_PRODUCT_GROUP_MAX_WIDTH, maxTextLen * 11 + 38)
  )
  return width
}

const productGroupDisplayWidth = computed(() => calcProductGroupColumnWidth())

const applyAdaptiveColumnWidths = (columns) => {
  return columns.map((col) => {
    const label = col.label || col.prop
    const w = isProjectListColumn(col.prop)
      ? projectListColumnWidth(label)
      : calcLabelBasedColumnWidth(label)
    return { ...col, width: w, minWidth: w }
  })
}

const tableVisibleColumns = computed(() => {
  const pg = productGroupColumn.value
  let cols = visibleColumns.value
  if (!isAllColumnsGroupActive.value && pg) {
    cols = cols.filter((col) => col.prop !== pg)
  }
  return applyAdaptiveColumnWidths(cols)
})

const initCollapsedGroupsFromData = () => {
  if (!productGroupColumn.value || !tableData.value.length) {
    collapsedGroups.value = {}
    return
  }
  const next = {}
  tableData.value.forEach((item) => {
    let group = item[productGroupColumn.value]
    if (group != null && typeof group === 'string') group = group.trim()
    if (!group || group === '') group = '未分组'
    next[group] = true
  })
  collapsedGroups.value = next
}

const isProductGroupColumnVisible = computed(() => {
  const pg = productGroupColumn.value
  return pg && selectedColumnProps.value.includes(pg)
})

const isProductGroupHeader = (header) => {
  const s = String(header || '').trim()
  if (!s) return false
  if (s.includes('产品组')) return true
  const lower = s.toLowerCase()
  return lower.includes('productgroup') || lower === 'product group'
}

const findProductGroupColumn = (headers) => {
  if (!Array.isArray(headers)) return null
  return headers.find(isProductGroupHeader) || null
}

const normalizeColName = (name) => String(name ?? '').replace(/^\[|\]$/g, '').replace(/\s+/g, ' ').trim()

const isEffectivelyEmptyCellValue = (value) => {
  if (value === null || value === undefined || value === '') return true
  if (typeof value === 'number') return value === 0
  if (typeof value === 'object' && value !== null) {
    const n = parseFloat(String(value))
    return !isNaN(n) && n === 0
  }
  const s = String(value).trim()
  if (!s || s === '-') return true
  const numericLike = s.replace(/[,，%]/g, '')
  return numericLike === '0' || numericLike === '0.0'
}

const isEmptyHeaderColumnKey = (prop) => {
  if (!prop) return false
  return /^__EMPTY_COL_\d+__$/.test(prop) || /^列\d+$/.test(prop)
}

/** 月度物耗列：物耗 + 某 + 月 + ( + 未知，如「物耗-3月(已扣…」 */
const isMonthlyMaterialCostColumn = (prop) => {
  const n = normalizeColName(prop)
  return /物耗.+月\s*[（(]/.test(n)
}

const shouldHideEmptyMonthlyMaterialColumn = (prop) => {
  return isMonthlyMaterialCostColumn(prop) && fullyEmptyColumnKeys.value.has(prop)
}

const filterHiddenEmptyMonthlyMaterialColumns = (props) => {
  if (!Array.isArray(props)) return props
  return props.filter((p) => !shouldHideEmptyMonthlyMaterialColumn(p))
}

/** 按 Excel 导入表头顺序返回列 prop（全部列等场景使用） */
const getImportHeaderColumnOrder = () => {
  const orderSource = importColumnOrder.value.length > 0
    ? importColumnOrder.value
    : allColumns.value.map((col) => col.prop)
  return filterHiddenEmptyMonthlyMaterialColumns([...orderSource])
}

const isAllColumnsGroupActive = computed(() => currentGroupId.value === MATERIAL_COST_GROUP_ALL)

/** 全部列：严格按导入顺序；其他分组：产品组单独固定在最前 */
const showPinnedProductGroupColumn = computed(() => {
  return !isAllColumnsGroupActive.value && isProductGroupColumnVisible.value
})

const fullyEmptyColumnKeys = ref(new Set())

const computeFullyEmptyColumnKeys = (rows) => {
  const set = new Set()
  if (!Array.isArray(rows) || rows.length === 0) return set
  Object.keys(rows[0]).filter(k => !k.startsWith('_')).forEach((key) => {
    if (rows.every(row => isEffectivelyEmptyCellValue(row[key]))) {
      set.add(key)
    }
  })
  return set
}

/** 保留空表头列，整列为空时将 0 规范为空白展示 */
const normalizeLoadedTableData = (rows) => {
  if (!Array.isArray(rows) || rows.length === 0) return rows
  const emptyKeys = computeFullyEmptyColumnKeys(rows)
  fullyEmptyColumnKeys.value = emptyKeys
  if (emptyKeys.size === 0) return rows
  return rows.map((row) => {
    const next = { ...row }
    emptyKeys.forEach((key) => {
      if (isEffectivelyEmptyCellValue(next[key])) {
        next[key] = ''
      }
    })
    return next
  })
}

const isProjectListColumn = (prop) => {
  const n = normalizeColName(prop)
  return n.includes('项目清单')
}

const isFeeColumn = (prop) => {
  const n = normalizeColName(prop)
  if (isProjectListColumn(prop)) return false
  return n.includes('物耗') || n.includes('费用') || n.includes('生产类') || n.includes('实验类') ||
    n.includes('账面值') || n.includes('MFG') || n.includes('WaferQual') || n.includes('辅耗材') ||
    n.includes('胶水') || n.includes('ECX') || n.includes('DPA') || n.includes('二供') ||
    n.includes('分/盘') || n.includes('交付类')
}

const isFeeTotalColumn = (prop) => {
  const n = normalizeColName(prop)
  return n.includes('价值合计') ||
    (n.includes('合计') && (n.includes('物耗内部') || n.includes('物耗财务') || n.includes('物耗-'))) ||
    /^费用类/.test(n)
}

const isInventoryTotalColumn = (prop) => {
  const n = normalizeColName(prop)
  return n === '库存总价值' || n.includes('库存总价值')
}

const isInventoryDetailColumn = (prop) => {
  const n = normalizeColName(prop)
  if (isInventoryTotalColumn(prop)) return false
  return (n.includes('库存') && (n.includes('无法消耗') || n.includes('缓慢消耗') || n.includes('正常消耗'))) ||
    n.includes('原材料库存') || n.includes('半成品库存') || n.includes('成品库存')
}

const getColumnAlign = (col) => {
  if (col.align) return col.align
  if (isProjectListColumn(col.prop)) return 'left'
  if (isNumericColumn(col.prop)) return 'right'
  return 'center'
}

const formatGroupDisplayName = (text) => {
  if (text === null || text === undefined || text === '') return ''
  return String(text).replace(/合计/g, '').replace(/汇总/g, '').replace(/\s+/g, ' ').trim()
}

const findHeaderByMatcher = (headers, matcher) => headers.find(h => matcher(h))

const reorderHeaders = (headers) => {
  const used = new Set()
  const ordered = []

  const pushHeader = (header, config = {}) => {
    if (header == null || header === undefined) return
    if (isEmptyHeaderColumnKey(header)) {
      if (!used.has(header)) {
        used.add(header)
        ordered.push({ header, config: { width: 72, ...config } })
      }
      return
    }
    if (!header || used.has(header)) return
    used.add(header)
    ordered.push({ header, config })
  }

  FIXED_LEFT_COLUMN_MATCHERS.forEach(({ match, ...config }) => {
    pushHeader(findHeaderByMatcher(headers, match), config)
  })
  AFTER_FIXED_COLUMN_MATCHERS.forEach(({ match, ...config }) => {
    pushHeader(findHeaderByMatcher(headers, match), config)
  })
  headers.forEach(h => {
    if (isEmptyHeaderColumnKey(h)) {
      pushHeader(h, { width: 72 })
      return
    }
    if (!used.has(h) && !isProductGroupHeader(h)) {
      pushHeader(h)
    }
  })
  // 产品组列定义保留在 allColumns 中供列设置，但排在最前
  const pg = headers.find(isProductGroupHeader)
  if (pg) {
    return [{ header: pg, config: { fixed: 'left', width: MATERIAL_COST_PRODUCT_GROUP_MIN_WIDTH } }, ...ordered]
  }
  return ordered
}

/** 按 Excel 原始列顺序构建列定义，仅附加宽度/固定等配置，不再重排 */
const buildAllColumnsWithConfigs = (headers) => {
  return headers.map((header) => {
    let config = {}
    const fixedMatch = FIXED_LEFT_COLUMN_MATCHERS.find(({ match }) => match(header))
    if (fixedMatch) {
      const { match, ...rest } = fixedMatch
      config = { ...rest }
    }
    const afterMatch = AFTER_FIXED_COLUMN_MATCHERS.find(({ match }) => match(header))
    if (afterMatch) {
      const { match, ...rest } = afterMatch
      config = { ...config, ...rest }
    }
    return buildColumnDefinition(header, config)
  })
}

const buildColumnDefinition = (header, config = {}) => {
  const isEmptyHeader = isEmptyHeaderColumnKey(header)
  const norm = isEmptyHeader ? '' : normalizeColName(header)
  let width = config.width || 120
  let align = config.align || 'center'

  if (isEmptyHeader) {
    width = config.width || 72
  } else if (isProductGroupHeader(header)) {
    width = config.width || MATERIAL_COST_PRODUCT_GROUP_MIN_WIDTH
  } else if (isProjectListColumn(header)) {
    width = projectListColumnWidth(header)
    align = 'left'
  } else if (norm.includes('项目号')) {
    width = config.width || 88
    align = 'center'
  } else if (norm.includes('预算使用率') || norm.includes('预算百分比')) {
    width = config.width || 88
    align = 'right'
  } else if (/2026/.test(norm) && (norm.includes('预算') || (norm.includes('物耗') && !norm.includes('财务')))) {
    width = config.width || 140
    align = 'right'
  } else if (isFeeColumn(header)) {
    width = calcMaterialCostColumnWidthByLabel(header)
    align = 'right'
  } else {
    width = calcMaterialCostColumnWidthByLabel(header)
  }

  return {
    prop: header,
    label: isEmptyHeader ? '' : normalizeMaterialCostHeaderName(header),
    width,
    minWidth: width,
    fixed: config.fixed || false,
    align
  }
}

// 动态识别产品组列（按 Excel 列顺序查找，严格匹配「产品组」）
const productGroupColumn = computed(() => {
  const order = importColumnOrder.value.length > 0
    ? importColumnOrder.value
    : (tableData.value[0] ? Object.keys(tableData.value[0]).filter(k => !k.startsWith('_')) : [])
  return findProductGroupColumn(order)
})

// 按产品组分组并计算合计的数据
const displayData = computed(() => {
  const hasFilters = hasActiveHeaderFilters()

  let filteredData = applyMaterialCostHeaderFilters(tableData.value)

  if (filteredData.length === 0) {
    return []
  }

  // 有列筛选时平铺展示，避免折叠分组合计行干扰
  if (hasFilters) {
    return filteredData.map((row, index) => ({
      ...row,
      _displayIndex: index + 1
    }))
  }
  
  // 如果没有产品组列，直接返回原始数据
  if (!productGroupColumn.value) {
    return filteredData
  }
  
  const groups = {}
  
  // 按产品组分组（去空处理）
  filteredData.forEach(item => {
    let group = item[productGroupColumn.value]
    // 去空处理：去除前后空格，如果为空则使用"未分组"
    if (group != null && typeof group === 'string') {
      group = group.trim()
    }
    if (!group || group === '') {
      group = '未分组'
    }
    if (!groups[group]) {
      groups[group] = []
    }
    groups[group].push(item)
  })
  
  // 生成展示数据（包含合计行）
  const result = []
  
  // 产品组自定义排序：模糊匹配
  const productGroupSortOrder = [
    '1.6T/0.8T',
    '800G',
    '400G',
    '200G',
    'AOC',
    '预研',
    '其他',
    '成研'
  ]
  
  // 自定义排序函数
  const sortProductGroups = (groupKeys) => {
    return groupKeys.sort((a, b) => {
      // 模糊匹配函数：检查字符串是否包含关键词（不区分大小写）
      const fuzzyMatch = (str, keyword) => {
        const strLower = String(str || '').toLowerCase()
        const keywordLower = String(keyword || '').toLowerCase()
        return strLower.includes(keywordLower) || keywordLower.includes(strLower)
      }
      
      // 检查是否为"相干"（最后排序）
      const aIsCoherent = fuzzyMatch(a, '相干')
      const bIsCoherent = fuzzyMatch(b, '相干')
      
      if (aIsCoherent && !bIsCoherent) return 1  // a是"相干"，排在后面
      if (!aIsCoherent && bIsCoherent) return -1 // b是"相干"，排在后面
      if (aIsCoherent && bIsCoherent) return a.localeCompare(b, 'zh-CN') // 都是"相干"，按字符串排序
      
      // 查找在排序顺序中的位置
      let aIndex = -1
      let bIndex = -1
      
      for (let i = 0; i < productGroupSortOrder.length; i++) {
        if (aIndex === -1 && fuzzyMatch(a, productGroupSortOrder[i])) {
          aIndex = i
        }
        if (bIndex === -1 && fuzzyMatch(b, productGroupSortOrder[i])) {
          bIndex = i
        }
      }
      
      // 如果都在排序顺序中，按顺序排序
      if (aIndex !== -1 && bIndex !== -1) {
        return aIndex - bIndex
      }
      
      // 如果只有a在排序顺序中，a排在前面
      if (aIndex !== -1 && bIndex === -1) {
        return -1
      }
      
      // 如果只有b在排序顺序中，b排在前面
      if (aIndex === -1 && bIndex !== -1) {
        return 1
      }
      
      // 如果都不在排序顺序中，按字符串排序（在"相干"之前）
      return a.localeCompare(b, 'zh-CN')
    })
  }
  
  const sortedGroups = sortProductGroups(Object.keys(groups))
  
  // 模糊匹配函数
  const fuzzyMatch = (str, keyword) => {
    const strLower = String(str || '').toLowerCase()
    const keywordLower = String(keyword || '').toLowerCase()
    return strLower.includes(keywordLower) || keywordLower.includes(strLower)
  }
  
  // 收集需要汇总的分组（除了"相干"之外的所有分组）
  const summaryGroupItems = []
  let hasSummaryGroups = false
  let coherentIndex = -1
  
  // 找到需要汇总的分组和"相干"的位置
  sortedGroups.forEach((group, index) => {
    if (fuzzyMatch(group, '相干')) {
      coherentIndex = index
    } else {
      // 收集所有非"相干"的分组数据
      hasSummaryGroups = true
      summaryGroupItems.push(...groups[group])
    }
  })
  
  // 创建汇总合计行的辅助函数
  const createSummarySubtotal = () => {
    if (!hasSummaryGroups || summaryGroupItems.length === 0) {
      return null
    }
    
    const summarySubtotal = {
      _isSubtotal: true,
      _groupKey: '非相干 汇总',
      _count: summaryGroupItems.length,
      _groupColorIndex: -1,
      _isSummaryTotal: true
    }
    
    const firstItem = summaryGroupItems[0]
    const pgColumn = productGroupColumn.value
    Object.keys(firstItem).forEach(key => {
      if (key === pgColumn) {
        summarySubtotal[key] = '非相干'
      } else if (key.startsWith('_')) {
        return
      } else {
        summarySubtotal[key] = ''
      }
    })
    
    // 计算汇总合计
    Object.keys(firstItem).forEach(key => {
      if (key.startsWith('_') || key === pgColumn) {
        return
      }

      if (isEmptyHeaderColumnKey(key) || fullyEmptyColumnKeys.value.has(key)) {
        summarySubtotal[key] = ''
        return
      }
      
      if (isBudgetUsageColumn(key)) {
        fillBudgetUsageSubtotalCell(summarySubtotal, key, summaryGroupItems)
        return
      }
      
      // 数值列合计逻辑
      let isNumericColumn = true
      let isPercentageColumn = false
      let percentageCount = 0
      let validCount = 0
      
      for (let item of summaryGroupItems) {
        const val = item[key]
        if (val === null || val === undefined || val === '') {
          continue
        }
        
        validCount++
        let isNumeric = false
        
        if (typeof val === 'number') {
          isNumeric = true
        } else if (typeof val === 'object') {
          isNumeric = true
        } else if (typeof val === 'string') {
          const strVal = val.toString().trim()
          if (strVal.includes('%')) {
            percentageCount++
            isNumeric = true
          } else {
            const cleanStr = strVal.replace(/[,，]/g, '')
            if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
              isNumeric = true
            }
          }
        }
        
        if (!isNumeric) {
          isNumericColumn = false
          break
        }
      }
      
      if (validCount > 0 && percentageCount / validCount > 0.5) {
        isPercentageColumn = true
      }
      
      if (isNumericColumn) {
        if (isPercentageColumn) {
          summarySubtotal[key] = ''
        } else {
          summarySubtotal[key] = summaryGroupItems.reduce((sum, item) => {
            const val = item[key]
            if (val === null || val === undefined || val === '') {
              return sum
            }
            let num = 0
            if (typeof val === 'number') {
              num = val
            } else if (typeof val === 'object') {
              num = parseFloat(val.toString()) || 0
            } else if (typeof val === 'string') {
              const numStr = val.toString().replace(/[,，]/g, '').trim()
              num = parseFloat(numStr) || 0
            } else {
              num = parseFloat(val) || 0
            }
            return sum + (isNaN(num) ? 0 : num)
          }, 0)
        }
      }
    })
    
    return summarySubtotal
  }
  
  // 在遍历分组之前，先将"非相干 汇总"行添加到最上面（始终显示）
  if (hasSummaryGroups && summaryGroupItems.length > 0) {
    const summarySubtotal = createSummarySubtotal()
    if (summarySubtotal) {
      result.push(summarySubtotal)
    }
  }
  
  sortedGroups.forEach((group, groupIndex) => {
    // 如果"非相干 汇总"是折叠状态，且当前分组不是"相干"，则跳过该分组（不显示合计行和明细行）
    if (isSummaryCollapsed.value && !fuzzyMatch(group, '相干')) {
      return
    }
    
    let items = groups[group]
    
    // 分组内排序
    if (sortColumn.value && sortOrder.value && items.length > 0) {
      items = [...items].sort((a, b) => {
        const aVal = a[sortColumn.value]
        const bVal = b[sortColumn.value]
        
        // 处理 null/undefined
        if (aVal === null || aVal === undefined) return 1
        if (bVal === null || bVal === undefined) return -1
        
        // 处理数字
        if (typeof aVal === 'number' && typeof bVal === 'number') {
          return sortOrder.value === 'asc' ? aVal - bVal : bVal - aVal
        }
        
        // 处理字符串（包括百分比）
        const aStr = String(aVal)
        const bStr = String(bVal)
        
        // 尝试提取数字（处理百分比等）
        const aNum = parseFloat(aStr.replace(/[^\d.-]/g, ''))
        const bNum = parseFloat(bStr.replace(/[^\d.-]/g, ''))
        
        if (!isNaN(aNum) && !isNaN(bNum)) {
          return sortOrder.value === 'asc' ? aNum - bNum : bNum - aNum
        }
        
        // 字符串比较
        return sortOrder.value === 'asc' 
          ? aStr.localeCompare(bStr, 'zh-CN')
          : bStr.localeCompare(aStr, 'zh-CN')
      })
    }
    
    // 计算合计
    const subtotal = {
      _isSubtotal: true,
      _groupKey: group,
      _count: items.length,
      _groupColorIndex: groupIndex
    }
    
    // 初始化所有字段
    const firstItem = items[0]
    const pgColumn = productGroupColumn.value
    Object.keys(firstItem).forEach(key => {
      if (key === pgColumn) {
        subtotal[key] = group
      } else if (key.startsWith('_')) {
        // 跳过内部字段
        return
      } else {
        subtotal[key] = ''
    }
    })
    
    // 动态识别数值列并计算合计（只有纯数字列才合计）
    Object.keys(firstItem).forEach(key => {
      if (key.startsWith('_') || key === pgColumn) {
        return
      }

      if (isEmptyHeaderColumnKey(key) || fullyEmptyColumnKeys.value.has(key)) {
        subtotal[key] = ''
        return
      }
      
      if (isBudgetUsageColumn(key)) {
        fillBudgetUsageSubtotalCell(subtotal, key, items)
        return
      }
      
      // 检查该列是否为百分比列或纯数值列
      let isNumericColumn = true
      let isPercentageColumn = false
      let percentageCount = 0
      let validCount = 0
      
      for (let item of items) {
        const val = item[key]
        if (val === null || val === undefined || val === '') {
          continue // 跳过空值
        }
        
        validCount++
        
        // 判断是否为纯数值或百分比
        let isNumeric = false
        
        if (typeof val === 'number') {
          // 数字类型：是数值
          isNumeric = true
        } else if (typeof val === 'object') {
          // BigDecimal 等对象类型：是数值
          isNumeric = true
        } else if (typeof val === 'string') {
          // 字符串：检查是否为百分比或纯数字
          const strVal = val.toString().trim()
          
          // 检查是否为百分比（如：80%、80.5%）
          if (strVal.includes('%')) {
            percentageCount++
            isNumeric = true
          } else {
            // 检查是否为纯数字
            const cleanStr = strVal.replace(/[,，]/g, '')
            if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
              isNumeric = true
            } else {
              isNumeric = false
            }
          }
        } else {
          isNumeric = false
        }
        
        // 只要有一个非数值，整列就不是数值列
        if (!isNumeric) {
          isNumericColumn = false
          break
        }
      }
      
      // 如果超过50%是百分比，则认为是百分比列
      if (validCount > 0 && percentageCount / validCount > 0.5) {
        isPercentageColumn = true
      }
      
      // 只有纯数值列才计算合计
      if (isNumericColumn) {
        if (isPercentageColumn) {
          // 百分比列：不合计（百分比不应该合计）
          subtotal[key] = ''
        } else {
          // 普通数值列：计算求和
          subtotal[key] = items.reduce((sum, item) => {
            const val = item[key]
            if (val === null || val === undefined || val === '') {
              return sum
            }
            // 处理BigDecimal、Number或字符串数字
            let num = 0
            if (typeof val === 'number') {
              num = val
            } else if (typeof val === 'object') {
              num = parseFloat(val.toString()) || 0
            } else if (typeof val === 'string') {
              const numStr = val.toString().replace(/[,，]/g, '').trim()
              num = parseFloat(numStr) || 0
            } else {
              num = parseFloat(val) || 0
            }
            return sum + (isNaN(num) ? 0 : num)
          }, 0)
        }
      }
      // 非数值列保持为空字符串（已在初始化时设置）
    })
    
    // 添加合计行（始终显示）
    result.push(subtotal)
    
    // 判断是否应该显示明细行
    const shouldShowDetails = !collapsedGroups.value[group]
    
    // 如果该组未折叠，添加明细行
    if (shouldShowDetails) {
      result.push(...items)
    }
  })
  
  // 重新分配连续的序号（只给明细行分配序号）
  let sequenceNum = 1
  result.forEach(row => {
    if (!row._isSubtotal) {
      row._displayIndex = sequenceNum++
    }
  })
  
  return result
})

const filteredAllColumns = computed(() => {
  if (!columnSearchText.value) return allColumns.value
  const searchText = columnSearchText.value.toLowerCase()
  return allColumns.value.filter(col => 
    col.label.toLowerCase().includes(searchText) || 
    col.prop.toLowerCase().includes(searchText)
  )
})

// 可用列（未选中的列）
const availableColumns = computed(() => {
  const selectedSet = new Set(tempSelectedColumns.value)
  return filteredAllColumns.value.filter(col => !selectedSet.has(col.prop))
})

// 获取列标签
const getColumnLabel = (prop) => {
  if (isEmptyHeaderColumnKey(prop)) return ''
  const col = allColumns.value.find(c => c.prop === prop)
  const raw = col ? col.label : prop
  return normalizeMaterialCostHeaderName(raw)
}


const currentGroup = computed(() => {
  const found = columnGroups.value.find((g) => g.id === currentGroupId.value)
  if (found) return found
  if (currentGroupId.value === MATERIAL_COST_DEFAULT_GROUP_ID) {
    return MATERIAL_COST_DEFAULT_GROUP_META
  }
  if (currentGroupId.value === MATERIAL_COST_GROUP_ALL) {
    return MATERIAL_COST_GROUP_ALL_META
  }
  return null
})

const extractCustomColumnGroups = (groups) => {
  return (groups || []).filter((g) => !isMaterialCostBuiltinGroup(g))
}

const getDefaultGroupColumnMatchersContext = () => ({
  isProductGroupHeader,
  isBudgetUsageColumn
})

const resolveDefaultGroupColumnProps = () => {
  if (!allColumns.value.length) return []
  const orderSource = importColumnOrder.value.length > 0
    ? importColumnOrder.value
    : allColumns.value.map((col) => col.prop)
  const colByProp = new Map(allColumns.value.map((col) => [col.prop, col]))
  const ctx = getDefaultGroupColumnMatchersContext()
  const used = new Set()
  const resolved = []

  const tryPick = (prop) => {
    if (!prop || used.has(prop)) return false
    const col = colByProp.get(prop)
    if (!col) return false
    used.add(prop)
    resolved.push(prop)
    return true
  }

  MATERIAL_COST_DEFAULT_GROUP_MATCHERS.forEach((matcher) => {
    const tryPickForPass = (pass) => {
      for (const prop of orderSource) {
        const col = colByProp.get(prop)
        if (!col) continue
        const norm = getMaterialCostColumnNorm(col)
        if (!isMaterialCostDefaultGroupMatcherHit(matcher, pass, norm, prop, ctx)) continue
        if (tryPick(prop)) return true
      }
      return false
    }
    tryPickForPass('exact') || tryPickForPass('fuzzy')
  })

  return resolved
}

const ensureBuiltinColumnGroups = () => {
  const defaultColumns = resolveDefaultGroupColumnProps()
  const defaultGroup = {
    ...MATERIAL_COST_DEFAULT_GROUP_META,
    columns: defaultColumns
  }
  const allGroup = {
    ...MATERIAL_COST_GROUP_ALL_META,
    columns: []
  }
  const customGroups = extractCustomColumnGroups(columnGroups.value)
  columnGroups.value = [defaultGroup, allGroup, ...customGroups]
}

const getGroupColumnCount = (group) => {
  if (group?.id === MATERIAL_COST_DEFAULT_GROUP_ID) {
    const cols = resolveDefaultGroupColumnProps()
    return cols.length > 0 ? cols.length : (group.columns?.length || 0)
  }
  if (group?.id === MATERIAL_COST_GROUP_ALL) {
    return getImportHeaderColumnOrder().length
  }
  return group?.columns?.length || 0
}

// 判断是否全部展开
const isAllExpanded = computed(() => {
  // 如果没有产品组列，返回true
  if (!productGroupColumn.value || tableData.value.length === 0) {
    return true
  }
  
  // 获取所有分组（与displayData中的逻辑保持一致）
  const groups = {}
  tableData.value.forEach(item => {
    let group = item[productGroupColumn.value]
    // 去空处理（与分组逻辑保持一致）
    if (group != null && typeof group === 'string') {
      group = group.trim()
    }
    if (!group || group === '') {
      group = '未分组'
    }
    if (!groups[group]) {
      groups[group] = true
    }
  })
  
  // 检查是否有折叠的分组
  const groupKeys = Object.keys(groups)
  if (groupKeys.length === 0) return true
  
  // 如果有任何一个分组是折叠的，就返回false
  return groupKeys.every(key => !collapsedGroups.value[key])
})

// 样式
const baseHeaderCellStyle = {
  background: '#B7DEE8',
  color: '#333333',
  textAlign: 'center',
  fontSize: '11px',
  padding: '4px 8px',
  whiteSpace: 'normal',
  wordBreak: 'break-word',
  fontWeight: '500'
}

const getContrastTextColor = (hex) => {
  if (!hex || typeof hex !== 'string') return '#333333'
  const h = hex.replace('#', '')
  if (h.length < 6) return '#333333'
  const r = parseInt(h.substring(0, 2), 16)
  const g = parseInt(h.substring(2, 4), 16)
  const b = parseInt(h.substring(4, 6), 16)
  if ([r, g, b].some((n) => Number.isNaN(n))) return '#333333'
  const luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255
  return luminance > 0.6 ? '#333333' : '#ffffff'
}

const getHeaderCellStyle = ({ column }) => {
  const prop = column?.property
  const style = { ...baseHeaderCellStyle }
  if (!prop) return style

  const excelBg = headerColors.value[prop]
  if (excelBg) {
    return {
      ...style,
      background: excelBg,
      color: getContrastTextColor(excelBg)
    }
  }

  if (isFeeTotalColumn(prop)) {
    return {
      ...style,
      background: '#F4B183',
      color: '#1a1a1a',
      fontWeight: '700'
    }
  }
  if (isInventoryTotalColumn(prop)) {
    return {
      ...style,
      background: '#2E75B6',
      color: '#ffffff',
      fontWeight: '700'
    }
  }
  if (isInventoryDetailColumn(prop)) {
    return {
      ...style,
      background: '#D6EAF2',
      color: '#333333',
      fontWeight: '500'
    }
  }
  return style
}

// 使用全局统一的字体样式（与 budget 页面保持一致）
const cellStyle = {
  fontSize: '11px',
  padding: '1px 6px',
  color: '#000000'
}

// 方法
const showColumnSelector = () => {
  tempSelectedColumns.value = [...selectedColumnProps.value]
  columnSelectorVisible.value = true
  nextTick(() => {
    initSortable()
  })
}

const cancelColumnSelection = () => {
  columnSelectorVisible.value = false
  if (sortableInstance) {
    sortableInstance.destroy()
    sortableInstance = null
  }
}

const initSortable = () => {
  if (sortableInstance) {
    sortableInstance.destroy()
  }
  if (sortableListRef.value) {
    sortableInstance = Sortable.create(sortableListRef.value, {
      animation: 150,
      onEnd: (evt) => {
        const { oldIndex, newIndex } = evt
        if (oldIndex !== newIndex) {
          const moved = tempSelectedColumns.value.splice(oldIndex, 1)[0]
          tempSelectedColumns.value.splice(newIndex, 0, moved)
        }
      }
    })
  }
}

const addColumn = (prop) => {
  if (!tempSelectedColumns.value.includes(prop)) {
    tempSelectedColumns.value.push(prop)
  }
}

const removeColumn = (prop) => {
  const index = tempSelectedColumns.value.indexOf(prop)
  if (index > -1) {
    tempSelectedColumns.value.splice(index, 1)
  }
}

const addAllColumns = () => {
  tempSelectedColumns.value = getImportHeaderColumnOrder()
}

const removeAllColumns = () => {
  tempSelectedColumns.value = []
}

const applyColumnSelection = () => {
  selectedColumnProps.value = [...tempSelectedColumns.value]
  saveSettings()
  columnSelectorVisible.value = false
  if (sortableInstance) {
    sortableInstance.destroy()
    sortableInstance = null
  }
  ElMessage.success('列设置已应用')
  
}

// 处理删除分组
const handleDeleteGroup = (groupId) => {
  if (isMaterialCostBuiltinGroup({ id: groupId })) {
    ElMessage.warning('内置分组不可删除')
    return
  }
  if (currentGroupId.value === groupId) {
    ElMessage.warning('不能删除当前正在使用的分组，请先切换到其他分组')
    return
  }
  deleteGroup(groupId)
}

const deleteGroup = (groupId) => {
  ElMessageBox.confirm('确定要删除这个分组吗？', '提示', {
    type: 'warning'
  }).then(() => {
    columnGroups.value = extractCustomColumnGroups(columnGroups.value.filter((g) => g.id !== groupId))
    ensureBuiltinColumnGroups()
    if (currentGroupId.value === groupId) {
      currentGroupId.value = MATERIAL_COST_DEFAULT_GROUP_ID
    }
    saveSettings()
    ElMessage.success('分组已删除')
  }).catch(() => {})
}

const applyGroup = () => {
  applyGroupOnLoad()
  saveSettings()
  ElMessage.success('已切换分组')
}


const showSaveGroupDialog = () => {
  if (tempSelectedColumns.value.length === 0) {
    ElMessage.warning('请先选择至少一列')
    return
  }
  newGroupForm.value = {
    name: '',
    description: ''
  }
  saveGroupDialogVisible.value = true
}

const saveGroupFromColumnSelector = async () => {
  if (!newGroupForm.value.name.trim()) {
    ElMessage.warning('请输入分组名称')
    return
  }

  const groupName = newGroupForm.value.name.trim()
  if (groupName === MATERIAL_COST_DEFAULT_GROUP_META.name || groupName === MATERIAL_COST_GROUP_ALL_META.name) {
    ElMessage.warning('不能与内置分组重名')
    return
  }
  
  if (tempSelectedColumns.value.length === 0) {
    ElMessage.warning('请至少选择一列')
    return
  }

  let mergedCustom = extractCustomColumnGroups(columnGroups.value)
  try {
    const response = await getMaterialCostSettings()
    if (response.code === 200 && response.data?.columnGroups) {
      mergedCustom = extractCustomColumnGroups(response.data.columnGroups)
    }
  } catch (e) {
    console.warn('保存前同步分组失败，使用本地列表:', e)
  }

  if (mergedCustom.some((g) => g.name === groupName)) {
    ElMessage.warning('分组名称已存在')
    return
  }

  const newGroup = {
    id: Date.now().toString(),
    name: groupName,
    description: newGroupForm.value.description.trim(),
    columns: [...tempSelectedColumns.value]
  }
  
  columnGroups.value = [...mergedCustom, newGroup]
  ensureBuiltinColumnGroups()
  await saveSettings()
  saveGroupDialogVisible.value = false
  ElMessage.success('分组保存成功')
  
  // 保存成功后关闭列设置对话框
  columnSelectorVisible.value = false
  if (sortableInstance) {
    sortableInstance.destroy()
    sortableInstance = null
  }
}

// 导出当前显示的数据为 Excel
const exportData = async () => {
  if (displayData.value.length === 0) {
    ElMessage.warning('没有数据可导出')
    return
  }
  
  const loading = ElLoading.service({
    lock: true,
    text: '正在导出数据，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    // 使用 setTimeout 确保遮罩层显示
    await new Promise(resolve => setTimeout(resolve, 100))
    
    // 获取当前可见的列
    const columns = visibleColumns.value
    
    // 构建表头
    const headers = columns.map(col => col.label)
    
    // 构建数据行（只导出当前显示的数据，包括合计行和展开的明细行）
    const rows = displayData.value.map((row) => {
      const rowData = []
      columns.forEach(col => {
        let value = row[col.prop]
        
        // 如果是合计行，使用格式化后的值
        if (row._isSubtotal) {
          if (col.prop === 'productGroup') {
            value = row[col.prop] || ''
          } else {
            value = formatSubtotalValue(col.prop, row[col.prop])
          }
        } else {
          // 明细行使用格式化后的值
          value = formatValue(col.prop, row[col.prop])
        }
        
        // 处理空值
        if (value === null || value === undefined || value === '-') {
          value = ''
        }
        
        rowData.push(value)
      })
      return rowData
    })
    
    // 构建工作表数据
    const worksheetData = [headers, ...rows]
    
    // 创建工作表
    const worksheet = XLSX.utils.aoa_to_sheet(worksheetData)
    
    // 设置列宽
    const colWidths = columns.map(col => ({ wch: Math.max(col.label.length, 12) }))
    worksheet['!cols'] = colWidths
    
    // 创建工作簿
    const workbook = XLSX.utils.book_new()
    XLSX.utils.book_append_sheet(workbook, worksheet, '物耗数据')
    
    // 生成文件名（包含当前日期时间）
    const now = new Date()
    const dateStr = now.toISOString().slice(0, 10).replace(/-/g, '')
    const timeStr = now.toTimeString().slice(0, 8).replace(/:/g, '')
    const fileName = `物耗数据_${dateStr}_${timeStr}.xlsx`
    
    // 导出文件
    XLSX.writeFile(workbook, fileName)
    
    ElMessage.success('导出成功')
  } catch (error) {
    console.error('导出失败:', error)
    if (error.message && error.message.includes('XLSX')) {
      ElMessage.error('导出失败：请先安装 xlsx 库，运行 npm install xlsx')
    } else {
      ElMessage.error('导出失败：' + (error.message || '未知错误'))
    }
  } finally {
    loading.close()
  }
}

// 显示导出选项对话框
const showExportOptionDialog = () => {
  exportOptionDialogVisible.value = true
}

// 导出原文件
const handleExportOriginalFile = async () => {
  const fileId = currentVersionFileId.value
  if (!fileId) {
    ElMessage.warning('当前版本没有关联的原文件，请重新导入该版本 Excel')
    exportOptionDialogVisible.value = false
    return
  }

  const meta = loadedVersionMeta.value
  const versionLabel = meta
    ? `${meta.version}（${meta.year}年${meta.month}月，ID:${meta.importId}，fileId:${fileId}）`
    : `fileId:${fileId}`
  
  const loading = ElLoading.service({
    lock: true,
    text: `正在下载原文件 ${versionLabel}...`,
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    await downloadExcelFile(fileId)
    ElMessage.success(`原文件下载成功（${versionLabel}）`)
    exportOptionDialogVisible.value = false
  } catch (error) {
    console.error('下载原文件失败:', error)
    ElMessage.error('下载原文件失败：' + (error.message || '未知错误'))
  } finally {
    loading.close()
  }
}

// 导出当前展示数据
const handleExportCurrentData = () => {
  exportOptionDialogVisible.value = false
  exportData()
}

// 查找匹配的列名（模糊匹配）
const findMatchingColumn = (pattern) => {
  return allColumns.value.find(col => 
    col.label && col.label.includes(pattern) || col.prop && col.prop.includes(pattern)
  )
}

const normalizeMaterialCostColumnLabel = (name) => {
  return normalizeMaterialCostHeaderName(name)
}

const getMaterialCostColumnNorm = (col) => {
  return normalizeMaterialCostColumnLabel(col?.prop || col?.label || '')
}

const isBudgetUsageColumn = (prop) => {
  const p = normalizeMaterialCostColumnLabel(prop)
  return p === '预算使用率' || p.includes('预算使用率') || p === '预算百分比' || p.includes('预算百分比')
}

/** 分子：物耗-预算 / 物耗预算 / {year}物耗（如 2026物耗） */
const findBudgetUsageNumeratorColumn = () => {
  const cols = allColumns.value || []
  const exact = cols.find((col) => {
    const n = getMaterialCostColumnNorm(col)
    return n === '物耗-预算' || n === '物耗预算' || n.includes('物耗-预算')
  })
  if (exact) return exact
  const yearMaterial = cols.find((col) => {
    const n = getMaterialCostColumnNorm(col).replace(/\s/g, '')
    return /^\d{4}物耗$/.test(n)
  })
  if (yearMaterial) return yearMaterial
  return cols.find((col) => {
    const n = getMaterialCostColumnNorm(col)
    if (!n.includes('物耗') || n.includes('物耗财务')) return false
    if (isBudgetUsageColumn(n)) return false
    if (n.includes('使用率') || n.includes('百分比')) return false
    const compact = n.replace(/\s/g, '')
    return /^\d{4}.+物耗$/.test(compact) || (n.endsWith('物耗') && !n.includes('合计'))
  }) || null
}

/** 分母：物耗财务-合计 */
const findMaterialFinanceTotalColumn = () => {
  return (
    findMatchingColumn('物耗财务-合计') ||
    findMatchingColumn('物耗财务合计') ||
    (allColumns.value || []).find((col) => {
      const n = getMaterialCostColumnNorm(col)
      return n.includes('物耗财务') && n.includes('合计')
    }) ||
    null
  )
}

/** 年度预算列（如 2026预算） */
const findYearBudgetColumn = () => {
  const cols = allColumns.value || []
  const exact = cols.find((col) => {
    if (isBudgetUsageColumn(col.prop)) return false
    const compact = getMaterialCostColumnNorm(col).replace(/\s/g, '')
    return /^\d{4}预算$/.test(compact)
  })
  if (exact) return exact
  return cols.find((col) => {
    if (isBudgetUsageColumn(col.prop)) return false
    const n = getMaterialCostColumnNorm(col)
    const compact = n.replace(/\s/g, '')
    if (!/^\d{4}/.test(compact) || !n.includes('预算')) return false
    return !n.includes('使用率') && !n.includes('百分比')
  }) || null
}

/** 兼容旧名 */
const findBudgetUsageDenominatorColumn = () => findMaterialFinanceTotalColumn()

/** 预算使用率（合并行）= 物耗财务-合计 ÷ 年度预算 */
const computeBudgetUsageRatio = (numerator, denominator) => {
  if (numerator === null || denominator === null || denominator === 0) return null
  const ratio = numerator / denominator
  return isFinite(ratio) && !isNaN(ratio) ? ratio : null
}

const formatBudgetUsageRatioAsPercent = (ratio) => {
  if (ratio === null) return ''
  return `${Math.round(ratio * 100)}%`
}

const formatImportedBudgetUsageDisplay = (value) => {
  if (value === null || value === undefined || value === '') return null
  const isInvalidStr = (strVal) => {
    if (!strVal) return true
    return strVal === 'Infinity' || strVal === 'NaN' || strVal === '-' || strVal === 'N/A' ||
      strVal === '∞' || strVal === 'inf' || strVal === '#DIV/0!' || strVal === '#VALUE!' ||
      strVal === '#REF!' || strVal === '#NAME?' || strVal === '#NUM!' || strVal === '#NULL!' ||
      strVal.startsWith('=') || strVal.toUpperCase().includes('IFERROR') ||
      strVal.toUpperCase().includes('ERROR') || strVal.toUpperCase().includes('FORMULA')
  }
  if (typeof value === 'string') {
    const strVal = value.trim()
    if (isInvalidStr(strVal)) return null
    if (strVal.includes('%')) {
      const n = parseFloat(strVal.replace(/[,，%]/g, '').trim())
      return !isNaN(n) && isFinite(n) ? `${Math.round(n)}%` : strVal
    }
    const n = parseFloat(strVal.replace(/[,，]/g, '').trim())
    if (isNaN(n) || !isFinite(n)) return null
    if (n > 0 && n <= 1.5) return `${Math.round(n * 100)}%`
    return `${Math.round(n)}%`
  }
  if (typeof value === 'number') {
    if (!isFinite(value) || isNaN(value)) return null
    if (value > 0 && value <= 1.5) return `${Math.round(value * 100)}%`
    return `${Math.round(value)}%`
  }
  if (typeof value === 'object') {
    const strVal = value.toString().trim()
    if (isInvalidStr(strVal)) return null
    const n = parseFloat(strVal.replace(/[,，%]/g, '').trim())
    if (isNaN(n) || !isFinite(n)) return null
    if (n > 0 && n <= 1.5) return `${Math.round(n * 100)}%`
    return `${Math.round(n)}%`
  }
  return null
}

const computeBudgetUsageFromRow = (row) => {
  if (!row) return ''
  const numCol = findBudgetUsageNumeratorColumn()
  const denCol = findBudgetUsageDenominatorColumn()
  if (!numCol || !denCol) return ''
  const numerator = getNumericValue(row[numCol.prop])
  const denominator = getNumericValue(row[denCol.prop])
  return formatBudgetUsageRatioAsPercent(computeBudgetUsageRatio(numerator, denominator))
}

const computeBudgetUsageSubtotalFromItems = (items) => {
  const financeCol = findMaterialFinanceTotalColumn()
  const budgetCol = findYearBudgetColumn()
  if (!financeCol || !budgetCol || !items?.length) return null
  let totalFinance = 0
  let totalBudget = 0
  items.forEach((item) => {
    const finance = getNumericValue(item[financeCol.prop])
    const budget = getNumericValue(item[budgetCol.prop])
    if (finance !== null) totalFinance += finance
    if (budget !== null) totalBudget += budget
  })
  return computeBudgetUsageRatio(totalFinance, totalBudget)
}

const computeBudgetUsageFromSubtotalRow = (row) => {
  if (!row?._isSubtotal) return ''
  const financeCol = findMaterialFinanceTotalColumn()
  const budgetCol = findYearBudgetColumn()
  if (!financeCol || !budgetCol) return ''
  const finance = getNumericValue(row[financeCol.prop])
  const budget = getNumericValue(row[budgetCol.prop])
  return formatBudgetUsageRatioAsPercent(computeBudgetUsageRatio(finance, budget))
}

const fillBudgetUsageSubtotalCell = (subtotal, key, items) => {
  const ratio = computeBudgetUsageSubtotalFromItems(items)
  subtotal[key] = ratio === null ? '' : parseFloat(ratio.toFixed(4))
}

// 获取数值（处理各种类型）
const getNumericValue = (val) => {
  if (val === null || val === undefined || val === '') {
    return null
  }
  
  if (typeof val === 'number') {
    if (!isFinite(val) || isNaN(val)) {
      return null
    }
    return val
  }
  
  if (typeof val === 'string') {
    const strVal = val.trim()
    // 检查是否为特殊值或公式
    if (strVal === 'Infinity' || strVal === 'NaN' || strVal === '-' || strVal === 'N/A' || 
        strVal === '∞' || strVal === 'inf' || strVal === '#DIV/0!' || strVal === '#VALUE!' || 
        strVal === '#REF!' || strVal === '#NAME?' || strVal === '#NUM!' || strVal === '#NULL!' ||
        strVal.startsWith('=') || strVal.toUpperCase().includes('IFERROR') || 
        strVal.toUpperCase().includes('ERROR') || strVal.toUpperCase().includes('FORMULA')) {
      return null
    }
    // 尝试解析为数字
    const cleanStr = strVal.replace(/[,，%]/g, '').trim()
    if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
      const num = parseFloat(cleanStr)
      return isFinite(num) && !isNaN(num) ? num : null
    }
    return null
  }
  
  if (typeof val === 'object') {
    const strVal = val.toString().trim()
    if (strVal === 'Infinity' || strVal === 'NaN' || strVal === '-' || strVal === 'N/A' || 
        strVal === '∞' || strVal === 'inf' || strVal.toUpperCase().includes('IFERROR')) {
      return null
    }
    const num = parseFloat(strVal)
    return isFinite(num) && !isNaN(num) ? num : null
  }
  
  return null
}

const formatValue = (prop, value, row = null) => {
  if (fullyEmptyColumnKeys.value.has(prop) && isEffectivelyEmptyCellValue(value)) {
    return ''
  }

  // 预算使用率：明细行优先读导入值；合并行按 物耗财务-合计 ÷ 年度预算 实时计算
  if (isBudgetUsageColumn(prop)) {
    if (row?._isSubtotal) {
      const fromSubtotal = computeBudgetUsageFromSubtotalRow(row)
      if (fromSubtotal) return fromSubtotal
    }
    const imported = formatImportedBudgetUsageDisplay(value)
    if (imported !== null) return imported
    return computeBudgetUsageFromRow(row)
  }

  if (value === null || value === undefined || value === '') {
    return ''
  }
  
  // 如果是字符串且包含%，直接返回原值（已在后端作为字符串存储）
  if (typeof value === 'string' && value.toString().includes('%')) {
    return value // 百分比直接显示原值
  }
  
  // 判断是否为数值并进行四舍五入
  let numValue = null
  if (typeof value === 'number') {
    numValue = value
  } else if (typeof value === 'object') {
    // BigDecimal 等对象类型
    numValue = parseFloat(value.toString())
  } else if (typeof value === 'string') {
    // 字符串：检查是否为纯数字
    const strVal = value.toString().trim()
    const cleanStr = strVal.replace(/[,，]/g, '')
    if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
      numValue = parseFloat(cleanStr)
    }
  }
  
  // 如果是数值，四舍五入到整数并添加千分位
  if (numValue !== null && !isNaN(numValue)) {
    const rounded = Math.round(numValue) // 四舍五入到整数
    return rounded.toLocaleString('zh-CN') // 添加千分位
  }
  
  // 非数值：直接返回原值
  return value
}

// 判断是否为转产状态列（研发→量产转产进度，与通用 Status 列区分）
const isTransferStatusColumn = (prop) => {
  if (!prop) return false
  const p = String(prop).trim()
  return p === '转产状态' || p.toLowerCase() === '转产状态'
}

// 判断是否为状态列
const isStatusColumn = (prop) => {
  if (!prop) return false
  if (isTransferStatusColumn(prop)) return true
  const propLower = prop.toLowerCase()
  return propLower.includes('status') ||
         prop === 'status' ||
         prop === 'Status'
}

// 判断列是否为纯数值列（用于对齐方式）
const isNumericColumn = (prop) => {
  if (!prop || !tableData.value || tableData.value.length === 0) return false
  if (isEmptyHeaderColumnKey(prop)) return false
  
  // 排除状态列
  if (isStatusColumn(prop)) return false
  
  // 排除产品组列
  if (prop === productGroupColumn.value) return false
  
  // 检查该列的所有非空值，判断是否为纯数值列
  let validCount = 0
  let numericCount = 0
  let percentageCount = 0
  
  for (let item of tableData.value) {
    const val = item[prop]
    if (val === null || val === undefined || val === '') {
      continue
    }
    
    validCount++
    let isNumeric = false
    
    if (typeof val === 'number') {
      isNumeric = true
      numericCount++
    } else if (typeof val === 'object') {
      // BigDecimal 等对象类型
      isNumeric = true
      numericCount++
    } else if (typeof val === 'string') {
      const strVal = val.toString().trim()
      
      // 检查是否为百分比
      if (strVal.includes('%')) {
        percentageCount++
        isNumeric = true
      } else {
        // 检查是否为纯数字（允许千分位逗号）
        const cleanStr = strVal.replace(/[,，]/g, '').trim()
        if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
          isNumeric = true
          numericCount++
        }
      }
    }
    
    // 如果遇到非数值，且不是百分比，则不是纯数值列
    if (!isNumeric) {
      return false
    }
  }
  
  // 如果有效值少于3个，不认为是数值列
  if (validCount < 3) return false
  
  // 如果超过50%是百分比，不认为是纯数值列（百分比列应该居中）
  if (validCount > 0 && percentageCount / validCount > 0.5) {
    return false
  }
  
  // 如果大部分是数值，认为是数值列
  return numericCount > 0 && numericCount / validCount > 0.8
}

// 转产状态配色：按「研发→量产」生命周期语义赋色
const getTransferStatusClass = (value) => {
  if (!value) return 'status-default'

  const valueStr = String(value).trim()
  const upper = valueStr.toUpperCase()

  const transferMap = {
    // 未转产：仍在研发侧，尚未转入量产线 → 红色警示
    '未转': 'status-transfer-not',
    '未转产': 'status-transfer-not',

    // 待转产：已计划转产、等待执行 → 琥珀色（等待中）
    '待转产': 'status-transfer-pending',

    // 转产中：正在从研发向量产迁移 → 青色（进行中）
    '转产中': 'status-transfer-progress',
    '转产': 'status-transfer-progress',

    // 早期 NPI 阶段 → 靛紫（研发早期）
    'ALPHA': 'status-transfer-early',
    'CONPI': 'status-transfer-early',
    'NPI': 'status-transfer-early',

    // Beta 试产验证 → 蓝色（接近量产、验证中）
    'BETA': 'status-transfer-beta',

    // 已量产 / 转产完成 → 绿色（转产目标达成）
    'MP': 'status-transfer-mp',
    '已转产': 'status-transfer-mp',
    '转产完成': 'status-transfer-mp',
    '量产': 'status-transfer-mp',

    // 产品退市 → 深灰（生命周期终结）
    'EOL': 'status-transfer-eol',

    // 不做 / 取消 → 红色（终止转产）
    '不做': 'status-transfer-stopped',
    '取消': 'status-transfer-stopped',
    '已取消': 'status-transfer-stopped'
  }

  if (transferMap[valueStr]) return transferMap[valueStr]
  if (transferMap[upper]) return transferMap[upper]

  return 'status-default'
}

// 获取通用 Status 列样式类
const getStatusClass = (value) => {
  if (!value) return 'status-default'
  
  const valueStr = String(value).trim()
  
  // 预定义的状态映射
  const statusMap = {
    // 已完成/完成
    '已完成': 'status-completed',
    '完成': 'status-completed',
    'completed': 'status-completed',
    'Finished': 'status-completed',
    'Done': 'status-completed',
    
    // 进行中/进行
    '进行中': 'status-active',
    '进行': 'status-active',
    '已开始': 'status-active',
    'active': 'status-active',
    'Active': 'status-active',
    'In Progress': 'status-active',
    'InProgress': 'status-active',
    
    // 待审核/待处理/待转产
    '待审核': 'status-pending',
    '待处理': 'status-pending',
    '待转产': 'status-pending',
    '待开始': 'status-pending',
    '未开始': 'status-pending',
    'pending': 'status-pending',
    'Pending': 'status-pending',
    '待办': 'status-pending',
    '审核中': 'status-pending',
    '处理中': 'status-active',
    
    // 已暂停/暂停/取消
    '已暂停': 'status-cancelled',
    '暂停': 'status-cancelled',
    '已取消': 'status-cancelled',
    '取消': 'status-cancelled',
    'cancelled': 'status-cancelled',
    'Cancelled': 'status-cancelled',
    'Paused': 'status-cancelled',
    '已结束': 'status-completed',
    
    'transferred': 'status-transferred',
    'Transferred': 'status-transferred'
  }
  
  // 如果状态在映射表中，返回对应的类
  if (statusMap[valueStr]) {
    return statusMap[valueStr]
  }
  
  // 对于未映射的状态，使用哈希函数生成不同的颜色类
  return getStatusClassByHash(valueStr)
}

// 根据字符串哈希值生成状态颜色类
const getStatusClassByHash = (status) => {
  if (!status) return 'status-default'
  
  // 预定义的颜色类列表
  const colorClasses = [
    'status-completed',  // 绿色
    'status-pending',   // 黄色
    'status-active',    // 蓝色
    'status-cancelled', // 灰色
    'status-transferred', // 紫色
    'status-default'    // 默认色
  ]
  
  // 简单的字符串哈希函数
  let hash = 0
  const str = String(status)
  for (let i = 0; i < str.length; i++) {
    const char = str.charCodeAt(i)
    hash = ((hash << 5) - hash) + char
    hash = hash & hash // 转换为32位整数
  }
  
  // 使用哈希值选择颜色类
  const index = Math.abs(hash) % colorClasses.length
  return colorClasses[index]
}

// 获取状态列的显示类（如果是数值类型不显示颜色块）
const getStatusClassForDisplay = (prop, value) => {
  if (value === null || value === undefined || value === '') {
    return []
  }
  
  // 尝试转换为数字
  const num = parseFloat(value)
  if (!isNaN(num) && isFinite(num)) {
    // 如果是数值类型，不显示颜色块
    return []
  }
  
  // 转产状态列使用独立配色逻辑
  const statusClass = isTransferStatusColumn(prop)
    ? getTransferStatusClass(value)
    : getStatusClass(value)
  return ['status-badge', statusClass]
}

// 格式化状态列的值（如果是数值类型要整数，不要有.0这种保留小数位）
const formatStatusValue = (value) => {
  if (value === null || value === undefined || value === '') {
    return ''
  }
  
  // 尝试转换为数字
  const num = parseFloat(value)
  if (!isNaN(num) && isFinite(num)) {
    // 如果是数字，转换为整数（去掉.0）
    return Math.round(num).toString()
  }
  
  // 如果是字符串，直接返回
  return String(value)
}

const getCellClass = (prop, value) => {
  // 根据列和值添加样式类
  if (prop === 'budgetUsage') {
    const usage = parseInt(value)
    if (usage >= 90) return 'cell-danger'
    if (usage >= 80) return 'cell-warning'
    return 'cell-success'
  }
  return ''
}

const getCellStyleFunc = ({ row, column }) => {
  const baseStyle = { ...cellStyle }
  const prop = column.property
  
  // 项目清单居左
  if (isProjectListColumn(prop)) {
    baseStyle.textAlign = 'left'
  } else if (isNumericColumn(prop)) {
    baseStyle.textAlign = 'right'
  } else {
    baseStyle.textAlign = 'center'
  }
  
  if (row._isSubtotal) {
    return {
      ...baseStyle,
      background: '#F5F7FA',
      fontWeight: 'bold',
      fontSize: '14px',
      padding: '1px 6px',
      color: '#000000'
    }
  }
  return baseStyle
}

const getRowClassName = ({ row }) => {
  return row._isSubtotal ? 'subtotal-row' : ''
}

const toggleGroup = async (groupKey) => {
  isLoading.value = true
  collapsedGroups.value[groupKey] = !collapsedGroups.value[groupKey]
  await nextTick()
  isLoading.value = false
}

// 全部展开/折叠
const toggleAllGroups = () => {
  // 如果没有产品组列，直接返回
  if (!productGroupColumn.value || tableData.value.length === 0) {
    ElMessage.warning('暂无数据或未识别到产品组列')
    return
  }
  
  // 获取所有分组（与displayData中的逻辑保持一致）
  const groups = {}
  tableData.value.forEach(item => {
    let group = item[productGroupColumn.value]
    // 去空处理（与分组逻辑保持一致）
    if (group != null && typeof group === 'string') {
      group = group.trim()
    }
    if (!group || group === '') {
      group = '未分组'
    }
    if (!groups[group]) {
      groups[group] = true
    }
  })
  
  const groupKeys = Object.keys(groups)
  if (groupKeys.length === 0) {
    ElMessage.warning('没有找到分组数据')
    return
  }
  
  const shouldExpand = !isAllExpanded.value
  
  // 设置各产品组明细的折叠状态（不影响是否展示分组合计行）
  groupKeys.forEach(key => {
    collapsedGroups.value[key] = !shouldExpand
  })

  if (shouldExpand) {
    // 全部展开明细时，确保各产品组合计行均可见
    isSummaryCollapsed.value = false
  }
  
  ElMessage.success(shouldExpand ? '已全部展开' : '已全部折叠')
}

const handleRowClick = (row) => {
  // 如果点击的是合计行，则切换折叠状态
  if (row._isSubtotal) {
    // 如果是"非相干 汇总"行，切换汇总折叠状态
    if (row._isSummaryTotal) {
      isSummaryCollapsed.value = !isSummaryCollapsed.value
      console.log('非相干汇总折叠状态切换为:', isSummaryCollapsed.value)
    } else {
      toggleGroup(row._groupKey)
    }
  }
}

const formatSubtotalValue = (prop, value, row = null) => {
  if (fullyEmptyColumnKeys.value.has(prop) || isEmptyHeaderColumnKey(prop)) {
    if (isEffectivelyEmptyCellValue(value)) return ''
  }

  if (value === null || value === undefined || value === '') {
    return ''
  }
  
  // 特殊处理"成研汇总"行：如果值为0，显示为空字符串
  if (row) {
    const pgColumn = productGroupColumn.value
    const productGroup = row._groupKey || row.productGroup || (pgColumn ? row[pgColumn] : null) || ''
    const productGroupStr = String(productGroup).trim()
    // 模糊匹配"成研汇总"（包含"成研"和"汇总"）
    if (productGroupStr.includes('成研') && productGroupStr.includes('汇总')) {
      // 判断值是否为0
      let numValue = null
      if (typeof value === 'number') {
        numValue = value
      } else if (typeof value === 'string') {
        const strVal = value.toString().trim()
        const cleanStr = strVal.replace(/[,，%]/g, '').trim()
        if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
          numValue = parseFloat(cleanStr)
        }
      } else if (typeof value === 'object') {
        numValue = parseFloat(value.toString())
      }
      
      // 如果值为0（或接近0），显示为空字符串
      if (numValue !== null && !isNaN(numValue) && Math.abs(numValue) < 0.0001) {
        return ''
      }
    }
  }
  
  if (isBudgetUsageColumn(prop)) {
    if (row?._isSubtotal) {
      const fromSubtotal = computeBudgetUsageFromSubtotalRow(row)
      if (fromSubtotal) return fromSubtotal
    }
    const imported = formatImportedBudgetUsageDisplay(value)
    if (imported !== null) return imported
    if (typeof value === 'number' && isFinite(value) && !isNaN(value)) {
      return formatBudgetUsageRatioAsPercent(value)
    }
    return computeBudgetUsageFromRow(row)
  }
  
  // 其他百分比列在合计行不显示（因为不进行合计）
  if (typeof value === 'string' && value.toString().includes('%')) {
    return '' // 百分比列不合计，合计行显示为空
  }
  
  // 判断是否为数值并进行四舍五入
  let numValue = null
  if (typeof value === 'number') {
    numValue = value
  } else if (typeof value === 'object') {
    numValue = parseFloat(value.toString())
  } else if (typeof value === 'string') {
    const strVal = value.toString().trim()
    const cleanStr = strVal.replace(/[,，]/g, '')
    if (/^-?\d+(\.\d+)?$/.test(cleanStr)) {
      numValue = parseFloat(cleanStr)
    }
  }
  
  // 如果是数值，四舍五入到整数并添加千分位
  if (numValue !== null && !isNaN(numValue)) {
    const rounded = Math.round(numValue) // 四舍五入到整数
    return rounded.toLocaleString('zh-CN') // 添加千分位
  }
  
  // 非数值：直接返回原值
  return value
}

const toMaterialCostFilterKey = (prop, row) => {
  const display = formatValue(prop, row?.[prop], row)
  if (display === null || display === undefined || String(display).trim() === '') {
    return MATERIAL_COST_EMPTY_FILTER_KEY
  }
  return String(display).trim()
}

const compareMaterialCostFilterKeys = (a, b) => {
  if (a === MATERIAL_COST_EMPTY_FILTER_KEY) return -1
  if (b === MATERIAL_COST_EMPTY_FILTER_KEY) return 1
  const cleanA = String(a).replace(/[,，%]/g, '')
  const cleanB = String(b).replace(/[,，%]/g, '')
  if (/^-?\d+(\.\d+)?$/.test(cleanA) && /^-?\d+(\.\d+)?$/.test(cleanB)) {
    return parseFloat(cleanA) - parseFloat(cleanB)
  }
  return String(a).localeCompare(String(b), 'zh-CN')
}

const getColumnFilterKeys = (prop) => {
  if (!prop || !tableData.value.length) return []
  const set = new Set()
  tableData.value.forEach((row) => {
    set.add(toMaterialCostFilterKey(prop, row))
  })
  return Array.from(set).sort(compareMaterialCostFilterKeys)
}

const applyMaterialCostHeaderFilters = (rows) => {
  let out = rows || []
  for (const prop of Object.keys(headerFilterAllowed)) {
    const allowed = headerFilterAllowed[prop]
    if (!allowed) continue
    if (allowed.size === 0) return []
    out = out.filter((row) => allowed.has(toMaterialCostFilterKey(prop, row)))
  }
  return out
}

// 保存设置到后端（失败则使用localStorage作为降级方案）
const saveSettings = async () => {
  ensureBuiltinColumnGroups()
  const settings = {
    selectedColumns: selectedColumnProps.value,
    columnGroups: extractCustomColumnGroups(columnGroups.value),
    currentGroupId: currentGroupId.value
  }
  
  // 先尝试保存到后端
  try {
    const response = await saveMaterialCostSettings(settings)
    if (response.code === 200) {
      console.log('✅ 设置已保存到后端')
      // 同时保存到localStorage作为备份
      localStorage.setItem('materialCost_settings', JSON.stringify(settings))
      return
    }
  } catch (error) {
    console.warn('保存到后端失败，使用localStorage:', error)
  }
  
  // 降级方案：保存到localStorage
  localStorage.setItem('materialCost_settings', JSON.stringify(settings))
}

// 加载设置（优先从后端加载自定义分组；页面打开时始终使用默认分组）
const loadSettings = async () => {
  currentGroupId.value = MATERIAL_COST_DEFAULT_GROUP_ID

  // 先尝试从后端加载
  try {
    const response = await getMaterialCostSettings()
    if (response.code === 200 && response.data) {
      const settings = response.data
      columnGroups.value = extractCustomColumnGroups(settings.columnGroups || [])
      ensureBuiltinColumnGroups()
      console.log('✅ 从后端加载设置成功')
      applyGroupOnLoad()
      return
    }
  } catch (error) {
    console.warn('从后端加载设置失败，尝试使用localStorage:', error)
  }
  
  // 降级方案：从localStorage加载
  const saved = localStorage.getItem('materialCost_settings')
  if (saved) {
    try {
      const settings = JSON.parse(saved)
      columnGroups.value = extractCustomColumnGroups(settings.columnGroups || [])
      ensureBuiltinColumnGroups()
      console.log('✅ 从localStorage加载设置成功')
      applyGroupOnLoad()
    } catch (e) {
      console.error('从localStorage加载设置失败:', e)
    }
  }
  
  ensureBuiltinColumnGroups()

  if (selectedColumnProps.value.length === 0 && allColumns.value.length > 0) {
    applyGroupOnLoad()
  }
}

// 加载时应用分组（列顺序始终以 Excel 导入顺序为准）
const applyGroupOnLoad = () => {
  if (allColumns.value.length === 0) return
  const orderSource = importColumnOrder.value.length > 0
    ? importColumnOrder.value
    : allColumns.value.map((col) => col.prop)

  if (currentGroupId.value === MATERIAL_COST_GROUP_ALL) {
    selectedColumnProps.value = getImportHeaderColumnOrder()
    return
  }

  if (currentGroupId.value === MATERIAL_COST_DEFAULT_GROUP_ID) {
    const defaultCols = resolveDefaultGroupColumnProps()
    selectedColumnProps.value = filterHiddenEmptyMonthlyMaterialColumns(defaultCols)
    return
  }

  const group = columnGroups.value.find(g => g.id === currentGroupId.value)
  if (group) {
    const groupSet = new Set(group.columns)
    selectedColumnProps.value = filterHiddenEmptyMonthlyMaterialColumns(
      orderSource.filter((p) => groupSet.has(p))
    )
  } else {
    selectedColumnProps.value = filterHiddenEmptyMonthlyMaterialColumns([...orderSource])
  }
}

const loadPvaVersions = async () => {
  const result = await getAnalysisSummaryVersions()
  if (result.code !== 200) {
    throw new Error(result.message || '读取分析汇总版本失败')
  }
  const versions = (Array.isArray(result.data) ? result.data : [])
    .map((item) => String(item || '').trim())
    .filter((item) => /^\d{6}$/.test(item))
  pvaVersionNos.value = versions
  latestPvaVersion.value = versions[0] || ''
}

const loadAnalysisSummary = async (versionNo) => {
  const version = String(versionNo || '').trim()
  if (!/^\d{6}$/.test(version)) return
  let stored = versionList.value.find((item) => String(item.remarks || '') === `AUTO_PDM:${version}`)
  if (!stored) {
    await loadVersionList(false)
    stored = versionList.value.find((item) => String(item.remarks || '') === `AUTO_PDM:${version}`)
  }
  selectedVersion.value = `pdm:${version}`
  if (!stored) {
    tableData.value = []
    allColumns.value = []
    selectedColumnProps.value = []
    ElMessage.info(`${version.slice(0, 4)}年${Number(version.slice(4, 6))}月还没解析完，后台会自动补上，稍后再打开`)
    return
  }
  await handleVersionChange(stored.importId, true)
}

let applyingVersionChoice = false

const openVersionChoice = async (value, pin) => {
  const picked = String(value || '')
  if (!picked) {
    selectedVersion.value = ''
    tableData.value = []
    allColumns.value = []
    selectedColumnProps.value = []
    return
  }
  applyingVersionChoice = true
  try {
    if (picked.startsWith('pdm:')) {
      const version = picked.slice(4)
      const month = monthKeyOfVersion(version)
      queryYearMonth.value = month
      if (pin) rememberVersionPin(month, picked)
      await loadAnalysisSummary(version)
      return
    }
    const row = versionList.value.find((item) => String(item.importId) === picked)
    if (!row) return
    const month = `${row.year}-${String(row.month).padStart(2, '0')}`
    queryYearMonth.value = month
    if (pin) rememberVersionPin(month, picked)
    selectedVersion.value = row.importId
    await handleVersionChange(row.importId)
  } finally {
    applyingVersionChoice = false
  }
}

const onVersionPick = (value) => {
  openVersionChoice(value, true)
}

// 导入相关方法
const openImportDialog = () => {
  const now = new Date()
  importForm.value.time = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}-${String(now.getDate()).padStart(2, '0')} ${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}:${String(now.getSeconds()).padStart(2, '0')}`
  // 默认选择当前年月
  importForm.value.yearMonth = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, '0')}`
  importForm.value.remark = ''
  importForm.value.file = null
  fileList.value = []
  importDialogVisible.value = true
}

const closeImportDialog = () => {
  importDialogVisible.value = false
  resetImportForm()
}

const resetImportForm = () => {
  importForm.value = {
    file: null,
    remark: '',
    time: ''
  }
  fileList.value = []
  if (importFormRef.value) {
    importFormRef.value.resetFields()
  }
}

const importFormRef = ref(null)

const handleFileChange = (file) => {
  importForm.value.file = file.raw
}

const handleFileRemove = () => {
  importForm.value.file = null
}

// 提交导入
const submitImport = async () => {
  if (!importFormRef.value) return
  
  await importFormRef.value.validate(async (valid) => {
    if (valid) {
      if (!importForm.value.file) {
        ElMessage.warning('请选择要导入的文件')
        return
      }

      // 开始导入
      isAnalyzing.value = true
      htmlLogContent.value = ''
      
      const loading = ElLoading.service({
        lock: true,
        text: '正在分析Excel文件，请稍候...',
        background: 'rgba(0, 0, 0, 0.7)'
      })

      try {
        // 解析年月
        if (!importForm.value.yearMonth) {
          loading.close()
          isAnalyzing.value = false
          ElMessage.error('请选择年月')
          return
        }
        const [year, month] = importForm.value.yearMonth.split('-').map(Number)
        
        // 调用导入接口（只保存Excel数据，不生成日志文件）
        const importResult = await importMaterialCost(
          importForm.value.file,
          year,
          month,
          importForm.value.remark
        )
        
        if (importResult.code === 200) {
          // 清空日志内容（不再使用）
          htmlLogContent.value = ''
          
          // 关闭导入对话框
          closeImportDialog()
          
          // 不再自动打开日志展示对话框
          // logDialogVisible.value = true
          
          // 重新加载版本列表
          await loadVersionList()
          
          // 如果导入成功，自动选择最新导入的版本并加载数据
          const latestVersion = [...versionList.value].sort((a, b) => b.importId - a.importId)[0]
          if (latestVersion) {
            selectedVersion.value = latestVersion.importId
            await handleVersionChange(latestVersion.importId)
          }

          const data = importResult.data || {}
          if (data.file_saved === false || (!data.file_id && data.file_saved !== true)) {
            ElMessage.warning(data.warning || '导入成功，但原文件未保存，将无法导出原文件')
          } else if (data.file_id) {
            ElMessage.success(`${data.message || '导入成功'}（原文件 fileId: ${data.file_id}）`)
          } else {
            ElMessage.success(data.message || '导入成功！')
          }
        } else {
          ElMessage.error(importResult.message || '导入失败')
        }
      } catch (error) {
        console.error('导入失败:', error)
        ElMessage.error('导入失败，请检查POI服务是否启动（http://localhost:8081）')
      } finally {
        isAnalyzing.value = false
        loading.close()
      }
    } else {
      ElMessage.error('请完整填写表单信息')
      return false
    }
  })
}

// 版本管理相关方法
const loadVersionList = async (showLoading = false) => {
  let loading = null
  if (showLoading) {
    loading = ElLoading.service({
      lock: true,
      text: '正在加载版本列表，请稍候...',
      background: 'rgba(0, 0, 0, 0.7)'
    })
  }
  
  try {
    // 不传年月参数，加载所有版本（前端筛选）
    const response = await getMaterialCostVersionList(null, null)
    if (response.code === 200 && response.data) {
      versionList.value = response.data.map(item => ({
        importId: item.importId,
        year: item.year,
        month: item.month,
        version: item.version,
        remarks: item.remarks || '',
        createdAt: item.createdAt || item.created_at || '',
        htmlFilePath: item.htmlFilePath || '',
        fileId: item.fileId || item.file_id || null
      }))
      console.log('✅ 成功加载版本列表，共', versionList.value.length, '个版本')
    }
  } catch (error) {
    console.error('加载版本列表失败:', error)
    ElMessage.error('加载版本列表失败')
  } finally {
    if (loading) {
      loading.close()
    }
  }
}

const handleYearMonthChange = async () => {
  if (applyingVersionChoice) return
  const choice = resolveChoiceForMonth(queryYearMonth.value)
  if (choice) {
    await openVersionChoice(choice, false)
    return
  }
  if (filteredVersionList.value.length === 0) {
    // 如果没有数据，清空版本选择和表格数据
    selectedVersion.value = ''
    tableData.value = []
    allColumns.value = []
    selectedColumnProps.value = []
  } else {
    // 如果有数据，检查当前选中的版本是否在筛选后的列表中
    let needAutoSelect = false
    if (selectedVersion.value) {
      const currentVersion = filteredVersionList.value.find(v => v.importId === selectedVersion.value)
      if (!currentVersion) {
        // 如果当前选中的版本不在筛选后的列表中，需要自动选择最新版本
        needAutoSelect = true
      }
    } else {
      // 如果没有选中版本，自动选择最新版本
      needAutoSelect = true
    }
    
    // 如果需要自动选择，选择最新版本（按 importId 降序排序，选择最大的）
    if (needAutoSelect) {
      const sortedVersions = [...filteredVersionList.value].sort((a, b) => b.importId - a.importId)
      const latestVersion = sortedVersions[0]
      if (latestVersion) {
        selectedVersion.value = latestVersion.importId
        // 自动加载最新版本的数据
        await handleVersionChange(latestVersion.importId)
      }
    }
  }
}

const handleVersionChange = async (importId, quiet = false) => {
  if (!importId) {
    // 清空数据
    tableData.value = []
    allColumns.value = []
    selectedColumnProps.value = []
    importColumnOrder.value = []
    headerColors.value = {}
    loadedVersionMeta.value = null
    clearHeaderFilters()
    return
  }
  
  const version = versionList.value.find(v => v.importId === importId)
  if (version && !quiet) {
    ElMessage.info(`正在加载版本：${version.version} 的数据...`)
  }
  
  const loading = ElLoading.service({
    lock: true,
    text: quiet ? '正在打开已解析的分析汇总…' : '正在查询数据，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  // 加载该版本的数据
  try {
    const response = await getMaterialCostData(importId)
    if (response.code === 200 && response.data) {
      const payload = typeof response.data === 'string' ? JSON.parse(response.data) : response.data
      let jsonData = payload
      let colors = {}
      let columnOrder = []
      let versionMeta = null

      if (payload && !Array.isArray(payload) && Array.isArray(payload.rows)) {
        jsonData = payload.rows
        colors = payload.headerColors || {}
        columnOrder = Array.isArray(payload.columnOrder) ? payload.columnOrder : []
        versionMeta = {
          importId: payload.importId,
          version: payload.version,
          year: payload.year,
          month: payload.month,
          fileId: payload.fileId ?? null
        }
      }

      loadedVersionMeta.value = versionMeta
      headerColors.value = colors || {}

      if (versionMeta?.importId != null && Number(versionMeta.importId) !== Number(importId)) {
        console.error('[物耗] 版本数据不一致', { requested: importId, received: versionMeta.importId })
        ElMessage.warning(`数据版本不一致：请求 ID ${importId}，服务端返回 ID ${versionMeta.importId}`)
      }
      
      if (Array.isArray(jsonData) && jsonData.length > 0) {
        const preparedData = normalizeLoadedTableData(jsonData)
        const firstRow = preparedData[0]
        const rowKeys = Object.keys(firstRow).filter(k => !k.startsWith('_'))
        const rowKeySet = new Set(rowKeys)

        let headers = []
        if (columnOrder.length > 0) {
          headers = columnOrder.filter((k) => rowKeySet.has(k))
          rowKeys.forEach((k) => {
            if (!headers.includes(k)) headers.push(k)
          })
        } else {
          headers = [...rowKeys]
          console.warn('[物耗] 接口未返回 columnOrder，列顺序可能不准确，建议重新导入')
        }

        importColumnOrder.value = [...headers]
        allColumns.value = buildAllColumnsWithConfigs(headers)
        tableData.value = preparedData.map((row, index) => ({
          ...row,
          _originalIndex: index
        }))
        collapsedGroups.value = {}
        isSummaryCollapsed.value = false
        initCollapsedGroupsFromData()

        const pgCol = findProductGroupColumn(headers)
        if (pgCol) {
          console.log('识别到产品组列：', pgCol)
        } else {
          console.warn('未找到产品组列，将不进行分组汇总')
        }

        ensureBuiltinColumnGroups()
        applyGroupOnLoad()

        const meta = loadedVersionMeta.value
        const versionLabel = meta
          ? `${meta.version}（${meta.year}年${meta.month}月，ID:${meta.importId}）`
          : `importId:${importId}`
        console.log('[物耗] 已加载版本', versionLabel, '列顺序(前5):', headers.slice(0, 5))
        ElMessage.success(`已加载 ${versionLabel}：${preparedData.length} 行，${headers.length} 列`)
        
        // 等待DOM更新后统计DOM元素数量
        await nextTick()
        setTimeout(() => {
          const tableElement = document.querySelector('.el-table__body-wrapper tbody')
          if (tableElement) {
            const rows = tableElement.querySelectorAll('tr')
            const cells = tableElement.querySelectorAll('td')
            console.log('📊 DOM统计信息：')
            console.log(`  - 表格行数（DOM）：${rows.length} 行`)
            console.log(`  - 表格单元格数（DOM）：${cells.length} 个`)
            console.log(`  - 数据行数（原始）：${jsonData.length} 行`)
            console.log(`  - 总列数：${headers.length} 列`)
            console.log(`  - 显示列数：${selectedColumnProps.value.length} 列`)
            console.log(`  - 显示数据行数（包含合计行）：${displayData.value.length} 行`)
            console.log(`  - 优化效果：DOM单元格数 = ${rows.length} 行 × ${selectedColumnProps.value.length + 1} 列 = ${cells.length} 个`)
          } else {
            console.warn('未找到表格DOM元素')
          }
        }, 100)
      } else {
        tableData.value = []
        allColumns.value = []
        selectedColumnProps.value = []
        headerColors.value = {}
        ElMessage.warning('该版本暂无数据')
      }
    } else {
      ElMessage.error(response.message || '加载数据失败')
    }
  } catch (error) {
    console.error('加载数据失败:', error)
    ElMessage.error('加载数据失败: ' + (error.message || '未知错误'))
  } finally {
    loading.close()
  }
}

const showVersionDetailDialog = () => {
  if (!selectedVersion.value) {
    ElMessage.warning('请先选择版本')
    return
  }
  const version = versionList.value.find(v => v.importId === selectedVersion.value)
  if (version) {
    currentVersionInfo.value = version
    versionDetailDialogVisible.value = true
  }
}

const handleDeleteVersion = async (importId, version) => {
  try {
    await ElMessageBox.confirm(
      `确定要删除版本 "${version}" 吗？此操作不可恢复。`,
      '确认删除',
      {
        type: 'warning',
        confirmButtonText: '确定',
        cancelButtonText: '取消'
      }
    )
    
    const result = await deleteMaterialCostImport(importId)
    if (result.code === 200) {
      ElMessage.success('删除成功')
      // 如果删除的是当前选中的版本，清空选择
      if (String(selectedVersion.value) === String(importId)) {
        selectedVersion.value = ''
      }
      forgetVersionPin(importId)
      // 重新加载版本列表
      await loadVersionList()
    } else {
      ElMessage.error(result.message || '删除失败')
    }
  } catch (error) {
    if (error !== 'cancel') {
      console.error('删除版本失败:', error)
      ElMessage.error('删除失败')
    }
  }
}

const formatDateTime = (dateTimeStr) => {
  if (!dateTimeStr) return ''
  try {
    const date = new Date(dateTimeStr)
    return date.toLocaleString('zh-CN', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
      second: '2-digit'
    })
  } catch (e) {
    return dateTimeStr
  }
}

// 查看原文件（在新标签页中打开 Excel 预览）
const viewOriginalFile = () => {
  if (!currentVersionFileId.value) {
    ElMessage.warning('当前版本没有关联的文件')
    return
  }
  const viewerUrl = `/budget/viewer.html?fileId=${currentVersionFileId.value}`
  window.open(viewerUrl, '_blank')
}

onMounted(async () => {
  // 忽略 ResizeObserver 循环错误（这是浏览器的一个已知问题，不影响功能）
  const originalError = window.onerror
  window.onerror = (message, source, lineno, colno, error) => {
    if (message && message.toString().includes('ResizeObserver loop')) {
      return true // 忽略这个错误
    }
    if (originalError) {
      return originalError(message, source, lineno, colno, error)
    }
    return false
  }
  
  const loading = ElLoading.service({
    lock: true,
    text: '正在初始化，请稍候...',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  
  try {
    await loadSettings()
    await Promise.all([
      loadVersionList(false),
      loadPvaVersions().catch((error) => {
        console.error('读取分析汇总版本失败', error)
      })
    ])

    const lastPin = readVersionPins().last
    if (lastPin && choiceStillExists(lastPin.month, lastPin.value)) {
      loading.close()
      await openVersionChoice(lastPin.value, false)
      return
    }

    const latestManual = [...versionList.value].filter((item) => !isAutoParsed(item)).sort((a, b) => b.importId - a.importId)[0]
    if (latestManual) {
      loading.close()
      await openVersionChoice(String(latestManual.importId), false)
      return
    }

    if (latestPvaVersion.value) {
      loading.close()
      await openVersionChoice(`pdm:${latestPvaVersion.value}`, false)
      return
    }

    loading.close()
    ElMessage.info('暂无导入数据')
  } catch (error) {
    console.error('初始化失败:', error)
    loading.close()
    ElMessage.error('初始化失败')
  }
})
</script>

<style scoped>
.ver-option {
  display: flex;
  align-items: center;
  gap: 8px;
  width: 100%;
}
.ver-option-meta {
  margin-left: auto;
  color: #909399;
  font-size: 12px;
}
.materialcost-container {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: #ffffff;
  overflow: hidden;
}

.top-toolbar {
  padding: 4px 8px;
  background: #fff;
  border-bottom: 1px solid #e4e7ed;
  box-shadow: 0 2px 4px rgba(0,0,0,0.05);
  overflow: hidden;
}

.toolbar-content {
  display: flex;
  align-items: center;
  gap: 8px;
  white-space: nowrap;
  overflow: hidden;
}

.toolbar-section {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-shrink: 0;
}

.toolbar-divider {
  color: #dcdfe6;
  font-size: 14px;
  padding: 0 4px;
  flex-shrink: 0;
  user-select: none;
}

.toolbar-left {
  display: flex;
  gap: 6px;
  align-items: center;
  flex-shrink: 0;
}

.toolbar-center {
  display: flex;
  align-items: center;
  gap: 6px;
  flex: 1;
  min-width: 0;
}

.toolbar-right {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-shrink: 0;
  flex: 1;
  justify-content: flex-end;
}

.toolbar-buttons-right {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: auto;
}

.label {
  font-size: 13px;
  color: #606266;
  font-weight: 500;
  flex-shrink: 0;
  white-space: nowrap;
}

.group-description {
  color: #909399;
  font-size: 12px;
  flex-shrink: 1;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  max-width: 100px;
}

.table-container {
  flex: 1;
  min-height: 0;
  padding: 4px 6px 12px 6px;
  overflow: hidden;
  width: 100%;
  background: #ffffff;
  display: flex;
  flex-direction: column;
}

.table-container :deep(.el-table) {
  flex: 1;
  width: 100%;
  min-height: 0;
}

/* 横向滚动条常驻显示，避免被裁切或淡出隐藏 */
.table-container :deep(.el-table__body-wrapper) {
  overflow: hidden !important;
}

.table-container :deep(.el-scrollbar__bar) {
  opacity: 1 !important;
  display: block !important;
}

.table-container :deep(.el-scrollbar__bar.is-horizontal) {
  height: 9px !important;
  bottom: 0 !important;
  left: 2px;
  right: 2px;
  z-index: 4;
}

.table-container :deep(.el-scrollbar__bar.is-vertical) {
  width: 9px;
  right: 0;
}

.table-container :deep(.el-scrollbar__thumb) {
  background-color: #888;
  border-radius: 5px;
  opacity: 1 !important;
}

.table-container :deep(.el-scrollbar__thumb:hover) {
  background-color: #555;
}

.table-container :deep(.el-scrollbar-fade-enter-active),
.table-container :deep(.el-scrollbar-fade-leave-active) {
  transition: none !important;
}

.table-container :deep(.el-scrollbar-fade-enter-from),
.table-container :deep(.el-scrollbar-fade-leave-active) {
  opacity: 1 !important;
}

/* 列选择器样式 */
.column-selector-transfer {
  display: flex;
  gap: 20px;
  height: 500px;
}

.transfer-left,
.transfer-right {
  flex: 1;
  display: flex;
  flex-direction: column;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  overflow: hidden;
}

.transfer-center {
  display: flex;
  flex-direction: column;
  justify-content: center;
  gap: 10px;
  padding: 0 10px;
}

.transfer-header {
  padding: 12px 15px;
  background: #f5f7fa;
  border-bottom: 1px solid #e4e7ed;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 14px;
  font-weight: 500;
  color: #303133;
}

.column-count {
  font-size: 12px;
  color: #909399;
  font-weight: normal;
}

.transfer-list {
  flex: 1;
  overflow-y: auto;
  padding: 10px;
}

.transfer-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  margin-bottom: 8px;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  background: #fff;
  cursor: pointer;
  transition: all 0.2s;
}

.transfer-left .transfer-item {
  justify-content: space-between;
}

.transfer-left .transfer-item:hover {
  background-color: #ecf5ff;
  border-color: #409EFF;
}

.transfer-right .transfer-item {
  cursor: move;
}

.transfer-right .transfer-item:hover {
  background-color: #f5f7fa;
}

.transfer-right .transfer-item .flex-1 {
  flex: 1;
  pointer-events: none;
}

.drag-handle {
  color: #909399;
  font-size: 16px;
  pointer-events: none;
}

.drag-handle:hover {
  color: #409EFF;
}

.add-icon {
  color: #409EFF;
  font-size: 16px;
}

.remove-icon {
  color: #f56c6c;
  font-size: 16px;
  cursor: pointer;
  margin-left: auto;
  flex-shrink: 0;
}

.remove-icon:hover {
  color: #f56c6c;
  transform: scale(1.2);
}

.sortable-list {
  min-height: 100px;
}

.sortable-item {
  user-select: none;
}

/* 分组选择框样式 */
.group-option-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
}

.group-option-name {
  flex: 1;
  font-weight: 500;
}

.group-option-meta {
  color: #909399;
  font-size: 12px;
  font-weight: normal;
}

.group-delete-btn {
  flex-shrink: 0;
  padding: 4px;
  opacity: 0;
  transition: opacity 0.2s;
}

.group-option-item:hover .group-delete-btn {
  opacity: 1;
}

.group-delete-btn:hover {
  color: #f56c6c !important;
}

.column-transfer {
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  padding: 15px;
  max-height: 350px;
  overflow-y: auto;
}



/* 单元格样式 */
.cell-success {
  color: #67c23a;
  font-weight: 500;
}

.cell-warning {
  color: #e6a23c;
  font-weight: 500;
}

.cell-danger {
  color: #f56c6c;
  font-weight: 500;
}

/* 合计行样式 */
:deep(.subtotal-row) {
  cursor: pointer;
}

:deep(.subtotal-row:hover) {
  opacity: 0.85;
}

.subtotal-value {
  font-weight: bold;
  color: #303133;
}

/* 表格样式优化 */
:deep(.el-table) {
  border-radius: 4px;
}

:deep(.el-table th) {
  user-select: none;
  padding: 4px 8px !important;
  vertical-align: middle !important;
}

:deep(.el-table th .cell) {
  padding: 3px 2px !important;
  line-height: 1.3 !important;
  font-weight: inherit;
  font-size: 11px;
  white-space: normal !important;
  word-break: break-word !important;
  word-wrap: break-word !important;
  text-align: left !important;
}

:deep(.table-detail-data .el-table__column-sorter),
:deep(.table-detail-data .caret-wrapper),
:deep(.table-detail-data .sort-caret) {
  display: none !important;
}

:deep(.el-table .el-table__cell) {
  padding: 0;
}

:deep(.el-scrollbar__view) {
  padding-bottom: 10px;
}

/* 列头排序/筛选样式 */
.column-header {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 2px;
  user-select: none;
  width: 100%;
}

.column-header-label {
  flex: 1;
  min-width: 0;
  cursor: pointer;
  line-height: 1.3;
}

.header-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
}

.filter-icon {
  font-size: 12px;
  color: #c0c4cc;
  cursor: pointer;
  transition: color 0.2s;
}

.filter-icon:hover,
.filter-icon.active {
  color: #409EFF;
}

.sort-icons {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.sort-icon {
  font-size: 12px;
  color: #c0c4cc;
  transition: color 0.2s;
  cursor: pointer;
}

.sort-icon:hover {
  color: #409EFF;
}

.sort-icon.active {
  color: #409EFF;
}

/* 导入对话框样式 */
.import-dialog .import-content {
  padding: 10px 0;
}

.import-dialog .import-form {
  margin-bottom: 20px;
}

.import-dialog .form-section {
  margin-bottom: 15px;
}

.import-dialog .file-item {
  margin-bottom: 20px;
}

.import-dialog .file-tip {
  margin-top: 8px;
  font-size: 12px;
  color: #909399;
  display: flex;
  align-items: center;
  gap: 4px;
}

.import-dialog .import-note {
  padding: 12px;
  background: #f0f9ff;
  border: 1px solid #b3d8ff;
  border-radius: 4px;
  font-size: 13px;
  color: #606266;
  display: flex;
  align-items: center;
  gap: 8px;
}

/* 日志对话框样式 */
.log-dialog .log-content {
  max-height: 70vh;
  overflow-y: auto;
  padding: 20px;
  background: #f5f7fa;
}

.log-dialog .html-preview {
  background: #fff;
  padding: 20px;
  border-radius: 4px;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.1);
}

.log-dialog .html-preview :deep(table) {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  margin-bottom: 20px;
}

.log-dialog .html-preview :deep(table th),
.log-dialog .html-preview :deep(table td) {
  border: 1px solid #ddd;
  padding: 6px 10px;
  text-align: left;
}

.log-dialog .html-preview :deep(table th) {
  background: #f0f0f0;
  font-weight: bold;
}

.log-dialog .html-preview :deep(table th.corner) {
  background: #e0e0e0;
  font-weight: bold;
  text-align: center;
}

.log-dialog .html-preview :deep(table th.col-header) {
  background: #e8f4f8;
  text-align: center;
  font-weight: bold;
}

.log-dialog .html-preview :deep(table td.row-header) {
  background: #f5f5f5;
  text-align: center;
  font-weight: bold;
}

.log-dialog .html-preview :deep(table td.number) {
  text-align: right;
  font-family: 'Courier New', monospace;
}

.log-dialog .html-preview :deep(table td.text) {
  text-align: left;
}

.log-dialog .empty-log {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 300px;
}

/* 版本详情对话框样式 */
.version-detail-content {
  padding: 10px 0;
}

.field-tip {
  margin-top: 4px;
  font-size: 12px;
  color: #909399;
}

/* 导出选项对话框样式 */
.export-option-content {
  padding: 10px 0;
}

.export-option-item {
  display: flex;
  align-items: center;
  padding: 20px;
  margin-bottom: 16px;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.3s;
  background: #fff;
}

.export-option-item:hover {
  border-color: #409eff;
  background: #f0f9ff;
  box-shadow: 0 2px 8px rgba(64, 158, 255, 0.1);
}

.export-option-item:last-child {
  margin-bottom: 0;
}

.export-option-icon {
  margin-right: 16px;
  color: #409eff;
  flex-shrink: 0;
}

.export-option-info {
  flex: 1;
}

.export-option-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 6px;
}

.export-option-desc {
  font-size: 13px;
  color: #909399;
  line-height: 1.5;
}

.export-option-arrow {
  margin-left: 12px;
  color: #c0c4cc;
  flex-shrink: 0;
}

.export-option-item:hover .export-option-arrow {
  color: #409eff;
}

/* 状态徽章样式 */
.status-badge {
  display: inline-block;
  padding: 2px 10px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
  white-space: nowrap;
  border: 1px solid transparent;
  box-shadow: none;
}

.status-completed {
  background: linear-gradient(135deg, #52c41a 0%, #73d13d 100%);
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.2);
}

.status-active {
  background: linear-gradient(135deg, #1890ff 0%, #40a9ff 100%);
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.2);
}

.status-pending {
  background: linear-gradient(135deg, #faad14 0%, #ffc53d 100%);
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.2);
}

.status-cancelled {
  background: linear-gradient(135deg, #8c8c8c 0%, #bfbfbf 100%);
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.2);
}

.status-transferred {
  background: linear-gradient(135deg, #722ed1 0%, #9254de 100%);
  color: #fff;
  border: 1px solid rgba(255, 255, 255, 0.2);
}

/* 转产状态专用配色（浅色底 + 深色字） */
.status-transfer-not {
  background: #fff1f0;
  color: #cf1322;
  border-color: #ffccc7;
}

.status-transfer-pending {
  background: #fff7e6;
  color: #d46b08;
  border-color: #ffd591;
}

.status-transfer-progress {
  background: #e6fffb;
  color: #08979c;
  border-color: #87e8de;
}

.status-transfer-early {
  background: #f0f5ff;
  color: #1d39c4;
  border-color: #adc6ff;
}

.status-transfer-beta {
  background: #e6f4ff;
  color: #0958d9;
  border-color: #91caff;
}

.status-transfer-mp {
  background: #f6ffed;
  color: #389e0d;
  border-color: #b7eb8f;
}

.status-transfer-eol {
  background: #f5f5f5;
  color: #595959;
  border-color: #d9d9d9;
}

.status-transfer-stopped {
  background: #fff2f0;
  color: #a8071a;
  border-color: #ffa39e;
}

.status-default {
  background: linear-gradient(135deg, #f0f0f0 0%, #e8e8e8 100%);
  color: #595959;
  border: 1px solid #d9d9d9;
}
</style>


