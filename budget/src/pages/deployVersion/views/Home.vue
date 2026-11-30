<template>
  <FileVaultAuthShell
    class="dv-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="版本中控"
    login-title="版本中控登录"
    :show-header="false"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="dv-root">
      <div v-if="!authenticated" class="dv-placeholder" />
      <template v-else>
        <header class="dv-topbar">
          <div class="dv-topbar-left">
            <el-tag size="small" effect="dark" type="success" class="dv-ui-badge">UI 831031</el-tag>
            <span class="dv-subtitle">切换 = 同步 release 文件并重启前后端 + Agent（约 1–3 分钟）</span>
          </div>
          <div class="dv-topbar-right">
            <el-button :loading="loading" @click="refreshAll">刷新</el-button>
            <el-button
              type="warning"
              plain
              :loading="rolling"
              :disabled="!lastSuccessVersion"
              @click="doRollback"
            >
              回滚到上次成功
            </el-button>
          </div>
        </header>

        <div v-loading="loading" class="dv-layout">
          <div v-if="lastSwitchNotice" class="dv-switch-done">
            <span class="dv-switch-done-icon">✓</span>
            <span>
              已{{ lastSwitchNotice.action === 'rollback' ? '回滚' : '切换' }}到
              <strong class="mono">{{ lastSwitchNotice.version }}</strong>
              <template v-if="lastSwitchNotice.fromVersion">
                （原 <span class="mono">{{ lastSwitchNotice.fromVersion }}</span>）
              </template>
              · 用时 {{ lastSwitchNotice.elapsedSec }} 秒
            </span>
            <span class="dv-switch-done-at">{{ lastSwitchNotice.at }}</span>
            <el-button link type="info" size="small" @click="lastSwitchNotice = null">关闭</el-button>
          </div>

          <section class="dv-summary">
            <div class="dv-stat" :class="{ 'dv-stat-flash': activeVersionFlash }">
              <div class="dv-stat-label">当前运行</div>
              <div class="dv-stat-value">{{ activeVersion || '—' }}</div>
            </div>
            <div class="dv-stat">
              <div class="dv-stat-label">上次成功</div>
              <div class="dv-stat-value ok">{{ lastSuccessVersion || '—' }}</div>
            </div>
            <div class="dv-stat wide">
              <div class="dv-stat-label">Agent 版本</div>
              <div class="dv-stat-value mono">{{ agentVersionText }}</div>
            </div>
          </section>

          <section v-if="switchProgress.visible" class="dv-switch-progress">
            <div class="dv-switch-progress-head">
              <div class="dv-card-title">
                {{ switchProgress.action === 'rollback' ? '回滚中' : '版本切换中' }}
                <span class="mono">→ {{ switchProgress.targetVersion }}</span>
              </div>
              <span class="dv-switch-elapsed">已等待 {{ switchProgress.elapsedSec }} 秒</span>
            </div>
            <el-progress
              :percentage="switchProgress.percent"
              :stroke-width="16"
              striped
              striped-flow
              :duration="12"
            />
            <div class="dv-progress-meta">
              <span class="dv-progress-stage">{{ switchProgress.stageLabel }}</span>
              <span v-if="switchProgress.percent < 100" class="dv-progress-eta">
                预计剩余约 {{ switchProgress.remainingSec }} 秒（总约 {{ switchProgress.estimatedSec }} 秒）
              </span>
              <span v-else class="dv-progress-eta ok">已完成</span>
            </div>
            <p v-if="!switchProgress.backendUp" class="dv-progress-hint">
              后端正在重启，短暂无法连接属正常现象。
            </p>
          </section>

          <section class="dv-health" v-if="status">
            <div class="dv-card-title">健康检查</div>
            <div class="dv-health-grid">
              <div class="dv-health-item">
                <span>Agent :18081</span>
                <el-tag :type="healthOk(status.agentHealth) ? 'success' : 'danger'" size="small">
                  {{ healthLabel(status.agentHealth) }}
                </el-tag>
              </div>
              <div class="dv-health-item">
                <span>Executor :18080</span>
                <el-tag :type="healthOk(status.executorHealth) ? 'success' : 'danger'" size="small">
                  {{ healthLabel(status.executorHealth) }}
                </el-tag>
              </div>
            </div>
          </section>

          <section class="dv-table-wrap">
            <div class="dv-card-title">版本列表（按构建时间倒序）</div>
            <div v-if="!releases.length" class="dv-empty-hint">
              本地暂无已登记版本。每次 <code>win-run.bat</code> 成功后会自动登记一条；也可手动运行
              <code>部署脚本/scripts/register-local-deploy-version.ps1</code>
            </div>
            <el-table
              v-else
              :data="releases"
              stripe
              border
              size="small"
              height="360"
              :default-sort="{ prop: 'builtAt', order: 'descending' }"
            >
              <el-table-column prop="version" label="版本号" min-width="220">
                <template #default="{ row }">
                  <span class="mono">{{ row.version }}</span>
                  <el-tag v-if="row.isActive" size="small" type="success" class="dv-tag">当前</el-tag>
                  <el-tag v-if="row.isLastSuccess" size="small" type="warning" class="dv-tag">上次成功</el-tag>
                  <el-tag v-if="row.markStatus === 'success'" size="small" type="success" class="dv-tag">已标成功</el-tag>
                  <el-tag v-if="row.markStatus === 'failed'" size="small" type="danger" class="dv-tag">已标失败</el-tag>
                </template>
              </el-table-column>
              <el-table-column
                prop="builtAt"
                label="构建时间"
                min-width="160"
                sortable
                :sort-method="compareBuiltAt"
                :sort-orders="['descending', 'ascending']"
              />
              <el-table-column prop="gitCommit" label="Git" width="90">
                <template #default="{ row }">
                  <span class="mono">{{ shortSha(row.gitCommit) }}</span>
                </template>
              </el-table-column>
              <el-table-column label="已上传Git" width="100">
                <template #default="{ row }">
                  <span v-if="row.gitFilesUploaded === true" class="dv-git-yes">是</span>
                  <span v-else-if="row.gitFilesUploaded === false" class="dv-git-no">否</span>
                  <span v-else>—</span>
                </template>
              </el-table-column>
              <el-table-column prop="builtBy" label="构建者" width="100" />
              <el-table-column label="组件" width="180">
                <template #default="{ row }">
                  <el-tag v-if="row.hasFrontend" size="small">前端</el-tag>
                  <el-tag v-if="row.hasBackend" size="small" type="info">后端</el-tag>
                  <el-tag v-if="row.hasAgent" size="small" type="warning">Agent</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="320" fixed="right">
                <template #default="{ row }">
                  <el-button
                    link
                    type="success"
                    :loading="marking === row.version + ':ok'"
                    @click="doMarkSuccess(row.version)"
                  >
                    标成功
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    :loading="marking === row.version + ':fail'"
                    @click="doMarkFailed(row.version)"
                  >
                    标失败
                  </el-button>
                  <el-button
                    link
                    type="primary"
                    :disabled="row.isActive"
                    :loading="activating === row.version"
                    @click="doActivate(row.version, false)"
                  >
                    切换
                  </el-button>
                  <el-button
                    link
                    type="danger"
                    :loading="deleting === row.version"
                    @click="doDelete(row.version, row.isActive)"
                  >
                    删除
                  </el-button>
                </template>
              </el-table-column>
            </el-table>
          </section>

          <section class="dv-jobs" v-if="jobs.length">
            <div class="dv-card-title">最近操作</div>
            <el-table :data="jobs" size="small" border stripe max-height="200">
              <el-table-column prop="at" label="时间" width="170" />
              <el-table-column prop="action" label="动作" width="120" />
              <el-table-column prop="version" label="版本" min-width="200" />
              <el-table-column prop="status" label="状态" width="90" />
              <el-table-column prop="operator" label="操作人" width="100" />
              <el-table-column prop="message" label="备注" min-width="160" show-overflow-tooltip />
            </el-table>
          </section>

          <section class="dv-notify" v-loading="notifyLoading">
            <div class="dv-card-title">
              部署私信通知
              <el-tag
                size="small"
                :type="notifyConfig.environmentIsUbuntuProd ? 'success' : 'info'"
                class="dv-tag"
              >
                {{ notifyConfig.environmentIsUbuntuProd ? '当前：Ubuntu 正式（会发）' : '当前：非 Ubuntu（切换不发）' }}
              </el-tag>
              <el-tag
                size="small"
                :type="notifyConfig.dmReady ? 'success' : 'danger'"
                class="dv-tag"
              >
                {{ notifyConfig.dmReady ? '私信凭证就绪' : '缺 feishu.dm 凭证' }}
              </el-tag>
            </div>
            <p class="dv-notify-hint">
              每次在 <strong>Ubuntu 正式环境</strong>完成「切换 / 回滚」后，飞书机器人私信通知下列人员。
              同一批收件人也会收到端口保活告警：正式机上有端口没在听，掉线当次私信，持续未恢复每 30 分钟再报一次。
              收件人来自人员库，须已绑定飞书 open_id。本地 Windows 不发这两类正式私信，可用「测试私信」联调。
            </p>
            <div class="dv-notify-form">
              <div class="dv-notify-row">
                <span class="dv-notify-label">启用</span>
                <el-switch v-model="notifyForm.enabled" />
              </div>
              <div class="dv-notify-row">
                <span class="dv-notify-label">收件人</span>
                <el-select
                  v-model="notifyForm.recipientUsernames"
                  multiple
                  filterable
                  clearable
                  collapse-tags
                  collapse-tags-tooltip
                  placeholder="选择人员（可多选）"
                  style="flex: 1; min-width: 280px"
                >
                  <el-option
                    v-for="p in notifyPersons"
                    :key="p.username"
                    :label="personLabel(p)"
                    :value="p.username"
                  />
                </el-select>
              </div>
              <div class="dv-notify-actions">
                <el-button type="primary" :loading="notifySaving" @click="saveNotify">保存配置</el-button>
                <el-button :loading="notifyTesting" @click="testNotify">测试私信</el-button>
                <el-button
                  type="warning"
                  plain
                  :loading="notifyResending"
                  :disabled="!activeVersion"
                  @click="resendDeployNotify"
                >
                  补发当前版本私信
                </el-button>
                <el-button link @click="loadNotifyConfig">刷新</el-button>
              </div>
              <p class="dv-notify-hint">
                说明：用 <code>ubuntu-run</code> 脚本部署成功后也会发私信（后端启动时消费 pending）。
                若刚才脚本部署未收到，可点「补发当前版本私信」。
              </p>
            </div>
            <ul v-if="notifyResolved.length" class="dv-notify-status">
              <li v-for="r in notifyResolved" :key="r.username">
                <span class="mono">{{ r.username }}</span>
                —
                <span :class="r.status === 'ok' ? 'ok' : 'bad'">{{ r.hint }}</span>
              </li>
            </ul>
          </section>
        </div>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script>
