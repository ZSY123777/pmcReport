<template>
  <div class="ops-page font-sans antialiased">
    <header class="ops-header">
      <div class="ops-header__title">
        <h1>Agent 指令 · 执行与查询</h1>
        <p>选指令并执行 · 跟踪步骤与结果 · 按条件查询历史</p>
      </div>
      <div class="ops-header__actions">
        <el-button size="small" @click="diagramGuideVisible = true">操作说明书</el-button>
        <span class="ops-chip ops-chip--mono">{{ todayText }}</span>
        <span class="ops-chip ops-chip--ok"><i class="ops-dot" />系统正常</span>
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
      <iframe class="agent-guide-frame" src="/main/agent_diagrams.html" title="Agent 流程图" />
      <template #footer>
        <el-button @click="diagramGuideVisible = false">关闭</el-button>
        <el-button type="primary" @click="openDiagramGuideInTab">新标签打开</el-button>
      </template>
    </el-dialog>

    <main class="ops-main ops-main--stack">
      <!-- 执行区：左列表 2 : 右反馈 8 -->
      <section class="eq-run-split">
        <aside class="ops-panel eq-run-list">
          <div class="ops-panel__head">
            <div>
              <h2>指令</h2>
              <p>点选后执行</p>
            </div>
          </div>
          <div class="ops-panel__body eq-run-list-body">
            <div class="eq-cmd-mini-list" role="listbox" aria-label="指令列表">
              <button
                v-for="cmd in commands"
                :key="cmd.commandCode"
                type="button"
                role="option"
                class="eq-cmd-mini"
                :class="cmdCardClass(cmd)"
                :aria-selected="selectedCode === cmd.commandCode"
                :disabled="executing"
                :title="cmd.shortDesc || cmd.name"
                @click="selectCommand(cmd)"
              >
                <span class="eq-cmd-mini__icon">{{ cmd.icon }}</span>
                <span class="eq-cmd-mini__name">{{ cmd.name }}</span>
                <span
                  class="ops-badge eq-cmd-mini__badge"
                  :class="cmd.ready ? (cmd.type === 'scheduled' ? 'ops-badge--run' : 'ops-badge--muted') : 'ops-badge--off'"
                >
                  {{ cmd.ready ? (cmd.type === 'scheduled' ? '定时' : '手动') : '待接' }}
                </span>
              </button>
              <p v-if="!commands.length" class="eq-cmd-mini-empty">暂无指令</p>
            </div>

            <div v-if="selectedCommand && selectedCommand.needsParams" class="eq-run-params">
              <el-input
                v-model="paramValue"
                size="small"
                :placeholder="paramPlaceholder"
                :disabled="executing"
                clearable
                @keyup.enter="handleExecute"
              />
              <p v-if="paramError" class="eq-run-err">{{ paramError }}</p>
            </div>

            <div class="eq-run-actions">
              <el-button
                type="primary"
                size="small"
                class="eq-run-actions__primary"
                :loading="executing"
                :disabled="!selectedCommand || executing || !selectedCommand.ready"
                @click="handleExecute"
              >
                {{ executing ? '执行中' : '执行' }}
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
        </aside>

        <section class="ops-panel eq-run-feedback">
          <div class="ops-panel__head">
            <div>
              <h2>执行反馈</h2>
              <p>实时步骤 · 截图 · 结果</p>
            </div>
            <span v-if="phase !== 'idle'" class="ops-mono">{{ statusMessage }}</span>
          </div>
          <div class="ops-panel__body eq-feedback-body">
            <template v-if="!selectedCommand">
              <p class="eq-feedback-empty">左侧点选指令后，这里实时显示细节与截图</p>
            </template>
            <template v-else>
              <div
                v-if="phase !== 'idle'"
                class="eq-status-strip"
                :class="stripClass"
              >
                <div class="eq-status-strip__main">
                  <span class="ops-badge ops-badge--run">{{ selectedCommand.name }}</span>
                  <span>{{ statusMessage }}</span>
                  <span v-if="commandId" class="ops-mono">{{ commandId }}</span>
                </div>
                <el-button v-if="phase === 'trigger-error' || statusText === 'FAILED'" size="small" @click="handleRetry">重试</el-button>
              </div>

              <div class="eq-feedback-split">
                <div ref="stepScroll" class="eq-feedback-detail">
                  <div v-if="currentRunStep" class="eq-current-step">
                    <div class="eq-section-label">当前步骤</div>
                    <div class="eq-current-step__row">
                      <span class="ops-mono">{{ currentRunStep.index }}/{{ currentRunStep.total }}</span>
                      <span class="font-medium">{{ currentRunStep.description }}</span>
                      <span class="ops-badge ops-badge--run">{{ currentRunStep.statusLabel }}</span>
                    </div>
                    <pre v-if="currentRunStep.logs" class="eq-logs">{{ currentRunStep.logs }}</pre>
                  </div>

                  <div v-if="statusText === 'SUCCESS'" class="eq-result eq-result--ok">
                    <div v-if="filePath" class="ops-mono break-all">文件：{{ filePath }}</div>
                    <div v-if="files.length" class="eq-files">
                      <div class="eq-section-label">可下载文件（{{ files.length }}）</div>
                      <div v-for="f in files" :key="'f-' + f.id" class="eq-file-row">
                        <a :href="fileDownloadUrl(f.id)" target="_blank" rel="noopener">下载</a>
                        <span class="truncate" :title="f.fileName">{{ f.fileName }}</span>
                        <span class="ops-mono">{{ humanSize(f.fileSize) }}</span>
                      </div>
                    </div>
                    <p class="eq-result__text">
                      <template v-if="filePath && !files.length">执行成功。文件将推送到飞书群。</template>
                      <template v-else-if="filePath || files.length">执行成功。</template>
                      <template v-else>{{ earlySuccessText }}</template>
                    </p>
                  </div>

                  <div v-if="statusText === 'FAILED' || phase === 'trigger-error'" class="eq-result eq-result--fail">
                    <div class="eq-result__title">执行失败</div>
                    <div class="eq-result__text">{{ errorText || '未知错误' }}</div>
                  </div>

                  <div class="eq-steps">
                    <div class="eq-section-label">
                      执行细节（倒序 · {{ displayStepRows.length }} 步
                      <template v-if="phase === 'idle'"> · 预览</template>
                      <template v-else-if="executing"> · 实时</template>）
                    </div>
                    <div
                      v-for="row in displayStepRows"
                      :key="'ms-' + row.index + '-' + row.description"
                      class="eq-step"
                      :class="{ 'is-current': row.isCurrent, ['tone-' + row.tone]: true }"
                    >
                      <span class="ops-badge shrink-0" :class="stepBadgeClass(row.tone)">{{ row.badge }}</span>
                      <div class="min-w-0 flex-1">
                        <div class="eq-step__head">
                          <span class="ops-mono">{{ row.index }}/{{ row.total }}</span>
                          <span>{{ row.description }}</span>
                          <span class="eq-step__status">{{ row.statusLabel }}</span>
                        </div>
                        <pre v-if="row.logs" class="eq-logs">{{ row.logs }}</pre>
                      </div>
                    </div>
                  </div>

                  <div v-if="selectedCommand && phase === 'idle' && selectedDetailSteps.length && !displayStepRows.length" class="eq-plan">
                    <div class="eq-section-label">规划步骤</div>
                    <ol>
                      <li v-for="(s, i) in selectedDetailSteps" :key="'pd-' + i">{{ s }}</li>
                    </ol>
                  </div>

                  <el-collapse v-if="rawJson" class="eq-raw">
                    <el-collapse-item title="原始 JSON" name="raw">
                      <pre class="eq-raw-pre">{{ rawJson }}</pre>
                    </el-collapse-item>
                  </el-collapse>
                </div>

                <aside class="eq-feedback-shot">
                  <div class="eq-section-label">
                    <template v-if="executing || phase === 'polling'">实时截图</template>
                    <template v-else-if="liveScreenshotSrc && (statusText === 'FAILED' || phase === 'trigger-error')">失败截图</template>
                    <template v-else>截图预览</template>
                  </div>
                  <button
                    type="button"
                    class="eq-shot-frame"
                    :class="{ 'is-zoomable': !!liveScreenshotSrc }"
                    @click="openShot"
                  >
                    <img
                      v-if="liveScreenshotSrc"
                      :src="liveScreenshotSrc"
                      alt="执行截图"
                      class="eq-shot-img"
                      draggable="false"
                    />
                    <p v-else class="eq-shot-placeholder">
                      <template v-if="executing || phase === 'polling'">执行中，等待最新截图…</template>
                      <template v-else>暂无截图</template>
                    </p>
                  </button>
                  <div v-if="liveScreenshotSrc" class="eq-shot-meta">点击放大 · 滚轮缩放，拖动查看</div>
                  <div v-else-if="liveScreenshotTimeText" class="eq-shot-meta ops-mono">{{ liveScreenshotTimeText }}</div>
                </aside>
              </div>
            </template>
          </div>
        </section>
      </section>

      <section class="ops-panel">
        <div class="ops-panel__head">
          <div>
            <h2>查询 · 定时任务</h2>
            <p>已配置为定时触发的指令与最近结果</p>
          </div>
          <el-button size="small" :loading="historyLoading" @click="loadHistory">刷新</el-button>
        </div>
        <div class="ops-panel__body pt-0">
          <el-table :data="scheduledRows" size="small" class="w-full" empty-text="暂无定时任务" border stripe>
            <el-table-column prop="name" label="任务名称" min-width="160" />
            <el-table-column prop="cycle" label="执行周期" min-width="120" />
            <el-table-column prop="nextRun" label="下次执行" min-width="120" />
            <el-table-column label="上次结果" min-width="100">
              <template #default="{ row }">
                <span class="ops-badge" :class="statusBadgeClass(row.lastStatus)">{{ statusLabel(row.lastStatus) }}</span>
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

      <section class="ops-panel">
        <button
          type="button"
          class="ops-panel__head clickable"
          @click="historyOpen = !historyOpen"
        >
          <div>
            <h2>查询 · 历史记录</h2>
            <p>按指令与状态筛选最近执行记录</p>
          </div>
          <span class="text-muted-foreground transition-transform" :class="{ 'rotate-180': historyOpen }">▾</span>
        </button>
        <div v-show="historyOpen" class="ops-panel__body space-y-3">
          <div class="ops-filter">
            <el-select v-model="histFilter.businessType" clearable placeholder="指令" style="width: 180px" @change="loadHistory">
              <el-option v-for="c in executableCommands" :key="c.commandCode" :label="c.name" :value="c.businessType" />
            </el-select>
            <el-select v-model="histFilter.status" clearable placeholder="状态" style="width: 140px" @change="loadHistory">
              <el-option label="成功" value="SUCCESS" />
              <el-option label="失败" value="FAILED" />
              <el-option label="执行中" value="EXECUTING" />
              <el-option label="已创建" value="CREATED" />
            </el-select>
            <el-button type="primary" size="small" :loading="historyLoading" @click="loadHistory">查询</el-button>
          </div>
          <el-table :data="historyRows" size="small" class="w-full" v-loading="historyLoading" empty-text="暂无记录" border stripe>
            <el-table-column prop="commandId" label="指令 ID" min-width="170">
              <template #default="{ row }"><span class="ops-mono">{{ row.commandId }}</span></template>
            </el-table-column>
            <el-table-column label="指令名称" min-width="140">
              <template #default="{ row }">{{ bizName(row.businessType) }}</template>
            </el-table-column>
            <el-table-column prop="source" label="来源" min-width="110" />
            <el-table-column label="状态" width="110">
              <template #default="{ row }">
                <span class="ops-badge" :class="statusBadgeClass(row.status)">{{ statusLabel(row.status) }}</span>
              </template>
            </el-table-column>
            <el-table-column label="开始时间" min-width="160">
              <template #default="{ row }"><span class="ops-mono">{{ formatTime(row.createdAt) }}</span></template>
            </el-table-column>
            <el-table-column label="更新时间" min-width="160">
              <template #default="{ row }"><span class="ops-mono">{{ formatTime(row.updatedAt) }}</span></template>
            </el-table-column>
            <el-table-column label="操作" width="90" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openHistoryDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>
        </div>
      </section>

      <section class="ops-panel">
        <button
          type="button"
          class="ops-panel__head clickable"
          @click="guideOpen = !guideOpen"
        >
          <div>
            <h2>使用说明</h2>
            <p>指令用途、步骤与对接 API 说明</p>
          </div>
          <span class="text-muted-foreground transition-transform" :class="{ 'rotate-180': guideOpen }">▾</span>
        </button>
        <div v-show="guideOpen" class="ops-panel__body space-y-3">
          <div v-for="cmd in commands" :key="'g-' + cmd.commandCode" class="rounded-lg border border-border p-3">
            <div class="flex flex-wrap items-center gap-2">
              <span>{{ cmd.icon }}</span>
              <b class="text-sm">{{ cmd.name }}</b>
              <span class="ops-badge" :class="cmd.type === 'scheduled' ? 'ops-badge--run' : 'ops-badge--muted'">
                {{ cmd.type === 'scheduled' ? '定时任务' : '手动触发' }}
              </span>
            </div>
            <p class="mt-2 text-xs text-muted-foreground">{{ cmd.description }}</p>
          </div>
          <div class="rounded-lg border border-border">
            <div class="flex items-center justify-between border-b border-border px-3 py-2">
              <span class="text-sm font-medium">对接说明（无 Token）</span>
              <el-button size="small" @click="copyGuide">复制</el-button>
            </div>
            <pre class="max-h-72 overflow-auto p-3 font-mono text-xs text-muted-foreground">{{ guideText }}</pre>
          </div>
        </div>
      </section>
    </main>

    <div
      v-if="shotOpen"
      class="eq-shot-viewer"
      @click.self="closeShot"
      @wheel.prevent="onShotWheel"
    >
      <div class="eq-shot-viewer__bar" @click.stop @wheel.stop>
        <button type="button" @click="shotZoom(1.25)">放大</button>
        <button type="button" @click="shotZoom(0.8)">缩小</button>
        <button type="button" @click="shotReset">还原</button>
        <span class="ops-mono">{{ Math.round(shotScale * 100) }}%</span>
        <button type="button" @click="pinLatestShot">看最新</button>
        <button type="button" @click="closeShot">关闭</button>
      </div>
      <div
        class="eq-shot-viewer__stage"
        @mousedown.prevent="onShotDown"
        @mousemove="onShotMove"
        @mouseup="onShotUp"
        @mouseleave="onShotUp"
      >
        <img
          v-if="shotPinnedSrc"
          :src="shotPinnedSrc"
          alt="放大截图"
          draggable="false"
          :style="shotImageStyle"
        />
      </div>
    </div>

    <footer class="ops-footer">项目运营部 · Agent 执行与查询</footer>

    <el-dialog v-model="detailVisible" title="执行详情（原始 JSON）" width="720px" destroy-on-close>
      <p class="mb-2 text-xs text-muted-foreground">步骤日志与失败截图已同步到上方「执行反馈」；此处为完整原始数据。</p>
      <pre class="max-h-96 overflow-auto rounded-md bg-foreground p-3 font-mono text-xs text-background">{{ detailJson }}</pre>
    </el-dialog>
  </div>
