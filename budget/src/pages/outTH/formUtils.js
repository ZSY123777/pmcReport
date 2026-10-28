/** OutTH 单据表单共享列与校验 */

export const FORM_HEADER_REQUIRED = ['actualSuzhouDate']

export const FORM_LINE_REQUIRED = ['project', 'projectNo', 'poSample', 'model', 'version', 'quantityPc']

/** PO&样品：必填；只能是「PO」或「样品」 */
export const PO_SAMPLE_OPTIONS = ['PO', '样品']
export const PO_SAMPLE_TIP = '必填：只能选「PO」或「样品」'

export function normalizePoSample(value) {
  const t = String(value ?? '').trim()
  if (!t) return ''
  if (t.toUpperCase() === 'PO') return 'PO'
  return t
}

export function isValidPoSample(value) {
  const t = normalizePoSample(value)
  return t === 'PO' || t === '样品'
}

export function poSampleErrorMessage(value) {
  const t = normalizePoSample(value)
  if (!t) return '请填写必填项「PO&样品」'
  return '「PO&样品」只能填「PO」或「样品」'
}

export const FORM_STATUS_HINT = {
  待办: '可删 · 可拆合',
  已外发: '可拆合 · 不可删',
  结案: '已关闭 · 不可拆合'
}

export function formHeaderColWidth(label, extra = 0) {
  const chars = String(label || '').length
  return Math.max(72, chars * 14 + 40 + 16 + extra)
}

/** 日期时间统一：YYYY/MM/DD HH:mm:SS */
export function formatOutThDateTime(value) {
  const raw = String(value ?? '').trim()
  if (!raw) return ''
  const text = raw.replace('T', ' ').replace(/-/g, '/')
  const m = text.match(/^(\d{4})\/(\d{1,2})\/(\d{1,2})(?:\s+(\d{1,2}):(\d{1,2})(?::(\d{1,2}))?)?/)
  if (!m) return raw
  const y = m[1]
  const mo = String(m[2]).padStart(2, '0')
  const d = String(m[3]).padStart(2, '0')
  const hh = String(m[4] != null ? m[4] : '0').padStart(2, '0')
  const mm = String(m[5] != null ? m[5] : '0').padStart(2, '0')
  const ss = String(m[6] != null ? m[6] : '0').padStart(2, '0')
  return `${y}/${mo}/${d} ${hh}:${mm}:${ss}`
}

export const OUT_TH_DATETIME_PROPS = new Set(['createdAt', 'updatedAt', 'lastStatusAt', 'uploadedAt'])

export const FORM_TABLE_COLUMNS = [
  { prop: 'formNo', label: '单号', tip: 'YYMMDD+三位；拆单为 原号_1' },
  { prop: 'status', label: '状态', tip: '待办→已外发→结案（仅管理员可改）', width: 118 },
  { prop: 'urgencyLevel', label: '紧急程度', tip: '取单内物料最高：高 > 中 > 一般' },
  { prop: 'inTodo', label: '重点待办', tip: '是否在重点待办页' },
  { prop: 'actualSuzhouDate', label: '出苏州日期', tip: '取自物料首行，不是表单独立字段' },
  { prop: 'arriveThailandDate', label: '到泰国厂区日期' },
  { prop: 'customsSummary', label: '报关资料', tip: '整单汇总：全有 / 部分有 / 全无（按明细行报关有无）' },
  { prop: 'lineCount', label: '明细行数' },
  { prop: 'remark', label: '备注', width: 180, tip: '物料管理员对整张表单的评论，可在表单列表直接填写' },
  { prop: 'lastStatusAt', label: '最近状态变更' },
  { prop: 'createdBy', label: '创建人', width: 108, align: 'center' },
  { prop: 'createdAt', label: '创建时间', width: 176, tip: '默认按此列倒序' }
].map(col => ({
  ...col,
  // 列上写了 width 就用它；否则按列名自动算
  width: Number(col.width) > 0
    ? Number(col.width)
    : formHeaderColWidth(
      col.label,
      col.prop === 'createdAt' || col.prop === 'lastStatusAt' ? 24
        : col.prop === 'actualSuzhouDate' || col.prop === 'arriveThailandDate' ? 12
          : col.prop === 'formNo' ? 16
            : col.prop === 'createdBy' ? 20
              : 0
    )
}))

/** 编辑明细列顺序：与新增物料填写列一致（报关插在料号后）；扩展字段另列，避免表单编辑清空 */
export const FORM_LINE_EDIT_PROPS = [
  'urgencyLevel',
  'project', 'projectNo', 'poSample', 'model', 'customsInfo',
  'version', 'description', 'quantityPc', 'pmc', 'remark'
]

/** 扩展录入维护的字段：表单编辑有值才带回，无键则后端不覆盖 */
export const FORM_LINE_EXTENDED_PROPS = [
  'productGroup', 'boxCount', 'receiver', 'outsourceStaff', 'typeName', 'quarter',
  'waybillNo', 'oaNo', 'mcSyncNotice', 'warehouseLocation'
]

export function summarizeFormCustoms(lines) {
  const list = Array.isArray(lines) ? lines : []
  if (!list.length) return '全无'
  let has = 0
  for (const line of list) {
    if (String(line?.customsInfo ?? '').trim() === '有') has++
  }
  if (has <= 0) return '全无'
  if (has >= list.length) return '全有'
  return '部分有'
}

export function customsSummaryTone(summary) {
  const v = String(summary || '').trim()
  if (v === '全有') return 'all-yes'
  if (v === '部分有') return 'partial'
  return 'all-no'
}

export function sumNumericField(rows, prop) {
  let total = 0
  let has = false
  for (const row of rows || []) {
    const raw = String(row?.[prop] ?? '').trim().replace(/,/g, '')
    if (!raw) continue
    const n = Number(raw)
    if (!Number.isFinite(n)) continue
    total += n
    has = true
  }
  return has ? total : null
}

export function isEmptyFormLine(row) {
  if (!row) return true
  return FORM_LINE_EDIT_PROPS.every(p => {
    if (p === 'customsInfo') return true
    if (p === 'urgencyLevel' && (row[p] === '一般' || !row[p])) return true
    return !String(row[p] ?? '').trim()
  })
}

export function emptyFormLine() {
  return {
    urgencyLevel: '一般',
    customsInfo: '无',
    project: '',
    projectNo: '',
    productGroup: '',
    poSample: '',
    model: '',
    version: '',
    description: '',
    boxCount: '',
    quantityPc: '',
    receiver: '',
    pmc: '',
    outsourceStaff: '',
    remark: '',
    typeName: '',
    quarter: ''
  }
}

export function linePayload(row) {
  const o = {}
  for (const p of FORM_LINE_EDIT_PROPS) {
    o[p] = row?.[p] ?? ''
  }
  for (const p of FORM_LINE_EXTENDED_PROPS) {
    const v = row?.[p]
    if (v != null && String(v).trim() !== '') o[p] = v
  }
  if (!String(o.urgencyLevel || '').trim()) o.urgencyLevel = '一般'
  if (row?.id != null) o.id = row.id
  if (row?.legacyDetailId != null) o.legacyDetailId = row.legacyDetailId
  return o
}
