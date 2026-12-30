<template>
  <div class="bottleneck-container">
    <div class="bottleneck-inner">
      <header class="page-header">
        <div class="page-header-row">
          <h1 class="page-title">瓶颈明细 · 集成数据</h1>
          <button
            type="button"
            class="bn-header-guide-btn"
            title="操作说明书"
            @click="openGuide('g-biz')">
            操作说明书
          </button>
        </div>
      </header>

      <el-card class="upload-card" shadow="never">
        <FeishuUploadGate label="上传 Excel" block>
        <el-upload
          ref="uploadRef"
          :auto-upload="false"
          :disabled="isProcessing"
          :on-change="handleFileChange"
          :on-remove="handleFileRemove"
          :on-exceed="handleFileExceed"
          :limit="1"
          accept=".xlsx,.xls,.xlsm"
          drag>
          <div class="el-upload__text">
            将 Excel 拖到此处，或<em>点击选择</em>
          </div>
          <template #tip>
            <div class="el-upload__tip">
              支持 .xlsx / .xls / .xlsm 上传；下载扩展名与上传一致。单文件不超过 50MB。
            </div>
          </template>
        </el-upload>
        </FeishuUploadGate>

        <div v-if="selectedName" class="selected-file-row">
          <span class="selected-file-label">已选择：</span>
          <span class="selected-file-name">{{ selectedName }}</span>
        </div>

        <div class="action-row action-row-top">
          <el-button
            type="info"
            plain
            size="large"
            :disabled="isProcessing"
            @click="handleDownloadTemplate">
            下载模板
          </el-button>
        </div>

        <div class="action-row">
          <el-button
            type="primary"
            size="large"
            :loading="isProcessing && processingMode === 'formula'"
            :disabled="!selectedFile || isProcessing"
            @click="handleIntegrate('formula')">
            {{ isProcessing && processingMode === 'formula' ? '公式版处理中…' : '集成（公式版）' }}
          </el-button>
          <el-button
            type="primary"
            plain
            size="large"
            :loading="isProcessing && processingMode === 'formula-unmerge'"
            :disabled="!selectedFile || isProcessing"
            @click="handleIntegrate('formula-unmerge')">
            {{ isProcessing && processingMode === 'formula-unmerge' ? '不合并公式处理中…' : '不合并单元格集成公式' }}
          </el-button>
          <el-button
            type="success"
            size="large"
            :loading="isProcessing && processingMode === 'value'"
            :disabled="!selectedFile || isProcessing"
            @click="handleIntegrate('value')">
            {{ isProcessing && processingMode === 'value' ? '数值版处理中…' : '集成（数值版）' }}
          </el-button>
          <el-button
            v-if="canShowSplitMonth"
            type="warning"
            size="large"
            :loading="isProcessing && (processingMode === 'split' || processingMode === 'split-preview')"
            :disabled="!selectedFile || isProcessing"
            @click="handleSplitMonth">
            {{ splitButtonText }}
          </el-button>
          <el-button size="large" :loading="historyLoading" :disabled="isProcessing" @click="refreshHistory">
            刷新历史记录
          </el-button>
        </div>

        <div v-if="isProcessing" class="progress-hint">
          大文件可能需要数分钟，请勿关闭页面… 已运行：{{ processingElapsedText }}
        </div>

        <div v-if="showProgressSteps" class="progress-steps-wrap">
          <div class="progress-steps-title">
            执行进度（{{ progressDoneCount }}/{{ integrateSteps.length }}）
            <span v-if="progressState === 'error'" class="progress-state-error">失败</span>
            <span v-else-if="progressState === 'success'" class="progress-state-success">完成</span>
            <span v-else class="progress-state-running">执行中</span>
          </div>
          <el-steps :active="progressActive" finish-status="success" process-status="process" align-center>
            <el-step
              v-for="(step, idx) in integrateSteps"
              :key="step.key"
              :title="step.label"
              :status="progressStepStatus(idx)">
            </el-step>
          </el-steps>
          <div class="progress-current">{{ progressStatusText }}</div>
        </div>
      </el-card>

      <el-card v-if="lastResult" class="result-card" shadow="never">
        <template #header>
          <div class="result-header">
            <span>本次集成结果</span>
            <el-button type="success" @click="handleDownloadLast">
              下载结果 Excel
            </el-button>
          </div>
        </template>

        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="集成方式">{{ lastResultModeLabel }}</el-descriptions-item>
          <el-descriptions-item label="集成时间">
            {{ lastResult.integrate_time || formatIntegrateTime(lastResult.upload_time) || '—' }}
          </el-descriptions-item>
          <el-descriptions-item v-if="lastResult.plan_first_month || lastResult.arrive_first_month" label="投产计划" :span="2">
            {{ formatFoundMonth(lastResult, 'plan') }}
          </el-descriptions-item>
          <el-descriptions-item v-if="lastResult.plan_first_month || lastResult.arrive_first_month" label="到料计划" :span="2">
            {{ formatFoundMonth(lastResult, 'arrive') }}
          </el-descriptions-item>
          <el-descriptions-item label="文件 ID">{{ lastResult.file_id }}</el-descriptions-item>
          <el-descriptions-item label="输出文件名">{{ lastResult.file_name }}</el-descriptions-item>
          <el-descriptions-item label="机种数">{{ lastResult.models_done }}</el-descriptions-item>
          <el-descriptions-item label="料号块数">{{ lastResult.materials_integrated }}</el-descriptions-item>
          <el-descriptions-item label="集成耗时">{{ lastResult.elapsed_text || formatElapsed(lastResult.elapsed_ms) || '—' }}</el-descriptions-item>
          <el-descriptions-item label="摘要" :span="2">{{ lastResult.summary || '—' }}</el-descriptions-item>
          <el-descriptions-item label="输出 Sheet" :span="2">
            <template v-if="outputSheets.length">
              <el-tag
                v-for="name in outputSheets"
                :key="name"
                size="small"
                class="sheet-tag">
                {{ name }}
              </el-tag>
            </template>
            <span v-else>—</span>
          </el-descriptions-item>
        </el-descriptions>

        <el-collapse v-if="skipLogLines.length" class="skip-log-collapse">
          <el-collapse-item title="跳过 / 告警日志" name="skip">
            <pre class="skip-log-pre">{{ skipLogLines.join('\n') }}</pre>
          </el-collapse-item>
        </el-collapse>
      </el-card>

      <el-card class="history-card" shadow="never">
        <template #header>
          <div class="history-header">
            <span>历史集成记录</span>
            <el-button
              type="danger"
              plain
              size="small"
              :loading="clearHistoryLoading"
              :disabled="isProcessing || !historyList.length"
              @click="handleClearHistory">
              清空历史
            </el-button>
          </div>
        </template>
        <el-table
          v-loading="historyLoading"
          :data="historyList"
          stripe
          empty-text="暂无记录，完成一次集成后将显示在此">
          <el-table-column prop="id" label="ID" width="72" />
          <el-table-column label="方式" width="110">
            <template #default="{ row }">
              <el-tag
                size="small"
                :type="modeTagType(row.file_category)">
                {{ modeLabel(row.file_category) }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="file_name" label="文件名" min-width="200" show-overflow-tooltip />
          <el-table-column label="集成时间" width="180" sortable :sort-method="sortByIntegrateTime">
            <template #default="{ row }">
              {{ row.integrate_time || formatIntegrateTime(row.upload_time ?? row.uploadTime) }}
            </template>
          </el-table-column>
          <el-table-column label="集成耗时" width="120">
            <template #default="{ row }">
              {{ row.elapsed_text || formatElapsed(row.elapsed_ms ?? row.elapsedMs) || '—' }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="100" fixed="right">
            <template #default="{ row }">
              <el-button type="primary" link @click="handleDownloadRow(row)">下载</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-card>
    </div>

    <el-dialog
      v-model="splitMonthDialogVisible"
      title="核对拆月：选择要拆的瓶颈明细生成表"
      width="900px"
      :close-on-click-modal="false"
      :show-close="true"
      class="split-month-confirm-dialog"
      @closed="clearSplitMonthDialogState"
    >
      <div
        class="split-month-dialog-body"
        @pointerdown="bumpSplitMonthConfirmIdle"
        @wheel="bumpSplitMonthConfirmIdle"
        @keydown="bumpSplitMonthConfirmIdle"
      >
        <div v-if="splitMonthHintLines.length" class="split-month-dialog-hint">
          <div class="split-month-hint-lines">
            <div
              v-for="(line, idx) in splitMonthHintLines"
              :key="'hint-' + idx"
              class="split-month-hint-line">
              <template v-for="(seg, sidx) in tokenizeSplitMonthHintLine(line)" :key="'seg-' + idx + '-' + sidx">
                <span :class="seg.cls">{{ seg.text }}</span>
              </template>
            </div>
          </div>
        </div>

        <div class="split-month-dialog-select">
          <div class="split-month-dialog-select-title">
            瓶颈明细生成表（可选，默认已勾选）
          </div>

          <div v-if="splitMonthCandidates.length" class="split-month-dialog-checkbox-list">
            <el-checkbox-group
              v-model="splitMonthSelectedOutputSheets"
              @change="bumpSplitMonthConfirmIdle"
            >
              <el-checkbox
                v-for="c in splitMonthCandidates"
                :key="c.name"
                :label="c.name"
                class="split-month-dialog-checkbox"
              >
                <span>{{ c.name }}</span>
                <span v-if="c.defaultChecked" class="split-month-dialog-badge">默认</span>
              </el-checkbox>
            </el-checkbox-group>
          </div>

          <div v-else class="split-month-dialog-empty">
            未识别到可选瓶颈明细生成表，将按投产/到料计划的拆月逻辑执行。
          </div>
        </div>
      </div>

      <template #footer>
        <div class="split-month-dialog-footer">
          <span v-if="splitMonthConfirmCountdown > 0" class="split-month-idle-hint">
            {{ splitMonthConfirmCountdown }}s 无操作将自动确认
          </span>
          <div class="split-month-dialog-footer-btns">
            <el-button @click="cancelSplitMonthDialog">取消</el-button>
            <el-button
              type="warning"
              :disabled="splitMonthCandidates.length > 0 && !splitMonthSelectedOutputSheets.length"
              @click="confirmSplitMonth"
            >
              {{ splitMonthConfirmButtonText }}
            </el-button>
          </div>
        </div>
      </template>
    </el-dialog>

    <el-dialog
      v-model="integrateModelDialogVisible"
      :title="integrateModelDialogTitle"
      width="720px"
      :close-on-click-modal="false"
      :show-close="true"
      @closed="clearIntegrateModelDialogState"
    >
      <div class="split-month-dialog-body">
        <div v-if="integrateModelHint" class="split-month-dialog-hint integrate-model-hint">
          {{ integrateModelHint }}
        </div>

        <div class="split-month-dialog-select">
          <div class="split-month-dialog-select-title">
            可集成机种（解析识别后勾选，默认全选）
          </div>

          <div v-if="integrateModelCandidates.length" class="split-month-dialog-checkbox-list">
            <el-checkbox-group v-model="integrateSelectedModels">
              <el-checkbox
                v-for="c in integrateModelCandidates"
                :key="c.name"
                :label="c.name"
                class="split-month-dialog-checkbox"
              >
                <span class="integrate-model-name">{{ c.name }}</span>
                <span v-if="c.defaultChecked" class="split-month-dialog-badge">默认</span>
              </el-checkbox>
            </el-checkbox-group>
          </div>

          <div v-else class="split-month-dialog-empty">
            未识别到可集成机种，请核对投产计划与 BOM。
          </div>
        </div>
      </div>

      <template #footer>
        <el-button @click="integrateModelDialogVisible = false">取消</el-button>
        <el-button
          type="primary"
          :disabled="!integrateSelectedModels.length"
          @click="confirmIntegrateModels"
        >
          确认生成
        </el-button>
      </template>
    </el-dialog>

    <OpsGuideDialog v-model="guideVisible" :section="guideSection" />
  </div>
</template>

<script>
import { computed, h, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { getUsername, peekIsFileVaultAdmin } from '@fileVaultAuth'
import {
  integrateBottleneckFormula,
  integrateBottleneckFormulaUnmerge,
  integrateBottleneckValue,
  previewBottleneckModels,
  downloadBottleneckTemplate,
  previewSplitFirstMonth,
  splitBottleneckFirstMonthToWeek,
  getBottleneckIntegrateProgress,
  listBottleneckIntegrateFiles,
  clearBottleneckIntegrateHistory,
  downloadBottleneckFile,
  bottleneckIntegrateModeLabel
} from '../api/poi'
import OpsGuideDialog from '../components/OpsGuideDialog.vue'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'BottleneckHome',
  components: { OpsGuideDialog, FeishuUploadGate },
  setup() {
    const guideVisible = ref(false)
    const guideSection = ref('g-biz')

    const openGuide = (sectionId) => {
      guideSection.value = sectionId || 'g-biz'
      guideVisible.value = true
    }

    const uploadRef = ref(null)
    const selectedFile = ref(null)
    const selectedName = ref('')
    const isProcessing = ref(false)
    const processingMode = ref('')
    const lastResult = ref(null)
    const historyList = ref([])
    const historyLoading = ref(false)
    const clearHistoryLoading = ref(false)
    const processingStartedAt = ref(0)
    const processingNow = ref(0)
    const processingTimer = ref(null)
    const progressPollTimer = ref(null)
    const progressJobId = ref('')
    const progressState = ref('idle') // idle | running | success | error
    const progressActive = ref(0)
    const progressStatusText = ref('')
    const progressDoneCount = ref(0)
    const progressFailIndex = ref(-1)
    const progressPollFailCount = ref(0)

    // 拆月核对：选择要拆的瓶颈明细生成表（输出 Sheet）
    const splitMonthDialogVisible = ref(false)
    const splitMonthHintText = ref('')
    const splitMonthCandidates = ref([])
    const splitMonthSelectedOutputSheets = ref([])
    /** 无操作倒计时（秒）；>0 时显示，到 0 自动确认拆分 */
    const SPLIT_CONFIRM_IDLE_SEC = 20
    const splitMonthConfirmCountdown = ref(0)
    let splitMonthConfirmTimer = null

    const splitMonthConfirmButtonText = computed(() => {
      const n = splitMonthConfirmCountdown.value
      return n > 0 ? `确认拆分（${n}s）` : '确认拆分'
    })

    const stopSplitMonthConfirmCountdown = () => {
      if (splitMonthConfirmTimer != null) {
        clearInterval(splitMonthConfirmTimer)
        splitMonthConfirmTimer = null
      }
      splitMonthConfirmCountdown.value = 0
    }

    const startSplitMonthConfirmCountdown = () => {
      stopSplitMonthConfirmCountdown()
      splitMonthConfirmCountdown.value = SPLIT_CONFIRM_IDLE_SEC
      splitMonthConfirmTimer = window.setInterval(() => {
        if (!splitMonthDialogVisible.value) {
          stopSplitMonthConfirmCountdown()
          return
        }
        if (splitMonthConfirmCountdown.value <= 1) {
          stopSplitMonthConfirmCountdown()
          // 无操作到期：自动确认拆分
          confirmSplitMonth()
          return
        }
        splitMonthConfirmCountdown.value -= 1
      }, 1000)
    }

    /** 页面/弹窗有操作则重新倒数 20s */
    const bumpSplitMonthConfirmIdle = () => {
      if (!splitMonthDialogVisible.value) return
      startSplitMonthConfirmCountdown()
    }

    watch(splitMonthDialogVisible, (visible) => {
      if (visible) {
        startSplitMonthConfirmCountdown()
      } else {
        stopSplitMonthConfirmCountdown()
      }
    })

    // 集成前：选择要生成的机种
    const integrateModelDialogVisible = ref(false)
    const integrateModelDialogTitle = ref('')
    const integrateModelHint = ref('')
    const integrateModelCandidates = ref([])
    const integrateSelectedModels = ref([])
    const pendingIntegrateMode = ref('')

    /** 拆月 hint 按行拆分 */
    const splitMonthHintLines = computed(() => {
      return String(splitMonthHintText.value || '')
        .split('\n')
        .map(line => line.trim())
        .filter(Boolean)
    })

    /**
     * 拆月核对提示：重点片段加底色加粗
     * @returns {{ text: string, cls: string }[]}
     */
    const tokenizeSplitMonthHintLine = (line) => {
      const raw = String(line || '').trim()
      if (!raw) return []

      if (/未找到/.test(raw)) {
        const m = raw.match(/^(.+?：)(未找到.*)$/)
        if (m) {
          return [
            { text: m[1], cls: 'hint-label' },
            { text: m[2], cls: 'hint-warn' }
          ]
        }
        return [{ text: raw, cls: 'hint-warn' }]
      }

      // 投产计划：… / 瓶颈明细「…」：… / 到料计划 · 第一个月：…
      const labelRe = /^(.+?：)/
      const labelMatch = raw.match(labelRe)
      const tokens = []
      let rest = raw
      if (labelMatch) {
        tokens.push({ text: labelMatch[1], cls: 'hint-label' })
        rest = raw.slice(labelMatch[1].length)
      }

      const syncIdx = rest.search(/（同步至投产/)
      let main = rest
      let syncTail = ''
      if (syncIdx >= 0) {
        main = rest.slice(0, syncIdx)
        syncTail = rest.slice(syncIdx)
      }

      const splitRe = /^([^｜（→]+)(｜变更列\s*[A-Za-z]{1,3}~[A-Za-z]{1,3})?(（原?\s*[^）]*）)?(\s*→\s*|，将拆成\s*|，已拆成\s+)?(.*)$/
      const m = main.match(splitRe)
      if (m) {
        if (m[1]) tokens.push({ text: m[1], cls: 'hint-month' })
        if (m[2]) tokens.push({ text: m[2], cls: 'hint-changed-cols' })
        if (m[3]) tokens.push({ text: m[3], cls: 'hint-col' })
        if (m[4]) tokens.push({ text: m[4], cls: 'hint-action' })
        if (m[5]) tokens.push({ text: m[5], cls: 'hint-weeks' })
      } else {
        tokens.push({ text: main, cls: '' })
      }
      if (syncTail) tokens.push({ text: syncTail, cls: 'hint-sync' })
      return tokens.length ? tokens : [{ text: raw, cls: '' }]
    }

    /** 解析 hint 行 → { label, month, col, newCols, weeks[], sync } */
    const parseSplitMonthHintLine = (line) => {
      const raw = String(line || '').trim()
      if (!raw) return null
      const colon = raw.indexOf('：')
      if (colon < 0) {
        return { label: raw, month: '', col: '', newCols: '', weeks: [], sync: '', warn: /未找到/.test(raw) }
      }
      const label = raw.slice(0, colon).replace(/：$/, '').trim()
      let rest = raw.slice(colon + 1).trim()
      const syncIdx = rest.search(/（同步至投产/)
      let sync = ''
      if (syncIdx >= 0) {
        sync = rest.slice(syncIdx)
        rest = rest.slice(0, syncIdx).trim()
      }
      if (/未找到/.test(rest)) {
        return { label, month: rest, col: '', newCols: '', weeks: [], sync, warn: true }
      }
      const parts = rest.split(/\s*→\s*/)
      const left = (parts[0] || '').trim()
      const weeksPart = (parts[1] || '').trim()
      // Dec-26｜变更列 AF~AI（原 AF） 或 旧格式 Dec-26（原 AF 列）
      let month = left
      let col = ''
      let newCols = ''
      const changedMatch = left.match(/^(.*?)｜变更列\s*([A-Z]{1,3}~[A-Z]{1,3})\s*（原\s*([A-Z]{1,3})\s*）\s*$/i)
      if (changedMatch) {
        month = changedMatch[1].trim()
        newCols = changedMatch[2].toUpperCase()
        col = changedMatch[3].toUpperCase()
      } else {
        const colMatch = left.match(/（原\s*([^）]+?)\s*列）/)
          || left.match(/（([^）]+?)列）/)
        month = left.replace(/｜变更列[^（]*（原[^）]+）/, '')
          .replace(/（原\s*[^）]+?\s*列）/, '')
          .replace(/（[^）]+?列）/, '')
          .trim()
        col = colMatch ? String(colMatch[1]).trim() : ''
      }
      const weeks = weeksPart
        ? weeksPart.split(/[、,，]/).map((s) => s.trim()).filter(Boolean)
        : []
      return { label, month, col, newCols, weeks, sync, warn: false }
    }

    /** 拆月成功弹窗：卡片化展示，重点标记变更列 */
    const buildSplitMonthSuccessMessage = (data, elapsedText) => {
      const hint = String((data && (data.hint || data.summary)) || '')
      const rows = hint
        .split('\n')
        .map((l) => parseSplitMonthHintLine(l))
        .filter(Boolean)

      const cardNodes = rows.map((row) => {
        const body = [h('div', { class: 'sm-success-card-title' }, row.label)]
        const metaChildren = []
        if (row.month) {
          metaChildren.push(h('span', { class: row.warn ? 'sm-success-month warn' : 'sm-success-month' }, row.month))
        }
        if (row.newCols) {
          metaChildren.push(h('span', { class: 'sm-success-changed-cols' }, `变更列 ${row.newCols}`))
        }
        if (row.col) {
          metaChildren.push(h('span', { class: 'sm-success-col' }, `原 ${row.col}`))
        }
        if (metaChildren.length) {
          body.push(h('div', { class: 'sm-success-card-meta' }, metaChildren))
        }
        if (row.weeks.length) {
          body.push(h(
            'div',
            { class: 'sm-success-weeks' },
            row.weeks.map((w) => h('span', { class: 'sm-success-week-chip' }, w))
          ))
        }
        if (row.sync) {
          body.push(h('div', { class: 'sm-success-sync' }, row.sync))
        }
        return h('div', { class: 'sm-success-card' }, body)
      })

      return h('div', { class: 'sm-success-body' }, [
        h('p', { class: 'sm-success-lead' }, '拆月成周已完成'),
        h('p', { class: 'sm-success-note' },
          '变更列已在 Excel 中以琥珀表头标出；数值按月/4，公式按周列递推。'),
        cardNodes.length
          ? h('div', { class: 'sm-success-cards' }, cardNodes)
          : h('div', { class: 'sm-success-empty' }, '无明细'),
        h('div', { class: 'sm-success-footer' }, [
          h('div', { class: 'sm-success-footer-row' }, [
            h('span', { class: 'k' }, '处理时间'),
            h('span', { class: 'v' }, (data && data.integrate_time) || '—')
          ]),
          h('div', { class: 'sm-success-footer-row' }, [
            h('span', { class: 'k' }, '耗时'),
            h('span', { class: 'v' }, elapsedText || '—')
          ]),
          h('div', { class: 'sm-success-footer-row' }, [
            h('span', { class: 'k' }, '输出文件'),
            h('span', { class: 'v file' }, (data && data.file_name) || '—')
          ])
        ])
      ])
    }

    const integrateSteps = [
      { key: 'upload', label: '上传文件' },
      { key: 'resolve', label: '解析与校验' },
      { key: 'cache', label: '构建中间层' },
      { key: 'model', label: '按机型生成' },
      { key: 'finish', label: '落盘与下载' }
    ]

    const showProgressSteps = computed(() => {
      const splitBusy = processingMode.value === 'split' || processingMode.value === 'split-preview'
      return (!splitBusy && isProcessing.value)
        || progressState.value === 'success'
        || progressState.value === 'error'
    })

    const splitButtonText = computed(() => {
      if (isProcessing.value && processingMode.value === 'split-preview') return '识别第一个月…'
      if (isProcessing.value && processingMode.value === 'split') return '拆月成周处理中…'
      return '拆月成周'
    })

    /** 页面可不登录进入；静默判断是否 admin 再显示拆月按钮 */
    const canShowSplitMonth = ref(false)

    const refreshSplitMonthVisibility = async () => {
      try {
        canShowSplitMonth.value = await peekIsFileVaultAdmin()
      } catch {
        canShowSplitMonth.value = String(getUsername() || '').trim().toLowerCase() === 'admin'
      }
    }

    const outputSheets = computed(() => {
      const sheets = lastResult.value && lastResult.value.output_sheets
      return Array.isArray(sheets) ? sheets : []
    })

    const skipLogLines = computed(() => {
      const log = lastResult.value && lastResult.value.skip_log
      if (!log) return []
      if (Array.isArray(log)) return log.filter(Boolean)
      return String(log).split(/\r?\n/).filter(Boolean)
    })

    const lastResultModeLabel = computed(() => {
      const cat = lastResult.value && lastResult.value.file_category
      return bottleneckIntegrateModeLabel(cat)
    })

    const modeLabel = (category) => bottleneckIntegrateModeLabel(category)

    const modeTagType = (category) => {
      if (category === 'bottleneck_integrate_value') return 'success'
      if (category === 'bottleneck_integrate_formula_unmerge') return 'info'
      if (category === 'split_month_week' || category === 'bottleneck_split_month_week') return 'warning'
      return 'primary'
    }

    const integrateModeTitle = (mode) => {
      if (mode === 'value') return '数值版'
      if (mode === 'formula-unmerge') return '不合并单元格公式版'
      return '公式版'
    }

    const formatFoundMonth = (row, key) => {
      if (!row) return '—'
      const month = row[`${key}_first_month`]
      const col = row[`${key}_col`]
      const weeks = Array.isArray(row[`${key}_week_headers`]) ? row[`${key}_week_headers`] : []
      if (!month) return '未找到'
      let loc = month
      if (col) {
        const s = String(col).toUpperCase()
        let n = 0
        for (let i = 0; i < s.length; i++) n = n * 26 + (s.charCodeAt(i) - 64)
        n = Math.max(1, n + 3)
        let end = ''
        let x = n
        while (x > 0) {
          const r = (x - 1) % 26
          end = String.fromCharCode(65 + r) + end
          x = Math.floor((x - 1) / 26)
        }
        loc = `${month}｜变更列 ${s}~${end}（原 ${s}）`
      }
      return weeks.length ? `${loc} → ${weeks.join('、')}` : loc
    }

    const hasSplitMonthTarget = (data) => {
      if (!data) return false
      if (data.plan_first_month || data.arrive_first_month) return true
      const count = Number(data.output_sheet_count || 0)
      for (let i = 0; i < count; i++) {
        if (data[`output_${i}_first_month`]) return true
      }
      return false
    }

    /** 拆月核对弹窗：逐条分行展示，避免长文本挤在一起 */
    const buildSplitMonthPreviewMessage = (hint) => {
      const lines = String(hint || '')
        .split('\n')
        .map((line) => line.trim())
        .filter(Boolean)
      const renderLine = (line) => {
        const syncIdx = line.indexOf('（同步至投产')
        if (syncIdx >= 0) {
          return h('div', { class: 'split-month-preview-line' }, [
            h('span', null, line.slice(0, syncIdx)),
            h('span', { class: 'split-month-preview-sync' }, line.slice(syncIdx))
          ])
        }
        return h('div', { class: 'split-month-preview-line' }, line)
      }
      return h('div', { class: 'split-month-preview-body' }, [
        h('p', { class: 'split-month-preview-lead' }, '请核对将要拆的月份（月列 → 四周）：'),
        h('div', { class: 'split-month-preview-lines' }, lines.map(renderLine)),
        h('p', { class: 'split-month-preview-foot' },
          '确认后：月列展开为四周（右侧列右移）；数值按月/4，本表相对列公式按周递推。')
      ])
    }

    const formatElapsed = (ms) => {
      const n = Number(ms)
      if (!Number.isFinite(n) || n < 0) return ''
      if (n < 1000) return `${Math.round(n)} 毫秒`
      const sec = n / 1000
      if (sec < 60) return `${sec.toFixed(1)} 秒`
      const min = Math.floor(sec / 60)
      const rem = Math.round(sec % 60)
      return rem > 0 ? `${min} 分 ${rem} 秒` : `${min} 分`
    }

    const buildIntegrateSuccessMessage = (modeTitle, models, materials, fileName, elapsedText, integrateTime) => [
      `${modeTitle}集成已完成。`,
      '',
      `机种数：${models}`,
      `料号块数：${materials}`,
      `集成时间：${integrateTime || '—'}`,
      `集成耗时：${elapsedText}`,
      `输出文件：${fileName}`
    ].join('\n')

    const formatIntegrateTime = (value) => {
      if (value == null || value === '') return '—'
      if (Array.isArray(value) && value.length >= 3) {
        const pad = (n) => String(Number(n) || 0).padStart(2, '0')
        const [y, m, d, h = 0, mi = 0, s = 0] = value
        return `${y}-${pad(m)}-${pad(d)} ${pad(h)}:${pad(mi)}:${pad(Math.floor(Number(s) || 0))}`
      }
      if (typeof value === 'string') {
        return value.replace('T', ' ').replace(/\.\d+$/, '').slice(0, 19) || '—'
      }
      if (typeof value === 'number' && Number.isFinite(value)) {
        const d = new Date(value)
        if (!Number.isNaN(d.getTime())) {
          const pad = (n) => String(n).padStart(2, '0')
          return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
        }
      }
      return String(value)
    }

    const sortByIntegrateTime = (a, b) => {
      const ta = Date.parse(String(a?.integrate_time || formatIntegrateTime(a?.upload_time ?? a?.uploadTime) || '').replace(' ', 'T')) || 0
      const tb = Date.parse(String(b?.integrate_time || formatIntegrateTime(b?.upload_time ?? b?.uploadTime) || '').replace(' ', 'T')) || 0
      return ta - tb
    }

    const processingElapsedText = computed(() => {
      if (!isProcessing.value || !processingStartedAt.value) return '0 秒'
      return formatElapsed(Math.max(0, processingNow.value - processingStartedAt.value)) || '0 秒'
    })

    const startProcessingTimer = () => {
      processingStartedAt.value = Date.now()
      processingNow.value = processingStartedAt.value
      if (processingTimer.value) {
        clearInterval(processingTimer.value)
      }
      processingTimer.value = setInterval(() => {
        processingNow.value = Date.now()
      }, 1000)
    }

    const stopProcessingTimer = () => {
      if (processingTimer.value) {
        clearInterval(processingTimer.value)
        processingTimer.value = null
      }
      processingStartedAt.value = 0
      processingNow.value = 0
    }

    /** 清空上次结果与进度展示（重选文件 / 再次执行前调用） */
    const resetPageState = () => {
      lastResult.value = null
      progressState.value = 'idle'
      progressActive.value = 0
      progressDoneCount.value = 0
      progressFailIndex.value = -1
      progressPollFailCount.value = 0
      progressStatusText.value = ''
      stopProgressPolling()
      stopProcessingTimer()
    }

    const resetProgress = () => {
      progressState.value = 'running'
      progressActive.value = 0
      progressDoneCount.value = 0
      progressFailIndex.value = -1
      progressPollFailCount.value = 0
      progressStatusText.value = '已上传，准备解析…'
    }

    const advanceProgress = (stepIndex, text) => {
      progressActive.value = Math.max(0, Math.min(stepIndex, integrateSteps.length))
      progressDoneCount.value = Math.max(progressDoneCount.value, Math.min(stepIndex, integrateSteps.length))
      if (text) progressStatusText.value = text
    }

    const newProgressJobId = () => {
      if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
        return crypto.randomUUID()
      }
      return `${Date.now()}-${Math.random().toString(16).slice(2)}`
    }

    const applyProgressSnapshot = (data) => {
      if (!data || !isProcessing.value) return
      if (data.job_id && progressJobId.value && data.job_id !== progressJobId.value) return
      // 忽略空闲快照（避免读到上一轮残留或 reset 间隙的 step_index=0）
      if (!data.running && !data.finished) return

      const step = Number(data.step_index)
      const text = typeof data.status_text === 'string' ? data.status_text : ''

      if (data.finished && data.success) {
        advanceProgress(integrateSteps.length, text || undefined)
        return
      }
      if (data.finished && !data.success) {
        const failAt = Number.isFinite(step) && step > 0
          ? Math.min(step, integrateSteps.length - 1)
          : progressActive.value || 1
        markProgressFailedAt(failAt, text || '执行失败')
        // 后端线程已结束但 HTTP 可能仍挂起：立刻结束前端「处理中」态
        stopProgressPolling()
        stopProcessingTimer()
        isProcessing.value = false
        processingMode.value = ''
        return
      }
      if (data.running && Number.isFinite(step) && step > 0) {
        // 后端 step_index 1–4 与前端步骤 1–4 对齐；上传步骤 0 由本地 advance 维护
        const active = Math.max(progressActive.value, Math.min(step, integrateSteps.length - 1))
        advanceProgress(active, text || undefined)
      } else if (text) {
        progressStatusText.value = text
      }
    }

    const pollIntegrateProgress = async () => {
      try {
        const res = await getBottleneckIntegrateProgress(progressJobId.value)
        if (res && res.code === 200 && res.data) {
          progressPollFailCount.value = 0
          applyProgressSnapshot(res.data)
        }
      } catch (e) {
        progressPollFailCount.value += 1
        if (progressPollFailCount.value === 1 || progressPollFailCount.value % 10 === 0) {
          console.warn('[瓶颈集成] 进度轮询失败', progressPollFailCount.value, e?.message || e)
        }
      }
    }

    const startProgressPolling = () => {
      if (progressPollTimer.value) {
        clearInterval(progressPollTimer.value)
      }
      void pollIntegrateProgress()
      progressPollTimer.value = setInterval(() => {
        void pollIntegrateProgress()
      }, 800)
    }

    const stopProgressPolling = () => {
      if (progressPollTimer.value) {
        clearInterval(progressPollTimer.value)
        progressPollTimer.value = null
      }
    }

    const finishProgress = (ok, text) => {
      progressState.value = ok ? 'success' : 'error'
      if (ok) {
        progressActive.value = integrateSteps.length
        progressDoneCount.value = integrateSteps.length
      }
      if (text) progressStatusText.value = text
    }

    const markProgressFailedAt = (stepIndex, text) => {
      progressState.value = 'error'
      progressFailIndex.value = stepIndex
      progressActive.value = stepIndex
      progressDoneCount.value = Math.max(0, Math.min(stepIndex, integrateSteps.length - 1))
      if (text) progressStatusText.value = text
    }

    const progressStepStatus = (idx) => {
      if (progressState.value === 'error' && idx === progressFailIndex.value) return 'error'
      if (idx < progressActive.value) return 'success'
      if (idx === progressActive.value && isProcessing.value) return 'process'
      if (progressState.value === 'success' && idx < integrateSteps.length) return 'success'
      return 'wait'
    }

    const handleFileChange = (file) => {
      if (!file.raw) return
      if (isProcessing.value) return
      resetPageState()
      selectedFile.value = file.raw
      selectedName.value = file.name || file.raw.name || ''
    }

    const handleFileExceed = (files) => {
      if (isProcessing.value) return
      uploadRef.value?.clearFiles()
      const raw = files[0]
      if (!raw) return
      resetPageState()
      uploadRef.value?.handleStart(raw)
      selectedFile.value = raw
      selectedName.value = raw.name || ''
    }

    const handleFileRemove = () => {
      if (isProcessing.value) return
      resetPageState()
      selectedFile.value = null
      selectedName.value = ''
    }

    const refreshHistory = async () => {
      historyLoading.value = true
      try {
        const res = await listBottleneckIntegrateFiles()
        if (res && res.code === 200) {
          historyList.value = Array.isArray(res.data) ? res.data : []
        } else {
          ElMessage.error((res && res.message) || '加载历史记录失败')
        }
      } catch (e) {
        console.error(e)
        ElMessage.error('加载历史记录失败：' + (e.response?.data?.message || e.message || '网络错误'))
      } finally {
        historyLoading.value = false
      }
    }

    const handleClearHistory = async () => {
      if (!historyList.value.length) return
      try {
        await ElMessageBox.confirm(
          '将删除全部公式版、不合并公式、数值版与拆月成周历史文件（数据库记录），并清空服务端集成诊断日志。此操作不可恢复，是否继续？',
          '清空历史',
          { type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      clearHistoryLoading.value = true
      try {
        const res = await clearBottleneckIntegrateHistory()
        if (res && res.code === 200) {
          historyList.value = []
          lastResult.value = null
          ElMessage.success(res.message || '历史记录已清空')
        } else {
          ElMessage.error((res && res.message) || '清空失败')
        }
      } catch (e) {
        console.error(e)
        ElMessage.error('清空失败：' + (e.response?.data?.message || e.message || '网络错误'))
      } finally {
        clearHistoryLoading.value = false
      }
    }

    onMounted(() => {
      refreshHistory()
      refreshSplitMonthVisibility()
    })

    onBeforeUnmount(() => {
      stopProcessingTimer()
      stopProgressPolling()
      stopSplitMonthConfirmCountdown()
    })

    const downloadResultFile = async (result) => {
      if (!result?.file_id) {
        ElMessage.warning('没有可下载的文件')
        return false
      }
      try {
        await downloadBottleneckFile(result.file_id, result.file_name)
        return true
      } catch (e) {
        console.error(e)
        ElMessage.error('下载失败：' + (e.message || '未知错误'))
        return false
      }
    }

    const formatIntegrateError = (err) => {
      const status = err?.response?.status
      if (status === 504) {
        return '网关超时（504）。含文件的集成/上传接口 Nginx 应为 600s，普通接口 180s；请确认已重载 Nginx'
      }
      if (err?.code === 'ECONNABORTED' || /timeout/i.test(String(err?.message || ''))) {
        return '请求超时。集成耗时超过前端等待上限（10 分钟），请检查后端日志或稍后重试'
      }
      const bodyMsg = err?.response?.data?.message
      if (bodyMsg) return bodyMsg
      return err?.message || '未知错误'
    }

    const isDisconnectError = (err) => {
      if (err?.response) return false
      const msg = String(err?.message || '')
      return err?.code === 'ERR_NETWORK' || err?.code === 'ECONNABORTED' || msg === 'Network Error' || /timeout/i.test(msg)
    }

    const findHistorySince = async (startedAt, mode) => {
      const wantFormula = mode !== 'value'
      const hist = await listBottleneckIntegrateFiles()
      const rows = Array.isArray(hist?.data) ? hist.data : []
      return rows.find((row) => {
        const cat = row.file_category || row.fileCategory || row.category
        const isFormula = cat === 'bottleneck_integrate_formula'
          || cat === 'bottleneck_integrate_formula_unmerge'
        const isValue = cat === 'bottleneck_integrate_value'
        if (wantFormula ? !isFormula : !isValue) return false
        if (mode === 'formula-unmerge' && cat !== 'bottleneck_integrate_formula_unmerge') return false
        if (mode === 'formula' && cat !== 'bottleneck_integrate_formula') return false
        const ts = Date.parse(String(row.integrate_time || formatIntegrateTime(row.upload_time ?? row.uploadTime) || '').replace(' ', 'T'))
        return Number.isFinite(ts) && ts >= startedAt - 8000
      }) || null
    }

    /** 页面断线时后端往往还在跑：跟进度直到结束，再从历史找回结果 */
    const recoverFinishedIntegrate = async (startedAt, mode) => {
      const deadline = startedAt + 600000
      while (Date.now() < deadline) {
        try {
          const hit = await findHistorySince(startedAt, mode)
          if (hit) {
            return { code: 200, data: hit }
          }
          const prog = await getBottleneckIntegrateProgress()
          const data = prog && prog.data
          if (data && data.finished && data.success === false) {
            return null
          }
        } catch (e) {
          console.warn('[瓶颈集成] 断线后回查失败', e?.message || e)
        }
        await new Promise((resolve) => setTimeout(resolve, 2000))
      }
      try {
        const hit = await findHistorySince(startedAt, mode)
        return hit ? { code: 200, data: hit } : null
      } catch (e) {
        return null
      }
    }

    const handleDownloadTemplate = async () => {
      try {
        await downloadBottleneckTemplate()
        ElMessage.success('填写模板已开始下载')
      } catch (e) {
        console.error(e)
        ElMessage.error('下载模板失败：' + (e.message || '未知错误'))
      }
    }

    const handleIntegrate = async (mode) => {
      if (!selectedFile.value) {
        ElMessage.warning('请先选择 Excel 文件')
        return
      }

      isProcessing.value = true
      processingMode.value = mode === 'value'
        ? 'integrate-preview-value'
        : (mode === 'formula-unmerge' ? 'integrate-preview-formula-unmerge' : 'integrate-preview-formula')
      let preview = null
      try {
        preview = await previewBottleneckModels(selectedFile.value)
      } catch (e) {
        console.error(e)
        ElMessage.error('识别可集成机种失败：' + formatIntegrateError(e))
        isProcessing.value = false
        processingMode.value = ''
        return
      }
      isProcessing.value = false
      processingMode.value = ''

      if (!preview || preview.code !== 200 || !preview.data) {
        ElMessage.error((preview && preview.message) || '识别可集成机种失败')
        return
      }

      const candidates = Array.isArray(preview.data.model_candidates)
        ? preview.data.model_candidates
        : []
      if (!candidates.length) {
        ElMessage.warning(preview.data.hint || '未识别到可集成机种，请核对投产计划与 BOM')
        return
      }

      pendingIntegrateMode.value = mode
      integrateModelDialogTitle.value = `选择要生成的机种（${integrateModeTitle(mode)}）`
      integrateModelHint.value = preview.data.hint || ''
      integrateModelCandidates.value = candidates
      integrateSelectedModels.value = candidates
        .filter(c => c && c.defaultChecked !== false)
        .map(c => c.name)
        .filter(Boolean)
      if (!integrateSelectedModels.value.length) {
        integrateSelectedModels.value = candidates.map(c => c && c.name).filter(Boolean)
      }
      integrateModelDialogVisible.value = true
    }

    const runIntegrate = async (mode, selectedModels) => {
      resetPageState()
      progressJobId.value = newProgressJobId()
      isProcessing.value = true
      processingMode.value = mode
      startProcessingTimer()
      resetProgress()
      advanceProgress(0, '正在上传文件…')
      startProgressPolling()
      const startedAt = processingStartedAt.value
      let res = null
      let reqErr = null
      try {
        advanceProgress(0, '文件已提交，等待后端接收…')
        const integrateFn = mode === 'value'
          ? integrateBottleneckValue
          : (mode === 'formula-unmerge' ? integrateBottleneckFormulaUnmerge : integrateBottleneckFormula)
        res = await integrateFn(selectedFile.value, selectedModels || [], progressJobId.value)
      } catch (e) {
        reqErr = e
      } finally {
        stopProgressPolling()
        stopProcessingTimer()
        isProcessing.value = false
        processingMode.value = ''
      }

      if (reqErr) {
        console.error(reqErr)
        if (isDisconnectError(reqErr)) {
          isProcessing.value = true
          progressState.value = 'running'
          progressStatusText.value = '页面连接已断开，正在确认后端任务…'
          startProgressPolling()
          const recovered = await recoverFinishedIntegrate(startedAt, mode)
          stopProgressPolling()
          isProcessing.value = false
          if (recovered && recovered.data) {
            res = recovered
          }
        }
        if (!res) {
          const msg = formatIntegrateError(reqErr)
          markProgressFailedAt(progressActive.value || 1, '执行失败：' + msg)
          ElMessage.error(integrateModeTitle(mode) + '集成失败：' + msg)
          return
        }
      }

      if (res && res.code === 200 && res.data) {
        const serverElapsed = res.data.elapsed_text || formatElapsed(res.data.elapsed_ms)
        const clientElapsed = formatElapsed(Math.max(0, Date.now() - startedAt))
        const elapsedText = serverElapsed || clientElapsed || '—'
        lastResult.value = {
          ...res.data,
          elapsed_text: elapsedText,
          elapsed_ms: res.data.elapsed_ms ?? Math.max(0, Date.now() - startedAt)
        }
        finishProgress(true, '已完成，集成耗时：' + elapsedText)
        const modeTitle = integrateModeTitle(mode)
        const models = res.data.models_done ?? '—'
        const materials = res.data.materials_integrated ?? '—'
        const fileName = res.data.file_name || '—'
        const integrateTime = res.data.integrate_time || formatIntegrateTime(new Date().toISOString())
        await ElMessageBox.alert(
          buildIntegrateSuccessMessage(modeTitle, models, materials, fileName, elapsedText, integrateTime),
          '集成成功',
          {
            type: 'success',
            confirmButtonText: '确定',
            customClass: 'bottleneck-integrate-success-msg'
          }
        )
        await refreshHistory()
        const downloaded = await downloadResultFile(res.data)
        if (downloaded) {
          ElMessage.success('结果文件已开始下载')
        }
      } else {
        markProgressFailedAt(progressActive.value || 1, (res && res.message) || '集成失败')
        ElMessage.error((res && res.message) || '集成失败')
      }
    }

    const confirmIntegrateModels = async () => {
      const mode = pendingIntegrateMode.value
      const selected = [...(integrateSelectedModels.value || [])]
        .map(m => (m == null ? '' : String(m).trim()))
        .filter(Boolean)
      integrateModelDialogVisible.value = false
      if (!mode || !selected.length) {
        ElMessage.warning('请至少勾选一个机种')
        return
      }
      await runIntegrate(mode, selected)
    }

    const clearIntegrateModelDialogState = () => {
      integrateModelHint.value = ''
      integrateModelCandidates.value = []
      integrateSelectedModels.value = []
      pendingIntegrateMode.value = ''
      integrateModelDialogTitle.value = ''
    }

    const handleSplitMonth = async () => {
      if (!canShowSplitMonth.value) {
        ElMessage.warning('仅 admin 可使用拆月成周')
        return
      }
      if (!selectedFile.value) {
        ElMessage.warning('请先选择 Excel 文件')
        return
      }

      isProcessing.value = true
      processingMode.value = 'split-preview'
      let preview = null
      try {
        preview = await previewSplitFirstMonth(selectedFile.value)
      } catch (e) {
        console.error(e)
        ElMessage.error('识别第一个月失败：' + formatIntegrateError(e))
        isProcessing.value = false
        processingMode.value = ''
        return
      }
      isProcessing.value = false
      processingMode.value = ''

      if (!preview || preview.code !== 200 || !preview.data) {
        ElMessage.error((preview && preview.message) || '识别第一个月失败')
        return
      }
      if (!hasSplitMonthTarget(preview.data)) {
        ElMessage.warning(preview.data.hint || '未找到投产计划 / 到料计划 / 瓶颈汇总明细的第一个月表头，请核对文件')
        return
      }

      const candidates = Array.isArray(preview.data.output_sheet_candidates)
        ? preview.data.output_sheet_candidates
        : []
      if (candidates.length) {
        splitMonthHintText.value = preview.data.hint || preview.data.summary || ''
        splitMonthCandidates.value = candidates
        const defaultNames = candidates
          .filter(c => c && c.defaultChecked)
          .map(c => c.name)
          .filter(Boolean)
        splitMonthSelectedOutputSheets.value = defaultNames.length
          ? defaultNames
          : candidates.map(c => c && c.name).filter(Boolean)
        splitMonthDialogVisible.value = true
        return
      }

      try {
        await confirmSplitMonthMessageBox(preview.data.hint)
      } catch {
        return
      }

      await doSplitMonth([])
    }

    /** 无候选表时的 MessageBox：20s 无操作自动确认 */
    const confirmSplitMonthMessageBox = async (hint) => {
      let remaining = SPLIT_CONFIRM_IDLE_SEC
      let timer = null
      const clearTimer = () => {
        if (timer != null) {
          clearInterval(timer)
          timer = null
        }
      }
      const label = () => (remaining > 0 ? `确认拆分（${remaining}s）` : '确认拆分')
      const setBtnText = (text) => {
        const btn = document.querySelector(
          '.bottleneck-split-month-preview-msg .el-message-box__btns .el-button--primary'
        )
        if (!btn) return
        const span = btn.querySelector('span') || btn
        span.textContent = text
      }

      const boxPromise = ElMessageBox.confirm(
        buildSplitMonthPreviewMessage(hint),
        '核对拆月',
        {
          type: 'warning',
          confirmButtonText: label(),
          cancelButtonText: '取消',
          customClass: 'bottleneck-split-month-preview-msg',
          distinguishCancelAndClose: true,
          closeOnClickModal: false,
          beforeClose: (action, instance, done) => {
            clearTimer()
            done()
          }
        }
      )

      window.setTimeout(() => {
        setBtnText(label())
        timer = window.setInterval(() => {
          remaining -= 1
          if (remaining > 0) {
            setBtnText(label())
            return
          }
          clearTimer()
          setBtnText('确认拆分')
          const btn = document.querySelector(
            '.bottleneck-split-month-preview-msg .el-message-box__btns .el-button--primary'
          )
          if (btn) btn.click()
        }, 1000)
      }, 0)

      try {
        await boxPromise
      } catch (e) {
        clearTimer()
        throw e
      }
      clearTimer()
    }

    const doSplitMonth = async (selectedSheets) => {
      resetPageState()
      isProcessing.value = true
      processingMode.value = 'split'
      startProcessingTimer()
      const startedAt = processingStartedAt.value
      let res = null
      let reqErr = null
      try {
        res = await splitBottleneckFirstMonthToWeek(selectedFile.value, selectedSheets || [])
      } catch (e) {
        reqErr = e
      } finally {
        stopProcessingTimer()
        isProcessing.value = false
        processingMode.value = ''
      }

      if (reqErr) {
        console.error(reqErr)
        ElMessage.error('拆月成周失败：' + formatIntegrateError(reqErr))
        return
      }

      if (res && res.code === 200 && res.data) {
        const elapsedText = res.data.elapsed_text || formatElapsed(res.data.elapsed_ms)
          || formatElapsed(Math.max(0, Date.now() - startedAt)) || '—'
        lastResult.value = {
          ...res.data,
          elapsed_text: elapsedText,
          elapsed_ms: res.data.elapsed_ms ?? Math.max(0, Date.now() - startedAt)
        }
        await ElMessageBox.alert(
          buildSplitMonthSuccessMessage(res.data, elapsedText),
          '拆月成周成功',
          {
            type: 'success',
            confirmButtonText: '确定',
            customClass: 'bottleneck-split-month-success-msg',
            dangerouslyUseHTMLString: false
          }
        )
        await refreshHistory()
        const downloaded = await downloadResultFile(res.data)
        if (downloaded) {
          ElMessage.success('结果文件已开始下载')
        }
      } else {
        ElMessage.error((res && res.message) || '拆月成周失败')
      }
    }

    const confirmSplitMonth = async () => {
      if (!splitMonthDialogVisible.value) return
      if (splitMonthCandidates.value.length > 0 && !splitMonthSelectedOutputSheets.value.length) {
        ElMessage.warning('请至少勾选一张瓶颈明细生成表')
        bumpSplitMonthConfirmIdle()
        return
      }
      stopSplitMonthConfirmCountdown()
      const selected = [...(splitMonthSelectedOutputSheets.value || [])]
      splitMonthDialogVisible.value = false
      await doSplitMonth(selected)
    }

    const cancelSplitMonthDialog = () => {
      stopSplitMonthConfirmCountdown()
      splitMonthDialogVisible.value = false
    }

    const clearSplitMonthDialogState = () => {
      stopSplitMonthConfirmCountdown()
      splitMonthHintText.value = ''
      splitMonthCandidates.value = []
      splitMonthSelectedOutputSheets.value = []
    }

    const handleDownloadLast = async () => {
      const ok = await downloadResultFile(lastResult.value)
      if (ok) {
        ElMessage.success('已开始下载')
      }
    }

    const handleDownloadRow = async (row) => {
      if (!row?.id) return
      try {
        await downloadBottleneckFile(row.id, row.file_name)
        ElMessage.success('已开始下载')
      } catch (e) {
        console.error(e)
        ElMessage.error('下载失败：' + (e.message || '未知错误'))
      }
    }

    return {
      uploadRef,
      selectedFile,
      selectedName,
      isProcessing,
      processingMode,
      integrateSteps,
      showProgressSteps,
      splitButtonText,
      progressState,
      progressActive,
      progressDoneCount,
      progressStatusText,
      progressStepStatus,
      lastResult,
      lastResultModeLabel,
      modeLabel,
      modeTagType,
      historyList,
      historyLoading,
      clearHistoryLoading,
      processingElapsedText,
      outputSheets,
      skipLogLines,
      guideVisible,
      guideSection,
      openGuide,
      splitMonthDialogVisible,
      splitMonthHintText,
      splitMonthCandidates,
      splitMonthSelectedOutputSheets,
      splitMonthConfirmCountdown,
      splitMonthConfirmButtonText,
      bumpSplitMonthConfirmIdle,
      cancelSplitMonthDialog,
      integrateModelDialogVisible,
      integrateModelDialogTitle,
      integrateModelHint,
      integrateModelCandidates,
      integrateSelectedModels,
      splitMonthHintLines,
      tokenizeSplitMonthHintLine,
      canShowSplitMonth,
      handleFileChange,
      handleFileExceed,
      handleFileRemove,
      handleDownloadTemplate,
      handleIntegrate,
      confirmIntegrateModels,
      clearIntegrateModelDialogState,
      handleSplitMonth,
      confirmSplitMonth,
      clearSplitMonthDialogState,
      refreshHistory,
      handleClearHistory,
      handleDownloadLast,
      handleDownloadRow,
      formatIntegrateTime,
      formatElapsed,
      formatFoundMonth,
      sortByIntegrateTime
    }
  }
}
</script>

<style scoped>
.bottleneck-container {
  width: 100%;
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f4f8 0%, #f5f5f5 40%);
  padding: 24px 16px 48px;
  box-sizing: border-box;
}

.bottleneck-inner {
  max-width: 920px;
  margin: 0 auto;
}

.page-header {
  margin-bottom: 20px;
}

.page-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.page-title {
  margin: 0;
  font-size: 1.5rem;
  font-weight: 700;
  color: #111827;
}

.bn-header-guide-btn {
  flex-shrink: 0;
  height: 28px;
  padding: 0 12px;
  border: 1px solid #a67c52;
  border-radius: 8px;
  background: linear-gradient(180deg, #c9a87c 0%, #b8956a 100%);
  color: #fff;
  font-size: 12px;
  font-weight: 650;
  letter-spacing: 0.02em;
  cursor: pointer;
  box-shadow: 0 1px 2px rgba(140, 100, 50, 0.25);
  white-space: nowrap;
}

.bn-header-guide-btn:hover {
  background: linear-gradient(180deg, #d4b48a 0%, #c9a87c 100%);
  color: #fff;
}

.history-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.upload-card,
.result-card,
.history-card {
  margin-bottom: 16px;
  border-radius: 10px;
}

.selected-file-row {
  margin-top: 12px;
  padding: 10px 12px;
  background: #ecfdf5;
  border: 1px solid #a7f3d0;
  border-radius: 6px;
  font-size: 13px;
}

.selected-file-label {
  color: #047857;
  font-weight: 600;
}

.selected-file-name {
  color: #065f46;
  word-break: break-all;
}

.action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 16px;
}

.action-row-top {
  margin-top: 12px;
  margin-bottom: -4px;
}

.progress-hint {
  margin-top: 12px;
  font-size: 13px;
  color: #d97706;
}

.progress-steps-wrap {
  margin-top: 12px;
  padding: 10px 12px;
  border: 1px solid #dbeafe;
  background: #f8fbff;
  border-radius: 8px;
}

.progress-steps-title {
  margin-bottom: 10px;
  font-size: 13px;
  color: #1f2937;
  font-weight: 600;
}

.progress-state-running {
  color: #1d4ed8;
  margin-left: 6px;
}

.progress-state-success {
  color: #16a34a;
  margin-left: 6px;
}

.progress-state-error {
  color: #dc2626;
  margin-left: 6px;
}

.progress-current {
  margin-top: 8px;
  font-size: 12px;
  color: #475569;
}

.result-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.sheet-tag {
  margin: 0 6px 6px 0;
}

.skip-log-collapse {
  margin-top: 12px;
}

.skip-log-pre {
  margin: 0;
  padding: 8px;
  background: #f8fafc;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 240px;
  overflow: auto;
}
</style>

<style>
.bottleneck-integrate-success-msg .el-message-box__message {
  white-space: pre-line;
  line-height: 1.75;
  word-break: break-all;
}

.bottleneck-split-month-success-msg {
  width: 720px;
  max-width: 94vw;
}

.bottleneck-split-month-success-msg .el-message-box__header {
  padding-bottom: 6px;
}

.bottleneck-split-month-success-msg .el-message-box__title {
  font-size: 17px;
  font-weight: 600;
}

.bottleneck-split-month-success-msg .el-message-box__content {
  padding-top: 2px;
  padding-bottom: 12px;
}

.bottleneck-split-month-success-msg .el-message-box__message {
  width: 100%;
}

.bottleneck-split-month-success-msg .el-message-box__message p {
  margin: 0;
}

.bottleneck-split-month-success-msg .el-message-box__status {
  display: none;
}

.sm-success-body {
  text-align: left;
  color: #303133;
}

.sm-success-lead {
  margin: 0 0 6px !important;
  font-size: 15px;
  font-weight: 650;
  color: #067d3f;
  line-height: 1.5;
}

.sm-success-note {
  margin: 0 0 14px !important;
  font-size: 13px;
  color: #606266;
  line-height: 1.65;
}

.sm-success-cards {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: min(420px, 52vh);
  overflow-y: auto;
  padding-right: 2px;
}

.sm-success-card {
  padding: 12px 14px;
  background: linear-gradient(180deg, #f8fafc 0%, #f3f6fa 100%);
  border: 1px solid #e4e7ed;
  border-radius: 10px;
}

.sm-success-card-title {
  font-size: 13px;
  font-weight: 650;
  color: #1f2d3d;
  line-height: 1.45;
  word-break: break-word;
}

.sm-success-card-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

.sm-success-month {
  font-size: 14px;
  font-weight: 650;
  color: #2f54eb;
  letter-spacing: 0.02em;
}

.sm-success-month.warn {
  color: #c45656;
  font-weight: 600;
}

.sm-success-col {
  display: inline-flex;
  align-items: center;
  padding: 1px 8px;
  border-radius: 999px;
  background: #f0f2f5;
  color: #606266;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.6;
}

.sm-success-changed-cols {
  display: inline-flex;
  align-items: center;
  padding: 2px 10px;
  border-radius: 999px;
  background: #ffc107;
  color: #3d2900;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.55;
  box-shadow: 0 0 0 1px rgba(61, 41, 0, 0.12);
}

.sm-success-weeks {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-top: 10px;
}

.sm-success-week-chip {
  display: inline-flex;
  align-items: center;
  padding: 3px 9px;
  border-radius: 6px;
  background: #fff;
  border: 1px solid #d9e2ec;
  color: #334155;
  font-size: 12px;
  font-weight: 560;
  font-variant-numeric: tabular-nums;
  line-height: 1.4;
}

.sm-success-sync {
  margin-top: 8px;
  font-size: 12px;
  color: #d48806;
  font-weight: 600;
}

.sm-success-empty {
  padding: 16px;
  text-align: center;
  color: #909399;
  background: #f5f7fa;
  border-radius: 8px;
}

.sm-success-footer {
  margin-top: 14px;
  padding-top: 12px;
  border-top: 1px dashed #e4e7ed;
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.sm-success-footer-row {
  display: flex;
  gap: 12px;
  font-size: 13px;
  line-height: 1.5;
}

.sm-success-footer-row .k {
  flex: 0 0 64px;
  color: #909399;
}

.sm-success-footer-row .v {
  flex: 1;
  color: #303133;
  word-break: break-all;
}

.sm-success-footer-row .v.file {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  color: #1f2d3d;
}

.bottleneck-split-month-preview-msg {
  width: 680px;
  max-width: 92vw;
}

.bottleneck-split-month-preview-msg .el-message-box__header {
  padding-bottom: 8px;
}

.bottleneck-split-month-preview-msg .el-message-box__title {
  font-size: 17px;
  font-weight: 600;
}

.bottleneck-split-month-preview-msg .el-message-box__content {
  padding-top: 4px;
  padding-bottom: 16px;
}

.bottleneck-split-month-preview-msg .el-message-box__message {
  width: 100%;
}

.bottleneck-split-month-preview-msg .el-message-box__message p {
  margin: 0;
}

.split-month-preview-body {
  text-align: left;
}

.split-month-preview-lead {
  margin: 0 0 14px !important;
  font-size: 14px;
  font-weight: 600;
  color: #303133;
  line-height: 1.6;
}

.split-month-preview-lines {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 360px;
  overflow-y: auto;
  padding-right: 4px;
}

.split-month-preview-line {
  padding: 12px 14px;
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  font-size: 14px;
  line-height: 1.75;
  color: #303133;
  word-break: break-word;
}

.split-month-preview-sync {
  color: #e6a23c;
  font-weight: 600;
}

.split-month-preview-foot {
  margin: 14px 0 0 !important;
  font-size: 13px;
  color: #606266;
  line-height: 1.65;
}

.split-month-dialog-body {
  padding-top: 4px;
  padding-bottom: 12px;
}

.split-month-dialog-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  width: 100%;
}

.split-month-dialog-footer-btns {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.split-month-idle-hint {
  font-size: 13px;
  color: #b45309;
  white-space: nowrap;
}

.split-month-dialog-hint {
  margin-bottom: 12px;
}

.split-month-hint-lines {
  display: flex;
  flex-direction: column;
  gap: 10px;
  max-height: 320px;
  overflow-y: auto;
  padding-right: 4px;
}

.split-month-hint-line {
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid #e2e8f0;
  border-radius: 8px;
  font-size: 14px;
  line-height: 1.85;
  color: #334155;
  word-break: break-word;
}

.split-month-hint-line .hint-label {
  font-weight: 700;
  color: #1e293b;
  background: #e0e7ff;
  padding: 1px 6px;
  border-radius: 4px;
  margin-right: 2px;
}

.split-month-hint-line .hint-month {
  font-weight: 700;
  color: #0f766e;
  background: #ccfbf1;
  padding: 1px 6px;
  border-radius: 4px;
}

.split-month-hint-line .hint-col {
  font-weight: 700;
  color: #606266;
  background: #f0f2f5;
  padding: 1px 6px;
  border-radius: 4px;
}

.split-month-hint-line .hint-changed-cols {
  font-weight: 700;
  color: #3d2900;
  background: #ffc107;
  padding: 2px 8px;
  border-radius: 999px;
  margin: 0 2px;
}

.split-month-hint-line .hint-action {
  color: #64748b;
  font-weight: 600;
}

.split-month-hint-line .hint-weeks {
  font-weight: 700;
  color: #b45309;
  background: #fef3c7;
  padding: 1px 6px;
  border-radius: 4px;
}

.split-month-hint-line .hint-sync {
  font-weight: 700;
  color: #c2410c;
  background: #ffedd5;
  padding: 1px 6px;
  border-radius: 4px;
}

.split-month-hint-line .hint-warn {
  font-weight: 700;
  color: #b91c1c;
  background: #fee2e2;
  padding: 1px 6px;
  border-radius: 4px;
}

.integrate-model-hint {
  padding: 10px 12px;
  background: #eff6ff;
  border: 1px solid #bfdbfe;
  border-radius: 8px;
  font-size: 13px;
  color: #1e40af;
  line-height: 1.65;
}

.integrate-model-name {
  font-weight: 600;
  color: #1d4ed8;
}

.split-month-dialog-pre {
  white-space: pre-wrap;
  word-break: break-word;
}

.split-month-dialog-select {
  margin-top: 4px;
}

.split-month-dialog-select-title {
  font-weight: 650;
  color: #303133;
  margin-bottom: 8px;
}

.split-month-dialog-checkbox-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 260px;
  overflow-y: auto;
  padding-right: 4px;
}

.split-month-dialog-checkbox {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.split-month-dialog-badge {
  margin-left: 8px;
  color: #e6a23c;
  font-weight: 650;
  font-size: 12px;
}

.split-month-dialog-empty {
  color: #64748b;
  font-size: 13px;
  line-height: 1.6;
}
</style>