import { FileVaultAuthShell, isManager as readIsManager } from '@fileVaultAuth'
import {
  fetchDeployOverview,
  activateDeployVersion,
  rollbackDeployVersion,
  markDeployVersionSuccess,
  markDeployVersionFailed,
  deleteDeployVersion,
  waitDeployActivateComplete,
  fetchDeployNotifyConfig,
  saveDeployNotifyConfig,
  notifyDeployDeployed,
  testDeployNotify,
  DEPLOY_SWITCH_ESTIMATE_SEC
} from '../api'

function releaseSortMillis(row) {
  const parsed = Date.parse(row && row.builtAt ? row.builtAt : '')
  if (!Number.isNaN(parsed)) return parsed
  return versionChronologyRank(row && row.version)
}

/** 月+日+序号。字符串比较会把 923001 排在 1012001 前面。 */
function versionChronologyRank(version) {
  const matched = String(version || '').match(/^(\d{1,2})(\d{2})(\d{3})$/)
  if (!matched) return 0
  const month = Number(matched[1])
  const day = Number(matched[2])
  const seq = Number(matched[3])
  if (month < 1 || month > 12 || day < 1 || day > 31) return 0
  return Date.UTC(2000, month - 1, day, 0, 0, seq)
}

function compareReleaseNewestFirst(a, b) {
  const byTime = releaseSortMillis(b) - releaseSortMillis(a)
  if (byTime !== 0) return byTime
  return versionChronologyRank(b && b.version) - versionChronologyRank(a && a.version)
}

