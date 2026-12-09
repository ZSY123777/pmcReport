<template>
  <div v-if="canUpload" class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div>
          <h1 class="pva-title">项目价值分析 · 基础表数据维护</h1>
          <p class="pva-sub">日常维护拆成独立功能入口：表导入、库内版本、锁板与权限等按需打开，避免一屏堆满。</p>
        </div>
        <div class="header-tags">
          <el-tag effect="plain" size="small">{{ mcScope }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动（8082）' }}
          </el-tag>
        </div>
      </header>

      <section class="pva-hub">
        <div class="hub-card hub-card--primary" @click="dlgMaintain = true">
          <span class="hub-icon hub-icon--primary">表</span>
          <div class="hub-text">
            <h3>表数据维护</h3>
            <p>按月 / 年度 / 一次性 Excel 导入</p>
          </div>
          <el-tag type="warning" effect="plain" size="small">本月 {{ versionNo }}</el-tag>
        </div>
        <div class="hub-card" @click="dlgStats = true">
          <span class="hub-icon">库</span>
          <div class="hub-text">
            <h3>库内版本</h3>
            <p>行数、版本号与导出</p>
          </div>
          <el-badge :value="stats.length || null" class="hub-badge" />
        </div>
        <div class="hub-card" @click="dlgAutoFetch = true">
          <span class="hub-icon hub-icon--fetch">抓</span>
          <div class="hub-text">
            <h3>共享目录自动抓取</h3>
            <p>BOM 等 NAS 定时 / 手动入库</p>
          </div>
        </div>
        <div class="hub-card" @click="openLockBoard">
          <span class="hub-icon hub-icon--lock">锁</span>
          <div class="hub-text">
            <h3>季度报告锁板</h3>
            <p>校验版本并生成季度汇总</p>
          </div>
          <el-tag v-if="lockPreview.canLock" type="success" size="small" effect="plain">可锁板</el-tag>
        </div>
        <div class="hub-card" @click="dlgFeeRules = true">
          <span class="hub-icon">规</span>
          <div class="hub-text">
            <h3>项目分布规则</h3>
            <p>季度 TOP 槽位配置</p>
          </div>
        </div>
        <div class="hub-card" @click="dlgAccess = true">
          <span class="hub-icon hub-icon--access">权</span>
          <div class="hub-text">
            <h3>权限释放</h3>
            <p>可看全部项目的用户名单</p>
          </div>
          <el-tag effect="plain" size="small">{{ viewAllUsers.length }} 人</el-tag>
        </div>
      </section>

      <section class="pva-toolbar pva-toolbar--slim">
        <h2 class="toolbar-title">快捷</h2>
        <div class="field">
          <span class="label">本月版本</span>
          <el-tag type="warning" effect="plain">{{ versionNo }}</el-tag>
        </div>
        <el-button type="primary" @click="dlgMaintain = true">打开表数据维护</el-button>
        <el-button :loading="statsRefreshing" @click="loadStats">刷新库内统计</el-button>
      </section>

      <el-dialog v-model="dlgAutoFetch" title="共享目录自动抓取" width="760px" align-center destroy-on-close class="pva-upload-dialog">
        <PvaAutoFetchPanel compact @imported="onAutoFetchImported" />
      </el-dialog>

      <PvaLockBoardDialog
        v-model="dlgLockBoard"
        v-model:lock-board-version="lockBoardVersion"
        :backend-ok="backendOk"
        :lock-preview="lockPreview"
        :lock-version-options="lockVersionOptions"
        :lock-board-loading="lockBoardLoading"
        @version-change="onLockBoardVersionChange"
        @lock="runLockBoard"
        @opened="refreshLockPreview"
      />

      <PvaFeeRulesDialog
        v-model="dlgFeeRules"
        v-model:fee-rule-year="feeRuleYear"
        :fee-proj-rules="feeProjRules"
        :fee-proj-rules-loaded="feeProjRulesLoaded"
        :fee-rule-saving="feeRuleSaving"
        :fee-rule-exporting="feeRuleExporting"
        :fee-rule-importing="feeRuleImporting"
        @opened="loadFeeProjRules"
        @year-change="loadFeeProjRules"
        @save="saveFeeProjRules"
        @export="exportFeeProjRulesExcel"
        @import-file="onFeeProjRulesFile"
        @refresh="loadFeeProjRules"
        @add-row="addFeeProjRuleRow"
        @remove-row="removeFeeProjRuleRow"
      />

      <PvaViewAllAccessDialog
        v-model="dlgAccess"
        v-model:view-all-add-name="viewAllAddName"
        :view-all-users="viewAllUsers"
        :view-all-candidates="viewAllCandidates"
        :view-all-can-edit="viewAllCanEdit"
        :view-all-saving="viewAllSaving"
        :current-mc-name="currentMcName"
        @add="addViewAll"
        @remove="removeViewAll"
      />

      <PvaMaintainDialog
        v-model="dlgMaintain"
        :version-no="versionNo"
        :upload-groups="uploadGroups"
        :uploading-all="uploadingAll"
        :can-upload-all="canUploadAll"
        @file-change="onFileChange"
        @file-remove="onFileRemove"
        @exceed="onExceed"
        @download-template="downloadTemplate"
        @upload-one="uploadOne"
        @upload-all="uploadAll"
      />

      <PvaStatsDialog
        v-model="dlgStats"
        :stats="stats"
        :refreshing="statsRefreshing"
        @opened="loadStats"
        @refresh="loadStats"
        @export="exportDb"
        @export-version="setExportVersion"
      />
    </div>
  </div>
  <div v-else class="pva-page">
    <div class="pva-shell">
      <div class="pva-denied">
        <h1 class="pva-title">项目价值分析 · 基础表数据维护</h1>
        <p v-if="!accessChecked">正在确认访问权限…</p>
        <template v-else>
          <p>当前账号没有「基础表数据维护」的操作权限。</p>
          <p class="pva-denied-hint">
            请在 系统与权限 → 权限矩阵 给该账号（或其角色）勾选「基础表数据维护」后重新进入本页。
          </p>
          <p v-if="accessError" class="pva-denied-error">{{ accessError }}</p>
        </template>
      </div>
    </div>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchPublicUsernames } from '@fileVaultAuth'
