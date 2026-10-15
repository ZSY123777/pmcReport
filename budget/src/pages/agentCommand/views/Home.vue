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
            <h2>指令选择 / 执行</h2>
            <p>左选业务 · 右填参数与看记录</p>
          </div>
        </div>
        <div class="sec-body cmd-layout">
          <div class="cmd-pick">
            <!-- 网页执行 -->
            <div class="runtime-block">
              <div class="runtime-head web">
                <span class="runtime-tag web">网页执行</span>
                <span class="runtime-tip">点名称查看详情</span>
              </div>
              <div v-if="webReadyCommands.length" class="cmd-list">
                <button
                  v-for="cmd in webReadyCommands"
                  :key="cmd.commandCode"
                  type="button"
                  class="cmd-row runtime-web"
                  :class="{ selected: selectedCode === cmd.commandCode, dimmed: executing && selectedCode !== cmd.commandCode }"
                  :disabled="executing"
                  @click="selectCommand(cmd)"
                >
                  <span class="cmd-emoji">{{ cmd.icon }}</span>
                  <span class="cmd-name">{{ cmd.name }}</span>
                  <span class="cmd-badge" :class="cmd.type">{{ cmd.type === 'scheduled' ? '定时' : '手动' }}</span>
                </button>
              </div>
              <p v-else class="runtime-empty">暂无已接入的网页业务</p>
            </div>

            <!-- 前台应用执行 -->
            <div class="runtime-block">
              <div class="runtime-head desktop">
                <span class="runtime-tag desktop">前台应用</span>
                <span class="runtime-tip">占用本机键鼠</span>
              </div>
              <div v-if="desktopReadyCommands.length" class="cmd-list">
                <button
                  v-for="cmd in desktopReadyCommands"
                  :key="cmd.commandCode"
                  type="button"
                  class="cmd-row runtime-desktop"
                  :class="{ selected: selectedCode === cmd.commandCode, dimmed: executing && selectedCode !== cmd.commandCode }"
                  :disabled="executing"
                  @click="selectCommand(cmd)"
                >
                  <span class="cmd-emoji">{{ cmd.icon }}</span>
                  <span class="cmd-name">{{ cmd.name }}</span>
                  <span class="cmd-badge" :class="cmd.type">{{ cmd.type === 'scheduled' ? '定时' : '手动' }}</span>
                </button>
              </div>
              <p v-else class="runtime-empty">暂无已接入的前台应用业务</p>
            </div>

            <div class="group-label pending-label">待接入</div>
            <div class="cmd-list pending-list">
              <button
                v-for="cmd in pendingCommands"
                :key="cmd.commandCode"
                type="button"
                class="cmd-row pending"
                :class="{ selected: selectedCode === cmd.commandCode }"
                :disabled="executing"
                @click="selectCommand(cmd)"
              >
                <span class="cmd-emoji">{{ cmd.icon }}</span>
                <span class="cmd-name">{{ cmd.name }}</span>
                <span class="cmd-badge manual">待接入</span>
              </button>
            </div>
          </div>

          <div class="cmd-focus">
            <div class="focus-top">
              <template v-if="selectedCommand">
                <div class="focus-title-row" :class="selectedCommand.runtime">
                  <span class="biz-detail-emoji">{{ selectedCommand.icon }}</span>
                  <div class="focus-title-main">
                    <div class="focus-name-line">
                      <h3 class="biz-detail-name">{{ selectedCommand.name }}</h3>
                      <span class="cmd-badge runtime" :class="selectedCommand.runtime">{{ runtimeLabel(selectedCommand.runtime) }}</span>
                      <span class="cmd-badge" :class="selectedCommand.type">{{ selectedCommand.type === 'scheduled' ? '定时' : '手动' }}</span>
                      <span class="cmd-badge" :class="selectedCommand.ready ? 'ready' : 'manual'">{{ selectedCommand.ready ? '已接入' : '待接入' }}</span>
                    </div>
                    <p class="biz-detail-sub">{{ selectedCommand.shortDesc }}</p>
                  </div>
                </div>

                <div v-if="selectedCommand.needsParams" class="param-box">
                  <div class="param-label">填写参数（{{ selectedCommand.paramLabel }}）</div>
                  <div class="param-row">
                    <el-input
                      v-model="paramValue"
                      size="small"
                      :placeholder="'请输入' + selectedCommand.paramLabel"
                      :disabled="executing"
                      clearable
                      @keyup.enter="handleExecute"
                    />
                  </div>
                  <p v-if="paramError" class="err-text">{{ paramError }}</p>
                </div>
                <p v-else-if="selectedCommand.runtimeNote" class="focus-note" :class="selectedCommand.runtime">
                  {{ selectedCommand.runtimeNote }}
                </p>
              </template>
              <p v-else class="focus-placeholder">点左侧业务名称后，在此填写参数并执行</p>

              <div class="exec-bar">
                <p class="exec-hint">
                  <template v-if="selectedCommand">
                    {{ runtimeLabel(selectedCommand.runtime) }}
                    · {{ selectedCommand.ready ? (selectedCommand.type === 'scheduled' ? '定时·已串联' : '手动·已串联') : '待接入' }}
                  </template>
                  <template v-else>先选业务</template>
                </p>
                <div class="exec-actions">
                  <el-button
                    type="primary"
                    size="small"
                    :loading="executing"
                    :disabled="!selectedCommand || executing || !selectedCommand.ready"
                    @click="handleExecute"
                  >
                    {{ executing ? '执行中' : '立即执行' }}
                  </el-button>
                  <el-button
                    type="danger"
                    plain
                    size="small"
                    :loading="stopping"
                    :disabled="!canStop"
                    @click="handleStop"
                  >
                    停止
                  </el-button>
                </div>
              </div>
            </div>

            <div class="focus-panel focus-run">
              <div class="focus-panel-head">
                <span>执行记录</span>
                <span class="focus-panel-meta">
                  <template v-if="phase !== 'idle'">{{ statusMessage }} · </template>
                  {{ mergedStepMeta }}
                </span>
              </div>
              <div class="focus-panel-body focus-run-body" ref="stepScroll">
                <template v-if="!selectedCommand">
                  <p class="focus-panel-empty">选中业务后显示步骤与执行进度</p>
                </template>
                <template v-else>
                  <div v-if="phase !== 'idle'" class="status-strip" :class="stripTone">
                    <div class="status-strip-main">
                      <span class="instance-chip">{{ selectedCommand.name }}</span>
                      <span class="status-msg">{{ statusMessage }}</span>
                      <span v-if="commandId" class="wb-mono">{{ commandId }}</span>
                    </div>
                    <el-button v-if="phase === 'trigger-error' || statusText === 'FAILED'" size="small" @click="handleRetry">重试</el-button>
                  </div>

                  <div v-if="currentRunStep" class="current-step-card" :class="currentRunStep.tone">
                    <div class="current-step-label">当前步骤</div>
                    <div class="current-step-main">
                      <span class="current-step-idx">{{ currentRunStep.index }}/{{ currentRunStep.total }}</span>
                      <span class="current-step-desc">{{ currentRunStep.description }}</span>
                      <span class="current-step-status">{{ currentRunStep.statusLabel }}</span>
                    </div>
                    <pre v-if="currentRunStep.logs" class="current-step-logs">{{ currentRunStep.logs }}</pre>
                  </div>

                  <div v-if="statusText === 'SUCCESS'" class="result-ok">
                    <div v-if="filePath" class="file-line">文件：{{ filePath }}</div>
                    <p v-if="filePath" class="ok-text">执行成功。文件将推送到飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3。</p>
                    <p v-else class="ok-text">{{ earlySuccessText }}</p>
                  </div>
                  <div v-if="statusText === 'FAILED' || phase === 'trigger-error'" class="result-fail">
                    <div class="fail-title">执行失败</div>
                    <div class="fail-body">{{ errorText || '未知错误' }}</div>
                  </div>

                  <!-- 执行细节靠前展示，避免被失败截图顶出可视区 -->
                  <div class="merged-steps">
                    <div class="merged-steps-title">
                      执行细节（倒序 · 共 {{ displayStepRows.length }} 步
                      <template v-if="phase === 'idle'"> · 预览</template>）
                    </div>
                    <div
                      v-for="row in displayStepRows"
                      :key="'ms-' + row.index + '-' + row.description"
                      class="merged-step"
                      :class="[row.tone, { current: row.isCurrent }]"
                    >
                      <span class="merged-badge">{{ row.badge }}</span>
                      <div class="merged-main">
                        <div class="merged-head">
                          <span class="merged-idx">{{ row.index }}/{{ row.total }}</span>
                          <span class="merged-desc">{{ row.description }}</span>
                          <span class="merged-status">{{ row.statusLabel }}</span>
                        </div>
                        <pre v-if="row.logs" class="merged-logs" :class="{ fat: row.tone === 'fail' || row.isCurrent }">{{ row.logs }}</pre>
                        <p v-else-if="row.tone === 'ok' || row.tone === 'fail' || row.isCurrent" class="merged-logs-empty">暂无步骤日志</p>
                      </div>
                    </div>
                  </div>

                  <div v-if="(statusText === 'FAILED' || phase === 'trigger-error') && errorScreenshotSrc" class="fail-shot result-fail-shot">
                    <div class="fail-shot-title">失败现场截图</div>
                    <img :src="errorScreenshotSrc" alt="失败现场截图" class="fail-shot-img">
                    <div v-if="errorScreenshotTimeText" class="fail-shot-time">截图时间：{{ errorScreenshotTimeText }}</div>
                  </div>

                  <div v-if="selectedCommand && phase === 'idle' && selectedDetailSteps.length" class="plan-detail-box">
                    <div class="plan-detail-title">执行细节（规划）</div>
                    <ol class="plan-detail-list">
                      <li v-for="(s, i) in selectedDetailSteps" :key="'pd-' + i">{{ s }}</li>
                    </ol>
                    <p v-if="selectedCommand.description" class="biz-detail-desc">{{ selectedCommand.description }}</p>
                  </div>

                  <el-collapse v-if="rawJson" class="raw-wrap">
                    <el-collapse-item title="查看原始 JSON" name="raw">
                      <pre class="json">{{ rawJson }}</pre>
                    </el-collapse-item>
                  </el-collapse>
                </template>
              </div>
            </div>
          </div>
        </div>
      </section>

      <!-- 定时任务 -->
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

    <el-dialog v-model="detailVisible" title="执行详情（原始 JSON）" width="720px" destroy-on-close>
      <p class="detail-dialog-hint">步骤日志与失败截图已同步到上方「执行记录 / 执行细节」；此处为完整原始数据。</p>
      <pre class="json">{{ detailJson }}</pre>
    </el-dialog>
  </div>