export default {
  name: 'DeployVersionHome',
  components: { FileVaultAuthShell },
  data() {
    return {
      authenticated: false,
      authUsername: '',
      authIsManager: false,
      loading: false,
      rolling: false,
      activating: '',
      marking: '',
      deleting: '',
      overview: null,
      status: null,
      switchProgress: {
        visible: false,
        action: 'switch',
        targetVersion: '',
        percent: 0,
        stageLabel: '',
        elapsedSec: 0,
        remainingSec: DEPLOY_SWITCH_ESTIMATE_SEC,
        estimatedSec: DEPLOY_SWITCH_ESTIMATE_SEC,
        backendUp: true
      },
      switchStartedAt: 0,
      switchTickTimer: null,
      switchFromVersion: '',
      lastSwitchNotice: null,
      activeVersionFlash: false,
      activeVersionFlashTimer: null,
      notifyLoading: false,
      notifySaving: false,
      notifyTesting: false,
      notifyConfig: {
      notifyResending: false,
        environmentIsUbuntuProd: false,
        dmReady: false
      },
      notifyForm: {
        enabled: true,
        recipientUsernames: []
      },
      notifyPersons: [],
      notifyResolved: []
    }
  },
  computed: {
    activeVersion() {
      return this.overview?.activeVersion || ''
    },
    lastSuccessVersion() {
      return this.overview?.lastSuccessVersion || ''
    },
    releases() {
      const rows = Array.isArray(this.overview?.releases) ? this.overview.releases.slice() : []
      rows.sort((a, b) => compareReleaseNewestFirst(a, b))
      return rows
    },
    jobs() {
      return Array.isArray(this.overview?.recentJobs) ? this.overview.recentJobs : []
    },
    agentVersionText() {
      const v = this.overview?.agentDeployVersion
      if (!v || typeof v !== 'object') return '—'
      return v.version || JSON.stringify(v)
    }
  },
  watch: {
    authenticated(ok) {
      if (ok) this.syncAuthFromSession()
    },
  },
  beforeUnmount() {
    this.clearSwitchTick()
    this.clearActiveFlash()
  },
  mounted() {
    if (this.authenticated) this.syncAuthFromSession()
  },
  methods: {
    syncAuthFromSession() {
      const mgr = readIsManager()
      if (mgr) this.authIsManager = true
      if (this.authenticated) this.refreshAll()
    },
    onAuthReady(payload) {
      this.authUsername = payload?.username || this.authUsername
      this.authIsManager = !!(payload?.isManager ?? readIsManager())
      if (this.authenticated) this.refreshAll()
    },
    async refreshAll() {
      this.loading = true
      try {
        const overview = await fetchDeployOverview()
        this.overview = overview
        this.status = {
          activeVersion: overview?.activeVersion,
          lastSuccessVersion: overview?.lastSuccessVersion,
          manifest: overview?.manifest || {},
          agentHealth: overview?.agentHealth,
          executorHealth: overview?.executorHealth,
          environment: overview?.environment
        }
        await this.loadNotifyConfig()
      } catch (e) {
        this.$message.error(e.message || '加载失败')
      } finally {
        this.loading = false
      }
    },
    personLabel(p) {
      if (!p) return ''
      return p.hasOpenId ? p.username : `${p.username}（未绑飞书）`
    },
    async loadNotifyConfig() {
      this.notifyLoading = true
      try {
        const data = await fetchDeployNotifyConfig()
        this.notifyConfig = data || {}
        this.notifyForm = {
          enabled: data?.enabled !== false,
          recipientUsernames: Array.isArray(data?.recipientUsernames)
            ? data.recipientUsernames.slice()
            : []
        }
        this.notifyPersons = Array.isArray(data?.persons) ? data.persons : []
        this.notifyResolved = Array.isArray(data?.resolvedRecipients) ? data.resolvedRecipients : []
      } catch (e) {
        // 配置区失败不阻断主列表
        console.warn(e)
      } finally {
        this.notifyLoading = false
      }
    },
    async saveNotify() {
      this.notifySaving = true
      try {
        const data = await saveDeployNotifyConfig({
          enabled: !!this.notifyForm.enabled,
          recipientUsernames: this.notifyForm.recipientUsernames || []
        })
        this.notifyConfig = data || this.notifyConfig
        this.notifyForm = {
          enabled: data?.enabled !== false,
          recipientUsernames: Array.isArray(data?.recipientUsernames)
            ? data.recipientUsernames.slice()
            : []
        }
        this.notifyPersons = Array.isArray(data?.persons) ? data.persons : this.notifyPersons
        this.notifyResolved = Array.isArray(data?.resolvedRecipients) ? data.resolvedRecipients : []
        this.$message.success('部署私信配置已保存')
      } catch (e) {
        this.$message.error(e.message || '保存失败')
      } finally {
        this.notifySaving = false
      }
    },
    async testNotify() {
      this.notifyTesting = true
      try {
        const data = await testDeployNotify()
        const sent = data?.sent ?? 0
        const expected = data?.expected ?? 0
        this.$message.success(`测试私信已发送 ${sent}/${expected}`)
      } catch (e) {
        this.$message.error(e.message || '测试失败')
      } finally {
        this.notifyTesting = false
      }
    },
    findReleaseBuiltAt(version) {
      if (!version) return ''
      const row = (this.releases || []).find((r) => r && r.version === version)
      return row && row.builtAt ? String(row.builtAt) : ''
    },
    async resendDeployNotify() {
      const version = this.activeVersion
      if (!version) {
        this.$message.warning('当前无运行版本')
        return
      }
      if (!this.notifyConfig.environmentIsUbuntuProd) {
        this.$message.warning('当前不是 Ubuntu 正式环境，补发不会真正发送')
      }
      let gitUploaded
      try {
        gitUploaded = await this.confirmGitUploaded(version)
      } catch (e) {
        if (e?.code === 'USER_ABORT') return
        this.$message.error(e?.message || '已取消')
        return
      }
      this.notifyResending = true
      try {
        this.pendingGitFilesUploaded = gitUploaded
        this.switchFromVersion = this.switchFromVersion || ''
        await this.fireDeployNotify('switch', version)
        if (this.notifyConfig.environmentIsUbuntuProd) {
          this.$message.success(`已请求补发私信（版本 ${version}）`)
        } else {
          this.$message.info('已调用补发接口；非 Ubuntu 正式环境会被跳过')
        }
      } catch (e) {
        this.$message.error(e.message || '补发失败')
      } finally {
        this.notifyResending = false
        this.pendingGitFilesUploaded = null
      }
    },
    findReleaseGitUploaded(version) {
      if (!version) return null
      const row = (this.releases || []).find((r) => r && r.version === version)
      if (!row || row.gitFilesUploaded === undefined || row.gitFilesUploaded === null) return null
      return !!row.gitFilesUploaded
    },
    /** 切换/回滚前确认 Git 上传状态，写入私信；关闭对话框则中止操作 */
    async confirmGitUploaded(version) {
      const known = this.findReleaseGitUploaded(version)
      let tip = '请确认本次部署相关文件是否已全部上传 Git（将写入飞书私信提醒）。'
      if (known === true) {
        tip = '构建记录显示：当时工作区干净且已推送。请再确认是否「已全部上传」。'
      } else if (known === false) {
        tip = '构建记录显示：当时有未提交或未推送改动。请再确认是否「未上传」。'
      }
      try {
        await this.$confirm(tip, 'Git 上传确认', {
          type: 'warning',
          distinguishCancelAndClose: true,
          confirmButtonText: '已全部上传',
          cancelButtonText: '未上传'
        })
        return true
      } catch (action) {
        if (action === 'cancel') return false
        const err = new Error('已取消')
        err.code = 'USER_ABORT'
        throw err
      }
    },
    async fireDeployNotify(action, version) {
      try {
        const fromVersion = this.switchFromVersion || ''
        let gitFilesUploaded = this.pendingGitFilesUploaded
        if (gitFilesUploaded === null || gitFilesUploaded === undefined) {
          gitFilesUploaded = this.findReleaseGitUploaded(version)
        }
        const data = await notifyDeployDeployed({
          action: action === 'rollback' ? 'rollback' : 'switch',
          version,
          fromVersion,
          fromBuiltAt: this.findReleaseBuiltAt(fromVersion),
          gitFilesUploaded
        })
        if (data?.skipped) {
          console.warn('部署私信跳过', data.reason || data)
          // 本地 Windows 中控本来就不发，勿打扰；正式环境跳过（无收件人等）要提示
          if (this.notifyConfig?.environmentIsUbuntuProd) {
            this.$message.warning(`部署私信未发送：${data.reason || '已跳过'}`)
          }
        } else if (data?.queued) {
          console.info('部署私信已入队', data)
        }
      } catch (e) {
        console.warn('部署私信跳过/失败', e)
        this.$message.warning(e?.message || '部署私信调用失败')
      } finally {
        this.pendingGitFilesUploaded = null
      }
    },
    compareBuiltAt(a, b) {
      return compareReleaseNewestFirst(b, a)
    },
    shortSha(v) {
      const s = String(v || '')
      return s.length > 8 ? s.slice(0, 8) : s || '—'
    },
    healthOk(h) {
      return h && h.ok !== false && !h.error
    },
    healthLabel(h) {
      if (!h) return '未知'
      if (h.error) return '异常'
      return h.ok === false ? '异常' : '正常'
    },
    beginSwitchProgress(targetVersion, action = 'switch') {
      this.clearSwitchTick()
      this.switchFromVersion = this.activeVersion || ''
      this.lastSwitchNotice = null
      this.clearActiveFlash()
      this.switchStartedAt = Date.now()
      this.switchProgress = {
        visible: true,
        action,
        targetVersion,
        percent: 0,
        stageLabel: '已提交，准备同步…',
        elapsedSec: 0,
        remainingSec: DEPLOY_SWITCH_ESTIMATE_SEC,
        estimatedSec: DEPLOY_SWITCH_ESTIMATE_SEC,
        backendUp: true
      }
      this.switchTickTimer = setInterval(() => this.tickSwitchProgress(), 1000)
    },
    tickSwitchProgress() {
      if (!this.switchProgress.visible || !this.switchStartedAt) return
      const elapsedMs = Date.now() - this.switchStartedAt
      const estimatedMs = DEPLOY_SWITCH_ESTIMATE_SEC * 1000
      const elapsedSec = Math.floor(elapsedMs / 1000)
      const remainingSec = Math.max(0, Math.ceil((estimatedMs - elapsedMs) / 1000))
      const percent = this.switchProgress.percent >= 100
        ? 100
        : Math.min(95, Math.round((elapsedMs / estimatedMs) * 100))
      this.switchProgress = {
        ...this.switchProgress,
        elapsedSec,
        remainingSec,
        percent
      }
    },
    clearSwitchTick() {
      if (this.switchTickTimer) {
        clearInterval(this.switchTickTimer)
        this.switchTickTimer = null
      }
    },
    updateSwitchProgress(payload) {
      if (!payload) return
      this.switchProgress = {
        ...this.switchProgress,
        visible: true,
        percent: payload.percent ?? this.switchProgress.percent,
        stageLabel: payload.stageLabel ?? this.switchProgress.stageLabel,
        elapsedSec: payload.elapsedSec ?? this.switchProgress.elapsedSec,
        remainingSec: payload.remainingSec ?? this.switchProgress.remainingSec,
        estimatedSec: payload.estimatedSec ?? this.switchProgress.estimatedSec,
        backendUp: payload.backendUp !== false
      }
    },
    endSwitchProgress() {
      this.clearSwitchTick()
      this.switchStartedAt = 0
      this.switchProgress = { ...this.switchProgress, visible: false }
    },
    clearActiveFlash() {
      if (this.activeVersionFlashTimer) {
        clearTimeout(this.activeVersionFlashTimer)
        this.activeVersionFlashTimer = null
      }
      this.activeVersionFlash = false
    },
    flashActiveVersion() {
      this.clearActiveFlash()
      this.activeVersionFlash = true
      this.activeVersionFlashTimer = setTimeout(() => {
        this.activeVersionFlash = false
        this.activeVersionFlashTimer = null
      }, 6000)
    },
    markSwitchDone(targetVersion, action = 'switch') {
      const elapsedSec = this.switchProgress.elapsedSec || 0
      const now = new Date()
      const at = `${now.getHours().toString().padStart(2, '0')}:${now.getMinutes().toString().padStart(2, '0')}:${now.getSeconds().toString().padStart(2, '0')}`
      this.lastSwitchNotice = {
        version: targetVersion,
        fromVersion: this.switchFromVersion,
        elapsedSec,
        action,
        at
      }
      this.flashActiveVersion()
    },
    async finishSwitchWait(targetVersion, action) {
      await this.waitSwitchComplete(targetVersion)
      this.updateSwitchProgress({
        percent: 100,
        remainingSec: 0,
        stageLabel: action === 'rollback' ? '回滚完成' : '切换完成'
      })
      await this.fireDeployNotify(action, targetVersion)
      await new Promise((r) => setTimeout(r, 1500))
      this.markSwitchDone(targetVersion, action)
    },
    waitSwitchComplete(targetVersion) {
      return waitDeployActivateComplete(targetVersion, {
        onProgress: (p) => this.updateSwitchProgress(p)
      })
    },
    async doActivate(version, agentOnly) {
      const label = agentOnly ? '仅 Agent' : '全量'
      try {
        await this.$confirm(`确认${label}切换到版本 ${version}？`, '版本切换', { type: 'warning' })
      } catch {
        return
      }
      this.activating = agentOnly ? version + ':agent' : version
      let gitUploaded
      try {
        gitUploaded = await this.confirmGitUploaded(version)
      } catch (e) {
        if (e?.code === 'USER_ABORT') return
        this.$message.error(e?.message || '已取消')
        return
      }
      this.pendingGitFilesUploaded = gitUploaded
      this.activating = agentOnly ? version + ':agent' : version
      try {
        const result = await activateDeployVersion(version, agentOnly)
        if (result?.pending) {
          this.beginSwitchProgress(version, 'switch')
          await this.finishSwitchWait(version, 'switch')
        } else {
          this.switchFromVersion = this.activeVersion || ''
          await this.fireDeployNotify('switch', version)
          this.markSwitchDone(version, 'switch')
        }
        this.$message.success(`已切换到 ${version}（用时 ${this.lastSwitchNotice?.elapsedSec ?? '—'} 秒）`)
        await this.refreshAll()
      } catch (e) {
        this.$message.error(e.message || '切换失败')
      } finally {
        this.endSwitchProgress()
        this.activating = ''
        this.pendingGitFilesUploaded = null
      }
    },
    async doRollback() {
      if (!this.lastSuccessVersion) return
      try {
        await this.$confirm(`确认回滚到上次成功版本 ${this.lastSuccessVersion}？`, '回滚', { type: 'warning' })
      } catch {
        return
      }
      const target = this.lastSuccessVersion
      let gitUploaded
      try {
        gitUploaded = await this.confirmGitUploaded(target)
      } catch (e) {
        if (e?.code === 'USER_ABORT') return
        this.$message.error(e?.message || '已取消')
        return
      }
      this.pendingGitFilesUploaded = gitUploaded
      this.rolling = true
      try {
        const result = await rollbackDeployVersion()
        if (result?.pending && target) {
          this.beginSwitchProgress(target, 'rollback')
          await this.finishSwitchWait(target, 'rollback')
        } else if (target) {
          this.switchFromVersion = this.activeVersion || ''
          await this.fireDeployNotify('rollback', target)
          this.markSwitchDone(target, 'rollback')
        }
        this.$message.success(`已回滚到 ${target}（用时 ${this.lastSwitchNotice?.elapsedSec ?? '—'} 秒）`)
        await this.refreshAll()
      } catch (e) {
        this.$message.error(e.message || '回滚失败')
      } finally {
        this.endSwitchProgress()
        this.rolling = false
        this.pendingGitFilesUploaded = null
      }
    },
    async doMarkSuccess(version) {
      try {
        await this.$confirm(`将 ${version} 标记为「成功」？会更新「上次成功」指针。`, '标记成功', { type: 'info' })
      } catch {
        return
      }
      this.marking = version + ':ok'
      try {
        await markDeployVersionSuccess(version)
        this.$message.success('已标记为成功')
        await this.refreshAll()
      } catch (e) {
        this.$message.error(e.message || '标记失败')
      } finally {
        this.marking = ''
      }
    },
    async doMarkFailed(version) {
      try {
        await this.$confirm(`将 ${version} 标记为「失败」？`, '标记失败', { type: 'warning' })
      } catch {
        return
      }
      this.marking = version + ':fail'
      try {
        await markDeployVersionFailed(version)
        this.$message.success('已标记为失败')
        await this.refreshAll()
      } catch (e) {
        this.$message.error(e.message || '标记失败')
      } finally {
        this.marking = ''
      }
    },
    async doDelete(version, isActive) {
      const extra = isActive ? '（当前运行版本，删除后会清空当前指针）' : ''
      try {
        await this.$confirm(`确认删除版本 ${version}？此操作不可恢复。${extra}`, '删除版本', { type: 'warning' })
      } catch {
        return
      }
      this.deleting = version
      try {
        await deleteDeployVersion(version)
        this.$message.success('已删除')
        await this.refreshAll()
      } catch (e) {
        this.$message.error(e.message || '删除失败')
      } finally {
        this.deleting = ''
      }
    }
  }
}
</script>

