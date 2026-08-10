/**
 * 将接口错误转为简短、可展示的中文提示（不暴露 SQL / 堆栈）。
 */

/** 优先使用 api.js 等已解析并挂在 error 上的服务端原文 */
export function pickServerMessage(error) {
  if (!error) return ''
  if (typeof error.serverMessage === 'string' && error.serverMessage.trim()) {
    return error.serverMessage.trim()
  }
  const body = error?.response?.data
  if (typeof body === 'string' && body.trim()) {
    return body.trim()
  }
  if (body && typeof body === 'object') {
    const msg = body.message || body.msg
    if (typeof msg === 'string' && msg.trim()) {
      return msg.trim()
    }
  }
  if (typeof error.message === 'string' && error.message.trim()) {
    return error.message.trim()
  }
  return ''
}

export function formatApiError(error, fallback = '操作失败，请稍后重试') {
  const direct = pickServerMessage(error)
  const noResponse = !error?.response
  if (noResponse && /network error|failed to fetch|econnrefused|err_network/i.test(String(direct || error?.code || ''))) {
    return '无法连接后端服务，请确认 poi-service 已启动（端口 8081）且前端代理 /poi-api 正常'
  }
  if (direct && isUserFacingMessage(direct) && !/network error|failed to fetch|econnrefused/i.test(direct)) {
    return direct
  }

  if (noResponse) {
    if (direct && !isTechnical(direct) && !/network error/i.test(direct)) {
      return direct
    }
    return fallback
  }

  const status = error.response.status
  if (status === 401) {
    return direct && isUserFacingMessage(direct) ? direct : '登录已失效，请重新登录'
  }
  if (status === 403) {
    return direct && isUserFacingMessage(direct) ? direct : '无权执行此操作'
  }
  if (status === 404) {
    return '接口不存在，请确认后端版本与前端一致'
  }
  if (status >= 500) {
    return mapInfrastructureMessage(direct) || '服务器异常，请稍后重试或联系管理员'
  }

  const text = direct
  if (!text) {
    return fallback
  }

  if (isUserFacingMessage(text)) {
    return text
  }

  const mapped = mapInfrastructureMessage(text)
  if (mapped) {
    return mapped
  }

  if (isTechnical(text)) {
    return fallback
  }

  return text.length > 120 ? fallback : text
}

/** 登录 / 注册：尽量展示服务端给出的具体原因，避免统一成一句「登录失败」 */
export function formatAuthError(error, action = '登录') {
  const direct = pickServerMessage(error)
  if (direct && isUserFacingMessage(direct)) {
    return direct
  }
  const mapped = formatApiError(error, '')
  if (mapped) {
    return mapped
  }
  return `${action}失败，请稍后重试`
}

function isUserFacingMessage(text) {
  if (!text || isTechnical(text)) {
    return false
  }
  return text.length <= 200
}

function mapInfrastructureMessage(text) {
  if (!text) return ''
  if (/对象名.*无效/.test(text) && /file_vault/.test(text)) {
    return '文件库表尚未创建，请在 BudgetDB 执行 sql/file_vault_prod_release.sql 后重启后端'
  }
  if (/列名.*无效/.test(text)) {
    const m = text.match(/列名\s*'([^']+)'/)
    if (m) {
      return `数据库表缺少字段「${m[1]}」，请在 BudgetDB 执行 sql/file_vault_prod_release.sql 后重启后端`
    }
    return '数据库字段不完整，请在 BudgetDB 执行 sql/file_vault_prod_release.sql 后重启后端'
  }
  if (/Communications link failure|Connection refused|connect timed out/i.test(text)) {
    return '无法连接数据库，请确认 SQL Server 已启动且 poi-service 配置正确'
  }
  if (/SQLServerException|bad SQL grammar|###\s*Error/i.test(text)) {
    return '数据库访问异常，请确认 file_vault 相关表已创建并重启后端'
  }
  return ''
}

function isTechnical(text) {
  return /###\s*Error|SQLServerException|nested exception|bad SQL grammar|Mapper\.|jdbc\.|Cause:/i.test(text)
}
