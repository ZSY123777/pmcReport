/** 个人在线表：单元格样式仅存浏览器，不参与后端运算。 */

const STORAGE_KEY = 'ppPersonalOnlineSheetStyle'

function safeParse(raw) {
  try {
    return raw ? JSON.parse(raw) : {}
  } catch {
    return {}
  }
}

export function loadStyleMap(versionNo, sheetKey) {
  const all = safeParse(typeof localStorage !== 'undefined' ? localStorage.getItem(STORAGE_KEY) : null)
  const ver = String(versionNo || '').trim()
  const sk = String(sheetKey || '').trim()
  return (all[ver] && all[ver][sk]) ? { ...all[ver][sk] } : {}
}

export function saveStyleMap(versionNo, sheetKey, map) {
  if (typeof localStorage === 'undefined') return
  const all = safeParse(localStorage.getItem(STORAGE_KEY))
  const ver = String(versionNo || '').trim()
  const sk = String(sheetKey || '').trim()
  if (!all[ver]) all[ver] = {}
  all[ver][sk] = map
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(all))
  } catch {
    /* quota */
  }
}

export function cellStyleKey(rowIdentity, colKey) {
  return `${rowIdentity}\u0001${colKey}`
}