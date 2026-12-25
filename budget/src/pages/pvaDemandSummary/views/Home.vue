<template>
  <div class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div>
          <h1 class="pva-title">RD需求汇总</h1>
          <p class="pva-sub">
            上传 RD 物料总需求整包或单页：优先读 Sheet「BOM清单&需求-DP」（兼容「RD需求汇总」「需求汇总」）。
            第 4 行表头、第 1 行分配类型（光学投产-DP、瓶颈分配-物料），固定列原样入库；每次导入清空整表后重写。
          </p>
        </div>
        <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
          {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
        </el-tag>
      </header>

      <section class="toolbar">
        <el-upload
          v-if="!feishuInApp"
          :auto-upload="false"
          :show-file-list="true"
          :limit="1"
          accept=".xlsx,.xlsm,.xls"
          :on-change="onFileChange"
          :on-remove="onFileRemove"
        >
          <el-button type="primary">选择 Excel</el-button>
        </el-upload>
        <el-tooltip
          v-else
          placement="bottom"
          :show-after="200"
          content="公司加密 Excel 在飞书内置浏览器无法解密。点这里用系统浏览器打开本页后再上传"
        >
          <el-button
            type="primary"
            :loading="openingBrowser"
            class="pva-feishu-import-btn"
            @click="openInSystemBrowser"
          >
            选择 Excel（用浏览器打开）
          </el-button>
        </el-tooltip>
        <el-button :loading="templateLoading" :disabled="importing || exporting" @click="doDownloadTemplate">
          下载模板
        </el-button>
        <el-button
          type="success"
          :loading="importing"
          :disabled="!selectedFile && !feishuInApp"
          @click="onImportClick"
        >
          {{ importing ? '导入中…' : '上传并全表替换' }}
        </el-button>
        <el-button :loading="exporting" @click="doExport">导出 Excel</el-button>
        <el-button text @click="loadStats">刷新统计</el-button>
      </section>

      <el-descriptions v-if="stats" :column="2" border size="small" class="stats-box">
        <el-descriptions-item label="数据库表">{{ stats.table }}</el-descriptions-item>
        <el-descriptions-item label="当前行数">{{ stats.rowCount }}</el-descriptions-item>
      </el-descriptions>

      <p v-if="lastImport" class="import-result">{{ lastImport }}</p>
      <el-alert
        v-if="lastError"
        class="import-error"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />
    </div>
  </div>
</template>

<script>
import { ElLoading, ElMessage, ElMessageBox } from 'element-plus'
import {
  checkPvaHealth,
  downloadDemandSummaryTemplate,
  exportDemandSummaryExcel,
  getDemandSummaryStats,
  importDemandSummaryExcel,
  readPvaError
} from '../api/pva'
import {
  FEISHU_UPLOAD_BLOCK_TIP,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../../utils/feishuInAppBrowser'

export default {
  name: 'PvaDemandSummaryHome',
  data() {
    return {
      feishuInApp: isFeishuInAppBrowser(),
      openingBrowser: false,
      backendOk: false,
      stats: null,
      selectedFile: null,
      importing: false,
      exporting: false,
      templateLoading: false,
      lastImport: '',
      lastError: ''
    }
  },
  async mounted() {
    try {
      await checkPvaHealth()
      this.backendOk = true
    } catch (e) {
      this.backendOk = false
    }
    await this.loadStats()
  },
  methods: {
    async loadStats() {
      try {
        const res = await getDemandSummaryStats()
        this.stats = res.data?.data || null
      } catch (e) {
        this.stats = null
      }
    },
    onFileChange(file) {
      this.selectedFile = file?.raw || null
    },
    onFileRemove() {
      this.selectedFile = null
    },
    async openInSystemBrowser() {
      this.openingBrowser = true
      try {
        const mode = await feishuRedirectUploadToSystemBrowser()
        if (mode === 'opened') {
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里选择 Excel 并上传')
          return
        }
        if (mode === 'copied') {
          ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再上传')
          return
        }
        ElMessage.error(FEISHU_UPLOAD_BLOCK_TIP)
      } finally {
        this.openingBrowser = false
      }
    },
    onImportClick() {
      if (this.feishuInApp) {
        this.openInSystemBrowser()
        return
      }
      this.doImport()
    },
    async doDownloadTemplate() {
      this.templateLoading = true
      this.lastError = ''
      try {
        await downloadDemandSummaryTemplate()
        ElMessage.success('模板已开始下载')
      } catch (e) {
        this.showErrorDialog('下载模板失败', readPvaError(e))
      } finally {
        this.templateLoading = false
      }
    },
    showErrorDialog(title, message) {
      const text = message || '操作失败'
      this.lastError = text
      ElMessageBox.alert(text, title, {
        type: 'error',
        confirmButtonText: '知道了'
      }).catch(() => {})
      ElMessage.error(title)
    },
    async showSuccessDialog(title, message) {
      await ElMessageBox.alert(message, title, {
        type: 'success',
        confirmButtonText: '确定'
      }).catch(() => {})
    },
    async doExport() {
      this.exporting = true
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在生成 Excel，数据量大时可能需要几分钟…'
      })
      try {
        await exportDemandSummaryExcel()
        loading.close()
        loading = null
        await this.showSuccessDialog('导出成功', 'Excel 已生成并开始下载。\n\n若浏览器未弹出保存，请检查下载栏。')
      } catch (e) {
        this.showErrorDialog('导出失败', readPvaError(e))
      } finally {
        if (loading) loading.close()
        this.exporting = false
      }
    },
    async doImport() {
      if (!this.selectedFile) return
      this.importing = true
      this.lastImport = ''
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在解析并展开期间列写入数据库，行数多时需数分钟，请勿关闭页面…'
      })
      try {
        const res = await importDemandSummaryExcel(this.selectedFile)
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        const data = res.data?.data || {}
        const rows = data.importedRows ?? 0
        const sheet = data.sheet || 'RD需求汇总'
        this.lastImport = `已导入 ${rows} 行（${sheet}）`
        await this.loadStats()
        loading.close()
        loading = null
        await this.showSuccessDialog('上传成功', `RD需求汇总已全表替换完成。\n\nSheet：${sheet}\n导入行数：${rows}`)
      } catch (e) {
        this.showErrorDialog('导入失败', readPvaError(e))
      } finally {
        if (loading) loading.close()
        this.importing = false
      }
    }
  }
}
</script>

<style scoped>
.pva-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 24px;
}

.pva-shell {
  max-width: 960px;
  margin: 0 auto;
}

.pva-header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.pva-title {
  font-size: 24px;
  margin-bottom: 8px;
}

.pva-sub {
  color: #64748b;
  line-height: 1.6;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.stats-box {
  background: #fff;
  margin-bottom: 12px;
}

.import-result {
  margin-top: 12px;
  color: #334155;
  font-size: 13px;
}

.import-error {
  margin-top: 12px;
}

.pva-feishu-import-btn {
  white-space: nowrap;
}
</style>
