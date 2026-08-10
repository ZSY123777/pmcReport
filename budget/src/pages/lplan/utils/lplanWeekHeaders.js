/** LPlan 周列：与后端 LPlanWeekHeaderKeys 一致，每年 48 个 yyyy/M/d 锚点（每月 1、8、15、22）。 */

const ANCHOR_DAYS = [1, 8, 15, 22]

export function resolveLplanYear(yearInput) {
  const y = parseInt(String(yearInput ?? '').trim(), 10)
  if (!Number.isFinite(y) || y < 1900) return new Date().getFullYear()
  return y
}

export function anchorKeysForYear(year) {
  const y = resolveLplanYear(year)
  const keys = []
  for (let m = 1; m <= 12; m++) {
    for (const d of ANCHOR_DAYS) {
      keys.push(`${y}/${m}/${d}`)
    }
  }
  return keys
}

/** 表头展示：完整键 2026/1/1 → 26/1/1 */
export function formatLplanWeekHeaderLabel(anchorKey) {
  if (!anchorKey || typeof anchorKey !== 'string') return anchorKey
  const parts = anchorKey.split('/').map((s) => parseInt(String(s).trim(), 10))
  if (parts.length !== 3 || parts.some((n) => Number.isNaN(n))) return anchorKey
  const yy = String(parts[0] % 100)
  return `${yy}/${parts[1]}/${parts[2]}`
}

export function parseAnchorKey(anchorKey) {
  const m = /^(\d{4})\/(\d{1,2})\/(\d{1,2})$/.exec(String(anchorKey || '').trim())
  if (!m) return null
  return { year: +m[1], month: +m[2], day: +m[3] }
}

export function isLplanAnchorWeekKey(prop) {
  return typeof prop === 'string' && /^\d{4}\/\d{1,2}\/\d{1,2}$/.test(prop.trim())
}

/** 与旧「M/d`M/d」四周分段一致：1–7、8–14、15–21、22–月末 */
export function lplanAnchorSlotEndDate(parsed) {
  const { year, month, day } = parsed
  if (day === 22) {
    return new Date(year, month, 0)
  }
  return new Date(year, month - 1, day + 6)
}

export function isAnchorWeekExpired(anchorKey, today = new Date()) {
  const parsed = parseAnchorKey(anchorKey)
  if (!parsed) return false
  const end = lplanAnchorSlotEndDate(parsed)
  const t0 = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  end.setHours(0, 0, 0, 0)
  t0.setHours(0, 0, 0, 0)
  return end < t0
}

export function isAnchorWeekFuture(anchorKey, today = new Date()) {
  const parsed = parseAnchorKey(anchorKey)
  if (!parsed) return false
  const end = lplanAnchorSlotEndDate(parsed)
  const t0 = new Date(today.getFullYear(), today.getMonth(), today.getDate())
  end.setHours(0, 0, 0, 0)
  t0.setHours(0, 0, 0, 0)
  return end > t0
}

export function buildWeekToMonthMap(year) {
  const keys = anchorKeysForYear(year)
  const map = {}
  for (let mi = 0; mi < 12; mi++) {
    map[`${mi + 1}月`] = keys.slice(mi * 4, mi * 4 + 4)
  }
  return map
}
