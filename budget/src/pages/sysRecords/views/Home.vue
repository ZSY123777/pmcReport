<template>
  <FileVaultAuthShell
    class="sr-cockpit-shell"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="系统记录中心"
    login-title="系统记录登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="sr">
      <div class="sr-bg" aria-hidden="true" />

      <div v-if="!authenticated" class="sr-placeholder" />
      <template v-else>
        <div v-loading="loading" class="sr-body">
          <!-- 顶栏 -->
          <header class="sr-head">
            <div class="sr-brand">
              <span class="sr-brand-mark" aria-hidden="true" />
              <div>
                <p>运行态势驾驶舱</p>
              </div>
            </div>
            <span class="sr-clock">{{ nowText }}</span>
            <div class="sr-head-right">
              <button type="button" class="sr-btn ghost" :disabled="healthLoading" @click="loadHealth">探活</button>
              <button type="button" class="sr-btn primary" :disabled="loading" @click="refreshAll">刷新</button>
            </div>
          </header>

          <!-- 简略可点模块（不占主视觉） -->
          <nav class="sr-nav" aria-label="模块切换">
            <div class="sr-nav-group">
              <button
                v-for="c in fleetNav"
                :key="c.key"
                type="button"
                class="sr-pill"
                :class="[c.ok ? 'ok' : 'bad', { active: panel === 'health' && healthKey === c.key }]"
                @click="selectHealth(c.key)"
              >
                <i class="sr-dot" aria-hidden="true" />
                <em>{{ c.short }}</em>
                <b>{{ c.value }}</b>
              </button>
            </div>
            <span class="sr-nav-sep" aria-hidden="true" />
            <div class="sr-nav-group">
              <button
                v-for="m in moduleNav"
                :key="m.key"
                type="button"
                class="sr-pill"
                :class="{ active: panel === 'log' && tab === m.tab }"
                @click="selectLog(m.tab)"
              >
                <em>{{ m.label }}</em>
                <b>{{ m.value }}</b>
              </button>
            </div>
            <div class="sr-nav-meta">
              热表 {{ archiveDays }} 天 · {{ watermarkOn ? '归档开' : '归档关' }} · 余量 {{ safetyRemainDays }} 天
            </div>
          </nav>

          <!-- 大布局：图表主视觉 + 下方明细 -->
          <section class="sr-stage">
            <div class="sr-stage-head">
              <strong>{{ workspaceTitle }}</strong>
              <span>{{ workspaceHint }}</span>
            </div>

            <div class="sr-charts">
              <article class="sr-panel corner-b">
                <header class="sr-panel-title">{{ chartTitle }}</header>
                <div ref="chartEl" class="sr-chart" />
              </article>
            </div>

            <div class="sr-detail-zone">
              <template v-if="panel === 'health'">
                <div class="sr-table-wrap" v-loading="healthLoading && !healthDetailRows.length">
                  <el-table :data="healthDetailRows" size="small" border height="100%" class="sr-table">
                    <el-table-column prop="item" label="项目" width="140" />
                    <el-table-column prop="value" label="当前值" min-width="160" show-overflow-tooltip />
                    <el-table-column prop="note" label="说明" min-width="200" show-overflow-tooltip />
                  </el-table>
                </div>
              </template>

              <template v-else>
                <div class="sr-filters">
                  <template v-if="tab === 'biz'">
                    <el-select v-model="bizQuery.moduleKey" clearable placeholder="模块" size="small" style="width: 128px">
                      <el-option label="门户权限" value="portal_rbac" />
                      <el-option label="机种产销" value="modelProdSales" />
                      <el-option label="物料总需求" value="lplan" />
                      <el-option label="月度物耗" value="materialCost" />
                      <el-option label="预算总览" value="budget" />
                      <el-option label="版本中控" value="deployVersion" />
                    </el-select>
                    <el-input v-model="bizQuery.actor" clearable placeholder="操作人" size="small" style="width: 110px" @keyup.enter="loadTab(1)" />
                    <el-select v-model="bizQuery.success" clearable placeholder="成败" size="small" style="width: 90px">
                      <el-option label="成功" :value="true" />
                      <el-option label="失败" :value="false" />
                    </el-select>
                  </template>
                  <template v-else-if="tab === 'tokens'">
                    <el-input v-model="tokenQuery.username" clearable placeholder="用户名" size="small" style="width: 120px" @keyup.enter="loadTab(1)" />
                    <el-select v-model="tokenQuery.status" placeholder="状态" size="small" style="width: 110px">
                      <el-option label="有效" value="active" />
                      <el-option label="已吊销" value="revoked" />
                      <el-option label="已过期" value="expired" />
                      <el-option label="全部" value="all" />
                    </el-select>
                  </template>
                  <template v-else-if="tab === 'feishu'">
                    <el-select v-model="feishuQuery.channel" clearable placeholder="通道" size="small" style="width: 110px">
                      <el-option label="群文本" value="group_text" />
                      <el-option label="群图片" value="image" />
                      <el-option label="私信文本" value="dm" />
                      <el-option label="私信图片" value="dm_image" />
                    </el-select>
                    <el-select v-model="feishuQuery.status" clearable placeholder="状态" size="small" style="width: 96px">
                      <el-option label="成功" value="sent" />
                      <el-option label="失败" value="failed" />
                      <el-option label="待发送" value="pending" />
                    </el-select>
                    <el-input v-model="feishuQuery.formNo" clearable placeholder="单号" size="small" style="width: 110px" @keyup.enter="loadTab(1)" />
                  </template>
                  <button type="button" class="sr-btn primary sm" :disabled="tableLoading" @click="loadTab(1)">查询</button>
                  <button v-if="tab !== 'tokens'" type="button" class="sr-btn ghost sm" :disabled="archiving" @click="doArchive">手动归档</button>
                </div>

                <div class="sr-table-wrap" v-loading="tableLoading">
                  <el-table v-if="tab === 'biz'" :data="rows" size="small" border height="100%" class="sr-table">
                    <el-table-column prop="id" label="ID" width="64" />
                    <el-table-column prop="createdAt" label="时间" width="156" />
                    <el-table-column prop="moduleKey" label="模块" width="110" />
                    <el-table-column prop="actionKey" label="动作" width="110" />
                    <el-table-column prop="actor" label="操作人" width="88" />
                    <el-table-column prop="summary" label="摘要" min-width="180" show-overflow-tooltip />
                    <el-table-column prop="success" label="结果" width="72">
                      <template #default="{ row }">
                        <el-tag size="small" :type="row.success ? 'success' : 'danger'">{{ row.success ? '成功' : '失败' }}</el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column label="详情" width="56" fixed="right">
                      <template #default="{ row }">
                        <el-button link type="primary" size="small" @click="showBizDetail(row)">看</el-button>
                      </template>
                    </el-table-column>
                  </el-table>

                  <el-table v-else-if="tab === 'exceptions'" :data="rows" size="small" border height="100%" class="sr-table">
                    <el-table-column prop="id" label="ID" width="64" />
                    <el-table-column prop="createdAt" label="时间" width="156" />
                    <el-table-column prop="source" label="来源" width="80" />
                    <el-table-column prop="path" label="路径" min-width="140" show-overflow-tooltip />
                    <el-table-column prop="exceptionClass" label="异常类" min-width="140" show-overflow-tooltip />
                    <el-table-column prop="message" label="消息" min-width="180" show-overflow-tooltip />
                    <el-table-column label="堆栈" width="56" fixed="right">
                      <template #default="{ row }">
                        <el-button link type="primary" size="small" @click="showExDetail(row)">看</el-button>
                      </template>
                    </el-table-column>
                  </el-table>

                  <el-table v-else-if="tab === 'patches'" :data="rows" size="small" border height="100%" class="sr-table">
                    <el-table-column prop="id" label="ID" width="64" />
                    <el-table-column prop="appliedAt" label="时间" width="156" />
                    <el-table-column prop="patchId" label="补丁" width="160" />
                    <el-table-column prop="fileName" label="文件" min-width="150" show-overflow-tooltip />
                    <el-table-column prop="status" label="状态" width="80">
                      <template #default="{ row }">
                        <el-tag size="small" :type="row.status === 'applied' ? 'success' : (row.status === 'failed' ? 'danger' : 'info')">{{ row.status }}</el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column prop="message" label="说明" min-width="150" show-overflow-tooltip />
                  </el-table>

                  <el-table v-else-if="tab === 'tokens'" :data="rows" size="small" border height="100%" class="sr-table">
                    <el-table-column prop="id" label="ID" width="64" />
                    <el-table-column prop="username" label="用户" width="110" />
                    <el-table-column prop="status" label="状态" width="88">
                      <template #default="{ row }">
                        <el-tag size="small" :type="row.status === 'active' ? 'success' : (row.status === 'revoked' ? 'danger' : 'info')">{{ tokenStatusText(row.status) }}</el-tag>
                      </template>
                    </el-table-column>
                    <el-table-column prop="loginAt" label="登录时间" width="168" />
                    <el-table-column prop="alignedAt" label="最近对齐" width="168" />
                    <el-table-column prop="lastUsedAt" label="最近使用" width="168" />
                    <el-table-column prop="useCount" label="使用次数" width="88" />
                    <el-table-column prop="clientIp" label="IP" min-width="120" show-overflow-tooltip />
                    <el-table-column label="操作" width="72" fixed="right">
                      <template #default="{ row }">
                        <el-button link type="danger" size="small" :disabled="row.status !== 'active'" @click="revokeTokenRow(row)">吊销</el-button>
                      </template>
                    </el-table-column>
                  </el-table>

                  <el-table v-else :data="rows" size="small" border height="100%" class="sr-table">
                    <el-table-column prop="id" label="ID" width="64" />
                    <el-table-column prop="createdAt" label="入队" width="156" />
                    <el-table-column prop="channelLabel" label="通道" width="80" />
                    <el-table-column prop="eventKey" label="事项" width="80" />
                    <el-table-column prop="formNo" label="单号" width="110" />
                    <el-table-column prop="recipients" label="收件人" min-width="120" show-overflow-tooltip />
                    <el-table-column prop="status" label="状态" width="72" />
                    <el-table-column prop="resultDetail" label="结果" min-width="130" show-overflow-tooltip>
                      <template #default="{ row }">{{ row.resultDetail || row.lastError || '—' }}</template>
                    </el-table-column>
                    <el-table-column label="正文" width="56" fixed="right">
                      <template #default="{ row }">
                        <el-button link type="primary" size="small" @click="showFeishuDetail(row)">看</el-button>
                      </template>
                    </el-table-column>
                  </el-table>
                </div>

                <div class="sr-pager">
                  <span v-if="totalTruncated" class="sr-hint">约 {{ total }} 条（快速计数）</span>
                  <el-pagination
                    small
                    background
                    layout="total, prev, pager, next"
                    :total="Number(total) || 0"
                    :page-size="pageSize"
                    :current-page="page"
                    @current-change="loadTab"
                  />
                </div>
              </template>
            </div>
          </section>

          <Teleport to="body">
            <div
              v-if="detailOpen"
              class="sr-detail-layer"
              role="dialog"
              aria-modal="true"
              :aria-label="detailTitle"
              @click.self="closeDetail"
            >
              <div class="sr-detail" :class="{ wide: detailKind === 'image' }">
                <header class="sr-detail-head">
                  <div>
                    <strong>{{ detailTitle }}</strong>
                    <p v-if="detailMeta">{{ detailMeta }}</p>
                  </div>
                  <button type="button" class="sr-detail-x" aria-label="关闭" @click="closeDetail">×</button>
                </header>
                <div class="sr-detail-body" v-loading="detailLoading">
                  <template v-if="detailKind === 'image'">
                    <div v-if="detailImageUrl" class="sr-detail-frame">
                      <img :src="detailImageUrl" alt="建单物料表预览" />
                    </div>
                    <div v-else-if="!detailLoading" class="sr-detail-empty">
                      {{ detailText || '暂无图片预览（单据可能已删除）' }}
                    </div>
                    <pre v-if="detailText && detailImageUrl" class="sr-detail-hint">{{ detailText }}</pre>
                  </template>
                  <pre v-else class="sr-detail-text">{{ detailText || '（无正文）' }}</pre>
                </div>
                <footer class="sr-detail-foot">
                  <button type="button" class="sr-btn primary sm" @click="closeDetail">关闭</button>
                </footer>
              </div>
            </div>
          </Teleport>
        </div>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import * as echarts from 'echarts'
