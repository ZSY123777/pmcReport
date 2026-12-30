<template>
  <div class="sm-container">
    <div class="sm-inner">
      <header class="page-header">
        <h1 class="page-title">拆月成周</h1>
        <p class="page-desc">
          在投产计划、到料计划（及可选瓶颈明细）中定位待拆月列，展开为四周表头（右侧列右移）；投产/到料表头下按月值÷4写数值，表头上从前一列公式右填漂移；瓶颈明细公式按周递推。
        </p>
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
              支持 .xlsx / .xls / .xlsm。下载扩展名与上传一致。
            </div>
          </template>
        </el-upload>
        </FeishuUploadGate>

        <div v-if="selectedName" class="selected-file-row">
          <span class="selected-file-label">已选择：</span>
          <span class="selected-file-name">{{ selectedName }}</span>
        </div>

        <div class="action-row">
          <el-button
            v-if="canShowSplitMonth"
            type="warning"
            size="large"
            :loading="isProcessing || previewing"
            :disabled="!selectedFile || isProcessing || previewing"
            @click="handleSplitMonth">
            {{ isProcessing ? '拆月成周处理中…' : (previewing ? '识别第一个月…' : '拆月成周') }}
          </el-button>
          <el-button size="large" :loading="historyLoading" :disabled="isProcessing" @click="refreshHistory">
            刷新历史记录
          </el-button>
        </div>

        <div v-if="isProcessing" class="progress-hint">
          大文件可能需要数分钟，请勿关闭页面… 已运行：{{ processingElapsedText }}
        </div>
      </el-card>

      <el-card v-if="lastResult" class="result-card" shadow="never">
        <template #header>
          <div class="result-header">
            <span>本次结果</span>
            <el-button type="success" @click="handleDownloadLast">
              下载结果 Excel
            </el-button>
          </div>
        </template>

        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="投产计划" :span="2">
            {{ formatFoundMonth(lastResult, 'plan') }}
          </el-descriptions-item>
          <el-descriptions-item label="到料计划" :span="2">
            {{ formatFoundMonth(lastResult, 'arrive') }}
          </el-descriptions-item>
          <el-descriptions-item label="处理时间">
            {{ lastResult.integrate_time || formatIntegrateTime(lastResult.upload_time) || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="耗时">
            {{ lastResult.elapsed_text || formatElapsed(lastResult.elapsed_ms) || '—' }}
          </el-descriptions-item>
          <el-descriptions-item label="文件 ID">{{ lastResult.file_id }}</el-descriptions-item>
          <el-descriptions-item label="输出文件名">{{ lastResult.file_name }}</el-descriptions-item>
          <el-descriptions-item label="摘要" :span="2">{{ lastResult.summary || '—' }}</el-descriptions-item>
          <el-descriptions-item label="改动 Sheet" :span="2">
            <template v-if="changedSheets.length">
              <el-tag
                v-for="name in changedSheets"
                :key="name"
                size="small"
                class="sheet-tag">
                {{ name }}
              </el-tag>
            </template>
            <span v-else>—</span>
          </el-descriptions-item>
        </el-descriptions>
      </el-card>

      <el-card class="history-card" shadow="never">
        <template #header>
          <div class="history-header">
            <span>历史记录</span>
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
          empty-text="暂无记录，完成一次拆月成周后将显示在此">
          <el-table-column prop="id" label="ID" width="72" />
          <el-table-column prop="file_name" label="文件名" min-width="220" show-overflow-tooltip />
          <el-table-column label="处理时间" width="180" sortable :sort-method="sortByIntegrateTime">
            <template #default="{ row }">
              {{ row.integrate_time || formatIntegrateTime(row.upload_time ?? row.uploadTime) }}
            </template>
          </el-table-column>
          <el-table-column label="耗时" width="120">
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
  </div>
</template>

<script>
import { computed, h, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { peekIsFileVaultAdmin, getUsername } from '@fileVaultAuth'
import {
  previewFirstMonth,
  splitFirstMonthToWeek,
  listSplitMonthFiles,
  clearSplitMonthHistory,
  downloadSplitMonthFile
} from '../api/poi'
import FeishuUploadGate from '../../pvaShared/FeishuUploadGate.vue'

export default {
  name: 'SplitMonthHome',
  components: { FeishuUploadGate },
  setup() {
    const uploadRef = ref(null)
    const selectedFile = ref(null)
    const selectedName = ref('')
    const isProcessing = ref(false)
    const previewing = ref(false)
    const lastResult = ref(null)
    const historyList = ref([])
    const historyLoading = ref(false)
    const clearHistoryLoading = ref(false)
    const processingStartedAt = ref(0)
    const processingNow = ref(0)
    let processingTimer = null

    /** 页面可不登录进入；静默判断是否 admin 再显示拆月按钮 */
    const canShowSplitMonth = ref(false)

    const refreshSplitMonthVisibility = async () => {
      try {
        canShowSplitMonth.value = await peekIsFileVaultAdmin()
      } catch {
        canShowSplitMonth.value = String(getUsername() || '').trim().toLowerCase() === 'admin'
      }
    }

    const changedSheets = computed(() => {
      const sheets = lastResult.value && (lastResult.value.changed_sheets || lastResult.value.output_sheets)
      return Array.isArray(sheets) ? sheets : []
    })

    const formatFoundMonth = (row, key) => {
      if (!row) return '—'
      const month = row[`${key}_first_month`]
      const col = row[`${key}_col`]
      const weeks = Array.isArray(row[`${key}_week_headers`]) ? row[`${key}_week_headers`] : []
      if (!month) return '未找到'
      let loc = month
      if (col) {
        const end = colRangeEnd(col, 3)
        loc = `${month}｜变更列 ${String(col).toUpperCase()}~${end}（原 ${String(col).toUpperCase()}）`
      }
      return weeks.length ? `${loc} → ${weeks.join('、')}` : loc
    }

    const colRangeEnd = (startCol, extra) => {
      const s = String(startCol || '').toUpperCase()
      let n = 0
      for (let i = 0; i < s.length; i++) n = n * 26 + (s.charCodeAt(i) - 64)
      n = Math.max(1, n + (Number(extra) || 0))
      let out = ''
      let x = n
      while (x > 0) {
        const r = (x - 1) % 26
        out = String.fromCharCode(65 + r) + out
        x = Math.floor((x - 1) / 26)
      }
      return out || 'A'
    }

    const parseSplitMonthHintLine = (line) => {
      const raw = String(line || '').trim()
      if (!raw) return null
      const colon = raw.indexOf('：')
      if (colon < 0) {
        return { label: raw, month: '', col: '', newCols: '', weeks: [], sync: '', warn: /未找到/.test(raw) }
      }
      const label = raw.slice(0, colon).trim()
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
      processingTimer = setInterval(() => {
        processingNow.value = Date.now()
      }, 250)
    }

    const stopProcessingTimer = () => {
      if (processingTimer) {
        clearInterval(processingTimer)
        processingTimer = null
      }
    }

    const handleFileChange = (file) => {
      const raw = file?.raw
      if (!raw) return
      selectedFile.value = raw
      selectedName.value = raw.name
      lastResult.value = null
    }

    const handleFileRemove = () => {
      selectedFile.value = null
      selectedName.value = ''
    }

    const handleFileExceed = () => {
      ElMessage.warning('一次只能选一个文件，请先移除后再选')
    }

    const refreshHistory = async () => {
      historyLoading.value = true
      try {
        const res = await listSplitMonthFiles()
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
          '将删除全部拆月成周历史文件（含瓶颈页遗留记录）。此操作不可恢复，是否继续？',
          '清空历史',
          { type: 'warning', confirmButtonText: '清空', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      clearHistoryLoading.value = true
      try {
        const res = await clearSplitMonthHistory()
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

    const downloadResultFile = async (result) => {
      if (!result?.file_id) {
        ElMessage.warning('没有可下载的文件')
        return false
      }
      try {
        await downloadSplitMonthFile(result.file_id, result.file_name)
        return true
      } catch (e) {
        console.error(e)
        ElMessage.error('下载失败：' + (e.message || '未知错误'))
        return false
      }
    }

    const formatSplitError = (err) => {
      const status = err?.response?.status
      if (status === 504) {
        return '网关超时（504）。请确认 Nginx 超时已调到 600s'
      }
      if (err?.code === 'ECONNABORTED' || /timeout/i.test(String(err?.message || ''))) {
        return '请求超时。处理超过前端等待上限（10 分钟），请检查后端日志或稍后重试'
      }
      const bodyMsg = err?.response?.data?.message
      if (bodyMsg) return bodyMsg
      return err?.message || '未知错误'
    }

    /** 识别结果是否有异常（如某表未找到可拆月列） */
    const hasPreviewAbnormal = (data) => {
      const hint = String((data && data.hint) || '')
      if (!hint.trim()) return false
      if (/未找到/.test(hint)) return true
      return hint
        .split('\n')
        .map((l) => parseSplitMonthHintLine(l))
        .filter(Boolean)
        .some((row) => row.warn)
    }

    const buildSplitConfirmMessage = (data) => [
      '请核对将要拆的月份（月列 → 四周）：',
      '',
      (data && data.hint) || '',
      '',
      '确认后：投产/到料表头下按月值÷4写数值，表头上从前一列公式右填；瓶颈明细公式按周递推。'
    ].join('\n')

    /**
     * 识别无异常：确认弹窗倒数 20 秒后自动确认（期间可点「确认拆分」提前确认，或取消）。
     * 有异常：仅手动确认，不自动倒计时。
     */
    const CONFIRM_COUNTDOWN_SEC = 20
    const confirmSplitPreview = async (previewData) => {
      const message = buildSplitConfirmMessage(previewData)
      const abnormal = hasPreviewAbnormal(previewData)
      if (abnormal) {
        await ElMessageBox.confirm(message, '核对拆月（请注意异常项）', {
          type: 'warning',
          confirmButtonText: '仍要拆分',
          cancelButtonText: '取消',
          customClass: 'split-month-hint-msg',
          closeOnClickModal: false
        })
        return
      }

      let remaining = CONFIRM_COUNTDOWN_SEC
      let timer = null
      const clearTimer = () => {
        if (timer != null) {
          clearInterval(timer)
          timer = null
        }
      }

      const confirmBtnLabel = () => (
        remaining > 0 ? `确认拆分（${remaining}s）` : '确认拆分'
      )

      const setConfirmBtnText = (text) => {
        const btn = document.querySelector(
          '.split-month-hint-msg .el-message-box__btns .el-button--primary'
        )
        if (!btn) return
        const label = btn.querySelector('span') || btn
        label.textContent = text
      }

      const boxPromise = ElMessageBox.confirm(message, '核对拆月', {
        type: 'success',
        confirmButtonText: confirmBtnLabel(),
        cancelButtonText: '取消',
        customClass: 'split-month-hint-msg',
        closeOnClickModal: false,
        closeOnPressEscape: true,
        beforeClose: (action, instance, done) => {
          clearTimer()
          done()
        }
      })

      window.setTimeout(() => {
        setConfirmBtnText(confirmBtnLabel())
        timer = window.setInterval(() => {
          remaining -= 1
          if (remaining > 0) {
            setConfirmBtnText(confirmBtnLabel())
            return
          }
          clearTimer()
          setConfirmBtnText('确认拆分')
          const btn = document.querySelector(
            '.split-month-hint-msg .el-message-box__btns .el-button--primary'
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

    const handleSplitMonth = async () => {
      if (!canShowSplitMonth.value) {
        ElMessage.warning('仅 admin 可使用拆月成周')
        return
      }
      if (!selectedFile.value) {
        ElMessage.warning('请先选择 Excel 文件')
        return
      }

      previewing.value = true
      let preview = null
      try {
        preview = await previewFirstMonth(selectedFile.value)
      } catch (e) {
        console.error(e)
        ElMessage.error('识别第一个月失败：' + formatSplitError(e))
        previewing.value = false
        return
      }
      previewing.value = false

      if (!preview || preview.code !== 200 || !preview.data) {
        ElMessage.error((preview && preview.message) || '识别第一个月失败')
        return
      }

      const planMonth = preview.data.plan_first_month
      const arriveMonth = preview.data.arrive_first_month
      if (!planMonth && !arriveMonth) {
        ElMessage.warning(preview.data.hint || '未找到投产计划 / 到料计划的第一个月表头，请核对文件')
        return
      }

      try {
        await confirmSplitPreview(preview.data)
      } catch {
        return
      }

      lastResult.value = null
      isProcessing.value = true
      startProcessingTimer()
      const startedAt = processingStartedAt.value
      let res = null
      let reqErr = null
      try {
        res = await splitFirstMonthToWeek(selectedFile.value)
      } catch (e) {
        reqErr = e
      } finally {
        stopProcessingTimer()
        isProcessing.value = false
      }

      if (reqErr) {
        console.error(reqErr)
        ElMessage.error('拆月成周失败：' + formatSplitError(reqErr))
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
            customClass: 'split-month-success-msg'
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

    const handleDownloadLast = async () => {
      const ok = await downloadResultFile(lastResult.value)
      if (ok) {
        ElMessage.success('已开始下载')
      }
    }

    const handleDownloadRow = async (row) => {
      if (!row?.id) return
      try {
        await downloadSplitMonthFile(row.id, row.file_name)
        ElMessage.success('已开始下载')
      } catch (e) {
        console.error(e)
        ElMessage.error('下载失败：' + (e.message || '未知错误'))
      }
    }

    onMounted(() => {
      refreshHistory()
      refreshSplitMonthVisibility()
    })

    onBeforeUnmount(() => {
      stopProcessingTimer()
    })

    return {
      uploadRef,
      selectedFile,
      selectedName,
      isProcessing,
      previewing,
      lastResult,
      historyList,
      historyLoading,
      clearHistoryLoading,
      processingElapsedText,
      changedSheets,
      canShowSplitMonth,
      handleFileChange,
      handleFileExceed,
      handleFileRemove,
      handleSplitMonth,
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
.sm-container {
  width: 100%;
  min-height: 100vh;
  background: linear-gradient(180deg, #f0f4f8 0%, #f5f5f5 40%);
  padding: 24px 16px 48px;
}

.sm-inner {
  max-width: 960px;
  margin: 0 auto;
}

.page-header {
  margin-bottom: 20px;
}

.page-title {
  margin: 0 0 8px;
  font-size: 22px;
  font-weight: 600;
  color: #1f2d3d;
}

.page-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.6;
  color: #606266;
}

.upload-card,
.result-card,
.history-card {
  margin-bottom: 16px;
  border-radius: 12px;
}

.selected-file-row {
  margin-top: 12px;
  font-size: 13px;
}

.selected-file-label {
  color: #909399;
}

.selected-file-name {
  color: #303133;
  word-break: break-all;
}

.action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  margin-top: 16px;
}

.progress-hint {
  margin-top: 12px;
  font-size: 13px;
  color: #e6a23c;
}

.result-header,
.history-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.sheet-tag {
  margin: 0 6px 6px 0;
}
</style>

<style>
.split-month-hint-msg .el-message-box__message {
  white-space: pre-line;
  line-height: 1.6;
}

.split-month-success-msg {
  width: 720px;
  max-width: 94vw;
}

.split-month-success-msg .el-message-box__header {
  padding-bottom: 6px;
}

.split-month-success-msg .el-message-box__title {
  font-size: 17px;
  font-weight: 600;
}

.split-month-success-msg .el-message-box__content {
  padding-top: 2px;
  padding-bottom: 12px;
}

.split-month-success-msg .el-message-box__message {
  width: 100%;
}

.split-month-success-msg .el-message-box__message p {
  margin: 0;
}

.split-month-success-msg .el-message-box__status {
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
</style>
