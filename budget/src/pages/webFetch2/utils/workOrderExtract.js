/**
 * 工单统计页请求组装 — 对齐页面 created() / LoadingStationData() 逻辑
 */

const CONTROLLER = 'FailureAnalysisController/FailureAnalysisController.ashx'

export const DEFAULT_WO_ORIGIN = 'https://rdcs.innolight.com:20080'
/** 工单统计 GetWoStatisticData（与 FailureAnalysis2.html 同目录） */
export const WO_STATISTIC_API_PATH =
  '/WorkOrder/WoDataInfo/FailureAnalysisController/FailureAnalysisController.ashx'
export const WO_LEGACY_PAGE_PATH = '/WorkOrder/WoDataInfo/FailureAnalysis2.html'
export const WO_BOOTSTRAP_PAGE_PATH = '/vue/'

export const OP_GET_WO_STATISTIC = 'GetWoStatisticData'
export const OP_GET_ORDER_INFO = 'GetOrderInfo'

/** 页面菜单 key → prcsAlone（与 handleSelect / LoadingStationData 一致） */
export function keyToPrcsAlone(key) {
  // 1-2 = Related statistics → 关联统计 → prcsAlone: false
  if (key === '1-2') {
    return false
  }
  // 1-1 或默认 = Unrelated statistics
  return true
}

export function keyToTabLabel(key) {
  if (key === '1-2') {
    return 'Related statistics（关联统计）'
  }
  if (key === '1-1') {
    return 'Unrelated statistics（非关联统计）'
  }
  return `其他菜单 key=${key}（默认按 Unrelated 处理）`
}

/** 对齐页面 getUrlKey("FormID", ...) */
export function normalizeFormId(raw) {
  if (raw == null || String(raw).trim() === '') {
    return -1
  }
  const text = String(raw).trim()
  if (/^-?\d+$/.test(text)) {
    return Number(text)
  }
  return text
}

function collectQueryParams(pageUrl) {
  const params = new URLSearchParams()
  if (!pageUrl) {
    return params
  }
  try {
    const url = new URL(pageUrl)
    url.searchParams.forEach((value, key) => params.set(key, value))
    const hash = url.hash || ''
    const qIndex = hash.indexOf('?')
    if (qIndex >= 0) {
      new URLSearchParams(hash.slice(qIndex + 1)).forEach((value, key) => params.set(key, value))
    }
  } catch {
    // ignore
  }
  return params
}

export function extractOrigin(pageUrl) {
  if (!pageUrl) {
    return DEFAULT_WO_ORIGIN
  }
  try {
    return new URL(pageUrl).origin
  } catch {
    return DEFAULT_WO_ORIGIN
  }
}

export function formatVdt(date = new Date()) {
  const pad = (n) => String(n).padStart(2, '0')
  const yy = String(date.getFullYear()).slice(-2)
  return `${yy}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}-${pad(date.getHours())}-${pad(date.getMinutes())}-${pad(date.getSeconds())}`
}

/** 同批展示 URL：第 0 行用基准时间，之后每行固定 -2s、-4s、-6s…（仅展示，不随点击刷新） */
export const VDT_ROW_OFFSET_SECONDS = 2

export function buildVdtForRowIndex(baseTime, rowIndex, stepSeconds = VDT_ROW_OFFSET_SECONDS) {
  const baseMs = baseTime instanceof Date ? baseTime.getTime() : Number(baseTime)
  return formatVdt(new Date(baseMs - rowIndex * stepSeconds * 1000))
}

export function buildPageUrlForRow(formId, baseTime, rowIndex, options = {}) {
  return buildLegacyWorkOrderPageUrl(formId, {
    origin: options.origin
  })
}

/** 解析完成后一次性生成访问地址（仅 FormID，不含 vdt） */
export function attachPageUrlsToMappings(mappings) {
  return (mappings || []).map((row) => ({
    ...row,
    pageUrl: row.found && row.formId != null ? buildPageUrlForRow(row.formId) : ''
  }))
}

/** 工单统计页（FailureAnalysis2.html），与 GetWoStatisticData 同目录 */
export function buildLegacyWorkOrderPageUrl(formId, options = {}) {
  const origin = options.origin || DEFAULT_WO_ORIGIN
  return `${origin}${WO_LEGACY_PAGE_PATH}?FormID=${formId}`
}

