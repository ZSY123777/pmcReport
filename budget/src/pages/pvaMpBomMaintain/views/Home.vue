<template>
  <div class="mp-page">
    <div class="mp-shell">
      <header class="mp-header">
        <div>
          <h1 class="mp-title">BOM维护</h1>
          <p class="mp-sub">
            物料计划 · 缺料管理。在线 Excel 编辑；提交按「机种」覆盖你名下的旧 BOM 行，并记录提交人与时间。
            机种必须先在「光学投产汇总」里存在（可在光学投产页签新增机种），这里不允许只加 BOM 或改机种名。
            版本号每周只有一个（如 202611W49）。
          </p>
        </div>
        <div class="mp-tags">
          <el-tag effect="plain" size="small">{{ scopeLabel }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动' }}
          </el-tag>
          <el-tag v-if="dirty" type="warning" effect="plain" size="small">有未提交修改</el-tag>
        </div>
      </header>

      <el-alert
        v-if="lastError"
        class="mp-alert"
        type="error"
        :title="lastError"
        show-icon
        :closable="true"
        @close="lastError = ''"
      />

      <section class="mp-toolbar">
        <el-button :loading="loading" @click="reload">刷新数据</el-button>
        <el-button :loading="saving" type="primary" @click="submit">
          {{ saving ? '提交中…' : '提交保存' }}
        </el-button>
        <el-button text @click="addRows">插入空行</el-button>
        <el-button :loading="exporting" title="导出当前表格全部数据（按列标题）" @click="exportExcel">
          {{ exporting ? '导出中…' : '导出 Excel' }}
        </el-button>
        <FeishuUploadGate label="导入 Excel" type="default">
          <el-button
            :loading="importing"
            title="支持「BOM维护」单页导出；整包 RD 物料总需求会自动读「BOM清单&需求-DP」页（第4行表头）"
            @click="pickImportFile"
          >
            {{ importing ? '导入中…' : '导入 Excel' }}
          </el-button>
        </FeishuUploadGate>
        <input
          ref="importInput"
          type="file"
          accept=".xlsx,.xls"
          class="mp-file-input"
          @change="onImportFileChange"
        />
        <span class="mp-hint">
          <template v-if="versionNo">本周版本号：<b>{{ versionNo }}</b></template>
          共 {{ rows.length }} 行
        </span>
      </section>

      <MpUniverSheet
        v-if="ready"
        ref="sheet"
        :model="model"
        :data-epoch="dataEpoch"
        @change="dirty = true"
      />

      <p class="mp-foot">
        提示：光学投产汇总里有的机种，BOM 可以没有；但 BOM 里出现光学投产没有的机种会被拒绝，
        也不允许只加 BOM 或改已有 BOM 机种名 —— 新增机种请先在「光学投产汇总」页签里加并提交。
        导入只读「BOM清单&需求-DP」里的 BOM 固定列写入维护表，<b>不保存整份 Excel</b>。
        列顺序：版本号 → 项目组 → 物料类型 → 机种 → 项目代码 → 制程端/PCBA料号 → PCBA/EVB版本 →
        Top PN → Parent PN → BOM料号 → 版本version → Owner → Part Type → 描述 → Qty-BOM → 报废率 →
        Suppier → Remark → 替代组 → 优先级 → 材料阶段。
      </p>
    </div>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import MpUniverSheet from '../../pvaMpShared/MpUniverSheet.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'
import { isFeishuInAppBrowser, feishuRedirectUploadToSystemBrowser } from '../../../utils/feishuInAppBrowser'
import { loadMpBom, readMpError, saveMpBom, getMpVersionNo, importMpBomExcel } from '../../pvaMpShared/mpApi'
import { exportBomExcel, parseBomExcel } from '../../pvaMpShared/mpBomExcel'
import { loadMcScope } from '../../pvaShared/mc'

const SHEET_ID = 'mp-bom'

export default {
  name: 'MpBomMaintainHome',
  components: { MpUniverSheet, FeishuUploadGate },
  data() {
    return {
      backendOk: false,
      scopeLabel: '加载中…',
      loading: false,
      saving: false,
      exporting: false,
      importing: false,
      dirty: false,
      ready: false,
      lastError: '',
      dataEpoch: 0,
      versionNo: '',
      columns: [],
      rows: []
    }
  },
  computed: {
    model() {
      return {
        sheetId: SHEET_ID,
        sheetName: 'BOM维护',
        workbookId: 'mp-bom-wb',
        workbookName: 'BOM维护',
        columns: this.columns,
        rows: this.rows,
        periods: []
      }
    }
  },
  async mounted() {
    await this.bootstrap()
  },
  methods: {
    async bootstrap() {
      const scope = await loadMcScope()
      this.scopeLabel = scope.label
      try {
        const v = await getMpVersionNo()
        this.versionNo = v?.versionNo || ''
      } catch (e) {
        this.versionNo = ''
      }
      await this.reload()
    },
    async reload() {
      this.loading = true
      this.lastError = ''
      try {
        const data = await loadMpBom()
        this.columns = data?.columns || []
        this.rows = data?.rows || []
        this.dataEpoch += 1
        this.ready = true
        this.dirty = false
        this.backendOk = true
      } catch (e) {
        this.lastError = readMpError(e)
        this.backendOk = false
        this.ready = false
      } finally {
        this.loading = false
      }
    },
    addRows() {
      const current = this.$refs.sheet?.readRows?.() || this.rows
      const blank = () => {
        const row = {}
        for (const c of this.columns) row[c.key] = ''
        return row
      }
      this.rows = [...current, ...Array.from({ length: 5 }, blank)]
      this.dataEpoch += 1
      this.dirty = true
    },
    snapshotRows() {
      return this.$refs.sheet?.readRows?.() || this.rows || []
    },
    async exportExcel() {
      if (this.exporting || this.loading) return
      this.exporting = true
      this.lastError = ''
      try {
        const data = this.snapshotRows()
        if (!data.length) {
          this.lastError = '当前没有可导出的数据'
          return
        }
        const res = await exportBomExcel({ rows: data, versionNo: this.versionNo })
        ElMessage.success(`已导出 ${res.rows} 行到 ${res.fileName}`)
      } catch (e) {
        this.lastError = `导出失败：${e?.message || e}`
      } finally {
        this.exporting = false
      }
    },
    pickImportFile() {
      if (isFeishuInAppBrowser()) {
        feishuRedirectUploadToSystemBrowser()
        return
      }
      this.lastError = ''
      const el = this.$refs.importInput
      if (!el) return
      el.value = ''
      el.click()
    },
    shouldImportOnServer(file) {
      const name = String(file?.name || '')
      if (file?.size >= 200 * 1024) return true
      return /RD物料|总需求|整包/i.test(name)
    },
    buildImportTips(parsed, rowCountKey = 'rowCount') {
      const rows = parsed[rowCountKey] ?? parsed.rows?.length ?? parsed.rows ?? 0
      const tips = [
        `工作表「${parsed.sheetName || 'BOM'}」`,
        `共 ${rows} 行`,
        `识别 ${parsed.matchedHeaders} 个表头列（表头在第 ${(parsed.headerRowIndex || 0) + 1} 行）`,
        `涉及机种 ${parsed.models ?? '—'} 个`
      ]
      if (parsed.skippedRows) tips.push(`跳过空行 ${parsed.skippedRows}`)
      return tips
    },
    async onImportFileChange(evt) {
      const file = evt?.target?.files?.[0]
      if (!file || this.importing) return
      const maxMb = 120
      if (file.size > maxMb * 1024 * 1024) {
        this.lastError =
          `文件约 ${Math.round(file.size / 1024 / 1024)}MB，超过 ${maxMb}MB 上限。`
          + '不会把整份 Excel 存进系统，只解析 BOM 清单行；请用整包导出或只另存「BOM清单&需求-DP」单页再导入。'
        if (evt?.target) evt.target.value = ''
        return
      }
      this.importing = true
      this.lastError = ''
      const server = this.shouldImportOnServer(file)
      try {
        let parsed
        let tips
        if (server) {
          ElMessage.info('大文件在后端解析（BOM清单&需求-DP），请稍候…')
          parsed = await importMpBomExcel(file, { preview: true })
          tips = this.buildImportTips(parsed)
        } else {
          const buf = await file.arrayBuffer()
          parsed = parseBomExcel(buf)
          const models = [
            ...new Set(
              parsed.rows.map((r) => String(r.modelName == null ? '' : r.modelName).trim()).filter(Boolean)
            )
          ]
          parsed = { ...parsed, models: models.length, rowCount: parsed.rows.length }
          tips = this.buildImportTips(parsed, 'rowCount')
        }
        let confirm = true
        try {
          await ElMessageBox.confirm(
            `${tips.join('；')}。导入将按「机种」覆盖你名下这些机种的旧 BOM 行并提交，确定继续？`,
            '确认导入',
            { type: 'warning', confirmButtonText: '导入并提交', cancelButtonText: '取消' }
          )
        } catch (e) {
          confirm = false
        }
        if (!confirm) return
        this.saving = true
        let res
        if (server) {
          res = await importMpBomExcel(file, { preview: false })
        } else {
          const buf = await file.arrayBuffer()
          const clientParsed = parseBomExcel(buf)
          res = await saveMpBom(clientParsed.rows)
        }
        if (res?.versionNo) this.versionNo = res.versionNo
        const rowN = res?.rows ?? parsed.rowCount ?? parsed.rows
        ElMessage.success(`已导入并提交 ${rowN} 行（${res?.models ?? parsed.models ?? '—'} 个机种）`)
        this.dirty = false
        await this.reload()
      } catch (e) {
        this.lastError = `导入失败：${readMpError(e)}`
      } finally {
        this.saving = false
        this.importing = false
        if (evt?.target) evt.target.value = ''
      }
    },
    async submit() {
      const current = this.$refs.sheet?.readRows?.()
      if (!current) {
        this.lastError = '表格尚未就绪'
        return
      }
      try {
        await ElMessageBox.confirm(
          '提交将用当前表格内容替换你名下的全部 BOM 维护数据，确定继续？',
          '确认提交',
          { type: 'warning', confirmButtonText: '确定提交', cancelButtonText: '取消' }
        )
      } catch (e) {
        return
      }
      this.saving = true
      this.lastError = ''
      try {
        const res = await saveMpBom(current)
        ElMessage.success(
          `已提交 ${res?.rows ?? 0} 行，版本号 ${res?.versionNo || this.versionNo || ''}`
        )
        if (res?.versionNo) this.versionNo = res.versionNo
        this.dirty = false
        await this.reload()
      } catch (e) {
        this.lastError = readMpError(e)
      } finally {
        this.saving = false
      }
    }
  }
}
</script>

<style scoped>
.mp-page {
  min-height: 100vh;
  background: linear-gradient(160deg, #f4f7fb 0%, #eef2f8 45%, #f8fafc 100%);
  padding: 20px 28px 32px;
}
.mp-shell { width: 100%; max-width: none; }
.mp-header { display: flex; justify-content: space-between; gap: 16px; margin-bottom: 16px; }
.mp-title { font-size: 24px; margin: 0 0 8px; }
.mp-sub { margin: 0; font-size: 13px; line-height: 1.6; color: #52616f; }
.mp-tags { display: flex; flex-direction: column; gap: 8px; align-items: flex-end; }
.mp-alert { margin-bottom: 12px; }
.mp-toolbar { display: flex; align-items: center; gap: 10px; margin-bottom: 12px; flex-wrap: wrap; }
.mp-hint { font-size: 12px; color: #6b7c8f; }
.mp-foot { margin-top: 10px; font-size: 12px; color: #7a8a99; line-height: 1.6; }
.mp-file-input { display: none; }
</style>