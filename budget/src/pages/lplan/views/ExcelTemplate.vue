<template>
  <div class="excel-template-page">
    <div class="page-header">
      <h2>Excel 导入模板 / 导出</h2>
      <p class="desc">上传 Excel 作为模板（仅传文件流至 POI 后端），存储到数据库；导出时选择文件 ID 即可下载。</p>
    </div>

    <div class="toolbar">
      <div class="section">
        <span class="label">导入模板：</span>
        <FeishuUploadGate label="选择 Excel 文件">
          <el-upload
            ref="uploadRef"
            :auto-upload="false"
            :limit="1"
            accept=".xlsx,.xls"
            :on-change="handleFileChange"
            :show-file-list="true">
            <el-button type="primary" :icon="Upload">选择 Excel 文件</el-button>
          </el-upload>
        </FeishuUploadGate>
      </div>
    </div>

    <div class="info" v-if="uploadSuccess">
      <el-alert type="success" :closable="true" @close="uploadSuccess = false">
        <template #title>已上传并存入数据库</template>
        <div>文件 ID：{{ templateFileId }}，文件名：{{ templateFileName }}</div>
      </el-alert>
    </div>
    <div class="error" v-if="uploadError">
      <el-alert type="error" :closable="true" @close="uploadError = ''">
        <template #title>上传失败</template>
        {{ uploadError }}
      </el-alert>
    </div>

    <div class="section-block">
      <div class="section-title">
        <span>已存储的文件（数据库）</span>
        <div class="section-actions">
          <span class="label">导出数据年份：</span>
          <el-input-number v-model="exportYear" :min="2020" :max="2030" size="small" style="width: 100px;" />
          <el-button type="primary" link :icon="Refresh" @click="loadFileList" :loading="listLoading">刷新</el-button>
        </div>
      </div>
      <el-table :data="fileList" v-loading="listLoading" border stripe max-height="400">
        <el-table-column prop="id" label="文件 ID" width="100" align="center" />
        <el-table-column prop="file_name" label="文件名" min-width="200" show-overflow-tooltip />
        <el-table-column prop="upload_time" label="上传时间" width="180" align="center" />
        <el-table-column label="操作" width="260" align="center" fixed="right">
          <template #default="{ row }">
            <el-button type="primary" size="small" :icon="Download" :loading="exportLoadingId === row.id" @click="handleExport(row.id)">
              导出原样
            </el-button>
            <el-button type="success" size="small" :icon="Download" :loading="exportWithSheetsLoadingId === row.id" @click="handleExportWithSheets(row.id)">
              导出（含光学/PCBA/BOM）
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="fileList.length === 0 && !listLoading" class="empty-tip">暂无已存储的文件，请先上传模板。</div>
    </div>
  </div>
</template>

<script setup>
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Upload, Download, Refresh } from '@element-plus/icons-vue'
import { uploadExcelTemplate, downloadExcelTemplate, downloadExcelTemplateWithSheets, getExcelFileList } from '../api/poi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

const templateFileId = ref(null)
const templateFileName = ref('')
const uploadSuccess = ref(false)
const uploadError = ref('')
const fileList = ref([])
const listLoading = ref(false)
const exportLoadingId = ref(null)
const exportWithSheetsLoadingId = ref(null)
const exportYear = ref(new Date().getFullYear())

const loadFileList = async () => {
  listLoading.value = true
  try {
    const list = await getExcelFileList()
    fileList.value = Array.isArray(list) ? list : []
  } catch (e) {
    ElMessage.error('获取文件列表失败：' + (e?.message || String(e)))
    fileList.value = []
  } finally {
    listLoading.value = false
  }
}

const handleFileChange = async (uploadFile) => {
  const file = uploadFile?.raw
  if (!file) return
  uploadError.value = ''
  uploadSuccess.value = false

  try {
    const res = await uploadExcelTemplate(file)
    templateFileId.value = res.file_id
    templateFileName.value = res.file_name || file.name
    uploadSuccess.value = true
    ElMessage.success('已上传并存入数据库')
    await loadFileList()
  } catch (e) {
    uploadError.value = e?.message || e?.response?.data?.message || String(e)
    ElMessage.error('上传失败：' + uploadError.value)
  }
}

const handleExport = async (fileId) => {
  if (fileId == null) return
  exportLoadingId.value = fileId
  try {
    await downloadExcelTemplate(fileId)
    ElMessage.success('导出成功')
  } catch (e) {
    ElMessage.error('导出失败：' + (e?.message || String(e)))
  } finally {
    exportLoadingId.value = null
  }
}

const handleExportWithSheets = async (fileId) => {
  if (fileId == null) return
  exportWithSheetsLoadingId.value = fileId
  try {
    await downloadExcelTemplateWithSheets(fileId, exportYear.value)
    ElMessage.success('导出成功（已追加光学、PCBA、项目BOM 三个 sheet）')
  } catch (e) {
    ElMessage.error('导出失败：' + (e?.message || String(e)))
  } finally {
    exportWithSheetsLoadingId.value = null
  }
}

onMounted(() => {
  loadFileList()
})
</script>

<style scoped>
.excel-template-page {
  padding: 24px;
  max-width: 900px;
  margin: 0 auto;
}
.page-header {
  margin-bottom: 24px;
}
.page-header h2 {
  margin: 0 0 8px 0;
  font-size: 20px;
}
.page-header .desc {
  margin: 0;
  color: #666;
  font-size: 14px;
}
.toolbar {
  margin-bottom: 16px;
}
.toolbar .section {
  display: flex;
  align-items: center;
  gap: 8px;
}
.toolbar .label {
  font-weight: 500;
}
.info,
.error {
  margin-bottom: 16px;
}
.section-block {
  margin-top: 24px;
}
.section-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
  font-weight: 600;
}
.section-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.section-actions .label {
  font-weight: normal;
  color: #666;
}
.empty-tip {
  padding: 16px;
  color: #999;
  text-align: center;
}
</style>
