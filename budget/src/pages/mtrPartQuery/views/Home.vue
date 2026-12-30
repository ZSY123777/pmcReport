<template>
  <div class="mtr-paper-page">
    <div class="mtr-shell">
      <header class="mtr-header">
        <h1 class="mtr-title">料号对应项目查询</h1>
      </header>

      <section class="mtr-panel">
        <el-input
          v-model="form.partNos"
          type="textarea"
          :rows="7"
          resize="vertical"
          class="mtr-textarea paper-input"
          placeholder="每行一个料号"
        />

        <div class="mtr-actions">
          <button
            type="button"
            class="mtr-btn mtr-btn--primary"
            :disabled="querying"
            @click="handleQuery"
          >
            {{ querying ? '查询中…' : '查询' }}
          </button>
          <button
            v-if="rows.length"
            type="button"
            class="mtr-btn mtr-btn--ghost"
            @click="handleExport"
          >
            导出
          </button>
        </div>

        <div class="mtr-excel-line">
          <FeishuUploadGate label="选择 Excel" type="default">
            <el-upload
              ref="uploadRef"
              :auto-upload="false"
              :show-file-list="false"
              :limit="1"
              accept=".xlsx,.xls"
              :on-change="handleFileChange"
              :on-exceed="handleExceed"
            >
              <button type="button" class="mtr-btn mtr-btn--soft" :disabled="importing">
                {{ importing ? '处理中…' : '选择 Excel' }}
              </button>
            </el-upload>
          </FeishuUploadGate>
          <button type="button" class="mtr-link" @click="handleDownloadTemplate">模板</button>
        </div>
      </section>

      <section v-if="rows.length" class="mtr-result">
        <div class="mtr-result-bar">
          <span>{{ rows.length }} 条结果</span>
        </div>
        <el-table
          :data="rows"
          size="small"
          class="mtr-table"
          max-height="480"
        >
          <el-table-column prop="partNo" label="料号" min-width="128" show-overflow-tooltip />
          <el-table-column prop="projCode" label="项目号" min-width="108" show-overflow-tooltip />
          <el-table-column prop="projName" label="项目名称" min-width="160" show-overflow-tooltip />
          <el-table-column prop="pm" label="PM" min-width="100" show-overflow-tooltip />
          <el-table-column prop="extPN" label="外部品名" min-width="120" show-overflow-tooltip />
          <el-table-column prop="manufacturerInfo" label="制造商" min-width="200" show-overflow-tooltip />
        </el-table>
      </section>
    </div>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import {
  downloadMtrPartTemplate,
  exportMtrPartResults,
  importMtrPartExcel,
  queryMtrParts
} from '../api/poi'
import {
  downloadBlob,
  parsePartNoLines,
  resolveFileNameFromDisposition
} from '../utils/partNoParse'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'MtrPartQueryHome',
  components: { FeishuUploadGate },
  data() {
    return {
      form: { partNos: '' },
      rows: [],
      querying: false,
      importing: false,
      selectedFile: null
    }
  },
  methods: {
    async handleQuery() {
      const partNos = parsePartNoLines(this.form.partNos)
      if (!partNos.length) {
        ElMessage.warning('请填写至少一个料号')
        return
      }

      this.querying = true
      try {
        const res = await queryMtrParts(partNos)
        if (res.data?.code !== 200) {
          throw new Error(res.data?.message || '查询失败')
        }
        this.rows = res.data.data || []
        ElMessage.success(`查询完成，共 ${this.rows.length} 条`)
      } catch (e) {
        ElMessage.error(e.message || '查询失败')
      } finally {
        this.querying = false
      }
    },
    async handleExport() {
      if (!this.rows.length) {
        return
      }
      try {
        const res = await exportMtrPartResults(this.rows)
        const fileName = resolveFileNameFromDisposition(
          res.headers['content-disposition'],
          '料号查询结果.xlsx'
        )
        downloadBlob(new Blob([res.data]), fileName)
        ElMessage.success('已导出')
      } catch (e) {
        ElMessage.error(e.message || '导出失败')
      }
    },
    async handleDownloadTemplate() {
      try {
        const res = await downloadMtrPartTemplate()
        const fileName = resolveFileNameFromDisposition(
          res.headers['content-disposition'],
          '料号查询模板.xlsx'
        )
        downloadBlob(new Blob([res.data]), fileName)
      } catch (e) {
        ElMessage.error(e.message || '模板下载失败')
      }
    },
    handleFileChange(file) {
      this.selectedFile = file.raw
      this.handleImportExport()
    },
    handleExceed() {
      ElMessage.warning('一次只能选择一个文件')
    },
    async handleImportExport() {
      if (!this.selectedFile || this.importing) {
        return
      }

      this.importing = true
      try {
        const res = await importMtrPartExcel(this.selectedFile)
        const fileName = resolveFileNameFromDisposition(
          res.headers['content-disposition'],
          '料号查询结果.xlsx'
        )
        downloadBlob(new Blob([res.data]), fileName)
        ElMessage.success('已导出结果')
        this.selectedFile = null
        if (this.$refs.uploadRef) {
          this.$refs.uploadRef.clearFiles()
        }
      } catch (e) {
        const msg = e?.response?.data?.message || e.message || '导入失败'
        ElMessage.error(msg)
      } finally {
        this.importing = false
      }
    }
  }
}
</script>

