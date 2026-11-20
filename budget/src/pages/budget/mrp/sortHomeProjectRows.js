/** 首页 TOP5 用：过滤转产状态，按 DC / 状态2活动 / 创建时间排序 */

function norm(s) {
  return String(s ?? '').trim()
}

function upper(s) {
  return norm(s).toUpperCase()
}

export function isExcludedTransferStatus(row) {
  const ts = upper(row?.TransferStatus)
  if (!ts) return false
  if (ts === 'EOL' || ts.includes('EOL')) return true
  if (ts.includes('不做')) return true
  return false
}

function isDcProductGroup(row) {
  const pg4 = upper(row?.ProductGroup4)
  const pg = upper(row?.ProductGroup)
  return pg4.includes('DC') || pg === 'DC' || pg4 === 'DC'
}

function isActiveStatus2(row) {
  const st = norm(row?.Status2)
  return st.includes('活动')
}

function createTimeMs(row) {
  const raw = row?.CreateTime ?? row?.UploadTime
  if (raw == null || raw === '') return 0
  if (typeof raw === 'number' && Number.isFinite(raw)) return raw
  const text = String(raw).trim()
  if (!text) return 0
  const iso = text.includes('T') ? text : text.replace(' ', 'T')
  const t = Date.parse(iso)
  if (!Number.isNaN(t)) return t
  const m = text.match(/^(\d{4})[-/](\d{1,2})[-/](\d{1,2})/)
  if (m) {
    return Date.parse(`${m[1]}-${m[2].padStart(2, '0')}-${m[3].padStart(2, '0')}T00:00:00`)
  }
  return 0
}

export function sortHomeProjectRows(rows) {
  const list = (Array.isArray(rows) ? rows : []).filter((row) => !isExcludedTransferStatus(row))
  list.sort((a, b) => {
    const dcA = isDcProductGroup(a) ? 1 : 0
    const dcB = isDcProductGroup(b) ? 1 : 0
    if (dcB !== dcA) return dcB - dcA

    const actA = isActiveStatus2(a) ? 1 : 0
    const actB = isActiveStatus2(b) ? 1 : 0
    if (actB !== actA) return actB - actA

    return createTimeMs(b) - createTimeMs(a)
  })
  return list
}

export function prepareHomeProjectRows(rows) {
  return sortHomeProjectRows(rows)
}
