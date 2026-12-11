/**
 * 飞书 / Lark 内置浏览器检测与外开引导。
 *
 * 公司 DLP（亿赛通等）只对白名单进程透明解密：Chrome/Edge 选文件时读到明文；
 * 飞书内置 WebView 通常不在白名单，读到的仍是密文。网页无法在内置里「变成上传浏览器」，
 * 只能一键跳到系统浏览器再上传。
 */

/** 产销汇总深链：外开后直达某一上传入口 */
export const MPS_UPLOAD_QUERY_KEY = 'mpsUpload'

/** 飞书桌面端：带此参数会强制用系统浏览器打开（V7.7+） */
export const FEISHU_JUMP_BROWSER_QUERY = 'lk_jump_to_browser'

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

/** 给 URL 加上飞书「强制系统浏览器打开」参数（不改变原 hash/路由） */
export function withFeishuJumpToBrowser(href = currentPageUrl()) {
  const raw = String(href || '').trim()
  if (!raw) return ''
  try {
    const url = new URL(raw, typeof window !== 'undefined' ? window.location.origin : 'http://local')
    url.searchParams.set(FEISHU_JUMP_BROWSER_QUERY, 'true')
    return url.toString()
  } catch (_) {
    const joiner = raw.includes('?') ? '&' : '?'
    return `${raw}${joiner}${FEISHU_JUMP_BROWSER_QUERY}=true`
  }
}

export async function copyPageUrlForExternalBrowser(url = currentPageUrl()) {
  const text = withFeishuJumpToBrowser(url) || String(url || '').trim()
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

function feishuSdk() {
  if (typeof window === 'undefined') return null
  return window.tt || window.lark || window.h5sdk || null
}

/**
 * 尽量跳出飞书内置 WebView，到 Chrome/Edge（才能 DLP 透明解密后上传）。
 * @returns {{ opened: boolean, mode: string }}
 */
export function tryOpenInSystemBrowser(url = currentPageUrl()) {
  const plain = String(url || '').trim()
  if (!plain || typeof window === 'undefined') {
    return { opened: false, mode: 'none' }
  }
  const target = withFeishuJumpToBrowser(plain) || plain
  const tt = feishuSdk()

  // 1) 官方：external:true → 系统浏览器（PC V3.38+）
  if (tt && typeof tt.openSchema === 'function') {
    try {
      tt.openSchema({
        schema: target,
        external: true,
        success() {},
        fail() {}
      })
      return { opened: true, mode: 'tt.openSchema.external' }
    } catch (_) {
      /* fall through */
    }
  }

  // 2) 带 lk_jump_to_browser 的直链（飞书会转系统浏览器）
  try {
    const a = document.createElement('a')
    a.href = target
    a.target = '_blank'
    a.rel = 'noopener noreferrer'
    document.body.appendChild(a)
    a.click()
    document.body.removeChild(a)
    return { opened: true, mode: 'lk_jump_to_browser' }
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
  '本地 Excel 本身是公司加密文件：Chrome/Edge 上传时系统会自动解密，飞书内置浏览器不会。请点「用系统浏览器打开」后再上传'

/**
 * 飞书内点「上传 / 导入」：尝试外开当前页到系统浏览器；失败则复制链接。
 * @returns {Promise<'opened'|'copied'|'failed'>}
 */
export async function feishuRedirectUploadToSystemBrowser(href = currentPageUrl()) {
  const url = withFeishuJumpToBrowser(href) || String(href || '').trim()
  if (!url) return 'failed'
  const result = tryOpenInSystemBrowser(url)
  if (result.opened) return 'opened'
  try {
    await copyPageUrlForExternalBrowser(url)
    return 'copied'
  } catch {
    return 'failed'
  }
}
