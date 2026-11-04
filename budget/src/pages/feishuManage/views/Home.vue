<template>
  <FileVaultAuthShell
    class="fm-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="飞书管理"
    login-title="飞书管理登录"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="fm-root">
      <div v-if="!authenticated" class="fm-placeholder" />
      <template v-else>
        <header class="fm-topbar">
          <div class="fm-topbar-left">
            <h2 class="fm-title">飞书管理</h2>
            <span class="fm-subtitle">授权登录 · 连接自检 · 用户档案</span>
          </div>
          <div class="fm-topbar-right">
            <el-button :loading="loading" @click="reloadAll">刷新</el-button>
          </div>
        </header>

        <div v-if="!authIsManager" class="fm-forbidden">仅超级管理员可管理</div>

        <div v-else class="fm-layout">
          <div class="fm-tabs">
            <button
              type="button"
              class="fm-tab"
              :class="{ active: mainTab === 'overview' }"
              @click="mainTab = 'overview'"
            >
              连接与自检
            </button>
            <button
              type="button"
              class="fm-tab"
              :class="{ active: mainTab === 'users' }"
              @click="openUsersTab"
            >
              授权登录用户
            </button>
          </div>

          <div v-show="mainTab === 'overview'" v-loading="loading" class="fm-pane">
            <section class="fm-cards">
              <div class="fm-card">
                <div class="fm-card-label">登录开关</div>
                <div class="fm-card-value" :class="overview?.enabled ? 'ok' : 'bad'">
                  {{ overview?.enabled ? '已开启' : '已关闭' }}
                </div>
              </div>
              <div class="fm-card">
                <div class="fm-card-label">App 凭证</div>
                <div class="fm-card-value" :class="overview?.configured ? 'ok' : 'bad'">
                  {{ overview?.configured ? '已配置' : '未配置' }}
                </div>
              </div>
              <div class="fm-card">
                <div class="fm-card-label">授权用户</div>
                <div class="fm-card-value">{{ overview?.userCount ?? 0 }}</div>
              </div>
              <div class="fm-card wide">
                <div class="fm-card-label">回调地址（须与开发者后台一致）</div>
                <div class="fm-card-mono">{{ overview?.redirectUri || '—' }}</div>
              </div>
            </section>

            <section class="fm-block">
              <div class="fm-block-head">
                <h3>一键自检</h3>
                <el-button type="primary" :loading="diagnosing" @click="doDiagnose">运行自检</el-button>
              </div>
              <p class="fm-hint">
                对照社区常见做法：先验凭证与 token，再看回调/可用范围/权限是否齐。自检不会改飞书后台配置。
              </p>
              <div v-if="diagnoseResult" class="fm-diagnose-summary">
                <el-tag :type="diagnoseResult.ok ? 'success' : 'warning'" size="large">
                  {{ diagnoseResult.passed }}/{{ diagnoseResult.total }} 项通过
                </el-tag>
                <span v-if="diagnoseResult.hint" class="fm-hint-inline">{{ diagnoseResult.hint }}</span>
              </div>
              <el-table
                v-if="diagnoseChecks.length"
                :data="diagnoseChecks"
                border
                stripe
                size="small"
                class="fm-table"
              >
                <el-table-column prop="name" label="检查项" width="180" />
                <el-table-column label="结果" width="90">
                  <template #default="{ row }">
                    <el-tag :type="row.ok ? 'success' : 'danger'" size="small">
                      {{ row.ok ? '通过' : '未通过' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="detail" label="说明" min-width="320" show-overflow-tooltip />
              </el-table>
              <div v-else class="fm-empty">点击「运行自检」验证机器人/应用是否具备登录能力</div>
            </section>

            <section class="fm-block">
              <div class="fm-block-head">
                <h3>配置说明</h3>
              </div>
              <ol class="fm-steps">
                <li>开发者后台打开应用，确认 App ID / Secret 已写入本地 secrets（不进 Git）。</li>
                <li>安全设置 → 重定向 URL 添加当前回调地址（20029 几乎都是这里不一致）。</li>
                <li>权限管理申请用户信息相关权限；可用范围覆盖要登录的人（否则 20010 / 20027）。</li>
                <li>发布应用版本后，用登录页「飞书授权登录」验证整条链路。</li>
              </ol>
            </section>
          </div>

          <div v-show="mainTab === 'users'" v-loading="usersLoading" class="fm-pane">
            <p class="fm-ops-tip">
              运维说明：飞书登录必须绑定系统用户后才能进菜单权限；登录成功会把 open_id 写入系统用户，供推送/@人私信。改名以绑定为准，勿依赖同名。
            </p>
            <div class="fm-toolbar">
              <el-input
                v-model="userKeyword"
                clearable
                placeholder="姓名 / open_id / 邮箱 / 手机 / 工号"
                class="fm-search"
                @keyup.enter="loadUsers(1)"
              />
              <el-button type="primary" @click="loadUsers(1)">查询</el-button>
              <el-button :loading="opsLoading" @click="runAutoBind">按姓名自动绑定</el-button>
              <el-button :loading="opsLoading" @click="runSyncOpenIds">同步 open_id 到推送库</el-button>
            </div>
            <el-table :data="userRows" border stripe size="small" class="fm-table" empty-text="暂无飞书授权登录用户">
              <el-table-column label="头像" width="64">
                <template #default="{ row }">
                  <img v-if="row.avatarUrl" :src="row.avatarUrl" class="fm-avatar" alt="" />
                  <span v-else class="fm-avatar-fallback">{{ (row.name || '?').slice(0, 1) }}</span>
                </template>
              </el-table-column>
              <el-table-column prop="name" label="姓名" width="110" />
              <el-table-column prop="employeeNo" label="工号" width="100" show-overflow-tooltip />
              <el-table-column prop="email" label="邮箱" min-width="160" show-overflow-tooltip />
              <el-table-column prop="mobile" label="手机" width="120" show-overflow-tooltip />
              <el-table-column prop="openId" label="open_id" min-width="200" show-overflow-tooltip />
              <el-table-column prop="unionId" label="union_id" min-width="180" show-overflow-tooltip />
              <el-table-column prop="lastLoginAt" label="最近登录" width="160" />
              <el-table-column prop="vaultUsername" label="系统账号" width="120" show-overflow-tooltip />
              <el-table-column prop="roleLabel" label="角色" width="110" />
              <el-table-column label="操作" width="140" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="bindUser(row)">绑定</el-button>
                  <el-button
                    v-if="row.vaultUserId"
                    link
                    type="danger"
                    @click="unbindUser(row)"
                  >解绑</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="fm-pager">
              <el-pagination
                background
                layout="total, prev, pager, next"
                :total="userTotal"
                :page-size="userSize"
                :current-page="userPage"
                @current-change="loadUsers"
              />
            </div>
          </div>
        </div>
      </template>
    </div>
  </FileVaultAuthShell>
</template>

<script setup>
import { ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { FileVaultAuthShell } from '@fileVaultAuth'
import {
  fetchOverview,
  runDiagnose,
  fetchOauthUsers,
  bindOauthUser,
  unbindOauthUser,
  autoBindOauthByName,
  syncOauthOpenIds
} from '../api'

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const mainTab = ref('overview')
const loading = ref(false)
const overview = ref(null)
const diagnosing = ref(false)
const diagnoseResult = ref(null)
const diagnoseChecks = ref([])

const usersLoading = ref(false)
const opsLoading = ref(false)
const userKeyword = ref('')
const userRows = ref([])
const userPage = ref(1)
const userSize = ref(20)
const userTotal = ref(0)
let usersLoaded = false

async function onAuthReady() {
  if (authIsManager.value) {
    await reloadAll()
  }
}

async function reloadAll() {
  if (!authIsManager.value) return
  loading.value = true
  try {
    overview.value = await fetchOverview()
  } catch (e) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
  if (mainTab.value === 'users') {
    await loadUsers(userPage.value)
  }
}

async function doDiagnose() {
  diagnosing.value = true
  try {
    const data = await runDiagnose()
    diagnoseResult.value = data
    diagnoseChecks.value = data?.checks || []
    overview.value = {
      ...(overview.value || {}),
      ...(data?.status || {}),
      userCount: overview.value?.userCount
    }
    ElMessage.success(data?.ok ? '自检全部通过' : '自检完成，仍有未通过项')
  } catch (e) {
    ElMessage.error(e?.message || '自检失败')
  } finally {
    diagnosing.value = false
  }
}

async function openUsersTab() {
  mainTab.value = 'users'
  if (!usersLoaded) {
    await loadUsers(1)
  }
}

async function loadUsers(page = 1) {
  usersLoading.value = true
  userPage.value = page
  try {
    const data = await fetchOauthUsers({
      keyword: userKeyword.value,
      page,
      size: userSize.value
    })
    userRows.value = data?.rows || []
    userTotal.value = Number(data?.total || 0)
    usersLoaded = true
  } catch (e) {
    ElMessage.error(e?.message || '查询失败')
  } finally {
    usersLoading.value = false
  }
}

async function bindUser(row) {
  if (!row?.id) return
  try {
    const { value } = await ElMessageBox.prompt(
      `将飞书「${row.name || row.openId || row.id}」绑定到系统用户（填登录姓名）。绑定后继承该用户的门户角色与菜单。`,
      '绑定系统账号',
      {
        confirmButtonText: '绑定',
        cancelButtonText: '取消',
        inputValue: row.vaultUsername || row.name || '',
        inputPlaceholder: '系统用户姓名'
      }
    )
    const name = String(value || '').trim()
    if (!name) {
      ElMessage.warning('请填写系统用户姓名')
      return
    }
    await bindOauthUser(row.id, name)
    ElMessage.success('绑定成功')
    await loadUsers(userPage.value)
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '绑定失败')
  }
}

async function unbindUser(row) {
  if (!row?.id) return
  try {
    await ElMessageBox.confirm(
      `确定解绑飞书「${row.name || row.id}」与系统账号「${row.vaultUsername || row.vaultUserId}」？解绑后需重新绑定才能飞书登录。`,
      '解绑确认',
      { type: 'warning' }
    )
    await unbindOauthUser(row.id)
    ElMessage.success('已解绑')
    await loadUsers(userPage.value)
  } catch (e) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '解绑失败')
  }
}

