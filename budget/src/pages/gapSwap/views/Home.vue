<template>
  <div class="gap-swap-page">
    <el-card class="panel">
      <template #header>
        <div class="panel-header">
          <span>产出GAP / 模块产出 行对调</span>
        </div>
      </template>

      <FeishuUploadGate label="选择 Excel 文件" block>
      <el-upload
        ref="uploadRef"
        :auto-upload="false"
        :show-file-list="true"
        :limit="1"
        accept=".xlsx,.xls"
        :on-change="handleFileChange"
        :on-exceed="handleExceed"
        class="upload-block"
      >
        <el-button type="primary">选择 Excel 文件</el-button>
        <template #tip>
          <div class="upload-tip">
            读取第 J 列，每次找到 "=产出GAP" 后向下查找 "=模块产出"，找到即对调两行的值并自动下载。
          </div>
        </template>
      </el-upload>
      </FeishuUploadGate>

      <div class="actions">
        <el-button type="success" :loading="processing" :disabled="!selectedFile" @click="processFile">
          {{ processing ? '处理中...' : '开始处理并下载' }}
        </el-button>
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import axios from 'axios'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

const uploadRef = ref(null)
const selectedFile = ref(null)
const processing = ref(false)

const handleFileChange = (file) => {
  selectedFile.value = file.raw
}

const handleExceed = () => {
  ElMessage.warning('一次只能选择一个文件')
}

const processFile = async () => {
  if (!selectedFile.value) {
    ElMessage.warning('请先选择文件')
    return
  }

  processing.value = true
  try {
    const formData = new FormData()
    formData.append('file', selectedFile.value)

    const response = await axios.post('/poi-api/gapSwap/process-download', formData, {
      responseType: 'blob',
      timeout: 120000
    })

    const disposition = response.headers['content-disposition'] || ''
    const match = disposition.match(/filename\*=UTF-8''([^;]+)|filename="([^"]+)"/i)
    let fileName = `${selectedFile.value.name.replace(/\.(xlsx|xls)$/i, '')}_已处理.xlsx`
    if (match) {
      fileName = decodeURIComponent((match[1] || match[2] || fileName).trim())
    }

    const blob = new Blob([response.data])
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.setAttribute('download', fileName)
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)

    const swapCount = response.headers['x-swap-count']
    if (swapCount !== undefined) {
      ElMessage.success(`处理完成，已自动下载（共对调 ${swapCount} 处）`)
    } else {
      ElMessage.success('处理完成，已自动下载')
    }
    selectedFile.value = null
    if (uploadRef.value) {
      uploadRef.value.clearFiles()
    }
  } catch (error) {
    console.error('处理失败:', error)
    ElMessage.error(`处理失败：${error.message || '未知错误'}`)
  } finally {
    processing.value = false
  }
}
</script>

<style scoped>
.gap-swap-page {
  min-height: 100vh;
  background: #f5f7fa;
  padding: 24px;
}

.panel {
  max-width: 720px;
  margin: 0 auto;
}

.panel-header {
  font-size: 18px;
  font-weight: 600;
}

.upload-block {
  margin-top: 8px;
}

.upload-tip {
  color: #606266;
}

.actions {
  margin-top: 20px;
}
</style>
