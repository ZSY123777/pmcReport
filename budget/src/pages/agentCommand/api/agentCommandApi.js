import axios from 'axios'

/** 调试页在 8091 时，接口必须打到 poi-service 的 8081，不能走前端同源端口。 */
function resolveApiBase() {
  const envBase = process.env.VUE_APP_API_BASE_URL
  if (envBase && /^https?:\/\//i.test(envBase)) {
    return envBase.replace(/\/$/, '')
  }
  if (typeof window !== 'undefined' && window.location) {
    const { protocol, hostname, port } = window.location
    // Vue 开发服 8091 / 生产若挂在非 8081，一律直连后端 8081
    if (port && port !== '8081') {
      return `${protocol}//${hostname}:8081/poi-api`
    }
  }
  return (envBase || '/poi-api').replace(/\/$/, '')
}

const client = axios.create({
  baseURL: resolveApiBase(),
  timeout: 60000
})

const pollClient = axios.create({
  baseURL: resolveApiBase(),
  timeout: 15000
})

export function getApiBase() {
  return client.defaults.baseURL || resolveApiBase()
}

export async function dispatchCommand(body) {
  const { data } = await client.post('/agent/commands', body)
  if (data.code !== 200) {
    throw new Error(data.message || '下发失败')
  }
  return data.data
}

export async function dispatchCommandGet(params) {
  const { data } = await client.get('/agent/commands/dispatch', { params })
  if (data.code !== 200) {
    throw new Error(data.message || '下发失败')
  }
  return data.data
}

export async function getCommandDetail(commandId) {
  const { data } = await pollClient.get(`/agent/commands/${encodeURIComponent(commandId)}`)
  if (data.code !== 200) {
    throw new Error(data.message || '查询失败')
  }
  return data.data
}

/** 测试 Agent 页面的业务目录（数据库）。返回与页面 COMMANDS 同构的数组。 */
export async function listBusinesses() {
  const { data } = await client.get('/agent/businesses')
  if (data.code !== 200) {
    throw new Error(data.message || '查询业务目录失败')
  }
  return data.data || []
}

export async function listCommands(params = {}) {
  const { data } = await client.get('/agent/commands', { params })
  if (data.code !== 200) {
    throw new Error(data.message || '查询列表失败')
  }
  return data.data || []
}

export async function listCommandFiles(commandId) {
  const { data } = await pollClient.get(`/agent/commands/${encodeURIComponent(commandId)}/files`)
  if (data.code !== 200) {
    throw new Error(data.message || '查询导出文件失败')
  }
  return data.data || []
}

/** 导出入库文件下载地址（后端以 Content-Disposition: attachment 返回原始字节）。 */
export function getFileDownloadUrl(commandId, fileId) {
  const seg = fileId ? `/file/${fileId}` : '/file'
  return `${getApiBase()}/agent/commands/${encodeURIComponent(commandId)}${seg}`
}

/** 统一停止执行：可不传 commandId，自动停当前在跑任务 */
export async function cancelCommand(commandId, businessType) {
  const params = {}
  if (commandId) params.commandId = commandId
  if (businessType) params.businessType = businessType
  const { data } = await client.get('/agent/commands/cancel', { params })
  if (data.code !== 200) {
    throw new Error(data.message || '停止失败')
  }
  return data.data
}
