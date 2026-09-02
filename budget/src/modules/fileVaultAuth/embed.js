export const OUT_TH_PARENT_SHELL_MSG = 'out-th-parent-shell'

/** URL 是否带 embed=1（从管理中心 iframe 打开） */
export function isEmbedRequested() {
  if (typeof window === 'undefined') return false
  try {
    return new URLSearchParams(window.location.search).get('embed') === '1'
  } catch {
    return false
  }
}

/** @deprecated 请用 isEmbedRequested；保留别名避免旧引用报错 */
export function isEmbedMode() {
  return isEmbedRequested()
}
