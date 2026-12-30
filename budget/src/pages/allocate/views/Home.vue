<template>
  <div class="allocate-container">
    <div class="allocate-inner">
      <header class="page-header">
        <h1 class="page-title">Allocate · 瓶颈删除 T 周</h1>
        <p class="page-subtitle">
          「上传模板」仅将 Excel 保存为全员公共模板；「导入瓶颈 Excel」在指定工作表范围内执行删 T 列与公式处理并下载结果。
        </p>
      </header>

      <div class="toolbar-actions">
        <el-button
          type="primary"
          size="large"
          :loading="templateDownloading"
          @click="handleDownloadTemplate">
          下载模板
        </el-button>
        <el-button size="large" @click="openTemplateUploadDialog">
          上传模板
        </el-button>
        <el-button class="import-btn" type="warning" size="large" @click="openImportDialog">
          导入瓶颈 Excel
        </el-button>
      </div>
      <p v-if="serverTemplateMeta.hasTemplate" class="template-persist-note">
        全员公共模板（数据库）：<strong>{{ serverTemplateMeta.fileName }}</strong>
        <span v-if="serverTemplateMeta.uploadTime"> · 更新时间 {{ serverTemplateMeta.uploadTime }}</span>
        · 所有人「下载模板」均得到此文件。
      </p>
      <p v-else class="template-persist-note template-persist-note--muted">
        服务器上尚无公共模板；「下载模板」将获取系统内置空白说明表。请在「上传模板」中选择 Excel，保存后全员即可下载同一文件。
      </p>

      <!-- 仅上传公共模板：不处理、不选工作表 -->
      <el-dialog
        v-model="templateDialogVisible"
        title="上传公共模板"
        width="580px"
        :close-on-click-modal="false"
        @closed="onTemplateDialogClosed">
        <div class="allocate-rules-box">
          <div class="allocate-rules-title">填表与处理规则（与后端脚本一致）</div>
          <ul class="allocate-rules-list">
            <li>
              本窗口<strong>只保存模板</strong>到服务器，供全员「下载模板」使用；<strong>不会</strong>对文件执行删 T、改公式或任何计算。
            </li>
            <li>
              <strong>T 列（删 T 周）</strong>：导入处理时会删除 Excel 的 <strong>T 整列</strong>（整列左移后，原 U 列成为新的 T 列），并会按工作簿更新跨表公式。请按公司瓶颈表结构，从 <strong>T 列</strong>起对齐填写。
            </li>
            <li>
              <strong>行范围</strong>：表头区为 Excel <strong>第 1～8 行</strong>（其中 <strong>第 8 行</strong>为表头行）；数据区从 <strong>第 9 行</strong>起填写。脚本对单表进行复制 / 巡检等主动处理的行范围为 <strong>第 1～2001 行</strong>（含表头与数据上界），超出部分可能不被部分步骤处理。
            </li>
          </ul>
        </div>

        <FeishuUploadGate label="上传模板" block>
        <el-upload
          ref="templateUploadRef"
          :auto-upload="false"
          :disabled="savingServerTemplate"
          :on-change="handleTemplateFileChange"
          :on-remove="handleTemplateFileRemove"
          :limit="1"
          accept=".xlsx,.xls"
          drag>
          <div class="el-upload__text">
            将模板拖到此处，或<em>点击选择</em>
          </div>
          <template #tip>
            <div class="el-upload__tip">
              仅支持 .xlsx / .xls。选择文件后将<strong>立即上传并覆盖</strong>服务器上的全员公共模板。
            </div>
          </template>
        </el-upload>
        </FeishuUploadGate>

        <div v-if="templateSelectedName" class="selected-file-row">
          <div class="selected-file-label">已选择：</div>
          <a :href="templatePreviewUrl" target="_blank" rel="noopener noreferrer" class="selected-file-name">
            {{ templateSelectedName }}
          </a>
        </div>

        <template #footer>
          <span class="dialog-footer">
            <el-button type="primary" @click="templateDialogVisible = false">关闭</el-button>
          </span>
        </template>
      </el-dialog>

      <!-- 导入并处理：工作表范围 + 异步任务 -->
      <el-dialog
        v-model="importDialogVisible"
        title="导入瓶颈 Excel 并处理"
        width="520px"
        :close-on-click-modal="false"
        @closed="onImportDialogClosed">
        <div class="sheet-index-row">
          <span class="sheet-index-label">工作表范围</span>
          <el-input-number
            v-model="sheetStart"
            :min="1"
            :step="1"
            :disabled="isUploading"
            controls-position="right"
            class="sheet-index-input" />
          <span>到</span>
          <el-input-number
            v-model="sheetEnd"
            :min="1"
            :step="1"
            :disabled="isUploading"
            controls-position="right"
            class="sheet-index-input" />
          <span class="sheet-index-hint">序号从 1 开始、包含首尾；例如 1～5 表示第 1 到第 5 个 sheet，超出工作簿页数的部分自动忽略。仅这些 sheet 会执行删 T 列；删列时 POI 仍会遍历整本工作簿更新跨表公式，多 sheet 或大表时可能较慢。</span>
        </div>

        <div v-if="isUploading" class="job-progress-block">
          <el-progress :percentage="Math.min(100, jobPercent)" :stroke-width="16" />
          <div class="job-stage mono">{{ jobStage }}</div>
        </div>

        <FeishuUploadGate label="上传 Excel" block>
        <el-upload
          ref="importUploadRef"
          :auto-upload="false"
          :disabled="isUploading"
          :on-change="handleImportFileChange"
          :on-remove="handleImportFileRemove"
          :limit="1"
          accept=".xlsx,.xls"
          drag>
          <div class="el-upload__text">
            将文件拖到此处，或<em>点击上传</em>
          </div>
          <template #tip>
            <div class="el-upload__tip">选择要处理的瓶颈 Excel，设置好上方工作表范围后点击「开始处理」。</div>
          </template>
        </el-upload>
        </FeishuUploadGate>

        <div v-if="importSelectedName" class="selected-file-row">
          <div class="selected-file-label">已选择：</div>
          <a :href="importPreviewUrl" target="_blank" rel="noopener noreferrer" class="selected-file-name">
            {{ importSelectedName }}
          </a>
        </div>

        <template #footer>
          <span class="dialog-footer">
            <el-button @click="importDialogVisible = false">取消</el-button>
            <el-button type="primary" @click="handleImport" :loading="isUploading">
              {{ isUploading ? '处理中…' : '开始处理' }}
            </el-button>
          </span>
        </template>
      </el-dialog>
    </div>
  </div>
