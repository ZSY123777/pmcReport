/**
 * 飞书 / Lark 内置浏览器检测与外开引导。
 * 公司 DLP 常不给飞书进程透明解密，内置页上传的仍是密文 Excel。
 */

/** 产销汇总深链：外开后直达某一上传入口 */
export const MPS_UPLOAD_QUERY_KEY = 'mpsUpload'

export const MPS_UPLOAD_TARGETS = [
  { key: 'public', label: '公共上传', moduleId: 'mps-mod-public', stepKey: 'public' },
  { key: 'master', label: '项目信息', moduleId: 'mps-mod-master', stepKey: 'master' },
  { key: 'mine', label: '填写生成', moduleId: 'mps-mod-export', stepKey: 'export' },
  { key: 'edited', label: '手改上传', moduleId: 'mps-mod-output', stepKey: 'output' }
]

export function isFeishuInAppBrowser(ua = typeof navigator !== 'undefined' ? navigator.userAgent : '') {
  const text = String(ua || '')
  return /Lark|Feishu|LarkLocale|LarkContainer|FeishuLocale/i.test(text)
}

export function currentPageUrl() {
  if (typeof window === 'undefined' || !window.location) return ''
  return String(window.location.href || '')
}

export function normalizeMpsUploadTarget(raw) {
  const key = String(raw || '').trim().toLowerCase()
  return MPS_UPLOAD_TARGETS.some(item => item.key === key) ? key : ''
}

export function readMpsUploadTargetFromUrl(href = currentPageUrl()) {
  try {
    const url = new URL(href, typeof window !== 'undefined' ? window.location.origin : 'http://local')
    return normalizeMpsUploadTarget(url.searchParams.get(MPS_UPLOAD_QUERY_KEY))
  } catch (_) {
    return ''
  }
}

/** 在当前页 URL 上写入/替换 mpsUpload，便于外开后直达上传口 */
export function buildPageUrlForUploadTarget(target, href = currentPageUrl()) {
  const key = normalizeMpsUploadTarget(target) || 'mine'
  try {
    const url = new URL(href, typeof window !== 'undefined' ? window.location.origin : 'http://local')
    url.searchParams.set(MPS_UPLOAD_QUERY_KEY, key)
    return url.toString()
  } catch (_) {
    const base = String(href || '').split('#')[0]
    const joiner = base.includes('?') ? '&' : '?'
    return `${base}${joiner}${MPS_UPLOAD_QUERY_KEY}=${encodeURIComponent(key)}`
  }
}

/** 消费深链后从地址栏去掉参数，避免刷新反复弹窗 */
export function clearMpsUploadTargetFromUrl() {
  if (typeof window === 'undefined' || !window.history?.replaceState) return
  try {
    const url = new URL(window.location.href)
    if (!url.searchParams.has(MPS_UPLOAD_QUERY_KEY)) return
    url.searchParams.delete(MPS_UPLOAD_QUERY_KEY)
    const next = `${url.pathname}${url.search}${url.hash}`
    window.history.replaceState(window.history.state, '', next)
  } catch (_) {
    /* ignore */
  }
}

export async function copyPageUrlForExternalBrowser(url = currentPageUrl()) {
  const text = String(url || '').trim()
  if (!text) throw new Error('当前页面没有可复制的链接')
  if (typeof navigator !== 'undefined' && navigator.clipboard?.writeText) {
    await navigator.clipboard.writeText(text)
    return text
  }
  if (typeof document === 'undefined') throw new Error('无法复制链接')
  const area = document.createElement('textarea')
  area.value = text
  area.setAttribute('readonly', 'readonly')
  area.style.position = 'fixed'
  area.style.left = '-9999px'
  document.body.appendChild(area)
  area.select()
  const ok = document.execCommand('copy')
  document.body.removeChild(area)
  if (!ok) throw new Error('复制失败，请手动复制地址栏链接')
  return text
}

/**
 * 尽量跳出飞书内置 WebView。多数环境仍会留在飞书内，需配合「复制链接」。
 * @returns {{ opened: boolean, mode: string }}
 */
export function tryOpenInSystemBrowser(url = currentPageUrl()) {
  const target = String(url || '').trim()
  if (!target || typeof window === 'undefined') {
    return { opened: false, mode: 'none' }
  }

  const tt = window.tt || window.lark || window.h5sdk
  if (tt && typeof tt.openSchema === 'function') {
    try {
      tt.openSchema({ schema: target })
      return { opened: true, mode: 'tt.openSchema' }
    } catch (_) {
      /* fall through */
    }
  }

  try {
    const encoded = encodeURIComponent(target)
    const applink = `https://applink.feishu.cn/client/web_url/open?mode=window&url=${encoded}`
    const win = window.open(applink, '_blank', 'noopener,noreferrer')
    if (win) return { opened: true, mode: 'applink' }
  } catch (_) {
    /* fall through */
  }

  try {
    const a = document.createElement('a')
    a.href = target
    a.target = '_blank'
    a.rel = 'noopener noreferrer'
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    return { opened: true, mode: 'anchor' }
  } catch (_) {
    /* fall through */
  }

  try {
    const win = window.open(target, '_blank', 'noopener,noreferrer')
    if (win) return { opened: true, mode: 'window.open' }
  } catch (_) {
    /* ignore */
  }

  return { opened: false, mode: 'none' }
}

export const FEISHU_UPLOAD_BLOCK_TIP =
  '飞书内置浏览器无法解密公司加密 Excel，请用 Chrome / Edge 打开本页后再上传'