import { currentMc, loadMcScope } from '../../pvaShared/mc'
import {
  listPvaViewAllUsers,
  savePvaViewAllUsers,
  fetchPvaUploadAccess
} from '../../../modules/userManage/pvaViewAllApi'
import {
  checkPvaHealth,
  getPvaCurrentVersion,
  getPvaStats,
  importPvaExcel,
  downloadPvaTemplate,
  exportPvaTable,
  saveBlob,
  previewQuarterlyLockBoard,
  lockQuarterlyBoard,
  getFeeProjectDistRules,
  saveFeeProjectDistRules,
  exportFeeProjectDistRules,
  importFeeProjectDistRules
} from '../api/pva'
import PvaAutoFetchPanel from '../../pvaShared/PvaAutoFetchPanel.vue'
import PvaLockBoardDialog from '../components/PvaLockBoardDialog.vue'
import PvaFeeRulesDialog from '../components/PvaFeeRulesDialog.vue'
import PvaViewAllAccessDialog from '../components/PvaViewAllAccessDialog.vue'
import PvaMaintainDialog from '../components/PvaMaintainDialog.vue'
import PvaStatsDialog from '../components/PvaStatsDialog.vue'

import { currentMonthVersion } from '../../pvaShared/versions'

function currentVersion() {
  return currentMonthVersion()
}

function hiddenStatsRow(row) {
  const key = String(row?.tableKey || '')
  const table = String(row?.tableName || '')
  return (
    key === 'materialProject' || table === 'PVA_MaterialProject'
    || key === 'opoProject' || table === 'PVA_OpoProject'
  )
}

const MAINTAIN_MONTHLY = ['doWip', 'opo', 'rdInventory', 'rdConsume', 'rdWorkOrder', 'wip', 'pr', 'bomCatalog', 'evbBom', 'materialMaster']
const MAINTAIN_YEARLY = ['projectBudget']
const MAINTAIN_ONCE = ['doWipProject', 'projectList', 'materialCategory', 'plantWarehouse']
const STATS_ORDER = [...MAINTAIN_MONTHLY, ...MAINTAIN_YEARLY, ...MAINTAIN_ONCE]

