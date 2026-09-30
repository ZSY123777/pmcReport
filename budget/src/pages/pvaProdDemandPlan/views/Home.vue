<template>
  <div class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div>
          <h1 class="pva-title">投产需求计划</h1>
          <p class="pva-sub">
            上传桌面模版「2026投产需求计划」中的
            <strong>Beta~Ramp 项目</strong>、<strong>良率</strong>、<strong>投产明细（填写）</strong>
            三个 Sheet。版本号按上传日自动生成（如 {{ currentVersion }}），同一自然周重复上传会覆盖该版本。
          </p>
        </div>
        <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
          {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
        </el-tag>
      </header>

      <section class="toolbar">
        <span class="label">版本</span>
        <el-select v-model="versionNo" filterable class="ver" placeholder="选择版本" @change="loadPreview">
          <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
        </el-select>
        <span class="label">项目类型</span>
        <el-select v-model="projectType" filterable clearable class="ver" placeholder="全部项目类型" @change="onProjectTypeChange">
          <el-option label="全部（含良率+投产明细）" value="" />
          <el-option v-for="pt in projectTypes" :key="pt" :label="pt" :value="pt" />
        </el-select>
        <el-upload
          :key="uploadKey"
          ref="uploadRef"
          :auto-upload="false"
          :show-file-list="true"
          :limit="1"
          accept=".xlsx,.xls"
          :disabled="importing || exporting"
          :on-change="onFileChange"
          :on-remove="onFileRemove"
          :on-exceed="onUploadExceed"
        >
          <el-button type="primary">选择 Excel</el-button>
        </el-upload>
        <el-button type="success" :loading="importing" :disabled="!selectedFile || exporting" @click="doImport">
          {{ importing ? '导入中…' : '上传并写入' }}
        </el-button>
        <el-button :loading="exporting" :disabled="importing || !versionNo" @click="doExport">
          {{ exporting ? '导出中…' : '导出 Excel' }}
        </el-button>
      </section>

      <el-card v-if="preview" class="preview" shadow="never">
        <p>
          <strong>{{ preview.versionNo }}</strong>
          <span v-if="preview.uploadTime"> · 提交时间 {{ preview.uploadTime }}</span>
        </p>
        <ul>
          <li v-for="pt in preview.projectTypes" :key="pt.ProjectType">
            {{ pt.ProjectType }}：{{ pt.Rows }} 行 / {{ pt.Cells }} 个有值周期格
          </li>
          <li>良率：{{ preview.yieldRows }} 行</li>
          <li>投产明细（填写）：{{ preview.detailRows }} 行</li>
        </ul>
      </el-card>

      <div class="rules">
        <h3>导入规则摘要</h3>
        <ul>
          <li>
            <strong>项目类型 Sheet</strong>：除「良率 / 投产明细（填写） / 总结 / 投产汇总-周 / 项目投产汇总-月度 / 参考代码 / Sheet* / ModuleOutput」外，
            其余 Sheet（如 Beta~Ramp 项目、LAB 投产）只要第 1 行 N 列为 Item 即按项目类型导入，加 ProjectType 列区分。
          </li>
          <li>项目类型 Sheet：第 1 行表头，E~N 固定字段 + Item；只读入日期列与年度 Total，<strong>1月、2月</strong> 等中文月份列不入库。</li>
          <li>Item 排序：导出时先 Plan Input，后 Real Input。</li>
          <li>良率：第 3 行表头；<strong>AVG 是公式不入库</strong>，只读后面的周良率，导出时保留 AVG 公式自动重算。</li>
          <li>投产明细：A~D 联结列、E~O 固定表头、P 起为 Total/日期；<strong>忽略 Excel 筛选，全行导入</strong>。</li>
          <li>
            导出会<strong>保留你上传那份 Excel 的表头样式、颜色、框线与合并单元格</strong>，并<strong>清除自动筛选</strong>（避免打开只看到筛选后的行）。
            可按项目类型单独导出，或选"全部"导出整本。
          </li>
        </ul>
      </div>

      <p v-if="lastImport" class="result">{{ lastImport }}</p>
      <el-alert v-if="lastError" type="error" :title="lastError" show-icon closable @close="lastError = ''" />

      <el-tabs v-model="activeTab" class="pp-tabs">
        <el-tab-pane label="上传 / 导出" name="upload">
          <p class="tab-hint">选择 Excel 上传或按版本/项目类型导出（见上方操作区）。</p>
        </el-tab-pane>
        <el-tab-pane label="投产明细差异对比" name="diff">
          <div class="diff-toolbar">
            <span class="label">当前版本</span>
            <el-select v-model="versionNo" filterable class="ver" @change="loadDiff">
              <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
            </el-select>
            <span class="label">对比版本</span>
            <el-select v-model="compareVersionNo" filterable clearable class="ver" placeholder="自动取上一版" @change="loadDiff">
              <el-option v-for="v in versionOptions" :key="v.value" :label="v.label" :value="v.value" />
            </el-select>
            <el-checkbox v-model="onlyChanged">只看有变动行</el-checkbox>
          </div>

          <div v-if="diff" class="diff-summary">
            <div class="diff-card">
              <span class="diff-card-label">当前版本</span>
              <strong>{{ diff.currentVersion }}</strong>
            </div>
            <div class="diff-card">
              <span class="diff-card-label">对比版本</span>
              <strong>{{ diff.compareVersion }}</strong>
            </div>
            <div class="diff-card">
              <span class="diff-card-label">变动项目</span>
              <strong>{{ diff.totalChanged }}</strong>
            </div>
            <div class="diff-card" :class="netClass(diff.totalNet)">
              <span class="diff-card-label">净增减</span>
              <strong>{{ formatNum(diff.totalNet) }}</strong>
            </div>
          </div>

          <el-table
            v-if="diffRows.length"
            :data="diffRows"
            border
            size="small"
            max-height="560"
            class="diff-table"
          >
            <el-table-column prop="PM" label="PM" width="80" />
            <el-table-column prop="ProjectName" label="项目名称" min-width="200" show-overflow-tooltip />
            <el-table-column prop="Item" label="Item" width="110" />
            <el-table-column
              v-for="(w, i) in diffWeeks"
              :key="w"
              :label="w"
              width="100"
              align="right"
            >
              <template #default="{ row }">
                <span :class="cellClass(row.weeks[diffWeekKeys[i]])">{{ formatNum(row.weeks[diffWeekKeys[i]]) }}</span>
              </template>
            </el-table-column>
            <el-table-column prop="netDiff" label="净差异" width="110" align="right" fixed="right">
              <template #default="{ row }">
                <span :class="netClass(row.netDiff)">{{ formatNum(row.netDiff) }}</span>
              </template>
            </el-table-column>
          </el-table>
          <p v-else-if="diff" class="empty">无差异</p>
        </el-tab-pane>
      </el-tabs>
    </div>
  </div>
</template>

<script>
import { ElLoading, ElMessage } from 'element-plus'
import {
  checkPvaHealth,
  exportPpExcel,
  getPpDiff,
  getPpMeta,
  getPpPreview,
  importPpExcel,
  readPvaError
} from '../api/pva'

export default {
  name: 'PvaProdDemandPlanHome',
  data() {
    return {
      backendOk: false,
      currentVersion: '—',
      versionNo: '',
      versionOptions: [],
      projectTypes: [],
      projectType: '',
      preview: null,
      selectedFile: null,
      importing: false,
      exporting: false,
      lastImport: '',
      lastError: '',
      uploadKey: 0,
      activeTab: 'upload',
      compareVersionNo: '',
      onlyChanged: true,
      diff: null
    }
  },
  computed: {
    diffRows() {
      if (!this.diff?.rows) return []
      if (this.onlyChanged) return this.diff.rows
      return this.diff.rows
    },
    diffWeeks() {
      return this.diff?.weeks || []
    },
    diffWeekKeys() {
      return this.diffWeeks.map((w) => {
        const d = new Date(w)
        return 'W' + d.toISOString().slice(0, 10)
      })
    }
  },
  async mounted() {
    try {
      await checkPvaHealth()
      this.backendOk = true
    } catch (e) {
      this.backendOk = false
    }
    await this.loadMeta()
  },
  methods: {
    async loadMeta() {
      try {
        const res = await getPpMeta()
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const data = res.data?.data || {}
        this.currentVersion = data.currentVersion || '—'
        const versions = data.versions || []
        this.versionOptions = versions.map((v) => ({
          value: v.VersionNo,
          label: `${v.VersionNo} · ${formatTime(v.UploadTime)}`
        }))
        this.projectTypes = data.projectTypes || []
        if (!this.versionNo && this.versionOptions.length) {
          this.versionNo = this.versionOptions[0].value
        }
        await this.loadPreview()
        if (this.activeTab === 'diff') {
          await this.loadDiff()
        }
      } catch (e) {
        this.lastError = readPvaError(e)
      }
    },
    async loadDiff() {
      if (!this.versionNo) {
        this.diff = null
        return
      }
      try {
        const res = await getPpDiff(this.versionNo, this.compareVersionNo)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        this.diff = res.data?.data || null
      } catch (e) {
        this.diff = null
        this.lastError = readPvaError(e)
      }
    },
    async loadPreview() {
      if (!this.versionNo) {
        this.preview = null
        return
      }
      try {
        const res = await getPpPreview(this.versionNo)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        this.preview = res.data?.data || null
      } catch (e) {
        this.preview = null
      }
    },
    onFileChange(file) {
      this.selectedFile = file?.raw || null
    },
    onFileRemove() {
      this.selectedFile = null
    },
    onUploadExceed(files) {
      const upload = this.$refs.uploadRef
      if (!upload || !files?.length) return
      upload.clearFiles()
      const raw = files[0]
      upload.handleStart(raw)
      this.selectedFile = raw
    },
    resetUpload() {
      this.selectedFile = null
      this.uploadKey += 1
    },
    onProjectTypeChange() {
      // 仅影响导出，预览不变
    },
    async doImport() {
      if (!this.selectedFile) return
      this.importing = true
      this.lastError = ''
      this.lastImport = ''
      const loading = ElLoading.service({
        lock: true,
        text: '正在解析 Excel（约 1300 行投产明细）并 BulkCopy 写入，通常 10～40 秒…'
      })
      try {
        const res = await importPpExcel(this.selectedFile)
        if (res.data?.code !== 200) throw new Error(readPvaError(res))
        const data = res.data?.data || {}
        this.versionNo = data.versionNo || this.versionNo
        const sec =
          data.elapsedMs != null ? `，耗时 ${(Number(data.elapsedMs) / 1000).toFixed(1)} 秒` : ''
        const types = (data.projectTypes || [])
          .map((p) => `${p.projectType}:${p.cells}`)
          .join('，')
        this.lastImport = `版本 ${data.versionNo}：项目 ${data.PP_BetaRamp} 格（${types}）+ 良率 ${data.PP_Yield} + 投产明细 ${data.PP_ProdDetail}${sec}`
        ElMessage.success('上传成功')
        this.resetUpload()
        await this.loadMeta()
      } catch (e) {
        this.lastError = readPvaError(e)
        ElMessage.error(this.lastError)
      } finally {
        loading.close()
        this.importing = false
      }
    },
    async doExport() {
      this.exporting = true
      this.lastError = ''
      const loading = ElLoading.service({
        lock: true,
        text: this.projectType
          ? `正在生成 ${this.projectType} Excel…`
          : '正在生成 Excel（含全部项目类型 + 良率 + 投产明细）…'
      })
      try {
        await exportPpExcel(this.versionNo, this.projectType)
        ElMessage.success('导出已开始下载')
      } catch (e) {
        this.lastError = readPvaError(e)
        ElMessage.error(this.lastError)
      } finally {
        loading.close()
        this.exporting = false
      }
    },
    formatNum(val) {
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n)) return String(val)
      return Number.isInteger(n) ? String(n) : n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    },
    cellClass(val) {
      if (val == null || val === '' || Number(val) === 0) return 'diff-zero'
      return Number(val) > 0 ? 'diff-up' : 'diff-down'
    },
    netClass(val) {
      if (val == null || Number(val) === 0) return ''
      return Number(val) > 0 ? 'diff-up' : 'diff-down'
    }
  }
}

