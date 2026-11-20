const KEY_PREFIX = 'budget-main-home-favs'

function storageKey(username) {
  return `${KEY_PREFIX}:${String(username || '').trim() || 'guest'}`
}

export function loadHomeFavorites(username) {
  try {
    const raw = localStorage.getItem(storageKey(username))
    const list = JSON.parse(raw)
    return Array.isArray(list) ? list.map((x) => String(x || '').trim()).filter(Boolean) : []
  } catch {
    return []
  }
}

export function saveHomeFavorites(username, pageKeys) {
  const list = Array.isArray(pageKeys)
    ? pageKeys.map((x) => String(x || '').trim()).filter(Boolean)
    : []
  try {
    localStorage.setItem(storageKey(username), JSON.stringify(list))
  } catch {
    /* ignore */
  }
  return list
}

export function toggleHomeFavorite(username, pageKey) {
  const pk = String(pageKey || '').trim()
  if (!pk) return loadHomeFavorites(username)
  let keys = loadHomeFavorites(username)
  if (keys.includes(pk)) {
    keys = keys.filter((k) => k !== pk)
  } else {
    keys = [...keys, pk]
  }
  return saveHomeFavorites(username, keys)
}

export function isHomeFavorite(username, pageKey) {
  const pk = String(pageKey || '').trim()
  if (!pk) return false
  return loadHomeFavorites(username).includes(pk)
}