<style scoped>
.mtr-paper-page {
  --mtr-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --mtr-paper: #f5f0e6;
  --mtr-surface: #fffdf8;
  --mtr-text: #2c2820;
  --mtr-text-secondary: #6b6458;
  --mtr-text-tertiary: #9a9286;
  --mtr-primary: #b8956a;
  --mtr-primary-strong: #a67c52;
  --mtr-primary-soft: rgba(184, 149, 106, 0.16);
  --mtr-border: #e6ddd0;
  --mtr-shadow: 0 10px 32px rgba(80, 60, 30, 0.08);

  min-height: 100vh;
  padding: 48px 20px 64px;
  background: var(--mtr-paper);
  font-family: var(--mtr-font);
  color: var(--mtr-text);
  -webkit-font-smoothing: antialiased;
}

.mtr-shell {
  max-width: 720px;
  margin: 0 auto;
}

.mtr-header {
  margin-bottom: 28px;
  text-align: center;
}

.mtr-title {
  margin: 0;
  font-size: 26px;
  font-weight: 600;
  letter-spacing: 0.04em;
  color: var(--mtr-text);
}

.mtr-panel {
  background: var(--mtr-surface);
  border: 1px solid var(--mtr-border);
  border-radius: 16px;
  padding: 24px;
  box-shadow: var(--mtr-shadow);
}

.mtr-textarea :deep(.el-textarea__inner) {
  border: 1px solid var(--mtr-border);
  border-radius: 12px;
  background: #fffcf6;
  color: var(--mtr-text);
  font-family: var(--mtr-font);
  font-size: 14px;
  line-height: 1.7;
  padding: 14px 16px;
  box-shadow: none;
  min-height: 160px;
  resize: vertical;
  transition: border-color 0.2s ease, box-shadow 0.2s ease;
}

.mtr-textarea :deep(.el-textarea__inner:focus) {
  border-color: var(--mtr-primary);
  box-shadow: 0 0 0 3px var(--mtr-primary-soft);
}

.mtr-textarea :deep(.el-textarea__inner::placeholder) {
  color: var(--mtr-text-tertiary);
}

.mtr-actions {
  display: flex;
  gap: 10px;
  margin-top: 16px;
}

.mtr-btn {
  appearance: none;
  border: none;
  border-radius: 10px;
  padding: 10px 22px;
  font-family: var(--mtr-font);
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: transform 0.15s ease, box-shadow 0.15s ease, background 0.15s ease;
}

.mtr-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.mtr-btn--primary {
  background: linear-gradient(135deg, #c4a574, #b8956a);
  color: #fffdf8;
  box-shadow: 0 4px 14px rgba(166, 124, 82, 0.28);
}

.mtr-btn--primary:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 6px 18px rgba(166, 124, 82, 0.34);
}

.mtr-btn--ghost {
  background: transparent;
  color: var(--mtr-primary-strong);
  border: 1px solid var(--mtr-border);
}

.mtr-btn--ghost:hover:not(:disabled) {
  background: var(--mtr-primary-soft);
}

.mtr-btn--soft {
  background: #faf4ea;
  color: var(--mtr-text-secondary);
  border: 1px solid var(--mtr-border);
}

.mtr-btn--soft:hover:not(:disabled) {
  background: #f5ebe0;
  color: var(--mtr-primary-strong);
}

.mtr-excel-line {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-top: 18px;
  padding-top: 18px;
  border-top: 1px solid var(--mtr-border);
}

.mtr-link {
  appearance: none;
  border: none;
  background: none;
  padding: 0;
  font-family: var(--mtr-font);
  font-size: 13px;
  color: var(--mtr-text-tertiary);
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 3px;
}

.mtr-link:hover {
  color: var(--mtr-primary-strong);
}

.mtr-result {
  margin-top: 24px;
  background: var(--mtr-surface);
  border: 1px solid var(--mtr-border);
  border-radius: 16px;
  overflow: hidden;
  box-shadow: var(--mtr-shadow);
}

.mtr-result-bar {
  padding: 12px 18px;
  font-size: 12px;
  color: var(--mtr-text-tertiary);
  border-bottom: 1px solid var(--mtr-border);
  background: #faf6ee;
}

.mtr-table {
  --el-table-border-color: var(--mtr-border);
  --el-table-header-bg-color: #faf4ea;
  --el-table-row-hover-bg-color: #faf6ee;
  --el-table-bg-color: var(--mtr-surface);
  --el-table-tr-bg-color: var(--mtr-surface);
  --el-table-text-color: var(--mtr-text);
  --el-table-header-text-color: var(--mtr-text-secondary);
}

.mtr-table :deep(.el-table__inner-wrapper::before) {
  display: none;
}

.mtr-table :deep(th.el-table__cell) {
  font-weight: 500;
}

.mtr-table :deep(.el-table__cell) {
  border-color: var(--mtr-border);
}
</style>
