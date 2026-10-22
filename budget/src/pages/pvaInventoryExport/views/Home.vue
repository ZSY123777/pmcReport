<template>
  <div class="exp-page">
    <div class="exp-shell">
      <header class="exp-header">
        <div>
          <h1>项目价值分析 · SAP 库存明细导出</h1>
          <p>
            导出内容与「数据查询 → SAP库存值明细」一致（含项目匹配、消耗规则、是否策略、PM/MC/PC 等），
            并按当前登录 MC/PC 过滤。修改 Excel 后在此导入，仅更新可编辑列。
            <strong>仅当月 VersionNo 可导入/提交</strong>，上月及更早版本只读导出（无提交按钮）。
          </p>
        </div>
      </header>

      <el-card class="exp-card" shadow="never">
        <div class="exp-toolbar">
          <el-tag effect="plain">{{ mcScope }}</el-tag>
          <span class="label">VersionNo</span>
          <el-select v-model="versionNo" filterable size="default" class="ver">
            <el-option v-for="v in versionOptions" :key="v" :label="v" :value="v" />
          </el-select>
          <el-button type="primary" :loading="exporting" @click="doExport">
            导出 SAP 库存明细
          </el-button>
          <el-upload v-if="canEdit && versionEditable" :show-file-list="false" accept=".xlsx,.xlsm,.xls" :auto-upload="false" :on-change="onImportPick">
            <el-button type="warning" :loading="importing">导入修改后的 Excel</el-button>
          </el-upload>
          <el-tag v-else-if="!canEdit" effect="plain" type="info">只读账号不可导入</el-tag>
          <el-tag v-else effect="plain" type="info">历史版本只读，不可导入</el-tag>
        </div>

        <el-alert v-if="error" type="error" :title="error" show-icon :closable="false" class="exp-alert" />

        <div class="exp-rules">
          <h3>可修改列（其余列导入时忽略）</h3>
          <ul>
            <li><strong>项目</strong> — 修改后自动带出项目号、PM、MC、PC</li>
            <li><strong>物料归属、处理建议、公用/专用、备注、消耗规则、消耗原因备注</strong></li>
          </ul>
          <h3>只读（系统自动计算，请勿在 Excel 中改）</h3>
          <ul>
            <li><strong>是否策略</strong> — 库位 = 9039 时为「是」，否则「否」</li>
            <li><strong>PM、MC、PC、项目号</strong> — 随项目从项目清单带出</li>
          </ul>
          <p class="hint">
            当月导出为 .xlsm，表头含 <strong>提交改动 / 全部提交</strong> 按钮（需启用宏；看全部账号只读）。
            上月及更早版本导出为只读 .xlsx，不含提交按钮。
            也可在
            <a href="/pvaInventoryEdit/" target="_blank">库存明细维护</a>
            页在线编辑或本页导入。
          </p>
        </div>

        <div v-if="lastImport" class="exp-result">
          <strong>最近导入：</strong>
          修改 {{ lastImport.updated || 0 }} 行，提交 {{ lastImport.submitted ?? lastImport.updated ?? 0 }} 行
          <span v-if="lastImport.errors && lastImport.errors.length" class="err">
            · {{ lastImport.errors.slice(0, 2).join('；') }}
          </span>
        </div>
      </el-card>
    </div>
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import { exportInventoryReport, getPvaStats, importInventoryReport } from '../api/pva'
import { currentMc, loadMcScope } from '../../pvaShared/mc'
import { collectVersionOptions, isEditableInventoryVersion } from '../../pvaShared/versions'
import { filenameFromResponse, inventoryXlsmFallbackName, inventoryXlsxFallbackName } from '../../pvaShared/download'

function currentVersion() {
  const now = new Date()
  now.setDate(1)
  now.setMonth(now.getMonth() - 1)
  return `${now.getFullYear()}${String(now.getMonth() + 1).padStart(2, '0')}`
}

