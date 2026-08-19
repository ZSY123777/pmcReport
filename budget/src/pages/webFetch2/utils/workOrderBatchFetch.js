import { resolveWorkOrderMappings } from '../api/workOrderResolveApi'
import { getPageForSession, postWorkOrderApi } from '../../workOrderFetch/api/workOrderApi'
import { mergeCookies, normalizeCookieInput, parseCookieMap } from '../../workOrderFetch/utils/cookieUtils'
import {
  buildLegacyWorkOrderPageUrl,
  composeFromFormId,
  composeFromPageUrl,
  describeEmptyApiBody,
  extractProcessSummary,
  getWorkOrderApiError,
  isEmptyApiBody,
  isWorkOrderApiSuccess,
  parseApiPayload
} from './workOrderExtract'

export function parsePageUrlLines(text) {
  return String(text || '')
    .split(/\r?\n/)
    .map((line) => line.trim())
    .filter(Boolean)
}

export function parseOrderNoLines(text) {
  // 与后端 LinkedHashSet 一致：去重保序，避免「共 15 / 拉取 14」对不上
  const seen = new Set()
  const out = []
  parsePageUrlLines(text).forEach((line) => {
    const key = line.toUpperCase()
    if (seen.has(key)) {
      return
    }
    seen.add(key)
    out.push(line)
  })
  return out
}

function assertProxyHttpOk(result, label) {
  if (!result) {
    throw new Error(`${label}：代理返回为空`)
  }
  if (result.statusCode >= 400) {
    const url = result.finalUrl || result.requestUrl || ''
    throw new Error(`${label}：HTTP ${result.statusCode} ${result.statusMessage || ''} — ${url}`)
  }
}

export async function resolveOrderMappings(orderNos, cookies) {
  const items = await resolveWorkOrderMappings({
    orderNos,
    cookies: normalizeCookieInput(cookies)
  })
  return (items || []).map((item) => ({
    orderNo: item.orderNo,
    formId: item.formId,
    source: item.source,
    found: Boolean(item.found)
  }))
}

export async function fetchSingleWorkOrder({
  pageUrl,
  formId,
  orderNo,
  cookies,
  bootstrapSession = true,
  prcsAloneOverride = 'auto'
}) {
  const overrides = {}
  if (prcsAloneOverride !== 'auto' && prcsAloneOverride != null) {
    overrides.prcsAlone = prcsAloneOverride
  }

  const composed = formId != null && formId !== ''
    ? composeFromFormId(formId, overrides)
    : composeFromPageUrl(pageUrl, overrides)

  if (!composed.apiUrl) {
    throw new Error('无法解析 API 地址')
  }
  if (composed.formId === -1 || composed.formId === '') {
    throw new Error('缺少 FormID')
  }

  let effectiveCookies = normalizeCookieInput(cookies)
  const cookieMap = parseCookieMap(effectiveCookies)
  const hasSession = Boolean(cookieMap['ASP.NET_SessionId'])
  const hasToken = Boolean(cookieMap['token_ICORD_api'])

  // 已有完整 Cookie 时不要再 GET /vue/，否则可能被下发新 Session 冲掉登录态
  const shouldBootstrap = bootstrapSession && (!hasSession || !hasToken)

  if (shouldBootstrap) {
    const bootstrapUrl = composed.bootstrapUrl || composed.pageUrl
    const pageResult = await getPageForSession({
      url: bootstrapUrl,
      cookies: effectiveCookies,
      headers: { Referer: composed.pageUrl || bootstrapUrl }
    })
    assertProxyHttpOk(pageResult, '建立 Session')
    effectiveCookies = mergeCookies(effectiveCookies, pageResult.headers, { preserveExisting: true })
  } else if (!hasSession || !hasToken) {
    throw new Error('请填写 ASP.NET_SessionId 与 token_ICORD_api（F12 → Application → Cookies 复制）')
  }

  const result = await postWorkOrderApi({
    url: composed.apiUrl,
    cookies: effectiveCookies,
    body: composed.bodyText,
    headers: composed.headers
  })
  assertProxyHttpOk(result, '拉取统计数据')

  if (result.truncated) {
    throw new Error(
      `接口响应过大已被代理截断（已读 ${result.bodyLength || 0} 字符）。`
      + '请确认服务端 WebFetch 体积上限足够（工单统计可达十余 MB），并重试。'
    )
  }

  const payload = parseApiPayload(result.body)
  if (!payload) {
    const raw = String(result.body || '')
    const bodyText = raw.trim().toLowerCase()
    if (bodyText.includes('<html') || bodyText.includes('<!doctype')) {
      throw new Error(
        '接口返回 HTML 而非 JSON：当前请求地址可能不对（勿用 /vue/FailureAnalysisController）。'
        + '请 Ctrl+Shift+R 刷新页面后重试；若仍失败，核对 Network 里 GetWoStatisticData 的完整 URL'
      )
    }
    if (isEmptyApiBody(raw)) {
      throw new Error(describeEmptyApiBody(result.headers))
    }
    throw new Error(
      `接口返回无法解析为 JSON（长度 ${raw.length}）。`
      + '请核对 Cookie 是否与浏览器一致，或对照 Network 里成功请求的 Headers/Payload。'
    )
  }
  if (!isWorkOrderApiSuccess(payload)) {
    throw new Error(getWorkOrderApiError(payload) || '接口失败')
  }

  const extracted = extractProcessSummary(payload)
  const resolvedOrderNo = orderNo || extracted.orderNo
  const resolvedPageUrl = pageUrl || buildLegacyWorkOrderPageUrl(composed.formId)
  return {
    pageUrl: resolvedPageUrl,
    formId: composed.formId,
    orderNo: resolvedOrderNo,
    rows: extracted.rows,
    success: true,
    error: ''
  }
}

