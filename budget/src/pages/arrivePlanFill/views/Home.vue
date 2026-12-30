<template>
  <div class="apf-paper-page">
    <div class="apf-shell">
      <header class="apf-header">
        <div class="apf-header-row">
          <h1 class="apf-title">到料计划展开</h1>
          <button type="button" class="apf-link" @click="guideOpen = true">操作说明书</button>
        </div>
      </header>

      <section class="apf-panel">
        <div class="apf-upload-block">
          <div class="apf-upload-label">Excel · 瓶颈+订单看板</div>
          <div class="apf-upload-row">
            <FeishuUploadGate label="选择文件" type="default">
              <el-upload
                ref="uploadRef"
                :auto-upload="false"
                :show-file-list="false"
                :limit="1"
                accept=".xlsx,.xls"
                :on-change="onFileChange"
                :on-exceed="onExceed"
              >
                <button type="button" class="apf-btn apf-btn--soft">选择文件</button>
              </el-upload>
            </FeishuUploadGate>
            <span class="apf-file-name">{{ fileName || '未选择' }}</span>
          </div>
        </div>

        <div class="apf-actions">
          <button
            type="button"
            class="apf-btn apf-btn--soft"
            :disabled="processing"
            @click="downloadTemplate"
          >
            下载模板
          </button>
          <button
            type="button"
            class="apf-btn apf-btn--primary"
            :disabled="processing || !file"
            @click="handleProcess"
          >
            {{ processing ? '处理中…' : '展开并下载' }}
          </button>
        </div>
      </section>

      <section v-if="resultHint" class="apf-result">
        <div class="apf-result-bar">{{ resultHint }}</div>
      </section>
    </div>

    <OpsGuideDialog v-model="guideOpen" />
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import * as XLSX from 'xlsx'
import {
  downloadBlob,
  processArrivePlanFill,
  readBlobErrorMessage,
  resolveFileNameFromDisposition
} from '../api/poi'
import OpsGuideDialog from '../components/OpsGuideDialog.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'ArrivePlanFillHome',
  components: { OpsGuideDialog, FeishuUploadGate },
  data() {
    return {
      file: null,
      fileName: '',
      processing: false,
      guideOpen: false,
      resultHint: ''
    }
  },
  methods: {
    downloadTemplate() {
      const wb = XLSX.utils.book_new()
      // Sheet1：展开前（输入样例，瓶颈+订单看板）
      const before = [
        ['物料号', '替代组', '项目', '8/1-8/7', '8/8-8/14'],
        ['PN-A001', 'G1', '量产需求', 100, 120],
        ['PN-A001', 'G1', '研发需求', 10, 10],
        ['PN-A001', 'G1', '到料计划', 80, 90],
        ['PN-A001', 'G1', '库存缺口', 20, 30],
        ['PN-A001', 'G1', '订单缺口', 10, 20],
        ['PN-B002', '', '量产需求', 50, 60],
        ['PN-B002', '', '研发需求', 0, 0],
        ['PN-B002', '', '到料计划', 40, 50],
        ['PN-B002', '', '库存缺口', 10, 10],
        ['PN-B002', '', '订单缺口', 0, 0]
      ]
      const wsBefore = XLSX.utils.aoa_to_sheet(before)
      XLSX.utils.book_append_sheet(wb, wsBefore, '展开前')

      // Sheet2：展开后（窄表对照示例）
      const after = [
        ['料号', '替代组', '8/1-8/7', '8/8-8/14', '说明'],
        ['PN-A001', 'G1', 80, 90, '取「到料计划」行周值；替代组保留 G1'],
        ['PN-B002', 'AA1', 40, 50, '原替代组为空时自动补 AA1 / AA2…']
      ]
      const wsAfter = XLSX.utils.aoa_to_sheet(after)
      XLSX.utils.book_append_sheet(wb, wsAfter, '展开后')

      XLSX.writeFile(wb, '到料计划展开_模板_前后对照.xlsx')
      ElMessage.success('已下载模板（含「展开前」「展开后」对照）')
    },
    onFileChange(file) {
      const raw = file?.raw
      if (!raw) return
      this.file = raw
      this.fileName = raw.name
      this.resultHint = ''
      this.$refs.uploadRef?.clearFiles?.()
    },
    onExceed() {
      ElMessage.warning('一次只能选一个文件，请先清除后重选')
    },
    async handleProcess() {
      if (!this.file) {
        ElMessage.warning('请先上传 Excel')
        return
      }
      this.processing = true
      const t0 = performance.now()
      try {
        const res = await processArrivePlanFill(this.file)
        const elapsedSec = ((performance.now() - t0) / 1000).toFixed(1)
        const serverMs = res.headers['x-process-ms']
        const serverSec = serverMs != null && serverMs !== ''
          ? (Number(serverMs) / 1000).toFixed(1)
          : null
        const fileName = resolveFileNameFromDisposition(
          res.headers['content-disposition'],
          `${this.fileName.replace(/\.(xlsx|xls)$/i, '')}_到料计划.xlsx`
        )
        downloadBlob(new Blob([res.data]), fileName)

        const groups = res.headers['x-alt-group-count']
        const rows = res.headers['x-output-row-count']
        const rows2 = res.headers['x-output-row-count-2']
        const stacked = res.headers['x-stacked-row-count']
        const weeks = res.headers['x-week-col-count']
        const timePart = serverSec != null
          ? `耗时 ${elapsedSec}s（服务端 ${serverSec}s）`
          : `耗时 ${elapsedSec}s`
        this.resultHint = `已下载 · ${timePart} · 成套 ${groups ?? '-'} · 到料计划 ${rows ?? '-'} 行 · 到料计划-整 ${stacked ?? '-'} 行 · 到料计划-非整保留 ${rows2 ?? '-'} 行 · 周/月列 ${weeks ?? '-'}`
        ElMessage.success(`处理完成，已下载（${timePart}）`)
      } catch (e) {
        const msg = await readBlobErrorMessage(e)
        ElMessage.error(msg)
      } finally {
        this.processing = false
      }
    }
  }
}
</script>

