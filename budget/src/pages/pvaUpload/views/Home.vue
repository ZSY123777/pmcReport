<template>
  <div v-if="canUpload" class="pva-page">
    <div class="pva-shell">
      <header class="pva-header">
        <div>
          <h1 class="pva-title">项目价值分析 · 原始表上传</h1>
          <p class="pva-sub">Excel 分别写入对应表。按月表用上传时间生成版本号（如 202609），只替换当月。BOM清册、DO工单对应项目、项目清单、材料分类一次性整表替换；项目预算按年维护、整表替换。库存 / OPO 项目跟上月数据与 BOM清册，不再维护物料号项目、OPO项目。</p>
        </div>
        <div class="header-tags">
          <el-tag effect="plain" size="small">{{ mcScope }}</el-tag>
          <el-tag :type="backendOk ? 'success' : 'danger'" effect="plain" size="small">
            {{ backendOk ? 'pva-service 已连接' : 'pva-service 未启动（8082）' }}
          </el-tag>
        </div>
      </header>

      <PvaAutoFetchPanel @imported="loadStats" />

      <section class="pva-toolbar">
        <div class="field">
          <span class="label">本月版本</span>
          <el-tag type="warning" effect="plain">{{ versionNo }}</el-tag>
          <span class="hint">由上传时间生成，再次导入只覆盖这一版</span>
        </div>
        <el-button type="primary" :loading="uploadingAll" :disabled="!canUploadAll" @click="uploadAll">
          {{ uploadingAll ? '导入中…' : '全部导入' }}
        </el-button>
        <el-button text @click="loadStats">刷新库内统计</el-button>
      </section>

      <section v-if="backendOk" class="pva-lock-board" :class="{ 'pva-lock-board--warn': !lockPreview.canLock && lockPreview.message }">
        <div class="field lock-board-head">
          <span class="label">季度报告锁板</span>
          <el-select
            v-model="lockBoardVersion"
            filterable
            clearable
            :placeholder="lockVersionOptions.length ? '选择 YYYYMM' : '无共有版本'"
            size="small"
            style="width: 148px"
            :disabled="!lockVersionOptions.length"
            @change="onLockBoardVersionChange"
          >
            <el-option v-for="v in lockVersionOptions" :key="v" :label="v" :value="v" />
          </el-select>
          <span class="hint">下拉仅列出锁板校验涉及的<strong>全部按月表都有数据</strong>的 VersionNo；须先选版本再看下方行数，绿字可锁板后再点按钮。</span>
        </div>
        <p v-if="lockPreview.message" class="lock-warn-text" :class="{ 'lock-ok-text': lockPreview.canLock }">
          {{ lockPreview.message }}
        </p>
        <table v-if="(lockPreview.tables || []).length && lockBoardVersion" class="lock-board-table">
          <thead>
            <tr>
              <th>按月表</th>
              <th>库内最新</th>
              <th>VersionNo={{ lockBoardVersion }}</th>
              <th>行数</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(row, idx) in lockPreview.tables" :key="idx" :class="{ 'lock-row-bad': !row.ok }">
              <td>{{ row.label }}</td>
              <td>{{ row.maxVersion || '—' }}</td>
              <td>{{ row.resolvedVersion || '—' }}</td>
              <td>{{ row.rowsAtMonth ?? 0 }}</td>
            </tr>
          </tbody>
        </table>
        <el-button
          type="warning"
          :disabled="!lockPreview.canLock || !lockBoardVersion"
          :loading="lockBoardLoading"
          @click="runLockBoard"
        >
          {{ lockBoardLoading ? '锁板中…' : '锁板（生成 Y26 季度汇总）' }}
        </el-button>
      </section>

      <section v-if="backendOk" class="pva-fee-proj-rules">
        <div class="field lock-board-head">
          <span class="label">项目分布 · 规则（PVA_QuarterlyFeePgRule）</span>
          <el-input-number v-model="feeRuleYear" :min="2020" :max="2099" size="small" controls-position="right" @change="loadFeeProjRules" />
          <span class="hint">每行一个 TOP 槽位：产品组 + TOP 1~5 + 项目汇总 + 项目合并（|| 分隔）。Excel 导入会<strong>整表替换</strong>当前预算年。未配置的产品组锁板仍自动 TOP。</span>
        </div>
        <div class="fee-rule-toolbar">
          <el-button size="small" type="primary" :loading="feeRuleSaving" @click="saveFeeProjRules">保存本预算年</el-button>
          <el-button size="small" :loading="feeRuleExporting" @click="exportFeeProjRulesExcel">导出 Excel</el-button>
          <el-upload
            :auto-upload="false"
            :show-file-list="false"
            accept=".xlsx,.xls"
            :disabled="feeRuleImporting"
            @change="onFeeProjRulesFile"
          >
            <el-button size="small" :loading="feeRuleImporting">导入 Excel（全表替换）</el-button>
          </el-upload>
          <el-button size="small" text @click="loadFeeProjRules">刷新</el-button>
          <el-button size="small" text @click="addFeeProjRuleRow">加一行</el-button>
        </div>
        <el-table
          :data="feeProjRules"
          size="small"
          border
          style="width: 100%; max-width: 1200px"
          :empty-text="feeProjRulesLoaded ? `预算年 ${feeRuleYear} 暂无规则，可导入 Excel 或点「加一行」` : '加载中…'"
        >
          <el-table-column prop="bucketLabel" label="产品组" min-width="118">
            <template #default="{ row }">
              <el-input
                v-model="row.bucketLabel"
                size="small"
                placeholder="1.6T&0.8T；800G 或 AOC 均并入 800G&AOC"
              />
            </template>
          </el-table-column>
          <el-table-column prop="topSort" label="TOP排序" width="96" align="center">
            <template #default="{ row }">
              <el-input-number v-model="row.topSort" size="small" :min="1" :max="5" controls-position="right" style="width: 72px" />
            </template>
          </el-table-column>
          <el-table-column prop="projectSummary" label="项目汇总" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.projectSummary" size="small" placeholder="1.6T 2XGR4" />
            </template>
          </el-table-column>
          <el-table-column prop="projectMerge" label="项目合并（||）" min-width="320">
            <template #default="{ row }">
              <el-input
                v-model="row.projectMerge"
                size="small"
                type="textarea"
                :autosize="{ minRows: 1, maxRows: 4 }"
                placeholder="与分析汇总项目名一致，多个用 || 连接（勿用换行），例：项目A/TH||项目B/TH"
              />
            </template>
          </el-table-column>
          <el-table-column prop="remark" label="备注" min-width="100">
            <template #default="{ row }">
              <el-input v-model="row.remark" size="small" />
            </template>
          </el-table-column>
          <el-table-column label="" width="64" align="center">
            <template #default="{ $index }">
              <el-button text type="danger" size="small" @click="removeFeeProjRuleRow($index)">删</el-button>
            </template>
          </el-table-column>
        </el-table>
      </section>

      <section class="pva-view-all">
        <div class="section-heading">
          <div>
            <div class="section-kicker">ACCESS</div>
            <h2>谁可以看全部项目</h2>
            <p>加进去的人看全部 MC；没加的人只看项目清单里 MC 等于自己用户名的项目。</p>
          </div>
          <span class="section-count">{{ viewAllUsers.length }} 人</span>
        </div>
        <div class="view-all-body">
          <el-tag
            v-for="name in viewAllUsers"
            :key="name"
            class="view-all-tag"
            :closable="viewAllCanEdit && name !== currentMcName"
            @close="removeViewAll(name)"
          >
            {{ name }}
          </el-tag>
          <div v-if="viewAllCanEdit" class="view-all-add">
            <el-select
              v-model="viewAllAddName"
              filterable
              allow-create
              default-first-option
              clearable
              size="small"
              placeholder="选择或输入用户名"
              style="width: 220px"
            >
              <el-option v-for="name in viewAllCandidates" :key="name" :label="name" :value="name" />
            </el-select>
            <el-button type="primary" size="small" :loading="viewAllSaving" @click="addViewAll">加入</el-button>
          </div>
          <p v-else class="view-all-tip">你当前只能看自己的项目。需要看全部时，让已授权的人把你加进这份名单。</p>
        </div>
      </section>

      <div v-for="group in uploadGroups" :key="group.key" class="upload-section">
        <div class="section-heading">
          <div>
            <div class="section-kicker">{{ group.kicker }}</div>
            <h2>{{ group.title }}</h2>
            <p>{{ group.description }}</p>
          </div>
          <span class="section-count">{{ group.slots.length }} 项</span>
        </div>
        <div class="pva-grid">
          <el-card
            v-for="slot in group.slots"
            :key="slot.key"
            shadow="never"
            class="pva-card"
            :class="'card-' + group.key"
          >
            <div class="card-topline">
              <span class="card-dot"></span>
              <div class="card-title">{{ slot.label }}</div>
            </div>
            <p class="card-hint">{{ slot.hint }}</p>
            <div class="card-file-row">
              <el-upload
                :ref="'upload-' + slot.key"
                :auto-upload="false"
                :show-file-list="true"
                :limit="1"
                accept=".xlsx,.xls"
                :on-change="(file) => onFileChange(slot, file)"
                :on-remove="() => onFileRemove(slot)"
                :on-exceed="onExceed"
              >
                <el-button size="small">选择 Excel</el-button>
              </el-upload>
              <el-button size="small" text type="primary" :loading="slot.templateLoading" @click="downloadTemplate(slot)">
                导出模板
              </el-button>
            </div>
            <div class="card-actions">
              <el-button
                type="success"
                size="small"
                :loading="slot.loading"
                :disabled="!slot.file || uploadingAll"
                @click="uploadOne(slot)"
              >
                导入此表
              </el-button>
            </div>
            <p v-if="slot.result" class="card-result">{{ slot.result }}</p>
            <p v-if="slot.error" class="card-error">{{ slot.error }}</p>
          </el-card>
        </div>
      </div>

      <section v-if="stats.length" class="pva-stats">
        <h2>库内版本</h2>
        <el-table :data="stats" size="small" border>
          <el-table-column prop="label" label="表" width="140" />
          <el-table-column prop="maintainLabel" label="维护方式" width="110" />
          <el-table-column prop="totalRows" label="总行数" width="100" />
          <el-table-column label="版本明细" min-width="220">
            <template #default="{ row }">
              <span v-if="row.error" class="stats-warn">{{ row.error }}</span>
              <span v-else-if="!row.useVersionNo">
                {{ row.totalRows ? ('整表 · ' + row.totalRows + ' 行') : '暂无数据' }}
              </span>
              <span v-else-if="!row.versions || !row.versions.length">暂无数据</span>
              <span v-else>
                <el-tag
                  v-for="v in row.versions"
                  :key="v.versionNo"
                  size="small"
                  class="ver-tag"
                >{{ v.versionNo }} · {{ v.rowCnt }} 行</el-tag>
              </span>
            </template>
          </el-table-column>
          <el-table-column label="导出" width="260" align="center">
            <template #default="{ row }">
              <div class="stats-export">
                <el-select
                  v-if="row.useVersionNo && row.versions && row.versions.length"
                  v-model="row.exportVersion"
                  size="small"
                  placeholder="选择版本"
                  style="width: 120px"
                >
                  <el-option
                    v-for="v in row.versions"
                    :key="v.versionNo"
                    :label="v.versionNo + ' · ' + v.rowCnt + ' 行'"
                    :value="v.versionNo"
                  />
                </el-select>
                <span v-else-if="row.useVersionNo" class="stats-export-hint">无版本</span>
                <span v-else class="stats-export-hint">全部</span>
                <el-button
                  type="primary"
                  size="small"
                  :loading="row.exporting"
                  :disabled="!row.totalRows || (row.useVersionNo && !row.exportVersion)"
                  @click="exportDb(row)"
                >
                  导出
                </el-button>
              </div>
            </template>
          </el-table-column>
        </el-table>
      </section>
    </div>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import { fetchPublicUsernames } from '@fileVaultAuth'
