<template>
  <div v-if="canUpload" class="page">
    <header class="header">
      <div>
        <h1>原始表自动抓取</h1>
        <p>
          门户路径：<b>项目价值分析 → 原始表自动抓取</b>（地址 <code>/pvaAutoFetch/</code>）。
          从共享目录读取 Excel 并写入 PVA 库；定时任务默认以 <b>admin</b> 记提交人。
        </p>
      </div>
      <div class="header-tags">
        <el-tag :type="status.enabled ? 'success' : 'info'" effect="plain" size="small">
          {{ status.enabled ? '定时已开启' : '定时未开启' }}
        </el-tag>
        <el-tag effect="plain" size="small">默认定时：{{ status.defaultCron || '—' }}</el-tag>
        <el-tag effect="plain" size="small">定时提交人：{{ status.defaultTriggerUser || 'admin' }}</el-tag>
      </div>
    </header>

    <section class="manual-panel">
      <div class="panel-head">
        <div>
          <div class="panel-kicker">手动触发</div>
          <h2>立即抓取并导入</h2>
          <p>选择数据源后点击执行；提交人记为当前登录用户 <b>{{ currentUser || '—' }}</b>。</p>
        </div>
      </div>
      <div class="manual-row">
        <el-select v-model="manualSourceKey" placeholder="选择数据源" style="width: 280px">
          <el-option
            v-for="source in sources"
            :key="source.sourceKey"
            :label="`${source.label || source.sourceKey}（${source.filePattern}）`"
            :value="source.sourceKey"
            :disabled="!source.enabled"
          />
        </el-select>
        <el-button
          type="primary"
          size="large"
          :loading="!!runningKey"
          :disabled="!manualSourceKey || !!runningKey"
          @click="handleManualRun"
        >
          立即抓取并导入
        </el-button>
        <el-button :loading="loading" @click="refreshAll">刷新状态</el-button>
      </div>
      <p v-if="!sources.length" class="empty-hint">暂无数据源配置，请先部署 pva-service 并确认 application 中 pva.auto-fetch.sources 已配置。</p>
    </section>

    <section class="scheduled-panel">
      <div class="panel-head">
        <div>
          <div class="panel-kicker">定时任务</div>
          <h2>已配置自动抓取</h2>
          <p>到点自动执行；执行记录中提交人为 <b>{{ status.defaultTriggerUser || 'admin' }}</b>，提交时间为北京时间。</p>
        </div>
      </div>
      <div class="source-grid">
        <el-card v-for="source in sources" :key="source.sourceKey" shadow="never" class="source-card">
          <div class="card-top">
            <div>
              <div class="card-title">{{ source.label || source.sourceKey }}</div>
              <div class="card-sub">{{ source.tableKey }} · {{ source.filePattern }}</div>
            </div>
            <el-tag :type="source.enabled ? 'success' : 'info'" size="small">
              {{ source.enabled ? '已启用' : '已禁用' }}
            </el-tag>
          </div>

          <div class="meta-list">
            <div><span class="meta-label">将使用目录</span>{{ source.resolvedWatchDir || source.watchDir || '—' }}</div>
            <div v-if="watchDirHint(source)" class="meta-hint">{{ watchDirHint(source) }}</div>
            <div v-if="source.envDirKey"><span class="meta-label">环境变量</span>{{ source.envDirKey }}</div>
            <div><span class="meta-label">定时</span>{{ source.cron || status.defaultCron }}</div>
            <div><span class="meta-label">最新文件</span>{{ source.latestFile || '—' }}</div>
            <div v-if="source.latestModifiedAt"><span class="meta-label">文件时间</span>{{ formatTime(source.latestModifiedAt) }}</div>
            <div v-if="source.dirWarning" class="meta-warn">{{ source.dirWarning }}</div>
            <div v-if="source.dirError" class="meta-error">目录不可用：{{ source.dirError }}</div>
          </div>

          <div v-if="source.lastRun && source.lastRun.Status" class="last-run">
            <span class="meta-label">上次执行</span>
            <el-tag :type="statusTag(source.lastRun.Status)" size="small">{{ source.lastRun.Status }}</el-tag>
            <span v-if="source.lastRun.TriggerUser" class="last-msg">提交人 {{ source.lastRun.TriggerUser }}</span>
            <span class="last-msg">{{ source.lastRun.Message }}</span>
            <span v-if="source.lastRun.StartedAt" class="last-time">
              {{ formatTime(source.lastRun.StartedAt) }}
            </span>
          </div>

          <div class="actions">
            <el-button
              type="primary"
              plain
              :loading="runningKey === source.sourceKey"
              :disabled="!source.enabled || !!runningKey"
              @click="handleRun(source)"
            >
              手动执行此项
            </el-button>
          </div>
        </el-card>
      </div>
    </section>

    <section class="history">
      <div class="history-head">
        <h2>执行记录</h2>
        <el-select v-model="historySourceKey" clearable placeholder="全部来源" size="small" style="width: 180px" @change="loadHistory">
          <el-option v-for="source in sources" :key="source.sourceKey" :label="source.label" :value="source.sourceKey" />
        </el-select>
      </div>
      <el-table :data="historyRows" size="small" border stripe empty-text="暂无记录">
        <el-table-column prop="StartedAt" label="提交时间" width="170">
          <template #default="{ row }">{{ formatTime(row.StartedAt) }}</template>
        </el-table-column>
        <el-table-column prop="TriggerUser" label="提交人" width="100" />
        <el-table-column prop="TriggerType" label="触发方式" width="90">
          <template #default="{ row }">{{ row.TriggerType === 'scheduled' ? '定时' : '手动' }}</template>
        </el-table-column>
        <el-table-column prop="SourceKey" label="来源" width="110" />
        <el-table-column prop="FileName" label="文件" min-width="180" show-overflow-tooltip />
        <el-table-column prop="Status" label="状态" width="90">
          <template #default="{ row }">
            <el-tag :type="statusTag(row.Status)" size="small">{{ row.Status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="InsertedRows" label="导入行数" width="90" align="right" />
        <el-table-column prop="VersionNo" label="版本" width="80" />
        <el-table-column prop="Message" label="说明" min-width="200" show-overflow-tooltip />
      </el-table>
    </section>
  </div>
  <div v-else class="page">
    <el-alert
      type="warning"
      :closable="false"
      show-icon
      title="没有「基础表数据维护」权限"
      description="原始表自动抓取与基础表上传同口径。请在 系统与权限 → 权限矩阵 给该账号勾选「基础表数据维护」后重新进入。"
    />
  </div>
</template>

<script>
import { ElMessage } from 'element-plus'
import { fetchPvaUploadAccess } from '../../../modules/userManage/pvaViewAllApi'
import { getAutoFetchHistory, getAutoFetchStatus, runAutoFetch } from '../api/autoFetch'
import { formatBeijingDateTime } from '../../pvaShared/dateTime'

export default {
  name: 'PvaAutoFetchHome',
  data() {
    return {
      loading: false,
      runningKey: '',
      manualSourceKey: 'bom-catalog',
      status: {
        enabled: false,
        defaultCron: '',
        defaultTriggerUser: 'admin',
        sources: []
      },
      historySourceKey: '',
      historyRows: [],
      uploadAllowed: false,
      accessChecked: false
    }
  },
  computed: {
    canUpload() {
      return this.uploadAllowed
    },
    sources() {
      return Array.isArray(this.status.sources) ? this.status.sources : []
    }
  },
  async created() {
    await this.resolveUploadAccess()
  },
  async mounted() {
    if (!this.accessChecked) {
      await this.resolveUploadAccess()
    }
    if (!this.canUpload) return
    this.refreshAll()
  },
  methods: {
    async resolveUploadAccess() {
      if (this.accessChecked) return this.uploadAllowed
      try {
        this.uploadAllowed = await fetchPvaUploadAccess()
      } catch (e) {
        this.uploadAllowed = false
      } finally {
        this.accessChecked = true
      }
      return this.uploadAllowed
    },
    watchDirHint(source) {
      if (!source || !Array.isArray(source.watchDirCandidates) || source.watchDirCandidates.length < 2) {
        return ''
      }
      return `候选：${source.watchDirCandidates.join(' → ')}（inbox 无文件时继续下一目录）`
    },
    async refreshAll() {
      this.loading = true
      try {
        const res = await getAutoFetchStatus()
        this.status = res.data?.data || { enabled: false, sources: [], defaultTriggerUser: 'admin' }
        if (!this.manualSourceKey && this.sources.length) {
          this.manualSourceKey = this.sources[0].sourceKey
        }
        await this.loadHistory()
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '加载失败')
      } finally {
        this.loading = false
      }
    },
    async loadHistory() {
      try {
        const res = await getAutoFetchHistory(this.historySourceKey || undefined, 30)
        this.historyRows = res.data?.data || []
      } catch (e) {
        this.historyRows = []
      }
    },
    async handleManualRun() {
      const source = this.sources.find((item) => item.sourceKey === this.manualSourceKey)
      if (!source) {
        ElMessage.warning('请选择数据源')
        return
      }
      await this.handleRun(source)
    },
    async handleRun(source) {
      this.runningKey = source.sourceKey
      try {
        const res = await runAutoFetch(source.sourceKey)
        const data = res.data?.data || {}
        const msg = data.message || res.data?.message || '完成'
        if (data.status === 'SKIPPED') {
          ElMessage.info(msg)
        } else {
          const who = data.triggerUser ? `（提交人 ${data.triggerUser}）` : ''
          ElMessage.success(`${msg}${who}，${data.insertedRows || 0} 行`)
        }
        await this.refreshAll()
      } catch (e) {
        ElMessage.error(e.response?.data?.message || e.message || '抓取失败')
        await this.refreshAll()
      } finally {
        this.runningKey = ''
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
.page {
  max-width: 1180px;
  margin: 0 auto;
  padding: 24px 20px 48px;
}
.header {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}
.header h1 {
  font-size: 24px;
  font-weight: 600;
}
.header p {
  margin-top: 8px;
  color: #6b7280;
  font-size: 14px;
  line-height: 1.6;
}
.header code {
  font-size: 12px;
  color: #374151;
}
.header-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: flex-start;
}
.manual-panel,
.scheduled-panel {
  margin-bottom: 24px;
  padding: 18px 20px;
  border: 1px solid #e5e7eb;
  border-radius: 12px;
  background: #fff;
}
.manual-panel {
  border-color: #93c5fd;
  background: linear-gradient(180deg, #f8fbff 0%, #fff 100%);
}
.panel-kicker {
  font-size: 11px;
  letter-spacing: 0.08em;
  color: #2563eb;
  font-weight: 700;
}
.panel-head h2 {
  margin-top: 4px;
  font-size: 18px;
  font-weight: 600;
}
.panel-head p {
  margin-top: 6px;
  color: #6b7280;
  font-size: 13px;
}
.manual-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  align-items: center;
  margin-top: 16px;
}
.empty-hint {
  margin-top: 12px;
  color: #dc2626;
  font-size: 13px;
}
.source-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 16px;
  margin-top: 16px;
}
.source-card {
  border: 1px solid #e5e7eb;
}
.card-top {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.card-title {
  font-size: 18px;
  font-weight: 600;
}
.card-sub {
  margin-top: 4px;
  color: #6b7280;
  font-size: 13px;
}
.meta-list {
  display: grid;
  gap: 8px;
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
}
.meta-warn {
  font-size: 12px;
  color: #b45309;
}
.meta-error {
  color: #dc2626;
}
.last-run {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  margin-bottom: 14px;
}
.last-msg {
  color: #4b5563;
}
.last-time {
  color: #9ca3af;
}
.actions {
  display: flex;
  gap: 10px;
}
.history-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.history h2 {
  font-size: 18px;
  font-weight: 600;
}
</style>