<style scoped>
.dv-root { display: flex; flex-direction: column; height: 100%; min-height: 0; background: #f5f0e6; }
.dv-placeholder { flex: 1; }
.dv-topbar {
  display: flex; align-items: center; justify-content: space-between;
  padding: 16px 20px 12px; border-bottom: 1px solid #e8dfd0; background: #faf6ee;
}
.dv-title { font-size: 18px; font-weight: 600; margin: 0; }
.dv-ui-badge { margin-left: 10px; vertical-align: middle; font-family: ui-monospace, Consolas, monospace; }
.dv-subtitle { font-size: 12px; color: #8a7f6f; margin-left: 12px; }
.dv-switch-done {
  display: flex; align-items: center; flex-wrap: wrap; gap: 8px 12px;
  background: #eef8ea; border: 1px solid #b8ddb0; border-radius: 8px;
  padding: 10px 14px; margin-bottom: 12px; font-size: 13px; color: #3d6b35;
  animation: dv-done-in 0.35s ease-out;
}
.dv-switch-done-icon {
  display: inline-flex; align-items: center; justify-content: center;
  width: 22px; height: 22px; border-radius: 50%; background: #67a35f; color: #fff;
  font-weight: 700; font-size: 13px; flex-shrink: 0;
}
.dv-switch-done-at { color: #7a9a72; font-size: 12px; margin-left: auto; }
.dv-stat-flash {
  border-color: #67a35f !important;
  box-shadow: 0 0 0 3px rgba(103, 163, 95, 0.25);
  animation: dv-flash 1.2s ease-in-out 3;
}
@keyframes dv-done-in {
  from { opacity: 0; transform: translateY(-6px); }
  to { opacity: 1; transform: translateY(0); }
}
@keyframes dv-flash {
  0%, 100% { box-shadow: 0 0 0 3px rgba(103, 163, 95, 0.25); }
  50% { box-shadow: 0 0 0 6px rgba(103, 163, 95, 0.45); }
}
.dv-topbar-right { display: flex; gap: 8px; }
.dv-forbidden { padding: 40px; text-align: center; color: #c45656; }
.dv-layout { flex: 1; min-height: 0; overflow: auto; padding: 16px 20px 24px; }
.dv-summary { display: flex; gap: 12px; flex-wrap: wrap; margin-bottom: 16px; }
.dv-stat {
  background: #fff; border: 1px solid #e8dfd0; border-radius: 8px;
  padding: 12px 16px; min-width: 200px;
}
.dv-stat.wide { flex: 1; min-width: 280px; }
.dv-stat-label { font-size: 12px; color: #8a7f6f; margin-bottom: 4px; }
.dv-stat-value { font-size: 15px; font-weight: 600; word-break: break-all; }
.dv-stat-value.ok { color: #67a35f; }
.mono { font-family: ui-monospace, Consolas, monospace; font-size: 12px; }
.dv-switch-progress {
  background: linear-gradient(180deg, #fff 0%, #faf6ee 100%);
  border: 1px solid #d4c4a8; border-radius: 8px;
  padding: 14px 16px 16px; margin-bottom: 16px;
  box-shadow: 0 2px 8px rgba(120, 90, 40, 0.08);
}
.dv-switch-progress-head {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; margin-bottom: 10px;
}
.dv-switch-elapsed { font-size: 12px; color: #8a7f6f; white-space: nowrap; }
.dv-progress-meta {
  display: flex; align-items: center; justify-content: space-between;
  gap: 12px; margin-top: 10px; font-size: 13px;
}
.dv-progress-stage { color: #5c5346; font-weight: 500; }
.dv-progress-eta { color: #8a7f6f; white-space: nowrap; }
.dv-progress-eta.ok { color: #67a35f; font-weight: 600; }
.dv-progress-hint {
  margin: 10px 0 0; font-size: 12px; color: #b88230; line-height: 1.5;
}
.dv-health, .dv-table-wrap, .dv-jobs, .dv-notify {
  background: #fff; border: 1px solid #e8dfd0; border-radius: 8px;
  padding: 12px 16px 16px; margin-bottom: 16px;
}
.dv-card-title { font-weight: 600; margin-bottom: 10px; }
.dv-notify-hint {
  font-size: 12px; color: #8a7f6f; line-height: 1.6; margin: 0 0 12px;
}
.dv-notify-form { display: flex; flex-direction: column; gap: 12px; }
.dv-notify-row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.dv-notify-label { width: 56px; flex-shrink: 0; font-size: 13px; color: #5c5346; }
.dv-notify-actions { display: flex; gap: 8px; flex-wrap: wrap; padding-left: 68px; }
.dv-notify-status {
  margin: 12px 0 0; padding-left: 68px; font-size: 12px; color: #8a7f6f;
  list-style: disc;
}
.dv-notify-status .ok { color: #67a35f; }
.dv-notify-status .bad { color: #c45656; }
.dv-health-grid { display: flex; gap: 24px; flex-wrap: wrap; }
.dv-git-yes { color: #67a35f; font-weight: 600; }
.dv-git-no { color: #c45656; font-weight: 600; }
.dv-health-item { display: flex; align-items: center; gap: 10px; font-size: 13px; }
.dv-tag { margin-left: 6px; vertical-align: middle; }
.dv-empty-hint {
  font-size: 13px; color: #8a7f6f; line-height: 1.6; padding: 8px 0 12px;
}
.dv-empty-hint code { font-family: ui-monospace, Consolas, monospace; font-size: 12px; }
</style>
