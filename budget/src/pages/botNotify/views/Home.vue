<template>
  <FileVaultAuthShell
    class="bn-paper-theme"
    v-model:authenticated="authenticated"
    v-model:username="authUsername"
    v-model:is-manager="authIsManager"
    title="机器人配置"
    login-title="机器人配置登录"
    :show-permission="false"
    :show-audit="false"
    :show-page-admin-grant="false"
    @ready="onAuthReady"
  >
    <div class="bn-root">
      <div v-if="!authenticated" class="bn-placeholder" />
      <template v-else>
        <header class="bn-topbar">
          <div class="bn-topbar-left">
            <h2 class="bn-title">飞书机器人配置</h2>
            <span class="bn-subtitle">机器人 · 推送群 · 推送人 · 模板，全部存数据库</span>
          </div>
          <div class="bn-topbar-right">
            <el-button :loading="loading" @click="load">刷新</el-button>
          </div>
        </header>

        <div v-if="!authIsManager" class="bn-forbidden">仅超级管理员可配置</div>

        <div v-else v-loading="loading" class="bn-layout">
          <div class="bn-tabs">
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'bots' }"
              @click="mainTab = 'bots'"
            >
              机器人
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'chats' }"
              @click="mainTab = 'chats'"
            >
              推送群库
            </button>
            <button
              type="button"
              class="bn-tab"
              :class="{ active: mainTab === 'persons' }"
              @click="mainTab = 'persons'"
            >
              推送人库
            </button>
          </div>

          <!-- 机器人 -->
          <div v-show="mainTab === 'bots'" class="bn-pane">
            <aside class="bn-bot-aside">
              <button type="button" class="bn-add-btn" @click="openCreateBot">＋ 新增机器人</button>
              <button
                v-for="b in bots"
                :key="b.id"
                type="button"
                class="bn-bot-card"
                :class="{ active: activeBotId === b.id }"
                @click="selectBot(b.id)"
              >
                <div class="bn-bot-card-title">{{ b.name }}</div>
                <div class="bn-bot-card-purpose">{{ b.purpose || '—' }}</div>
                <div class="bn-bot-card-meta">
                  <el-tag size="small" :type="b.enabled ? 'success' : 'info'">
                    {{ b.enabled ? '已开启' : '已关闭' }}
                  </el-tag>
                  <el-tag v-if="b.featureCode" size="small" type="warning">
                    {{ featureLabel(b.featureCode) }}
                  </el-tag>
                </div>
              </button>
            </aside>

            <main v-if="currentBot" class="bn-main">
              <div class="bn-card">
                <div class="bn-card-head">
                  <div class="bn-card-title">基础信息</div>
                  <div class="bn-card-actions">
                    <el-button type="danger" plain :loading="deleting" @click="removeBot">删除</el-button>
                    <el-button type="primary" :loading="saving" @click="saveCurrentBot">保存</el-button>
                  </div>
                </div>
                <div class="bn-form">
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">名称</div></div>
                    <div class="bn-form-control"><el-input v-model="form.name" maxlength="64" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">标识 botKey</div>
                      <div class="bn-help">唯一英文标识，如 app / pmc</div>
                    </div>
                    <div class="bn-form-control"><el-input v-model="form.botKey" maxlength="64" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">用途说明</div></div>
                    <div class="bn-form-control"><el-input v-model="form.purpose" maxlength="200" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">App ID</div></div>
                    <div class="bn-form-control"><el-input v-model="form.appId" /></div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">App Secret</div>
                      <div class="bn-help">留空则保持原密钥不变（当前 {{ form.appSecretMasked || '未设置' }}）</div>
                    </div>
                    <div class="bn-form-control">
                      <el-input v-model="form.appSecret" type="password" show-password placeholder="不修改请留空" />
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">业务用途</div>
                      <div class="bn-help">系统按用途自动选用对应机器人发消息</div>
                    </div>
                    <div class="bn-form-control">
                      <el-select v-model="form.featureCode" clearable placeholder="无（自定义）" style="width: 280px">
                        <el-option
                          v-for="f in featureOptions"
                          :key="f.code || '_'"
                          :label="f.label"
                          :value="f.code"
                        />
                      </el-select>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">推送开关</div></div>
                    <div class="bn-form-control">
                      <el-switch v-model="form.enabled" active-text="开启" inactive-text="关闭" />
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">推送群</div>
                      <div class="bn-help">从群库勾选；未在库中的可先到「推送群库」新增</div>
                    </div>
                    <div class="bn-form-control">
                      <el-checkbox-group v-model="form.selectedChatIds" class="bn-chat-grid">
                        <el-checkbox
                          v-for="c in chatPool"
                          :key="c.chatId"
                          :label="c.chatId"
                          border
                          class="bn-chat-check"
                        >
                          <span class="bn-chat-name">{{ c.name || '未命名群' }}</span>
                          <span class="bn-chat-id">{{ c.chatId }}</span>
                        </el-checkbox>
                      </el-checkbox-group>
                      <p v-if="!chatPool.length" class="bn-empty">群库为空，请先到「推送群库」添加</p>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label">
                      <div class="bn-label">艾特人</div>
                      <div class="bn-help">
                        从推送人库勾选；未配置 open_id 的请先到「推送人库」填写。模板可用 {@所有人} / {@姓名} / {@操作人}
                      </div>
                    </div>
                    <div class="bn-form-control">
                      <el-checkbox-group v-model="form.selectedPersonIds" class="bn-chat-grid">
                        <el-checkbox
                          v-for="p in personsWithOpenId"
                          :key="p.id"
                          :label="p.id"
                          border
                          class="bn-chat-check"
                        >
                          <span class="bn-chat-name">{{ p.name }}</span>
                          <span class="bn-chat-id">{{ p.openId }}</span>
                        </el-checkbox>
                      </el-checkbox-group>
                      <p v-if="!personsWithOpenId.length" class="bn-empty">
                        推送人库中尚无已配置 open_id 的人员，请先到「推送人库」填写
                      </p>
                    </div>
                  </div>
                  <div class="bn-form-row">
                    <div class="bn-form-label"><div class="bn-label">连通性测试</div></div>
                    <div class="bn-form-control">
                      <el-button
                        type="warning"
                        :loading="testing"
                        :disabled="!form.selectedChatIds.length"
                        @click="sendTest"
                      >
                        发送测试
                      </el-button>
                    </div>
                  </div>
                </div>
              </div>

              <div v-if="showTemplates" class="bn-card bn-tpl-card">
                <div class="bn-card-title">消息模板（外发单据提醒）</div>
                <div class="bn-tpl-layout">
                  <aside class="bn-event-list">
                    <button
                      v-for="ev in events"
                      :key="ev.key"
                      type="button"
                      class="bn-event-item"
                      :class="{ active: activeEvent === ev.key }"
                      @click="activeEvent = ev.key"
                    >
                      <span class="bn-event-title">{{ ev.title }}</span>
                      <span class="bn-event-desc">{{ ev.desc }}</span>
                    </button>
                  </aside>
                  <div class="bn-tpl-work">
                    <div class="bn-tpl-toolbar">
                      <span class="bn-tpl-current">{{ activeEventMeta?.title || '文案' }}</span>
                      <el-button size="small" @click="resetTemplate">恢复默认</el-button>
                    </div>
                    <div class="bn-ph-bar">
                      <span class="bn-ph-label">插入占位符</span>
                      <button
                        v-for="ph in displayPlaceholders"
                        :key="ph.key"
                        type="button"
                        class="bn-ph-chip"
                        :class="{ 'bn-ph-at': String(ph.key || '').startsWith('@') }"
                        :title="ph.desc"
                        @click="insertToken(ph.token)"
                      >
                        {{ ph.token }}
                      </button>
                    </div>
                    <div class="bn-editor-grid">
                      <div class="bn-editor-col">
                        <div class="bn-col-label">模板正文</div>
                        <el-input
                          v-model="form.templates[activeEvent]"
                          type="textarea"
                          :rows="12"
                          resize="none"
                          class="bn-textarea"
                          @focus="onTplFocus"
                        />
                      </div>
                      <div class="bn-editor-col">
                        <div class="bn-col-label">效果预览</div>
                        <pre class="bn-preview">{{ previewText }}</pre>
                      </div>
                    </div>
                  </div>
                </div>
              </div>
            </main>
            <div v-else class="bn-empty-main">请选择或新增机器人</div>
          </div>

          <!-- 推送群库 -->
          <div v-show="mainTab === 'chats'" class="bn-pane bn-pane-chats">
            <div class="bn-card" style="width: 100%">
              <div class="bn-card-head">
                <div class="bn-card-title">推送群库</div>
                <el-button type="primary" @click="openCreateChat">＋ 新增推送群</el-button>
              </div>
              <el-table :data="chatPool" size="small" border stripe class="bn-table">
                <el-table-column prop="name" label="群名称" min-width="160" />
                <el-table-column prop="chatId" label="chat_id" min-width="240" />
                <el-table-column prop="remark" label="备注" min-width="120" />
                <el-table-column label="操作" width="220" fixed="right">
                  <template #default="{ row }">
                    <el-button link type="primary" size="small" @click="openEditChat(row)">编辑</el-button>
                    <el-button
                      link
                      type="warning"
                      size="small"
                      :loading="refreshingId === row.id"
                      @click="doRefreshName(row)"
                    >
                      拉群名
                    </el-button>
                    <el-button link type="danger" size="small" @click="removeChat(row)">删除</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>

          <!-- 推送人库 -->
          <div v-show="mainTab === 'persons'" class="bn-pane bn-pane-chats">
            <div class="bn-card" style="width: 100%">
              <div class="bn-card-head">
                <div>
                  <div class="bn-card-title" style="padding: 0; border: none; background: transparent">
                    推送人库
                  </div>
                  <div class="bn-help" style="margin-top: 4px">
                    数据来自文件库用户；open_id 对应 file_vault_user.userid（ou_ 开头）
                  </div>
                </div>
              </div>
              <el-table :data="personPool" size="small" border stripe class="bn-table">
                <el-table-column prop="name" label="姓名" min-width="120" />
                <el-table-column prop="openId" label="open_id" min-width="280">
                  <template #default="{ row }">
                    <span :class="{ 'bn-empty-id': !row.openId }">{{ row.openId || '未配置' }}</span>
                  </template>
                </el-table-column>
                <el-table-column prop="remark" label="备注" min-width="120" />
                <el-table-column label="状态" width="90">
                  <template #default="{ row }">
                    <el-tag size="small" :type="row.enabled ? 'success' : 'info'">
                      {{ row.enabled ? '启用' : '禁用' }}
                    </el-tag>
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="100" fixed="right">
                  <template #default="{ row }">
                    <el-button link type="primary" size="small" @click="openEditPerson(row)">
                      编辑 open_id
                    </el-button>
                  </template>
                </el-table-column>
              </el-table>
            </div>
          </div>
        </div>
      </template>
    </div>

    <el-dialog v-model="botDialog" title="新增机器人" width="520px" destroy-on-close>
      <el-form label-width="100px">
        <el-form-item label="名称" required>
          <el-input v-model="newBot.name" />
        </el-form-item>
        <el-form-item label="标识" required>
          <el-input v-model="newBot.botKey" placeholder="如 custom1" />
        </el-form-item>
        <el-form-item label="App ID" required>
          <el-input v-model="newBot.appId" />
        </el-form-item>
        <el-form-item label="App Secret" required>
          <el-input v-model="newBot.appSecret" type="password" show-password />
        </el-form-item>
        <el-form-item label="用途说明">
          <el-input v-model="newBot.purpose" />
        </el-form-item>
        <el-form-item label="业务用途">
          <el-select v-model="newBot.featureCode" clearable placeholder="无" style="width: 100%">
            <el-option
              v-for="f in featureOptions"
              :key="f.code || '_'"
              :label="f.label"
              :value="f.code"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="botDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitCreateBot">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="chatDialog" :title="chatEditId ? '编辑推送群' : '新增推送群'" width="480px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="chat_id" required>
          <el-input v-model="chatForm.chatId" placeholder="oc_xxxxxxxx" />
        </el-form-item>
        <el-form-item label="群名称">
          <el-input v-model="chatForm.name" placeholder="可稍后「拉群名」自动填充" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="chatForm.remark" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="chatDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitChat">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="personDialog" title="编辑推送人 open_id" width="480px" destroy-on-close>
      <el-form label-width="90px">
        <el-form-item label="姓名">
          <el-input :model-value="personForm.name" disabled />
        </el-form-item>
        <el-form-item label="open_id">
          <el-input v-model="personForm.openId" placeholder="ou_xxxxxxxx（飞书人员 open_id，可留空清空）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="personDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitPerson">保存</el-button>
      </template>
    </el-dialog>
  </FileVaultAuthShell>