<style scoped>
.apf-paper-page {
  --apf-font: 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', sans-serif;
  --apf-paper: #f5f0e6;
  --apf-surface: #fffdf8;
  --apf-text: #2c2820;
  --apf-text-secondary: #6b6458;
  --apf-text-tertiary: #9a9286;
  --apf-primary: #b8956a;
  --apf-primary-strong: #a67c52;
  --apf-border: #e6ddd0;
  --apf-shadow: 0 10px 32px rgba(80, 60, 30, 0.08);

  min-height: 100vh;
  padding: 40px 20px 56px;
  background: var(--apf-paper);
  font-family: var(--apf-font);
  color: var(--apf-text);
  -webkit-font-smoothing: antialiased;
}

.apf-shell {
  max-width: 720px;
  margin: 0 auto;
}

.apf-header {
  margin-bottom: 24px;
}

.apf-header-row {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.apf-title {
  margin: 0;
  font-size: 24px;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.apf-panel {
  background: var(--apf-surface);
  border: 1px solid var(--apf-border);
  border-radius: 16px;
  padding: 22px 24px;
  box-shadow: var(--apf-shadow);
}

.apf-upload-label {
  font-size: 13px;
  color: var(--apf-text-secondary);
  margin-bottom: 10px;
}

.apf-upload-row {
  display: flex;
  align-items: center;
  gap: 14px;
  min-width: 0;
}

.apf-file-name {
  flex: 1;
  min-width: 0;
  font-size: 13px;
  color: var(--apf-text-tertiary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.apf-actions {
  display: flex;
  gap: 10px;
  margin-top: 20px;
}

.apf-btn {
  appearance: none;
  border: none;
  border-radius: 10px;
  padding: 10px 22px;
  font-family: var(--apf-font);
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: transform 0.15s ease, box-shadow 0.15s ease, background 0.15s ease;
}

.apf-btn:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.apf-btn--primary {
  background: linear-gradient(135deg, #c4a574, #b8956a);
  color: #fffdf8;
  box-shadow: 0 4px 14px rgba(166, 124, 82, 0.28);
}

.apf-btn--primary:hover:not(:disabled) {
  transform: translateY(-1px);
  box-shadow: 0 6px 18px rgba(166, 124, 82, 0.34);
}

.apf-btn--soft {
  background: #faf4ea;
  color: var(--apf-text-secondary);
  border: 1px solid var(--apf-border);
}

.apf-btn--soft:hover:not(:disabled) {
  background: #f5ebe0;
  color: var(--apf-primary-strong);
}

.apf-link {
  appearance: none;
  border: none;
  background: none;
  padding: 0;
  font-family: var(--apf-font);
  font-size: 13px;
  color: var(--apf-text-tertiary);
  cursor: pointer;
  text-decoration: underline;
  text-underline-offset: 3px;
  flex-shrink: 0;
}

.apf-link:hover {
  color: var(--apf-primary-strong);
}

.apf-result {
  margin-top: 20px;
  background: var(--apf-surface);
  border: 1px solid var(--apf-border);
  border-radius: 14px;
  overflow: hidden;
  box-shadow: var(--apf-shadow);
}

.apf-result-bar {
  padding: 12px 18px;
  font-size: 12px;
  color: var(--apf-text-tertiary);
  background: #faf6ee;
}
</style>
