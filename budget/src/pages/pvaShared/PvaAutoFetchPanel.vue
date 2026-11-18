<template>
  <section class="auto-fetch-panel" :class="{ 'auto-fetch-panel--compact': compact }">
    <div v-if="!compact" class="section-heading">
      <div>
        <div class="section-kicker">AUTO FETCH</div>
        <h2>共享目录自动抓取</h2>
        <p>
          任何人点「立即抓取」都由服务器去读。若 NAS 文件是加密包，服务器会向一台固定的 Windows 解密机要明文再导入，不要求每个同事本机安装。
        </p>
      </div>
      <el-tag :type="status.enabled ? 'success' : 'info'" effect="plain" size="small">
        {{ status.enabled ? '定时已开启' : '定时未开启' }}
      </el-tag>
    </div>
    <div v-else class="compact-bar">
      <el-tag :type="status.enabled ? 'success' : 'info'" effect="plain" size="small">
        {{ status.enabled ? '定时已开启' : '定时未开启' }}
      </el-tag>
      <span class="compact-tip">服务器读共享目录；加密包由固定解密机解密后导入。</span>
    </div>

    <div v-if="loadError" class="panel-error">{{ loadError }}</div>

    <div v-else class="manual-row">
      <el-select v-model="manualSourceKey" placeholder="选择数据源" style="width: 300px" :disabled="!sources.length">
        <el-option
          v-for="source in sources"
          :key="source.sourceKey"
          :label="`${source.label || source.sourceKey} · ${source.filePattern}`"
          :value="source.sourceKey"
          :disabled="!source.enabled"
        />
      </el-select>
      <el-button type="primary" :loading="running" :disabled="!manualSourceKey || running" @click="handleRun">
        立即抓取 BOM 清册
      </el-button>
      <el-button :loading="loading" @click="refresh">刷新</el-button>
    </div>

    <div v-if="activeSource" class="meta-grid">
      <div><span class="meta-label">将使用目录</span>{{ activeSource.resolvedWatchDir || activeSource.watchDir || '—' }}</div>
      <div v-if="watchDirHint" class="meta-hint">{{ watchDirHint }}</div>
      <div><span class="meta-label">最新文件</span>{{ activeSource.latestFile || '—' }}</div>
      <div><span class="meta-label">定时</span>{{ activeSource.cron || status.defaultCron || '—' }}</div>
      <div v-if="activeSource.dirWarning" class="meta-warn">{{ activeSource.dirWarning }}</div>
      <div v-if="activeSource.dirError" class="meta-error">{{ activeSource.dirError }}</div>
    </div>

    <el-table v-if="historyRows.length" :data="historyRows" size="small" border stripe class="history-table">
      <el-table-column label="提交时间" width="165">
        <template #default="{ row }">{{ formatTime(row.StartedAt) }}</template>
      </el-table-column>
      <el-table-column prop="TriggerUser" label="提交人" width="90" />
      <el-table-column label="方式" width="72">
        <template #default="{ row }">{{ row.TriggerType === 'scheduled' ? '定时' : '手动' }}</template>
      </el-table-column>
      <el-table-column prop="FileName" label="文件" min-width="160" show-overflow-tooltip />
      <el-table-column prop="Status" label="状态" width="88">
        <template #default="{ row }">
          <el-tag :type="statusTag(row.Status)" size="small">{{ row.Status }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="InsertedRows" label="行数" width="72" align="right" />
      <el-table-column prop="Message" label="说明" min-width="160" show-overflow-tooltip />
    </el-table>
  </section>
</template>

<script>
import { ElMessage } from 'element-plus'
import { getAutoFetchHistory, getAutoFetchStatus, runAutoFetch } from './autoFetchApi'
import { formatBeijingDateTime } from './dateTime'

export default {
  name: 'PvaAutoFetchPanel',
  props: {
    compact: { type: Boolean, default: false }
  },
  data() {
    return {
      loading: false,
      running: false,
      loadError: '',
      manualSourceKey: 'bom-catalog',
      status: {
        enabled: false,
        defaultCron: '',
        defaultTriggerUser: 'admin',
        sources: []
      },
      historyRows: []
    }
  },
  computed: {
    sources() {
      return Array.isArray(this.status.sources) ? this.status.sources : []
    },
    activeSource() {
      return this.sources.find((item) => item.sourceKey === this.manualSourceKey) || this.sources[0] || null
    },
    watchDirHint() {
      const s = this.activeSource
      if (!s || !Array.isArray(s.watchDirCandidates) || s.watchDirCandidates.length < 2) {
        return ''
      }
      return `候选顺序：${s.watchDirCandidates.join(' → ')}（inbox 无文件时会继续下一目录，与「立即抓取」一致）`
    }
  },
  mounted() {
    this.refresh()
  },
  methods: {
    async refresh() {
      this.loading = true
      this.loadError = ''
      try {
        const res = await getAutoFetchStatus()
        this.status = res.data?.data || { sources: [], defaultTriggerUser: 'admin' }
        if (!this.manualSourceKey && this.sources.length) {
          this.manualSourceKey = this.sources[0].sourceKey
        }
        const hist = await getAutoFetchHistory(this.manualSourceKey || undefined, 8)
        this.historyRows = hist.data?.data || []
      } catch (e) {
        const msg = e.response?.data?.message || e.message || '自动抓取接口不可用'
        if (e.response?.status === 404) {
          this.loadError = '后端尚未部署自动抓取功能，请先执行 deploy-pva.ps1 更新 pva-service。'
        } else {
          this.loadError = msg
        }
        this.historyRows = []
      } finally {
        this.loading = false
      }
    },
    async handleRun() {
      if (!this.manualSourceKey) {
        ElMessage.warning('暂无可用数据源')
        return
      }
      this.running = true
      try {
        const res = await runAutoFetch(this.manualSourceKey)
        const data = res.data?.data || {}
        const msg = data.message || res.data?.message || '完成'
        if (data.status === 'SKIPPED') {
          ElMessage.info(msg)
        } else {
          ElMessage.success(`${msg}（提交人 ${data.triggerUser || '—'}，${data.insertedRows || 0} 行）`)
        }
        await this.refresh()
        this.$emit('imported')
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '抓取失败')
        await this.refresh()
      } finally {
        this.running = false
      }
    },
    statusTag(status) {
      if (status === 'SUCCESS') return 'success'
      if (status === 'SKIPPED') return 'info'
      if (status === 'FAILED') return 'danger'
      return 'warning'
    },
    formatTime(value) {
      return formatBeijingDateTime(value)
    }
  }
}
</script>

