<template>
  <div class="workbench">
    <header class="wb-header">
      <div class="wb-header-inner">
        <div class="wb-brand">
          <div class="wb-brand-icon">A</div>
          <div>
            <h1 class="wb-title">项目运营指令执行工作台</h1>
            <p class="wb-sub">指令执行 / 状态跟踪 / 历史回溯，一屏完成</p>
          </div>
        </div>
        <div class="wb-header-right">
          <button type="button" class="wb-guide-btn" title="操作说明书" @click="diagramGuideVisible = true">
            操作说明书
          </button>
          <span class="wb-mono-pill">{{ todayText }}</span>
          <span class="wb-ok-pill"><i class="dot" />系统正常</span>
        </div>
      </div>
    </header>

    <el-dialog
      v-model="diagramGuideVisible"
      title="操作说明书 · Agent 流程图"
      width="92%"
      top="4vh"
      destroy-on-close
      append-to-body
      class="agent-guide-dialog"
    >
      <iframe
        class="agent-guide-frame"
        src="/main/agent_diagrams.html"
        title="Agent 流程图"
      />
      <template #footer>
        <el-button @click="diagramGuideVisible = false">关闭</el-button>
        <el-button type="primary" @click="openDiagramGuideInTab">新标签打开</el-button>
      </template>
    </el-dialog>

    <main class="wb-main">
      <!-- 1. 指令选择 -->
      <section class="sec">
        <div class="sec-head">
          <div class="sec-icon">⚡</div>
          <div>
            <h2>指令选择</h2>
            <p>选择指令并填写参数（如需），点击立即执行触发</p>
          </div>
        </div>
        <div class="sec-body">
          <div class="group-label">已接入业务实例（下发 → Agent 执行 → 查询反馈 → 飞书）</div>
          <div class="cmd-grid ready-grid">
            <button
              v-for="cmd in readyCommands"
              :key="cmd.commandCode"
              type="button"
              class="cmd-card"
              :class="{ selected: selectedCode === cmd.commandCode, dimmed: executing && selectedCode !== cmd.commandCode }"
              :disabled="executing"
              @click="selectCommand(cmd)"
            >
              <div class="cmd-card-top">
                <span class="cmd-emoji">{{ cmd.icon }}</span>
                <span class="cmd-badge" :class="cmd.type">{{ cmd.type === 'scheduled' ? '定时任务' : '手动触发' }}</span>
              </div>
              <div class="cmd-name">{{ cmd.name }}</div>
              <div class="flow-chain">
                <span v-for="(step, i) in cmd.flowChain" :key="i" class="flow-step">
                  <span class="flow-text">{{ step }}</span>
                  <span v-if="i < cmd.flowChain.length - 1" class="flow-arrow">→</span>
                </span>
              </div>
            </button>
          </div>

          <div class="group-label pending-label">待接入（仅占位，暂不可执行）</div>
          <div class="cmd-grid pending-grid">
            <button
              v-for="cmd in pendingCommands"
              :key="cmd.commandCode"
              type="button"
              class="cmd-card pending"
              :class="{ selected: selectedCode === cmd.commandCode }"
              :disabled="executing"
              @click="selectCommand(cmd)"
            >
              <div class="cmd-card-top">
                <span class="cmd-emoji">{{ cmd.icon }}</span>
                <span class="cmd-badge manual">手动触发</span>
              </div>
              <div class="cmd-name">{{ cmd.name }}</div>
              <p class="cmd-desc">{{ cmd.shortDesc }}</p>
            </button>
          </div>

          <div v-if="selectedCommand && selectedCommand.needsParams" class="param-box">
            <div class="param-label">查询参数（{{ selectedCommand.paramLabel }}）</div>
            <div class="param-row">
              <el-input
                v-model="paramValue"
                :placeholder="'请输入' + selectedCommand.paramLabel"
                :disabled="executing"
                clearable
              />
              <el-button :disabled="executing || !selectedCommand.ready" @click="handleExecute">查询</el-button>
            </div>
            <p v-if="paramError" class="err-text">{{ paramError }}</p>
          </div>

          <div class="exec-bar">
            <p class="exec-hint">
              <template v-if="selectedCommand">
                当前选择：<b>{{ selectedCommand.name }}</b>
                · {{ selectedCommand.ready ? (selectedCommand.type === 'scheduled' ? '定时任务 · 已串联' : '手动触发 · 已串联') : '待接入' }}
              </template>
              <template v-else>点击上方「已接入业务实例」卡片，再立即执行</template>
            </p>
            <div class="exec-actions">
              <el-button
                type="primary"
                :loading="executing"
                :disabled="!selectedCommand || executing || !selectedCommand.ready"
                @click="handleExecute"
              >
                {{ executing ? '执行中' : '立即执行' }}
              </el-button>
              <el-button
                type="danger"
                plain
                :loading="stopping"
                :disabled="!canStop"
                @click="handleStop"
              >
                停止执行
              </el-button>
            </div>
          </div>
        </div>
      </section>

      <!-- 2. 执行反馈 -->
      <section class="sec">
        <div class="sec-head">
          <div class="sec-icon">◎</div>
          <div>
            <h2>执行反馈</h2>
            <p>实时跟踪执行进度与结果</p>
          </div>
        </div>
        <div class="sec-body">
          <div v-if="phase === 'idle'" class="empty-box">
            <p>选择指令并点击立即执行后，这里将展示执行进度</p>
          </div>
          <template v-else>
            <div class="step-bar">
              <div v-for="(s, idx) in feedbackSteps" :key="s.key" class="step-item">
                <div class="step-node" :class="s.state">
                  <span v-if="s.state === 'done'">✓</span>
                  <span v-else-if="s.state === 'failed'">×</span>
                  <span v-else-if="s.state === 'current' && s.key === 'running'" class="spin">…</span>
                  <span v-else>{{ idx + 1 }}</span>
                </div>
                <div class="step-label">{{ s.label }}</div>
                <div v-if="idx < feedbackSteps.length - 1" class="step-line" :class="{ on: s.state === 'done' }" />
              </div>
            </div>

            <div class="status-strip" :class="stripTone">
              <div class="status-strip-main">
                <span v-if="selectedCommand" class="instance-chip">{{ selectedCommand.name }}</span>
                <span class="status-msg">{{ statusMessage }}</span>
                <span v-if="commandId" class="wb-mono">{{ commandId }}</span>
              </div>
              <el-button v-if="phase === 'trigger-error' || statusText === 'FAILED'" size="small" @click="handleRetry">重试</el-button>
            </div>

            <div v-if="timelineItems.length" class="timeline">
              <div v-for="(item, idx) in timelineItems" :key="idx" class="tl-item">
                <div class="tl-rail">
                  <span class="tl-dot" :class="item.tone" />
                  <span v-if="idx < timelineItems.length - 1" class="tl-line" />
                </div>
                <div class="tl-body">
                  <div class="tl-head">
                    <span :class="'tl-title ' + item.tone">{{ item.title }}</span>
                    <span v-if="item.time" class="wb-mono muted">{{ item.time }}</span>
                  </div>
                  <pre v-if="item.detail" class="tl-detail">{{ item.detail }}</pre>
                </div>
              </div>
            </div>

            <div v-if="statusText === 'SUCCESS'" class="result-ok">
              <div v-if="filePath" class="file-line">文件：{{ filePath }}</div>
              <p class="ok-text">执行成功。文件已由后端自动推送飞书（若已配置）。</p>
            </div>
            <div v-if="statusText === 'FAILED' || phase === 'trigger-error'" class="result-fail">
              <div class="fail-title">执行失败</div>
              <div class="fail-body">{{ errorText || '未知错误' }}</div>
              <div v-if="errorScreenshotSrc" class="fail-shot">
                <div class="fail-shot-title">失败现场截图</div>
                <img :src="errorScreenshotSrc" alt="失败现场截图" class="fail-shot-img">
                <div v-if="errorScreenshotTimeText" class="fail-shot-time">截图时间：{{ errorScreenshotTimeText }}</div>
              </div>
            </div>

            <el-collapse v-if="rawJson" class="raw-wrap">
              <el-collapse-item title="查看原始 JSON" name="raw">
                <pre class="json">{{ rawJson }}</pre>
              </el-collapse-item>
            </el-collapse>
          </template>
        </div>
      </section>

      <!-- 3. 定时任务 -->
      <section class="sec">
        <div class="sec-head">
          <div class="sec-icon">⏱</div>
          <div>
            <h2>定时任务</h2>
            <p>已配置为定时触发的指令与最近结果</p>
          </div>
          <el-button class="sec-action" size="small" :loading="historyLoading" @click="loadHistory">刷新</el-button>
        </div>
        <div class="sec-body">
          <el-table :data="scheduledRows" size="small" class="wb-table" empty-text="暂无定时任务">
            <el-table-column prop="name" label="任务名称" min-width="160" />
            <el-table-column prop="cycle" label="执行周期" min-width="120" />
            <el-table-column prop="nextRun" label="下次执行" min-width="120" />
            <el-table-column label="上次结果" min-width="100">
              <template #default="{ row }">
                <span class="pill" :class="statusPill(row.lastStatus)">{{ statusLabel(row.lastStatus) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-button link type="primary" @click="selectCommand(row.cmd); handleExecute()">立即执行</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <!-- 4. 历史记录 -->
      <section class="sec collapsible">
        <button type="button" class="sec-head clickable" @click="historyOpen = !historyOpen">
          <div class="sec-icon">☰</div>
          <div>
            <h2>历史记录</h2>
            <p>按指令与状态筛选最近执行记录</p>
          </div>
          <span class="chev" :class="{ open: historyOpen }">▾</span>
        </button>
        <div v-show="historyOpen" class="sec-body">
          <div class="filters">
            <el-select v-model="histFilter.businessType" clearable placeholder="指令" style="width: 180px" @change="loadHistory">
              <el-option v-for="c in executableCommands" :key="c.commandCode" :label="c.name" :value="c.businessType" />
            </el-select>
            <el-select v-model="histFilter.status" clearable placeholder="状态" style="width: 140px" @change="loadHistory">
              <el-option label="SUCCESS" value="SUCCESS" />
              <el-option label="FAILED" value="FAILED" />
              <el-option label="EXECUTING" value="EXECUTING" />
              <el-option label="CREATED" value="CREATED" />
            </el-select>
            <el-button size="small" :loading="historyLoading" @click="loadHistory">查询</el-button>
          </div>
          <el-table :data="historyRows" size="small" class="wb-table" v-loading="historyLoading" empty-text="暂无记录">
            <el-table-column prop="commandId" label="指令 ID" min-width="170">
              <template #default="{ row }"><span class="wb-mono">{{ row.commandId }}</span></template>
            </el-table-column>
            <el-table-column label="指令名称" min-width="140">
              <template #default="{ row }">{{ bizName(row.businessType) }}</template>
            </el-table-column>
            <el-table-column prop="source" label="来源" min-width="110" />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <span class="pill" :class="statusPill(row.status)">{{ row.status }}</span>
              </template>
            </el-table-column>
            <el-table-column label="开始时间" min-width="160">
              <template #default="{ row }"><span class="wb-mono">{{ formatTime(row.createdAt) }}</span></template>
            </el-table-column>
            <el-table-column label="更新时间" min-width="160">
              <template #default="{ row }"><span class="wb-mono">{{ formatTime(row.updatedAt) }}</span></template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openHistoryDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <!-- 5. 使用说明 + 对接说明 -->
      <section class="sec collapsible">
        <button type="button" class="sec-head clickable" @click="guideOpen = !guideOpen">
          <div class="sec-icon">📘</div>
          <div>
            <h2>使用说明</h2>
            <p>指令用途、步骤与对接 API 说明</p>
          </div>
          <span class="chev" :class="{ open: guideOpen }">▾</span>
        </button>
        <div v-show="guideOpen" class="sec-body guide-body">
          <div v-for="cmd in commands" :key="'g-' + cmd.commandCode" class="guide-card">
            <div class="guide-card-top">
              <span class="cmd-emoji">{{ cmd.icon }}</span>
              <b>{{ cmd.name }}</b>
              <span class="cmd-badge" :class="cmd.type">{{ cmd.type === 'scheduled' ? '定时任务' : '手动触发' }}</span>
            </div>
            <p>{{ cmd.description }}</p>
          </div>

          <div class="api-guide">
            <div class="api-guide-head">
              <span>对接说明（无 Token）</span>
              <el-button size="small" @click="copyGuide">复制</el-button>
            </div>
            <pre>{{ guideText }}</pre>
          </div>
        </div>
      </section>
    </main>

    <footer class="wb-footer">项目运营部 · 自动化操作工作台</footer>

    <el-dialog v-model="detailVisible" title="执行详情" width="720px" destroy-on-close>
      <pre class="json">{{ detailJson }}</pre>
    </el-dialog>
  </div>
</template>

<script>
import { dispatchCommandGet, getCommandDetail, listCommands, cancelCommand, getApiBase } from '../api/agentCommandApi'

const TERMINAL = new Set(['SUCCESS', 'FAILED', 'HUMAN_REQUIRED', 'CANCELLED'])
const POLL_MS = 2000
const FEISHU_WAIT_POLLS = 10

const COMMANDS = [
  {
    commandCode: 'thursday_work_order_full_download',
    name: 'icord工单导出',
    type: 'scheduled',
    icon: '📋',
    needsParams: false,
    paramLabel: '',
    businessType: 'portal_icord',
    commandId: 'PORTAL-WORKORDER-001',
    ready: true,
    cycle: '每周四 09:00',
    nextRun: '每周四 09:00',
    flowChain: ['iPortal登录', 'iCoRD', '生产/工单信息(苏州)', '填工单号', '页面内查询', 'Excel导出', '暂存', '飞书'],
    shortDesc: 'iPortal → iCoRD → 工单信息(苏州) → 查询 → Excel → 飞书',
    description: '完整链路：下发 portal_icord → Agent 登录 iPortal → 进 iCoRD → 生产/工单信息(苏州) → 填 FO6841268L01 → 点页面内「查询」→ Excel导出 → 暂存 → poi-service 推飞书。查询反馈用同一 commandId=PORTAL-WORKORDER-001。'
  },
  {
    commandCode: 'project_value_analysis_download',
    name: '外发泰国台账导出',
    type: 'scheduled',
    icon: '🌏',
    needsParams: false,
    paramLabel: '',
    businessType: 'out_th_export',
    commandId: 'OUTTH-EXPORT-001',
    ready: true,
    cycle: '每周四 10:00',
    nextRun: '每周四 10:00',
    flowChain: ['iPortal登录', 'iCoRD', '物料/外发泰国', '切/outTH/', '文件库登录', '扩展/导出', '开始导出', '暂存', '飞书'],
    shortDesc: 'iPortal → iCoRD → 外发泰国 → 扩展导出 → 飞书',
    description: '完整链路：下发 out_th_export → Agent 登录 iPortal → 进 iCoRD → 物料/外发泰国 → 切 /outTH/ → 文件库登录 → 扩展/导出 → 开始导出 → 暂存 → poi-service 推飞书。查询反馈用同一 commandId=OUTTH-EXPORT-001。'
  },
  {
    commandCode: 'bom_download',
    name: 'BOM下载',
    type: 'manual',
    icon: '📦',
    needsParams: true,
    paramLabel: '料号',
    businessType: '',
    commandId: '',
    ready: false,
    flowChain: [],
    shortDesc: '按料号下载 BOM（接口待配置）',
    description: '选中本指令 → 填写料号 → 点击查询/立即执行。当前执行 API 尚未接入 poi-service，暂不可真实触发。'
  },
  {
    commandCode: 'material_query',
    name: '物料查询',
    type: 'manual',
    icon: '🔍',
    needsParams: true,
    paramLabel: '料号',
    businessType: '',
    commandId: '',
    ready: false,
    flowChain: [],
    shortDesc: '按料号查询物料（接口待配置）',
    description: '选中本指令 → 填写料号 → 点击查询/立即执行。当前执行 API 尚未接入 poi-service，暂不可真实触发。'
  }
]

export default {
  name: 'AgentCommandHome',
  data() {
    return {
      commands: COMMANDS,
      selectedCode: null,
      paramValue: '',
      paramError: '',
      phase: 'idle',
      executing: false,
      stopping: false,
      commandId: '',
      statusText: '',
      progressLines: [],
      timelineItems: [],
      filePath: '',
      errorText: '',
      errorScreenshot: '',
      errorScreenshotFormat: '',
      errorScreenshotAt: null,
      rawJson: '',
      pollTimer: null,
      pollCount: 0,
      feishuWaitCount: 0,
      historyOpen: false,
      guideOpen: false,
      diagramGuideVisible: false,
      historyLoading: false,
      historyRows: [],
      histFilter: { businessType: '', status: '' },
      detailVisible: false,
      detailJson: '',
      lastStatusByBiz: {}
    }
  },
  computed: {
    todayText() {
      const d = new Date()
      const week = ['日', '一', '二', '三', '四', '五', '六']
      const pad = (n) => String(n).padStart(2, '0')
      return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} 周${week[d.getDay()]}`
    },
    selectedCommand() {
      return this.commands.find((c) => c.commandCode === this.selectedCode) || null
    },
    canStop() {
      if (this.stopping) return false
      if (this.executing) return true
      if (this.commandId) {
        return ['CREATED', 'PLANNING', 'EXECUTING', 'WAITING', 'VERIFYING', 'RETRY', 'HUMAN_REQUIRED'].includes(
          this.statusText
        )
      }
      // 无 commandId 也可点：走统一停止接口停当前在跑任务
      return true
    },
    readyCommands() {
      return this.commands.filter((c) => c.ready)
    },
    pendingCommands() {
      return this.commands.filter((c) => !c.ready)
    },
    executableCommands() {
      return this.readyCommands
    },
    scheduledRows() {
      return this.commands
        .filter((c) => c.type === 'scheduled')
        .map((cmd) => ({
          cmd,
          name: cmd.name,
          cycle: cmd.cycle,
          nextRun: cmd.nextRun,
          lastStatus: this.lastStatusByBiz[cmd.businessType] || ''
        }))
    },
    apiBase() {
      return getApiBase()
    },
    directBase() {
      return getApiBase()
    },
    guideText() {
      const base = this.directBase
      return [
        '两个已接入业务实例（下发与查询必须用同一 commandId 串联）：',
        `API Base（poi-service :8081）：${base}`,
        '',
        '实例 A：icord工单导出',
        `下发：${base}/agent/commands/dispatch?commandId=PORTAL-WORKORDER-001&businessType=portal_icord&source=debug_console`,
        `查询：${base}/agent/commands/PORTAL-WORKORDER-001`,
        '业务：iPortal登录 → iCoRD → 生产/工单信息(苏州) → 填工单号 → 页面内查询 → Excel导出 → 暂存 → 飞书',
        '',
        '实例 B：外发泰国台账导出',
        `下发：${base}/agent/commands/dispatch?commandId=OUTTH-EXPORT-001&businessType=out_th_export&source=debug_console`,
        `查询：${base}/agent/commands/OUTTH-EXPORT-001`,
        '业务：iPortal登录 → iCoRD → 物料/外发泰国 → 切/outTH/ → 文件库登录 → 扩展/导出 → 开始导出 → 暂存 → 飞书',
        '',
        '鉴权：无 Token。同 businessType 已有在跑任务时禁止重复下发。',
        `停止（统一，无需拼指令）：GET ${base}/agent/commands/cancel`
      ].join('\n')
    },
    statusMessage() {
      if (this.phase === 'triggering') return '正在提交执行请求…'
      if (this.phase === 'trigger-error') return this.errorText || '触发执行失败'
      if (this.statusText === 'CREATED' || this.statusText === 'PLANNING') return '排队中，等待执行'
      if (['EXECUTING', 'WAITING', 'VERIFYING', 'RETRY'].includes(this.statusText)) {
        return this.progressLines[0] || '正在执行…'
      }
      if (this.statusText === 'SUCCESS') return '执行成功'
      if (this.statusText === 'CANCELLED') return '已停止执行'
      if (this.statusText === 'FAILED') return this.errorText || '执行失败'
      if (this.statusText === 'HUMAN_REQUIRED') return '需要人工介入'
      return this.statusText || '处理中…'
    },
    errorScreenshotSrc() {
      if (!this.errorScreenshot) return ''
      const fmt = (this.errorScreenshotFormat || 'png').toLowerCase()
      return `data:image/${fmt};base64,${this.errorScreenshot}`
    },
    errorScreenshotTimeText() {
      if (!this.errorScreenshotAt) return ''
      return this.formatTime(new Date(this.errorScreenshotAt).toISOString())
    },
    stripTone() {
      if (this.phase === 'trigger-error' || this.statusText === 'FAILED') return 'fail'
      if (this.statusText === 'SUCCESS') return 'ok'
      return 'run'
    },
    feedbackSteps() {
      const queued = this.nodeState('queued')
      const running = this.nodeState('running')
      const result = this.nodeState('result')
      return [
        { key: 'queued', label: '排队中', state: queued },
        { key: 'running', label: '执行中', state: running },
        { key: 'result', label: '结果', state: result }
      ]
    }
  },
  mounted() {
    if (this.readyCommands.length) {
      this.selectedCode = this.readyCommands[0].commandCode
    }
    this.loadHistory()
  },
  beforeUnmount() {
    this.stopPoll()
  },
  methods: {
    openDiagramGuideInTab() {
      window.open('/main/agent_diagrams.html', '_blank')
    },
    nodeState(key) {
      const st = this.statusText
      const failed = this.phase === 'trigger-error' || st === 'FAILED'
      const success = st === 'SUCCESS'
      const running = ['EXECUTING', 'WAITING', 'VERIFYING', 'RETRY', 'HUMAN_REQUIRED'].includes(st)
      const queued = this.phase === 'triggering' || ['CREATED', 'PLANNING'].includes(st)
      if (key === 'queued') {
        if (success || failed || running) return 'done'
        if (queued) return 'current'
        return 'pending'
      }
      if (key === 'running') {
        if (success || failed) return 'done'
        if (running) return 'current'
        return 'pending'
      }
      if (success) return 'done'
      if (failed) return 'failed'
      return 'pending'
    },
    selectCommand(cmd) {
      if (this.executing) return
      this.selectedCode = cmd.commandCode
      this.paramValue = ''
      this.paramError = ''
    },
    seedChainTimeline(cmd) {
      const chain = (cmd && cmd.flowChain) || []
      this.timelineItems = chain.map((title, idx) => ({
        title: `${idx + 1}/${chain.length} ${title}`,
        detail: idx === 0 ? '已提交下发，等待 Agent 回报步骤…' : '待执行',
        tone: idx === 0 ? 'run' : 'muted',
        time: ''
      }))
    },
    bizName(businessType) {
      const hit = this.commands.find((c) => c.businessType === businessType)
      return hit ? hit.name : businessType || '-'
    },
    statusLabel(status) {
      if (!status) return '未执行'
      return status
    },
    statusPill(status) {
      if (status === 'SUCCESS') return 'ok'
      if (status === 'FAILED' || status === 'CANCELLED') return 'fail'
      if (!status) return 'muted'
      return 'run'
    },
    formatTime(v) {
      if (!v) return '-'
      const s = String(v).replace('T', ' ')
      return s.length > 19 ? s.slice(0, 19) : s
    },
    stopPoll() {
      if (this.pollTimer) {
        clearInterval(this.pollTimer)
        this.pollTimer = null
      }
    },
    buildTimeline(data) {
      const items = []
      const p = data && data.progress
      const steps = p && Array.isArray(p.steps) ? p.steps : []
      if (steps.length) {
        steps.forEach((step) => {
          if (!step || !step.index) return
          if (p.current && step.index > p.current && step.status === 'pending') return
          const failed = step.status === 'failed'
          const ok = step.status === 'success'
          items.push({
            title: `${step.index}/${p.total || '?'} ${step.description || step.action || ''}`,
            detail: (step.logs || []).join('\n'),
            tone: failed ? 'fail' : ok ? 'ok' : 'run',
            time: ''
          })
        })
        return items.reverse()
      }
      const lines = this.buildProgressLines(data)
      return lines.map((line) => ({
        title: line,
        detail: '',
        tone: /fail|失败|error/i.test(line) ? 'fail' : /success|成功/i.test(line) ? 'ok' : 'run',
        time: ''
      }))
    },
    buildProgressLines(data) {
      if (data && data.progress && Array.isArray(data.progress.log) && data.progress.log.length) {
        return [...data.progress.log].reverse()
      }
      if (data && data.progressLog) {
        return String(data.progressLog).split('\n').filter(Boolean).reverse()
      }
      return []
    },
    renderDetail(data) {
      this.statusText = data.status || ''
      this.filePath = data.stagedPath || data.filePath || ''
      this.errorText = data.error || ''
      this.errorScreenshot = data.errorScreenshot || ''
      this.errorScreenshotFormat = data.errorScreenshotFormat || 'png'
      this.errorScreenshotAt = data.errorScreenshotAt || null
      this.rawJson = JSON.stringify(data, null, 2)
      this.progressLines = this.buildProgressLines(data)
      this.timelineItems = this.buildTimeline(data)
      if (data.businessType) {
        this.lastStatusByBiz = { ...this.lastStatusByBiz, [data.businessType]: data.status }
      }
    },
    shouldKeepPollingForFeishu(data) {
      return !!(data && data.status === 'SUCCESS' && !data.feishuPushed && !data.feishuPushMessage && this.feishuWaitCount < FEISHU_WAIT_POLLS)
    },
    async pollOnce() {
      const data = await getCommandDetail(this.commandId)
      this.renderDetail(data)
      if (this.shouldKeepPollingForFeishu(data)) {
        this.feishuWaitCount += 1
        return
      }
      if (TERMINAL.has(data.status)) {
        this.stopPoll()
        this.executing = false
        this.phase = 'terminal'
        if (data.status === 'SUCCESS') this.$message.success('执行完成')
        else if (data.status === 'FAILED') this.$message.error(data.error || '执行失败')
        this.loadHistory()
      }
    },
    async handleExecute() {
      const cmd = this.selectedCommand
      if (!cmd || this.executing) return
      if (cmd.needsParams && !String(this.paramValue || '').trim()) {
        this.paramError = '请先填写查询参数'
        return
      }
      this.paramError = ''
      if (!cmd.ready) {
        this.phase = 'trigger-error'
        this.errorText = `指令「${cmd.name}」尚未配置执行 API，暂不可触发`
        this.statusText = 'FAILED'
        this.commandId = ''
        this.timelineItems = []
        this.rawJson = ''
        return
      }
      try {
        this.stopPoll()
        this.executing = true
        this.phase = 'triggering'
        this.commandId = cmd.commandId
        this.statusText = 'CREATED'
        this.progressLines = []
        this.seedChainTimeline(cmd)
        this.filePath = ''
        this.errorText = ''
        this.errorScreenshot = ''
        this.errorScreenshotFormat = ''
        this.errorScreenshotAt = null
        this.rawJson = ''
        this.pollCount = 0
        this.feishuWaitCount = 0

        const created = await dispatchCommandGet({
          commandId: cmd.commandId,
          businessType: cmd.businessType,
          source: 'debug_console'
        })
        this.commandId = created.commandId || cmd.commandId
        this.phase = 'polling'
        this.renderDetail(created)
        if (!this.timelineItems.length) {
          this.seedChainTimeline(cmd)
        }
        this.pollTimer = setInterval(() => {
          this.pollOnce().catch((e) => {
            this.stopPoll()
            this.executing = false
            this.phase = 'trigger-error'
            this.errorText = e.message || '轮询失败'
            this.$message.error(this.errorText)
          })
        }, POLL_MS)
        await this.pollOnce()
      } catch (e) {
        this.executing = false
        this.phase = 'trigger-error'
        this.errorText = e.message || '下发失败'
        this.statusText = 'FAILED'
        this.$message.error(this.errorText)
      }
    },
    handleRetry() {
      this.handleExecute()
    },
    async handleStop() {
      const id = this.commandId || (this.selectedCommand && this.selectedCommand.commandId) || ''
      const biz = (this.selectedCommand && this.selectedCommand.businessType) || ''
      this.stopping = true
      try {
        // 统一停止：可不拼 commandId，后端自动停当前在跑任务
        const stopped = await cancelCommand(id || undefined, biz || undefined)
        this.stopPoll()
        this.executing = false
        this.phase = 'terminal'
        const one = Array.isArray(stopped) ? stopped[0] : stopped
        this.statusText = (one && one.status) || 'CANCELLED'
        this.errorText = ''
        if (one) {
          this.commandId = one.commandId || this.commandId
          this.renderDetail(one)
        }
        const tipId = (one && one.commandId) || id || '在跑任务'
        this.$message.success(`已停止：${tipId}`)
      } catch (e) {
        this.$message.error(e.message || '停止失败')
      } finally {
        this.stopping = false
      }
    },
    async loadHistory() {
      this.historyLoading = true
      try {
        const rows = await listCommands({
          businessType: this.histFilter.businessType || undefined,
          status: this.histFilter.status || undefined,
          limit: 50
        })
        this.historyRows = rows
        const map = { ...this.lastStatusByBiz }
        rows.forEach((r) => {
          if (!r.businessType || !r.status) return
          if (!map[r.businessType]) map[r.businessType] = r.status
        })
        this.lastStatusByBiz = map
      } catch (e) {
        this.$message.error(e.message || '加载历史失败')
      } finally {
        this.historyLoading = false
      }
    },
    openHistoryDetail(row) {
      this.detailJson = JSON.stringify(row, null, 2)
      this.detailVisible = true
    },
    copyGuide() {
      const text = this.guideText
      const done = () => this.$message.success('已复制对接说明')
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(text).then(done).catch(() => this.fallbackCopy(text))
      } else {
        this.fallbackCopy(text)
      }
    },
    fallbackCopy(text) {
      const ta = document.createElement('textarea')
      ta.value = text
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
      this.$message.success('已复制对接说明')
    }
  }
}
</script>

<style scoped>
.workbench {
  --bg: #f4f6f8;
  --card: #ffffff;
  --border: #d8dee6;
  --fg: #1f2933;
  --muted: #6b7785;
  --primary: #3b6ea5;
  --primary-soft: rgba(59, 110, 165, 0.1);
  --ok: #2f9e6b;
  --fail: #d64545;
  --radius: 2px;
  min-height: 100vh;
  background: var(--bg);
  color: var(--fg);
  font-family: "Segoe UI", "PingFang SC", "Microsoft YaHei", sans-serif;
}

.wb-header {
  background: #1b2430;
  border-bottom: 1px solid #111820;
}

.wb-header-inner,
.wb-main {
  max-width: 960px;
  margin: 0 auto;
  padding: 0 16px;
}

.wb-header-inner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 18px;
  padding-bottom: 18px;
}

.wb-brand {
  display: flex;
  align-items: center;
  gap: 12px;
}

.wb-brand-icon {
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius);
  background: var(--primary);
  color: #fff;
  font-weight: 700;
}

.wb-title {
  margin: 0;
  color: #fff;
  font-size: 18px;
  font-weight: 650;
}

.wb-sub {
  margin: 2px 0 0;
  color: rgba(255, 255, 255, 0.6);
  font-size: 12px;
}

.wb-header-right {
  display: flex;
  gap: 8px;
  align-items: center;
}

.wb-guide-btn {
  height: 28px;
  padding: 0 12px;
  border: 1px solid rgba(255, 255, 255, 0.28);
  border-radius: 8px;
  background: rgba(255, 255, 255, 0.1);
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  cursor: pointer;
  white-space: nowrap;
}

.wb-guide-btn:hover {
  background: rgba(255, 255, 255, 0.18);
}

.wb-mono-pill,
.wb-ok-pill {
  border: 1px solid rgba(255, 255, 255, 0.15);
  background: rgba(255, 255, 255, 0.05);
  color: rgba(255, 255, 255, 0.85);
  border-radius: var(--radius);
  padding: 4px 10px;
  font-size: 12px;
}

.wb-mono,
.wb-mono-pill {
  font-family: "JetBrains Mono", Consolas, "Courier New", monospace;
}

.wb-ok-pill {
  border-color: rgba(47, 158, 107, 0.45);
  background: rgba(47, 158, 107, 0.15);
  color: #7dcea0;
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.wb-ok-pill .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #7dcea0;
}

.wb-main {
  display: grid;
  gap: 20px;
  padding-top: 20px;
  padding-bottom: 28px;
}

.sec {
  background: var(--card);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.sec-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  border-bottom: 1px solid var(--border);
}

.sec-head.clickable {
  width: 100%;
  background: transparent;
  border: 0;
  border-bottom: 1px solid var(--border);
  cursor: pointer;
  text-align: left;
}

.sec-head h2 {
  margin: 0;
  font-size: 14px;
}

.sec-head p {
  margin: 2px 0 0;
  color: var(--muted);
  font-size: 12px;
}

.sec-icon {
  width: 36px;
  height: 36px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius);
  background: var(--primary-soft);
  color: var(--primary);
  font-size: 14px;
  flex-shrink: 0;
}

.sec-action {
  margin-left: auto;
}

.chev {
  margin-left: auto;
  color: var(--muted);
  transition: transform 0.2s ease;
}

.chev.open {
  transform: rotate(180deg);
}

.sec-body {
  padding: 16px;
}

.cmd-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}

.ready-grid {
  margin-bottom: 14px;
}

.pending-grid {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  opacity: 0.85;
}

.group-label {
  margin: 0 0 10px;
  font-size: 12px;
  font-weight: 650;
  color: #3b6ea5;
}

.pending-label {
  margin-top: 8px;
  color: var(--muted);
}

.flow-chain {
  margin-top: 8px;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 2px 0;
  line-height: 1.5;
}

.flow-step {
  display: inline-flex;
  align-items: center;
  font-size: 11px;
  color: var(--muted);
}

.flow-text {
  color: #405264;
}

.flow-arrow {
  margin: 0 4px;
  color: #9aa5b1;
}

.cmd-card.pending {
  background: #fafbfc;
}

.tl-dot.muted { background: #c5ced8; }
.tl-title.muted { color: var(--muted); }

@media (min-width: 900px) {
  .cmd-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .pending-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.cmd-card {
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--card);
  padding: 12px;
  text-align: left;
  cursor: pointer;
  transition: border-color 0.15s ease, background 0.15s ease;
}

.cmd-card:hover:not(:disabled) {
  border-color: rgba(59, 110, 165, 0.45);
  background: #f8fafc;
}

.cmd-card.selected {
  border-color: var(--primary);
  background: var(--primary-soft);
}

.cmd-card.dimmed,
.cmd-card:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.cmd-card-top {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 8px;
}

.cmd-emoji {
  font-size: 16px;
}

.cmd-badge {
  border-radius: 999px;
  padding: 2px 8px;
  font-size: 11px;
  font-weight: 600;
}

.cmd-badge.manual {
  background: #eef2f6;
  color: #52606d;
}

.cmd-badge.scheduled {
  background: var(--primary-soft);
  color: var(--primary);
}

.cmd-name {
  margin-top: 10px;
  font-size: 13px;
  font-weight: 650;
}

.cmd-desc {
  margin: 4px 0 0;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.5;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.param-box {
  margin-top: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #f8fafc;
  padding: 12px;
}

.param-label {
  font-size: 12px;
  font-weight: 600;
}

.param-row {
  margin-top: 8px;
  display: flex;
  gap: 8px;
}

.err-text {
  margin: 8px 0 0;
  color: var(--fail);
  font-size: 13px;
}

.exec-bar {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--border);
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  justify-content: space-between;
}

.exec-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  flex-shrink: 0;
}

.exec-hint {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
}

.exec-hint b {
  color: var(--fg);
}

.empty-box {
  border: 1px dashed var(--border);
  background: #f8fafc;
  border-radius: var(--radius);
  padding: 40px 16px;
  text-align: center;
  color: var(--muted);
  font-size: 13px;
}

.step-bar {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
  margin-bottom: 14px;
}

.step-item {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6px;
}

.step-node {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  border: 2px solid var(--border);
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  font-size: 12px;
  z-index: 1;
}

.step-node.done {
  border-color: var(--ok);
  color: var(--ok);
  background: rgba(47, 158, 107, 0.08);
}

.step-node.current {
  border-color: var(--primary);
  background: var(--primary);
  color: #fff;
  animation: pulse 1.2s ease-in-out infinite;
}

.step-node.failed {
  border-color: var(--fail);
  background: var(--fail);
  color: #fff;
}

.step-label {
  font-size: 12px;
  color: var(--muted);
}

.step-line {
  position: absolute;
  top: 14px;
  left: calc(50% + 18px);
  width: calc(100% - 36px);
  height: 1px;
  background: var(--border);
}

.step-line.on {
  background: var(--ok);
}

@keyframes pulse {
  0%, 100% { box-shadow: 0 0 0 0 rgba(59, 110, 165, 0.35); }
  50% { box-shadow: 0 0 0 6px rgba(59, 110, 165, 0); }
}

.status-strip {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 10px 12px;
  margin-bottom: 12px;
}

.status-strip.run {
  background: #f8fafc;
}

.status-strip.ok {
  border-color: rgba(47, 158, 107, 0.35);
  background: rgba(47, 158, 107, 0.06);
}

.status-strip.fail {
  border-color: rgba(214, 69, 69, 0.35);
  background: rgba(214, 69, 69, 0.06);
}

.status-strip-main {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: baseline;
}

.instance-chip {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  background: var(--primary-soft);
  color: var(--primary);
  font-size: 11px;
  font-weight: 700;
}

.status-msg {
  font-size: 13px;
  font-weight: 600;
}

.status-strip.fail .status-msg {
  color: var(--fail);
}

.status-strip.ok .status-msg {
  color: var(--ok);
}

.timeline {
  max-height: 320px;
  overflow: auto;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 12px;
  background: #fcfdfe;
}

.tl-item {
  display: flex;
  gap: 10px;
}

.tl-rail {
  display: flex;
  flex-direction: column;
  align-items: center;
  width: 14px;
}

.tl-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  margin-top: 5px;
  background: var(--primary);
}

.tl-dot.ok { background: var(--ok); }
.tl-dot.fail { background: var(--fail); }

.tl-line {
  width: 1px;
  flex: 1;
  background: var(--border);
  margin: 4px 0;
}

.tl-body {
  flex: 1;
  min-width: 0;
  padding-bottom: 12px;
}

.tl-head {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  flex-wrap: wrap;
}

.tl-title {
  font-size: 13px;
}

.tl-title.ok { color: var(--ok); font-weight: 600; }
.tl-title.fail { color: var(--fail); font-weight: 600; }

.tl-detail {
  margin: 4px 0 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
  color: var(--muted);
  font-family: inherit;
}

.result-ok,
.result-fail {
  margin-top: 12px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 12px;
}

.result-ok {
  border-color: rgba(47, 158, 107, 0.35);
  background: rgba(47, 158, 107, 0.05);
}

.result-fail {
  border-color: rgba(214, 69, 69, 0.35);
  background: rgba(214, 69, 69, 0.05);
}

.ok-text { margin: 6px 0 0; color: var(--ok); font-size: 13px; }
.fail-title { color: var(--fail); font-weight: 700; }
.fail-body { margin-top: 6px; color: var(--fail); font-size: 13px; word-break: break-all; }
.fail-shot { margin-top: 12px; }
.fail-shot-title { color: var(--fg); font-size: 12px; font-weight: 600; margin-bottom: 8px; }
.fail-shot-img { display: block; max-width: 100%; border: 1px solid var(--border); border-radius: var(--radius); background: #fff; }
.fail-shot-time { margin-top: 6px; color: var(--muted); font-size: 12px; }
.file-line { font-size: 12px; word-break: break-all; }

.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.pill {
  display: inline-flex;
  align-items: center;
  border-radius: 999px;
  padding: 2px 8px;
  font-size: 11px;
  font-weight: 600;
}

.pill.ok { background: rgba(47, 158, 107, 0.12); color: var(--ok); }
.pill.fail { background: rgba(214, 69, 69, 0.12); color: var(--fail); }
.pill.run { background: var(--primary-soft); color: var(--primary); }
.pill.muted { background: #eef2f6; color: var(--muted); }

.guide-body {
  display: grid;
  gap: 12px;
}

.guide-card {
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #f8fafc;
  padding: 12px;
}

.guide-card-top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
}

.guide-card p {
  margin: 0;
  color: var(--muted);
  font-size: 12px;
  line-height: 1.6;
}

.api-guide {
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 12px;
}

.api-guide-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 8px;
  font-size: 13px;
  font-weight: 600;
}

.api-guide pre {
  margin: 0;
  white-space: pre-wrap;
  word-break: break-all;
  font-size: 12px;
  line-height: 1.6;
  color: var(--fg);
}

.raw-wrap {
  margin-top: 12px;
}

.json {
  margin: 0;
  padding: 12px;
  background: #1e1e1e;
  color: #ddd;
  border-radius: var(--radius);
  font-size: 12px;
  overflow: auto;
  max-height: 360px;
}

.wb-footer {
  text-align: center;
  color: var(--muted);
  font-size: 12px;
  padding-bottom: 24px;
}

.muted { color: var(--muted); }
.spin { letter-spacing: 1px; }
</style>

<style>
.agent-guide-dialog .el-dialog__body {
  padding: 0 12px 8px;
  height: 78vh;
}
.agent-guide-frame {
  width: 100%;
  height: 100%;
  min-height: 70vh;
  border: 0;
  display: block;
  background: #fff;
  border-radius: 8px;
}
</style>