function maintainMeta(tableKey) {
  if (MAINTAIN_YEARLY.includes(tableKey)) {
    return { maintain: 'yearly', maintainLabel: '年度' }
  }
  if (MAINTAIN_ONCE.includes(tableKey)) {
    return { maintain: 'once', maintainLabel: '一次性' }
  }
  return { maintain: 'monthly', maintainLabel: '按月' }
}

export default {
  name: 'PvaUploadHome',
  components: {
    PvaAutoFetchPanel,
    PvaLockBoardDialog,
    PvaFeeRulesDialog,
    PvaViewAllAccessDialog,
    PvaMaintainDialog,
    PvaStatsDialog
  },
  data() {
    return {
      dlgAutoFetch: false,
      dlgLockBoard: false,
      dlgFeeRules: false,
      dlgAccess: false,
      dlgMaintain: false,
      dlgStats: false,
      statsRefreshing: false,
      backendOk: false,
      versionNo: currentVersion(),
      lockPreview: { canLock: false, unifiedVersion: '', monthRange: '', message: '', eligibleVersions: [] },
      lockBoardVersion: '',
      lockBoardVersionTouched: false,
      lockBoardAutoPicking: false,
      lockBoardLoading: false,
      feeRuleYear: 2026,
      feeProjRules: [],
      feeProjRulesLoaded: false,
      feeRuleSaving: false,
      feeRuleExporting: false,
      feeRuleImporting: false,
      uploadingAll: false,
      stats: [],
      slots: [
        {
          key: 'doWip',
          label: 'DO工单明细',
          tableName: 'PVA_DoWip',
          hint: 'DO工单明细 / DO工单wip*.xlsx',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'opo',
          label: 'OPO',
          tableName: 'PVA_Opo',
          hint: 'OPO *.xlsx。项目（查询内存）：①B列上月 ②PO+料号+行项目 ③PR申请单号+料号 ④料号PR ⑤MTR。MC三列空则上月同PO行带出。已填或手改的不覆盖',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'rdInventory',
          label: 'RD库存',
          tableName: 'PVA_RdInventory',
          hint: 'RD库存*.xlsx。当月可不带项目名：①料号在BOM清册+EVB BOM取近六月需求最大项目 ②同料号对上月库存 ③PR ④MTR料号。归属/建议/消耗规则按上月+BOM/EVB口径自动填',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'bomCatalog',
          label: 'BOM清册',
          tableName: 'PVA_BomCatalog',
          hint: 'RD需求汇总.xlsx，Sheet「物料需求(RD)」：A~U 列原样；BOM料号匹配；6个月总需求=第1行精准分配+预分配各列动态求和（预分配段截止，遇DP止，列数随月份变），求和后四舍五入取整。版本号按上传月份 YYYYMM，只替换当月',
          file: null,
          loading: false,
          templateLoading: false,
          result: '',
          error: ''
        },
        {
          key: 'evbBom',
          label: 'EVB BOM',
          tableName: 'PVA_EvbBom',
          hint: 'EVBBOM.xlsx：固定列原样入库；月份列按从左到右 1,2,3… 竖存（MonthSort/MonthLabel/MonthQty）；Total→SixMonthDemand；项目名称与 MC 按项目号从项目清单带出。版本 YYYYMM，只替换当月',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'materialMaster',
          label: '物料主数据',
          tableName: 'SAP_MAINMATERIAL',
          hint: 'export*.XLSX（29列）：创建日期、物料号、版次、描述、一/二/三级品类等原样入库。三级品类供 OPO「物料组描述」；版本 YYYYMM，只替换当月',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'rdConsume',
          label: '研发物料消耗',
          tableName: 'PVA_RdConsume',
          hint: '研发物料消耗.xlsx：只读 sheet 名以 base 开头的页（如 base-2026，多个 base* 会合并）；透视/汇总 sheet 不导入。版本号按上传月上月 YYYYMM。上传成功会同步月度物耗',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'rdWorkOrder',
          label: '新研发工单明细',
          tableName: 'PVA_RdWorkOrder',
          hint: '新研发工单明细.xlsx；版本号按上传日期 YYYYMM，只替换当月',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'materialCategory',
          label: '品类表',
          tableName: 'PVA_MaterialCategory',
          hint: '品类表.xlsx：物料字段、物料分类、物料分类描述、物料组编号、物料组描述、品类。按物料字段关联库存品类；物料分类描述按「物料字段+物料分类」匹配，否则用库存 MaterialCategory2',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'plantWarehouse',
          label: '工厂仓库归属',
          tableName: 'PVA_PlantWarehouse',
          hint: '工厂、仓库、描述、归属。库存「归属」必须工厂+仓库同时命中此表（如 1000+W002→苏州），未命中留空，整表替换',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'wip',
          label: '工单WIP',
          tableName: 'PVA_Wip',
          hint: '工单 WIP Excel，按表头识别数据 sheet（不限文件名 / sheet 名）；项目代码=项目号，按项目清单关联',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'pr',
          label: 'PR',
          tableName: 'PVA_Pr',
          hint: 'PR.xls',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'doWipProject',
          label: 'DO工单对应项目',
          tableName: 'PVA_DoWipProject',
          hint: 'DO工单对应项目.xlsx。一次性维护，每次导入整表替换，无版本号',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'projectList',
          label: '项目清单',
          tableName: 'PVA_ProjectList',
          hint: '项目清单.xlsx。一次性维护，每次导入整表替换，无版本号',
          file: null,
          loading: false,
          result: '',
          error: ''
        },
        {
          key: 'projectBudget',
          label: '项目预算',
          tableName: 'PVA_ProjectBudget',
          hint: '表头：年份、项目、预算。年度维护，每次导入整表替换，无月版本',
          file: null,
          loading: false,
          result: '',
          error: ''
        }
      ],
      mcScope: '',
      currentMcName: '',
      uploadAllowed: false,
      accessChecked: false,
      accessError: '',
      viewAllCanEdit: false,
      viewAllUsers: [],
      viewAllAddName: '',
      viewAllSaving: false,
      publicUsernames: []
    }
  },
  computed: {
    canUpload() {
      return this.uploadAllowed
    },
    viewAllCandidates() {
      const taken = new Set(this.viewAllUsers.map((n) => String(n || '').trim().toLowerCase()))
      return this.publicUsernames.filter((name) => !taken.has(String(name || '').trim().toLowerCase()))
    },
    canUploadAll() {
      return this.slots.some((s) => s.file) && !this.uploadingAll
    },
    lockVersionOptions() {
      const list = this.lockPreview?.eligibleVersions
      if (!Array.isArray(list)) return []
      return list.map((v) => String(v || '').trim()).filter((v) => /^\d{6}$/.test(v))
    },
    uploadGroups() {
      const definitions = [
        {
          key: 'monthly',
          kicker: 'MONTHLY',
          title: '按月维护',
          description: '每月更新业务数据，导入后只替换当前版本。库存 / OPO 空白项目跟上月数据，再按 BOM清册补。',
          keys: ['doWip', 'opo', 'rdInventory', 'rdConsume', 'rdWorkOrder', 'wip', 'pr', 'bomCatalog', 'evbBom', 'materialMaster']
        },
        {
          key: 'yearly',
          kicker: 'YEARLY',
          title: '年度维护',
          description: '项目预算按年维护，导入后整表替换。',
          keys: ['projectBudget']
        },
        {
          key: 'once',
          kicker: 'ONE-TIME',
          title: '一次性维护',
          description: 'DO工单对应项目、项目清单、品类表、工厂仓库归属不常改，导入后整表替换。',
          keys: ['doWipProject', 'projectList', 'materialCategory', 'plantWarehouse']
        }
      ]
      return definitions.map((group) => ({
        ...group,
        slots: group.keys.map((key) => this.slots.find((slot) => slot.key === key)).filter(Boolean)
      }))
    }
  },
  async created() {
    // 权限以权限矩阵的 pvaUpload 页面为准：先问后端，再决定渲染还是提示无权。
    // 这里不再「无权限就跳首页」——裸根路径 / 被 nginx 直接 return 403，
    // 用户看到的 403 就是这么来的。没有权限时留在本页给出可读提示。
    await this.resolveUploadAccess()
  },
  async mounted() {
    if (!this.accessChecked) {
      await this.resolveUploadAccess()
    }
    if (!this.canUpload) return
    this.refreshMcScope()
    this.loadViewAll()
    await this.ping()
    this.loadStats()
    await this.loadFeeProjRules()
  },
  methods: {
    async resolveUploadAccess() {
      if (this.accessChecked) return this.uploadAllowed
      try {
        this.uploadAllowed = await fetchPvaUploadAccess()
      } catch (e) {
        this.uploadAllowed = false
        this.accessError = e?.response?.data?.message || e.message || '无法确认页面权限'
      } finally {
        this.accessChecked = true
      }
      return this.uploadAllowed
    },
    async refreshMcScope() {
      const scope = await loadMcScope()
      this.mcScope = scope.label
      this.currentMcName = scope.mc || currentMc()
      this.viewAllCanEdit = !!scope.viewAll
    },
    async loadViewAll() {
      try {
        const [granted, names] = await Promise.all([
          listPvaViewAllUsers(),
          fetchPublicUsernames().catch(() => [])
        ])
        this.viewAllUsers = Array.isArray(granted) ? granted : []
        this.publicUsernames = Array.isArray(names) ? names : names?.list || []
      } catch (e) {
        this.viewAllUsers = []
      }
    },
    async persistViewAll(next, successText) {
      this.viewAllSaving = true
      try {
        const saved = await savePvaViewAllUsers(next)
        this.viewAllUsers = Array.isArray(saved) ? saved : next
        await this.refreshMcScope()
        ElMessage.success(successText)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '保存失败')
        await this.loadViewAll()
      } finally {
        this.viewAllSaving = false
      }
    },
    addViewAll() {
      const name = String(this.viewAllAddName || '').trim()
      if (!name) {
        ElMessage.warning('请选择或输入用户名')
        return
      }
      const next = [...this.viewAllUsers]
      if (!next.some((item) => String(item).trim().toLowerCase() === name.toLowerCase())) {
        next.push(name)
      }
      this.viewAllAddName = ''
      this.persistViewAll(next, `已让「${name}」看全部`)
    },
    removeViewAll(name) {
      const next = this.viewAllUsers.filter((item) => item !== name)
      this.persistViewAll(next, `「${name}」改为仅本人 MC`)
    },
    async ping() {
      try {
        const res = await checkPvaHealth()
        this.backendOk = res.data?.code === 200
      } catch (e) {
        this.backendOk = false
      }
      try {
        const ver = await getPvaCurrentVersion()
        if (ver.data?.code === 200 && ver.data?.data?.versionNo) {
          this.versionNo = ver.data.data.versionNo
        }
      } catch (e) {
        this.versionNo = currentVersion()
      }
      await this.refreshLockPreview()
    },
    onLockBoardVersionChange() {
      this.lockBoardVersionTouched = true
      this.refreshLockPreview()
    },
    async refreshLockPreview() {
      try {
        const ver = String(this.lockBoardVersion || '').trim()
        const res = await previewQuarterlyLockBoard(ver || undefined)
        if (res.data?.code === 200 && res.data?.data) {
          this.lockPreview = res.data.data
          await this.syncLockBoardVersionWithEligible()
        }
      } catch (e) {
        this.lockPreview = {
          canLock: false,
          unifiedVersion: '',
          monthRange: '',
          message: e.response?.data?.message || e.message || '校验失败',
          eligibleVersions: this.lockPreview?.eligibleVersions || []
        }
      }
    },
    async syncLockBoardVersionWithEligible() {
      if (this.lockBoardAutoPicking) return
      const opts = this.lockVersionOptions
      const cur = String(this.lockBoardVersion || '').trim()
      if (cur && opts.length && !opts.includes(cur)) {
        this.lockBoardVersion = ''
        this.lockBoardVersionTouched = false
        ElMessage.warning(`${cur} 不是各锁板按月表都有的版本，请从下拉重选`)
        return
      }
      if (!this.lockBoardVersionTouched && !cur && opts.length === 1) {
        this.lockBoardAutoPicking = true
        this.lockBoardVersion = opts[0]
        try {
          await this.refreshLockPreview()
        } finally {
          this.lockBoardAutoPicking = false
        }
      }
    },
    async loadFeeProjRules() {
      if (!this.backendOk) {
        this.feeProjRulesLoaded = false
        return
      }
      this.feeProjRulesLoaded = false
      try {
        const res = await getFeeProjectDistRules(this.feeRuleYear)
        const body = res.data
        if (body?.code !== 200) {
          throw new Error(body?.message || '加载规则失败')
        }
        const list = Array.isArray(body.data) ? body.data : []
        this.feeProjRules = list.map((r) => ({
          id: r.Id ?? r.id,
          bucketLabel: r.BucketLabel ?? r.bucketLabel ?? '',
          topSort: r.TopSort ?? r.topSort ?? 1,
          projectSummary: r.ProjectSummary ?? r.projectSummary ?? '',
          projectMerge: r.ProjectMerge ?? r.projectMerge ?? '',
          remark: r.Remark ?? r.remark ?? ''
        }))
      } catch (e) {
        this.feeProjRules = []
        ElMessage.error(e.response?.data?.message || e.message || '加载规则失败')
      } finally {
        this.feeProjRulesLoaded = true
      }
    },
    addFeeProjRuleRow() {
      this.feeProjRules.push({
        bucketLabel: '1.6T&0.8T',
        topSort: 1,
        projectSummary: '',
        projectMerge: '',
        remark: ''
      })
    },
    removeFeeProjRuleRow(idx) {
      this.feeProjRules.splice(idx, 1)
    },
    async exportFeeProjRulesExcel() {
      this.feeRuleExporting = true
      try {
        const res = await exportFeeProjectDistRules(this.feeRuleYear)
        const blob = res.data
        saveBlob(blob, `PVA_QuarterlyFeePgRule_${this.feeRuleYear}.xlsx`)
        ElMessage.success('已导出')
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '导出失败')
      } finally {
        this.feeRuleExporting = false
      }
    },
    async onFeeProjRulesFile(upload) {
      const file = upload?.raw
      if (!file) return
      try {
        await ElMessageBox.confirm(
          `将用 Excel 内容覆盖 ${this.feeRuleYear} 年度全部项目分布规则，是否继续？`,
          '导入确认',
          { type: 'warning' }
        )
      } catch {
        return
      }
      this.feeRuleImporting = true
      try {
        const res = await importFeeProjectDistRules(this.feeRuleYear, file)
        if (res.data?.code === 200) {
          ElMessage.success(res.data.message || '导入成功')
          await this.loadFeeProjRules()
        }
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '导入失败')
      } finally {
        this.feeRuleImporting = false
      }
    },
    async saveFeeProjRules() {
      for (const r of this.feeProjRules) {
        if (!String(r.bucketLabel || '').trim()) {
          ElMessage.warning('产品组不能为空')
          return
        }
        if (!String(r.projectSummary || '').trim()) {
          ElMessage.warning('项目汇总不能为空')
          return
        }
        const ts = Number(r.topSort)
        if (!ts || ts < 1 || ts > 5) {
          ElMessage.warning('TOP排序须为 1~5')
          return
        }
      }
      this.feeRuleSaving = true
      try {
        const rows = this.feeProjRules.map((r) => ({
          bucketLabel: String(r.bucketLabel || '').trim(),
          topSort: Number(r.topSort) || 1,
          projectSummary: String(r.projectSummary || '').trim(),
          projectMerge: String(r.projectMerge || '').trim(),
          remark: String(r.remark || '').trim() || null
        }))
        const res = await saveFeeProjectDistRules(this.feeRuleYear, rows)
        if (res.data?.code === 200) {
          ElMessage.success('已保存项目分布规则')
          await this.loadFeeProjRules()
        }
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '保存失败')
      } finally {
        this.feeRuleSaving = false
      }
    },
    async runLockBoard() {
      const ver = String(this.lockBoardVersion || '').trim()
      const opts = this.lockVersionOptions
      if (!opts.includes(ver)) {
        ElMessage.warning('请从下拉选择各按月表均已有数据的 VersionNo')
        return
      }
      if (!this.lockPreview.canLock || !ver) {
        return
      }
      this.lockBoardLoading = true
      try {
        const res = await lockQuarterlyBoard(String(this.lockBoardVersion).trim())
        const d = res.data?.data
        const msg = res.data?.message || '锁板完成'
        const pr = d?.procResult || {}
        const detail = d
          ? `汇总 VersionNo=${d.unifiedVersion}，${d.summaryRowCount} 行`
              + (pr.InvVersionUsed ? `（库存快照 ${pr.InvVersionUsed}）` : '')
          : ''
        ElMessage.success(detail ? `${msg}：${detail}` : msg)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '锁板失败')
      } finally {
        this.lockBoardLoading = false
      }
    },
    openLockBoard() {
      this.dlgLockBoard = true
      this.refreshLockPreview()
    },
    onAutoFetchImported() {
      this.loadStats()
    },
    setExportVersion(row, version) {
      row.exportVersion = version
    },
    async loadStats() {
      this.statsRefreshing = true
      try {
        const res = await getPvaStats()
        if (res.data?.code === 200) {
          this.stats = (res.data.data || [])
            .filter((row) => !hiddenStatsRow(row))
            .map((row) => {
            const versions = row.versions || []
            return {
              ...row,
              ...maintainMeta(row.tableKey),
              exportVersion: row.useVersionNo && versions.length ? versions[0].versionNo : '',
              exporting: false
            }
          })
            .sort((a, b) => {
              const ia = STATS_ORDER.indexOf(a.tableKey)
              const ib = STATS_ORDER.indexOf(b.tableKey)
              return (ia < 0 ? 99 : ia) - (ib < 0 ? 99 : ib)
            })
        }
      } catch (e) {
        this.stats = []
      } finally {
        this.statsRefreshing = false
      }
      await this.refreshLockPreview()
    },
    onFileChange(slot, file) {
      slot.file = file.raw
      slot.result = ''
      slot.error = ''
    },
    onFileRemove(slot) {
      slot.file = null
    },
    onExceed() {
      ElMessage.warning('每个位置只能选一个文件')
    },
    async downloadTemplate(slot) {
      slot.templateLoading = true
      try {
        const res = await downloadPvaTemplate(slot.key)
        saveBlob(res.data, `${slot.label}_模板.xlsx`)
      } catch (e) {
        ElMessage.error((e.response?.data?.message || e.message || '导出模板失败'))
      } finally {
        slot.templateLoading = false
      }
    },
    async exportDb(row) {
      row.exporting = true
      try {
        const ver = row.useVersionNo ? row.exportVersion : ''
        const res = await exportPvaTable(row.tableKey, ver)
        const suffix = ver ? `_${ver}` : ''
        saveBlob(res.data, `${row.label}${suffix}.xlsx`)
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '导出失败')
      } finally {
        row.exporting = false
      }
    },
    formatResult(data) {
      const parts = [`写入 ${data.insertedRows} 行`]
      if (data.versionNo) {
        parts.push(`当月 ${data.versionNo}`)
      } else {
        parts.push('整表覆盖')
      }
      if (data.deletedRows) {
        parts.push(data.versionNo ? `替换当月旧数据 ${data.deletedRows} 行` : `替换旧数据 ${data.deletedRows} 行`)
      }
      if (data.sheetCount > 1) {
        parts.push(`${data.sheetCount} 个 sheet`)
      }
      parts.push(`${data.elapsedMs} ms`)
      if (data.materialCostSync) {
        parts.push(data.materialCostSync)
      }
      return parts.join(' · ')
    },
    async uploadOne(slot) {
      if (!slot.file) {
        return
      }
      slot.loading = true
      slot.result = ''
      slot.error = ''
      try {
        const res = await importPvaExcel(slot.key, slot.file)
        if (res.data?.code !== 200) {
          throw new Error(res.data?.message || '导入失败')
        }
        slot.result = this.formatResult(res.data.data)
        const syncMsg = res.data.data?.materialCostSync
        if (syncMsg && String(syncMsg).includes('失败')) {
          ElMessage.warning(`${slot.label} 已写入价值分析，但${syncMsg}`)
        } else {
          ElMessage.success(`${slot.label} 导入完成`)
        }
        await this.loadStats()
      } catch (e) {
        const msg = e.response?.data?.message || e.message || '导入失败'
        slot.error = msg
        ElMessage.error(`${slot.label}：${msg}`)
      } finally {
        slot.loading = false
      }
    },
    async uploadAll() {
      const targets = this.slots.filter((s) => s.file)
      if (!targets.length) {
        ElMessage.warning('请至少选择一个 Excel')
        return
      }
      this.uploadingAll = true
      try {
        for (const slot of targets) {
          await this.uploadOne(slot)
        }
      } finally {
        this.uploadingAll = false
      }
    }
  }
}
</script>