</template>

<script>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  startTuvFormulaAsync,
  getTuvFormulaJobStatus,
  downloadTuvFormulaFile,
  downloadAllocateTemplate,
  uploadAllocateSharedTemplate,
  getAllocateSharedTemplateInfo
} from '../api/poi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'AllocateHome',
  components: { FeishuUploadGate },
  setup() {
    const templateDialogVisible = ref(false)
    const importDialogVisible = ref(false)

    const isUploading = ref(false)
    const templateDownloading = ref(false)
    const sheetStart = ref(1)
    const sheetEnd = ref(1)
    const jobPercent = ref(0)
    const jobStage = ref('')
    const currentFileId = ref(null)

    const templateUploadRef = ref(null)
    const importUploadRef = ref(null)
    const importSelectedFile = ref(null)
    const importPreviewUrl = ref(null)
    const templatePreviewUrl = ref(null)
    const templateSelectedName = ref('')

    const savingServerTemplate = ref(false)
    const serverTemplateMeta = ref({
      hasTemplate: false,
      fileName: '',
      uploadTime: ''
    })

    const revokeUrl = (urlRef) => {
      if (urlRef.value) {
        URL.revokeObjectURL(urlRef.value)
        urlRef.value = null
      }
    }

    onBeforeUnmount(() => {
      revokeUrl(importPreviewUrl)
      revokeUrl(templatePreviewUrl)
    })

    const importSelectedName = computed(() => {
      return importSelectedFile.value && importSelectedFile.value.name ? importSelectedFile.value.name : ''
    })

    const refreshServerTemplateMeta = async () => {
      try {
        const res = await getAllocateSharedTemplateInfo()
        if (res && res.code === 200 && res.data) {
          const d = res.data
          serverTemplateMeta.value = {
            hasTemplate: !!d.hasTemplate,
            fileName: d.fileName || d.file_name || '',
            uploadTime: d.uploadTime || d.upload_time || ''
          }
        }
      } catch (e) {
        console.warn('拉取公共模板信息失败:', e)
      }
    }

    onMounted(() => {
      refreshServerTemplateMeta()
    })

    const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

    const resetImportForm = () => {
      importSelectedFile.value = null
      sheetStart.value = 1
      sheetEnd.value = 1
      jobPercent.value = 0
      jobStage.value = ''
      revokeUrl(importPreviewUrl)
      if (importUploadRef.value) {
        importUploadRef.value.clearFiles()
      }
    }

    const resetTemplateForm = () => {
      templateSelectedName.value = ''
      revokeUrl(templatePreviewUrl)
      if (templateUploadRef.value) {
        templateUploadRef.value.clearFiles()
      }
    }

    const openImportDialog = () => {
      resetImportForm()
      importDialogVisible.value = true
    }

    const openTemplateUploadDialog = () => {
      resetTemplateForm()
      templateDialogVisible.value = true
    }

    const onImportDialogClosed = () => {
      resetImportForm()
    }

    const onTemplateDialogClosed = () => {
      resetTemplateForm()
    }

    const handleDownloadTemplate = async () => {
      templateDownloading.value = true
      try {
        await downloadAllocateTemplate()
        ElMessage.success('模板已开始下载')
      } catch (error) {
        console.error('下载模板失败:', error)
        ElMessage.error('下载模板失败：' + (error.response?.data?.message || error.message || '请检查网络或 poi 服务'))
      } finally {
        templateDownloading.value = false
      }
    }

    const handleTemplateFileChange = (file) => {
      if (!file.raw) return
      templateSelectedName.value = file.raw.name || ''
      revokeUrl(templatePreviewUrl)
      templatePreviewUrl.value = URL.createObjectURL(file.raw)

      savingServerTemplate.value = true
      uploadAllocateSharedTemplate(file.raw)
        .then((res) => {
          if (res && res.code === 200) {
            ElMessage.success(res.message || '已保存为全员公共模板')
            refreshServerTemplateMeta()
          } else {
            ElMessage.error((res && (res.message || res.msg)) || '保存失败')
          }
        })
        .catch((e) => {
          console.error('保存公共模板失败:', e)
          ElMessage.error(
            '保存公共模板失败：' + (e.response?.data?.message || e.response?.data?.msg || e.message || '网络错误')
          )
        })
        .finally(() => {
          savingServerTemplate.value = false
        })
    }

    const handleTemplateFileRemove = () => {
      templateSelectedName.value = ''
      revokeUrl(templatePreviewUrl)
    }

    const handleImportFileChange = (file) => {
      importSelectedFile.value = file.raw
      revokeUrl(importPreviewUrl)
      importPreviewUrl.value = URL.createObjectURL(file.raw)
    }

    const handleImportFileRemove = () => {
      importSelectedFile.value = null
      revokeUrl(importPreviewUrl)
    }

    const handleImport = async () => {
      if (!importSelectedFile.value) {
        ElMessage.warning('请先选择 Excel 文件')
        return
      }

      isUploading.value = true
      jobPercent.value = 0
      jobStage.value = '正在提交任务…'
      try {
        if (!Number.isInteger(sheetStart.value) || sheetStart.value < 1) {
          ElMessage.warning('起始 sheet 必须是大于等于 1 的整数')
          return
        }
        if (!Number.isInteger(sheetEnd.value) || sheetEnd.value < 1) {
          ElMessage.warning('结束 sheet 必须是大于等于 1 的整数')
          return
        }
        if (sheetEnd.value < sheetStart.value) {
          ElMessage.warning('结束 sheet 不能小于起始 sheet')
          return
        }

        const submitRes = await startTuvFormulaAsync(importSelectedFile.value, sheetStart.value, sheetEnd.value)
        if (submitRes.code !== 200) {
          ElMessage.error(submitRes.message || submitRes.msg || '提交任务失败')
          return
        }
        const jobId = submitRes.data?.job_id
        if (!jobId) {
          ElMessage.error('未返回任务 ID')
          return
        }

        jobStage.value = '任务已排队，等待处理…'
        const maxPolls = 4500
        for (let i = 0; i < maxPolls; i++) {
          const stRes = await getTuvFormulaJobStatus(jobId)
          if (stRes.code !== 200) {
            ElMessage.error(stRes.message || stRes.msg || '查询进度失败')
            return
          }
          const s = stRes.data || {}
          jobPercent.value = typeof s.percent === 'number' ? s.percent : 0
          jobStage.value = s.stage || ''

          if (s.done) {
            if (s.failed) {
              ElMessage.error(s.error || '处理失败')
              return
            }
            currentFileId.value = s.fileId
            ElMessage.success('处理完成，正在下载结果…')
            importDialogVisible.value = false
            await triggerDownloadAfterImport()
            return
          }
          await sleep(400)
        }
        ElMessage.error('等待结果超时，请稍后重试')
      } catch (error) {
        console.error('处理失败:', error)
        ElMessage.error('处理失败: ' + (error.response?.data?.message || error.response?.data?.msg || error.message || '未知错误'))
      } finally {
        isUploading.value = false
        jobPercent.value = 0
        jobStage.value = ''
      }
    }

    const triggerDownloadAfterImport = async () => {
      if (!currentFileId.value) {
        ElMessage.warning('处理成功但未获取到文件 ID，无法自动下载')
        return
      }

      try {
        await downloadTuvFormulaFile(currentFileId.value)
      } catch (error) {
        console.error('下载失败:', error)
        ElMessage.error('自动下载失败: ' + (error.message || '未知错误'))
      }
    }

    return {
      templateDialogVisible,
      importDialogVisible,
      templateDownloading,
      isUploading,
      sheetStart,
      sheetEnd,
      jobPercent,
      jobStage,
      currentFileId,
      templateUploadRef,
      importUploadRef,
      importSelectedName,
      importPreviewUrl,
      templatePreviewUrl,
      templateSelectedName,
      openImportDialog,
      openTemplateUploadDialog,
      onImportDialogClosed,
      onTemplateDialogClosed,
      handleDownloadTemplate,
      handleTemplateFileChange,
      handleTemplateFileRemove,
      handleImportFileChange,
      handleImportFileRemove,
      serverTemplateMeta,
      savingServerTemplate,
      handleImport
    }
  }
}
</script>

