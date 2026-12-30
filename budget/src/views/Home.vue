<template>
  <div class="budget-container">
    <!-- 顶部工具栏 -->
    <div class="top-toolbar">
      <div class="toolbar-spacer"></div>
      <div class="toolbar-item">
        <span class="toolbar-label">年份范围：</span>
        <el-date-picker
          v-model="yearRange"
          type="yearrange"
          range-separator="至"
          start-placeholder="开始年份"
          end-placeholder="结束年份"
          size="small"
          style="width: 240px;"
          value-format="YYYY"
          @change="handleYearRangeChange">
        </el-date-picker>
      </div>
      <div class="toolbar-divider"></div>
      <div class="toolbar-item">
        <span class="toolbar-label">版本：</span>
        <el-select 
          v-model="selectedVersion" 
          placeholder="请选择版本" 
          size="small"
          style="width: 200px;"
          :disabled="isVersionDisabled"
          @change="handleVersionChange"
          popper-class="version-select-dropdown">
          <el-option
            v-for="version in filteredVersionList"
            :key="version.value"
            :label="version.label"
            :value="version.value">
            <template #default>
              <el-tooltip 
                :content="version.remark" 
                placement="right"
                :disabled="!version.remark || version.remark.length <= 20"
                effect="light">
                <div class="version-option">
                  <span class="version-label">{{ version.label }}</span>
                  <span class="version-remark" :title="version.remark">
                    {{ truncateText(version.remark, 10) }}
                  </span>
                </div>
              </el-tooltip>
            </template>
          </el-option>
        </el-select>
        <el-tooltip 
          v-if="currentVersionRemark" 
          :content="currentVersionRemark" 
          placement="bottom"
          effect="light"
          :show-after="300">
          <span class="version-info-icon" @click="showVersionDetailDialog">ℹ️</span>
        </el-tooltip>
      </div>
      <div class="toolbar-divider"></div>
      <div class="toolbar-item">
        <el-button 
          type="success" 
          size="small" 
          @click="openImportDialog">
          📤 导入XLSX
        </el-button>
        <el-tooltip 
          :content="downloadButtonTooltip" 
          placement="bottom"
          :disabled="!!currentVersionFileId">
          <span>
            <el-button 
              type="primary" 
              size="small" 
              :disabled="!currentVersionFileId"
              @click="downloadCurrentVersionFile">
              📥 下载原文件
            </el-button>
          </span>
        </el-tooltip>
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
              👁️ 查看原文件
            </el-button>
          </span>
        </el-tooltip>
      </div>
    </div>

    <el-container class="budget-content">
      <!-- 左侧表格 - 项目分类 -->
      <el-aside :width="leftPanelWidth + '%'" class="left-panel">
        <div class="table-container">
          <table id="categoryTable">
            <thead>
              <!-- 第一行表头 -->
              <tr>
                <th rowspan="2">Category</th>
                <th rowspan="2">Molding</th>
                <th v-for="year in yearList" :key="year" colspan="2">{{ year }}</th>
              </tr>
              <!-- 第二行表头 -->
              <tr>
                <template v-for="year in yearList" :key="year">
                  <th>$</th>
                  <th>￥</th>
                </template>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in categoryRows" :key="row.key"
                  :class="[
                    row.type === 'data' && selectedCategory === row.item.key ? 'selected' : '',
                    row.type === 'subtotal' ? 'subtotal-row' : ''
                  ]"
                  @click="row.type === 'data' && handleCategoryClick(row.item)">
                <template v-if="row.type === 'data'">
                  <td 
                    v-if="row.isFirstInCategory" 
                    :rowspan="row.categoryRowSpan" 
                    class="merged-cell cell-with-tooltip"
                    :style="{ padding: '3px 4px', textAlign: 'center', verticalAlign: 'middle' }"
                    :title="row.item.category"
                    @click.stop="handleCategoryGroupClick(row.item.category)">
                    {{ row.item.category }}
                  </td>
                  <td :style="{ textAlign: 'center', padding: '3px 4px', verticalAlign: 'middle' }" class="cell-with-tooltip" :title="row.item.molding">
                    {{ row.item.molding }}
                  </td>
                  <template v-for="year in yearList" :key="year">
                    <td 
                      :style="{ textAlign: 'center', padding: '3px 4px', verticalAlign: 'middle' }" 
                      class="cell-with-tooltip" 
                      :title="getYearData(row.item, year, 'usd') || '0'">
                      {{ getYearData(row.item, year, 'usd') || '0' }}
                    </td>
                    <td 
                      :style="{ textAlign: 'center', padding: '3px 4px', verticalAlign: 'middle' }" 
                      class="cell-with-tooltip" 
                      :title="getYearData(row.item, year, 'rmb') || '0'">
                      {{ getYearData(row.item, year, 'rmb') || '0' }}
                    </td>
                  </template>
                </template>
              <template v-else>
                <td :colspan="1" :style="{ padding: '3px 4px' }"></td>
                <td :style="{ color: '#2e7d32', fontWeight: 'bold', textAlign: 'center', padding: '3px 4px', verticalAlign: 'middle' }" class="cell-with-tooltip" title="合计">合计</td>
                <template v-for="year in yearList" :key="year">
                  <td 
                    :style="{ fontWeight: 'bold', textAlign: 'center', padding: '3px 4px', verticalAlign: 'middle' }" 
                    class="cell-with-tooltip" 
                    :title="row.subtotals?.[year]?.usd || '0'">
                    {{ row.subtotals?.[year]?.usd || '0' }}
                  </td>
                  <td 
                    :style="{ fontWeight: 'bold', textAlign: 'center', padding: '3px 4px', verticalAlign: 'middle' }" 
                    class="cell-with-tooltip" 
                    :title="row.subtotals?.[year]?.rmb || '0'">
                    {{ row.subtotals?.[year]?.rmb || '0' }}
                  </td>
                </template>
              </template>
              </tr>
            </tbody>
          </table>
        </div>
      </el-aside>

      <!-- 可拖拽的分隔条 -->
      <div 
        class="resizer" 
        @mousedown="startResize"
        :class="{ 'resizing': isResizing }">
      </div>

      <!-- 右侧表格 - 具体项目 -->
      <el-main class="right-panel" :style="{ width: (100 - leftPanelWidth) + '%' }">
        <div class="table-container">
          <el-table
            :data="displayedProjectsWithTotal"
            border
            stripe
            height="100%"
            :header-cell-style="{ background: '#B7DEE8', color: '#333333', textAlign: 'center', fontSize: '11px', padding: '4px 8px', whiteSpace: 'normal', wordBreak: 'break-word' }"
            :cell-style="getCellStyle"
            :row-class-name="getRowClassName"
            style="width: 100%"
            :show-overflow-tooltip="true"
            :default-sort="{ prop: '_detailId', order: 'ascending' }">
            
            <!-- 序号列 -->
            <el-table-column 
              type="index" 
              label="序号" 
              width="60" 
              align="center"
              :index="indexMethod">
              <template #default="{ row, $index }">
                <span v-if="row._isTotal">合计</span>
                <span v-else>{{ indexMethod($index) }}</span>
              </template>
            </el-table-column>
            
            <!-- 动态列：根据 detail_data 的 key 自动生成，支持分组表头 -->
            <template v-for="colGroup in groupedTableColumns" :key="colGroup.type === 'group' ? colGroup.parentKey : colGroup.fullKey">
              <!-- 分组列（包含"--"的列） -->
              <el-table-column 
                v-if="colGroup.type === 'group'"
                :label="colGroup.label"
                align="center">
                <el-table-column 
                  v-for="child in colGroup.children"
                  :key="child.fullKey"
                  :prop="child.fullKey"
                  :label="child.subKey"
                  width="120"
                  min-width="100"
                  resizable
                  show-overflow-tooltip>
                  <template #default="{ row }">
                    <span v-if="row._isTotal && shouldShowTotalValue(child.fullKey)">{{ formatNumber(row[child.fullKey], child.fullKey) }}</span>
                    <span v-else-if="!row._isTotal">{{ formatNumber(row[child.fullKey], child.fullKey) }}</span>
                  </template>
                </el-table-column>
              </el-table-column>
              
              <!-- 单列（不包含"--"的列） -->
              <el-table-column 
                v-else
                :key="colGroup.fullKey"
                :prop="colGroup.fullKey"
                :label="colGroup.label"
                width="120"
                min-width="100"
                resizable
                show-overflow-tooltip>
                <template #default="{ row }">
                  <span v-if="row._isTotal && shouldShowTotalValue(colGroup.fullKey)">{{ formatNumber(row[colGroup.fullKey], colGroup.fullKey) }}</span>
                  <span v-else-if="!row._isTotal">{{ formatNumber(row[colGroup.fullKey], colGroup.fullKey) }}</span>
                </template>
              </el-table-column>
            </template>
            
            <template #empty>
              <div style="padding: 40px;">暂无数据</div>
            </template>
          </el-table>
        </div>
      </el-main>
    </el-container>

    <!-- 导入XLSX弹窗 -->
    <el-dialog 
      title="📊 导入预算数据" 
      v-model="importDialogVisible"
      width="520px"
      :close-on-click-modal="false"
      custom-class="import-dialog">
      <div class="import-content">
        <el-form :model="importForm" :rules="importRules" ref="importFormRef" label-width="90px" class="import-form">
          <div class="form-section">
            <el-form-item label="数据年份" prop="year">
              <el-input-number 
                v-model="importForm.year" 
                :min="2020" 
                :max="2030"
                :controls="false"
                style="width: 120px;">
              </el-input-number>
              <span class="field-tip">将保存到此年份</span>
            </el-form-item>
            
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
                    <i class="el-icon-upload2"></i> 选择文件
                  </el-button>
                </el-upload>
              </FeishuUploadGate>
              <div class="file-tip">
                <i class="el-icon-info"></i> 支持 .xlsx / .xls
              </div>
            </el-form-item>
            
            <el-form-item label="备注说明">
              <el-input 
                v-model="importForm.remark" 
                placeholder="选填，如：2025年Q1预算"
                clearable>
              </el-input>
            </el-form-item>
          </div>
        </el-form>
        
        <div class="import-note">
          <i class="el-icon-warning-outline"></i>
          <span>💾 将自动分析Excel并保存到数据库（默认模式：保存到数据库）</span>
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
            <i class="el-icon-check" v-if="!isAnalyzing"></i>
            {{ isAnalyzing ? '导入中...' : '确认导入' }}
          </el-button>
        </div>
      </template>
    </el-dialog>

    <!-- 版本详情弹窗 -->
    <el-dialog 
      title="版本详情" 
      v-model="versionDetailDialogVisible"
      width="500px">
      <div class="version-detail-content" v-if="currentVersionInfo">
        <el-descriptions :column="1" border>
          <el-descriptions-item label="版本号">
            <span style="font-weight: bold; font-size: 16px;">{{ currentVersionInfo.label }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="版本值">
            {{ currentVersionInfo.value }}
          </el-descriptions-item>
          <el-descriptions-item label="备注说明">
            <div style="white-space: pre-wrap; line-height: 1.6;">{{ currentVersionInfo.remark }}</div>
          </el-descriptions-item>
          <el-descriptions-item label="创建时间" v-if="currentVersionInfo.createTime">
            {{ currentVersionInfo.createTime }}
          </el-descriptions-item>
          <el-descriptions-item label="创建人" v-if="currentVersionInfo.creator">
            {{ currentVersionInfo.creator }}
          </el-descriptions-item>
        </el-descriptions>
      </div>
      <div slot="footer" class="dialog-footer">
        <el-button type="primary" @click="versionDetailDialogVisible = false">确 定</el-button>
      </div>
    </el-dialog>

    <!-- MD文档分析结果弹窗 -->
    <el-dialog 
      title="📊 Excel分析报告" 
      v-model="mdResultDialogVisible"
      width="80%"
      top="5vh"
      :close-on-click-modal="false">
      <div class="md-result-content">
        <el-alert
          type="success"
          :closable="false"
          style="margin-bottom: 20px;">
          Excel文件分析完成！以下是详细的分析报告。
        </el-alert>
        
        <div class="md-preview" v-html="renderMarkdown(mdContent)"></div>
      </div>
      <template #footer>
        <div class="dialog-footer">
          <el-button @click="downloadMdFile">💾 下载MD文档</el-button>
          <el-button @click="copyMdContent">📋 复制内容</el-button>
          <el-button type="primary" @click="mdResultDialogVisible = false">关 闭</el-button>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import { categoryData, projectData } from '../budgetData'
import FeishuUploadGate from '../pages/pvaShared/FeishuUploadGate.vue'
import { analyzeExcel, importBudget, getCellValues, getBudgetByYearRange, getBudgetDetails, getAllImports, getYearVersionList, uploadExcelFile, downloadExcelFile } from '../api/poi'

export default {
  name: 'Budget',
  components: { FeishuUploadGate },
  data() {
    return {
      selectedCategory: '',
      categoryData: categoryData,
      projectData: projectData,
      
      // 年份范围选择相关
      yearRange: null, // 年份范围 [开始年份, 结束年份]
      
      // 版本选择相关
      selectedVersion: '',
      versionList: [
        { 
          value: 'v1.0', 
          label: 'V1.0', 
          remark: '初始版本',
          createTime: '2024-01-01 10:00:00',
          creator: '管理员'
        },
        { 
          value: 'v1.1', 
          label: 'V1.1', 
          remark: '修复了若干已知问题，优化了用户体验',
          createTime: '2024-02-15 14:30:00',
          creator: '开发团队'
        },
        { 
          value: 'v1.2', 
          label: 'V1.2', 
          remark: '性能优化版本：提升了数据加载速度，优化了内存使用，修复了部分浏览器兼容性问题',
          createTime: '2024-03-20 16:45:00',
          creator: '技术部'
        },
        { 
          value: 'v2.0', 
          label: 'V2.0', 
          remark: '重大版本更新：\n1. 全新的用户界面设计\n2. 新增数据导入导出功能\n3. 支持多版本管理\n4. 优化了数据计算逻辑\n5. 提升了系统稳定性',
          createTime: '2024-06-01 09:00:00',
          creator: '项目组'
        },
        { 
          value: 'v2.1', 
          label: 'V2.1', 
          remark: '最新稳定版本：在V2.0基础上修复了用户反馈的问题，增强了数据验证功能，优化了报表生成速度',
          createTime: '2024-07-15 11:20:00',
          creator: '运维团队'
        }
      ],
      versionDetailDialogVisible: false,
      
      // 导入对话框相关
      importDialogVisible: false,
      fileList: [],
      importForm: {
        importMode: 'database', // 'database' 或 'analyze'
        year: 2025,
        file: null,
        time: '',
        remark: ''
      },
      // 存储版本对应的文件ID
      versionFileIdMap: {}, // { version: fileId }
      importRules: {
        file: [
          { required: true, message: '请选择文件', trigger: 'change' }
        ]
      },
      
      // MD文档结果对话框
      mdResultDialogVisible: false,
      mdContent: '',
      isAnalyzing: false,
      
      // 从后端加载的预算数据
      budgetYearData: [], // 存储从budget_year表查询的数据
      budgetDetailData: [], // 存储从budget_detail表查询的详情数据
      cachedTableColumns: [], // 缓存的表头列（避免频繁计算）
      cachedProjects: [], // 缓存的项目数据（避免频繁解析）
      
      // 左右面板宽度调整
      leftPanelWidth: 30, // 左侧面板宽度百分比
      isResizing: false, // 是否正在调整大小
      startX: 0, // 拖拽开始时的X坐标
      startWidth: 30 // 拖拽开始时的左侧面板宽度
    }
  },
  computed: {
    // 获取当前版本的文件ID
    currentVersionFileId() {
      // 必须选择了年份范围（单年）和版本才能下载
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        return null
      }
      const startYear = parseInt(this.yearRange[0])
      const endYear = parseInt(this.yearRange[1])
      // 多年范围不支持版本下载
      if (endYear - startYear > 0) {
        return null
      }
      if (!this.selectedVersion) {
        return null
      }
      // 从过滤后的版本列表中查找当前版本的文件ID
      const currentVersion = this.filteredVersionList.find(v => v.value === this.selectedVersion)
      
      // 调试日志
      if (currentVersion) {
        console.log('🔍 查找文件ID - 当前版本:', {
          version: this.selectedVersion,
          versionObj: currentVersion,
          fileId: currentVersion.fileId,
          hasFileId: !!currentVersion.fileId
        })
      } else {
        console.log('⚠️ 未找到当前版本:', this.selectedVersion, '过滤后的版本列表:', this.filteredVersionList)
      }
      
      if (currentVersion && currentVersion.fileId) {
        console.log('✅ 找到文件ID:', currentVersion.fileId)
        return currentVersion.fileId
      }
      
      // 从版本文件ID映射中查找（兼容旧数据）
      const mappedFileId = this.versionFileIdMap[this.selectedVersion]
      if (mappedFileId) {
        console.log('✅ 从映射中找到文件ID:', mappedFileId)
        return mappedFileId
      }
      
      console.log('❌ 未找到文件ID')
      return null
    },
    
    // 根据年份范围生成年份列表
    yearList() {
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        // 如果没有选择年份范围，默认显示当前年份
        const currentYear = new Date().getFullYear()
        return [currentYear]
      }
      
      const startYear = parseInt(this.yearRange[0])
      const endYear = parseInt(this.yearRange[1])
      const years = []
      
      for (let year = startYear; year <= endYear; year++) {
        years.push(year)
      }
      
      return years
    },
    
    // 展开行数据：含多个分类和对应合计（从budget_year表获取数据）
    categoryRows() {
      // 如果没有数据，返回空数组
      if (!this.budgetYearData || this.budgetYearData.length === 0) {
        return []
      }

      // 按mainCategory和subCategory分组，并收集所有年份的数据
      const dataMap = {} // key: "mainCategory-subCategory", value: { category, molding, yearData: { year: { usd, rmb } } }
      
      this.budgetYearData.forEach(item => {
        const key = `${item.mainCategory}-${item.subCategory}`
        if (!dataMap[key]) {
          dataMap[key] = {
            category: item.mainCategory,
            molding: item.subCategory,
            yearData: {}
          }
        }
        // 存储该年度的数据
        // 确保year是数字类型，用于作为对象key
        if (item.year !== null && item.year !== undefined) {
          const year = parseInt(item.year) // 确保是数字类型
          dataMap[key].yearData[year] = {
            usd: item.subTotalUsd || 0,
            rmb: item.subTotalRmb || 0
          }
          // 调试日志
          console.log(`数据映射: ${item.mainCategory}-${item.subCategory}, year=${year} (原始值: ${item.year}, 类型: ${typeof item.year}), usd=${item.subTotalUsd}, rmb=${item.subTotalRmb}`)
        }
      })

      // 转换为数组并按category分组
      const categoryGroups = {}
      Object.keys(dataMap).forEach(key => {
        const item = dataMap[key]
        if (!categoryGroups[item.category]) {
          categoryGroups[item.category] = []
        }
        categoryGroups[item.category].push(item)
      })

      // 定义Category的显示顺序
      const categoryOrder = ['NRE', 'Tooling', 'BOM mtl', 'Fixture', '物耗']
      // 获取所有category并按指定顺序排序
      const sortedCategories = Object.keys(categoryGroups).sort((a, b) => {
        const indexA = categoryOrder.indexOf(a)
        const indexB = categoryOrder.indexOf(b)
        // 如果不在顺序列表中，排在最后
        if (indexA === -1 && indexB === -1) return a.localeCompare(b)
        if (indexA === -1) return 1
        if (indexB === -1) return -1
        return indexA - indexB
      })

      // 定义需要添加合计行的分类（只有这三个分类需要合计行）
      const subtotalCategories = ['NRE', 'Tooling', 'BOM mtl']
      // 定义需要合并Category列的分类
      const mergeableCategories = ['NRE', 'Tooling', 'BOM mtl']

      // 生成表格行
      const rows = []
      sortedCategories.forEach(category => {
        const items = categoryGroups[category]
        const shouldMerge = mergeableCategories.includes(category)
        
        items.forEach((item, index) => {
          const itemKey = `${item.category} - ${item.molding}`
          const isFirstInCategory = index === 0
          const isLastInCategory = index === items.length - 1

          rows.push({
            type: 'data',
            key: `${itemKey}-${index}`,
            item: {
              category: item.category,
              molding: item.molding,
              key: itemKey,
              yearData: item.yearData
            },
            // 如果需要合并，使用items.length；否则每行都显示（rowspan=1）
            categoryRowSpan: shouldMerge ? items.length : 1,
            isFirstInCategory: shouldMerge ? isFirstInCategory : true
          })

          // 如果是该分类的最后一项，且该分类需要合计行，则添加合计行
          // 只有 NRE、Tooling、BOM mtl 这三个分类需要合计行
          if (isLastInCategory && subtotalCategories.includes(category)) {
            // 计算每个年度的合计
            const subtotals = {}
            this.yearList.forEach(year => {
              subtotals[year] = { usd: 0, rmb: 0 }
            })
            
            items.forEach(dataItem => {
              this.yearList.forEach(year => {
                // 确保year是数字类型，用于查找数据
                const yearKey = parseInt(year)
                const yearData = dataItem.yearData[yearKey]
                if (yearData) {
                  const usd = parseFloat(yearData.usd) || 0
                  const rmb = parseFloat(yearData.rmb) || 0
                  subtotals[year].usd += usd
                  subtotals[year].rmb += rmb
                }
              })
            })
            
            // 格式化合计数据
            const formattedSubtotals = {}
            this.yearList.forEach(year => {
              formattedSubtotals[year] = {
                usd: subtotals[year].usd.toLocaleString('en-US', { maximumFractionDigits: 2 }),
                rmb: subtotals[year].rmb.toLocaleString('en-US', { maximumFractionDigits: 0 })
              }
            })

            rows.push({
              type: 'subtotal',
              key: `subtotal-${category}-${index}`,
              subtotals: formattedSubtotals
            })
          }
        })
      })

      return rows
    },

    // 显示的项目数据（带合计行）
    displayedProjectsWithTotal() {
      const projects = this.displayedProjects
      if (!projects || projects.length === 0) {
        return []
      }
      
      // 定义需要合计的列
      const sumColumns = [
        'SubTot ($)',
        'Material Loss Qty',
        'EV',
        'PS',
        'Pilot run',
        'Yield Loss',
        'DVT',
        'PQT',
        'Sample',
        'Fixture Qty',
        'Cost for fixture ($)',
        'Housing Molding',
        'Optics',
        'Lens',
        'Cover',
        'MIM',
        'CB',
        '压条',
        'BOM Cost ($)',
        'Config. Qty'
      ]
      
      // 计算合计（基于格式化后的显示值，即四舍五入后的整数值）
      const totals = {}
      sumColumns.forEach(col => {
        // Yield Loss 不参与合计，设置为 undefined，合计行显示为空
        if (col === 'Yield Loss') {
          totals[col] = undefined
          return
        }
        
        totals[col] = 0
        projects.forEach(project => {
          const value = project[col]
          if (value !== null && value !== undefined && value !== '') {
            
            // 其他列：尝试转换为数字并累加
            // 如果是字符串类型，先尝试提取数字
            let num
            if (typeof value === 'string') {
              // 如果字符串包含非数字字符，不参与合计
              if (!/^-?\d*\.?\d+$/.test(value.trim())) {
                return
              }
              num = parseFloat(value)
            } else {
              num = parseFloat(value)
            }
            
            if (!isNaN(num)) {
              // 先四舍五入为整数，然后累加（基于显示值）
              totals[col] += Math.round(num)
            }
          }
        })
      })
      
      // 创建合计行
      const totalRow = {
        _isTotal: true,
        ...totals
      }
      
      // 返回数据加上合计行
      return [...projects, totalRow]
    },
    
    // 显示的项目数据
    displayedProjects() {
      // 获取所有项目数据（使用缓存）
      let allProjects = []
      
      if (this.cachedProjects.length > 0 && !this.selectedCategory) {
        // 如果没有选中分类，且缓存存在，直接返回缓存
        return this.cachedProjects
      }
      
      if (this.budgetDetailData && this.budgetDetailData.length > 0) {
        allProjects = this.getProjectsFromBackend()
        // 如果没有选中分类，缓存所有数据
        if (!this.selectedCategory) {
          this.cachedProjects = Object.freeze(allProjects)
          return this.cachedProjects
        }
      }
      
      // 如果没有选中分类，返回所有数据
      if (!this.selectedCategory) {
        return allProjects
      }
      
      // 根据选中的分类进行筛选
      let filterValue = null
      
      // 如果selectedCategory包含" - "，说明是选中了具体的Molding行
      if (this.selectedCategory.includes(' - ')) {
        // 提取Molding部分（" - "后面的内容）
        const parts = this.selectedCategory.split(' - ')
        if (parts.length >= 2) {
          filterValue = parts[1].trim() // Molding值
        }
      } else {
        // 如果只是Category，需要获取该Category下所有的Molding
        // 从categoryRows中查找该Category下的所有Molding
        const moldings = []
        this.categoryRows.forEach(row => {
          if (row.type === 'data' && row.item.category === this.selectedCategory) {
            moldings.push(row.item.molding)
          }
        })
        
        // 如果找到了Molding列表，筛选这些Molding对应的数据
        if (moldings.length > 0) {
          return allProjects.filter(project => {
            // 支持多种可能的列名格式
            const belongTo = project['Belong to'] || project['belong to'] || project['Belong To'] || project['BelongTo']
            return belongTo && moldings.includes(belongTo)
          })
        }
        
        // 如果没有找到Molding，返回空数组
        return []
      }
      
      // 如果filterValue不为空，按Belong to列筛选
      if (filterValue) {
        return allProjects.filter(project => {
          // 支持多种可能的列名格式
          const belongTo = project['Belong to'] || project['belong to'] || project['Belong To'] || project['BelongTo']
          return belongTo === filterValue
        })
      }
      
      // 如果没有筛选条件，返回所有数据
      return allProjects
    },
    
    // 动态表头列（从所有 detail_data 的 key 收集并去重）
    dynamicTableColumns() {
      // 如果有缓存，直接返回
      if (this.cachedTableColumns.length > 0) {
        return this.cachedTableColumns
      }
      
      if (!this.budgetDetailData || this.budgetDetailData.length === 0) {
        return []
      }
      
      const allKeys = new Set()
      
      // 收集所有 detail_data 中的所有 key（处理所有数据，确保收集到所有列）
      for (let i = 0; i < this.budgetDetailData.length; i++) {
        const detail = this.budgetDetailData[i]
        try {
          // 检查字段名，可能是 detailData 或 detail_data
          let jsonString = detail.detailData || detail.detail_data
          
          if (!jsonString) {
            // 如果都没有，尝试查找所有可能的字段
            if (i === 0) {
              console.warn('未找到detailData字段，可用字段:', Object.keys(detail))
            }
            continue
          }
          
          const detailData = typeof jsonString === 'string' 
            ? JSON.parse(jsonString) 
            : jsonString
          
          if (detailData && typeof detailData === 'object') {
            Object.keys(detailData).forEach(key => {
              allKeys.add(key)
            })
          }
        } catch (error) {
          if (i === 0) {
            console.error('解析detailData失败，索引:', i, '错误:', error, '数据:', detail)
          }
        }
      }
      
      // 转换为数组并排序，然后缓存
      const sortedKeys = Array.from(allKeys).sort()
      if (sortedKeys.length > 0) {
        console.log('✅ 收集到的所有表头列，共', sortedKeys.length, '列')
        console.log('表头列列表:', sortedKeys)
      }
      this.cachedTableColumns = Object.freeze(sortedKeys)
      return this.cachedTableColumns
    },
    
    // 固定表头结构（不再动态生成）
    groupedTableColumns() {
      // 固定表头定义，按照用户指定的顺序
      return [
        // 单列
        { type: 'single', fullKey: 'Belong to', label: 'Belong to' },
        { type: 'single', fullKey: 'Program', label: 'Program' },
        { type: 'single', fullKey: '代码', label: '代码' },
        { type: 'single', fullKey: 'Category', label: 'Category' },
        { type: 'single', fullKey: 'PM', label: 'PM' },
        { type: 'single', fullKey: 'Status', label: 'Status' },
        { type: 'single', fullKey: 'SubTot ($)', label: 'SubTot ($)' },
        { type: 'single', fullKey: 'Yield Loss', label: 'Yield Loss' },
        { type: 'single', fullKey: 'Sample', label: 'Sample' },
        { type: 'single', fullKey: 'DVT', label: 'DVT' },
        { type: 'single', fullKey: 'PQT', label: 'PQT' },
        { type: 'single', fullKey: 'EV', label: 'EV' },
        { type: 'single', fullKey: 'PS', label: 'PS' },
        { type: 'single', fullKey: 'Material Loss Qty', label: 'Material Loss Qty' },
        { type: 'single', fullKey: 'Pilot run', label: 'Pilot run' },
        { type: 'single', fullKey: 'BOM Cost ($)', label: 'BOM Cost ($)' },
        { type: 'single', fullKey: 'Config. Qty', label: 'Config. Qty' },
        { type: 'single', fullKey: 'Y26 Target', label: 'Y26 Target' },
        { type: 'single', fullKey: 'Fixture Qty', label: 'Fixture Qty' },
        { type: 'single', fullKey: 'Cost for fixture ($)', label: 'Cost for fixture ($)' },
        { type: 'single', fullKey: 'PCB/PCBA', label: 'PCB/PCBA' },
        { type: 'single', fullKey: 'Housing Mechaning', label: 'Housing Mechaning' },
        { type: 'single', fullKey: 'Housing Molding', label: 'Housing Molding' },
        { type: 'single', fullKey: 'Optics', label: 'Optics' },
        { type: 'single', fullKey: 'Lens', label: 'Lens' },
        { type: 'single', fullKey: 'Cover', label: 'Cover' },
        { type: 'single', fullKey: 'MIM', label: 'MIM' },
        { type: 'single', fullKey: 'CB', label: 'CB' },
        { type: 'single', fullKey: '压条', label: '压条' },
        // 分组列：Optical Equip （$)
        {
          type: 'group',
          parentKey: 'Optical Equip （$)',
          label: 'Optical Equip （$)',
          children: [
            { fullKey: 'Optical Equip （$)--Budget', subKey: 'Budget' },
            { fullKey: 'Optical Equip （$)--Equip', subKey: 'Equip' }
          ]
        },
        // 分组列：RF Equip （$)
        {
          type: 'group',
          parentKey: 'RF Equip （$)',
          label: 'RF Equip （$)',
          children: [
            { fullKey: 'RF Equip （$)--Budget', subKey: 'Budget' },
            { fullKey: 'RF Equip （$)--Equip', subKey: 'Equip' }
          ]
        },
        // 分组列：Test Equip($)
        {
          type: 'group',
          parentKey: 'Test Equip($)',
          label: 'Test Equip($)',
          children: [
            { fullKey: 'Test Equip($)--Budget', subKey: 'Budget' },
            { fullKey: 'Test Equip($)--Equip', subKey: 'Equip' }
          ]
        },
        // 分组列：Mechanical Equip($)
        {
          type: 'group',
          parentKey: 'Mechanical Equip($)',
          label: 'Mechanical Equip($)',
          children: [
            { fullKey: 'Mechanical Equip($)--Budget', subKey: 'Budget' },
            { fullKey: 'Mechanical Equip($)--Equip', subKey: 'Equip' }
          ]
        },
        // 分组列：Equip Amortize
        {
          type: 'group',
          parentKey: 'Equip Amortize',
          label: 'Equip Amortize',
          children: [
            { fullKey: 'Equip Amortize--Budget', subKey: 'Budget' }
          ]
        },
        // 单列
        { type: 'single', fullKey: 'Equip Calibration', label: 'Equip Calibration' },
        { type: 'single', fullKey: 'Equip Warranty Promotion', label: 'Equip Warranty Promotion' },
        // 分组列：Lab Maintenance
        {
          type: 'group',
          parentKey: 'Lab Maintenance',
          label: 'Lab Maintenance',
          children: [
            { fullKey: 'Lab Maintenance--Maintenance', subKey: 'Maintenance' },
            { fullKey: 'Lab Maintenance--Materials Consumable', subKey: 'Materials Consumable' }
          ]
        },
        // 分组列：Auto handling
        {
          type: 'group',
          parentKey: 'Auto handling',
          label: 'Auto handling',
          children: [
            { fullKey: 'Auto handling--Budget', subKey: 'Budget' }
          ]
        },
        // 单列
        { type: 'single', fullKey: 'Budget', label: 'Budget' }
      ]
    },

    // 选中分类的标签
    selectedCategoryLabel() {
      if (!this.selectedCategory) {
        if (this.categoryData.length > 0) {
          return `${this.categoryData[0].category} - ${this.categoryData[0].molding}`
        }
        return ''
      }
      return this.selectedCategory
    },

    // 当前版本的备注
    currentVersionRemark() {
      const version = this.filteredVersionList.find(v => v.value === this.selectedVersion) ||
                      this.versionList.find(v => v.value === this.selectedVersion)
      return version ? version.remark : ''
    },

    // 当前版本的完整信息
    currentVersionInfo() {
      return this.filteredVersionList.find(v => v.value === this.selectedVersion) ||
             this.versionList.find(v => v.value === this.selectedVersion) || null
    },
    
    // 版本选择器是否禁用（如果选择了多年，则禁用版本选择）
    isVersionDisabled() {
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        return true // 没有选择年份范围时禁用
      }
      const startYear = parseInt(this.yearRange[0])
      const endYear = parseInt(this.yearRange[1])
      // 如果年份范围超过1年，禁用版本选择
      return endYear - startYear > 0
    },
    
    // 根据年份范围过滤的版本列表（仅显示当前年份范围内的版本）
    filteredVersionList() {
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        return []
      }
      
      const startYear = parseInt(this.yearRange[0])
      const endYear = parseInt(this.yearRange[1])
      const isMultiYear = endYear - startYear > 0
      
      // 如果是多年，返回空列表（版本选择器已禁用）
      if (isMultiYear) {
        return []
      }
      
      // 如果是单年，只返回该年份的版本
      return this.versionList.filter(v => v.year === startYear)
    },
    
    // 下载按钮的提示信息
    downloadButtonTooltip() {
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        return '请先选择年份范围'
      }
      const startYear = parseInt(this.yearRange[0])
      const endYear = parseInt(this.yearRange[1])
      if (endYear - startYear > 0) {
        return '下载原文件需要选择单年范围并选择版本'
      }
      if (!this.selectedVersion) {
        return '请先选择版本'
      }
      return '下载当前版本对应的原始Excel文件'
    }
  },
  async mounted() {
    // 抑制 ResizeObserver 循环警告（这是浏览器的一个已知问题，不影响功能）
    const resizeObserverLoopErrRe = /^ResizeObserver loop/
    const originalError = window.console.error
    window.console.error = (...args) => {
      if (resizeObserverLoopErrRe.test(args[0])) {
        return
      }
      originalError.apply(console, args)
    }
    
    // 清除筛选条件，展示全部数据
    this.selectedCategory = ''
    
    // 默认设置年份范围（当前年份）
    const currentYear = new Date().getFullYear()
    this.yearRange = [`${currentYear}`, `${currentYear}`]
    
    // 从后端加载版本列表（会自动选择版本并检查文件）
    await this.loadVersionList()
    
    // 加载预算数据
    this.loadBudgetData()
    
    // 加载详情数据
    this.loadBudgetDetailData()
  },
  methods: {
    // 根据分类获取项目数据
    getProjectsByCategory(category) {
      let projects = []

      // 如果category不包含" - "，说明是按大类筛选
      if (!category.includes(' - ')) {
        // 收集该大类下所有的项目
        Object.keys(this.projectData).forEach(key => {
          if (key.startsWith(category + ' - ')) {
            projects = projects.concat(this.projectData[key])
          }
        })
      } else {
        // 按具体的Molding筛选
        projects = this.projectData[category] || []
      }

      return projects
    },

    // 点击分类行
    handleCategoryClick(item) {
      this.selectedCategory = item.key
      // 清除缓存，强制重新计算筛选结果
      this.cachedProjects = []
    },

    // 点击Category单元格(按大类筛选)
    handleCategoryGroupClick(category) {
      this.selectedCategory = category
      // 清除缓存，强制重新计算筛选结果
      this.cachedProjects = []
    },

    // 获取状态样式类
    getStatusClass(status) {
      const statusMap = {
        '已完成': 'status-completed',
        '待审核': 'status-pending',
        '已暂停': 'status-cancelled'
      }
      return statusMap[status] || 'status-active'
    },

    // Cell 公式相关方法
    getCellFormula(row, key) {
      return row?.formulas?.[key] ?? ''
    },

    hasCellFormula(row, key) {
      return !!this.getCellFormula(row, key)
    },

    // 版本变化处理
    handleVersionChange(version) {
      const selectedVersionObj = this.filteredVersionList.find(v => v.value === version)
      console.log('选择的版本:', version, selectedVersionObj)
      
      if (selectedVersionObj) {
        this.$message.info(`已切换到 ${selectedVersionObj.label} (${selectedVersionObj.remark || '无备注'})`)
      }
      
      // 重新加载数据
      this.loadBudgetData()
      // 版本变化时也重新加载详情数据
      this.loadBudgetDetailData()
    },

    // 从后端加载版本列表
    async loadVersionList() {
      try {
        // 使用新的接口查询年份和版本列表
        const response = await getYearVersionList()
        if (response.code === 200 && response.data) {
          // 将导入记录转换为版本列表
          // 按年份和版本分组，去重（保留最新的记录）
          const versionMap = new Map()
          response.data.forEach(importRecord => {
            const key = `${importRecord.year}-${importRecord.version}`
            // 如果已存在，保留最新的（因为后端已经按导入ID降序排序）
            if (!versionMap.has(key)) {
              // 兼容不同的字段名：fileId 或 file_id
              const fileId = importRecord.fileId || importRecord.file_id || null
              
              // 调试日志：打印第一条记录的所有字段
              if (versionMap.size === 0) {
                console.log('📋 版本记录示例（第一条）:', importRecord)
                console.log('📋 文件ID字段检查:', {
                  fileId: importRecord.fileId,
                  file_id: importRecord.file_id,
                  allKeys: Object.keys(importRecord)
                })
              }
              
              versionMap.set(key, {
                value: importRecord.version,
                label: importRecord.version || '未命名版本',
                remark: importRecord.remarks || '',
                year: importRecord.year,
                createTime: importRecord.createdAt || importRecord.created_at || '',
                creator: '系统',
                fileId: fileId // 保存文件ID
              })
            }
          })
          
          // 转换为数组（后端已经按年份和导入ID降序排序，所以这里直接使用）
          this.versionList = Array.from(versionMap.values())
          
          console.log('✅ 成功加载版本列表，共', this.versionList.length, '个版本')
          
          // 打印版本列表中的文件ID信息（用于调试）
          this.versionList.forEach(v => {
            if (v.fileId) {
              console.log(`📁 版本 ${v.label} (${v.year}年) 有文件ID: ${v.fileId}`)
            } else {
              console.log(`⚠️ 版本 ${v.label} (${v.year}年) 没有文件ID`)
            }
          })
          
          // 注意：这里不自动调用 handleSingleYearVersionSelection，避免循环调用
          // 版本选择应该由 handleYearRangeChange 或 mounted 触发
        }
      } catch (error) {
        console.error('加载版本列表失败:', error)
        this.$message.warning('加载版本列表失败，使用默认版本列表')
      }
    },

    // 打开导入对话框
    openImportDialog() {
      console.log('打开导入对话框')
      // 设置当前时间为默认上传时间
      const now = new Date()
      this.importForm.time = this.formatDateTime(now)
      
      // 如果已选择年份范围，默认使用开始年份作为导入年份
      if (this.yearRange && Array.isArray(this.yearRange) && this.yearRange.length === 2) {
        const startYear = parseInt(this.yearRange[0])
        this.importForm.year = startYear
      } else {
        // 否则使用当前年份
        this.importForm.year = new Date().getFullYear()
      }
      this.importDialogVisible = true
    },

    // 格式化日期时间
    formatDateTime(date) {
      const year = date.getFullYear()
      const month = String(date.getMonth() + 1).padStart(2, '0')
      const day = String(date.getDate()).padStart(2, '0')
      const hours = String(date.getHours()).padStart(2, '0')
      const minutes = String(date.getMinutes()).padStart(2, '0')
      const seconds = String(date.getSeconds()).padStart(2, '0')
      return `${year}-${month}-${day} ${hours}:${minutes}:${seconds}`
    },

    // 关闭导入对话框
    closeImportDialog() {
      this.importDialogVisible = false
      this.resetImportForm()
    },

    // 重置导入表单
    resetImportForm() {
      // 强制设置为数据库模式，不允许其他模式
      this.importForm = {
        importMode: 'database', // 固定为数据库模式
        year: 2025,
        file: null,
        time: '',
        remark: ''
      }
      this.fileList = []
      if (this.$refs.importFormRef) {
        this.$refs.importFormRef.resetFields()
      }
    },

    // 文件选择变化
    handleFileChange(file, fileList) {
      this.importForm.file = file.raw
      this.fileList = fileList
    },

    // 文件移除
    handleFileRemove() {
      this.importForm.file = null
      this.fileList = []
    },

    // 提交导入
    submitImport() {
      this.$refs.importFormRef.validate(async (valid) => {
        if (valid) {
          if (!this.importForm.file) {
            this.$message.warning('请选择要导入的文件')
            return
          }

          // 开始导入
          this.isAnalyzing = true
          
          // 根据模式设置不同的提示信息
          const isDatabaseMode = this.importForm.importMode === 'database'
          const loading = this.$loading({
            lock: true,
            text: isDatabaseMode ? '正在导入预算数据到数据库，请稍候...' : '正在分析Excel文件，请稍候...',
            background: 'rgba(0, 0, 0, 0.7)'
          })

          try {
            let result
            
            if (isDatabaseMode) {
              // 模式1: 保存到数据库
              console.log('导入预算数据到数据库...')
              loading.text = '正在导入预算数据到数据库，请稍候...'
              
              result = await importBudget(
                this.importForm.file,
                this.importForm.year,
                this.importForm.remark
              )
              
              if (result.code === 200) {
                // 从导入结果中获取文件ID
                let fileId = null
                if (result.data && typeof result.data === 'object') {
                  fileId = result.data.file_id
                  const fileName = result.data.file_name
                  const message = result.data.message || result.data
                  
                  if (fileId) {
                    this.$message.success('✅ ' + message + '（文件已保存）')
                  } else {
                    this.$message.success('✅ ' + message)
                  }
                } else {
                  // 兼容旧格式（字符串）
                  this.$message.success('✅ ' + result.data)
                }
                
                this.closeImportDialog()
                // 导入成功后重新加载版本列表
                await this.loadVersionList()
                // 如果获取到了文件ID，更新版本文件ID映射
                if (fileId && this.versionList.length > 0) {
                  // 找到最新添加的版本（通常是第一个）
                  const latestVersion = this.versionList[0]
                  if (latestVersion) {
                    this.versionFileIdMap[latestVersion.value] = fileId
                    latestVersion.fileId = fileId
                  }
                }
                // 导入成功后重新加载数据
                this.loadBudgetData()
                // 导入成功后重新加载详情数据
                this.loadBudgetDetailData()
              } else {
                this.$message.error(result.message || '导入失败')
              }
              
            } else {
              // 模式2: 仅生成分析报告（已禁用，默认只支持数据库导入）
              this.$message.warning('当前仅支持保存到数据库模式，请使用默认模式')
              loading.text = '正在导入预算数据到数据库，请稍候...'
              
              // 强制使用数据库模式
              result = await importBudget(
                this.importForm.file,
                this.importForm.year,
                this.importForm.remark
              )
              
              if (result.code === 200) {
                // 从导入结果中获取文件ID
                let fileId = null
                if (result.data && typeof result.data === 'object') {
                  fileId = result.data.file_id
                  const fileName = result.data.file_name
                  const message = result.data.message || result.data
                  
                  if (fileId) {
                    this.$message.success('✅ ' + message + '（文件已保存）')
                  } else {
                    this.$message.success('✅ ' + message)
                  }
                } else {
                  // 兼容旧格式（字符串）
                  this.$message.success('✅ ' + result.data)
                }
                
                this.closeImportDialog()
                // 导入成功后重新加载版本列表
                await this.loadVersionList()
                // 如果获取到了文件ID，更新版本文件ID映射
                if (fileId && this.versionList.length > 0) {
                  // 找到最新添加的版本（通常是第一个）
                  const latestVersion = this.versionList[0]
                  if (latestVersion) {
                    this.versionFileIdMap[latestVersion.value] = fileId
                    latestVersion.fileId = fileId
                  }
                }
                // 导入成功后重新加载数据
                this.loadBudgetData()
                // 导入成功后重新加载详情数据
                this.loadBudgetDetailData()
              } else {
                this.$message.error(result.message || '导入失败')
              }
            }
          } catch (error) {
            console.error('操作失败:', error)
            this.$message.error('操作失败，请检查POI服务是否启动（http://localhost:8080）')
          } finally {
            this.isAnalyzing = false
            loading.close()
          }
        } else {
          this.$message.error('请完整填写表单信息')
          return false
        }
      })
    },

    // 下载当前版本的原文件
    async downloadCurrentVersionFile() {
      if (!this.currentVersionFileId) {
        this.$message.warning('当前版本没有关联的文件')
        return
      }
      
      try {
        this.$message.info('正在下载文件...')
        await downloadExcelFile(this.currentVersionFileId)
        this.$message.success('文件下载成功')
      } catch (error) {
        console.error('下载文件失败:', error)
        this.$message.error('下载文件失败: ' + (error.message || '未知错误'))
      }
    },

    // 查看原文件（在新标签页中打开）
    viewOriginalFile() {
      if (!this.currentVersionFileId) {
        this.$message.warning('当前版本没有关联的文件')
        return
      }
      
      // 使用独立的viewer.html页面（开发和生产环境都适用）
      const baseUrl = '/budget'
      const viewerUrl = `${baseUrl}/viewer.html?fileId=${this.currentVersionFileId}`
      window.open(viewerUrl, '_blank')
    },

    // 下载模板文件

    // 文本截断方法
    truncateText(text, maxLength) {
      if (!text) return ''
      if (text.length <= maxLength) return text
      return text.substring(0, maxLength) + '...'
    },

    // 显示版本详情对话框
    showVersionDetailDialog() {
      this.versionDetailDialogVisible = true
    },

    // 渲染Markdown内容为HTML
    renderMarkdown(mdContent) {
      if (!mdContent) return ''
      
      // 简单的Markdown转HTML（可以使用marked库获得更好的效果）
      let html = mdContent
        .replace(/### (.*)/g, '<h3>$1</h3>')
        .replace(/## (.*)/g, '<h2>$1</h2>')
        .replace(/# (.*)/g, '<h1>$1</h1>')
        .replace(/\*\*(.*?)\*\*/g, '<strong>$1</strong>')
        .replace(/\*(.*?)\*/g, '<em>$1</em>')
        .replace(/\n\n/g, '<br><br>')
        .replace(/\n/g, '<br>')
        .replace(/```([\s\S]*?)```/g, '<pre><code>$1</code></pre>')
        .replace(/`([^`]+)`/g, '<code>$1</code>')
        
      return html
    },

    // 下载MD文件
    downloadMdFile() {
      try {
        const blob = new Blob([this.mdContent], { type: 'text/markdown;charset=utf-8' })
        const url = window.URL.createObjectURL(blob)
        const link = document.createElement('a')
        link.href = url
        link.download = `Excel分析报告_${new Date().getTime()}.md`
        document.body.appendChild(link)
        link.click()
        document.body.removeChild(link)
        window.URL.revokeObjectURL(url)
        this.$message.success('MD文档下载成功！')
      } catch (error) {
        console.error('下载失败:', error)
        this.$message.error('下载失败')
      }
    },

    // 复制MD内容
    copyMdContent() {
      try {
        navigator.clipboard.writeText(this.mdContent).then(() => {
          this.$message.success('内容已复制到剪贴板！')
        }).catch(() => {
          // 降级方案
          const textarea = document.createElement('textarea')
          textarea.value = this.mdContent
          document.body.appendChild(textarea)
          textarea.select()
          document.execCommand('copy')
          document.body.removeChild(textarea)
          this.$message.success('内容已复制到剪贴板！')
        })
      } catch (error) {
        console.error('复制失败:', error)
        this.$message.error('复制失败')
      }
    },

    // 处理单年时的版本选择和文件检查逻辑
    async handleSingleYearVersionSelection(year) {
      // 确保版本列表已加载
      if (this.versionList.length === 0) {
        console.log('版本列表为空，先加载版本列表')
        await this.loadVersionList()
        // loadVersionList 完成后不再自动调用 handleSingleYearVersionSelection，避免循环
      }
      
      // 获取该年份的所有版本
      const yearVersions = this.versionList.filter(v => v.year === year)
      
      if (yearVersions.length > 0) {
        // 按创建时间降序，选择最新的版本
        yearVersions.sort((a, b) => {
          const timeA = new Date(a.createTime || 0).getTime()
          const timeB = new Date(b.createTime || 0).getTime()
          return timeB - timeA
        })
        
        const latestVersion = yearVersions[0]
        this.selectedVersion = latestVersion.value
        
        // 检查是否有文件可下载
        console.log(`🔍 检查版本文件ID:`, {
          version: latestVersion.label,
          versionValue: latestVersion.value,
          fileId: latestVersion.fileId,
          versionObj: latestVersion
        })
        
        if (latestVersion.fileId) {
          console.log(`✅ 已自动选择版本 ${latestVersion.label}，文件ID: ${latestVersion.fileId}，可以下载`)
          // 强制触发计算属性更新（通过 Vue 的响应式系统）
          this.$nextTick(() => {
            console.log('🔄 下载按钮状态检查:', {
              currentVersionFileId: this.currentVersionFileId,
              canDownload: !!this.currentVersionFileId
            })
          })
        } else {
          console.log(`⚠️ 已自动选择版本 ${latestVersion.label}，但该版本没有关联的文件，无法下载`)
          console.log('🔍 版本对象详情:', latestVersion)
        }
      } else {
        // 该年份没有版本，清空选择
        this.selectedVersion = ''
        console.log(`⚠️ 年份 ${year} 没有可用的版本`)
      }
    },
    
    // 处理年份范围变化
    async handleYearRangeChange(value) {
      if (value && value.length === 2) {
        const startYear = parseInt(value[0])
        const endYear = parseInt(value[1])
        const isMultiYear = endYear - startYear > 0
        
        console.log('年份范围已更改:', value, '是否多年:', isMultiYear)
        
        if (isMultiYear) {
          // 多年范围：清空版本选择，禁用版本选择器和下载按钮
          if (this.selectedVersion) {
            this.selectedVersion = ''
          }
          this.$message.warning('选择了多年范围，版本选择和下载功能已禁用（版本仅支持单年查询）')
        } else {
          // 单年范围：先确保版本列表已加载，然后自动选择版本并检查文件
          if (this.versionList.length === 0) {
            await this.loadVersionList()
          }
          await this.handleSingleYearVersionSelection(startYear)
        }
        
        this.$message.success(`已选择年份范围：${value[0]} 至 ${value[1]}`)
        
        // 重新加载数据
        this.loadBudgetData()
        // 年份范围变化时也重新加载详情数据
        this.loadBudgetDetailData()
      } else if (value === null) {
        console.log('年份范围已清空')
        this.$message.info('已清空年份范围选择')
        this.selectedVersion = ''
        this.budgetYearData = []
        this.budgetDetailData = []
      }
    },
    
    // 获取指定年度的数据
    getYearData(item, year, type) {
      // 确保year是数字类型
      const yearKey = parseInt(year)
      
      // 从yearData中获取数据
      if (item.yearData && item.yearData[yearKey]) {
        const yearData = item.yearData[yearKey]
        if (type === 'usd') {
          const value = yearData.usd || 0
          return typeof value === 'number' ? Math.round(value).toLocaleString('en-US') : value
        } else if (type === 'rmb') {
          const value = yearData.rmb || 0
          return typeof value === 'number' ? Math.round(value).toLocaleString('en-US') : value
        }
      }
      
      return '0'
    },
    
    // 序号计算方法（从1开始）
    indexMethod(index) {
      return index + 1
    },
    
    // 格式化数字（整数，带千分位）
    // 如果值是字符串且包含非数字字符，保持原样；否则格式化为整数
    formatNumber(value, columnKey = null) {
      if (value === null || value === undefined || value === '') {
        return ''
      }
      
      // Yield Loss 列特殊处理：显示为百分比格式
      if (columnKey === 'Yield Loss') {
        // 先尝试转换为数字
        let num
        if (typeof value === 'string') {
          // 如果字符串已经包含%，直接返回
          if (value.includes('%')) {
            return value.trim()
          }
          // 尝试解析为数字
          num = parseFloat(value.trim())
        } else {
          num = parseFloat(value)
        }
        
        // 如果无法转换为数字，返回原值
        if (isNaN(num)) {
          return String(value)
        }
        
        // 将小数转换为整数百分比格式
        // 数值格式是小数（如 0.2 表示 20%，1.0 表示 100%），显示时转换为整数百分比
        const percentage = Math.round(num * 100)
        return percentage + '%'
      }
      
      // 如果是字符串类型，检查是否包含非数字字符（除了负号、小数点、空格）
      if (typeof value === 'string') {
        // 如果字符串包含非数字字符（如 "500522-1"），直接返回原字符串
        if (!/^-?\d*\.?\d+$/.test(value.trim())) {
          return value
        }
      }
      
      // 尝试转换为数字
      const num = parseFloat(value)
      if (isNaN(num)) {
        // 如果不是数字，直接返回原值
        return String(value)
      }
      
      // 四舍五入为整数，并添加千分位分隔符
      return Math.round(num).toLocaleString('en-US')
    },
    
    // 开始调整大小
    startResize(e) {
      this.isResizing = true
      this.startX = e.clientX
      this.startWidth = this.leftPanelWidth
      
      document.addEventListener('mousemove', this.handleResize)
      document.addEventListener('mouseup', this.stopResize)
      
      // 防止选中文本
      e.preventDefault()
    },
    
    // 处理调整大小
    handleResize(e) {
      if (!this.isResizing) return
      
      const container = document.querySelector('.budget-content')
      if (!container) return
      
      const containerWidth = container.offsetWidth
      const deltaX = e.clientX - this.startX
      const deltaPercent = (deltaX / containerWidth) * 100
      
      let newWidth = this.startWidth + deltaPercent
      
      // 限制最小和最大宽度
      if (newWidth < 20) newWidth = 20
      if (newWidth > 80) newWidth = 80
      
      this.leftPanelWidth = newWidth
    },
    
    // 停止调整大小
    stopResize() {
      this.isResizing = false
      document.removeEventListener('mousemove', this.handleResize)
      document.removeEventListener('mouseup', this.stopResize)
    },
    
    // 加载预算数据
    async loadBudgetData() {
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        this.budgetYearData = []
        return
      }
      
      try {
        const startYear = parseInt(this.yearRange[0])
        const endYear = parseInt(this.yearRange[1])
        // 如果version为空或无效，不传version参数，查询所有版本
        const version = (this.selectedVersion && this.selectedVersion.trim() !== '') ? this.selectedVersion : null
        
        const response = await getBudgetByYearRange(startYear, endYear, version)
        
        if (response.code === 200 && response.data) {
          this.budgetYearData = response.data
          // 调试日志：打印前几条数据，检查year字段
          if (response.data.length > 0) {
            console.log('加载的预算数据示例（前3条）:', response.data.slice(0, 3))
            console.log('年份范围:', this.yearRange)
            console.log('年份列表:', this.yearList)
            this.$message.success(`成功加载 ${response.data.length} 条预算数据`)
          } else {
            this.$message.info('未查询到数据，请检查年份范围和版本设置')
          }
        } else {
          this.budgetYearData = []
          this.$message.warning(response.message || '未查询到数据')
        }
      } catch (error) {
        console.error('加载预算数据失败:', error)
        this.budgetYearData = []
        this.$message.error('加载预算数据失败，请检查POI服务是否启动')
      }
    },
    
    // 加载详情数据
    async loadBudgetDetailData() {
      // 如果没有选择年份范围，不加载详情数据
      if (!this.yearRange || !Array.isArray(this.yearRange) || this.yearRange.length !== 2) {
        console.log('未选择年份范围，不加载详情数据')
        this.budgetDetailData = []
        return
      }
      
      try {
        // 使用年份范围查询
        const startYear = parseInt(this.yearRange[0])
        const endYear = parseInt(this.yearRange[1])
        const version = (this.selectedVersion && this.selectedVersion.trim() !== '') ? this.selectedVersion : null
        
        console.log('开始加载详情数据 - startYear:', startYear, 'endYear:', endYear, 'version:', version)
        const response = await getBudgetDetails(null, version, startYear, endYear)
        
        console.log('详情数据查询响应:', response)
        
        if (response.code === 200 && response.data) {
          this.budgetDetailData = response.data
          // 清空缓存，强制重新计算
          this.cachedTableColumns = []
          this.cachedProjects = []
          
          // 调试：打印第一条数据的detailData，检查字段名
          if (response.data.length > 0) {
            const firstDetail = response.data[0]
            console.log('第一条数据的detailData字段:', firstDetail.detailData)
            console.log('第一条数据的所有字段:', Object.keys(firstDetail))
            
            // 尝试解析第一条数据的JSON
            try {
              const parsed = typeof firstDetail.detailData === 'string' 
                ? JSON.parse(firstDetail.detailData) 
                : firstDetail.detailData
              console.log('解析后的JSON keys数量:', Object.keys(parsed).length)
              console.log('解析后的JSON keys:', Object.keys(parsed))
            } catch (e) {
              console.error('解析JSON失败:', e)
            }
          }
          
          console.log('✅ 成功加载详情数据:', response.data.length, '条')
        } else {
          this.budgetDetailData = []
          this.cachedTableColumns = []
          this.cachedProjects = []
        }
      } catch (error) {
        console.error('❌ 加载详情数据失败:', error)
        this.budgetDetailData = []
        this.$message.error('加载详情数据失败: ' + (error.message || '请检查POI服务是否启动'))
      }
    },
    
    // 从后端数据中获取项目列表
    getProjectsFromBackend() {
      if (!this.budgetDetailData || this.budgetDetailData.length === 0) {
        return []
      }
      
      const projects = []
      
      // 解析每个详情记录的JSON数据
      for (let i = 0; i < this.budgetDetailData.length; i++) {
        const detail = this.budgetDetailData[i]
        try {
          // 检查字段名，可能是 detailData 或 detail_data
          let jsonString = detail.detailData || detail.detail_data
          
          if (!jsonString) {
            console.warn('未找到detailData字段，索引:', i, '可用字段:', Object.keys(detail))
            continue
          }
          
          const detailData = typeof jsonString === 'string' 
            ? JSON.parse(jsonString) 
            : jsonString
          
          if (!detailData || typeof detailData !== 'object') {
            continue
          }
          
          // 直接将 detailData 作为项目对象，key 就是列名，value 就是单元格值
          const project = {
            ...detailData,
            _detailId: detail.id,
            _year: detail.year,
            _version: detail.version
          }
          
          projects.push(project)
        } catch (error) {
          console.error('解析项目数据失败，索引:', i, '错误:', error)
        }
      }
      
      return projects
    },
    
    // 获取单元格样式
    getCellStyle({ row, column }) {
      const baseStyle = { textAlign: 'center', padding: '1px 6px', fontSize: '11px' }
      if (row._isTotal) {
        // 合计行样式
        if (column.property === 'Belong to' || column.property === 'Program' || column.property === '代码' || 
            column.property === 'Category' || column.property === 'PM' || column.property === 'Status') {
          // 这些列显示"合计"
          return { ...baseStyle, fontWeight: 'bold', color: '#2e7d32' }
        } else {
          // 需要合计的列显示合计值
          return { ...baseStyle, fontWeight: 'bold' }
        }
      }
      return baseStyle
    },
    
    // 获取行类名
    getRowClassName({ row }) {
      if (row._isTotal) {
        return 'total-row'
      }
      return ''
    },
    
    // 检查列是否需要合计
    isSumColumn(columnKey) {
      const sumColumns = [
        'SubTot ($)',
        'Material Loss Qty',
        'EV',
        'PS',
        'Pilot run',
        'Yield Loss',
        'DVT',
        'PQT',
        'Sample',
        'Fixture Qty',
        'Cost for fixture ($)',
        'Housing Molding',
        'Optics',
        'Lens',
        'Cover',
        'MIM',
        'CB',
        '压条',
        'BOM Cost ($)',
        'Config. Qty'
      ]
      return sumColumns.includes(columnKey)
    },
    
    // 检查列是否应该在合计行中显示值（Yield Loss 是百分比，不应该显示合计）
    shouldShowTotalValue(columnKey) {
      // Yield Loss 是百分比，合计行不显示值
      if (columnKey === 'Yield Loss') {
        return false
      }
      return this.isSumColumn(columnKey)
    }
  }
}
</script>

<style>
/* 全局样式 - 移除body和html的默认边距和滚动条 */
html, body {
  margin: 0;
  padding: 0;
  height: 100%;
  overflow: hidden;
}

#app {
  height: 100%;
  overflow: hidden;
}
</style>

<style scoped>
.budget-container {
  height: 100vh;
  display: flex;
  flex-direction: column;
  background-color: #f5f5f5;
  font-family: 'Microsoft YaHei', Arial, sans-serif;
  overflow: hidden;
}

.top-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 15px;
  padding: 6px 15px;
  background-color: #ffffff;
  border-bottom: 2px solid #4CAF50;
  box-shadow: 0 2px 4px rgba(0,0,0,0.1);
  flex-shrink: 0;
}

.toolbar-spacer {
  flex: 1;
}

.toolbar-center {
  flex-shrink: 0;
}

.toolbar-item {
  display: flex;
  align-items: center;
  gap: 6px;
}

.toolbar-label {
  font-size: 12px;
  font-weight: bold;
  color: #666;
}

.toolbar-value {
  font-size: 12px;
  color: #333;
  background-color: #f0f0f0;
  padding: 2px 8px;
  border-radius: 3px;
}

.toolbar-divider {
  width: 1px;
  height: 20px;
  background-color: #e0e0e0;
}

.budget-content {
  flex: 1;
  overflow: hidden;
  gap: 10px;
}

.left-panel,
.right-panel {
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid #e0e0e0;
  border-radius: 4px;
}

.left-panel {
  background-color: #fafbfc;
  transition: width 0.1s ease;
}

.right-panel {
  background-color: #ffffff;
  padding: 0;
  transition: width 0.1s ease;
}

.right-panel .table-container {
  padding-top: 0;
}

/* 可拖拽的分隔条 */
.resizer {
  width: 4px;
  background-color: #e0e0e0;
  cursor: col-resize;
  user-select: none;
  position: relative;
  flex-shrink: 0;
  transition: background-color 0.2s;
}

.resizer:hover {
  background-color: #4CAF50;
}

.resizer.resizing {
  background-color: #4CAF50;
}

.resizer::before {
  content: '';
  position: absolute;
  left: -2px;
  right: -2px;
  top: 0;
  bottom: 0;
  cursor: col-resize;
}

.panel-title {
  padding: 8px 12px;
  background-color: #fafafa;
  border-bottom: 1px solid #e0e0e0;
  font-weight: bold;
  font-size: 13px;
  color: #333;
  flex-shrink: 0;
}

.table-container {
  flex: 1;
  overflow: auto;
  position: relative;
  width: 100%;
}

/* 右侧表格容器特殊处理 */
.right-panel .table-container {
  width: 100%;
  overflow-x: auto;
  overflow-y: auto;
}

.table-container::-webkit-scrollbar {
  width: 16px;
  height: 16px;
}

.table-container::-webkit-scrollbar-thumb {
  background-color: #a0a0a0;
  border-radius: 8px;
  border: 2px solid #f5f5f5;
}

.table-container::-webkit-scrollbar-thumb:hover {
  background-color: #808080;
}

.table-container::-webkit-scrollbar-track {
  background-color: #f5f5f5;
  border-radius: 8px;
}

table {
  width: 100%;
  border-collapse: collapse;
  table-layout: fixed;
}

table thead {
  position: sticky;
  top: 0;
  z-index: 10;
}

#categoryTable thead {
  background-color: #9bb95a;
}

#categoryTable thead th {
  border: 1px solid #d0d0d0;
}

#projectTable thead {
  background-color: #B7DEE8;
}

#projectTable thead th {
  border: 1px solid #d0d0d0;
}

table thead th {
  padding: 6px 4px;
  text-align: center;
  font-weight: bold;
  color: #ffffff;
  font-size: 11px;
  white-space: normal;
  word-wrap: break-word;
  line-height: 1.3;
  min-width: 60px;
}

table tbody td {
  border: 1px solid #d0d0d0;
  text-align: center;
  vertical-align: middle;
  font-size: 12px;
  color: #333;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

#categoryTable {
  min-width: 100%;
  table-layout: auto;
}

/* 所有列都自适应宽度 */
#categoryTable thead th {
  width: auto !important;
  min-width: 70px !important;
  max-width: none !important;
}

#categoryTable tbody td {
  width: auto !important;
  min-width: 70px !important;
  max-width: none !important;
}

#projectTable {
  min-width: 5000px;
}

#projectTable th { width: 100px; min-width: 80px; }
#projectTable th:nth-child(1) { width: 60px; }
#projectTable th:nth-child(2) { width: 80px; }
#projectTable th:nth-child(3) { width: 60px; }
#projectTable th:nth-child(4) { width: 120px; }
#projectTable th:nth-child(5) { width: 150px; }
#projectTable th:nth-child(6) { width: 100px; }
#projectTable th:nth-child(7) { width: 100px; }
#projectTable th:nth-child(8) { width: 80px; }
#projectTable th:nth-child(19) { width: 120px; }
#projectTable th:nth-child(20) { width: 150px; }
#projectTable th:nth-child(21) { width: 100px; }
#projectTable th:nth-child(22) { width: 150px; }
#projectTable th:nth-child(28) { width: 120px; }
#projectTable th:nth-child(29) { width: 120px; }
#projectTable th:nth-child(30) { width: 200px; }

table tbody tr {
  cursor: pointer;
  transition: background-color 0.2s ease;
}

table tbody tr:hover {
  background-color: #f5f5f5;
}

table tbody tr.selected {
  background-color: #e3f2fd;
}

table tbody tr.subtotal-row {
  background-color: #e8f5e9;
  font-weight: bold;
  cursor: default;
}

table tbody tr.subtotal-row:hover {
  background-color: #e8f5e9;
}

/* 右侧表格合计行样式 */
.el-table .total-row {
  background-color: #e8f5e9 !important;
  font-weight: bold;
}

.el-table .total-row:hover {
  background-color: #e8f5e9 !important;
}

.el-table .total-row td {
  background-color: #e8f5e9 !important;
}

.merged-cell {
  vertical-align: middle;
  text-align: center !important;
  cursor: pointer;
  font-weight: bold;
}

.merged-cell:hover {
  background-color: #f0f0f0;
}

/* 带tooltip的单元格样式 */
.cell-with-tooltip {
  position: relative;
}

.cell-with-tooltip:hover {
  background-color: #f5f5f5 !important;
}

.status-badge {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 3px;
  font-size: 11px;
  font-weight: bold;
}

.status-completed {
  background-color: #4caf50;
  color: white;
}

.status-pending {
  background-color: #ff9800;
  color: white;
}

.status-active {
  background-color: #2196f3;
  color: white;
}

.status-cancelled {
  background-color: #9e9e9e;
  color: white;
}

/* 公式单元格样式 */
.cell-wrapper {
  display: flex;
  justify-content: center;
  align-items: center;
  width: 100%;
}

.cell-content {
  display: inline-flex;
  flex-direction: column;
  gap: 1px;
  padding: 1px;
  align-items: center;
}

.cell-content.is-formula {
  background-color: #fff3f3;
  border-radius: 3px;
}

.cell-value {
  font-size: 12px;
  color: #333;
  text-align: center;
}

.cell-formula {
  display: flex;
  align-items: center;
  gap: 2px;
  font-size: 10px;
  color: #d32f2f;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.formula-icon {
  font-weight: bold;
  font-style: italic;
  font-size: 11px;
  color: #d32f2f;
  flex-shrink: 0;
}

/* Tooltip样式增强 */
:deep(.el-tooltip__popper) {
  max-width: 400px;
  font-size: 13px;
  padding: 10px 12px;
  line-height: 1.5;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.15);
  border-radius: 6px;
}

:deep(.el-tooltip__popper.is-light) {
  border: 1px solid #e4e7ed;
  background-color: #ffffff;
  color: #303133;
}

:deep(.el-tooltip__popper.is-light .el-popper__arrow::before) {
  border: 1px solid #e4e7ed;
  background: #ffffff;
}

/* el-table内的span添加hover效果 */
:deep(.el-table__body-wrapper .el-table__cell span) {
  cursor: help;
  padding: 2px 4px;
  border-radius: 3px;
  transition: background-color 0.2s;
}

:deep(.el-table__body-wrapper .el-table__cell span:hover) {
  background-color: rgba(64, 158, 255, 0.1);
}
</style>


<style scoped lang="scss">
.budget-container {
  min-height: 100vh;
  background: #f0f2f5;
}

.budget-header {
  background: #fff;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  padding: 0 32px;
  .header-content {
    display: flex;
    justify-content: space-between;
    align-items: center;
    gap: 16px;
    height: 100%;
  }
  h1 {
    display: flex;
    align-items: center;
    gap: 8px;
    margin: 0;
    font-size: 20px;
    color: #1f2d3d;
  }
  .header-actions {
    display: flex;
    gap: 8px;
  }
}

.budget-main {
  padding: 24px;
}

.search-card {
  margin-bottom: 20px;
  :deep(.el-card__body) {
    padding: 20px;
  }
}

.search-form {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  align-items: center;
}

.stats-row {
  margin-bottom: 20px;
  .stat-card {
    cursor: pointer;
    transition: transform 0.3s;
    &:hover {
      transform: translateY(-4px);
    }
    :deep(.el-card__body) {
      padding: 20px;
    }
  }
}

.stat-content {
  display: flex;
  align-items: center;
  gap: 12px;
}

.stat-icon {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  display: flex;
  justify-content: center;
  align-items: center;
  font-size: 20px;
  &.total {
    background: rgba(64, 158, 255, 0.15);
    color: #409eff;
  }
  &.approved {
    background: rgba(103, 194, 58, 0.15);
    color: #67c23a;
  }
  &.pending {
    background: rgba(230, 162, 60, 0.15);
    color: #e6a23c;
  }
  &.amount {
    background: rgba(224, 78, 131, 0.15);
    color: #f56c6c;
  }
}

.stat-info {
  .stat-value {
    font-size: 20px;
    font-weight: 600;
    color: #1f2d3d;
  }
  .stat-label {
    color: #6b7684;
  }
}

.table-card {
  :deep(.el-card__body) {
    padding: 24px;
  }
  .table-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 16px;
    h3 {
      margin: 0;
      color: #1f2d3d;
      font-size: 20px;
      font-weight: 600;
    }
    .table-footnote {
      display: flex;
      align-items: center;
      gap: 6px;
      color: #f56c6c;
      font-size: 14px;
      .footnote-icon {
        font-size: 16px;
      }
    }
  }
}

.table-foot {
  margin-top: 12px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  font-size: 14px;
  color: #4b5563;
}

.cell-content {
  min-height: 48px;
  display: flex;
  flex-direction: column;
  justify-content: center;
  align-items: flex-start;
  color: #1f2d3d;
}

.cell-value {
  font-size: 14px;
}

.cell-formula {
  color: #f56c6c;
  font-size: 12px;
  margin-top: 4px;
  display: flex;
  align-items: center;
  gap: 4px;
}

.is-formula {
  background: rgba(245, 108, 108, 0.08);
}

.formula-icon {
  font-size: 14px;
}

.pagination-container {
  margin-top: 18px;
  display: flex;
  justify-content: flex-end;
}

/* 右侧 el-table 样式调整 */
.right-panel {
  :deep(.el-table) {
    font-size: 12px;
    
    .el-table__header-wrapper {
      th {
        background-color: #B7DEE8 !important;
        color: #333333 !important;
        border: 1px solid #d0d0d0 !important;
      }
    }
    
    .el-table__body-wrapper {
      td {
        border: 1px solid #d0d0d0;
      }
    }
    
    /* 鼠标悬停行效果 */
    .el-table__body tr:hover > td {
      background-color: #f5f5f5 !important;
    }
    
    /* 调整表头行高 */
    .el-table__header th {
      padding: 6px 4px;
      line-height: 1.3;
    }
    
    /* 表头单元格样式 - 允许换行 */
    .el-table__header .el-table__cell .cell {
      white-space: normal !important;
      word-break: break-word !important;
      word-wrap: break-word !important;
      line-height: 1.4 !important;
      padding: 4px 8px !important;
    }
    
    /* 表头单元格内容 */
    .el-table__header .el-table__cell {
      padding: 4px 8px !important;
      vertical-align: middle !important;
    }
  }
  
  .table-container {
    height: 100%;
    
    :deep(.el-table) {
      height: 100% !important;
    }
  }
}

/* 版本选择相关样式 */
.version-option {
  display: flex;
  justify-content: space-between;
  align-items: center;
  width: 100%;
}

.version-label {
  font-weight: 600;
  color: #333;
  flex-shrink: 0;
}

.version-remark {
  font-size: 12px;
  color: #999;
  margin-left: 10px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  flex: 1;
  text-align: right;
}

.version-info-icon {
  margin-left: 6px;
  cursor: pointer;
  font-size: 14px;
  transition: transform 0.2s;
}

.version-info-icon:hover {
  transform: scale(1.2);
}

/* 版本详情对话框内容样式 */
.version-detail-content {
  padding: 10px 0;
}

/* 自定义下拉选项样式 */
:deep(.el-select-dropdown__item) {
  height: auto;
  padding: 8px 12px;
  line-height: 1.5;
}

/* 自定义下拉菜单类 */
:deep(.version-select-dropdown) {
  .el-select-dropdown__item {
    height: auto;
    padding: 10px 12px;
  }
}

/* Tooltip 样式优化 */
:deep(.el-tooltip__popper) {
  max-width: 400px;
  line-height: 1.6;
}

:deep(.el-tooltip__popper.is-light) {
  border: 1px solid #e4e7ed;
  box-shadow: 0 2px 12px 0 rgba(0, 0, 0, 0.1);
}

@media screen and (max-width: 768px) {
  .budget-header {
    padding: 0 16px;
    .header-content {
      flex-direction: column;
      align-items: flex-start;
    }
  }
  .budget-main {
    padding: 16px;
  }
  .search-form {
    flex-direction: column;
    align-items: stretch;
  }
  .stats-row {
    .stat-card {
      margin-bottom: 12px;
    }
  }
}

/* 导入弹窗样式 */
.import-dialog {
  border-radius: 8px;
}

.import-content {
  padding: 10px 0;
}

.import-form {
  margin-bottom: 20px;
}

.form-section {
  background: #f8f9fa;
  padding: 20px;
  border-radius: 6px;
  margin-bottom: 15px;
}

.section-title {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 15px;
  padding-bottom: 8px;
  border-bottom: 2px solid #409EFF;
}

.field-tip {
  margin-left: 10px;
  color: #909399;
  font-size: 12px;
}

.file-item .el-upload {
  display: inline-block;
}

.file-tip {
  margin-top: 8px;
  color: #909399;
  font-size: 12px;
  display: flex;
  align-items: center;
}

.file-tip i {
  margin-right: 4px;
}

.import-note {
  background: #ecf5ff;
  border: 1px solid #d9ecff;
  padding: 12px 15px;
  border-radius: 4px;
  color: #409EFF;
  font-size: 13px;
  display: flex;
  align-items: center;
  margin-top: 15px;
}

.import-note i {
  margin-right: 8px;
  font-size: 16px;
}

/* MD文档显示样式 */
.md-result-content {
  max-height: 70vh;
  overflow-y: auto;
}

.md-preview {
  padding: 20px;
  background: #fff;
  border-radius: 4px;
  line-height: 1.8;
  font-size: 14px;
}

.md-preview h1 {
  font-size: 28px;
  font-weight: bold;
  margin: 20px 0 15px 0;
  color: #333;
  border-bottom: 2px solid #409EFF;
  padding-bottom: 10px;
}

.md-preview h2 {
  font-size: 22px;
  font-weight: bold;
  margin: 18px 0 12px 0;
  color: #409EFF;
}

.md-preview h3 {
  font-size: 18px;
  font-weight: bold;
  margin: 15px 0 10px 0;
  color: #606266;
}

.md-preview table {
  width: 100%;
  border-collapse: collapse;
  margin: 15px 0;
}

.md-preview table th {
  background: #409EFF;
  color: white;
  padding: 10px;
  text-align: left;
  border: 1px solid #ddd;
}

.md-preview table td {
  padding: 8px 10px;
  border: 1px solid #ddd;
}

.md-preview table tr:nth-child(even) {
  background: #f9f9f9;
}

.md-preview pre {
  background: #f5f5f5;
  padding: 15px;
  border-radius: 4px;
  overflow-x: auto;
  margin: 15px 0;
  border-left: 4px solid #409EFF;
}

.md-preview code {
  background: #f5f5f5;
  padding: 2px 6px;
  border-radius: 3px;
  font-family: 'Courier New', monospace;
  font-size: 13px;
  color: #e96900;
}

.md-preview pre code {
  background: transparent;
  padding: 0;
  color: #333;
}

.md-preview ul, .md-preview ol {
  margin: 10px 0;
  padding-left: 25px;
}

.md-preview li {
  margin: 5px 0;
}

.md-preview strong {
  font-weight: bold;
  color: #303133;
}

.md-preview em {
  font-style: italic;
  color: #606266;
}

.md-preview hr {
  border: none;
  border-top: 2px solid #eee;
  margin: 20px 0;
}
</style>
