<template>
  <div class="otn" v-loading="loading">
    <header class="otn-head">
      <h3>飞书通知</h3>
      <span class="otn-hint">沿用现有飞书应用。Secret 留空则保持原密钥。</span>
      <div class="otn-head-actions">
        <el-button :loading="loading" @click="load">刷新</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </div>
    </header>

    <el-tabs v-model="section" class="otn-tabs">
      <el-tab-pane label="发信应用" name="app">
        <section class="otn-card">
          <div class="otn-grid">
            <label class="otn-field">
              <span>名称</span>
              <el-input v-model="cred.name" maxlength="64" />
            </label>
            <label class="otn-field">
              <span>标识</span>
              <el-input v-model="cred.botKey" maxlength="64" :disabled="configured" />
            </label>
            <label class="otn-field">
              <span>App ID</span>
              <el-input v-model="cred.appId" />
            </label>
            <label class="otn-field">
              <span>Secret</span>
              <div class="otn-secret">
                <em :class="cred.hasSecret ? 'is-on' : 'is-off'">{{ cred.hasSecret ? ('已设置 ' + cred.appSecretMasked) : '未设置' }}</em>
                <el-input v-model="cred.appSecret" type="password" show-password placeholder="更换时再填写" />
              </div>
            </label>
            <label class="otn-field otn-span-2">
              <span>说明</span>
              <el-input v-model="cred.purpose" maxlength="200" />
            </label>
            <div class="otn-field otn-span-2 otn-switch-line">
              <span>群总开关</span>
              <el-switch v-model="enabled" active-text="开启" inactive-text="关闭" />
            </div>
          </div>
          <div class="otn-status">
            <span>推送群 {{ selectedChatIds.length }}/{{ chats.length }}</span>
            <span>群文案 {{ events.length }} 项</span>
            <span>创建人私信 {{ dmEvents.length }} 项</span>
            <span>物料管理员私信 {{ dmAdminEvents.length }} 项</span>
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane label="推送群" name="chats">
        <section class="otn-card">
          <div class="otn-card-head">
            <p class="otn-muted">勾选接收外发泰国群消息的群。新增、改名、删除立即生效；勾选要点右上角保存。</p>
            <el-button type="primary" @click="openChat()">新增推送群</el-button>
          </div>
          <el-table :data="chats" size="small" border>
            <el-table-column label="接收" width="70">
              <template #default="{ row }">
                <el-checkbox
                  :model-value="selectedChatIds.includes(row.chatId)"
                  @change="(on) => toggle(selectedChatIds, row.chatId, on)"
                />
              </template>
            </el-table-column>
            <el-table-column prop="name" label="群名称" min-width="140" />
            <el-table-column prop="chatId" label="chat_id" min-width="220" />
            <el-table-column prop="remark" label="备注" min-width="120" />
            <el-table-column label="操作" width="200">
              <template #default="{ row }">
                <el-button link type="primary" @click="openChat(row)">编辑</el-button>
                <el-button link type="warning" :loading="refreshingId === row.id" @click="refreshName(row)">拉群名</el-button>
                <el-button link type="danger" @click="removeChat(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <p v-if="!chats.length" class="otn-muted">还没有群。点「新增推送群」填 chat_id。</p>
        </section>
      </el-tab-pane>

      <el-tab-pane label="群文案" name="group">
        <section class="otn-card otn-work">
          <aside class="otn-events">
            <button
              v-for="ev in events"
              :key="ev.key"
              type="button"
              :class="{ on: activeEvent === ev.key }"
              @click="activeEvent = ev.key"
            >
              <b>{{ ev.title }}</b>
              <span>{{ ev.desc }}</span>
            </button>
          </aside>
          <div class="otn-editor">
            <div class="otn-editor-bar">
              <el-checkbox-group v-model="pushChannels">
                <el-checkbox label="text">文字消息</el-checkbox>
                <el-checkbox label="image">物料表图片</el-checkbox>
              </el-checkbox-group>
              <el-button type="warning" plain :loading="groupTesting" :disabled="!configured || !selectedChatIds.length" @click="sendGroupTest">
                发送群测试
              </el-button>
            </div>
            <div class="otn-ph">
              <button
                v-for="ph in placeholders"
                :key="ph.token || ph.key"
                type="button"
                class="otn-chip"
                @click="insertToken(ph.token)"
              >{{ ph.token }}</button>
            </div>
            <el-input v-model="templates[activeEvent]" type="textarea" :rows="14" :disabled="!configured" />
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane label="私信" name="dm">
        <section class="otn-card">
          <p class="otn-muted">
            每一类单独开关。创建人和物料管理员互不影响，不看群总开关。发信应用：{{ senderName || '未配置' }}。收件人须有飞书 open_id。
          </p>
          <div class="otn-split">
            <div>
              <div class="otn-sub">发给创建人</div>
              <div v-for="ev in dmEventMeta" :key="'c-' + ev.key" class="otn-switch">
                <div>
                  <b>{{ ev.title }}</b>
                  <p>{{ ev.detail }}</p>
                </div>
                <el-switch :model-value="dmEvents.includes(ev.key)" @change="(on) => toggle(dmEvents, ev.key, on)" />
              </div>
            </div>
            <div>
              <div class="otn-sub">发给物料管理员</div>
              <div v-for="ev in dmEventMeta" :key="'a-' + ev.key" class="otn-switch">
                <div>
                  <b>{{ ev.title }}</b>
                  <p>{{ ev.detail }}</p>
                </div>
                <el-switch :model-value="dmAdminEvents.includes(ev.key)" @change="(on) => toggle(dmAdminEvents, ev.key, on)" />
              </div>
            </div>
          </div>
          <div class="otn-admins">
            <span class="otn-muted">当前物料管理员</span>
            <el-tag
              v-for="a in materialAdmins"
              :key="a.username"
              size="small"
              :type="a.hasOpenId ? 'success' : 'warning'"
              effect="plain"
            >{{ a.username }}{{ a.hasOpenId ? '' : '（缺 open_id）' }}</el-tag>
            <span v-if="!materialAdmins.length" class="otn-muted">暂无</span>
          </div>
          <div class="otn-test">
            <el-select v-model="dmTestEvent" style="width: 180px" placeholder="测试事项">
              <el-option v-for="ev in dmEventMeta" :key="'t-' + ev.key" :label="ev.title" :value="ev.key" />
            </el-select>
            <el-select v-model="dmTestOpenIds" multiple filterable collapse-tags placeholder="测试收件人" style="width: 320px">
              <el-option
                v-for="p in persons"
                :key="p.id"
                :label="personLabel(p)"
                :value="String(p.openId || '')"
                :disabled="!String(p.openId || '').trim()"
              />
            </el-select>
            <el-button type="primary" plain :loading="dmTesting" :disabled="!configured || !dmTestOpenIds.length" @click="sendDmTest">
              发送私信测试
            </el-button>
          </div>
        </section>
      </el-tab-pane>

      <el-tab-pane label="人员" name="persons">
        <section class="otn-card">
          <p class="otn-muted">私信按账号匹配飞书 open_id（ou_ 开头）。这里改的是同一份人员库。</p>
          <el-table :data="persons" size="small" border>
            <el-table-column prop="name" label="账号" min-width="120" />
            <el-table-column prop="openId" label="open_id" min-width="240">
              <template #default="{ row }">{{ row.openId || '未配置' }}</template>
            </el-table-column>
            <el-table-column label="状态" width="80">
              <template #default="{ row }">{{ row.enabled === false ? '禁用' : '启用' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="120">
              <template #default="{ row }">
                <el-button link type="primary" @click="openPerson(row)">编辑 open_id</el-button>
              </template>
            </el-table-column>
          </el-table>
        </section>
      </el-tab-pane>

      <el-tab-pane label="推送记录" name="records">
        <section class="otn-card otn-records">
          <div class="otn-card-head">
            <div class="otn-filters">
              <el-select v-model="recordsQuery.channel" clearable placeholder="通道" style="width: 140px">
                <el-option label="群文本" value="group_text" />
                <el-option label="群图片" value="image" />
                <el-option label="私信文本" value="dm" />
                <el-option label="创建人私信" value="dm_creator" />
                <el-option label="私信图片" value="dm_image" />
              </el-select>
              <el-select v-model="recordsQuery.status" clearable placeholder="状态" style="width: 120px">
                <el-option label="待发送" value="pending" />
                <el-option label="发送中" value="sending" />
                <el-option label="成功" value="sent" />
                <el-option label="失败" value="failed" />
              </el-select>
              <el-input v-model="recordsQuery.formNo" clearable placeholder="单号" style="width: 160px" @keyup.enter="loadRecords(1)" />
              <el-button type="primary" :loading="recordsLoading" @click="loadRecords(1)">查询</el-button>
            </div>
          </div>
          <div class="otn-table-wrap">
          <el-table v-loading="recordsLoading" :data="records" size="small" border height="100%">
            <el-table-column prop="createdAt" label="入队时间" width="160" />
            <el-table-column prop="channelLabel" label="通道" width="100" />
            <el-table-column prop="eventKey" label="事项" width="110" />
            <el-table-column prop="formNo" label="单号" min-width="110" />
            <el-table-column prop="recipients" label="收件人" min-width="140" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="80" />
            <el-table-column label="结果" min-width="160" show-overflow-tooltip>
              <template #default="{ row }">{{ row.resultDetail || row.lastError || '—' }}</template>
            </el-table-column>
            <el-table-column label="内容" width="70">
              <template #default="{ row }">
                <el-button link type="primary" @click="openRecord(row)">查看</el-button>
              </template>
            </el-table-column>
          </el-table>
          </div>
          <div class="otn-pager">
            <el-pagination
              background
              layout="total, prev, pager, next"
              :total="recordsTotal"
              :page-size="recordsQuery.size"
              :current-page="recordsQuery.page"
              @current-change="loadRecords"
            />
          </div>
        </section>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="chatDialog" :title="chatForm.id ? '编辑推送群' : '新增推送群'" width="480px">
      <el-form label-width="90px">
        <el-form-item label="chat_id" required>
          <el-input v-model="chatForm.chatId" placeholder="oc_xxxxxxxx" />
        </el-form-item>
        <el-form-item label="群名称">
          <el-input v-model="chatForm.name" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="chatForm.remark" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="chatDialog = false">取消</el-button>
        <el-button type="primary" :loading="chatSaving" @click="submitChat">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="personDialog" title="编辑 open_id" width="480px">
      <el-form label-width="90px">
        <el-form-item label="账号">
          <el-input :model-value="personForm.name" disabled />
        </el-form-item>
        <el-form-item label="open_id">
          <el-input v-model="personForm.openId" placeholder="ou_xxxxxxxx，留空则清空" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="personDialog = false">取消</el-button>
        <el-button type="primary" :loading="personSaving" @click="submitPerson">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  createOutThFeishuChat,
  deleteOutThFeishuChat,
  getOutThFeishuNotify,
  getOutThFeishuRecord,
  getOutThFeishuRecords,
  refreshOutThFeishuChatName,
  saveOutThFeishuNotify,
  testOutThFeishuDm,
  testOutThFeishuGroup,
  updateOutThFeishuChat,
  updateOutThFeishuPerson
} from '../api/poi'