<style scoped>
.allocate-container {
  width: 100%;
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f4f8 0%, #f5f5f5 40%);
  padding: 24px 16px 48px;
  box-sizing: border-box;
}

.allocate-inner {
  max-width: 880px;
  margin: 0 auto;
}

.page-header {
  margin-bottom: 20px;
}

.page-title {
  margin: 0 0 8px;
  font-size: 1.5rem;
  font-weight: 700;
  color: #111827;
  letter-spacing: 0.02em;
}

.page-subtitle {
  margin: 0;
  font-size: 14px;
  color: #6b7280;
  line-height: 1.5;
}

.toolbar-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-top: 4px;
}

.template-persist-note {
  margin: 10px 0 0;
  font-size: 13px;
  color: #6b7280;
  line-height: 1.5;
}

.template-persist-note--muted {
  color: #9ca3af;
}

.allocate-rules-box {
  margin-bottom: 16px;
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
}

.allocate-rules-title {
  font-size: 13px;
  font-weight: 700;
  color: #1e293b;
  margin-bottom: 8px;
}

.allocate-rules-list {
  margin: 0;
  padding-left: 1.25rem;
  font-size: 13px;
  color: #475569;
  line-height: 1.65;
}

.allocate-rules-list li + li {
  margin-top: 6px;
}