</template>

<script setup>
import { computed, nextTick, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { FileVaultAuthShell } from '@fileVaultAuth'
import {
  createBot,
  createChat,
  deleteBot,
  deleteChat,
  fetchBotAdminConfig,
  refreshChatName,
  testBotNotify,
  updateBot,
  updateChat,
  updatePerson
} from '../api'

const authenticated = ref(false)
const authUsername = ref('')
const authIsManager = ref(false)
const loading = ref(false)
const saving = ref(false)
const deleting = ref(false)
const testing = ref(false)
const refreshingId = ref(null)

const mainTab = ref('bots')
const bots = ref([])
const chatPool = ref([])
const personPool = ref([])
const featureOptions = ref([])
const events = ref([])
const placeholders = ref([])
const activeBotId = ref(null)
const activeEvent = ref('created')

const botDialog = ref(false)
const chatDialog = ref(false)
const chatEditId = ref(null)
const personDialog = ref(false)
const personEditId = ref(null)
const newBot = reactive({
  name: '',
  botKey: '',
  appId: '',
  appSecret: '',
  purpose: '',
  featureCode: ''
})
const chatForm = reactive({ chatId: '', name: '', remark: '' })
const personForm = reactive({ name: '', openId: '' })

const form = reactive({
  id: null,
  name: '',
  botKey: '',
  purpose: '',
  appId: '',
  appSecret: '',
  appSecretMasked: '',
  featureCode: '',
  enabled: true,
  selectedChatIds: [],
  selectedPersonIds: [],
  templates: {},
  atMentions: []
})

let tplTextarea = null

const DEFAULT_TEMPLATES = {
  created:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【新建单据】\n单据号：{单号} 已创建\n明细行：{行数} 行\n操作人：{操作人}',
  status:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【状态变更】\n单据号：{单号}\n状态：{状态前} → {状态后}\n原因：{原因}\n操作人：{操作人}',
  split:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【拆单】\n原单：{原单号}\n新单：{新单号}\n原因：{原因}\n操作人：{操作人}',
  merge:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【合单】\n来源：{来源单号}\n目标单：{目标单号}\n原因：{原因}\n操作人：{操作人}',
  deleted:
    '【{机器人}】外发泰国单据提醒\n时间：{时间}\n【删除单据】\n单据号：{单据列表}\n操作人：{操作人}'
}

const currentBot = computed(() => bots.value.find((b) => b.id === activeBotId.value) || null)
const showTemplates = computed(() => form.featureCode === 'outth_form')
const activeEventMeta = computed(() => events.value.find((e) => e.key === activeEvent.value))
const personsWithOpenId = computed(() =>
  (personPool.value || []).filter((p) => p?.id != null && String(p.openId || '').trim())
)
const selectedAtMentions = computed(() => {
  const byId = new Map(personsWithOpenId.value.map((p) => [p.id, p]))
  return (form.selectedPersonIds || [])
    .map((id) => byId.get(id))
    .filter(Boolean)
    .map((p) => ({ name: p.name, openId: p.openId }))
})
const displayPlaceholders = computed(() => {
  const base = Array.isArray(placeholders.value) ? [...placeholders.value] : []
  const keys = new Set(base.map((p) => p.key))
  const ensure = (key, desc) => {
    if (keys.has(key)) return
    keys.add(key)
    base.push({ key, token: `{${key}}`, desc })
  }
  ensure('@所有人', '飞书艾特群内所有人')
  ensure('@操作人', '按艾特人同名匹配；未匹配则显示姓名')
  for (const m of selectedAtMentions.value) {
    if (m?.name) ensure(`@${m.name.trim()}`, `艾特 ${m.name.trim()}`)
  }
  return base
})
const previewText = computed(() => localPreview(form.templates[activeEvent.value] || ''))

function featureLabel(code) {
  return featureOptions.value.find((f) => f.code === code)?.label || code
}

function localPreview(tpl) {
  const demo = {
    机器人: form.name || '机器人',
    时间: new Date().toISOString().slice(0, 19).replace('T', ' '),
    单号: 'OT-2026-001',
    原单号: 'OT-2026-001',
    新单号: 'OT-2026-001-S1',
    来源单号: 'OT-2026-001、OT-2026-002',
    目标单号: 'OT-2026-010',
    单据列表: 'OT-2026-001',
    状态前: '待办',
    状态后: '已外发',
    原因: '示例原因',
    操作人: '张三',
    行数: '3'
  }
  let text = String(tpl || '')
  text = text.split('{@所有人}').join('@所有人')
  const mentions = selectedAtMentions.value
  const opMention = mentions.find((m) => m?.name && m.name.trim() === demo.操作人)
  text = text.split('{@操作人}').join(opMention ? `@${demo.操作人}` : demo.操作人)
  for (const m of mentions) {
    if (!m?.name) continue
    text = text.split(`{@${m.name.trim()}}`).join(`@${m.name.trim()}`)
  }
  for (const [k, v] of Object.entries(demo)) {
    text = text.split(`{${k}}`).join(v)
  }
  return text.replace(/\{[^}]+\}/g, '') || '（空模板）'
}