</template>

<script>
import { dispatchCommandGet, dispatchCommand, getCommandDetail, listCommands, cancelCommand, getApiBase } from '../api/agentCommandApi'

const TERMINAL = new Set(['SUCCESS', 'FAILED', 'HUMAN_REQUIRED', 'CANCELLED'])
const POLL_MS = 1000
const FEISHU_WAIT_POLLS = 10
const POLL_SOFT_FAIL_MAX = 5

const COMMANDS = [
  {
    commandCode: 'thursday_work_order_full_download',
    name: 'icord工单导出',
    type: 'scheduled',
    runtime: 'web',
    icon: '📋',
    needsParams: false,
    paramLabel: '',
    businessType: 'portal_icord',
    commandId: 'PORTAL-WORKORDER-001',
    ready: false,
    cycle: '每周四 09:00',
    nextRun: '每周四 09:00',
    flowChain: ['iPortal登录', 'iCoRD', '生产/工单信息(苏州)', '填工单号', '页面内查询', 'Excel导出', '暂存', '飞书'],
    detailSteps: [
      '打开浏览器，登录 iPortal',
      '进入 iCoRD 系统',
      '打开「生产 / 工单信息(苏州)」',
      '填写工单号（如 FO6841268L01）',
      '点击页面内「查询」',
      '导出 Excel',
      '文件暂存到 Agent 目录',
      'poi-service 推送飞书'
    ],
    runtimeNote: '网页执行：主要在 Chrome 内完成页面点击与导出。',
    shortDesc: 'iPortal → iCoRD → 工单信息(苏州) → 查询 → Excel → 飞书',
    description: '完整链路：下发 portal_icord → Agent 登录 iPortal → 进 iCoRD → 生产/工单信息(苏州) → 填 FO6841268L01 → 点页面内「查询」→ Excel导出 → 暂存 → poi-service 推飞书。查询反馈用同一 commandId=PORTAL-WORKORDER-001。'
  },
  {
    commandCode: 'project_value_analysis_download',
    name: '外发泰国台账导出',
    type: 'scheduled',
    runtime: 'web',
    icon: '🌏',
    needsParams: false,
    paramLabel: '',
    businessType: 'out_th_export',
    commandId: 'OUTTH-EXPORT-001',
    ready: true,
    cycle: '每周四 10:00',
    nextRun: '每周四 10:00',
    flowChain: ['iPortal登录', 'iCoRD', '物料/外发泰国', '切/outTH/', '文件库登录', '扩展/导出', '开始导出', '暂存', '飞书'],
    detailSteps: [
      '打开浏览器，登录 iPortal',
      '进入 iCoRD 系统',
      '打开「物料 / 外发泰国」',
      '切换到 /outTH/ 路径',
      '完成文件库登录（如需要）',
      '打开扩展 / 导出',
      '点击开始导出',
      '文件暂存 → 推送飞书'
    ],
    runtimeNote: '网页执行：主要在 Chrome / iCoRD 页面内完成。',
    shortDesc: 'iPortal → iCoRD → 外发泰国 → 扩展导出 → 飞书',
    description: '完整链路：下发 out_th_export → Agent 登录 iPortal → 进 iCoRD → 物料/外发泰国 → 切 /outTH/ → 文件库登录 → 扩展/导出 → 开始导出 → 暂存 → poi-service 推飞书。查询反馈用同一 commandId=OUTTH-EXPORT-001。'
  },
  {
    commandCode: 'wms_flux_material_stock_export',
    name: 'WMS材料库存导出（新）',
    type: 'manual',
    runtime: 'web',
    icon: '🏭',
    needsParams: false,
    paramLabel: '',
    businessType: 'wms_flux_material_stock',
    commandId: 'WMS-FLUX-MATERIAL-STOCK-001',
    ready: true,
    cycle: '手动触发',
    nextRun: '联调可用',
    defaultParam: '',
    flowChain: [
      '打开iPortal',
      '点WMS(新)/直开',
      'FLUX登录',
      '仓库确认',
      'PMC材料库存查询',
      '厂区多选查询',
      '全选导出',
      '暂存',
      'PMC推群'
    ],
    detailSteps: [
      '打开或激活 Chrome',
      '打开 iPortal 门户并登录',
      '点击 WMS(新)，失败则直开 FLUX URL',
      '账号 E265P4 登录（强制登录/选择仓库确认）',
      '菜单 → PMC操作 → 材料库存查询(新-PMC)',
      '当前厂区勾选：本地仅 2000，生产 1000/2000/5000/5001 并查询',
      '耐心等待数据加载（每20秒截图识别「总数 N>0」；本地最长10分钟 / 生产最长20分钟；出数立刻下一步）',
      '正常尺寸：表头全选→导出→导出所选→确认所有页→导出配置「导出」→后台下载「下载」→等完成再下文件并暂存',
      '推送飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3'
    ],
    runtimeNote: '网页执行：FLUX WMS；查询加载本地最长10分钟、生产最长20分钟，每20秒截图识别，出数后立刻下一步；下载若弹出「保留」需人工点一次。',
    shortDesc: 'iPortal → FLUX WMS → PMC材料库存 → 导出 → PMC 飞书群',
    description:
      '完整链路：打开门户 → WMS(新)/直开 FLUX → E265P4 登录 → PMC材料库存查询(新-PMC) → 厂区（本地仅 2000，生产 1000/2000/5000/5001）查询 → 全选导出 → 暂存后推飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3。'
  },
  {
    commandCode: 'wms_material_stock_export',
    name: 'WMS材料库存导出（旧）',
    type: 'manual',
    runtime: 'web',
    icon: '🏭',
    needsParams: true,
    paramLabel: '料号',
    businessType: 'wms_material_stock',
    commandId: 'WMS-MATERIAL-STOCK-001',
    ready: true,
    cycle: '手动触发',
    nextRun: '联调可用',
    defaultParam: '100-0002',
    flowChain: [
      '打开server21',
      '厂区苏州登录',
      '原料仓管理',
      '材料库存查询',
      '料号/fac搜索',
      '点Total新标签',
      '导出All库存',
      '暂存',
      'PMC推群'
    ],
    detailSteps: [
      '打开或激活 Chrome',
      '打开 WMS 登录页',
      '账号 E11073 登录（厂区苏州）',
      '打开材料库存查询页',
      '填写料号、fac=1000 并搜索',
      '点 Total（新开物料追溯标签）',
      '留在新标签，不回查询页',
      '点击「导出All库存」并暂存',
      '推送飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3'
    ],
    runtimeNote: 'Ubuntu/Windows 均可：Scheme B 无头 Playwright（旧 server21）；Total 会新开标签，「导出All库存」在新标签；有头 Chrome 若弹出「保留」下载提示，可能需人工点一次。',
    shortDesc: 'WMS(旧) → 材料库存查询 → Total新标签导出 → PMC 飞书群',
    description:
      '完整链路（旧）：打开 server21 → 厂区苏州登录 → 材料库存查询 → 料号/fac 搜索 → 点 Total 新开标签 → 在新标签点导出All库存 → 暂存后推飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3。生产 Ubuntu 与外发泰国同为本机 Playwright。'
  },
  {
    commandCode: 'sap_zppr041_stock_query',
    name: 'SAP物料库存综合查询',
    type: 'scheduled',
    runtime: 'desktop',
    icon: '📊',
    needsParams: false,
    paramLabel: '',
    businessType: 'sap_zppr041',
    commandId: 'SAP-ZPPR041-001',
    ready: true,
    cycle: '每周（海霞导出节奏）',
    nextRun: '联调：做到打开 ZPPR041',
    flowChain: [
      'SAP Logon',
      '双击 in office',
      'SUNJ登录(多次登录选第2项+绿勾)',
      '轻松访问',
      '生产综合报表查询',
      '打开ZPPR041'
    ],
    detailSteps: [
      '启动 / 激活 SAP Logon 740',
      '双击连接项「in office」',
      'OCR 定位「用户」「口令」并粘贴账号口令（先 SUNJ）',
      '按 Enter 提交登录',
      '若弹出「多次登录许可信息」：OCR 选第2项「继续此登录，但是不结束系统中其他任何登录」',
      '再次 OCR / 像素复核确认第2项已选中（禁止第1、第3项）',
      '点击弹窗右下角绿色 ✔ 进入系统；若无弹窗则直接进入轻松访问',
      '识别失败则立刻停止并截图，不乱点',
      '在轻松访问左侧打开「生产综合报表查询」→「ZPPR041-物料库存综合查询」',
      '（Phase2）料号-RD / 查询研发 OPR / 去#版 / 导出 / PMC 推送 — 尚未接入'
    ],
    runtimeNote: '前台应用执行：会抢占本机鼠标、键盘与剪贴板。执行期间请勿使用该电脑；建议单独时段或无人值守机运行。',
    shortDesc: 'Phase1：登录 SAP → 打开 ZPPR041（查询/导出未接）',
    description:
      '本阶段仅做到打开 ZPPR041 查询页。流程：SAP Logon 双击 in office → SUNJ 登录（若多次登录弹窗则 OCR 选第2项「不结束其他登录」并复核后点绿勾；识别失败则截图停止；仍失败再试 LIUHX）→ 轻松访问左侧「生产综合报表查询」→ ZPPR041-物料库存综合查询。步骤与截图见 desktop-agent/AGENT_SAP_ZPPR041_STEPS.md。'
  },
  {
    commandCode: 'bom_download',
    name: 'BOM下载',
    type: 'manual',
    runtime: 'web',
    icon: '📦',
    needsParams: true,
    paramLabel: '料号',
    businessType: '',
    commandId: '',
    ready: false,
    flowChain: [],
    detailSteps: ['选中本指令', '填写料号', '点击查询 / 立即执行（接口待接入）'],
    runtimeNote: '计划为网页执行；当前尚未接入，不可真实触发。',
    shortDesc: '按料号下载 BOM（接口待配置）',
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
      taskReason: '',
      progressLines: [],
      timelineItems: [],
      planStepRows: [],
      filePath: '',
      errorText: '',
      errorScreenshot: '',
      errorScreenshotFormat: '',
      errorScreenshotAt: null,
      rawJson: '',
      pollTimer: null,
      pollCount: 0,
      feishuWaitCount: 0,
      pollingInFlight: false,
      pollSoftFails: 0,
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
    selectedDetailSteps() {
      const cmd = this.selectedCommand
      if (!cmd) return []
      if (cmd.detailSteps && cmd.detailSteps.length) return cmd.detailSteps
      return cmd.flowChain || []
    },
    sourceStepRows() {
      if (this.planStepRows.length) return this.planStepRows
      const steps = this.selectedDetailSteps
      if (!steps.length) return []
      return steps.map((description, i) => ({
        index: i + 1,
        total: steps.length,
        description,
        statusLabel: '待执行',
        badge: '○',
        tone: 'muted',
        logs: ''
      }))
    },
    currentRunStep() {
      const rows = this.sourceStepRows
      const running = rows.find((r) => r.tone === 'run')
      if (running) return running
      if (this.phase === 'idle') return null
      const failed = [...rows].reverse().find((r) => r.tone === 'fail')
      if (failed) return failed
      const lastOk = [...rows].reverse().find((r) => r.tone === 'ok')
      if (this.statusText === 'SUCCESS' && lastOk) return lastOk
      return null
    },
    displayStepRows() {
      const currentIdx = this.currentRunStep ? this.currentRunStep.index : null
      return [...this.sourceStepRows]
        .map((r) => ({ ...r, isCurrent: currentIdx != null && r.index === currentIdx }))
        .sort((a, b) => {
          if (a.isCurrent && !b.isCurrent) return -1
          if (!a.isCurrent && b.isCurrent) return 1
          return b.index - a.index
        })
    },
    mergedStepMeta() {
      const total = this.sourceStepRows.length
      if (!total) return '暂无步骤'
      const done = this.sourceStepRows.filter((r) => r.tone === 'ok' || r.tone === 'fail').length
      if (this.phase === 'idle') return `预览 ${total} 步`
      return `${done}/${total}`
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
    webReadyCommands() {
      return this.readyCommands.filter((c) => c.runtime === 'web')
    },
    desktopReadyCommands() {
      return this.readyCommands.filter((c) => c.runtime === 'desktop')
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
        '实例 C：WMS材料库存导出（新 / FLUX）',
        `下发：POST ${base}/agent/commands  body={commandId:WMS-FLUX-MATERIAL-STOCK-001,businessType:wms_flux_material_stock,params:{chatId}}`,
        '业务：门户 → WMS(新) → FLUX登录 → PMC材料库存查询 → 厂区多选导出 → PMC推群',
        '',
        '实例 D：WMS材料库存导出（旧 / server21）',
        `下发：POST ${base}/agent/commands  body={commandId:WMS-MATERIAL-STOCK-001,businessType:wms_material_stock,params:{materialNo,chatId}}`,
        `查询：${base}/agent/commands/WMS-MATERIAL-STOCK-001`,
        '业务：server21 登录 → 原料仓管理/材料库存查询 → 搜索 → Total → 导出All库存 → PMC推群',
        '',
        '鉴权：无 Token。同一业务允许多人并行下发（每次唯一 commandId）。',
        `停止（停当前任务）：GET ${base}/agent/commands/cancel?commandId=xxx`,
        `停止（按业务全停）：GET ${base}/agent/commands/cancel?businessType=wms_flux_material_stock`
      ].join('\n')
    },
    statusMessage() {
      if (this.phase === 'triggering') return '正在提交执行请求…'
      if (this.phase === 'trigger-error') return this.errorText || '触发执行失败'
      if (this.statusText === 'CREATED') return '已提交，等待 Agent 接手…'
      if (this.statusText === 'PLANNING') return '正在规划步骤…'
      if (['EXECUTING', 'WAITING', 'VERIFYING', 'RETRY'].includes(this.statusText)) {
        return this.progressLines[0] || '正在执行…'
      }
      if (this.statusText === 'SUCCESS') return '执行成功'
      if (this.statusText === 'CANCELLED') return '已停止执行'
      if (this.statusText === 'FAILED') return this.errorText || '执行失败'
      if (this.statusText === 'HUMAN_REQUIRED') return '需要人工介入'
      return this.statusText || '处理中…'
    },
    earlySuccessText() {
      const reason = String(this.taskReason || this.errorText || '').trim()
      if (reason && /无结果|无查询|提前结束|表格无/.test(reason)) {
        return `任务已结束：${reason}（未导出文件，不会推飞书文件）。`
      }
      if (reason) return `执行完成：${reason}`
      return '执行完成（无导出文件）。'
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
    planStepDone() {
      return this.planStepRows.filter((r) => r.tone === 'ok' || r.tone === 'fail').length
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
        { key: 'queued', label: '已提交', state: queued },
        { key: 'running', label: '执行中', state: running },
        { key: 'result', label: '结果', state: result }
      ]
    }
  },
  mounted() {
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
      const failed = this.phase === 'trigger-error' || st === 'FAILED' || st === 'CANCELLED'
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
      this.paramValue = cmd.defaultParam || ''
      this.paramError = ''
      if (this.phase === 'idle') {
        this.planStepRows = []
        this.timelineItems = []
      }
      this.$nextTick(() => {
        const el = this.$el && this.$el.querySelector('.cmd-focus')
        if (el && typeof el.scrollIntoView === 'function') {
          el.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
        }
      })
    },
    runtimeLabel(runtime) {
      if (runtime === 'desktop') return '前台应用'
      if (runtime === 'web') return '网页执行'
      return '未分类'
    },
    seedChainTimeline(cmd) {
      const chain = (cmd && (cmd.detailSteps || cmd.flowChain)) || []
      this.timelineItems = chain.map((title, idx) => ({
        title: `${idx + 1}/${chain.length} ${title}`,
        detail: idx === 0 ? '已提交下发，等待 Agent 回报步骤…' : '待执行',
        tone: idx === 0 ? 'run' : 'muted',
        time: ''
      }))
      this.planStepRows = chain.map((description, idx) => ({
        index: idx + 1,
        total: chain.length,
        description,
        statusLabel: idx === 0 ? '准备中' : '待执行',
        badge: idx === 0 ? '…' : '○',
        tone: idx === 0 ? 'run' : 'muted',
        logs: ''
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
          const st = String(step.status || 'pending').toLowerCase()
          const failed = st === 'failed'
          const ok = st === 'success'
          const running = st === 'running'
          const pending = st === 'pending' || st === 'skipped'
          items.push({
            title: `${step.index}/${p.total || steps.length} ${step.description || step.action || ''}`,
            detail: [...(step.logs || [])].reverse().join('\n'),
            tone: failed ? 'fail' : ok ? 'ok' : running ? 'run' : 'muted',
            time: pending ? '待执行' : running ? '执行中' : ok ? '成功' : failed ? '失败' : st
          })
        })
        return items
      }
      const lines = this.buildProgressLines(data)
      return lines.map((line) => ({
        title: line,
        detail: '',
        tone: /fail|失败|error/i.test(line) ? 'fail' : /success|成功/i.test(line) ? 'ok' : 'run',
        time: ''
      }))
    },
    buildPlanStepRows(data) {
      const p = data && data.progress
      const steps = p && Array.isArray(p.steps) ? p.steps : []
      const total = (p && p.total) || steps.length || 0
      const map = {
        pending: { badge: '○', label: '待执行', tone: 'muted' },
        running: { badge: '…', label: '执行中', tone: 'run' },
        success: { badge: '✓', label: '成功', tone: 'ok' },
        failed: { badge: '×', label: '失败', tone: 'fail' },
        skipped: { badge: '–', label: '跳过', tone: 'muted' }
      }
      return steps.map((step) => {
        const st = String(step.status || 'pending').toLowerCase()
        const meta = map[st] || map.pending
        return {
          index: step.index,
          total,
          description: step.description || step.action || '',
          statusLabel: meta.label,
          badge: meta.badge,
          tone: meta.tone,
          logs: [...(step.logs || [])].reverse().join('\n')
        }
      })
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
      this.taskReason = data.reason || ''
      this.filePath = data.stagedPath || data.filePath || ''
      this.errorText = data.error || ''
      this.errorScreenshot = data.errorScreenshot || ''
      this.errorScreenshotFormat = data.errorScreenshotFormat || 'png'
      this.errorScreenshotAt = data.errorScreenshotAt || null
      this.rawJson = JSON.stringify(data, null, 2)
      this.progressLines = this.buildProgressLines(data)
      this.timelineItems = this.buildTimeline(data)
      this.planStepRows = this.buildPlanStepRows(data)
      if (data.businessType) {
        this.lastStatusByBiz = { ...this.lastStatusByBiz, [data.businessType]: data.status }
      }
    },
    shouldKeepPollingForFeishu(data) {
      // 无结果提前结束 / 无文件：不必等飞书推送
      if (!data || data.status !== 'SUCCESS') return false
      if (!(data.stagedPath || data.filePath)) return false
      return !data.feishuPushed && !data.feishuPushMessage && this.feishuWaitCount < FEISHU_WAIT_POLLS
    },
    async pollOnce() {
      if (!this.commandId || this.pollingInFlight) return
      this.pollingInFlight = true
      try {
        const data = await getCommandDetail(this.commandId)
        this.pollSoftFails = 0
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
      } catch (e) {
        this.pollSoftFails += 1
        // 轮询偶发超时不打断执行、不连环弹窗；连续多次才判失败
        if (this.pollSoftFails >= POLL_SOFT_FAIL_MAX) {
          this.stopPoll()
          this.executing = false
          this.phase = 'trigger-error'
          this.errorText = (e && e.message) || '轮询失败'
          this.$message.error(this.errorText)
        }
      } finally {
        this.pollingInFlight = false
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
        this.planStepRows = []
        this.rawJson = ''
        return
      }
      try {
        this.stopPoll()
        this.executing = true
        this.phase = 'triggering'
        const dispatchId = this.makeDispatchCommandId(cmd)
        this.commandId = dispatchId
        this.statusText = 'CREATED'
        this.progressLines = []
        this.planStepRows = []
        this.seedChainTimeline(cmd)
        this.filePath = ''
        this.errorText = ''
        this.errorScreenshot = ''
        this.errorScreenshotFormat = ''
        this.errorScreenshotAt = null
        this.rawJson = ''
        this.pollCount = 0
        this.feishuWaitCount = 0
        this.pollSoftFails = 0
        this.pollingInFlight = false

        const created = ['wms_material_stock', 'wms_flux_material_stock'].includes(cmd.businessType)
          ? await dispatchCommand({
              commandId: dispatchId,
              businessType: cmd.businessType,
              source: 'debug_console',
              params: {
                ...(cmd.businessType === 'wms_material_stock'
                  ? { materialNo: String(this.paramValue || cmd.defaultParam || '100-0002').trim() }
                  : {}),
                chatId: 'oc_359ce8d4f71deb6b4c41f7368c3cc3f3',
                chatIds: ['oc_359ce8d4f71deb6b4c41f7368c3cc3f3'],
                botKey: 'pmc'
              }
            })
          : await dispatchCommandGet({
              commandId: dispatchId,
              businessType: cmd.businessType,
              source: 'debug_console'
            })
        this.commandId = created.commandId || dispatchId
        this.phase = 'polling'
        this.renderDetail(created)
        if (!this.timelineItems.length) {
          this.seedChainTimeline(cmd)
        }
        this.pollTimer = setInterval(() => {
          this.pollOnce()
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
    makeDispatchCommandId(cmd) {
      const raw = String((cmd && (cmd.commandId || cmd.commandCode)) || 'CMD')
      const prefix = raw.replace(/-\d{3}$/, '').replace(/[^A-Za-z0-9_-]/g, '') || 'CMD'
      const stamp = Date.now().toString(36)
      const rand = Math.random().toString(36).slice(2, 6)
      return `${prefix}-${stamp}${rand}`
    },
    async handleStop() {
      const id = this.commandId || ''
      const biz = (this.selectedCommand && this.selectedCommand.businessType) || ''
      this.stopping = true
      try {
        // 优先只停当前任务，避免多人并行时误停别人的任务
        const stopped = id
          ? await cancelCommand(id)
          : await cancelCommand(undefined, biz || undefined)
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
    async openHistoryDetail(row) {
      const id = row && row.commandId
      this.detailJson = '加载中…'
      this.detailVisible = true
      if (!id) {
        this.detailJson = JSON.stringify(row, null, 2)
        return
      }
      try {
        const data = await getCommandDetail(id)
        // 同步到右侧执行区，展示步骤日志与失败截图
        this.commandId = id
        this.selectedCode =
          (this.commands.find((c) => c.businessType === data.businessType) || {}).commandCode ||
          this.selectedCode
        this.phase = 'terminal'
        this.executing = false
        this.renderDetail(data)
        this.detailJson = JSON.stringify(data, null, 2)
        this.$nextTick(() => {
          const el = this.$refs.stepScroll
          if (el && typeof el.scrollTo === 'function') el.scrollTo({ top: 0 })
        })
      } catch (e) {
        this.detailJson = JSON.stringify(row, null, 2) + '\n\n// 拉取完整详情失败：' + ((e && e.message) || e)
      }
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
  max-width: 1360px;
  margin: 0 auto;
  padding: 0 16px;
}

.wb-header-inner {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding-top: 10px;
  padding-bottom: 10px;
}

.wb-brand {
  display: flex;
  align-items: center;
  gap: 8px;
}

.wb-brand-icon {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius);
  background: var(--primary);
  color: #fff;
  font-weight: 700;
  font-size: 13px;
}

.wb-title {
  margin: 0;
  color: #fff;
  font-size: 15px;
  font-weight: 650;
}

.wb-sub {
  margin: 1px 0 0;
  color: rgba(255, 255, 255, 0.6);
  font-size: 11px;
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
  gap: 12px;
  padding-top: 12px;
  padding-bottom: 16px;
}

.sec {
  background: var(--card);
  border: 1px solid var(--border);
  border-radius: var(--radius);
}

.sec-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 8px 12px;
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
  font-size: 13px;
}

.sec-head p {
  margin: 1px 0 0;
  color: var(--muted);
  font-size: 11px;
}

.sec-icon {
  width: 28px;
  height: 28px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--radius);
  background: var(--primary-soft);
  color: var(--primary);
  font-size: 12px;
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
  padding: 10px 12px;
}

.cmd-layout {
  display: grid;
  gap: 12px;
  align-items: stretch;
}

@media (min-width: 960px) {
  .cmd-layout {
    grid-template-columns: minmax(220px, 280px) minmax(0, 1fr);
    gap: 12px;
    min-height: 620px;
  }
}

@media (max-width: 959px) {
  .cmd-pick {
    max-height: 260px;
  }

  .cmd-focus {
    height: auto;
    min-height: 0;
    max-height: none;
  }

  .focus-panel.focus-run {
    flex: 0 0 auto;
  }

  .focus-run-body {
    height: 360px;
    max-height: 360px;
  }
}

.cmd-pick {
  min-width: 0;
  max-height: 620px;
  overflow: auto;
}

.cmd-focus {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  height: 620px;
  min-height: 620px;
  max-height: 620px;
}

.focus-top {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 8px 10px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #fff;
}

.focus-title-row {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding-bottom: 6px;
  border-bottom: 1px solid var(--border);
}

.focus-title-row.web {
  border-bottom-color: #c5ddd0;
}

.focus-title-row.desktop {
  border-bottom-color: #e2d3bf;
}

.focus-title-main {
  min-width: 0;
  flex: 1;
}

.focus-name-line {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 6px;
}

.focus-placeholder {
  margin: 0;
  font-size: 12px;
  color: var(--muted);
}

.focus-note {
  margin: 0;
  padding: 4px 8px;
  border-radius: var(--radius);
  font-size: 11px;
  line-height: 1.35;
}

.focus-note.web {
  background: #eef8f2;
  color: #1f5c3c;
  border: 1px solid #c5ddd0;
}

.focus-note.desktop {
  background: #fff4e8;
  color: #7a4510;
  border: 1px solid #e8c9a0;
}

.focus-panel {
  flex: 0 0 auto;
  display: flex;
  flex-direction: column;
  min-height: 0;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #fff;
  overflow: hidden;
}

.focus-panel.focus-run {
  flex: 1 1 auto;
  min-height: 0;
}

.focus-panel-head {
  flex: 0 0 auto;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 5px 10px;
  border-bottom: 1px solid var(--border);
  background: #f7f9fb;
  font-size: 12px;
  font-weight: 700;
}

.focus-panel-meta {
  font-size: 11px;
  font-weight: 500;
  color: var(--muted);
  max-width: 70%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.focus-panel-body {
  flex: 1 1 auto;
  min-height: 0;
  overflow: auto;
  padding: 8px;
}

.focus-run-body {
  height: 100%;
}

.focus-panel-empty {
  margin: 0;
  padding: 16px 8px;
  text-align: center;
  color: var(--muted);
  font-size: 12px;
}

.current-step-card {
  margin-bottom: 8px;
  padding: 8px 10px;
  border: 1px solid #9eb6d4;
  border-radius: var(--radius);
  background: #eef4fb;
}

.current-step-card.run {
  border-color: #3b6ea5;
  background: #e8f1fb;
  box-shadow: 0 0 0 1px rgba(59, 110, 165, 0.12);
}

.current-step-card.ok {
  border-color: #2f9e6b;
  background: #eef8f2;
}

.current-step-card.fail {
  border-color: #d64545;
  background: #fdf0f0;
}

.current-step-label {
  font-size: 11px;
  font-weight: 700;
  color: var(--primary);
  margin-bottom: 4px;
}

.current-step-card.ok .current-step-label { color: var(--ok); }
.current-step-card.fail .current-step-label { color: var(--fail); }

.current-step-main {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 6px 10px;
}

.current-step-idx {
  font-size: 12px;
  font-weight: 700;
  color: var(--primary);
}

.current-step-desc {
  flex: 1;
  min-width: 120px;
  font-size: 13px;
  font-weight: 650;
  color: var(--fg);
  line-height: 1.4;
}

.current-step-status {
  font-size: 12px;
  font-weight: 700;
  color: var(--primary);
}

.current-step-card.ok .current-step-status { color: var(--ok); }
.current-step-card.fail .current-step-status { color: var(--fail); }

.current-step-logs {
  margin: 6px 0 0;
  padding: 6px 8px;
  background: rgba(255, 255, 255, 0.7);
  border-radius: var(--radius);
  font-size: 11px;
  color: var(--muted);
  white-space: pre-wrap;
  max-height: 160px;
  overflow: auto;
}

.merged-steps {
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #fff;
  overflow: hidden;
}

.merged-steps-title {
  padding: 5px 8px;
  font-size: 11px;
  font-weight: 650;
  color: var(--muted);
  background: #f7f9fb;
  border-bottom: 1px solid var(--border);
}

.merged-step {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 6px 8px;
  border-top: 1px solid var(--border);
}

.merged-step:first-of-type {
  border-top: 0;
}

.merged-step.current {
  background: #eef4fb;
  border-left: 3px solid #3b6ea5;
  padding-left: 5px;
}

.merged-step.ok { background: #f7fbf9; }
.merged-step.fail { background: #fdf7f7; }
.merged-step.muted { opacity: 0.72; }

.merged-badge {
  flex: 0 0 18px;
  width: 18px;
  height: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  font-weight: 700;
  color: var(--muted);
}

.merged-step.run .merged-badge,
.merged-step.current .merged-badge { color: var(--primary); }
.merged-step.ok .merged-badge { color: var(--ok); }
.merged-step.fail .merged-badge { color: var(--fail); }

.merged-main {
  flex: 1;
  min-width: 0;
}

.merged-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 8px;
}

.merged-idx {
  font-size: 11px;
  font-weight: 700;
  color: #52606d;
}

.merged-desc {
  flex: 1;
  min-width: 100px;
  font-size: 12px;
  line-height: 1.4;
  color: var(--fg);
}

.merged-status {
  font-size: 11px;
  color: var(--muted);
}

.merged-step.run .merged-status,
.merged-step.current .merged-status { color: var(--primary); font-weight: 700; }
.merged-step.ok .merged-status { color: var(--ok); font-weight: 600; }
.merged-step.fail .merged-status { color: var(--fail); font-weight: 600; }

.merged-logs {
  margin: 4px 0 0;
  padding: 4px 6px;
  background: #f8fafc;
  border-radius: var(--radius);
  font-size: 11px;
  color: var(--muted);
  white-space: pre-wrap;
  max-height: 96px;
  overflow: auto;
}

.merged-logs.fat {
  max-height: 220px;
  color: #3d4f5f;
  background: #f3f6fa;
}

.merged-logs-empty {
  margin: 4px 0 0;
  font-size: 11px;
  color: #a0aab4;
}

.plan-detail-box {
  margin-top: 8px;
  padding: 8px 10px;
  border: 1px dashed var(--border);
  border-radius: var(--radius);
  background: #fafbfc;
}

.plan-detail-title {
  font-size: 11px;
  font-weight: 700;
  color: var(--muted);
  margin-bottom: 6px;
}

.plan-detail-list {
  margin: 0 0 6px 18px;
  padding: 0;
  font-size: 12px;
  line-height: 1.55;
  color: var(--fg);
}

.result-fail-shot {
  margin-top: 8px;
  padding: 8px 10px;
  border: 1px solid #f0c2c2;
  border-radius: var(--radius);
  background: #fdf6f6;
}

.biz-detail-emoji {
  font-size: 16px;
  line-height: 1.2;
  flex-shrink: 0;
}

.biz-detail-name {
  margin: 0;
  font-size: 14px;
  font-weight: 700;
  color: var(--fg);
}

.biz-detail-sub {
  margin: 2px 0 0;
  font-size: 11px;
  color: var(--muted);
  line-height: 1.35;
}

.biz-steps-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.biz-step-item {
  display: flex;
  gap: 6px;
  align-items: flex-start;
  padding: 4px 6px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #f8fafc;
}

.biz-step-num {
  flex-shrink: 0;
  width: 18px;
  height: 18px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: var(--primary);
  color: #fff;
  font-size: 10px;
  font-weight: 700;
}

.biz-step-num.web {
  background: #2f9e6b;
}

.biz-step-num.desktop {
  background: #c48a3a;
}

.biz-step-text {
  flex: 1;
  font-size: 12px;
  line-height: 1.4;
  color: var(--fg);
  padding-top: 0;
}

.biz-detail-desc {
  margin: 6px 0 0;
  padding-top: 6px;
  border-top: 1px dashed var(--border);
  font-size: 11px;
  color: var(--muted);
  line-height: 1.4;
}

.cmd-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 8px;
}

.cmd-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 2px;
}

.pending-list {
  opacity: 0.88;
  margin-bottom: 0;
}

.cmd-row {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  margin: 0;
  padding: 6px 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #fff;
  cursor: pointer;
  text-align: left;
  transition: border-color 0.15s, background 0.15s;
}

.cmd-row:hover:not(:disabled) {
  border-color: #9eb6d4;
  background: #f7fafc;
}

.cmd-row.selected {
  border-color: var(--primary);
  background: #eef4fb;
}

.cmd-row.runtime-web.selected {
  border-color: #2f9e6b;
  background: #f0f7f4;
}

.cmd-row.runtime-desktop.selected {
  border-color: #c48a3a;
  background: #faf6f0;
}

.cmd-row.dimmed,
.cmd-row:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}

.cmd-row.pending {
  background: #fafafa;
}

.cmd-row .cmd-emoji {
  flex: 0 0 auto;
  font-size: 13px;
  line-height: 1;
}

.cmd-row .cmd-name {
  flex: 1 1 auto;
  min-width: 0;
  font-size: 13px;
  font-weight: 650;
  color: var(--text);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.cmd-row .cmd-badge {
  flex: 0 0 auto;
}

.ready-grid {
  margin-bottom: 14px;
}

.pending-grid {
  grid-template-columns: repeat(2, minmax(0, 1fr));
  opacity: 0.85;
}

.group-label {
  margin: 0 0 6px;
  font-size: 11px;
  font-weight: 650;
  color: #3b6ea5;
}

.pending-label {
  margin-top: 4px;
  color: var(--muted);
}

.runtime-block {
  margin-bottom: 10px;
}

.runtime-head {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 8px;
  margin-bottom: 6px;
  padding: 4px 8px;
  border-radius: var(--radius);
  border: 1px solid var(--border);
}

.runtime-head.web {
  background: #f0f7f4;
  border-color: #c5ddd0;
}

.runtime-head.desktop {
  background: #faf6f0;
  border-color: #e2d3bf;
}

.runtime-tag {
  font-size: 12px;
  font-weight: 700;
  letter-spacing: 0.02em;
}

.runtime-tag.web {
  color: #1f7a4d;
}

.runtime-tag.desktop {
  color: #9a5b1a;
}

.runtime-tip {
  font-size: 11px;
  color: var(--muted);
  line-height: 1.3;
}

.runtime-empty {
  margin: 0 0 4px;
  font-size: 11px;
  color: var(--muted);
}

.cmd-badges {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  justify-content: flex-end;
}

.cmd-badge.runtime.web {
  background: #e5f4ec;
  color: #1f7a4d;
}

.cmd-badge.runtime.desktop {
  background: #f5e8d6;
  color: #9a5b1a;
}

.cmd-badge.ready {
  background: #e5f4ec;
  color: #1f7a4d;
}

.cmd-card.runtime-web.selected {
  border-color: #2f9e6b;
  background: #f0f7f4;
}

.cmd-card.runtime-desktop.selected {
  border-color: #c48a3a;
  background: #faf6f0;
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
  padding: 1px 6px;
  font-size: 10px;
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
  margin-top: 0;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #f8fafc;
  padding: 6px 8px;
}

.param-label {
  font-size: 11px;
  font-weight: 600;
}

.param-row {
  margin-top: 4px;
  display: flex;
  gap: 6px;
}

.err-text {
  margin: 4px 0 0;
  color: var(--fail);
  font-size: 11px;
}

.exec-bar {
  margin-top: 0;
  padding-top: 6px;
  border-top: 1px solid var(--border);
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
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
  padding: 20px 12px;
  text-align: center;
  color: var(--muted);
  font-size: 12px;
}

.step-bar {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 4px;
  margin-bottom: 6px;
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
  gap: 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 6px 10px;
  margin-bottom: 8px;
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
  max-height: none;
  overflow: visible;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 6px 8px;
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
  padding-bottom: 8px;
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

.plan-steps {
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 6px 8px;
  margin-bottom: 8px;
  background: #fff;
  max-height: none;
  overflow: visible;
}

.plan-steps-title {
  font-size: 12px;
  font-weight: 600;
  margin-bottom: 4px;
  color: var(--text);
}

.plan-step {
  display: flex;
  gap: 8px;
  align-items: flex-start;
  padding: 5px 4px;
  border-top: 1px dashed var(--border);
}

.plan-step:first-of-type {
  border-top: none;
}

.plan-badge {
  width: 22px;
  height: 22px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  flex-shrink: 0;
  background: #eef2f6;
  color: var(--muted);
}

.plan-step.ok .plan-badge {
  background: rgba(47, 158, 107, 0.15);
  color: var(--ok);
}

.plan-step.fail .plan-badge {
  background: rgba(214, 69, 69, 0.15);
  color: var(--fail);
}

.plan-step.run .plan-badge {
  background: rgba(59, 110, 165, 0.15);
  color: #3b6ea5;
}

.plan-main {
  flex: 1;
  min-width: 0;
}

.plan-head {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: baseline;
}

.plan-idx {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  color: var(--muted);
}

.plan-desc {
  flex: 1;
  font-size: 13px;
}

.plan-status {
  font-size: 12px;
  color: var(--muted);
}

.plan-step.ok .plan-status { color: var(--ok); font-weight: 600; }
.plan-step.fail .plan-status { color: var(--fail); font-weight: 600; }
.plan-step.run .plan-status { color: #3b6ea5; font-weight: 600; }

.plan-logs {
  margin: 6px 0 0;
  padding: 6px 8px;
  background: #f8fafc;
  border-radius: 6px;
  font-size: 12px;
  white-space: pre-wrap;
  color: var(--muted);
  max-height: 120px;
  overflow: auto;
}

.result-ok,
.result-fail {
  margin-top: 8px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  padding: 8px 10px;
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
.detail-dialog-hint { margin: 0 0 10px; font-size: 12px; color: var(--muted); line-height: 1.45; }
.file-line { font-size: 12px; word-break: break-all; }

.filters {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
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
  gap: 8px;
}

.guide-card {
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: #f8fafc;
  padding: 8px 10px;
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
  padding: 8px 10px;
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
