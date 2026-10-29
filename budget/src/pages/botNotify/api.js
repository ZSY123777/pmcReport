import { createAuthAxios } from '@fileVaultAuth'
import { attachAuthRequest, watchAuthAlign } from '@fileVaultAuth'

const authAxios = createAuthAxios()
authAxios.interceptors.request.use(attachAuthRequest)
watchAuthAlign(authAxios)

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'
// 与旧路径共用同一套 Controller（/feishu/bot-admin 与 /feishu/pmc-notify）
const BASE = `${POI_BASE_URL}/feishu/pmc-notify`

function unwrap(body, fallback = '请求失败') {
  if (!body || body.code === 200 || body.code === 0) return body?.data
  throw new Error(String(body.message || body.msg || fallback))
}

async function call(promise, fallback) {
  try {
    const res = await promise
    return unwrap(res.data, fallback)
  } catch (e) {
    if (e?.response?.data?.message) throw new Error(e.response.data.message)
    throw e
  }
}

export function fetchBotAdminConfig() {
  return call(authAxios.get(`${BASE}/config`), '加载推送配置失败')
}

/** @deprecated 兼容旧保存 */
export function savePmcNotifyConfig(payload) {
  return call(authAxios.put(`${BASE}/config`, payload), '保存失败')
}

export function createBot(payload) {
  return call(authAxios.post(`${BASE}/bots`, payload), '创建机器人失败')
}

export function updateBot(id, payload) {
  return call(authAxios.put(`${BASE}/bots/${id}`, payload), '更新机器人失败')
}

export function deleteBot(id) {
  return call(authAxios.delete(`${BASE}/bots/${id}`), '删除机器人失败')
}

export function createChat(payload) {
  return call(authAxios.post(`${BASE}/chats`, payload), '添加推送群失败')
}

export function updateChat(id, payload) {
  return call(authAxios.put(`${BASE}/chats/${id}`, payload), '更新推送群失败')
}

export function deleteChat(id) {
  return call(authAxios.delete(`${BASE}/chats/${id}`), '删除推送群失败')
}

export function refreshChatName(id, botId) {
  const q = botId != null ? `?botId=${botId}` : ''
  return call(authAxios.post(`${BASE}/chats/${id}/refresh-name${q}`), '拉取群名失败')
}

/** 更新推送人 open_id（写入 file_vault_user.userid） */
export function updatePerson(id, payload) {
  return call(authAxios.put(`${BASE}/persons/${id}`, payload), '更新推送人失败')
}

export function testBotNotify(payload) {
  return call(authAxios.post(`${BASE}/test`, payload || {}), '测试发送失败')
}

/** 仅测私信个人 */
export function testBotDmNotify(payload) {
  return call(authAxios.post(`${BASE}/test-dm`, payload || {}), '私信测试失败')
}

/** 私信 / 群通知推送记录 */
export function fetchPushOutbox(params = {}) {
  return call(authAxios.get(`${BASE}/outbox`, { params }), '加载推送记录失败')
}

/** Agent 导出文件推送（独立模块，与外发泰国无关） */
export function saveAgentPushConfig(payload) {
  return call(authAxios.put(`${BASE}/agent-push`, payload), '保存 Agent 推送失败')
}

// 兼容旧名
export const fetchPmcNotifyConfig = fetchBotAdminConfig
export const testPmcNotify = testBotNotify