import { ElMessage, ElMessageBox } from 'element-plus'
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import {
  fetchBizAudit,
  fetchBizAuditDetail,
  fetchExceptionDetail,
  fetchExceptions,
  fetchFeishuOutbox,
  fetchFeishuOutboxDetail,
  fetchFeishuOutboxPreviewImage,
  fetchOverview,
  fetchRuntimeHealth,
  fetchRuntimeMetrics,
  fetchSchemaPatches,
  fetchAuthTokens,
  revokeAuthToken,
  fetchWatermark,
  runWatermarkArchive
} from '../api'

const pollSec = 15
const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const loading = ref(false)
const tableLoading = ref(false)
const healthLoading = ref(false)
const archiving = ref(false)
const panel = ref('log')
const healthKey = ref('win')
const tab = ref('biz')
const rows = ref([])
const total = ref(0)
const totalTruncated = ref(false)
const page = ref(1)
const pageSize = 30
const nowText = ref('')
let clockTimer = null
let healthTimer = null
let resizeObs = null

const chartEl = ref(null)
let chart = null
/** 当前态势组件的历史序列（折线 / 日统计） */
const metricSeries = ref({ series: [], daily: [], summary: {}, unit: '', metric: '', ready: false })
let metricLoadSeq = 0

const overview = reactive({ bizAudit: 0, exceptions: 0, schemaPatches: 0, feishuOutbox: 0, tokens: 0 })
const watermark = reactive({
  enabled: true,
  archiveDays: 30,
  hotRows: 0,
  archiveRows: 0,
  bizAudit: { hotApproxRows: 0, archiveApproxRows: 0, enabled: true, table: '', archiveTable: '' },
  exceptions: { hotApproxRows: 0, archiveApproxRows: 0, enabled: true, table: '', archiveTable: '' },
  schemaPatches: { hotApproxRows: 0, archiveApproxRows: 0, enabled: true, table: '', archiveTable: '' },
  feishuOutbox: { hotApproxRows: 0, archiveApproxRows: 0, enabled: true, table: '', archiveTable: '' }
})
const health = reactive({
  ubuntuAgent: { ok: false },
  windowsExecutor: { ok: false },
  jvm: { ok: false },
  database: { ok: false },
  http: { ok: false },
  slowSql: { ok: false },
  jobs: { ok: false },
  feishu: { ok: false },
  portWatch: { ok: false },
  ports: { poi: 8081, agent: 18081, executor: 18080 }
})

const bizQuery = reactive({ moduleKey: '', actor: '', success: undefined })
const feishuQuery = reactive({ channel: '', status: '', formNo: '' })
const tokenQuery = reactive({ username: '', status: 'active' })

const tabs = [
  { key: 'biz', label: '业务审计' },
  { key: 'exceptions', label: '系统异常' },
  { key: 'patches', label: 'SQL补丁' },
  { key: 'feishu', label: '飞书推送' },
  { key: 'tokens', label: '登录 Token' }
]

const detailOpen = ref(false)
const detailLoading = ref(false)
const detailTitle = ref('')
const detailMeta = ref('')
const detailText = ref('')
const detailKind = ref('text')
const detailImageUrl = ref('')
let detailObjectUrl = ''

const TOOLTIP = {
  backgroundColor: 'rgba(10, 26, 60, 0.92)',
  borderColor: 'rgba(0, 212, 255, 0.35)',
  textStyle: { color: '#e6f7ff', fontSize: 12 }
}

const archiveDays = computed(() => Math.max(1, Number(watermark.archiveDays) || 30))
const watermarkOn = computed(() => watermark.enabled !== false)
const fillRatio = computed(() => {
  const softCap = Math.max(1000, archiveDays.value * 800)
  return Math.min(100, Math.round(((Number(watermark.hotRows) || 0) / softCap) * 100))
})
const filledDays = computed(() => Math.min(archiveDays.value, Math.round((fillRatio.value / 100) * archiveDays.value)))
const safetyRemainDays = computed(() => Math.max(0, archiveDays.value - filledDays.value))