export default {
  name: 'PvaInventoryExportHome',
  data() {
    return {
      mcScope: '',
      canEdit: false,
      error: '',
      versionNo: currentVersion(),
      versionOptions: [],
      exporting: false,
      importing: false,
      lastImport: null
    }
  },
  computed: {
    versionEditable() {
      return isEditableInventoryVersion(this.versionNo)
    }
  },
  mounted() {
    this.refreshMcScope()
    this.loadVersions()
  },
  methods: {
    async refreshMcScope() {
      const scope = await loadMcScope()
      this.mcScope = scope.label
      this.canEdit = !!scope.canEdit
      if (!currentMc()) {
        this.error = '未登录，请先登录后再导出/导入'
      }
    },
    async loadVersions() {
      try {
        const res = await getPvaStats()
        const picked = collectVersionOptions(res.data?.data || [])
        this.versionOptions = (picked.options || []).map((o) => o.value)
        if (picked.preferred) this.versionNo = picked.preferred
      } catch {
        this.versionOptions = [this.versionNo]
      }
    },
    async doExport() {
      if (!currentMc()) {
        ElMessage.warning('未登录，无法导出')
        return
      }
      this.exporting = true
      this.error = ''
      try {
        const res = await exportInventoryReport(this.versionNo)
        const macro = this.versionEditable
        const blob = new Blob([res.data], {
          type: macro
            ? 'application/vnd.ms-excel.sheet.macroEnabled.12'
            : 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'
        })
        const url = URL.createObjectURL(blob)
        const a = document.createElement('a')
        a.href = url
        a.download = filenameFromResponse(res, macro ? inventoryXlsmFallbackName() : inventoryXlsxFallbackName())
        a.click()
        URL.revokeObjectURL(url)
        ElMessage.success(macro ? '已导出，请修改可编辑列后导入' : '已导出只读 Excel（历史版本）')
      } catch (e) {
        this.error = e.response?.data?.message || e.message || '导出失败'
        ElMessage.error(this.error)
      } finally {
        this.exporting = false
      }
    },
    async onImportPick(upload) {
      const file = upload?.raw
      if (!file) return
      if (!this.canEdit || !this.versionEditable) {
        ElMessage.warning(this.versionEditable ? '当前账号仅可查看，不能导入' : '历史版本只读，不能导入')
        return
      }
      this.importing = true
      this.error = ''
      try {
        const res = await importInventoryReport(this.versionNo, file)
        const data = res.data?.data || {}
        this.lastImport = data
        const foreign = data.skippedForeign || 0
        ElMessage.success(
          `${res.data?.message || '导入完成'}：修改 ${data.updated || 0} 行，提交 ${data.submitted ?? data.updated ?? 0} 行`
          + (foreign ? `，${foreign} 个黄列因他人已提交未覆盖` : '')
        )
        if (data.errors && data.errors.length) {
          ElMessage.warning(data.errors.slice(0, 3).join('；'))
        }
      } catch (e) {
        this.error = e.response?.data?.message || e.message || '导入失败'
        ElMessage.error(this.error)
      } finally {
        this.importing = false
      }
    }
  }
}
</script>

<style scoped>
.exp-page {
  min-height: 100vh;
  background: #f4f7fb;
  color: #1e3a4c;
  font-family: 'PingFang SC', 'Microsoft YaHei', sans-serif;
}
.exp-shell { max-width: 920px; margin: 0 auto; padding: 24px 20px; }
.exp-header h1 { margin: 0 0 8px; font-size: 24px; }
.exp-header p { margin: 0; color: #5b7384; font-size: 14px; line-height: 1.6; }
.exp-card { margin-top: 20px; border: 1px solid #d7e1ea; }
.exp-toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 16px; }
.label { color: #5b7384; font-size: 13px; }
.ver { width: 130px; }
.exp-alert { margin-bottom: 16px; }
.exp-rules h3 { margin: 16px 0 8px; font-size: 14px; color: #3d5566; }
.exp-rules h3:first-child { margin-top: 0; }
.exp-rules ul { margin: 0 0 8px 18px; padding: 0; font-size: 13px; line-height: 1.7; color: #4a6275; }
.exp-rules .hint { margin: 12px 0 0; font-size: 13px; color: #7a8d9b; }
.exp-rules a { color: #1d6fa8; }
.exp-result { margin-top: 16px; padding-top: 12px; border-top: 1px solid #e8eef3; font-size: 13px; color: #4a6275; }
.exp-result .err { color: #c47a12; }
</style>