function resolveSelectedPersonIds(atMentions) {
  const list = Array.isArray(atMentions) ? atMentions : []
  const ids = []
  for (const m of list) {
    const name = String(m?.name || '').trim()
    const openId = String(m?.openId || '').trim()
    if (!name || !openId) continue
    const byOpenId = (personPool.value || []).find((p) => String(p.openId || '').trim() === openId)
    const byName = (personPool.value || []).find((p) => String(p.name || '').trim() === name)
    const hit = byOpenId || byName
    if (hit?.id != null && !ids.includes(hit.id)) ids.push(hit.id)
  }
  return ids
}

function applyBot(bot) {
  if (!bot) return
  form.id = bot.id
  form.name = bot.name || ''
  form.botKey = bot.botKey || bot.key || ''
  form.purpose = bot.purpose || ''
  form.appId = bot.appId || ''
  form.appSecret = ''
  form.appSecretMasked = bot.appSecretMasked || ''
  form.featureCode = bot.featureCode || ''
  form.enabled = bot.enabled !== false
  form.selectedChatIds = Array.isArray(bot.selectedChatIds) ? [...bot.selectedChatIds] : []
  form.templates = { ...DEFAULT_TEMPLATES, ...(bot.templates || {}) }
  form.atMentions = Array.isArray(bot.atMentions)
    ? bot.atMentions.map((m) => ({ name: m.name || '', openId: m.openId || '' }))
    : []
  form.selectedPersonIds = resolveSelectedPersonIds(form.atMentions)
  if (Array.isArray(bot.placeholders) && bot.placeholders.length) {
    placeholders.value = bot.placeholders
  }
}

