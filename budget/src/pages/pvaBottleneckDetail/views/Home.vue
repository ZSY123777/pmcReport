<template>
  <div class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div>
          <h1 class="pva-title">瓶颈明细</h1>
          <p class="pva-sub">
            上传整本 Excel，按当前登录用户批量替换 9 张原始表数据；多人同时上传互不影响，每人只读写自己的数据。
            导出仅生成 9 张原始表（不含其他 Sheet）；表头、颜色与数字格式由代码写死，与标准瓶颈表版式一致。
          </p>
        </div>
        <div class="header-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
        </div>
      </header>

      <section class="toolbar">
        <el-upload
          :auto-upload="false"
          :show-file-list="true"
          :limit="1"
          accept=".xlsx,.xls"
          :on-change="onFileChange"
          :on-remove="onFileRemove"
        >
          <el-button type="primary">选择 Excel</el-button>
        </el-upload>
        <el-button type="success" :loading="importing" :disabled="!selectedFile" @click="doImport">
          {{ importing ? '导入中…' : '上传并替换我的数据' }}
        </el-button>
        <el-button :loading="exporting" @click="doExport">导出 Excel（保留原格式）</el-button>
        <el-button text @click="loadStats">刷新统计</el-button>
      </section>

      <el-table :data="stats" border stripe size="small" class="stats-table">
        <el-table-column prop="sheet" label="Sheet" min-width="140" />
        <el-table-column prop="table" label="数据库表" min-width="200" />
        <el-table-column prop="rowCount" label="行数" width="120" align="right" />
      </el-table>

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
import { ElMessage, ElMessageBox } from 'element-plus'
import { checkPvaHealth, exportBnExcel, getBnScope, getBnStats, importBnExcel, readPvaError } from '../api/pva'

export default {
  name: 'PvaBottleneckDetailHome',
  data() {
    return {
      backendOk: false,
      scopeLabel: '加载中…',
      stats: [],
      selectedFile: null,
      importing: false,
      exporting: false,
      lastImport: '',
      lastError: ''
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    async bootstrap() {
      try {
        await checkPvaHealth()
        this.backendOk = true
      } catch (e) {
        this.backendOk = false
      }
      try {
        const res = await getBnScope()
        const data = res.data?.data || {}
        this.scopeLabel = data.label || `${data.mc || ''} · ${data.viewAll ? '可看全部' : '仅本人'}`
      } catch (e) {
        this.scopeLabel = '未登录'
      }
      await this.loadStats()
    },
    async loadStats() {
      try {
        const res = await getBnStats()
        this.stats = res.data?.data || []
      } catch (e) {
        this.stats = []
      }
    },
    onFileChange(file) {
      this.selectedFile = file?.raw || null
    },
    onFileRemove() {
      this.selectedFile = null
    },
    showErrorDialog(title, message) {
      const text = message || '操作失败'
      this.lastError = text
      ElMessageBox.alert(text, title, {
        type: 'error',
        confirmButtonText: '知道了',
        customClass: 'bn-error-dialog',
        dangerouslyUseHTMLString: false
      }).catch(() => {})
      ElMessage.error(title)
    },
    async doImport() {
      if (!this.selectedFile) return
      this.importing = true
      this.lastImport = ''
      this.lastError = ''
      try {
        const res = await importBnExcel(this.selectedFile)
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        const data = res.data?.data || {}
        this.lastImport = Object.keys(data)
          .map((k) => `${k}: ${data[k]} 行`)
          .join('；')
        await this.loadStats()
        ElMessage.success('导入完成')
      } catch (e) {
        const msg = readPvaError(e)
        this.showErrorDialog('导入失败', msg)
      } finally {
        this.importing = false
      }
    },
    async doExport() {
      this.exporting = true
      this.lastError = ''
      try {
        await exportBnExcel()
        ElMessage.success('导出已开始下载')
      } catch (e) {
        const msg = readPvaError(e)
        this.showErrorDialog('导出失败', msg)
      } finally {
        this.exporting = false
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
  max-width: 1080px;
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
  max-width: 760px;
}

.header-tags {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-end;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.stats-table {
  background: #fff;
}

.import-result {
  margin-top: 12px;
  color: #334155;
  font-size: 13px;
}

.import-error {
  margin-top: 12px;
}

.import-error :deep(.el-alert__title) {
  white-space: pre-wrap;
  word-break: break-word;
  line-height: 1.5;
}
</style>