function formatTime(t) {
  if (!t) return ''
  const s = String(t)
  return s.length >= 19 ? s.slice(0, 19).replace('T', ' ') : s
}
</script>

<style scoped>
.pva-page {
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f6fb 0%, #f8fafc 40%);
  padding: 24px 16px 48px;
}
.pva-shell {
  max-width: 1100px;
  margin: 0 auto;
}
.pva-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 20px;
}
.pva-title {
  font-size: 1.5rem;
  color: #1a3a4a;
  margin-bottom: 8px;
}
.pva-sub {
  color: #5b7384;
  line-height: 1.55;
  font-size: 14px;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}
.label {
  color: #5b7384;
  font-size: 14px;
}
.ver {
  width: 220px;
}
.preview {
  margin-bottom: 16px;
  background: #fff;
}
.preview ul {
  margin-top: 8px;
  padding-left: 20px;
  color: #334155;
}
.rules {
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 16px 20px;
  margin-bottom: 16px;
}
.rules h3 {
  font-size: 15px;
  margin-bottom: 8px;
  color: #1e293b;
}
.rules ul {
  padding-left: 20px;
  color: #475569;
  font-size: 13px;
  line-height: 1.6;
}
.result {
  color: #047857;
  font-size: 14px;
  margin-top: 12px;
}
.pp-tabs {
  margin-top: 16px;
}
.tab-hint {
  color: #64748b;
  font-size: 13px;
  padding: 12px 0;
}
.diff-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}
.diff-summary {
  display: flex;
  gap: 12px;
  margin-bottom: 16px;
  flex-wrap: wrap;
}
.diff-card {
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  padding: 10px 16px;
  min-width: 120px;
}
.diff-card-label {
  display: block;
  font-size: 12px;
  color: #64748b;
  margin-bottom: 4px;
}
.diff-card.diff-up strong {
  color: #047857;
}
.diff-card.diff-down strong {
  color: #dc2626;
}
.diff-table :deep(.diff-up) {
  color: #047857;
  font-weight: 600;
}
.diff-table :deep(.diff-down) {
  color: #dc2626;
  font-weight: 600;
}
.diff-table :deep(.diff-zero) {
  color: #94a3b8;
}
.empty {
  color: #64748b;
  padding: 24px;
  text-align: center;
}
</style>
