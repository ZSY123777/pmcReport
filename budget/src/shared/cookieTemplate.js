/** Cookie 字段模板 — 从 Application 复制 Value 贴到等号后面 */

export const COOKIE_FIELD_TEMPLATE = `ASP.NET_SessionId=
token_ICORD_api=`

export const COOKIE_FILL_HINT =
  'F12 → Application → Cookies → rdcs.innolight.com，分别复制两项的 Value 贴到等号后面'

export function parseCookieMap(cookieText) {
  const map = {}
  String(cookieText || '')
    .split(/[;\r\n]+/)
    .map((s) => s.trim())
    .filter(Boolean)
    .forEach((part) => {
      const idx = part.indexOf('=')
      if (idx <= 0) {
        return
      }
      const name = part.slice(0, idx).trim()
      const value = part.slice(idx + 1).trim()
      if (name) {
        map[name] = value
      }
    })
  return map
}

export function stringifyCookieMap(map) {
  return Object.entries(map)
    .map(([name, value]) => `${name}=${value}`)
    .join('; ')
}

export function normalizeCookieInput(raw) {
  const map = parseCookieMap(raw)
  return stringifyCookieMap(map)
}

export function isCookieIncomplete(cookies) {
  const map = parseCookieMap(cookies)
  const session = map['ASP.NET_SessionId']
  const token = map['token_ICORD_api']
  return !session || !token
}

export function isPlaceholderCookies(cookies) {
  const text = String(cookies || '').trim().toLowerCase()
  if (!text) {
    return true
  }
  return text.includes('session_id=abc123') || text.includes('token=xyz')
}
