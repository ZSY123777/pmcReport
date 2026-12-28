<template>
  <div class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div class="pva-header-main">
          <div class="pva-title-row">
            <h1 class="pva-title">瓶颈明细</h1>
            <el-button class="pva-rules-btn" text type="primary" @click="rulesDialogVisible = true">
              分机种列说明
            </el-button>
          </div>
          <p class="pva-sub">
            下载模板仅含 9 张源表（不含需求汇总/瓶颈汇总/分机种）；填好后上传。导出时再生成汇总与各机种 Sheet。
            周量请在「RD需求汇总」页上传。拆基准表后会自动生成拆周。
          </p>
        </div>
        <div class="header-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
        </div>
      </header>

      <el-dialog
        v-model="rulesDialogVisible"
        title="分机种 Sheet · 列与公式说明"
        width="960px"
        class="bn-rules-dialog"
        destroy-on-close
      >
        <div v-for="section in exportRuleSections" :key="section.title" class="bn-rules-section">
          <h3 class="bn-rules-section-title">{{ section.title }}</h3>
          <p v-if="section.intro" class="bn-rules-intro">{{ section.intro }}</p>
          <el-table
            v-if="section.table"
            :data="section.rows"
            border
            size="small"
            class="bn-rules-table"
          >
            <el-table-column
              v-for="(label, colIdx) in section.columns"
              :key="colIdx"
              :prop="'col' + (colIdx + 1)"
              :label="label"
              :min-width="colIdx === section.columns.length - 1 ? 420 : colIdx === 0 ? 100 : 140"
            />
          </el-table>
          <ul v-else class="bn-rules-list">
            <li v-for="(row, idx) in section.rows" :key="idx">
              <strong>{{ row.item }}</strong>：{{ row.rule }}
            </li>
          </ul>
        </div>
        <template #footer>
          <el-button type="primary" @click="rulesDialogVisible = false">知道了</el-button>
        </template>
      </el-dialog>

      <section class="sop" aria-label="操作流程">
        <header class="sop-head">
          <h2 class="sop-title">操作流程</h2>
          <span class="sop-badge">拆基准表后会自动生成拆周</span>
        </header>
        <ol class="sop-steps">
          <li v-for="step in sopSteps" :key="step.num" class="sop-step">
            <div class="sop-step-index" aria-hidden="true">{{ step.num }}</div>
            <div class="sop-step-card">
              <h3 class="sop-step-name">{{ step.title }}</h3>
              <p class="sop-step-action">{{ step.action }}</p>
              <ul v-if="step.tags?.length" class="sop-tags">
                <li v-for="tag in step.tags" :key="tag">{{ tag }}</li>
              </ul>
              <p v-if="step.note" class="sop-step-note">{{ step.note }}</p>
            </div>
            <div v-if="step.num < sopSteps.length" class="sop-arrow" aria-hidden="true">
              <svg viewBox="0 0 24 24" width="20" height="20" fill="none">
                <path
                  d="M9 6l6 6-6 6"
                  stroke="currentColor"
                  stroke-width="2"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                />
              </svg>
            </div>
          </li>
        </ol>
        <aside class="sop-aside">
          <ul class="sop-aside-list">
            <li>
              <strong>备注</strong>：请按投产计划里的 <strong>SHEET 名称</strong>（C 列）与导出后各机种
              <strong>页签名称</strong> 一一对应上传；不一致则备注无法写入，再次导出也不会带回。
            </li>
            <li>
              <strong>投产计划首行</strong>：周期列第 1 行请与 RD需求汇总 分组一致（
              <code>瓶颈分配-物料</code> / <code>光学投产-DP</code>）。已上传 RD需求汇总 时，导出分机种周量、投产/订单缺口与两列风险一律按
              <code>瓶颈分配-物料</code>（分配后），不再按列跟光学投产-DP。
            </li>
          </ul>
        </aside>
        <p class="sop-foot">投产计划为库内预览；变更后请「刷新投产计划」或重新上传。</p>
      </section>

      <el-alert
        v-if="feishuInApp"
        class="feishu-upload-guard"
        type="warning"
        show-icon
        :closable="false"
        title="本地文件本来就是加密的：Chrome/Edge 上传时系统会自动解密，飞书内置浏览器不会解密。无法把内置「变成」上传浏览器，请外开系统浏览器再上传。"
      >
        <template #default>
          <div class="feishu-upload-guard__actions">
            <el-button size="small" type="primary" @click="openInSystemBrowser">
              用系统浏览器打开（可解密上传）
            </el-button>
            <el-button size="small" @click="copyPageLink">复制链接到 Chrome/Edge</el-button>
          </div>
        </template>
      </el-alert>

      <section class="toolbar">
        <el-upload
          v-if="!feishuInApp"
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
        <el-button
          :loading="templateLoading"
          :disabled="importing || exporting"
          @click="doDownloadTemplate"
        >
          下载模板
        </el-button>
        <el-button
          type="success"
          :loading="importing"
          :disabled="!selectedFile || exporting || feishuInApp"
          @click="onImportClick"
        >
          {{ importing ? '导入中…' : '上传并替换我的数据' }}
        </el-button>
        <el-button :loading="exporting" :disabled="importing" @click="doExport">
          {{ exporting ? '生成中…' : '生成瓶颈并导出' }}
        </el-button>
        <el-button text @click="loadProdPlan">刷新投产计划</el-button>
      </section>

      <h2 class="section-title">投产计划（库内预览）</h2>
      <div class="prod-plan-wrap">
        <el-table
          :data="prodPlanRows"
          border
          size="small"
          class="prod-plan-table"
          :row-class-name="prodPlanRowClass"
          empty-text="暂无投产计划，请先上传 Excel"
        >
          <el-table-column prop="factory" label="生产工厂" min-width="80" />
          <el-table-column prop="model" label="机种" min-width="220" show-overflow-tooltip />
          <el-table-column prop="processStage" label="制程" min-width="100" />
          <el-table-column prop="sheetTitle" label="Sheet名称" min-width="140" show-overflow-tooltip />
          <el-table-column prop="remark" label="备注" min-width="160" show-overflow-tooltip />
          <el-table-column v-if="viewAll" prop="uploadUser" label="提交人" min-width="100" />
          <el-table-column
            v-for="(period, idx) in prodPlanPeriods"
            :key="period"
            :label="period"
            width="96"
            align="right"
          >
            <template #default="{ row }">
              {{ formatQty(row.qty?.[idx]) }}
            </template>
          </el-table-column>
        </el-table>
      </div>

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
  downloadBnImportTemplate,
  exportBnExcel,
  formatBnDuration,
  getBnExportWarnings,
  getBnScope,
  getBnProdPlan,
  importBnExcel,
  readPvaError
} from '../api/pva'
import { assertPlainExcelFile } from '../../../utils/excelPlainCheck'
import {
  copyPageUrlForExternalBrowser,
  currentPageUrl,
  feishuRedirectUploadToSystemBrowser,
  isFeishuInAppBrowser
} from '../../../utils/feishuInAppBrowser'
import { BN_EXPORT_RULE_SECTIONS } from '../bottleneckExportRules'