const loading = ref(false)
const saving = ref(false)
const groupTesting = ref(false)
const dmTesting = ref(false)
const section = ref('app')
const configured = ref(false)
const enabled = ref(true)
const pushChannels = ref(['text', 'image'])
const selectedChatIds = ref([])
const templates = reactive({})
const events = ref([])
const placeholders = ref([])
const chats = ref([])
const activeEvent = ref('created')
const dmEventMeta = ref([])
const dmEvents = ref([])
const dmAdminEvents = ref([])
const materialAdmins = ref([])
const persons = ref([])
const senderName = ref('')
const dmTestEvent = ref('')
const dmTestOpenIds = ref([])
const cred = reactive({
  name: '',
  botKey: '',
  purpose: '',
  appId: '',
  appSecret: '',
  appSecretMasked: '',
  hasSecret: false
})
const chatDialog = ref(false)
const chatSaving = ref(false)
const chatForm = reactive({ id: null, chatId: '', name: '', remark: '' })
const refreshingId = ref(null)
const personDialog = ref(false)
const personSaving = ref(false)
const personForm = reactive({ id: null, name: '', openId: '' })
const recordsLoading = ref(false)
const records = ref([])
const recordsTotal = ref(0)
const recordsQuery = reactive({ channel: '', status: '', formNo: '', page: 1, size: 20 })