export function buildVueWorkOrderPageUrl(formId, options = {}) {
  const origin = options.origin || DEFAULT_WO_ORIGIN
  const vdt = options.vdt || formatVdt()
  return `${origin}/vue/#/Wo_ViewDataTab?FormID=${formId}&vdt=${vdt}`
}

/** 建立 Session：优先打开与接口同目录的 FailureAnalysis2.html */
export function buildBootstrapPageUrl(formId, options = {}) {
  const origin = options.origin || DEFAULT_WO_ORIGIN
  if (formId != null && formId !== '' && formId !== -1) {
    return `${origin}${WO_LEGACY_PAGE_PATH}?FormID=${formId}`
  }
  return `${origin}${WO_BOOTSTRAP_PAGE_PATH}`
}

export function isVueHashWorkOrderUrl(pageUrl) {
  if (!pageUrl) {
    return false
  }
  try {
    const url = new URL(pageUrl)
    return (url.hash || '').includes('Wo_ViewDataTab')
  } catch {
    return false
  }
}

export function parsePageQuery(pageUrl) {
  if (!pageUrl) {
    return {
      formId: -1,
      formIdRaw: '',
      key: '1-1',
      prcsAlone: true,
      tabLabel: keyToTabLabel('1-1')
    }
  }
  try {
    const params = collectQueryParams(pageUrl)
    const formIdRaw = params.get('FormID')
    const key = (params.get('key') || '1-1').toString()
    const formId = normalizeFormId(formIdRaw)
    const prcsAlone = keyToPrcsAlone(key)
    return {
      formId,
      formIdRaw: formIdRaw != null ? String(formIdRaw) : '',
      key,
      prcsAlone,
      tabLabel: keyToTabLabel(key)
    }
  } catch {
    return {
      formId: -1,
      formIdRaw: '',
      key: '1-1',
      prcsAlone: true,
      tabLabel: keyToTabLabel('1-1')
    }
  }
}

export function parseFormIdFromUrl(pageUrl) {
  return parsePageQuery(pageUrl).formIdRaw
}

export function resolveStatisticApiUrl(originOrPageUrl, opType = OP_GET_WO_STATISTIC) {
  const origin = extractOrigin(originOrPageUrl)
  return `${origin}${WO_STATISTIC_API_PATH}?OpType=${opType}`
}

export function resolveApiUrl(pageUrl, opType = OP_GET_WO_STATISTIC) {
  if (!pageUrl) {
    return ''
  }
  if (isVueHashWorkOrderUrl(pageUrl)) {
    return resolveStatisticApiUrl(pageUrl, opType)
  }
  try {
    const url = new URL(pageUrl)
    const slash = url.pathname.lastIndexOf('/')
    const basePath = slash >= 0 ? url.pathname.slice(0, slash + 1) : '/'
    url.pathname = `${basePath}${CONTROLLER}`
    url.search = `OpType=${opType}`
    return url.toString()
  } catch {
    return resolveStatisticApiUrl(pageUrl, opType)
  }
}

export function resolveWorkOrderApiUrl(pageUrl) {
  return resolveApiUrl(pageUrl, OP_GET_WO_STATISTIC)
}

/**
 * 对齐页面：
 * axios.post('...?OpType=GetWoStatisticData',
 *   JSON.stringify({ FormID: this.FormID, prcsAlone: prcsAlone }))
 */
export function buildGetWoStatisticDataBody(formId, prcsAlone) {
  return {
    FormID: normalizeFormId(formId),
    prcsAlone: Boolean(prcsAlone)
  }
}

export function buildWorkOrderRequestBody(formId, prcsAlone) {
  return JSON.stringify(buildGetWoStatisticDataBody(formId, prcsAlone))
}

/** 已知 FormID 时拼请求（不依赖完整页面 URL） */
export function composeFromFormId(formId, overrides = {}) {
  const origin = overrides.origin || DEFAULT_WO_ORIGIN
  const pageUrl = buildVueWorkOrderPageUrl(formId, { origin })
  const composed = composeFromPageUrl(pageUrl, {
    ...overrides,
    formId: normalizeFormId(formId)
  })
  composed.bootstrapUrl = buildBootstrapPageUrl(formId, { origin })
  composed.apiUrl = resolveStatisticApiUrl(origin, composed.opType)
  return composed
}

