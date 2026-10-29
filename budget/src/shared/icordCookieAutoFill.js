import { createAuthAxios } from '@fileVaultAuth'
import { ElMessage } from 'element-plus'
import { isCookieIncomplete, normalizeCookieInput } from './cookieTemplate'

const POI_BASE_URL = process.env.VUE_APP_API_BASE_URL || '/poi-api'

const client = createAuthAxios({
  baseURL: POI_BASE_URL,
  timeout: 180000
})

export const ICORD_PORTAL_URL = 'https://portal.innolight.com:50001/go/iCoRD'

/**
 * 从 poi-service → Ubuntu Agent 后台拉取共用 iCoRD Cookie（用户无需装扩展）。
 * @returns {Promise<string|null>} 完整 cookie 文本，失败返回 null
 */
export async function fetchIcordCookiesFromBackend(options = {}) {
  const refresh = Boolean(options.refresh)
  const verify = options.verify !== false
  const notify = options.notify !== false
  const silent = options.silent === true
  try {
    const { data } = await client.get('/web-fetch/icord-cookies', {
      params: {
        refresh: refresh || undefined,
        verify: verify ? true : false
      }
    })
    if (data.code !== 200 || !data.data) {
      if (!silent) {
        ElMessage.warning(data.message || '后台暂无可用 Cookie')
      }
      return null
    }
    const cookies = normalizeCookieInput(data.data.cookies || '')
    if (!cookies || isCookieIncomplete(cookies)) {
      if (!silent) {
        ElMessage.warning('后台 Cookie 不完整，请稍后重试或手动填写')
      }
      return null
    }
    if (notify) {
      const src = data.data.cached ? '缓存' : '刚刷新'
      ElMessage.success(`已从后台同步 iCoRD Cookie（${src}）`)
    }
    return cookies
  } catch (e) {
    if (!silent) {
      ElMessage.warning(e.message || '后台同步 Cookie 失败')
    }
    return null
  }
}

/**
 * 页面打开时优先走后台；可选再挂扩展作为补充。
 */
export function bindIcordCookieAutoFill(applyCookies, options = {}) {
  const notify = options.notify !== false
  let stopped = false
  let appliedKey = ''

  const apply = (cookies) => {
    const next = normalizeCookieInput(cookies)
    if (!next || isCookieIncomplete(next) || next === appliedKey) {
      return false
    }
    appliedKey = next
    applyCookies(next)
    return true
  }

  ;(async () => {
    const fromBackend = await fetchIcordCookiesFromBackend({
      notify: false,
      silent: true,
      verify: false
    })
    if (stopped) {
      return
    }
    if (fromBackend) {
      apply(fromBackend)
      if (notify) {
        ElMessage.success('已从后台同步 iCoRD Cookie')
      }
      return
    }
    // 后台失败时，仍可接收本机扩展推送（若有人装了）
  })()

  const onMessage = (event) => {
    if (event.source !== window) {
      return
    }
    const data = event.data
    if (!data || data.source !== 'icord-cookie-helper' || data.type !== 'ICORD_COOKIES') {
      return
    }
    const detail = data.detail || {}
    if (!detail.complete || !detail.cookies) {
      return
    }
    if (apply(detail.cookies) && notify) {
      ElMessage.success('已从浏览器扩展同步 iCoRD Cookie')
    }
  }

  window.addEventListener('message', onMessage)
  window.postMessage({ source: 'icord-cookie-helper-page', type: 'REQUEST_ICORD_COOKIES' }, '*')

  return () => {
    stopped = true
    window.removeEventListener('message', onMessage)
  }
}

export function hasIcordCookieHelper() {
  return document.documentElement.getAttribute('data-icord-cookie-helper') === '1'
}