const activeEventDesc = computed(() => {
  const hit = events.value.find((ev) => ev.key === activeEvent.value)
  return hit?.desc || ''
})

function personLabel(p) {
  const name = p?.name || '未命名'
  return String(p?.openId || '').trim() ? name : `${name}（无 open_id）`
}

function toggle(listRef, key, on) {
  const next = new Set(listRef.value)
  if (on) next.add(key)
  else next.delete(key)
  listRef.value = [...next]
}

function insertToken(token) {
  const raw = String(token || '').trim()
  if (!raw || !activeEvent.value) return
  const cur = String(templates[activeEvent.value] || '')
  templates[activeEvent.value] = cur + (cur && !cur.endsWith('\n') ? ' ' : '') + raw
}

function applyView(data) {
  const view = data || {}
  configured.value = !!view.configured
  events.value = Array.isArray(view.events) ? view.events : []
  dmEventMeta.value = Array.isArray(view.dmEventMeta) ? view.dmEventMeta : []
  materialAdmins.value = Array.isArray(view.materialAdmins) ? view.materialAdmins : []
  persons.value = Array.isArray(view.persons) ? view.persons : []
  senderName.value = view.dmSender?.name || ''
  chats.value = Array.isArray(view.chats) ? view.chats : []
  if (!dmTestEvent.value && dmEventMeta.value.length) dmTestEvent.value = dmEventMeta.value[0].key
  const bot = view.bot || {}
  if (!view.configured) return
  cred.name = bot.name || ''
  cred.botKey = bot.botKey || bot.key || ''
  cred.purpose = bot.purpose || ''
  cred.appId = bot.appId || ''
  cred.appSecret = ''
  cred.appSecretMasked = bot.appSecretMasked || ''
  cred.hasSecret = !!bot.hasSecret
  enabled.value = bot.enabled !== false
  pushChannels.value = (Array.isArray(bot.pushChannels) ? bot.pushChannels : ['text', 'image'])
    .filter((c) => c === 'text' || c === 'image')
  selectedChatIds.value = Array.isArray(bot.selectedChatIds) ? [...bot.selectedChatIds] : []
  Object.keys(templates).forEach((k) => delete templates[k])
  const tpl = bot.templates && typeof bot.templates === 'object' ? bot.templates : {}
  Object.keys(tpl).forEach((k) => { templates[k] = tpl[k] })
  placeholders.value = Array.isArray(bot.placeholders) ? bot.placeholders : []
  dmEvents.value = Array.isArray(bot.dmEvents) ? [...bot.dmEvents] : []
  dmAdminEvents.value = Array.isArray(bot.dmAdminEvents) ? [...bot.dmAdminEvents] : []
  if (!events.value.some((ev) => ev.key === activeEvent.value) && events.value.length) {
    activeEvent.value = events.value[0].key
  }
}

