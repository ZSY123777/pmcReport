<template>
  <div class="bomcalc-container">
    <!-- 数据报表区域 -->
    <div class="table-section">
      <!-- 筛选栏 -->
      <div class="filter-bar">
        <div class="filter-item">
          <span class="filter-label">E列筛选：</span>
          <el-input
            v-model="tempFilters.E"
            type="textarea"
            :rows="2"
            placeholder="每行一个筛选条件，支持多选"
            size="small"
            clearable
            style="width: 200px;">
          </el-input>
        </div>
        <div class="filter-item">
          <span class="filter-label">F列筛选：</span>
          <el-input
            v-model="tempFilters.F"
            type="textarea"
            :rows="2"
            placeholder="每行一个筛选条件，支持多选"
            size="small"
            clearable
            style="width: 200px;">
          </el-input>
        </div>
        <div class="filter-item">
          <span class="filter-label">O列筛选：</span>
          <el-input
            v-model="tempFilters.O"
            type="textarea"
            :rows="2"
            placeholder="每行一个筛选条件，支持多选"
            size="small"
            clearable
            style="width: 200px;">
          </el-input>
        </div>
        <div class="filter-item">
          <span class="filter-label">Q列筛选：</span>
          <el-input
            v-model="tempFilters.Q"
            type="textarea"
            :rows="2"
            placeholder="每行一个筛选条件，支持多选"
            size="small"
            clearable
            style="width: 200px;">
          </el-input>
        </div>
        <div class="filter-item">
          <el-button type="warning" size="small" @click="applyFilter">
            筛选
          </el-button>
          <el-button type="info" size="small" @click="resetFilter">
            重置
          </el-button>
        </div>
        <div class="filter-actions">
          <el-button type="success" size="small" @click="openImportDialog">
            <el-icon><Upload /></el-icon>
            导入Excel
          </el-button>
          <el-tooltip 
            content="下载处理后的Excel文件（包含Q列大替代组）" 
            placement="bottom"
            :disabled="!currentFileId">
            <span>
              <el-button 
                type="primary" 
                size="small" 
                :disabled="!currentFileId"
                @click="downloadFile">
                <el-icon><Download /></el-icon>
                下载结果
              </el-button>
            </span>
          </el-tooltip>

        </div>
      </div>

      <!-- 数据表格 -->
      <div class="table-container">
        <el-table
          :data="filteredTableData"
          border
          stripe
          height="calc(100vh - 180px)"
          :cell-style="{ padding: '1px 6px', fontSize: '11px', color: '#000000' }"
          :header-cell-style="{ padding: '4px 8px', fontSize: '11px' }"
          style="width: 100%;">
          <el-table-column type="index" label="序号" width="60" align="center" />
          <el-table-column prop="E" label="E列" width="150" align="center" show-overflow-tooltip />
          <el-table-column prop="F" label="F列" width="150" align="center" show-overflow-tooltip />
          <el-table-column prop="O" label="O列" width="150" align="center" show-overflow-tooltip />
          <el-table-column prop="Q" label="Q列" width="150" align="center" show-overflow-tooltip />
        </el-table>
      </div>
    </div>

    <!-- 导入对话框 -->
    <el-dialog
      v-model="importDialogVisible"
      title="导入Excel文件"
      width="500px"
      :close-on-click-modal="false">
      <FeishuUploadGate label="导入 Excel" block>
      <el-upload
        ref="uploadRef"
        :auto-upload="false"
        :on-change="handleFileChange"
        :limit="1"
        accept=".xlsx,.xls"
        drag>
        <el-icon class="el-icon--upload"><upload-filled /></el-icon>
        <div class="el-upload__text">
          将文件拖到此处，或<em>点击上传</em>
        </div>
        <template #tip>
          <div class="el-upload__tip">
            只能上传 Excel 文件（.xlsx, .xls），且文件大小不超过 50MB
          </div>
        </template>
      </el-upload>
      </FeishuUploadGate>
      
      <template #footer>
        <span class="dialog-footer">
          <el-button @click="importDialogVisible = false">取消</el-button>
          <el-button type="primary" @click="handleImport" :loading="isUploading">
            {{ isUploading ? '处理中...' : '确定导入' }}
          </el-button>
        </span>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import { ref, reactive, computed } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Upload, Download, UploadFilled } from '@element-plus/icons-vue'
