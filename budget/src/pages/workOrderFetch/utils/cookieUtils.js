import {
  parseCookieMap,
  stringifyCookieMap
} from '@/shared/cookieTemplate'

export {
  COOKIE_FIELD_TEMPLATE,
  COOKIE_FILL_HINT,
  isCookieIncomplete,
  isPlaceholderCookies,
  normalizeCookieInput,
  parseCookieMap,
  stringifyCookieMap
} from '@/shared/cookieTemplate'

export function mergeCookies(existingCookies, setCookieHeaders, options = {}) {
  const preserveExisting = options.preserveExisting !== false
  const map = parseCookieMap(existingCookies)
  if (!setCookieHeaders || typeof setCookieHeaders !== 'object') {
    return stringifyCookieMap(map)
  }
  Object.entries(setCookieHeaders).forEach(([key, values]) => {
    if (!key || key.toLowerCase() !== 'set-cookie') {
      return
    }
    const list = Array.isArray(values) ? values : [values]
    list.forEach((line) => {
      if (!line) {
        return
      }
      const semi = String(line).indexOf(';')
      const nv = semi >= 0 ? String(line).slice(0, semi) : String(line)
      const idx = nv.indexOf('=')
      if (idx > 0) {
        const name = nv.slice(0, idx).trim()
        const value = nv.slice(idx + 1).trim()
        if (preserveExisting && map[name]) {
          return
        }
        map[name] = value
      }
    })
  })
  return stringifyCookieMap(map)
}

export function describeCookieNames(cookies) {
  const names = Object.keys(parseCookieMap(cookies))
  return names.length ? `已填 ${names.join(', ')}` : ''
}