function notifyPayload() {
  const payload = {
    name: cred.name,
    botKey: cred.botKey,
    purpose: cred.purpose,
    appId: cred.appId,
    enabled: enabled.value
  }
  if (cred.appSecret) payload.appSecret = cred.appSecret
  if (configured.value) {
    payload.pushChannels = [...pushChannels.value]
    payload.selectedChatIds = [...selectedChatIds.value]
    payload.templates = { ...templates }
    payload.dmEvents = [...dmEvents.value]
    payload.dmAdminEvents = [...dmAdminEvents.value]
  }
  return payload
}

async function load() {
  loading.value = true
  try {
    const res = await getOutThFeishuNotify()
    applyView(res?.data)
  } catch (e) {
    ElMessage.error(e?.message || '加载飞书通知失败')
  } finally {
    loading.value = false
  }
}

async function save() {
  if (saving.value) return
  if (!configured.value && (!String(cred.appId || '').trim() || !String(cred.appSecret || '').trim())) {
    ElMessage.warning('请先填写 App ID 和 App Secret')
    section.value = 'app'
    return
  }
  saving.value = true
  try {
    const res = await saveOutThFeishuNotify(notifyPayload())
    applyView(res?.data)
    ElMessage.success('飞书通知已保存')
  } catch (e) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function sendGroupTest() {
  groupTesting.value = true
  try {
    const res = await testOutThFeishuGroup({ eventKey: activeEvent.value })
    ElMessage.success(res?.message || '群测试已发送')
  } catch (e) {
    ElMessage.error(e?.message || '群测试失败')
  } finally {
    groupTesting.value = false
  }
}

async function sendDmTest() {
  dmTesting.value = true
  try {
    const res = await testOutThFeishuDm({ eventKey: dmTestEvent.value, openIds: [...dmTestOpenIds.value] })
    ElMessage.success(res?.message || '私信测试已发送')
  } catch (e) {
    ElMessage.error(e?.message || '私信测试失败')
  } finally {
    dmTesting.value = false
  }
}

function openChat(row) {
  chatForm.id = row?.id || null
  chatForm.chatId = row?.chatId || ''
  chatForm.name = row?.name || ''
  chatForm.remark = row?.remark || ''
  chatDialog.value = true
}

async function submitChat() {
  if (!String(chatForm.chatId || '').trim()) {
    ElMessage.warning('请填写 chat_id')
    return
  }
  chatSaving.value = true
  try {
    const body = { chatId: chatForm.chatId.trim(), name: chatForm.name, remark: chatForm.remark }
    const res = chatForm.id
      ? await updateOutThFeishuChat(chatForm.id, body)
      : await createOutThFeishuChat(body)
    applyView(res?.data)
    chatDialog.value = false
    ElMessage.success('推送群已保存')
  } catch (e) {
    ElMessage.error(e?.message || '保存推送群失败')
  } finally {
    chatSaving.value = false
  }
}

async function refreshName(row) {
  refreshingId.value = row.id
  try {
    const res = await refreshOutThFeishuChatName(row.id)
    applyView(res?.data)
    ElMessage.success(res?.data?.refreshedName ? `群名已更新为 ${res.data.refreshedName}` : '已更新群名')
  } catch (e) {
    ElMessage.error(e?.message || '拉群名失败')
  } finally {
    refreshingId.value = null
  }
}

async function removeChat(row) {
  try {
    await ElMessageBox.confirm(`删除推送群「${row.name || row.chatId}」？`, '删除确认', { type: 'warning' })
  } catch (_) {
    return
  }
  try {
    const res = await deleteOutThFeishuChat(row.id)
    applyView(res?.data)
    ElMessage.success('已删除')
  } catch (e) {
    ElMessage.error(e?.message || '删除失败')
  }
}

function openPerson(row) {
  personForm.id = row.id
  personForm.name = row.name || ''
  personForm.openId = row.openId || ''
  personDialog.value = true
}

async function submitPerson() {
  personSaving.value = true
  try {
    const res = await updateOutThFeishuPerson(personForm.id, { openId: personForm.openId })
    applyView(res?.data)
    personDialog.value = false
    ElMessage.success('open_id 已保存')
  } catch (e) {
    ElMessage.error(e?.message || '保存 open_id 失败')
  } finally {
    personSaving.value = false
  }
}

async function loadRecords(page) {
  if (typeof page === 'number' && page > 0) recordsQuery.page = page
  recordsLoading.value = true
  try {
    const res = await getOutThFeishuRecords({
      channel: recordsQuery.channel || undefined,
      status: recordsQuery.status || undefined,
      formNo: recordsQuery.formNo || undefined,
      page: recordsQuery.page,
      size: recordsQuery.size
    })
    const data = res?.data || {}
    records.value = Array.isArray(data.list) ? data.list : []
    recordsTotal.value = Number(data.total) || 0
  } catch (e) {
    ElMessage.error(e?.message || '加载推送记录失败')
  } finally {
    recordsLoading.value = false
  }
}

async function openRecord(row) {
  try {
    const res = await getOutThFeishuRecord(row.id)
    const text = res?.data?.payloadText || row.resultDetail || '（无正文）'
    ElMessageBox.alert(text, `推送内容 #${row.id}`, { confirmButtonText: '关闭' })
  } catch (e) {
    ElMessage.error(e?.message || '读取记录失败')
  }
}

watch(section, (name) => {
  if (name === 'records' && !records.value.length) loadRecords()
})

onMounted(load)
</script>

<style scoped>
.otn {
  flex: 1;
  min-height: 0;
  margin: 6px 8px 8px;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #fffdf8;
  border: 1px solid #e6ddd0;
  border-radius: 8px;
  color: #2c2820;
}
.otn-head {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 12px;
  border-bottom: 1px solid #e6ddd0;
}
.otn-head h3 { margin: 0; font-size: 14px; font-weight: 700; }
.otn-hint { color: #6b6458; font-size: 12px; }
.otn-head-actions { margin-left: auto; display: flex; gap: 8px; }
.otn-tabs { flex: 1; min-height: 0; display: flex; flex-direction: column; }
.otn-tabs :deep(.el-tabs__header) { margin: 0; padding: 0 12px; }
.otn-tabs :deep(.el-tabs__content) {
  flex: 1;
  min-height: 0;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  padding: 10px 12px 12px;
}
.otn-tabs :deep(.el-tab-pane) {
  flex: 1;
  min-height: 0;
  height: 100%;
  overflow: auto;
  display: flex;
  flex-direction: column;
}
.otn-records { flex: 1; min-height: 0; display: flex; flex-direction: column; overflow: hidden; }
.otn-table-wrap { flex: 1; min-height: 0; }
.otn-card { min-width: 0; }
.otn-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 10px 16px;
}
.otn-field { display: flex; flex-direction: column; gap: 4px; min-width: 0; }
.otn-field > span { font-size: 12px; color: #6b6458; }
.otn-span-2 { grid-column: 1 / -1; }
.otn-switch-line { flex-direction: row; align-items: center; gap: 12px; }
.otn-status {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}
.otn-status span {
  background: #f5f0e6;
  border-radius: 999px;
  padding: 4px 10px;
  font-size: 12px;
  color: #6b6458;
}
.otn-secret { display: flex; align-items: center; gap: 8px; }
.otn-secret em { flex-shrink: 0; font-style: normal; font-size: 12px; }
.otn-secret .is-on { color: #3d7a4a; }
.otn-secret .is-off { color: #a67c52; }
.otn-secret .el-input { flex: 1; }
.otn-muted { margin: 0 0 8px; color: #6b6458; font-size: 12px; line-height: 1.45; }
.otn-card-head, .otn-filters, .otn-test, .otn-admins, .otn-editor-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.otn-card-head { justify-content: space-between; margin-bottom: 8px; }
.otn-work { display: grid; grid-template-columns: 220px 1fr; gap: 12px; align-items: start; }
.otn-events { display: flex; flex-direction: column; gap: 6px; }
.otn-events button {
  text-align: left;
  border: 1px solid #e6ddd0;
  background: #fff;
  border-radius: 6px;
  padding: 8px 10px;
  cursor: pointer;
}
.otn-events button.on { border-color: #b8956a; background: rgba(184, 149, 106, 0.12); }
.otn-events b { display: block; font-size: 13px; }
.otn-events span { display: block; margin-top: 2px; color: #9a9286; font-size: 12px; }
.otn-editor { min-width: 0; display: flex; flex-direction: column; gap: 8px; }
.otn-ph { display: flex; flex-wrap: wrap; gap: 6px; }
.otn-chip {
  border: 1px solid #e6ddd0;
  background: #fff;
  color: #6b6458;
  border-radius: 999px;
  padding: 2px 8px;
  font-size: 12px;
  cursor: pointer;
}
.otn-split { display: grid; grid-template-columns: 1fr 1fr; gap: 12px 20px; }
.otn-sub { font-weight: 700; margin-bottom: 4px; font-size: 13px; }
.otn-switch {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 6px 0;
  border-top: 1px solid #f0e8da;
}
.otn-switch b { font-size: 13px; }
.otn-switch p { margin: 2px 0 0; color: #9a9286; font-size: 12px; }
.otn-admins, .otn-test, .otn-pager { margin-top: 10px; }
@media (max-width: 900px) {
  .otn-grid, .otn-split, .otn-work { grid-template-columns: 1fr; }
  .otn-span-2 { grid-column: auto; }
}
</style>
