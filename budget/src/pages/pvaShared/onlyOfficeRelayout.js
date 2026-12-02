/**
 * ONLYOFFICE iframe 坐标校正（与个人页 Mine.vue relayoutFrame 同源）。
 * 只通知内部 resize / DPR 重建，不回写 iframe 像素宽高。
 *
 * @param {HTMLElement|null} host 页面根节点（Vue $el）
 * @param {string} iframeSelector 如 '.apm-frame' / '.apa-frame'
 * @param {{ lastDpr?: number }} state 用于跨屏 DPR 检测，可传 { lastDpr: undefined }
 */
export function relayoutOnlyOfficeIframe (host, iframeSelector, state) {
  const bag = state || {}
  const fix = () => {
    try {
      if (!host) return
      const f = host.querySelector(iframeSelector)
      if (!f) return
      const win = f.contentWindow
      if (!win) return
      const dpr = window.devicePixelRatio || 1
      if (bag.lastDpr != null && Math.abs(dpr - bag.lastDpr) >= 0.01) {
        bag.lastDpr = dpr
        if (typeof win.pvaRecreateEditor === 'function') {
          win.pvaRecreateEditor()
          return
        }
      }
      bag.lastDpr = dpr
      if (typeof win.pvaFitEditorSize === 'function') {
        win.pvaFitEditorSize()
      }
      const ed = win.pvaEditorInstance
      if (ed && typeof ed.resizeEditor === 'function') {
        ed.resizeEditor()
      }
    } catch (e) {
      // 未就绪 / 跨域
    }
  }
  setTimeout(fix, 200)
}