/** 从页面 URL 一次性拼出 API、请求头、请求体（与浏览器打开页面后发起的请求一致） */
export function composeFromPageUrl(pageUrl, overrides = {}) {
  const query = parsePageQuery(pageUrl)
  const opType = overrides.opType || OP_GET_WO_STATISTIC
  const prcsAlone = overrides.prcsAlone != null ? Boolean(overrides.prcsAlone) : query.prcsAlone
  const formId = overrides.formId != null ? normalizeFormId(overrides.formId) : query.formId

  const bodyObject = buildGetWoStatisticDataBody(formId, prcsAlone)
  const apiUrl = resolveApiUrl(pageUrl, opType)

  let origin = ''
  let referer = pageUrl
  try {
    const u = new URL(pageUrl)
    origin = u.origin
    referer = u.toString()
  } catch {
    // ignore
  }

  const headers = {
    // 对齐浏览器 Network：页面 axios 发的是 x-www-form-urlencoded + JSON 字符串 body
    'Content-Type': 'application/x-www-form-urlencoded',
    Accept: 'application/json, text/plain, */*',
    'X-Requested-With': 'XMLHttpRequest'
  }
  if (referer) {
    headers.Referer = referer
  }
  if (origin) {
    headers.Origin = origin
  }

  const bootstrapUrl = isVueHashWorkOrderUrl(pageUrl)
    ? buildBootstrapPageUrl(formId, { origin: origin || DEFAULT_WO_ORIGIN })
    : pageUrl

  return {
    pageUrl,
    bootstrapUrl,
    apiUrl,
    opType,
    formId,
    formIdRaw: query.formIdRaw,
    key: query.key,
    prcsAlone,
    tabLabel: keyToTabLabel(query.key),
    bodyObject,
    bodyText: JSON.stringify(bodyObject),
    headers,
    requestSummary: {
      method: 'POST',
      url: apiUrl,
      headers,
      body: bodyObject
    }
  }
}

function readFlowList(payload) {
  const data = payload?.data && typeof payload.data === 'object' ? payload.data : payload
  return data?.prcsFlowDataLst || data?.prcsFlowDataLstAlone || []
}

function pickField(obj, ...keys) {
  if (!obj || typeof obj !== 'object') {
    return ''
  }
  // 0 是有效值（Online/IPR/NG Offline 常为 0），不能当空跳过
  const isPresent = (v) => v !== undefined && v !== null && v !== ''
  for (const key of keys) {
    if (Object.prototype.hasOwnProperty.call(obj, key) && isPresent(obj[key])) {
      return obj[key]
    }
  }
  const lowerMap = {}
  Object.keys(obj).forEach((k) => {
    lowerMap[String(k).toLowerCase().replace(/\s+/g, '')] = obj[k]
  })
  for (const key of keys) {
    const hit = lowerMap[String(key).toLowerCase().replace(/\s+/g, '')]
    if (isPresent(hit)) {
      return hit
    }
  }
  return ''
}

/** 原页：展开到 Sub process，取 Pit Time / Outbound 等明细 */
export function extractPitTimeOutbound(payload) {
  const data = payload?.data && typeof payload.data === 'object' ? payload.data : payload
  const rows = []
  const flowList = readFlowList(payload)

  flowList.forEach((flow) => {
    const process = flow.IPQC || flow.label || ''
    const procs = Array.isArray(flow.Procs) ? flow.Procs : []
    procs.forEach((proc) => {
      rows.push({
        process,
        type: flow.Type || '',
        subProcess: proc.ProcName || '',
        pitTime: proc.PitTime ?? '',
        outbound: proc.Outbound ?? '',
        input: proc.Input ?? '',
        finalOutPut: proc.FinalOutPut ?? '',
        firstYield: proc.FirstYield ?? '',
        finalYield: proc.FinalYield ?? ''
      })
    })
  })

  return {
    orderNo: data?.OrderNO || '',
    rowCount: rows.length,
    rows
  }
}

/**
 * 副本页：只取图2制程汇总行（不展开 Sub process）
 * 列对齐原页 Statistics 导出：
 * Online←Online, IPR←InIPR, NG Offline←Invalid, Exc OutPut←ExcAdoptedOutPut
 */
