<template>
  <div class="ops-page scheduled-tasks-page" :class="{ 'is-embed': embedMode }">
    <div v-if="bootstrapping" class="ops-empty-card">正在同步管理中心登录态…</div>

    <div v-else-if="!authenticated" class="ops-gate">
      <h2>请从管理中心打开</h2>
      <p>定时任务是管理中心内嵌页，不单独登录。请先在管理中心登录后再点菜单「定时任务」。</p>
      <a class="ops-gate-link" href="/main/">前往管理中心</a>
    </div>

    <template v-else>
      <header class="ops-header">
        <div class="ops-header__title">
          <h1>定时任务</h1>
          <p>可暂停/运行，并修改名称、说明与调度<span v-if="authUsername"> · {{ authUsername }}</span></p>
        </div>
        <div class="ops-header__actions">
          <el-button :loading="loading" @click="load">刷新</el-button>
        </div>
      </header>

      <div v-if="!authIsManager" class="ops-alert ops-alert--danger">仅超级管理员可管理</div>

      <div v-else class="ops-main st-workspace">
        <section class="ops-summary" aria-label="任务概览">
          <div class="ops-summary__item">
            <span class="ops-summary__label">全部</span>
            <strong>{{ summary.total }}</strong>
          </div>
          <div class="ops-summary__item ops-summary__item--ok">
            <span class="ops-summary__label">运行中</span>
            <strong>{{ summary.active }}</strong>
          </div>
          <div class="ops-summary__item ops-summary__item--muted">
            <span class="ops-summary__label">已暂停</span>
            <strong>{{ summary.inactive }}</strong>
          </div>
          <div class="ops-summary__item">
            <span class="ops-summary__label">Cron</span>
            <strong>{{ summary.cron }}</strong>
          </div>
          <div class="ops-summary__item">
            <span class="ops-summary__label">间隔任务</span>
            <strong>{{ summary.interval }}</strong>
          </div>
        </section>

        <section class="ops-filter">
          <el-input
            v-model="filters.keyword"
            clearable
            placeholder="搜索名称 / 类名 / 说明"
            class="st-search"
          />
          <el-select v-model="filters.service" clearable placeholder="服务" style="width: 140px">
            <el-option v-for="s in serviceOptions" :key="s" :label="s" :value="s" />
          </el-select>
          <el-select v-model="filters.scheduleType" clearable placeholder="调度类型" style="width: 130px">
            <el-option label="Cron" value="cron" />
            <el-option label="固定间隔" value="fixedDelay" />
            <el-option label="固定频率" value="fixedRate" />
          </el-select>
          <el-select v-model="filters.enabled" clearable placeholder="状态" style="width: 120px">
            <el-option label="运行中" :value="true" />
            <el-option label="已暂停" :value="false" />
          </el-select>
          <el-select v-model="filters.groupName" clearable placeholder="分组" style="width: 120px">
            <el-option v-for="g in groupOptions" :key="g" :label="g" :value="g" />
          </el-select>
        </section>

        <section v-loading="loading" class="ops-table-wrap">
          <el-table
            :data="filteredRows"
            size="small"
            border
            stripe
            height="100%"
            class="st-table"
            empty-text="暂无定时任务"
          >
            <el-table-column prop="name" label="任务名称" min-width="150" fixed />
            <el-table-column prop="service" label="服务" width="110" />
            <el-table-column prop="groupName" label="分组" width="80" />
            <el-table-column label="状态" width="130">
              <template #default="{ row }">
                <span class="ops-badge" :class="row.enabled ? 'ops-badge--ok' : 'ops-badge--off'">
                  {{ row.status }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="调度类型" width="100">
              <template #default="{ row }">
                {{ scheduleTypeLabel(row.scheduleType) }}
              </template>
            </el-table-column>
            <el-table-column prop="scheduleLabel" label="表达式 / 间隔" min-width="180" show-overflow-tooltip>
              <template #default="{ row }">
                <code class="ops-mono">{{ row.scheduleLabel || '—' }}</code>
              </template>
            </el-table-column>
            <el-table-column prop="description" label="说明" min-width="160" show-overflow-tooltip />
            <el-table-column label="最近运行" min-width="200">
              <template #default="{ row }">
                <div v-if="row.lastRunAt" class="st-last-run">
                  <span class="ops-badge" :class="lastRunBadgeClass(row.lastRunStatus)">
                    {{ lastRunStatusLabel(row.lastRunStatus) }}
                  </span>
                  <span class="st-last-run__meta">{{ formatRunAt(row.lastRunAt) }}</span>
                  <span v-if="row.lastRunDurationMs != null" class="st-last-run__meta">
                    · {{ formatDuration(row.lastRunDurationMs) }}
                  </span>
                </div>
                <span v-else class="st-muted">—</span>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="320" fixed="right">
              <template #default="{ row }">
                <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
                <el-button link type="primary" @click="openRuns(row)">运行日志</el-button>
                <el-button
                  v-if="row.locallySchedulable !== false"
                  link
                  type="primary"
                  :loading="row._runBusy"
                  @click="runNow(row)"
                >
                  立马执行
                </el-button>
                <el-button
                  v-if="row.enabled"
                  link
                  type="warning"
                  :loading="row._busy"
                  @click="toggleEnabled(row, false)"
                >
                  暂停
                </el-button>
                <el-button
                  v-else
                  link
                  type="success"
                  :loading="row._busy"
                  @click="toggleEnabled(row, true)"
                >
                  运行
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </section>

        <p v-if="errorText" class="st-error">{{ errorText }}</p>
      </div>
    </template>

    <el-dialog
      v-model="editVisible"
      title="编辑定时任务"
      width="560px"
      destroy-on-close
      class="scheduled-tasks-page__edit-dialog"
      @closed="resetEdit"
    >
      <el-form v-if="editForm" label-position="top" class="st-edit-form">
        <el-form-item label="任务名称" required>
          <el-input v-model="editForm.name" maxlength="128" show-word-limit />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="editForm.description" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
        <el-form-item label="调度类型">
          <el-select v-model="editForm.scheduleType" style="width: 100%">
            <el-option label="Cron" value="cron" />
            <el-option label="固定间隔" value="fixedDelay" />
            <el-option label="固定频率" value="fixedRate" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="editForm.scheduleType === 'cron'" label="Cron 表达式" required>
          <el-input v-model="editForm.expression" placeholder="如 0 20 3 * * ?" class="st-mono-input" />
          <div class="st-form-hint">秒 分 时 日 月 周（Spring 6 字段）</div>
        </el-form-item>
        <template v-else>
          <el-form-item label="间隔（毫秒）" required>
            <el-input-number v-model="editForm.intervalMs" :min="1000" :step="1000" style="width: 100%" />
          </el-form-item>
          <el-form-item label="首次延迟（毫秒）">
            <el-input-number v-model="editForm.initialDelayMs" :min="0" :step="1000" style="width: 100%" />
          </el-form-item>
        </template>
        <el-form-item label="状态">
          <el-switch v-model="editForm.enabled" active-text="运行" inactive-text="暂停" />
        </el-form-item>
        <p v-if="editForm && editForm.locallySchedulable === false" class="st-form-warn">
          跨服务任务：此处保存名称/说明/调度元数据；实际进程在 pva-service，启停不会立刻影响远端。
        </p>
        <p v-else class="st-form-hint">poi-service 任务：暂停/改调度后立即重调度生效。</p>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="editSaving" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer
      v-model="runsVisible"
      :title="runsTitle"
      size="720px"
      destroy-on-close
      class="st-runs-drawer"
      @closed="onRunsClosed"
    >
      <div class="st-runs-toolbar">
        <el-button size="small" :loading="runsLoading" @click="loadRuns">刷新</el-button>
        <span class="st-muted">共 {{ runsTotal }} 条 · 每个任务保留最近 200 条</span>
      </div>
      <el-table
        v-loading="runsLoading"
        :data="runRows"
        size="small"
        border
        stripe
        height="calc(100vh - 180px)"
        empty-text="暂无运行日志"
        @row-click="openRunDetail"
      >
        <el-table-column label="状态" width="90">
          <template #default="{ row }">
            <span class="ops-badge" :class="lastRunBadgeClass(row.status)">
              {{ lastRunStatusLabel(row.status) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="触发" width="88">
          <template #default="{ row }">
            {{ triggerLabel(row.triggerType) }}
          </template>
        </el-table-column>
        <el-table-column prop="triggeredBy" label="操作者" width="100" show-overflow-tooltip />
        <el-table-column label="开始时间" min-width="160">
          <template #default="{ row }">{{ formatRunAt(row.startedAt) }}</template>
        </el-table-column>
        <el-table-column label="耗时" width="90">
          <template #default="{ row }">{{ formatDuration(row.durationMs) }}</template>
        </el-table-column>
        <el-table-column prop="message" label="摘要" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="80" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click.stop="openRunDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="st-runs-pager">
        <el-pagination
          background
          small
          layout="prev, pager, next"
          :total="runsTotal"
          :page-size="runsPageSize"
          :current-page="runsPage"
          @current-change="onRunsPageChange"
        />
      </div>
    </el-drawer>

    <el-dialog
      v-model="detailVisible"
      title="运行详情"
      width="720px"
      destroy-on-close
      class="st-detail-dialog"
    >
      <div v-if="runDetail" class="st-detail">
        <div class="st-detail__row"><span>任务</span><strong>{{ runDetail.taskName || runDetail.taskId }}</strong></div>
        <div class="st-detail__row">
          <span>状态</span>
          <strong>
            <span class="ops-badge" :class="lastRunBadgeClass(runDetail.status)">
              {{ lastRunStatusLabel(runDetail.status) }}
            </span>
          </strong>
        </div>
        <div class="st-detail__row"><span>触发</span><strong>{{ triggerLabel(runDetail.triggerType) }}</strong></div>
        <div class="st-detail__row"><span>操作者</span><strong>{{ runDetail.triggeredBy || '—' }}</strong></div>
        <div class="st-detail__row"><span>开始</span><strong>{{ formatRunAt(runDetail.startedAt) }}</strong></div>
        <div class="st-detail__row"><span>结束</span><strong>{{ formatRunAt(runDetail.finishedAt) }}</strong></div>
        <div class="st-detail__row"><span>耗时</span><strong>{{ formatDuration(runDetail.durationMs) }}</strong></div>
        <div class="st-detail__row"><span>摘要</span><strong>{{ runDetail.message || '—' }}</strong></div>
        <div class="st-detail__block">
          <div class="st-detail__label">详情</div>
          <pre class="st-detail__pre">{{ runDetail.detail || '（无更多详情）' }}</pre>
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="detailVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script>
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  FV_PARENT_AUTH_MSG,
  FV_REQUEST_PARENT_AUTH_MSG,
  applyParentAuthPayload,
  fetchCurrentUser,
  isEmbedInParentFrame,
  isManager as readIsManager
} from '@fileVaultAuth'
import {
  fetchScheduledTaskRunDetail,
  fetchScheduledTaskRuns,
  fetchScheduledTasks,
  pauseScheduledTask,
  resumeScheduledTask,
  runScheduledTaskNow,
  updateScheduledTask
} from '../api'

export default {
  name: 'ScheduledTasksHome',
  data() {
    return {
      bootstrapping: true,
      embedMode: false,
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      loading: false,
      errorText: '',
      rows: [],
      summary: { total: 0, active: 0, inactive: 0, cron: 0, interval: 0 },
      filters: {
        keyword: '',
        service: '',
        scheduleType: '',
        enabled: undefined,
        groupName: ''
      },
      editVisible: false,
      editSaving: false,
      editForm: null,
      runsVisible: false,
      runsLoading: false,
      runsTaskId: '',
      runsTaskName: '',
      runRows: [],
      runsTotal: 0,
      runsPage: 1,
      runsPageSize: 50,
      detailVisible: false,
      runDetail: null,
      _parentAuthHandler: null
    }
  },
  computed: {
    runsTitle() {
      return this.runsTaskName ? `运行日志 · ${this.runsTaskName}` : '运行日志'
    },
    serviceOptions() {
      return [...new Set(this.rows.map((r) => r.service).filter(Boolean))].sort()
    },
    groupOptions() {
      return [...new Set(this.rows.map((r) => r.groupName).filter(Boolean))].sort()
    },
    filteredRows() {
      const kw = String(this.filters.keyword || '').trim().toLowerCase()
      return this.rows.filter((row) => {
        if (this.filters.service && row.service !== this.filters.service) return false
        if (this.filters.scheduleType && row.scheduleType !== this.filters.scheduleType) return false
        if (this.filters.groupName && row.groupName !== this.filters.groupName) return false
        if (this.filters.enabled === true && !row.enabled) return false
        if (this.filters.enabled === false && row.enabled) return false
        if (!kw) return true
        const hay = [row.name, row.description, row.className, row.methodName, row.scheduleLabel, row.id]
          .map((x) => String(x || '').toLowerCase())
          .join(' ')
        return hay.includes(kw)
      })
    }
  },
  mounted() {
    this.bootstrapAuth()
  },
  beforeUnmount() {
    this.teardownParentAuth()
  },
  methods: {
    scheduleTypeLabel(type) {
      if (type === 'cron') return 'Cron'
      if (type === 'fixedDelay') return '固定间隔'
      if (type === 'fixedRate') return '固定频率'
      return type || '—'
    },
    triggerLabel(type) {
      if (type === 'manual') return '手动'
      if (type === 'schedule') return '调度'
      return type || '—'
    },
    lastRunStatusLabel(status) {
      if (status === 'success') return '成功'
      if (status === 'failed') return '失败'
      if (status === 'running') return '执行中'
      if (status === 'skipped') return '跳过'
      return status || '—'
    },
    lastRunBadgeClass(status) {
      if (status === 'success') return 'ops-badge--ok'
      if (status === 'failed') return 'ops-badge--fail'
      if (status === 'running') return 'ops-badge--warn'
      return 'ops-badge--muted'
    },
    formatRunAt(v) {
      if (!v) return '—'
      const s = String(v).replace('T', ' ').replace('Z', '')
      return s.length > 19 ? s.slice(0, 19) : s
    },
    formatDuration(ms) {
      if (ms == null || ms === '') return '—'
      const n = Number(ms)
      if (!Number.isFinite(n)) return '—'
      if (n < 1000) return `${Math.round(n)}ms`
      if (n < 60000) return `${(n / 1000).toFixed(1)}s`
      return `${Math.floor(n / 60000)}m${Math.round((n % 60000) / 1000)}s`
    },
    acceptUser(data) {
      this.authenticated = true
      this.authUsername = data?.username || ''
      this.authIsManager = !!(data?.isManager ?? readIsManager())
      if (this.authIsManager) this.load()
    },
    waitForParentAuth(timeoutMs = 2000) {
      if (!this.embedMode) return Promise.resolve(false)
      return new Promise((resolve) => {
        let settled = false
        const done = (ok) => {
          if (settled) return
          settled = true
          clearTimeout(timer)
          window.removeEventListener('message', onMsg)
          resolve(!!ok)
        }
        const timer = setTimeout(() => done(false), timeoutMs)
        const onMsg = async (ev) => {
          if (ev.origin !== window.location.origin) return
          if (ev.data?.type !== FV_PARENT_AUTH_MSG) return
          if (ev.data?.loggedOut || ev.data?.auth?.loggedOut) {
            done(false)
            return
          }
          const auth = ev.data?.auth || ev.data
          if (!applyParentAuthPayload(auth)) {
            done(false)
            return
          }
          try {
            const data = await fetchCurrentUser()
            this.acceptUser(data)
            done(true)
          } catch {
            done(false)
          }
        }
        window.addEventListener('message', onMsg)
        try {
          window.parent.postMessage({ type: FV_REQUEST_PARENT_AUTH_MSG }, window.location.origin)
        } catch {
          /* ignore */
        }
      })
    },
    setupParentAuthListener() {
      if (!this.embedMode || this._parentAuthHandler) return
      this._parentAuthHandler = async (ev) => {
        if (ev.origin !== window.location.origin) return
        if (ev.data?.type !== FV_PARENT_AUTH_MSG) return
        if (ev.data?.loggedOut || ev.data?.auth?.loggedOut) {
          this.authenticated = false
          this.authUsername = ''
          this.authIsManager = false
          return
        }
        const auth = ev.data?.auth || ev.data
        if (!applyParentAuthPayload(auth)) return
        try {
          const data = await fetchCurrentUser()
          this.acceptUser(data)
        } catch {
          /* ignore */
        }
      }
      window.addEventListener('message', this._parentAuthHandler)
    },
    teardownParentAuth() {
      if (this._parentAuthHandler) {
        window.removeEventListener('message', this._parentAuthHandler)
        this._parentAuthHandler = null
      }
    },
    async bootstrapAuth() {
      this.bootstrapping = true
      this.embedMode = isEmbedInParentFrame()
      this.setupParentAuthListener()
      try {
        if (this.embedMode) {
          const ok = await this.waitForParentAuth(2000)
          if (ok) return
        }
        const data = await fetchCurrentUser()
        this.acceptUser(data)
      } catch {
        this.authenticated = false
      } finally {
        this.bootstrapping = false
      }
    },
    async load() {
      this.loading = true
      this.errorText = ''
      try {
        const data = await fetchScheduledTasks()
        this.rows = (Array.isArray(data?.items) ? data.items : []).map((r) => ({
          ...r,
          _busy: false,
          _runBusy: false
        }))
        this.summary = {
          total: data?.summary?.total ?? this.rows.length,
          active: data?.summary?.active ?? 0,
          inactive: data?.summary?.inactive ?? 0,
          cron: data?.summary?.cron ?? 0,
          interval: data?.summary?.interval ?? 0
        }
      } catch (e) {
        this.rows = []
        this.errorText = e?.message || '加载失败'
      } finally {
        this.loading = false
      }
    },
    openEdit(row) {
      this.editForm = {
        id: row.id,
        name: row.name || '',
        description: row.description || '',
        scheduleType: row.scheduleType || 'cron',
        expression: row.expression || row.cronExpression || '',
        intervalMs: row.intervalMs != null ? Number(row.intervalMs) : 8000,
        initialDelayMs: row.initialDelayMs != null ? Number(row.initialDelayMs) : 0,
        enabled: !!row.enabled,
        locallySchedulable: row.locallySchedulable !== false
      }
      this.editVisible = true
    },
    resetEdit() {
      this.editForm = null
      this.editSaving = false
    },
    async saveEdit() {
      if (!this.editForm) return
      const f = this.editForm
      if (!String(f.name || '').trim()) {
        ElMessage.warning('请填写任务名称')
        return
      }
      if (f.scheduleType === 'cron' && !String(f.expression || '').trim()) {
        ElMessage.warning('请填写 Cron 表达式')
        return
      }
      this.editSaving = true
      try {
        const payload = {
          name: String(f.name).trim(),
          description: String(f.description || '').trim(),
          scheduleType: f.scheduleType,
          enabled: !!f.enabled
        }
        if (f.scheduleType === 'cron') {
          payload.expression = String(f.expression).trim()
        } else {
          payload.intervalMs = Number(f.intervalMs)
          payload.initialDelayMs = Number(f.initialDelayMs || 0)
        }
        await updateScheduledTask(f.id, payload)
        ElMessage.success('已保存')
        this.editVisible = false
        await this.load()
      } catch (e) {
        ElMessage.error(e?.message || '保存失败')
      } finally {
        this.editSaving = false
      }
    },
    async toggleEnabled(row, enabled) {
      const action = enabled ? '恢复运行' : '暂停'
      try {
        await ElMessageBox.confirm(
          `确定${action}「${row.name}」？` +
            (row.locallySchedulable === false ? '\n（跨服务任务仅更新本库元数据）' : ''),
          action,
          { type: 'warning', confirmButtonText: action, cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      row._busy = true
      try {
        if (enabled) await resumeScheduledTask(row.id)
        else await pauseScheduledTask(row.id)
        ElMessage.success(`已${action}`)
        await this.load()
      } catch (e) {
        ElMessage.error(e?.message || `${action}失败`)
      } finally {
        row._busy = false
      }
    },
    async runNow(row) {
      if (row.locallySchedulable === false) {
        ElMessage.warning('跨服务任务不能在本页立刻执行')
        return
      }
      try {
        await ElMessageBox.confirm(
          `确定立刻执行「${row.name}」？\n不改变暂停/运行状态，结果可在「运行日志」查看。`,
          '立马执行',
          { type: 'warning', confirmButtonText: '立刻执行', cancelButtonText: '取消' }
        )
      } catch {
        return
      }
      row._runBusy = true
      try {
        const data = await runScheduledTaskNow(row.id)
        ElMessage.success(data?.message || '已触发立刻执行')
        await this.load()
      } catch (e) {
        ElMessage.error(e?.message || '立刻执行失败')
      } finally {
        row._runBusy = false
      }
    },
    openRuns(row) {
      this.runsTaskId = row.id
      this.runsTaskName = row.name || row.id
      this.runsPage = 1
      this.runsVisible = true
      this.loadRuns()
    },
    onRunsClosed() {
      this.runsTaskId = ''
      this.runsTaskName = ''
      this.runRows = []
      this.runsTotal = 0
    },
    async loadRuns() {
      if (!this.runsTaskId) return
      this.runsLoading = true
      try {
        const data = await fetchScheduledTaskRuns({
          taskId: this.runsTaskId,
          page: this.runsPage,
          pageSize: this.runsPageSize
        })
        this.runRows = Array.isArray(data?.items) ? data.items : []
        this.runsTotal = Number(data?.total) || 0
      } catch (e) {
        this.runRows = []
        this.runsTotal = 0
        ElMessage.error(e?.message || '加载运行日志失败')
      } finally {
        this.runsLoading = false
      }
    },
    onRunsPageChange(p) {
      this.runsPage = p
      this.loadRuns()
    },
    async openRunDetail(row) {
      if (!row?.id) return
      try {
        const data = await fetchScheduledTaskRunDetail(row.id)
        this.runDetail = data
        this.detailVisible = true
      } catch (e) {
        ElMessage.error(e?.message || '加载运行详情失败')
      }
    }
  }
}
</script>

<style scoped>
.scheduled-tasks-page {
  width: 100%;
  max-width: none;
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.st-workspace {
  flex: 1;
  min-width: 0;
  min-height: 0;
  overflow: hidden;
}
.st-search { width: 240px; }
.st-table { width: 100%; }
.st-error { color: var(--ops-danger); font-size: 13px; }
.st-form-hint { margin-top: 4px; font-size: 12px; color: var(--ops-text-muted); }
.st-form-warn { font-size: 12px; color: var(--ops-warning); line-height: 1.5; }
.st-mono-input :deep(input) {
  font-family: var(--ops-font-mono);
}
.st-last-run {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 8px;
}
.st-last-run__meta,
.st-muted {
  color: var(--ops-text-muted);
  font-size: 12px;
}
.st-runs-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 10px;
}
.st-runs-pager {
  margin-top: 10px;
  display: flex;
  justify-content: flex-end;
}
.st-detail__row {
  display: grid;
  grid-template-columns: 72px 1fr;
  gap: 8px;
  margin-bottom: 8px;
  font-size: 13px;
}
.st-detail__row > span {
  color: var(--ops-text-muted);
}
.st-detail__block {
  margin-top: 12px;
}
.st-detail__label {
  font-size: 12px;
  color: var(--ops-text-muted);
  margin-bottom: 6px;
}
.st-detail__pre {
  margin: 0;
  padding: 10px 12px;
  max-height: 360px;
  overflow: auto;
  background: #f5f7fa;
  border: 1px solid var(--ops-border, #d5dee8);
  border-radius: 6px;
  font-family: var(--ops-font-mono);
  font-size: 12px;
  white-space: pre-wrap;
  word-break: break-word;
}
@media (max-width: 900px) {
  .st-search { width: 100%; }
}
</style>
