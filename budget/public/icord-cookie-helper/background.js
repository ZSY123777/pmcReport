const COOKIE_NAMES = ['ASP.NET_SessionId', 'token_ICORD_api']
const COOKIE_URLS = [
  'https://rdcs.innolight.com:20080/',
  'https://rdcs.innolight.com/'
]

async function readIcordCookies() {
  const map = {}

  for (const name of COOKIE_NAMES) {
    for (const url of COOKIE_URLS) {
      try {
        const cookie = await chrome.cookies.get({ url, name })
        if (cookie && cookie.value) {
          map[name] = cookie.value
          break
        }
      } catch (_) {
        // ignore per-url miss
      }
    }
  }

  if (!COOKIE_NAMES.every((name) => map[name])) {
    try {
      const all = await chrome.cookies.getAll({ domain: 'rdcs.innolight.com' })
      for (const cookie of all || []) {
        if (COOKIE_NAMES.includes(cookie.name) && cookie.value) {
          map[cookie.name] = cookie.value
        }
      }
    } catch (_) {
      // ignore
    }
  }

  const cookies = COOKIE_NAMES.map((name) => `${name}=${map[name] || ''}`).join('\n')
  const complete = COOKIE_NAMES.every((name) => Boolean(map[name]))
  return {
    cookies,
    complete,
    map,
    source: 'extension',
    missing: COOKIE_NAMES.filter((name) => !map[name])
  }
}

chrome.runtime.onMessage.addListener((message, _sender, sendResponse) => {
  if (!message || message.type !== 'GET_ICORD_COOKIES') {
    return undefined
  }
  readIcordCookies().then(sendResponse)
  return true
})