<style scoped>
.pva-page {
  min-height: 100vh;
  background:
    radial-gradient(circle at 8% 0%, rgba(64, 158, 255, .12), transparent 28%),
    #f4f7fb;
  padding: 28px;
}

.pva-shell {
  max-width: 1180px;
  margin: 0 auto;
}

.pva-header {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 16px;
  margin-bottom: 20px;
}
.header-tags { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }

.pva-title {
  font-size: 22px;
  font-weight: 650;
  color: #1f2328;
}

.pva-sub {
  margin-top: 6px;
  color: #606266;
  font-size: 13px;
}

.pva-denied {
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 14px;
  padding: 28px 30px;
  box-shadow: 0 5px 18px rgba(31, 56, 88, .05);
  color: #606266;
  font-size: 14px;
  line-height: 1.9;
}

.pva-denied-hint {
  color: #909399;
  font-size: 13px;
}

.pva-denied-error {
  color: #f56c6c;
  font-size: 13px;
  word-break: break-all;
}

.pva-hub {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 14px;
  margin-bottom: 20px;
}

.hub-card {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 16px 18px;
  background: #fff;
  border: 1px solid #e6edf5;
  border-radius: 14px;
  cursor: pointer;
  transition: transform .15s ease, box-shadow .15s ease, border-color .15s ease;
  box-shadow: 0 4px 14px rgba(31, 56, 88, .04);
}