export function extractProcessSummary(payload) {
  const data = payload?.data && typeof payload.data === 'object' ? payload.data : payload
  const rows = []
  const flowList = readFlowList(payload)

  flowList.forEach((flow) => {
    rows.push({
      process: pickField(flow, 'IPQC', 'label', 'Process'),
      type: pickField(flow, 'Type'),
      input: pickField(flow, 'Input'),
      output: pickField(flow, 'OutPut', 'Output', 'FinalOutPut'),
      firstYield: pickField(flow, 'FirstYield', 'FirstYid'),
      finalYield: pickField(flow, 'FinalYield'),
      online: pickField(flow, 'Online', 'CHeckOut'),
      // 原页 prop：InIPR / Invalid / ExcAdoptedOutPut（不是 IPR / NGOffline / ExcOutPut）
      ipr: pickField(flow, 'InIPR', 'IPR'),
      ngOffline: pickField(flow, 'Invalid', 'NGOffline', 'NgOffline'),
      excOutput: pickField(flow, 'ExcAdoptedOutPut', 'ExcOutPut', 'ExcOutput')
    })
  })

  return {
    orderNo: data?.OrderNO || '',
    rowCount: rows.length,
    rows
  }
}

export function parseApiPayload(bodyText) {
  if (isEmptyApiBody(bodyText)) {
    return null
  }
  try {
    return JSON.parse(bodyText)
  } catch {
    return null
  }
}

export function isEmptyApiBody(bodyText) {
  if (bodyText == null) {
    return true
  }
  const trimmed = String(bodyText).trim()
  return trimmed === '' || trimmed === '""' || trimmed === "''"
}

export function describeEmptyApiBody(headers) {
  const setCookies = []
  if (headers && typeof headers === 'object') {
    Object.entries(headers).forEach(([key, values]) => {
      if (key && key.toLowerCase() === 'set-cookie') {
        const list = Array.isArray(values) ? values : [values]
        list.forEach((v) => setCookies.push(String(v).split(';')[0]))
      }
    })
  }
  if (setCookies.some((c) => c.includes('ASP.NET_SessionId'))) {
    return '接口返回空内容，且服务端下发了新的 ASP.NET_SessionId。请粘贴 Chrome 里真实 Cookie，并勾选「先访问页面建立 Session」。'
  }
  return '接口返回空内容（""），通常是 Cookie/Session 无效或未登录。'
}

export function isWorkOrderApiSuccess(payload) {
  if (!payload || typeof payload !== 'object') {
    return false
  }
  if (payload.status === 0) {
    return true
  }
  if (payload.msg === 'ok') {
    return true
  }
  return readFlowList(payload).length > 0
}

export function getWorkOrderApiError(payload) {
  if (!payload || typeof payload !== 'object') {
    return '响应不是有效 JSON'
  }
  if (payload.status !== 0 && payload.status != null) {
    return payload.statusInfo?.detail || payload.statusInfo || `接口 status=${payload.status}`
  }
  if (payload.msg && payload.msg !== 'ok') {
    return String(payload.rows || payload.msg)
  }
  return ''
}

export function rowsToCsv(rows) {
  const header = [
    '工单号', 'Process', 'Type', 'Input', 'OutPut', '1st Yield', 'Final Yield',
    'Online', 'IPR', 'NG Offline', 'Exc OutPut'
  ]
  const lines = [header.join(',')]
  rows.forEach((row) => {
    lines.push([
      row.orderNo,
      row.process,
      row.type,
      row.input,
      row.output,
      row.firstYield,
      row.finalYield,
      row.online,
      row.ipr,
      row.ngOffline,
      row.excOutput
    ].map(csvCell).join(','))
  })
  return `\uFEFF${lines.join('\n')}`
}

function csvCell(value) {
  const text = value == null ? '' : String(value)
  if (/[",\n\r]/.test(text)) {
    return `"${text.replace(/"/g, '""')}"`
  }
  return text
}

export function downloadCsv(filename, csvText) {
  const blob = new Blob([csvText], { type: 'text/csv;charset=utf-8;' })
  const link = document.createElement('a')
  link.href = URL.createObjectURL(blob)
  link.download = filename
  link.click()
  URL.revokeObjectURL(link.href)
}