export async function fetchMultipleWorkOrders(urls, options, onProgress) {
  const results = []
  for (let i = 0; i < urls.length; i += 1) {
    const pageUrl = urls[i]
    if (onProgress) {
      onProgress({ index: i + 1, total: urls.length, pageUrl, phase: 'fetching' })
    }
    try {
      const item = await fetchSingleWorkOrder({ ...options, pageUrl })
      results.push(item)
    } catch (e) {
      results.push({
        pageUrl,
        formId: '',
        orderNo: '',
        rows: [],
        success: false,
        error: e.message || '拉取失败'
      })
    }
    if (onProgress) {
      onProgress({ index: i + 1, total: urls.length, pageUrl, phase: 'done' })
    }
  }
  return results
}

export async function fetchMultipleByMappings(mappings, options, onProgress) {
  // 全部工单都进结果：未解析到 FormID 的记失败并跳过拉取，不静默丢弃
  const list = (mappings || []).filter((m) => m && m.orderNo)
  const results = []
  for (let i = 0; i < list.length; i += 1) {
    const mapping = list[i]
    if (onProgress) {
      onProgress({
        index: i + 1,
        total: list.length,
        orderNo: mapping.orderNo,
        phase: 'fetching'
      })
    }
    if (!mapping.found || mapping.formId == null || mapping.formId === '') {
      results.push({
        pageUrl: mapping.pageUrl || '',
        formId: mapping.formId != null ? mapping.formId : '',
        orderNo: mapping.orderNo,
        rows: [],
        success: false,
        error: `工单 ${mapping.orderNo} 未解析到 FormID，已跳过拉取`
      })
    } else {
      try {
        const item = await fetchSingleWorkOrder({
          ...options,
          formId: mapping.formId,
          orderNo: mapping.orderNo,
          pageUrl: mapping.pageUrl
        })
        results.push(item)
      } catch (e) {
        results.push({
          pageUrl: mapping.pageUrl || buildLegacyWorkOrderPageUrl(mapping.formId),
          formId: mapping.formId,
          orderNo: mapping.orderNo,
          rows: [],
          success: false,
          error: e.message || '拉取失败'
        })
      }
    }
    if (onProgress) {
      onProgress({
        index: i + 1,
        total: list.length,
        orderNo: mapping.orderNo,
        phase: 'done'
      })
    }
  }
  return results
}

export function aggregateRows(batchResults) {
  const rows = []
  ;(batchResults || []).forEach((batch) => {
    ;(batch.rows || []).forEach((row) => {
      rows.push({
        ...row,
        pageUrl: batch.pageUrl,
        orderNo: batch.orderNo,
        formId: batch.formId
      })
    })
  })
  return rows
}