import { calculateBomCalc, downloadBomCalcFile } from '../api/poi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'BomCalcHome',
  components: {
    Upload,
    Download,
    UploadFilled,
    FeishuUploadGate
  },
  setup() {
    const importDialogVisible = ref(false)
    const isUploading = ref(false)
    const currentFileId = ref(null)
    const uploadRef = ref(null)
    const selectedFile = ref(null)
    const tableData = ref([]) // 存储表格数据
    const filters = reactive({
      E: '',
      F: '',
      O: '',
      Q: ''
    })
    // 临时筛选条件（用于输入，不自动触发筛选）
    const tempFilters = reactive({
      E: '',
      F: '',
      O: '',
      Q: ''
    })

    // 筛选后的数据（支持多行筛选条件，每行一个条件，匹配任意一行即可）
    const filteredTableData = computed(() => {
      if (!tableData.value || tableData.value.length === 0) {
        return []
      }

      return tableData.value.filter(row => {
        // E列筛选：支持多行，每行一个条件，匹配任意一行即可
        let matchE = true
        if (filters.E && filters.E.trim()) {
          const conditions = filters.E.split('\n').map(c => c.trim()).filter(c => c)
          if (conditions.length > 0) {
            matchE = conditions.some(condition => 
              row.E && row.E.toString().includes(condition)
            )
          }
        }

        // F列筛选
        let matchF = true
        if (filters.F && filters.F.trim()) {
          const conditions = filters.F.split('\n').map(c => c.trim()).filter(c => c)
          if (conditions.length > 0) {
            matchF = conditions.some(condition => 
              row.F && row.F.toString().includes(condition)
            )
          }
        }

        // O列筛选
        let matchO = true
        if (filters.O && filters.O.trim()) {
          const conditions = filters.O.split('\n').map(c => c.trim()).filter(c => c)
          if (conditions.length > 0) {
            matchO = conditions.some(condition => 
              row.O && row.O.toString().includes(condition)
            )
          }
        }

        // Q列筛选：精确匹配（等于匹配）
        let matchQ = true
        if (filters.Q && filters.Q.trim()) {
          const conditions = filters.Q.split('\n').map(c => c.trim()).filter(c => c)
          if (conditions.length > 0) {
            matchQ = conditions.some(condition => 
              row.Q && row.Q.toString() === condition
            )
          }
        }
        
        return matchE && matchF && matchO && matchQ
      })
    })

    // 应用筛选
    const applyFilter = () => {
      filters.E = tempFilters.E
      filters.F = tempFilters.F
      filters.O = tempFilters.O
      filters.Q = tempFilters.Q
      ElMessage.success('筛选已应用')
    }

    // 重置筛选
    const resetFilter = () => {
      tempFilters.E = ''
      tempFilters.F = ''
      tempFilters.O = ''
      tempFilters.Q = ''
      filters.E = ''
      filters.F = ''
      filters.O = ''
      filters.Q = ''
      ElMessage.success('筛选已重置')
    }

    const openImportDialog = () => {
      importDialogVisible.value = true
      selectedFile.value = null
      if (uploadRef.value) {
        uploadRef.value.clearFiles()
      }
    }

    const handleFileChange = (file) => {
      selectedFile.value = file.raw
    }

    const handleImport = async () => {
      if (!selectedFile.value) {
        ElMessage.warning('请先选择要导入的Excel文件')
        return
      }

      isUploading.value = true
      try {
        const response = await calculateBomCalc(selectedFile.value)
        
        if (response.code === 200) {
          currentFileId.value = response.data?.file_id
          
          // 获取表格数据
          if (response.data?.table_data && Array.isArray(response.data.table_data)) {
            tableData.value = response.data.table_data
            ElMessage.success(`导入并计算成功！共 ${tableData.value.length} 条数据`)
          } else {
            tableData.value = []
            ElMessage.success(response.msg || '导入并计算成功！')
          }
          
          // 重置筛选条件
          resetFilter()
          
          importDialogVisible.value = false
        } else {
          ElMessage.error(response.msg || '导入失败')
        }
      } catch (error) {
        console.error('导入失败:', error)
        ElMessage.error('导入失败: ' + (error.response?.data?.msg || error.message || '未知错误'))
      } finally {
        isUploading.value = false
      }
    }

    const downloadFile = async () => {
      if (!currentFileId.value) {
        ElMessage.warning('没有可下载的文件')
        return
      }

      try {
        await downloadBomCalcFile(currentFileId.value)
        ElMessage.success('文件下载成功')
      } catch (error) {
        console.error('下载失败:', error)
        ElMessage.error('下载失败: ' + (error.message || '未知错误'))
      }
    }

    return {
      importDialogVisible,
      isUploading,
      currentFileId,
      uploadRef,
      selectedFile,
      tableData,
      filters,
      tempFilters,
      filteredTableData,
      openImportDialog,
      handleFileChange,
      handleImport,
      downloadFile,
      applyFilter,
      resetFilter
    }
  }
}
</script>

<style scoped>
.bomcalc-container {
  width: 100%;
  min-height: 100vh;
  background-color: #f5f5f5;
  padding: 5px;
}


.info-section {
  background: white;
  padding: 5px;
  border-radius: 4px;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.1);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.table-section {
  background: white;
  padding: 5px;
  border-radius: 4px;
  box-shadow: 0 2px 4px rgba(0, 0, 0, 0.1);
  margin-top: 5px;
}

.filter-bar {
  display: flex;
  gap: 16px;
  margin-bottom: 10px;
  padding: 10px;
  background: #f8f9fa;
  border-radius: 4px;
  flex-wrap: wrap;
}

.filter-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.filter-label {
  font-size: 13px;
  font-weight: 500;
  color: #333;
  white-space: nowrap;
  padding-top: 4px;
}

.filter-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
  flex-shrink: 0;
}

.table-container {
  margin-top: 10px;
}

/* 表格单元格padding为0，尽可能展示更多数据 */
:deep(.el-table td) {
  padding: 0px !important;
}

:deep(.el-table th) {
  padding: 0px !important;
}

:deep(.el-table .cell) {
  padding: 0px 8px !important;
  line-height: 1.2;
}

:deep(.el-table__body-wrapper) {
  max-height: calc(100vh - 180px);
}
</style>