export default {
  name: 'PvaBottleneckDetailHome',
  data() {
    return {
      rulesDialogVisible: false,
      exportRuleSections: BN_EXPORT_RULE_SECTIONS,
      feishuInApp: isFeishuInAppBrowser(),
      openingBrowser: false,
      sopSteps: [
        {
          num: 1,
          title: '上传瓶颈表',
          action: '选择 Excel →「上传并替换我的数据」（含分机种 Sheet 备注回写）',
          tags: [
            '投产计划',
            'BOM清单',
            '物料主数据（可不传）',
            '库存数据',
            '库存禁用',
            '到料计划',
            '库位归属'
          ]
        },
        {
          num: 2,
          title: '生成并导出',
          action: '点击「生成瓶颈并导出」',
          note:
            '输出需求汇总、瓶颈汇总与各机种 Sheet；周量来自 RD需求汇总 页；大替代组全库统一（由每周 RD 物料总需求数据清洗后自动同步）；备注须按投产计划 SHEET 名称对应页签上传'
        }
      ],
      backendOk: false,
      scopeLabel: '加载中…',
      prodPlanRows: [],
      prodPlanPeriods: [],
      viewAll: false,
      selectedFile: null,
      importing: false,
      exporting: false,
      templateLoading: false,
      lastImport: '',
      lastError: '',
      uploadKey: 0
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
      await this.loadProdPlan()
    },
    prodPlanRowClass({ row }) {
      return row?.groupEnd ? 'group-end' : ''
    },
    formatQty(val) {
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n)) return String(val)
      return Number.isInteger(n) ? String(n) : n.toLocaleString('zh-CN', { maximumFractionDigits: 2 })
    },
    async loadProdPlan() {
      try {
        const res = await getBnProdPlan()
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        const data = res.data?.data || {}
        this.viewAll = Boolean(data.viewAll)
        this.prodPlanPeriods = data.periods || []
        this.prodPlanRows = data.rows || []
      } catch (e) {
        this.prodPlanRows = []
        this.prodPlanPeriods = []
        this.lastError = readPvaError(e)
      }
    },
    async onFileChange(file) {
      const raw = file?.raw || null
      if (!raw) {
        this.selectedFile = null
        return
      }
      if (this.feishuInApp) {
        this.resetUpload()
        this.showErrorDialog(
          '请换浏览器上传',
          '飞书内置浏览器无法解密公司加密 Excel。请复制本页链接，用 Chrome / Edge 打开后再上传。'
        )
        return
      }
      try {
        await assertPlainExcelFile(raw)
        this.selectedFile = raw
      } catch (e) {
        this.resetUpload()
        this.showErrorDialog('文件无法上传', e?.message || '请选择明文 Excel')
      }
    },
    onFileRemove() {
      this.selectedFile = null
    },
    async doDownloadTemplate() {
      this.templateLoading = true
      this.lastError = ''
      try {
        await downloadBnImportTemplate()
        ElMessage.success('模板已开始下载')
      } catch (e) {
        this.showErrorDialog('下载模板失败', readPvaError(e))
      } finally {
        this.templateLoading = false
      }
    },
    async onUploadExceed(files) {
      const upload = this.$refs.uploadRef
      if (!upload || !files?.length) return
      upload.clearFiles()
      const raw = files[0]
      upload.handleStart(raw)
      await this.onFileChange({ raw })
    },
    resetUpload() {
      this.selectedFile = null
      this.uploadKey += 1
    },
    async copyPageLink() {
      try {
        await copyPageUrlForExternalBrowser(currentPageUrl())
        ElMessage.success('链接已复制：请粘贴到 Chrome / Edge 打开后再上传（系统会自动解密）')
      } catch (e) {
        ElMessage.error(e?.message || '复制失败，请手动复制地址栏')
      }
    },
    async openInSystemBrowser() {
      this.openingBrowser = true
      try {
        const mode = await feishuRedirectUploadToSystemBrowser(currentPageUrl())
        if (mode === 'opened') {
          ElMessage.success('已尝试用系统浏览器打开，请在浏览器里选择 Excel 并上传')
          return
        }
        if (mode === 'copied') {
          ElMessage.warning('无法直接外开，本页链接已复制，请粘贴到 Chrome / Edge 打开后再上传')
          return
        }
        await this.copyPageLink()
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
    async showSuccessDialog(title, message) {
      await ElMessageBox.alert(message, title, {
        type: 'success',
        confirmButtonText: '确定',
        customClass: 'bn-success-dialog',
        dangerouslyUseHTMLString: false
      }).catch(() => {})
    },
    async showUnmatchedModelsDialog(models) {
      if (!models?.length) return
      const text = models.map((m) => `机种 ${m} 未匹配到 RD需求汇总`).join('\n')
      await ElMessageBox.alert(text, 'RD需求汇总匹配提示', {
        type: 'warning',
        confirmButtonText: '知道了',
        customClass: 'bn-warning-dialog',
        dangerouslyUseHTMLString: false
      }).catch(() => {})
    },
    async doImport() {
      if (!this.selectedFile) return
      if (this.feishuInApp) {
        this.showErrorDialog(
          '请换浏览器上传',
          '飞书内置浏览器无法解密公司加密 Excel。请用 Chrome / Edge 打开本页后再上传。'
        )
        return
      }
      this.importing = true
      this.lastImport = ''
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在解析 Excel 并写入数据库，大文件需 1～3 分钟，请勿关闭页面…'
      })
      try {
        await assertPlainExcelFile(this.selectedFile)
        const res = await importBnExcel(this.selectedFile)
        if (res.data?.code !== 200) {
          throw new Error(readPvaError(res))
        }
        const data = res.data?.data || {}
        const detail = Object.keys(data)
          .map((k) => `${k}: ${data[k]} 行`)
          .join('\n')
        this.lastImport = detail.replace(/\n/g, '；')
        await this.loadProdPlan()
        loading.close()
        loading = null
        await this.showSuccessDialog(
          '上传成功',
          detail
            ? `数据已替换完成；下方投产计划预览已刷新。\n\n${detail}`
            : '数据已替换完成；下方投产计划预览已刷新。'
        )
        this.resetUpload()
      } catch (e) {
        const msg = readPvaError(e)
        this.showErrorDialog('导入失败', msg)
      } finally {
        if (loading) loading.close()
        this.importing = false
      }
    },
    async doExport() {
      this.exporting = true
      this.lastError = ''
      let loading = ElLoading.service({
        lock: true,
        fullscreen: true,
        text: '正在生成需求汇总/瓶颈汇总与各机种 Sheet，数据量大时可能需要 1～3 分钟，请勿关闭页面…'
      })
      try {
        const warnRes = await getBnExportWarnings()
        const unmatched = warnRes.data?.data || []
        const timing = await exportBnExcel()
        loading.close()
        loading = null
        await this.showUnmatchedModelsDialog(unmatched)
        const serverTiming =
          timing?.serverMs != null ? `\n\n服务端生成：${formatBnDuration(timing.serverMs)}。` : ''
        await this.showSuccessDialog(
          '导出成功',
          `Excel 已生成并开始下载。${serverTiming}\n\n若浏览器未弹出保存，请检查下载栏或是否被拦截。`
        )
        this.resetUpload()
        await this.loadProdPlan()
      } catch (e) {
        const msg = readPvaError(e)
        this.showErrorDialog('导出失败', msg)
      } finally {
        if (loading) loading.close()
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
  padding: 20px 28px 32px;
}

.pva-shell {
  width: 100%;
  max-width: none;
  margin: 0;
}

.pva-title-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.pva-rules-btn {
  font-size: 14px;
  padding: 0 4px;
}

.bn-rules-section {
  margin-bottom: 20px;
}

.bn-rules-section:last-child {
  margin-bottom: 0;
}

.bn-rules-intro {
  margin: 0 0 10px;
  font-size: 13px;
  line-height: 1.55;
  color: var(--el-text-color-regular);
}

.bn-rules-section-title {
  margin: 0 0 10px;
  font-size: 15px;
  font-weight: 600;
  color: #1e293b;
}

.bn-rules-list {
  margin: 0;
  padding-left: 1.2em;
  line-height: 1.65;
  color: #334155;
}

.bn-rules-list li {
  margin-bottom: 8px;
}

.bn-rules-table {
  width: 100%;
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

.pva-header-main {
  flex: 1;
  min-width: 0;
}

.pva-sub {
  color: #64748b;
  line-height: 1.6;
  max-width: 960px;
  margin: 0;
}

.sop {
  margin-bottom: 18px;
  padding: 18px 20px 14px;
  background: #fff;
  border: 1px solid #e2e8f0;
  border-radius: 12px;
  box-shadow: 0 1px 3px rgb(15 23 42 / 6%);
}

.sop-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 14px;
  margin-bottom: 16px;
}

.sop-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: #0f172a;
  letter-spacing: 0.02em;
}

