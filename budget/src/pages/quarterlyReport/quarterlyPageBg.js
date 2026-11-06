/**
 * 季度报告幻灯片底图。
 * public/ 下文件在 dist 根目录；生产 publicPath 为 /budget/ 时不能用 BASE_URL 拼路径（会 404）。
 * 走 webpack 资源 URL，nginx 会把 /budget/static/… 反代到 /static/…
 */
import pageBgBundled from './assets/innolight-page-bg.png'

export const QUARTERLY_PAGE_BG_URL = pageBgBundled

export async function loadPageBgDataUrl() {
  const url = QUARTERLY_PAGE_BG_URL
  try {
    const res = await fetch(url, { cache: 'force-cache' })
    if (!res.ok) return null
    const blob = await res.blob()
    return await new Promise((resolve, reject) => {
      const reader = new FileReader()
      reader.onload = () => resolve(reader.result)
      reader.onerror = reject
      reader.readAsDataURL(blob)
    })
  } catch {
    return null
  }
}