.hub-card:hover {
  transform: translateY(-2px);
  border-color: #c6d8ec;
  box-shadow: 0 10px 24px rgba(31, 56, 88, .08);
}

.hub-card--primary {
  border-color: #b3d8ff;
  background: linear-gradient(135deg, #f5f9ff 0%, #fff 55%);
}

.hub-icon {
  flex: none;
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 15px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(135deg, #6b7b91, #4a5f7f);
}

.hub-icon--primary { background: linear-gradient(135deg, #409eff, #337ecc); }
.hub-icon--fetch { background: linear-gradient(135deg, #2563eb, #1d4ed8); }
.hub-icon--lock { background: linear-gradient(135deg, #e6a23c, #cf9236); }
.hub-icon--access { background: linear-gradient(135deg, #67c23a, #529b2e); }

.hub-text {
  flex: 1;
  min-width: 0;
}

.hub-text h3 {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: #25364d;
}

.hub-text p {
  margin: 4px 0 0;
  font-size: 12px;
  color: #8692a3;
  line-height: 1.4;
}

.hub-badge {
  flex: none;
}

.pva-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 12px;
  padding: 14px 18px;
  margin-bottom: 24px;
  box-shadow: 0 5px 18px rgba(31, 56, 88, .05);
}

.pva-toolbar--slim {
  margin-bottom: 8px;
}

.toolbar-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: #606266;
  margin-right: 4px;
}

.field {
  display: flex;
  align-items: center;
  gap: 8px;
}

.label {
  font-size: 13px;
  color: #606266;
}

.hint {
  font-size: 12px;
  color: #909399;
}

:deep(.pva-upload-dialog .el-dialog__body) {
  padding-top: 8px;
}

:deep(.pva-upload-dialog--wide) {
  max-width: 1100px;
}

@media (max-width: 960px) {
  .pva-hub {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 560px) {
  .pva-page {
    padding: 16px;
  }

  .pva-hub {
    grid-template-columns: 1fr;
  }
}
</style>