.sop-badge {
  font-size: 12px;
  font-weight: 500;
  color: #1d4ed8;
  background: linear-gradient(135deg, #eff6ff 0%, #dbeafe 100%);
  border: 1px solid #bfdbfe;
  padding: 4px 12px;
  border-radius: 999px;
  line-height: 1.4;
}

.sop-steps {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: row;
  align-items: stretch;
  gap: 0;
}

.sop-step {
  display: flex;
  flex: 1;
  align-items: center;
  min-width: 0;
  gap: 12px;
}

.sop-step-index {
  flex-shrink: 0;
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(145deg, #3b82f6 0%, #2563eb 100%);
  border-radius: 10px;
  box-shadow: 0 2px 6px rgb(37 99 235 / 35%);
}

.sop-step:nth-child(2) .sop-step-index {
  background: linear-gradient(145deg, #10b981 0%, #059669 100%);
  box-shadow: 0 2px 6px rgb(5 150 105 / 35%);
}

.sop-step-card {
  flex: 1;
  min-width: 0;
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
}

.sop-step-name {
  margin: 0 0 4px;
  font-size: 14px;
  font-weight: 600;
  color: #0f172a;
  line-height: 1.35;
}

.sop-step-action {
  margin: 0;
  font-size: 13px;
  color: #475569;
  line-height: 1.45;
}

.sop-step-note {
  margin: 8px 0 0;
  font-size: 12px;
  color: #64748b;
  line-height: 1.4;
}

.sop-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

.sop-tags li {
  font-size: 11px;
  color: #334155;
  background: #fff;
  border: 1px solid #cbd5e1;
  border-radius: 6px;
  padding: 2px 8px;
  line-height: 1.5;
}

.sop-arrow {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  color: #94a3b8;
  margin: 0 4px;
}

.sop-aside {
  margin-top: 14px;
  padding: 12px 14px;
  background: #fffbeb;
  border: 1px solid #fde68a;
  border-radius: 10px;
}

.sop-aside-list {
  margin: 0;
  padding-left: 1.15em;
  font-size: 12px;
  color: #78350f;
  line-height: 1.55;
}

.sop-aside-list li + li {
  margin-top: 8px;
}

.sop-aside-list strong {
  font-weight: 600;
  color: #92400e;
}

.sop-aside-list code {
  font-family: ui-monospace, Menlo, Consolas, monospace;
  font-size: 11px;
  padding: 0 3px;
  border-radius: 3px;
  background: rgba(251, 191, 36, 0.25);
  color: #92400e;
}

.sop-foot {
  margin: 14px 0 0;
  padding-top: 12px;
  border-top: 1px solid #f1f5f9;
  font-size: 12px;
  color: #94a3b8;
  line-height: 1.5;
}

@media (max-width: 900px) {
  .sop-steps {
    flex-direction: column;
    align-items: stretch;
    gap: 8px;
  }

  .sop-step {
    flex-direction: row;
    flex-wrap: wrap;
  }

  .sop-arrow {
    display: none;
  }

  .sop-step:not(:last-child)::after {
    content: '';
    display: block;
    width: 2px;
    height: 12px;
    margin: 4px auto 0 17px;
    background: #cbd5e1;
    border-radius: 1px;
  }
}

.header-tags {
  display: flex;
  flex-direction: column;
  gap: 8px;
  align-items: flex-end;
}

.feishu-upload-guard {
  margin: 0 0 12px;
}
.feishu-upload-guard__actions {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
}

.section-title {
  font-size: 16px;
  font-weight: 600;
  margin: 0 0 6px;
  color: #334155;
}

.prod-plan-wrap {
  margin-top: 8px;
  overflow-x: auto;
}

.prod-plan-table {
  background: #fff;
  min-width: 100%;
  width: 100%;
  --el-table-border-color: #cbd5e1;
}

.prod-plan-table :deep(.el-table__header-wrapper th.el-table__cell) {
  background: linear-gradient(180deg, #e8eef5 0%, #dce4ed 100%) !important;
  color: #0f172a;
  font-weight: 700;
  font-size: 13px;
  border-bottom: 2px solid #94a3b8 !important;
}

.prod-plan-table :deep(.el-table__header-wrapper th.el-table__cell .cell) {
  font-weight: 700;
}

.prod-plan-table :deep(.el-table__body td.el-table__cell) {
  border-color: #e2e8f0;
}

.prod-plan-table :deep(tr.group-end td.el-table__cell) {
  border-bottom: 3px double #475569 !important;
}

.prod-plan-table :deep(.el-table__body tr:hover > td.el-table__cell) {
  background-color: #f1f5f9;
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