</template>

<script>
import { dispatchCommandGet, dispatchCommand, getCommandDetail, listCommands, listCommandFiles, getFileDownloadUrl, cancelCommand, getApiBase, listBusinesses } from '../api/agentCommandApi'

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
    runtimeNote: '正式环境在 Ubuntu 本机打开浏览器执行（iPortal → iCoRD → 外发泰国 → 导出）。本地 Windows 仍走 Maa。',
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
      'poi 自动解析入库「材料库存」',
      '推送飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3'
    ],
    runtimeNote: '正式环境在 Ubuntu 本机打开浏览器执行 FLUX（查询加载最长20分钟，每20秒识别，出数后立刻下一步）。本地 Windows 仍走 Maa。SUCCESS 后自动导入材料库存页。',
    shortDesc: 'iPortal → FLUX → 导出 → 入库材料库存 → PMC 飞书',
    description:
      '完整链路：打开门户 → WMS(新)/直开 FLUX → E265P4 登录 → PMC材料库存查询(新-PMC) → 厂区（本地仅 2000，生产 1000/2000/5000/5001）查询 → 全选导出 → 暂存 → poi-service 自动解析入库「材料库存」并推飞书群 oc_359ce8d4f71deb6b4c41f7368c3cc3f3。'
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
    runtimeNote: '正式环境在 Ubuntu 本机打开浏览器执行旧 server21（Total 新开标签后点「导出All库存」）。本地 Windows 仍走 Maa。',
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
      commands: [],
      businessLoaded: false,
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
      files: [],
      errorText: '',
      errorScreenshot: '',
      errorScreenshotFormat: '',
      errorScreenshotAt: null,
      latestScreenshot: '',
      latestScreenshotFormat: '',
      latestScreenshotAt: null,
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
      lastStatusByBiz: {},
      shotOpen: false,
      shotPinnedSrc: '',
      shotScale: 1,
      shotX: 0,
      shotY: 0,
      shotDrag: null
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
    paramPlaceholder() {
      const cmd = this.selectedCommand
      return '请输入' + ((cmd && cmd.paramLabel) || '参数')
    },
    stripClass() {
      if (this.stripTone === 'ok') return 'border-success/30 bg-success/5'
      if (this.stripTone === 'fail') return 'border-destructive/30 bg-destructive/5'
      return 'border-primary/30 bg-primary/5'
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
        '业务：门户 → WMS(新) → FLUX登录 → PMC材料库存查询 → 厂区多选导出 → 入库材料库存 → PMC推群',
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
    liveScreenshotSrc() {
      if (this.latestScreenshot) {
        const fmt = (this.latestScreenshotFormat || 'png').toLowerCase()
        return `data:image/${fmt};base64,${this.latestScreenshot}`
      }
      return this.errorScreenshotSrc
    },
    liveScreenshotTimeText() {
      if (this.latestScreenshotAt) {
        return this.formatTime(new Date(this.latestScreenshotAt).toISOString())
      }
      return this.errorScreenshotTimeText
    },
    shotImageStyle() {
      return {
        transform: `translate(${this.shotX}px, ${this.shotY}px) scale(${this.shotScale})`
      }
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
    this.loadBusinesses()
    this._onShotKey = (e) => {
      if (e.key === 'Escape' && this.shotOpen) this.closeShot()
    }
    window.addEventListener('keydown', this._onShotKey)
  },
  beforeUnmount() {
    this.stopPoll()
    if (this._onShotKey) window.removeEventListener('keydown', this._onShotKey)
  },
  methods: {

    cmdCardClass(cmd) {
      return {
        'is-selected': this.selectedCode === cmd.commandCode,
        'is-dimmed': this.executing && this.selectedCode !== cmd.commandCode
      }
    },
    stepBadgeClass(tone) {
      if (tone === 'ok') return 'ops-badge--ok'
      if (tone === 'fail') return 'ops-badge--fail'
      if (tone === 'run') return 'ops-badge--run'
      return 'ops-badge--muted'
    },
    statusBadgeClass(status) {
      const pill = this.statusPill(status)
      if (pill === 'ok') return 'ops-badge--ok'
      if (pill === 'fail') return 'ops-badge--fail'
      if (pill === 'run') return 'ops-badge--run'
      return 'ops-badge--muted'
    },
    openDiagramGuideInTab() {
      window.open('/main/agent_diagrams.html', '_blank')
    },
    openShot() {
      if (!this.liveScreenshotSrc) return
      this.shotPinnedSrc = this.liveScreenshotSrc
      this.shotScale = 1
      this.shotX = 0
      this.shotY = 0
      this.shotDrag = null
      this.shotOpen = true
    },
    closeShot() {
      this.shotOpen = false
      this.shotDrag = null
    },
    pinLatestShot() {
      if (this.liveScreenshotSrc) this.shotPinnedSrc = this.liveScreenshotSrc
    },
    shotReset() {
      this.shotScale = 1
      this.shotX = 0
      this.shotY = 0
    },
    shotZoom(factor) {
      const next = Math.min(8, Math.max(0.4, this.shotScale * factor))
      this.shotScale = Math.round(next * 100) / 100
    },
    onShotWheel(e) {
      this.shotZoom(e.deltaY < 0 ? 1.12 : 0.9)
    },
    onShotDown(e) {
      this.shotDrag = { x: e.clientX, y: e.clientY, ox: this.shotX, oy: this.shotY }
    },
    onShotMove(e) {
      if (!this.shotDrag) return
      this.shotX = this.shotDrag.ox + (e.clientX - this.shotDrag.x)
      this.shotY = this.shotDrag.oy + (e.clientY - this.shotDrag.y)
    },
    onShotUp() {
      this.shotDrag = null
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
      const map = {
        SUCCESS: '成功',
        FAILED: '失败',
        CANCELLED: '已取消',
        EXECUTING: '执行中',
        CREATED: '已创建',
        PENDING: '排队中'
      }
      return map[status] || status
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
      const box = this.$refs.stepScroll
      const keepTop = box ? box.scrollTop : 0
      this.statusText = data.status || ''
      this.taskReason = data.reason || ''
      this.filePath = data.stagedPath || data.filePath || ''
      this.errorText = data.error || ''
      this.errorScreenshot = data.errorScreenshot || ''
      this.errorScreenshotFormat = data.errorScreenshotFormat || 'png'
      this.errorScreenshotAt = data.errorScreenshotAt || null
      const nextShot = data.latestScreenshot || ''
      if (nextShot !== this.latestScreenshot) {
        this.latestScreenshot = nextShot
        this.latestScreenshotFormat = data.latestScreenshotFormat || 'png'
        this.latestScreenshotAt = data.latestScreenshotAt || null
      }
      this.rawJson = JSON.stringify(data, null, 2)
      this.$nextTick(() => {
        const el = this.$refs.stepScroll
        if (el && this.shotOpen) el.scrollTop = keepTop
        else if (el && keepTop > 0) el.scrollTop = keepTop
      })
      this.progressLines = this.buildProgressLines(data)
      this.timelineItems = this.buildTimeline(data)
      this.planStepRows = this.buildPlanStepRows(data)
      if (data.businessType) {
        this.lastStatusByBiz = { ...this.lastStatusByBiz, [data.businessType]: data.status }
      }
    },
    async loadFiles() {
      const id = this.commandId
      if (!id) {
        this.files = []
        return
      }
      try {
        this.files = await listCommandFiles(id)
      } catch (e) {
        this.files = []
      }
    },
    fileDownloadUrl(fileId) {
      return getFileDownloadUrl(this.commandId, fileId)
    },
    humanSize(n) {
      const size = Number(n || 0)
      if (!size) return '0 B'
      const units = ['B', 'KB', 'MB', 'GB']
      let i = 0
      let v = size
      while (v >= 1024 && i < units.length - 1) {
        v /= 1024
        i += 1
      }
      return `${v.toFixed(v >= 100 || i === 0 ? 0 : 1)} ${units[i]}`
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
          this.loadFiles()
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
        this.files = []
        this.errorText = ''
        this.errorScreenshot = ''
        this.errorScreenshotFormat = ''
        this.errorScreenshotAt = null
        this.latestScreenshot = ''
        this.latestScreenshotFormat = ''
        this.latestScreenshotAt = null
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
    async loadBusinesses() {
      try {
        const rows = await listBusinesses()
        if (Array.isArray(rows) && rows.length) {
          this.commands = rows
        }
      } catch (e) {
        // 后端未返回业务目录（如后端未升级）时回落到内置清单，保证页面可用
        this.commands = COMMANDS
      }
      this.businessLoaded = true
      if (!this.selectedCode || !this.commands.some((c) => c.commandCode === this.selectedCode)) {
        const first = this.commands.find((c) => c.ready) || this.commands[0]
        if (first) this.selectCommand(first)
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
        this.loadFiles()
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

/* 执行区约 2:8；左侧指令列表卡 clamp 收窄，右侧吃满 */
.eq-run-split {
  display: grid;
  grid-template-columns: clamp(148px, 20%, 220px) minmax(0, 1fr);
  gap: 10px;
  flex: 1;
  min-height: 420px;
  min-width: 0;
}
.eq-run-list,
.eq-run-feedback {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.eq-run-list-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 6px !important;
  overflow: hidden;
}
.eq-cmd-mini-list {
  flex: 1;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.eq-cmd-mini {
  display: grid;
  grid-template-columns: 16px 1fr auto;
  align-items: center;
  gap: 4px;
  width: 100%;
  padding: 4px 6px;
  border: 1px solid var(--ops-border, #d5deea);
  border-radius: 5px;
  background: #fff;
  text-align: left;
  cursor: pointer;
  font: inherit;
  color: inherit;
}
.eq-cmd-mini:hover:not(:disabled) {
  border-color: rgba(46, 116, 168, 0.45);
  background: rgba(46, 116, 168, 0.04);
}
.eq-cmd-mini.is-selected {
  border-color: var(--ops-primary, #2e74a8);
  background: var(--ops-primary-soft, rgba(46, 116, 168, 0.1));
}
.eq-cmd-mini.is-dimmed,
.eq-cmd-mini:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.eq-cmd-mini__icon { font-size: 12px; line-height: 1; }
.eq-cmd-mini__name {
  font-size: 11px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.eq-cmd-mini__badge { font-size: 9px; padding: 0 4px; }
.eq-run-list .ops-panel__head {
  padding: 8px 10px 6px !important;
}
.eq-run-list .ops-panel__head h2 { font-size: 13px; }
.eq-run-list .ops-panel__head p { font-size: 11px; }
.eq-cmd-mini-empty {
  margin: 12px 0;
  text-align: center;
  font-size: 12px;
  color: var(--ops-text-muted, #5a6a7e);
}
.eq-run-params { flex-shrink: 0; }
.eq-run-err { margin: 4px 0 0; font-size: 12px; color: var(--ops-danger, #c0392b); }
.eq-run-actions {
  flex-shrink: 0;
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  padding-top: 4px;
  border-top: 1px solid var(--ops-border, #d5deea);
}
.eq-run-actions__primary { flex: 1; }

.eq-feedback-body {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 8px;
  overflow: hidden !important;
  padding: 10px 12px !important;
}
.eq-feedback-empty {
  margin: auto;
  text-align: center;
  font-size: 13px;
  color: var(--ops-text-muted, #5a6a7e);
}
.eq-status-strip {
  flex-shrink: 0;
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 10px;
  border-radius: 6px;
  border: 1px solid var(--ops-border, #d5deea);
  font-size: 13px;
}
.eq-status-strip__main {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.eq-feedback-split {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(220px, 0.9fr);
  gap: 10px;
}
.eq-feedback-detail {
  min-width: 0;
  min-height: 0;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.eq-feedback-shot {
  min-width: 0;
  min-height: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  border: 1px solid var(--ops-border, #d5deea);
  border-radius: 8px;
  padding: 8px;
  background: #f8fafc;
}
.eq-section-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--ops-text-muted, #5a6a7e);
}
.eq-shot-frame {
  flex: 1;
  min-height: 180px;
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 6px;
  border: 1px dashed #c5d0dc;
  background: #fff;
  overflow: hidden;
  padding: 0;
  font: inherit;
  color: inherit;
  cursor: default;
}
.eq-shot-frame.is-zoomable { cursor: zoom-in; }
.eq-shot-img {
  max-width: 100%;
  max-height: 100%;
  object-fit: contain;
  pointer-events: none;
}
.eq-shot-viewer {
  position: fixed;
  inset: 0;
  z-index: 4000;
  background: rgba(15, 23, 42, 0.72);
  display: flex;
  flex-direction: column;
}
.eq-shot-viewer__bar {
  display: flex;
  gap: 8px;
  align-items: center;
  padding: 10px 14px;
  background: #152033;
  color: #fff;
}
.eq-shot-viewer__bar button {
  border: 1px solid rgba(255,255,255,0.35);
  background: transparent;
  color: #fff;
  border-radius: 6px;
  padding: 4px 10px;
  cursor: pointer;
}
.eq-shot-viewer__stage {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  align-items: center;
  justify-content: center;
  cursor: grab;
}
.eq-shot-viewer__stage img {
  max-width: 92vw;
  max-height: 84vh;
  transform-origin: center center;
  user-select: none;
}
.eq-shot-placeholder {
  margin: 0;
  padding: 16px;
  text-align: center;
  font-size: 12px;
  color: #8a97a8;
}
.eq-shot-meta { font-size: 11px; color: #6b7a8d; }
.eq-current-step {
  padding: 8px 10px;
  border: 1px solid rgba(46, 116, 168, 0.35);
  border-radius: 6px;
  background: rgba(46, 116, 168, 0.06);
}
.eq-current-step__row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 4px;
  font-size: 13px;
}
.eq-logs {
  margin: 6px 0 0;
  max-height: 120px;
  overflow: auto;
  padding: 6px 8px;
  border-radius: 4px;
  background: #eef2f6;
  font-family: var(--ops-font-mono, Consolas, monospace);
  font-size: 11px;
  white-space: pre-wrap;
}
.eq-result {
  padding: 8px 10px;
  border-radius: 6px;
  font-size: 13px;
}
.eq-result--ok { border: 1px solid #b7e4c7; background: #e8f8ef; color: #146c43; }
.eq-result--fail { border: 1px solid #e2b6b6; background: #fff5f5; color: #9b2c2c; }
.eq-result__title { font-weight: 650; }
.eq-result__text { margin-top: 4px; white-space: pre-wrap; }
.eq-files { margin-top: 6px; }
.eq-file-row {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
  font-size: 12px;
}
.eq-file-row a { color: var(--ops-primary, #2e74a8); }
.eq-steps { display: flex; flex-direction: column; gap: 6px; }
.eq-step {
  display: flex;
  gap: 8px;
  padding: 6px 8px;
  border: 1px solid var(--ops-border, #d5deea);
  border-radius: 6px;
  background: #fff;
}
.eq-step.is-current {
  border-color: rgba(46, 116, 168, 0.45);
  background: rgba(46, 116, 168, 0.06);
}
.eq-step__head {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  align-items: center;
  font-size: 12px;
}
.eq-step__status { color: #6b7a8d; font-size: 11px; }
.eq-plan ol {
  margin: 6px 0 0;
  padding-left: 18px;
  font-size: 12px;
}
.eq-raw { margin-top: 4px; }
.eq-raw-pre {
  max-height: 200px;
  overflow: auto;
  margin: 0;
  padding: 8px;
  border-radius: 4px;
  background: #1e293b;
  color: #e2e8f0;
  font-size: 11px;
}

@media (max-width: 960px) {
  .eq-run-split {
    grid-template-columns: 1fr;
    min-height: 0;
  }
  .eq-run-list { max-height: 240px; }
  .eq-feedback-split { grid-template-columns: 1fr; }
  .eq-feedback-shot { min-height: 200px; }
}
</style>