const fleetNav = computed(() => {
  const u = health.ubuntuAgent || {}
  const w = health.windowsExecutor || {}
  const j = health.jvm || {}
  const d = health.database || {}
  const h = health.http || {}
  const s = health.slowSql || {}
  const jobs = health.jobs || {}
  const fs = health.feishu || {}
  const pw = health.portWatch || {}
  const jOk = !!j.ok && !j.warn
  const dOk = !!d.ok && !d.poolWarn && !d.warn
  const hOk = !!h.ok && !h.warn
  const sOk = !!s.ok && !s.warn
  const jobsOk = !!jobs.ok && !jobs.warn
  const fsOk = !!fs.ok && !fs.warn
  const portChecked = !!pw.checkedAt
  const portDown = Number(pw.downCount) || 0
  const portUnknown = Number(pw.unknownCount) || 0
  const portOk = portChecked ? portDown === 0 && portUnknown === 0 : true
  const portValue = !portChecked
    ? '…'
    : (portDown > 0 ? `${portDown} DOWN` : (portUnknown > 0 ? `${portUnknown} 待测` : 'OK'))
  return [
    { key: 'win', short: 'Win', ok: !!w.ok, value: w.ok ? `${w.latencyMs ?? '—'}ms` : 'DOWN' },
    { key: 'ubu', short: 'Agent', ok: !!u.ok, value: u.ok ? `${u.latencyMs ?? '—'}ms` : 'DOWN' },
    { key: 'jvm', short: 'JVM', ok: jOk, value: j.ok ? `${j.heapUsedPct ?? 0}%` : '—' },
    { key: 'db', short: 'DB', ok: dOk, value: d.ok ? `${d.latencyMs ?? '—'}ms` : 'DOWN' },
    { key: 'http', short: 'HTTP', ok: hOk, value: h.ok ? `${h.rps ?? 0}/s` : '—' },
    { key: 'sql', short: '慢SQL', ok: sOk, value: `${s.count15m ?? 0}` },
    { key: 'jobs', short: '任务', ok: jobsOk, value: `${jobs.backlog ?? 0}` },
    { key: 'push', short: '飞书', ok: fsOk, value: fs.ok ? `${fs.failRatePct ?? 0}%` : '—' },
    { key: 'port', short: '端口', ok: portOk, value: portValue }
  ]
})

const moduleNav = computed(() => [
  { key: 'biz', tab: 'biz', label: '业务审计', value: overview.bizAudit, hot: Number(watermark.bizAudit?.hotApproxRows) || 0, arch: Number(watermark.bizAudit?.archiveApproxRows) || 0, table: watermark.bizAudit?.table || 'sys_biz_audit_log', archiveTable: watermark.bizAudit?.archiveTable || 'sys_biz_audit_log_archive', enabled: watermark.bizAudit?.enabled !== false },
  { key: 'ex', tab: 'exceptions', label: '系统异常', value: overview.exceptions, hot: Number(watermark.exceptions?.hotApproxRows) || 0, arch: Number(watermark.exceptions?.archiveApproxRows) || 0, table: watermark.exceptions?.table || 'sys_exception_log', archiveTable: watermark.exceptions?.archiveTable || 'sys_exception_log_archive', enabled: watermark.exceptions?.enabled !== false },
  { key: 'patch', tab: 'patches', label: 'SQL补丁', value: overview.schemaPatches, hot: Number(watermark.schemaPatches?.hotApproxRows) || 0, arch: Number(watermark.schemaPatches?.archiveApproxRows) || 0, table: watermark.schemaPatches?.table || 'schema_patch_log', archiveTable: watermark.schemaPatches?.archiveTable || 'schema_patch_log_archive', enabled: watermark.schemaPatches?.enabled !== false },
  { key: 'fs', tab: 'feishu', label: '飞书推送', value: overview.feishuOutbox, hot: Number(watermark.feishuOutbox?.hotApproxRows) || 0, arch: Number(watermark.feishuOutbox?.archiveApproxRows) || 0, table: watermark.feishuOutbox?.table || 'feishu_push_outbox', archiveTable: watermark.feishuOutbox?.archiveTable || 'feishu_push_outbox_archive', enabled: watermark.feishuOutbox?.enabled !== false },
  { key: 'token', tab: 'tokens', label: '登录 Token', value: overview.tokens, hot: 0, arch: 0, table: 'file_vault_token', archiveTable: '', enabled: false }
])

const activeModule = computed(() => moduleNav.value.find((m) => m.tab === tab.value) || null)
const activeHealth = computed(() => fleetNav.value.find((c) => c.key === healthKey.value) || null)

const workspaceTitle = computed(() => {
  if (panel.value === 'health') {
    const map = {
      win: 'Windows Executor',
      ubu: 'Ubuntu Agent',
      jvm: '堆栈 · poi-service',
      db: '数据库 · 连接池',
      http: 'HTTP 流量',
      sql: '慢 SQL（>2s）',
      jobs: '大任务队列',
      push: '飞书推送',
      port: '端口保活 · 每 5 分钟'
    }
    return map[healthKey.value] || '运行态势'
  }
  return tabs.find((t) => t.key === tab.value)?.label || ''
})
const workspaceHint = computed(() => {
  if (panel.value === 'health') {
    const c = activeHealth.value
    return c ? `${c.ok ? '正常' : '告警'} · ${c.value} · 下方为组件明细` : '点选上方态势模块'
  }
  if (tab.value === 'tokens') {
    return `有效 ${fmtNum(overview.tokens)} · file_vault_token · 吊销后立即失效 · 不展示 token 原文`
  }
  const m = activeModule.value
  return m
    ? `热 ${fmtNum(m.hot)} · 归档 ${fmtNum(m.arch)} · ${m.table} · 查询限时 3 秒`
    : `异步写入 · 超 ${archiveDays.value} 天归档`
})
const chartTitle = computed(() => {
  if (panel.value === 'health') {
    const map = {
      win: 'Win 探活延迟趋势',
      ubu: 'Agent 探活延迟趋势',
      jvm: 'JVM 堆占用 · 趋势与日统计',
      db: '数据库探活延迟 / 连接池',
      http: 'HTTP RPS 趋势',
      sql: '慢 SQL 次数（15 分钟窗）',
      jobs: '任务积压趋势',
      push: '飞书失败率趋势',
      port: '未监听端口数（TCP，每 5 分钟）'
    }
    return map[healthKey.value] || '运行指标'
  }
  const m = activeModule.value
  return m ? `${m.label} · 本模块结构` : '模块分析'
})

const ANIM = {
  animation: true,
  animationDuration: 520,
  animationDurationUpdate: 480,
  animationEasing: 'cubicOut',
  animationEasingUpdate: 'cubicOut'
}