<style scoped>
.auto-fetch-panel {
  margin-bottom: 28px;
  padding: 20px 22px;
  border: 1px solid #93c5fd;
  border-radius: 14px;
  background: linear-gradient(180deg, #f8fbff 0%, #fff 70%);
}
.auto-fetch-panel--compact {
  margin-bottom: 0;
  padding: 0;
  border: none;
  border-radius: 0;
  background: transparent;
}
.compact-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}
.compact-tip {
  font-size: 12px;
  color: #6b7280;
  line-height: 1.45;
}
.section-heading {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 14px;
}
.section-kicker {
  font-size: 11px;
  letter-spacing: 0.08em;
  color: #2563eb;
  font-weight: 700;
}
.section-heading h2 {
  margin-top: 4px;
  font-size: 18px;
  font-weight: 600;
}
.section-heading p {
  margin-top: 6px;
  color: #6b7280;
  font-size: 13px;
  line-height: 1.6;
}
.section-heading code {
  font-size: 12px;
}
.manual-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  margin-bottom: 12px;
}
.meta-grid {
  display: grid;
  gap: 6px;
  font-size: 13px;
  color: #374151;
  margin-bottom: 12px;
}
.meta-label {
  display: inline-block;
  width: 72px;
  color: #9ca3af;
}
.meta-hint {
  font-size: 12px;
  color: #6b7280;
  line-height: 1.5;
  padding-left: 72px;
}
.meta-warn {
  font-size: 12px;
  color: #b45309;
}
.meta-error {
  color: #dc2626;
}
.panel-error {
  color: #dc2626;
  font-size: 13px;
  margin-bottom: 8px;
}
.history-table {
  margin-top: 8px;
}
</style>
