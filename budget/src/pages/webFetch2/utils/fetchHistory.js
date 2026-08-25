const STORAGE_KEY = 'pmc-web-fetch2-history'
const MAX_RECORDS = 50

function uid() {
  return `${Date.now()}-${Math.random().toString(36).slice(2, 9)}`
}

function readAll() {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) {
      return []
    }
    const parsed = JSON.parse(raw)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

function writeAll(records) {
  localStorage.setItem(STORAGE_KEY, JSON.stringify(records.slice(0, MAX_RECORDS)))
}

export function loadHistory() {
  return readAll()
}

export function addHistoryRecord(input, result) {
  const record = {
    id: uid(),
    createdAt: new Date().toISOString(),
    input: {
      url: input.url || '',
      method: input.method || 'GET',
      cookies: input.cookies || '',
      headers: input.headers || {},
      body: input.body || '',
      userAgent: input.userAgent || ''
    },
    result: result || null
  }
  const next = [record, ...readAll()].slice(0, MAX_RECORDS)
  writeAll(next)
  return record
}

export function removeHistoryRecord(id) {
  const next = readAll().filter((item) => item.id !== id)
  writeAll(next)
  return next
}

export function clearHistory() {
  localStorage.removeItem(STORAGE_KEY)
}

export function previewText(text, maxLen = 120) {
  if (!text) {
    return '—'
  }
  const normalized = String(text).replace(/\s+/g, ' ').trim()
  if (normalized.length <= maxLen) {
    return normalized
  }
  return `${normalized.slice(0, maxLen)}…`
}