const healthDetailRows = computed(() => {
  const key = healthKey.value
  const ports = health.ports || {}
  if (key === 'win') {
    const w = health.windowsExecutor || {}
    return [
      { item: '连通状态', value: w.ok ? 'OK' : 'DOWN', note: 'Windows Executor 健康检查' },
      { item: '探测延迟', value: `${w.latencyMs ?? '—'} ms`, note: '超时约 2s' },
      { item: '监听端口', value: String(ports.executor || 18080), note: 'EXECUTOR_PORT' },
      { item: '探测路径', value: w.viaAgent ? '经 Agent 回传' : '直连本机', note: '直连失败回退嵌套 windows' },
      { item: 'Playwright', value: w.playwright === false ? '关闭' : (w.playwright == null ? '未知' : '开启'), note: '浏览器自动化' },
      { item: '最近错误', value: w.error ? String(w.error) : '—', note: '离线时展示' }
    ]
  }
  if (key === 'ubu') {
    const u = health.ubuntuAgent || {}
    return [
      { item: '连通状态', value: u.ok ? 'OK' : 'DOWN', note: 'Ubuntu Agent /health' },
      { item: '探测延迟', value: `${u.latencyMs ?? '—'} ms`, note: '超时 2s' },
      { item: '监听端口', value: String(ports.agent || 18081), note: 'AGENT_PORT' },
      { item: '部署版本', value: String(u.deployVersion || '—'), note: 'deployVersion / version' },
      { item: '最近错误', value: u.error ? String(u.error) : '—', note: '离线时展示' }
    ]
  }
  if (key === 'jvm') {
    const j = health.jvm || {}
    const alerts = Array.isArray(j.alerts) ? j.alerts.join(', ') : '—'
    return [
      { item: '服务状态', value: j.warn ? 'WARN' : (j.ok ? 'OK' : 'DOWN'), note: 'poi-service 进程内指标' },
      { item: '堆占用', value: `${j.heapUsedPct ?? '—'}%`, note: '阈值默认 85%' },
      { item: '堆内存', value: `${j.heapUsedMb ?? '—'}/${j.heapMaxMb ?? '—'} MB`, note: 'JVM heap' },
      { item: '老年代', value: j.oldGenUsedPct != null ? `${j.oldGenUsedPct}%` : '—', note: `${j.oldGenUsedMb ?? '—'} / ${j.oldGenMaxMb ?? '—'} MB` },
      { item: '线程', value: `${j.threadCount ?? '—'} / 峰 ${j.peakThreadCount ?? '—'}`, note: '阈值默认 300' },
      { item: 'GC', value: `${j.gcCount ?? '—'} 次 / ${j.gcTimeMs ?? '—'} ms`, note: '累计 collectionTime' },
      { item: '运行时长', value: fmtUptime(j.uptimeMs), note: 'Runtime uptime' },
      { item: '告警', value: alerts, note: '超阈值项' },
      { item: 'JDK', value: String(j.javaVersion || '—'), note: 'java.version' }
    ]
  }
  if (key === 'db') {
    const d = health.database || {}
    const poolAlerts = Array.isArray(d.poolAlerts) ? d.poolAlerts.join(', ') : '—'
    return [
      { item: '连通状态', value: d.ok ? 'OK' : 'DOWN', note: 'SELECT 1' },
      { item: '探测延迟', value: `${d.latencyMs ?? '—'} ms`, note: 'queryTimeout=2s' },
      { item: '库名', value: String(d.database || 'BudgetDB'), note: 'DB_NAME()' },
      { item: '连接池', value: String(d.poolType || '—'), note: 'Druid' },
      { item: '活跃连接', value: `${d.active ?? '—'} / ${d.maxActive ?? '—'}`, note: `占用 ${d.activePct ?? '—'}%` },
      { item: '空闲连接', value: String(d.pooling ?? '—'), note: 'poolingCount' },
      { item: '等待线程', value: String(d.waitThreadCount ?? '—'), note: 'waitThreadCount>0 告警' },
      { item: '池告警', value: poolAlerts, note: '活跃≥85% 或等待中' },
      { item: '归档策略', value: watermarkOn.value ? `开启 · ${archiveDays.value} 天` : '关闭', note: '迁入 *_archive' },
      { item: '最近错误', value: d.error ? String(d.error) : '—', note: '离线时展示' }
    ]
  }
  if (key === 'http') {
    const h = health.http || {}
    const top = Array.isArray(h.topPaths) ? h.topPaths : []
    const rows = [
      { item: '窗口', value: `${h.windowSeconds ?? 60}s`, note: '滑动统计窗' },
      { item: 'RPS', value: String(h.rps ?? 0), note: '近窗请求/秒' },
      { item: '请求数', value: String(h.requests ?? 0), note: '窗口内样本' },
      { item: 'P50 / P95 / P99', value: `${h.p50Ms ?? '—'} / ${h.p95Ms ?? '—'} / ${h.p99Ms ?? '—'} ms`, note: '延迟分位' },
      { item: '最大耗时', value: `${h.maxMs ?? '—'} ms`, note: '窗口内' },
      { item: '4xx / 5xx', value: `${h.error4xx ?? 0} / ${h.error5xx ?? 0}`, note: `错误率 ${h.errorRatePct ?? 0}%` },
      { item: '告警', value: Array.isArray(h.alerts) && h.alerts.length ? h.alerts.join(', ') : '—', note: '5xx 或 P95≥2s' }
    ]
    top.slice(0, 5).forEach((p, i) => {
      rows.push({
        item: `慢路径 #${i + 1}`,
        value: `${p.avgMs ?? '—'}ms ×${p.count ?? 0}`,
        note: String(p.path || '')
      })
    })
    return rows
  }
  if (key === 'sql') {
    const s = health.slowSql || {}
    const recent = Array.isArray(s.recent) ? s.recent : []
    const rows = [
      { item: '阈值', value: `${s.thresholdMs ?? 2000} ms`, note: 'sys-monitor.slow-sql-ms' },
      { item: '近15分钟', value: String(s.count15m ?? 0), note: '超过阈值次数' },
      { item: '最近一条', value: s.latestElapsedMs != null ? `${s.latestElapsedMs} ms` : '—', note: String(s.latestMapper || '—') }
    ]
    recent.slice(0, 8).forEach((r, i) => {
      rows.push({
        item: `样本 #${i + 1}`,
        value: `${r.elapsedMs ?? '—'} ms`,
        note: [r.mapperId, r.requestPath, (r.sqlText || '').slice(0, 80)].filter(Boolean).join(' · ')
      })
    })
    return rows
  }
  if (key === 'jobs') {
    const j = health.jobs || {}
    const slow = Array.isArray(j.slowExcelRecent) ? j.slowExcelRecent : []
    const rows = [
      { item: '积压', value: String(j.backlog ?? 0), note: '工单 pending/running + Agent pending' },
      { item: '工单待处理', value: String(j.workOrderPending ?? 0), note: '近24h 状态汇总' },
      { item: '工单执行中', value: String(j.workOrderRunning ?? 0), note: 'running/processing' },
      { item: '工单失败24h', value: String(j.workOrderFailed24h ?? 0), note: 'failed/error' },
      { item: '工单成功24h', value: String(j.workOrderSuccess24h ?? 0), note: 'success/done' },
      { item: 'Agent 待执行', value: String(j.agentPending ?? '—'), note: 'agent_command pending' },
      { item: '告警', value: Array.isArray(j.alerts) && j.alerts.length ? j.alerts.join(', ') : '—', note: '积压或失败' }
    ]
    slow.slice(0, 5).forEach((r, i) => {
      rows.push({
        item: `慢 Excel #${i + 1}`,
        value: `${r.elapsedMs ?? '—'} ms`,
        note: String(r.name || r.id || '')
      })
    })
    return rows
  }
  if (key === 'push') {
    const f = health.feishu || {}
    return [
      { item: '24h 总量', value: String(f.total24h ?? 0), note: 'feishu_push_outbox' },
      { item: '成功 / 失败', value: `${f.sent24h ?? 0} / ${f.failed24h ?? 0}`, note: `失败率 ${f.failRatePct ?? 0}%` },
      { item: '待发送', value: String(f.pending ?? 0), note: 'pending+sending' },
      { item: '重试耗尽', value: String(f.retryExhausted24h ?? '—'), note: 'failed 且 retry≥max' },
      { item: '告警', value: Array.isArray(f.alerts) && f.alerts.length ? f.alerts.join(', ') : '—', note: '失败或耗尽' }
    ]
  }
  if (key === 'port') {
    const pw = health.portWatch || {}
    const list = Array.isArray(pw.ports) ? pw.ports : []
    const rows = list.map((p) => ({
      item: `${p.name || p.key} :${p.port}`,
      value: p.state === 'unknown' ? '待测' : (p.ok ? 'OK' : 'DOWN'),
      note: p.state === 'unknown'
        ? (p.error || '办公网看不到这个端口')
        : (p.ok
          ? `连通 ${p.latencyMs ?? '—'}ms · 掉线 ${p.downCount ?? 0} 次 · 恢复 ${p.recoveryCount ?? 0} 次`
          : `${p.error || '未监听'} · 掉线 ${p.downCount ?? 0} 次`)
    }))
    rows.unshift({
      item: '探测对象',
      value: pw.host ? `${pw.target || '生产'} ${pw.host}` : '正式环境',
      note: '不探测这台开发机'
    })
    rows.push({
      item: '最近巡检',
      value: pw.checkedAtText || '尚未巡检',
      note: `每 5 分钟 · 记在${pw.storedIn || '系统记录中心'}`
    })
    const logs = Array.isArray(pw.logs) ? pw.logs : []
    logs.forEach((line) => {
      const state = line.state === 'up' ? '在听' : (line.state === 'down' ? '未听' : '待测')
      rows.push({
        item: line.time || '巡检',
        value: `${line.key || ''} :${line.port ?? ''} ${state}`,
        note: line.error || '正式环境'
      })
    })
    rows.push({
      item: '未监听',
      value: pw.checkedAt ? String(pw.downCount ?? 0) : '—',
      note: pw.downNames || '—'
    })
    rows.push({
      item: '私信',
      value: pw.notifyNote || '—',
      note: '收件人是版本中控「部署私信通知」；掉线当次发，持续未恢复每 30 分钟再发'
    })
    return rows
  }
  const d = health.database || {}
  return [
    { item: '连通状态', value: d.ok ? 'OK' : 'DOWN', note: 'SELECT 1' },
    { item: '探测延迟', value: `${d.latencyMs ?? '—'} ms`, note: 'queryTimeout=2s' }
  ]
})