.import-btn {
  font-weight: 700;
  font-size: 15px;
  letter-spacing: 0.3px;
  padding: 10px 20px;
  border-radius: 8px;
  box-shadow: 0 4px 12px rgba(245, 158, 11, 0.35);
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.selected-file-row {
  margin-top: 12px;
  padding: 10px 12px;
  background: #fffbe6;
  border: 1px solid #ffe58f;
  border-radius: 6px;
  display: flex;
  align-items: center;
  gap: 10px;
  word-break: break-all;
}

.selected-file-label {
  font-size: 13px;
  color: #ad8b00;
  font-weight: 600;
  flex-shrink: 0;
}

.selected-file-name {
  font-size: 13px;
  color: #d97706;
  font-weight: 600;
  text-decoration: underline;
}

.sheet-index-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 14px;
  font-size: 13px;
  color: #374151;
}

.sheet-index-label {
  font-weight: 600;
}

.sheet-index-input {
  width: 110px;
}

.sheet-index-hint {
  color: #6b7280;
  font-size: 12px;
  flex-basis: 100%;
}

.job-progress-block {
  margin-bottom: 14px;
}

.job-stage {
  margin-top: 8px;
  font-size: 12px;
  color: #4b5563;
  line-height: 1.5;
  word-break: break-all;
}

.mono {
  font-family: Consolas, 'Courier New', monospace;
}
</style>