import { currentMc, loadMcScope } from '../../pvaShared/mc'
import { listPvaViewAllUsers, savePvaViewAllUsers } from '../../../modules/userManage/pvaViewAllApi'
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
  components: { PvaAutoFetchPanel },
  data() {
    return {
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
          hint: 'RD需求汇总.xlsx，Sheet「物料需求(RD)」：A~U 列原样；BOM料号匹配；6个月总需求=第1行精准分配+预分配各列动态求和（遇DP止，列数随月份变），求和后四舍五入取整。版本号按上传月份 YYYYMM，只替换当月',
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
          hint: '研发物料消耗.xlsx，按表头识别 sheet（不限 sheet 名，可多 sheet）；版本号按上传日期 YYYYMM，只替换当月',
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
      viewAllCanEdit: false,
      viewAllUsers: [],
      viewAllAddName: '',
      viewAllSaving: false,
      publicUsernames: []
    }
  },
  computed: {
    canUpload() {
      const name = String(currentMc() || this.currentMcName || '').trim().toLowerCase()
      return name === '赵永晓'.toLowerCase() || name === 'admin'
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
  created() {
    if (!this.canUpload) {
      const home = '/'
      if (window.top && window.top !== window) {
        window.top.location.replace(home)
      } else {
        window.location.replace(home)
      }
    }
  },
  async mounted() {
    if (!this.canUpload) return
    this.refreshMcScope()
    this.loadViewAll()
    await this.ping()
    this.loadStats()
    await this.loadFeeProjRules()
  },
  methods: {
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
    async loadStats() {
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
        ElMessage.success(`${slot.label} 导入完成`)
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

.pva-toolbar,
.pva-lock-board {
  display: flex;
  align-items: center;
  gap: 16px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 12px;
  padding: 14px 18px;
  margin-bottom: 24px;
  box-shadow: 0 5px 18px rgba(31, 56, 88, .05);
}

.pva-lock-board {
  flex-wrap: wrap;
}

.pva-lock-board--warn {
  flex-direction: column;
  align-items: flex-start;
  gap: 8px;
}

.pva-lock-board--warn .lock-warn-text {
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
  color: #e6a23c;
}

.pva-lock-board .lock-board-head {
  flex: 1 1 auto;
  flex-wrap: wrap;
}

.pva-lock-board .lock-warn-text {
  flex: 1 1 100%;
  margin: 0;
  font-size: 13px;
  line-height: 1.5;
}

.pva-lock-board .lock-ok-text {
  color: #67c23a;
}

.lock-board-table {
  flex: 1 1 100%;
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
}

.lock-board-table th,
.lock-board-table td {
  border: 1px solid #ebeef5;
  padding: 4px 8px;
  text-align: left;
}

.lock-board-table th {
  background: #f5f7fa;
  color: #606266;
}

.lock-board-table tr.lock-row-bad td {
  color: #e6a23c;
}

.pva-fee-proj-rules {
  display: flex;
  flex-direction: column;
  gap: 10px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 12px;
  padding: 14px 18px;
  margin-bottom: 24px;
  box-shadow: 0 5px 18px rgba(31, 56, 88, .05);
}

.pva-fee-proj-rules .lock-board-head {
  align-items: flex-start;
}

.pva-fee-proj-rules .hint {
  flex: 1 1 100%;
  font-size: 12px;
  color: #909399;
  line-height: 1.45;
}

.fee-rule-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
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

.upload-section {
  margin-bottom: 28px;
}

.section-heading {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 12px;
  padding: 0 4px;
}

.section-kicker {
  color: #8a96a8;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: .14em;
  margin-bottom: 3px;
}

.section-heading h2 {
  margin: 0;
  color: #25364d;
  font-size: 18px;
  font-weight: 700;
}

.section-heading p {
  margin: 5px 0 0;
  color: #8692a3;
  font-size: 12px;
}

.section-count {
  flex: none;
  color: #6b7b91;
  background: #eaf0f7;
  border-radius: 20px;
  padding: 5px 10px;
  font-size: 12px;
}

.pva-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 14px;
}

.pva-card {
  min-height: 218px;
  border: 1px solid #e6edf5;
  border-radius: 12px;
  transition: transform .2s ease, box-shadow .2s ease;
}

.pva-card:hover {
  transform: translateY(-2px);
  box-shadow: 0 8px 22px rgba(31, 56, 88, .09);
}

.card-topline {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #409eff;
}

.card-yearly .card-dot {
  background: #e6a23c;
}

.card-once .card-dot {
  background: #67c23a;
}

.card-title {
  font-size: 16px;
  font-weight: 650;
}

.card-monthly :deep(.el-card__body) {
  border-top: 2px solid rgba(64, 158, 255, .5);
}

.card-yearly :deep(.el-card__body) {
  border-top: 2px solid rgba(230, 162, 60, .55);
}

.card-once :deep(.el-card__body) {
  border-top: 2px solid rgba(103, 194, 58, .55);
}

.card-hint {
  margin: 8px 0 12px;
  font-size: 12px;
  color: #909399;
}

.card-file-row {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.card-actions {
  margin-top: 12px;
}

.card-result {
  margin-top: 10px;
  font-size: 12px;
  color: #67c23a;
}

.card-error {
  margin-top: 10px;
  font-size: 12px;
  color: #f56c6c;
}

.pva-stats {
  margin-top: 20px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px;
}

.pva-view-all {
  margin: 8px 0 20px;
  background: #fff;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  padding: 16px;
}
.view-all-body {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.view-all-tag {
  margin: 0;
}
.view-all-add {
  display: flex;
  gap: 8px;
  align-items: center;
}
.view-all-tip {
  margin: 0;
  font-size: 13px;
  color: #909399;
}
.pva-stats h2 {
  font-size: 15px;
  margin-bottom: 12px;
}

.ver-tag {
  margin: 0 6px 6px 0;
}

.stats-export {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
}

.stats-export-hint {
  color: #909399;
  font-size: 12px;
}

.stats-warn {
  color: #e6a23c;
  font-size: 12px;
}

@media (max-width: 800px) {
  .pva-page {
    padding: 16px;
  }

  .section-heading {
    align-items: flex-start;
  }

  .pva-grid {
    grid-template-columns: 1fr;
  }
}
</style>