function fmtNum(n) {
  const v = Number(n) || 0
  return v >= 10000 ? `${(v / 10000).toFixed(1)}万` : String(v)
}
function fmtUptime(ms) {
  const sec = Math.floor((Number(ms) || 0) / 1000)
  if (sec < 60) return `${sec}s`
  const m = Math.floor(sec / 60)
  if (m < 60) return `${m}m`
  const h = Math.floor(m / 60)
  return `${h}h${m % 60}m`
}
function tickClock() {
  const d = new Date()
  const p = (n) => String(n).padStart(2, '0')
  nowText.value = `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
}

let chartMode = '' // health | log:<tab>
let resizeTimer = null

function ensureChart() {
  if (chartEl.value && !chart) {
    chart = echarts.init(chartEl.value, null, { renderer: 'canvas' })
  }
}

function healthLineOption() {
  const key = healthKey.value
  const unit = metricSeries.value.unit || (key === 'jvm' ? '%' : key === 'port' ? '' : 'ms')
  const seriesPts = Array.isArray(metricSeries.value.series) ? metricSeries.value.series : []
  const daily = Array.isArray(metricSeries.value.daily) ? metricSeries.value.daily : []
  const summary = metricSeries.value.summary || {}
  const labels = seriesPts.map((p) => p.label || '')
  const values = seriesPts.map((p) => Number(p.v) || 0)
  const nameMap = {
    jvm: '堆占用%',
    http: 'RPS',
    sql: '慢SQL次数',
    jobs: '积压',
    push: '失败率%',
    db: '延迟ms',
    win: '延迟ms',
    ubu: '延迟ms',
    port: '未监听'
  }
  const name = nameMap[key] || '指标'

  // 点太少时仍画线，并用当前快照补一个点，避免空图
  let xLabels = labels
  let yValues = values
  if (yValues.length === 0) {
    const live = liveHealthValue(key)
    xLabels = ['当前']
    yValues = [live]
  }

  const dayLabels = daily.map((d) => String(d.day || '').slice(5))
  const dayMin = daily.map((d) => Number(d.min) || 0)
  const dayMax = daily.map((d) => Number(d.max) || 0)
  const dayAvg = daily.map((d) => Number(d.avg) || 0)

  const hasDaily = dayLabels.length > 0
  const AXIS = {
    axisLine: { lineStyle: { color: 'rgba(107, 147, 184, 0.35)' } },
    axisTick: { show: false },
    axisLabel: { color: '#6b93b8', fontSize: 10 },
    splitLine: { lineStyle: { color: 'rgba(107, 147, 184, 0.12)' } }
  }

  const titleBits = []
  if (summary.min != null) titleBits.push(`最小 ${summary.min}${unit}`)
  if (summary.max != null) titleBits.push(`最大 ${summary.max}${unit}`)
  if (summary.avg != null) titleBits.push(`均值 ${summary.avg}${unit}`)
  if (summary.latest != null) titleBits.push(`最新 ${summary.latest}${unit}`)

  return {
    ...ANIM,
    color: ['#00d4ff', '#ffb84d', '#ff5f5f', '#00f2a9'],
    tooltip: { ...TOOLTIP, trigger: 'axis' },
    title: {
      text: titleBits.length ? titleBits.join('  ·  ') : '采样积累中（约每分钟写入一点）',
      left: 12,
      top: 2,
      textStyle: { color: '#6b93b8', fontSize: 11, fontWeight: 400 }
    },
    legend: {
      data: hasDaily ? [name, '日最小', '日最大', '日均值'] : [name],
      top: 22,
      right: 8,
      textStyle: { color: '#6b93b8', fontSize: 11 }
    },
    grid: [
      { left: 48, right: hasDaily ? '52%' : 24, top: 52, bottom: 36 },
      ...(hasDaily ? [{ left: '58%', right: 24, top: 52, bottom: 36 }] : [])
    ],
    xAxis: [
      { type: 'category', data: xLabels, boundaryGap: false, ...AXIS, gridIndex: 0 },
      ...(hasDaily
        ? [{ type: 'category', data: dayLabels, ...AXIS, gridIndex: 1 }]
        : [])
    ],
    yAxis: [
      {
        type: 'value',
        name: unit,
        nameTextStyle: { color: '#6b93b8', fontSize: 10 },
        ...AXIS,
        gridIndex: 0
      },
      ...(hasDaily
        ? [{
            type: 'value',
            name: unit,
            nameTextStyle: { color: '#6b93b8', fontSize: 10 },
            ...AXIS,
            gridIndex: 1
          }]
        : [])
    ],
    series: [
      {
        name,
        type: 'line',
        smooth: true,
        showSymbol: yValues.length < 24,
        symbolSize: 6,
        lineStyle: { width: 2.2, color: '#00d4ff', shadowColor: 'rgba(0,212,255,0.45)', shadowBlur: 8 },
        areaStyle: {
          color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
            { offset: 0, color: 'rgba(0, 212, 255, 0.32)' },
            { offset: 1, color: 'rgba(0, 212, 255, 0.02)' }
          ])
        },
        markPoint: yValues.length
          ? {
              symbolSize: 36,
              data: [
                { type: 'max', name: '最大', itemStyle: { color: '#ff5f5f' } },
                { type: 'min', name: '最小', itemStyle: { color: '#00f2a9' } }
              ],
              label: { fontSize: 10 }
            }
          : undefined,
        markLine: summary.avg != null
          ? {
              silent: true,
              symbol: 'none',
              lineStyle: { type: 'dashed', color: '#ffb84d' },
              data: [{ yAxis: summary.avg, name: '均值' }],
              label: { formatter: `均 {c}${unit}`, color: '#ffb84d', fontSize: 10 }
            }
          : undefined,
        data: yValues,
        xAxisIndex: 0,
        yAxisIndex: 0
      },
      ...(hasDaily
        ? [
            {
              name: '日最小',
              type: 'line',
              smooth: true,
              data: dayMin,
              xAxisIndex: 1,
              yAxisIndex: 1,
              lineStyle: { width: 1.5, color: '#00f2a9' },
              symbolSize: 5
            },
            {
              name: '日最大',
              type: 'line',
              smooth: true,
              data: dayMax,
              xAxisIndex: 1,
              yAxisIndex: 1,
              lineStyle: { width: 1.5, color: '#ff5f5f' },
              symbolSize: 5
            },
            {
              name: '日均值',
              type: 'line',
              smooth: true,
              data: dayAvg,
              xAxisIndex: 1,
              yAxisIndex: 1,
              lineStyle: { width: 2, color: '#ffb84d' },
              symbolSize: 5
            }
          ]
        : [])
    ]
  }
}

function liveHealthValue(key) {
  if (key === 'jvm') return Number(health.jvm?.heapUsedPct) || 0
  if (key === 'win') return Number(health.windowsExecutor?.latencyMs) || 0
  if (key === 'ubu') return Number(health.ubuntuAgent?.latencyMs) || 0
  if (key === 'http') return Number(health.http?.rps) || 0
  if (key === 'sql') return Number(health.slowSql?.count15m) || 0
  if (key === 'jobs') return Number(health.jobs?.backlog) || 0
  if (key === 'push') return Number(health.feishu?.failRatePct) || 0
  if (key === 'port') return health.portWatch?.checkedAt ? (Number(health.portWatch?.downCount) || 0) : 0
  return Number(health.database?.latencyMs) || 0
}

function metricForHealthKey(key) {
  const map = {
    jvm: 'heapPct',
    win: 'latencyMs',
    ubu: 'latencyMs',
    db: 'latencyMs',
    http: 'rps',
    sql: 'count15m',
    jobs: 'backlog',
    push: 'failRatePct',
    port: 'downCount'
  }
  return map[key] || 'latencyMs'
}
function componentForHealthKey(key) {
  if (key === 'port') return 'port'
  return key
}
function defaultUnitFor(key, metric) {
  if (key === 'port' || metric === 'downCount') return ''
  if (metric === 'rps') return 'req/s'
  if (metric === 'heapPct' || metric === 'failRatePct' || metric === 'errorRatePct') return '%'
  if (metric === 'count15m' || metric === 'backlog') return ''
  if (key === 'jvm') return '%'
  return 'ms'
}

async function loadMetricSeries() {
  if (panel.value !== 'health') return
  const seq = ++metricLoadSeq
  const key = healthKey.value
  const component = componentForHealthKey(key)
  const metric = metricForHealthKey(key)
  try {
    const data = await fetchRuntimeMetrics({ component, metric, hours: 24, days: 7 })
    if (seq !== metricLoadSeq) return
    metricSeries.value = {
      series: Array.isArray(data?.series) ? data.series : [],
      daily: Array.isArray(data?.daily) ? data.daily : [],
      summary: data?.summary || {},
      unit: data?.unit || defaultUnitFor(key, metric),
      metric: data?.metric || metric,
      ready: data?.ready !== false
    }
  } catch {
    if (seq !== metricLoadSeq) return
    metricSeries.value = {
      series: [],
      daily: [],
      summary: {},
      unit: defaultUnitFor(key, metric),
      metric,
      ready: false
    }
  }
  nextTick(renderCharts)
}

/** 只分析当前选中的日志模块，不混其它模块 */
function countBy(list, keyFn) {
  const map = new Map()
  for (const row of list) {
    const k = keyFn(row) || '（空）'
    map.set(k, (map.get(k) || 0) + 1)
  }
  return [...map.entries()]
    .map(([name, value]) => ({ name, value }))
    .sort((a, b) => b.value - a.value)
}

function modulePieOption() {
  const m = activeModule.value
  const list = Array.isArray(rows.value) ? rows.value : []
  let data = []
  let subtitle = '本页明细分布'

  if (tab.value === 'biz') {
    if (bizQuery.moduleKey) {
      data = countBy(list, (r) => r.actionKey || '未填动作')
      subtitle = '本页 · 动作分布'
    } else {
      data = countBy(list, (r) => (
        r.success === true || r.success === 1
          ? '成功'
          : (r.success === false || r.success === 0 ? '失败' : '未知')
      ))
      subtitle = '本页 · 成败分布'
    }
  } else if (tab.value === 'exceptions') {
    data = countBy(list, (r) => {
      const cls = String(r.exceptionClass || '').split('.').pop()
      return cls || r.source || '未知'
    })
    subtitle = '本页 · 异常类分布'
  } else if (tab.value === 'patches') {
    data = countBy(list, (r) => r.status || '未知')
    subtitle = '本页 · 补丁状态'
  } else if (tab.value === 'tokens') {
    data = countBy(list, (r) => tokenStatusText(r.status))
    subtitle = '本页 · 登录状态'
  } else {
    // feishu：优先通道，其次状态
    const byChannel = countBy(list, (r) => r.channelLabel || r.channel || '未知通道')
    data = byChannel.length > 1 ? byChannel : countBy(list, (r) => r.status || '未知状态')
    subtitle = byChannel.length > 1 ? '本页 · 推送通道' : '本页 · 推送状态'
  }

  // 本页无行时，用该模块自身热/归档水位（仍是单模块，不汇其它表）
  if (tab.value === 'tokens' && (!data.length || data.every((d) => !d.value))) {
    const active = Math.max(0, Number(overview.tokens) || 0)
    data = active
      ? [{ name: '有效', value: active }]
      : [{ name: '暂无有效登录', value: 1 }]
    subtitle = '有效登录'
  } else if (!data.length || data.every((d) => !d.value)) {
    data = [
      { name: '热表', value: Math.max(0, Number(m?.hot) || 0) },
      { name: '归档', value: Math.max(0, Number(m?.arch) || 0) }
    ]
    subtitle = '本模块 · 热表/归档'
    if (!data[0].value && !data[1].value) {
      data = [{ name: '暂无数据', value: 1 }]
      subtitle = '本模块暂无统计'
    }
  }

  return {
    ...ANIM,
    color: ['#00d4ff', '#3a7bd5', '#00f2a9', '#ffb84d', '#8f7bff', '#ff7f9e'],
    tooltip: { ...TOOLTIP, trigger: 'item', formatter: '{b}: {c} ({d}%)' },
    legend: {
      type: 'scroll',
      orient: 'vertical',
      right: 8,
      top: 'middle',
      textStyle: { color: '#6b93b8', fontSize: 11 }
    },
    title: {
      text: subtitle,
      left: 12,
      top: 4,
      textStyle: { color: '#6b93b8', fontSize: 11, fontWeight: 400 }
    },
    series: [{
      type: 'pie',
      radius: ['42%', '68%'],
      center: ['42%', '55%'],
      label: { color: '#c0d8f0', fontSize: 11, formatter: '{b}\n{d}%' },
      data,
      animationType: 'scale',
      animationEasing: 'cubicOut'
    }]
  }
}

function renderCharts() {
  ensureChart()
  if (!chart) return

  const nextMode = panel.value === 'health' ? `health:${healthKey.value}` : `log:${tab.value}`
  const modeChanged = chartMode !== nextMode
  chartMode = nextMode

  if (panel.value === 'health') {
    // 切换 Win/JVM 等时整图替换，避免双 grid / 日统计系列残留
    chart.setOption(healthLineOption(), { notMerge: modeChanged, lazyUpdate: true })
  } else {
    // 日志模块：结构用饼图（单模块）；切换模块时整图替换
    chart.setOption(modulePieOption(), { notMerge: true, lazyUpdate: true })
  }
  nextTick(() => chart?.resize())
}

function resizeCharts() {
  if (resizeTimer) cancelAnimationFrame(resizeTimer)
  resizeTimer = requestAnimationFrame(() => {
    chart?.resize()
  })
}

function syncManager(payload) {
  authIsManager.value = !!(payload?.isManager ?? readIsManager())
}
async function onAuthReady(payload) {
  if (payload?.username) authUsername.value = payload.username
  syncManager(payload)
  if (authenticated.value) await refreshAll()
}
watch(authenticated, (ok) => {
  if (ok) {
    syncManager()
    refreshAll()
  }
})

async function loadHealth() {
  healthLoading.value = true
  try {
    const data = await fetchRuntimeHealth()
    Object.assign(health.ubuntuAgent, data?.ubuntuAgent || { ok: false })
    Object.assign(health.windowsExecutor, data?.windowsExecutor || { ok: false })
    Object.assign(health.jvm, data?.jvm || { ok: false })
    Object.assign(health.database, data?.database || { ok: false })
    Object.assign(health.http, data?.http || { ok: false })
    Object.assign(health.slowSql, data?.slowSql || { ok: false })
    Object.assign(health.jobs, data?.jobs || { ok: false })
    Object.assign(health.feishu, data?.feishu || { ok: false })
    health.portWatch = data?.portWatch || { ok: false, ports: [] }
    Object.assign(health.ports, data?.ports || { poi: 8081, agent: 18081, executor: 18080 })
    if (panel.value === 'health') await loadMetricSeries()
  } catch (e) {
    health.ubuntuAgent = { ok: false, error: e.message }
    health.windowsExecutor = { ok: false, error: e.message }
    health.jvm = { ok: false, error: e.message }
    health.database = { ok: false, error: e.message }
    health.http = { ok: false, error: e.message }
    health.slowSql = { ok: false, error: e.message }
    health.jobs = { ok: false, error: e.message }
    health.feishu = { ok: false, error: e.message }
    health.portWatch = { ok: false, error: e.message }
  } finally {
    healthLoading.value = false
    nextTick(renderCharts)
  }
}

async function loadWatermark() {
  try {
    const data = await fetchWatermark()
    watermark.enabled = data?.enabled !== false
    watermark.archiveDays = Number(data?.archiveDays) || 30
    ;['bizAudit', 'exceptions', 'schemaPatches', 'feishuOutbox'].forEach((key) => {
      const b = data?.[key]
      if (!b) return
      Object.assign(watermark[key], b)
    })
    let hot = 0
    let arch = 0
    ;[watermark.bizAudit, watermark.exceptions, watermark.schemaPatches, watermark.feishuOutbox].forEach((b) => {
      hot += Number(b.hotApproxRows) || 0
      arch += Number(b.archiveApproxRows) || 0
    })
    watermark.hotRows = hot
    watermark.archiveRows = arch
  } catch { /* ignore */ }
}

async function refreshAll() {
  loading.value = true
  try {
    const [data] = await Promise.all([fetchOverview(), loadWatermark(), loadHealth()])
    overview.bizAudit = Number(data?.bizAudit) || 0
    overview.exceptions = Number(data?.exceptions) || 0
    overview.schemaPatches = Number(data?.schemaPatches) || 0
    overview.feishuOutbox = Number(data?.feishuOutbox) || 0
    overview.tokens = Number(data?.tokens) || 0
    if (panel.value === 'log') await loadTab(1)
    await nextTick()
    renderCharts()
  } catch (e) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

function selectLog(key) {
  panel.value = 'log'
  tab.value = key
  loadTab(1).then(() => nextTick(renderCharts))
}

function selectHealth(key) {
  panel.value = 'health'
  healthKey.value = key
  // loadHealth 内会拉 metric 序列并刷图
  loadHealth()
}

async function loadTab(p) {
  if (typeof p === 'number' && p > 0) page.value = p
  tableLoading.value = true
  try {
    let data
    if (tab.value === 'biz') {
      data = await fetchBizAudit({
        moduleKey: bizQuery.moduleKey || undefined,
        actor: bizQuery.actor || undefined,
        success: bizQuery.success,
        page: page.value,
        size: pageSize
      })
    } else if (tab.value === 'exceptions') {
      data = await fetchExceptions({ page: page.value, size: pageSize })
    } else if (tab.value === 'patches') {
      data = await fetchSchemaPatches({ page: page.value, size: pageSize })
    } else if (tab.value === 'tokens') {
      const status = tokenQuery.status && tokenQuery.status !== 'all' ? tokenQuery.status : undefined
      data = await fetchAuthTokens({
        username: tokenQuery.username || undefined,
        status,
        page: page.value,
        size: pageSize
      })
    } else {
      data = await fetchFeishuOutbox({
        channel: feishuQuery.channel || undefined,
        status: feishuQuery.status || undefined,
        formNo: feishuQuery.formNo || undefined,
        page: page.value,
        size: pageSize
      })
    }
    rows.value = Array.isArray(data?.list) ? data.list : []
    total.value = Number(data?.total) || 0
    totalTruncated.value = data?.totalTruncated === true
    if (data?.page) page.value = Number(data.page) || page.value
  } catch (e) {
    ElMessage.error(e.message || '查询失败')
  } finally {
    tableLoading.value = false
  }
}

function tokenStatusText(status) {
  if (status === 'active') return '有效'
  if (status === 'revoked') return '已吊销'
  if (status === 'expired') return '已过期'
  return status || '未知'
}

async function revokeTokenRow(row) {
  if (!row?.id || row.status !== 'active') return
  const self = String(row.username || '') === String(authUsername.value || '')
  try {
    await ElMessageBox.confirm(
      self
        ? `这是当前账号「${row.username}」的一次登录。吊销后立即失效；若吊销的是本页正在用的会话，需要重新登录。`
        : `吊销「${row.username || ''}」的这次登录后立即失效。`,
      '吊销登录',
      { type: 'warning', confirmButtonText: '吊销', cancelButtonText: '取消' }
    )
  } catch { return }
  try {
    await revokeAuthToken(row.id)
    ElMessage.success('已吊销')
    await refreshAll()
  } catch (e) {
    ElMessage.error(e.message || '吊销失败')
  }
}

async function doArchive() {
  try {
    await ElMessageBox.confirm(
      `将超过 ${archiveDays.value} 天的热表记录迁入 *_archive（不删除）。确认？`,
      '手动水位归档',
      { type: 'warning', confirmButtonText: '归档', cancelButtonText: '取消' }
    )
  } catch { return }
  archiving.value = true
  try {
    await runWatermarkArchive()
    ElMessage.success('归档完成')
    await refreshAll()
  } catch (e) {
    ElMessage.error(e.message || '归档失败')
  } finally {
    archiving.value = false
  }
}

function revokeDetailImage() {
  if (detailObjectUrl) {
    URL.revokeObjectURL(detailObjectUrl)
    detailObjectUrl = ''
  }
  detailImageUrl.value = ''
}
function closeDetail() {
  detailOpen.value = false
  detailLoading.value = false
  revokeDetailImage()
}
function openDetailShell({ title, meta = '', text = '', kind = 'text' }) {
  revokeDetailImage()
  detailTitle.value = title
  detailMeta.value = meta
  detailText.value = text
  detailKind.value = kind
  detailOpen.value = true
}
async function showBizDetail(row) {
  detailLoading.value = true
  openDetailShell({ title: `业务审计 #${row.id}`, kind: 'text' })
  try {
    const d = await fetchBizAuditDetail(row.id)
    detailMeta.value = [d.moduleKey, d.actionKey, d.actor].filter(Boolean).join(' · ')
    detailText.value = [
      `模块：${d.moduleKey || ''}`,
      `动作：${d.actionKey || ''}`,
      `操作人：${d.actor || ''}`,
      `摘要：${d.summary || ''}`,
      `错误：${d.errorMessage || '—'}`,
      '',
      'detailJson：',
      d.detailJson || '（无）'
    ].join('\n')
  } catch (e) {
    closeDetail()
    ElMessage.error(e.message || '加载详情失败')
  } finally {
    detailLoading.value = false
  }
}
async function showExDetail(row) {
  detailLoading.value = true
  openDetailShell({ title: `异常 #${row.id}`, kind: 'text' })
  try {
    const d = await fetchExceptionDetail(row.id)
    detailMeta.value = d.path || d.exceptionClass || ''
    detailText.value = [
      `路径：${d.path || ''}`,
      `类：${d.exceptionClass || ''}`,
      `消息：${d.message || ''}`,
      '',
      d.stackTrace || '（无堆栈）'
    ].join('\n')
  } catch (e) {
    closeDetail()
    ElMessage.error(e.message || '加载详情失败')
  } finally {
    detailLoading.value = false
  }
}
async function showFeishuDetail(row) {
  detailLoading.value = true
  openDetailShell({
    title: `飞书推送 #${row.id}`,
    meta: [row.channelLabel || row.channel, row.formNo, row.status].filter(Boolean).join(' · '),
    kind: 'text'
  })
  try {
    const d = await fetchFeishuOutboxDetail(row.id)
    const canImage = d.canPreviewImage === true || d.payloadKind === 'image'
    detailMeta.value = [d.channelLabel || d.channel, d.formNo, d.status].filter(Boolean).join(' · ')
    detailText.value = d.payloadText || ''
    if (canImage) {
      detailKind.value = 'image'
      const blob = await fetchFeishuOutboxPreviewImage(row.id)
      if (blob && blob.size > 0) {
        detailObjectUrl = URL.createObjectURL(blob)
        detailImageUrl.value = detailObjectUrl
      }
    }
  } catch (e) {
    closeDetail()
    ElMessage.error(e.message || '加载详情失败')
  } finally {
    detailLoading.value = false
  }
}