async function runAutoBind() {
  opsLoading.value = true
  try {
    const data = await autoBindOauthByName()
    ElMessage.success(
      `自动绑定完成：成功 ${data?.bound ?? 0}，跳过 ${data?.skipped ?? 0}，冲突 ${data?.conflict ?? 0}`
    )
    await loadUsers(userPage.value)
  } catch (e) {
    ElMessage.error(e?.message || '自动绑定失败')
  } finally {
    opsLoading.value = false
  }
}

async function runSyncOpenIds() {
  opsLoading.value = true
  try {
    const data = await syncOauthOpenIds()
    ElMessage.success(`已同步 open_id：更新 ${data?.updated ?? 0}，跳过 ${data?.skipped ?? 0}`)
  } catch (e) {
    ElMessage.error(e?.message || '同步失败')
  } finally {
    opsLoading.value = false
  }
}
</script>

<style scoped>
.fm-root {
  height: 100%;
  min-height: 0;
  display: flex;
  flex-direction: column;
  background: #f5f0e6;
}
.fm-placeholder { flex: 1; }
.fm-topbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 14px 18px;
  border-bottom: 1px solid #e4d9c5;
  background: #faf6ee;
}
.fm-title {
  margin: 0;
  font-size: 18px;
  font-weight: 700;
  color: #2c2820;
}
.fm-subtitle {
  margin-left: 10px;
  font-size: 12px;
  color: #8a7f6c;
}
.fm-forbidden {
  margin: 24px;
  padding: 16px;
  border-radius: 10px;
  background: #fff7ed;
  color: #9a3412;
  border: 1px solid #fdba74;
}
.fm-layout {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
}
.fm-tabs {
  display: flex;
  gap: 4px;
  padding: 10px 16px 0;
  border-bottom: 1px solid #e4d9c5;
  background: #faf6ee;
}
.fm-tab {
  border: none;
  background: transparent;
  padding: 10px 14px;
  border-radius: 8px 8px 0 0;
  cursor: pointer;
  color: #6b6254;
  font-size: 13px;
}
.fm-tab.active {
  background: #fff;
  color: #1f4e79;
  font-weight: 600;
  box-shadow: 0 -1px 0 #fff;
}
.fm-pane {
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 16px 18px 24px;
  background: #fff;
}
.fm-cards {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}
.fm-card {
  border: 1px solid #ebe4d6;
  border-radius: 10px;
  padding: 12px 14px;
  background: #fcfaf6;
}
.fm-card.wide { grid-column: 1 / -1; }
.fm-card-label {
  font-size: 12px;
  color: #8a7f6c;
  margin-bottom: 6px;
}
.fm-card-value {
  font-size: 22px;
  font-weight: 700;
  color: #2c2820;
}
.fm-card-value.ok { color: #2f6b45; }
.fm-card-value.bad { color: #9b3b3b; }
.fm-card-mono {
  font-family: Consolas, 'Courier New', monospace;
  font-size: 13px;
  word-break: break-all;
  color: #334155;
}
.fm-block {
  border: 1px solid #ebe4d6;
  border-radius: 10px;
  padding: 14px;
  margin-bottom: 14px;
}
.fm-block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 8px;
}
.fm-block-head h3 {
  margin: 0;
  font-size: 15px;
}
.fm-hint {
  margin: 0 0 12px;
  font-size: 12px;
  color: #8a7f6c;
  line-height: 1.5;
}
.fm-hint-inline {
  margin-left: 10px;
  font-size: 12px;
  color: #6b6254;
}
.fm-diagnose-summary {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 10px;
}
.fm-empty {
  padding: 28px;
  text-align: center;
  color: #8a7f6c;
  font-size: 13px;
}
.fm-steps {
  margin: 0;
  padding-left: 18px;
  color: #4b5563;
  font-size: 13px;
  line-height: 1.7;
}
.fm-ops-tip {
  margin: 0 0 10px;
  padding: 8px 12px;
  border-radius: 6px;
  background: #f0f5fa;
  color: #334155;
  font-size: 13px;
  line-height: 1.55;
}
.fm-toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
  align-items: center;
}
.fm-search { max-width: 360px; flex: 1; min-width: 200px; }
.fm-table { width: 100%; }
.fm-pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
.fm-avatar {
  width: 32px;
  height: 32px;
  border-radius: 50%;
  object-fit: cover;
}
.fm-avatar-fallback {
  display: inline-flex;
  width: 32px;
  height: 32px;
  border-radius: 50%;
  align-items: center;
  justify-content: center;
  background: #e8eef5;
  color: #1f4e79;
  font-size: 13px;
  font-weight: 600;
}
@media (max-width: 900px) {
  .fm-cards { grid-template-columns: 1fr; }
}
</style>