function applyView(data, preferBotId) {
  bots.value = Array.isArray(data?.bots) ? data.bots : []
  chatPool.value = Array.isArray(data?.chats) ? data.chats : []
  personPool.value = Array.isArray(data?.persons) ? data.persons : []
  featureOptions.value = Array.isArray(data?.featureOptions) ? data.featureOptions : []
  events.value = Array.isArray(data?.events) ? data.events : []
  placeholders.value = Array.isArray(data?.placeholders) ? data.placeholders : []

  const prefer = preferBotId ?? activeBotId.value ?? data?.createdBotId
  if (prefer && bots.value.some((b) => b.id === prefer)) {
    activeBotId.value = prefer
  } else if (!bots.value.some((b) => b.id === activeBotId.value)) {
    activeBotId.value = bots.value[0]?.id ?? null
  }
  applyBot(bots.value.find((b) => b.id === activeBotId.value))
}

function selectBot(id) {
  activeBotId.value = id
  applyBot(bots.value.find((b) => b.id === id))
}

async function load(preferBotId) {
  loading.value = true
  try {
    applyView(await fetchBotAdminConfig(), preferBotId)
  } catch (e) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function saveCurrentBot() {
  if (!form.id) return
  saving.value = true
  try {
    const payload = {
      name: form.name,
      botKey: form.botKey,
      purpose: form.purpose,
      appId: form.appId,
      featureCode: form.featureCode || '',
      enabled: form.enabled,
      boundChatIds: form.selectedChatIds,
      selectedChatIds: form.selectedChatIds,
      atMentions: selectedAtMentions.value,
      templates: showTemplates.value ? form.templates : undefined
    }
    if (form.appSecret) payload.appSecret = form.appSecret
    applyView(await updateBot(form.id, payload), form.id)
    ElMessage.success('已保存到数据库')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function removeBot() {
  if (!form.id) return
  try {
    await ElMessageBox.confirm(`确定删除机器人「${form.name}」？`, '删除确认', { type: 'warning' })
  } catch (_) {
    return
  }
  deleting.value = true
  try {
    applyView(await deleteBot(form.id))
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  } finally {
    deleting.value = false
  }
}

function openCreateBot() {
  Object.assign(newBot, {
    name: '',
    botKey: '',
    appId: '',
    appSecret: '',
    purpose: '',
    featureCode: ''
  })
  botDialog.value = true
}

async function submitCreateBot() {
  saving.value = true
  try {
    const data = await createBot({ ...newBot })
    botDialog.value = false
    applyView(data, data?.createdBotId)
    ElMessage.success('机器人已创建')
  } catch (e) {
    ElMessage.error(e.message || '创建失败')
  } finally {
    saving.value = false
  }
}

async function sendTest() {
  testing.value = true
  try {
    await saveCurrentBot()
    const data = await testBotNotify({
      botId: form.id,
      eventKey: activeEvent.value,
      chatIds: form.selectedChatIds
    })
    ElMessage.success(`测试已发送（${data?.sent ?? 0} 个群）`)
  } catch (e) {
    ElMessage.error(e.message || '测试失败')
  } finally {
    testing.value = false
  }
}

function openCreateChat() {
  chatEditId.value = null
  Object.assign(chatForm, { chatId: '', name: '', remark: '' })
  chatDialog.value = true
}

function openEditChat(row) {
  chatEditId.value = row.id
  Object.assign(chatForm, {
    chatId: row.chatId || '',
    name: row.name || '',
    remark: row.remark || ''
  })
  chatDialog.value = true
}

async function submitChat() {
  saving.value = true
  try {
    const payload = { ...chatForm }
    const data = chatEditId.value
      ? await updateChat(chatEditId.value, payload)
      : await createChat(payload)
    chatDialog.value = false
    applyView(data)
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function removeChat(row) {
  try {
    await ElMessageBox.confirm(`确定删除群「${row.name || row.chatId}」？`, '删除确认', { type: 'warning' })
  } catch (_) {
    return
  }
  try {
    applyView(await deleteChat(row.id))
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

async function doRefreshName(row) {
  refreshingId.value = row.id
  try {
    const data = await refreshChatName(row.id, activeBotId.value)
    if (data?.view) applyView(data.view)
    else await load()
    ElMessage.success(`群名：${data?.name || ''}`)
  } catch (e) {
    ElMessage.error(e.message || '拉取失败')
  } finally {
    refreshingId.value = null
  }
}

function openEditPerson(row) {
  personEditId.value = row.id
  Object.assign(personForm, {
    name: row.name || '',
    openId: row.openId || ''
  })
  personDialog.value = true
}

async function submitPerson() {
  if (!personEditId.value) return
  const openId = String(personForm.openId || '').trim()
  if (openId && !openId.startsWith('ou_')) {
    ElMessage.warning('open_id 应以 ou_ 开头')
    return
  }
  saving.value = true
  try {
    applyView(await updatePerson(personEditId.value, { openId }))
    personDialog.value = false
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

function resetTemplate() {
  const key = activeEvent.value
  if (DEFAULT_TEMPLATES[key]) {
    form.templates = { ...form.templates, [key]: DEFAULT_TEMPLATES[key] }
  }
}

function onTplFocus(e) {
  tplTextarea = e?.target || null
}

function insertToken(token) {
  const key = activeEvent.value
  const cur = String(form.templates[key] || '')
  const el = tplTextarea
  if (el && typeof el.selectionStart === 'number') {
    const start = el.selectionStart
    const end = el.selectionEnd
    const next = cur.slice(0, start) + token + cur.slice(end)
    form.templates = { ...form.templates, [key]: next }
    nextTick(() => {
      el.focus()
      const pos = start + token.length
      el.setSelectionRange(pos, pos)
    })
  } else {
    form.templates = { ...form.templates, [key]: cur + token }
  }
}

async function onAuthReady() {
  if (authIsManager.value) await load()
}
</script>

<style scoped>
.bn-root {
  --bn-bg: #f3f0ea;
  --bn-card: #fffdf8;
  --bn-line: #e6ddd0;
  --bn-text: #2c2820;
  --bn-muted: #8a8276;
  --bn-primary: #b8956a;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: var(--bn-bg);
  color: var(--bn-text);
}
.bn-placeholder { flex: 1; }
.bn-topbar {
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  background: var(--bn-card);
  border-bottom: 1px solid var(--bn-line);
}
.bn-topbar-left { display: flex; align-items: baseline; gap: 10px; min-width: 0; }
.bn-title { margin: 0; font-size: 17px; font-weight: 800; white-space: nowrap; }
.bn-subtitle { font-size: 12px; color: var(--bn-muted); }
.bn-forbidden {
  margin: 24px 16px; padding: 28px; background: var(--bn-card);
  border: 1px solid var(--bn-line); color: var(--bn-muted);
}
.bn-layout { flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden; }
.bn-tabs {
  flex-shrink: 0;
  display: flex;
  gap: 4px;
  padding: 10px 16px 0;
  border-bottom: 1px solid var(--bn-line);
  background: var(--bn-card);
}
.bn-tab {
  padding: 8px 16px;
  border: 1px solid transparent;
  border-bottom: none;
  background: transparent;
  cursor: pointer;
  font-weight: 700;
  color: var(--bn-muted);
}
.bn-tab.active {
  color: var(--bn-text);
  background: var(--bn-bg);
  border-color: var(--bn-line);
  border-radius: 6px 6px 0 0;
}
.bn-pane {
  flex: 1; min-height: 0;
  display: grid;
  grid-template-columns: 240px minmax(0, 1fr);
  overflow: hidden;
}
.bn-pane-chats { grid-template-columns: 1fr; padding: 12px 16px; overflow: auto; }
.bn-bot-aside {
  border-right: 1px solid var(--bn-line);
  padding: 12px;
  overflow: auto;
  display: flex;
  flex-direction: column;
  gap: 8px;
  background: #f7f1e6;
}
.bn-add-btn {
  padding: 10px;
  border: 1px dashed #c9b89a;
  background: #fff;
  cursor: pointer;
  font-weight: 700;
  color: var(--bn-primary);
}
.bn-bot-card {
  text-align: left;
  padding: 10px 12px;
  border: 1px solid var(--bn-line);
  background: var(--bn-card);
  cursor: pointer;
  color: var(--bn-text);
}
.bn-bot-card.active {
  border-color: var(--bn-primary);
  box-shadow: inset 3px 0 0 var(--bn-primary);
  background: rgba(184, 149, 106, 0.08);
}
.bn-bot-card-title { font-size: 13px; font-weight: 800; margin-bottom: 4px; }
.bn-bot-card-purpose { font-size: 11px; color: var(--bn-muted); line-height: 1.4; margin-bottom: 6px; }
.bn-bot-card-meta { display: flex; flex-wrap: wrap; gap: 4px; }
.bn-main { min-width: 0; overflow: auto; padding: 12px 16px 20px; }
.bn-empty-main {
  display: flex; align-items: center; justify-content: center;
  color: var(--bn-muted); font-size: 14px;
}
.bn-card { background: var(--bn-card); border: 1px solid var(--bn-line); margin-bottom: 12px; }
.bn-card-head {
  display: flex; align-items: center; justify-content: space-between;
  padding: 10px 16px; border-bottom: 1px solid var(--bn-line); background: #faf6ef;
}
.bn-card-title { font-size: 14px; font-weight: 700; padding: 12px 16px; border-bottom: 1px solid var(--bn-line); background: #faf6ef; }
.bn-card-head .bn-card-title { padding: 0; border: none; background: transparent; }
.bn-card-actions { display: flex; gap: 8px; }
.bn-form-row {
  display: grid; grid-template-columns: 200px minmax(0, 1fr); gap: 16px;
  padding: 14px 16px; border-bottom: 1px solid #f0e8dc;
}
.bn-label { font-size: 13px; font-weight: 700; margin-bottom: 4px; }
.bn-help { font-size: 12px; color: var(--bn-muted); line-height: 1.45; }
.bn-form-control { min-width: 0; }
.bn-chat-grid { display: flex; flex-wrap: wrap; gap: 10px; width: 100%; }
.bn-chat-check { margin: 0 !important; height: auto !important; padding: 10px 12px !important; }
.bn-chat-check :deep(.el-checkbox__label) {
  display: flex; flex-direction: column; gap: 2px; white-space: normal; line-height: 1.35;
}
.bn-at-box { display: flex; flex-direction: column; gap: 8px; width: 100%; }
.bn-at-row { display: flex; gap: 8px; align-items: center; width: 100%; }
.bn-ph-chip.bn-ph-at {
  border-color: #c9896a;
  color: #8a4b2d;
  background: #fff5ef;
}
.bn-chat-id { font-size: 11px; color: var(--bn-muted); font-family: ui-monospace, Consolas, monospace; }
.bn-empty { margin: 0; font-size: 13px; color: var(--bn-muted); }
.bn-empty-id { color: var(--bn-muted); font-style: italic; }
.bn-table { margin: 12px 16px 16px; width: calc(100% - 32px); }
.bn-tpl-card { min-height: 420px; }
.bn-tpl-layout { display: grid; grid-template-columns: 160px minmax(0, 1fr); min-height: 400px; }
.bn-event-list {
  border-right: 1px solid var(--bn-line); padding: 8px;
  display: flex; flex-direction: column; gap: 4px; background: #fbf7f0;
}
.bn-event-item {
  display: flex; flex-direction: column; align-items: flex-start; gap: 2px;
  width: 100%; padding: 10px; border: 1px solid transparent; background: transparent;
  text-align: left; cursor: pointer; color: var(--bn-text);
}
.bn-event-item.active { background: #fff; border-color: var(--bn-line); }
.bn-event-title { font-size: 13px; font-weight: 700; }
.bn-event-desc { font-size: 11px; color: var(--bn-muted); }
.bn-tpl-work { min-width: 0; display: flex; flex-direction: column; padding: 12px; gap: 10px; }
.bn-tpl-toolbar { display: flex; justify-content: space-between; align-items: center; }
.bn-tpl-current { font-weight: 700; font-size: 13px; }
.bn-ph-bar {
  display: flex; flex-wrap: wrap; gap: 6px; align-items: center;
  padding: 8px; background: #f7f1e6; border: 1px solid var(--bn-line);
}
.bn-ph-label { font-size: 12px; color: var(--bn-muted); }
.bn-ph-chip {
  border: 1px solid #d9cdb8; background: #fff; font-size: 12px; padding: 2px 8px; cursor: pointer;
  font-family: ui-monospace, Consolas, monospace;
}
.bn-editor-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.bn-col-label { font-size: 12px; color: var(--bn-muted); font-weight: 600; margin-bottom: 4px; }
.bn-textarea :deep(.el-textarea__inner) {
  font-family: ui-monospace, Consolas, monospace; font-size: 13px; min-height: 260px;
}
.bn-preview {
  margin: 0; min-height: 260px; padding: 12px; border: 1px solid var(--bn-line);
  background: #f7f1e6; white-space: pre-wrap; word-break: break-word; font-size: 13px; overflow: auto;
}
.bn-topbar :deep(.el-button--primary),
.bn-main :deep(.el-button--primary),
.bn-pane-chats :deep(.el-button--primary) {
  --el-button-bg-color: #b8956a;
  --el-button-border-color: #b8956a;
  --el-button-hover-bg-color: #a67c52;
  --el-button-hover-border-color: #a67c52;
}
@media (max-width: 960px) {
  .bn-pane { grid-template-columns: 1fr; }
  .bn-form-row { grid-template-columns: 1fr; }
  .bn-tpl-layout, .bn-editor-grid { grid-template-columns: 1fr; }
}
</style>