watch([panel, healthKey, tab, rows, () => watermark.hotRows, metricSeries], () => {
  nextTick(renderCharts)
})
watch(healthKey, () => {
  if (panel.value === 'health') loadMetricSeries()
})

onMounted(() => {
  tickClock()
  clockTimer = setInterval(tickClock, 1000)
  healthTimer = setInterval(() => {
    if (authenticated.value) loadHealth()
  }, pollSec * 1000)
  nextTick(() => {
    renderCharts()
    window.addEventListener('resize', resizeCharts)
    if (typeof ResizeObserver !== 'undefined' && chartEl.value) {
      resizeObs = new ResizeObserver(() => resizeCharts())
      resizeObs.observe(chartEl.value)
    }
  })
})
onBeforeUnmount(() => {
  if (clockTimer) clearInterval(clockTimer)
  if (healthTimer) clearInterval(healthTimer)
  window.removeEventListener('resize', resizeCharts)
  resizeObs?.disconnect()
  chart?.dispose()
  revokeDetailImage()
})
</script>

<style scoped>
/* 深海蓝驾驶舱 · echarts-bigscreen 主题 */
.sr {
  --bg-main: #07111f;
  --bg-panel: rgba(16, 40, 84, 0.45);
  --border-glow: #1e5d8f;
  --text-title: #e6f7ff;
  --text-main: #c0d8f0;
  --text-sub: #6b93b8;
  --accent: #00d4ff;
  --accent-warn: #ffb84d;
  --accent-danger: #ff5f5f;
  --teal: #2bb3a0;
  --amber: #d4a017;
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  color: var(--text-main);
  background:
    radial-gradient(900px 420px at 50% -10%, rgba(0, 212, 255, 0.08), transparent 55%),
    linear-gradient(180deg, #0a1628 0%, var(--bg-main) 100%);
  font-family: 'IBM Plex Sans', 'Noto Sans SC', 'PingFang SC', 'Segoe UI', sans-serif;
  font-size: 12px;
}
.sr-bg {
  position: absolute;
  inset: 0;
  pointer-events: none;
  opacity: 0.4;
  background-image:
    linear-gradient(rgba(0, 212, 255, 0.04) 1px, transparent 1px),
    linear-gradient(90deg, rgba(0, 212, 255, 0.04) 1px, transparent 1px);
  background-size: 28px 28px;
  mask-image: radial-gradient(ellipse at 50% 20%, #000 25%, transparent 75%);
}
.sr-placeholder { flex: 1; }
.sr-body {
  position: relative;
  z-index: 1;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 6px 8px 8px;
  overflow: hidden;
}
.sr-forbidden {
  margin: 40px auto;
  padding: 16px 20px;
  border: 1px solid var(--border-glow);
  background: var(--bg-panel);
  color: var(--text-sub);
}

.sr-head {
  flex-shrink: 0;
  display: grid;
  grid-template-columns: 1fr auto 1fr;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border: 1px solid var(--border-glow);
  background: var(--bg-panel);
}
.sr-brand { display: flex; align-items: center; gap: 8px; }
.sr-brand-mark {
  width: 4px;
  height: 26px;
  background: linear-gradient(180deg, var(--accent), #3a7bd5);
}
.sr-brand h1 {
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  color: var(--text-title);
  letter-spacing: 0.06em;
  text-shadow: 0 0 12px rgba(0, 212, 255, 0.25);
}
.sr-brand p { margin: 0; font-size: 10px; color: var(--text-sub); }
.sr-clock {
  justify-self: center;
  font-family: 'IBM Plex Mono', Consolas, monospace;
  font-size: 13px;
  color: var(--accent);
  font-variant-numeric: tabular-nums;
}
.sr-head-right {
  justify-self: end;
  display: flex;
  align-items: center;
  gap: 6px;
}
.sr-user {
  font-size: 11px;
  color: var(--text-sub);
  max-width: 90px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sr-btn {
  appearance: none;
  border: 1px solid var(--border-glow);
  background: rgba(7, 17, 31, 0.55);
  color: var(--text-main);
  font-size: 11px;
  font-weight: 650;
  line-height: 1;
  padding: 5px 9px;
  cursor: pointer;
}
.sr-btn:disabled { opacity: 0.45; cursor: not-allowed; }
.sr-btn.sm { padding: 4px 8px; }
.sr-btn.primary {
  background: linear-gradient(180deg, #34e0ff, #00a8cc);
  border-color: #007a96;
  color: #041018;
}
.sr-btn.ghost {
  background: transparent;
  color: var(--accent);
  border-color: rgba(0, 212, 255, 0.35);
}

/* 简略导航条 */
.sr-nav {
  flex-shrink: 0;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 12px;
  padding: 4px 6px;
  border: 1px solid rgba(30, 93, 143, 0.55);
  background: rgba(7, 17, 31, 0.35);
}
.sr-nav-group {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
}
.sr-nav-sep {
  width: 1px;
  height: 18px;
  background: rgba(0, 212, 255, 0.28);
  flex-shrink: 0;
}
.sr-pill {
  appearance: none;
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 8px;
  border: 1px solid rgba(30, 93, 143, 0.55);
  background: rgba(10, 26, 60, 0.55);
  color: var(--text-main);
  cursor: pointer;
  font-family: inherit;
  line-height: 1.2;
}
.sr-pill em {
  font-style: normal;
  font-size: 11px;
  color: var(--text-sub);
}
.sr-pill b {
  font-family: 'IBM Plex Mono', Consolas, monospace;
  font-size: 12px;
  font-weight: 600;
  color: var(--accent);
}
.sr-pill.active {
  border-color: var(--accent);
  background: rgba(0, 212, 255, 0.12);
  box-shadow: 0 0 0 1px rgba(0, 212, 255, 0.2);
}
.sr-pill.ok .sr-dot { background: #00f2a9; box-shadow: 0 0 6px rgba(0, 242, 169, 0.6); }
.sr-pill.bad .sr-dot { background: var(--accent-danger); box-shadow: 0 0 6px rgba(255, 95, 95, 0.55); }
.sr-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--text-sub);
}
.sr-nav-meta {
  margin-left: auto;
  font-size: 10px;
  color: var(--text-sub);
  white-space: nowrap;
}

/* 主舞台：图表大、明细次之 */
.sr-stage {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  overflow: hidden;
}
.sr-stage-head {
  flex-shrink: 0;
  display: flex;
  align-items: baseline;
  gap: 10px;
}
.sr-stage-head strong {
  font-size: 13px;
  color: var(--text-title);
  letter-spacing: 0.04em;
}
.sr-stage-head span {
  font-size: 10px;
  color: var(--text-sub);
  margin-left: auto;
}

.sr-charts {
  flex: 1.15;
  min-height: 240px;
  display: grid;
  grid-template-columns: minmax(0, 1fr);
  gap: 6px;
}
.sr-panel {
  position: relative;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 8px 10px 6px;
  background: var(--bg-panel);
  border: 1px solid var(--border-glow);
  box-shadow: inset 0 0 18px rgba(0, 212, 255, 0.06);
}
.sr-panel::before,
.sr-panel::after,
.corner-b::before,
.corner-b::after {
  content: '';
  position: absolute;
  width: 12px;
  height: 12px;
  border-color: var(--accent);
  border-style: solid;
  pointer-events: none;
}
.sr-panel::before { top: -1px; left: -1px; border-width: 2px 0 0 2px; }
.sr-panel::after { top: -1px; right: -1px; border-width: 2px 2px 0 0; }
.corner-b::before { bottom: -1px; left: -1px; border-width: 0 0 2px 2px; top: auto; right: auto; }
.corner-b::after { bottom: -1px; right: -1px; border-width: 0 2px 2px 0; top: auto; left: auto; }
.sr-panel-title {
  flex-shrink: 0;
  margin: 0 0 4px;
  padding-left: 8px;
  border-left: 3px solid var(--accent);
  font-size: 12px;
  color: var(--text-title);
}
.sr-chart {
  flex: 1;
  min-height: 0;
  width: 100%;
}

.sr-detail-zone {
  flex: 0.85;
  min-height: 160px;
  display: flex;
  flex-direction: column;
  gap: 5px;
  padding: 6px 8px;
  border: 1px solid var(--border-glow);
  background: rgba(7, 17, 31, 0.45);
  overflow: hidden;
}
.sr-filters {
  flex-shrink: 0;
  display: flex;
  flex-wrap: wrap;
  gap: 5px;
  align-items: center;
}
.sr-table-wrap {
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.sr-table {
  width: 100%;
  --el-table-bg-color: transparent;
  --el-table-tr-bg-color: transparent;
  --el-table-header-bg-color: rgba(16, 40, 84, 0.95);
  --el-table-row-hover-bg-color: rgba(0, 212, 255, 0.08);
  --el-table-border-color: rgba(30, 93, 143, 0.35);
  --el-table-text-color: var(--text-main);
  --el-table-header-text-color: var(--accent);
  background: transparent;
}
.sr-table :deep(.el-table .cell) {
  white-space: nowrap !important;
  overflow: hidden !important;
  text-overflow: ellipsis !important;
  line-height: 22px !important;
}
.sr-table :deep(th.el-table__cell),
.sr-table :deep(td.el-table__cell) {
  font-size: 11px;
  padding: 0 !important;
  height: 28px;
}
.sr-table :deep(.el-table__empty-text) { color: var(--text-sub); }
.sr-pager {
  flex-shrink: 0;
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 8px;
}
.sr-hint { font-size: 10px; color: var(--text-sub); }

.sr :deep(.el-input__wrapper),
.sr :deep(.el-select__wrapper) {
  background: rgba(7, 17, 31, 0.7) !important;
  box-shadow: 0 0 0 1px var(--border-glow) inset !important;
  min-height: 26px !important;
}
.sr :deep(.el-input__inner),
.sr :deep(.el-select__placeholder),
.sr :deep(.el-select__selected-item) {
  color: var(--text-main) !important;
  font-size: 11px !important;
}
.sr :deep(.el-pagination) {
  --el-pagination-bg-color: transparent;
  --el-pagination-button-color: var(--text-sub);
  --el-pagination-text-color: var(--text-sub);
  --el-color-primary: var(--accent);
}

.sr-detail-layer {
  position: fixed;
  inset: 0;
  z-index: 4000;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px 16px;
  background: rgba(3, 8, 16, 0.78);
  backdrop-filter: blur(6px);
}
.sr-detail {
  width: min(560px, 96vw);
  max-height: min(84vh, 720px);
  display: flex;
  flex-direction: column;
  border: 1px solid var(--border-glow);
  background: linear-gradient(180deg, #102854 0%, #0a1628 100%);
  color: var(--text-main);
  box-shadow: 0 24px 64px rgba(0, 0, 0, 0.55);
}
.sr-detail.wide { width: min(920px, 96vw); max-height: min(90vh, 860px); }
.sr-detail-head {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px 10px;
  border-bottom: 1px solid rgba(30, 93, 143, 0.45);
}
.sr-detail-head strong { display: block; font-size: 14px; color: var(--text-title); }
.sr-detail-head p {
  margin: 4px 0 0;
  font-size: 11px;
  color: var(--text-sub);
  font-family: 'IBM Plex Mono', Consolas, monospace;
}
.sr-detail-x {
  margin-left: auto;
  width: 28px;
  height: 28px;
  border: 1px solid var(--border-glow);
  background: rgba(7, 17, 31, 0.55);
  color: var(--accent);
  font-size: 18px;
  cursor: pointer;
}
.sr-detail-body { flex: 1; min-height: 120px; overflow: auto; padding: 12px 16px; }
.sr-detail-text,
.sr-detail-hint {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: 'IBM Plex Mono', Consolas, monospace;
  font-size: 12px;
  line-height: 1.55;
}
.sr-detail-hint {
  margin-top: 10px;
  padding-top: 8px;
  border-top: 1px dashed rgba(30, 93, 143, 0.45);
  font-size: 11px;
  color: var(--text-sub);
}
.sr-detail-frame {
  border: 1px solid var(--border-glow);
  background: #081420;
  padding: 8px;
  overflow: auto;
  max-height: min(68vh, 640px);
}
.sr-detail-frame img { display: block; max-width: 100%; height: auto; margin: 0 auto; }
.sr-detail-empty { padding: 28px 12px; text-align: center; color: var(--text-sub); }
.sr-detail-foot {
  display: flex;
  justify-content: flex-end;
  padding: 10px 16px 14px;
  border-top: 1px solid rgba(30, 93, 143, 0.35);
}

@media (max-width: 960px) {
  .sr-charts { min-height: 260px; }
  .sr-nav-meta { display: none; }
  .sr-head { grid-template-columns: 1fr; }
  .sr-clock { justify-self: start; }
  .sr-head-right { justify-self: start; }
}
@media (prefers-reduced-motion: reduce) {
  .sr-btn, .sr-pill, .sr-panel { transition: none; }
}
</style>
