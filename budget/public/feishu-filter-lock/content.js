/**
 * 跑在飞书表格页面内部（含 iframe）。
 * 每次布局变化都重新找按钮，锁住真实 DOM，并把坐标 postMessage 给外层页面。
 *
 * 工具栏按钮的可见文字在无障碍树里是英文 Filter / Freeze / Sort，
 * 中文界面则是 筛选 / 冻结 / 排序，两种都认。
 */
(function () {
  const SOURCE = 'aps-feishu-filter-lock'
  const LOCK = 'data-feishu-filter-locked'
  let timer = 0

  function norm (s) {
    return String(s == null ? '' : s).replace(/\s+/g, '')
  }

  function textOf (el) {
    return norm(el.innerText || el.textContent || '')
  }

  function visible (el) {
    const r = el.getBoundingClientRect()
    if (r.width < 8 || r.height < 8 || r.width > 220 || r.height > 80) return false
    const st = window.getComputedStyle(el)
    return st.display !== 'none' && st.visibility !== 'hidden' && Number(st.opacity) > 0.05
  }

  function collect (names) {
    const out = []
    const nodes = document.querySelectorAll('button, [role="button"], div, span')
    const limit = Math.min(nodes.length, 20000)
    for (let i = 0; i < limit; i++) {
      const el = nodes[i]
      if (!names.includes(textOf(el))) continue
      if (!visible(el)) continue
      out.push(el)
    }
    return out
  }

  function sameRow (a, b) {
    return Math.abs(a.getBoundingClientRect().top - b.getBoundingClientRect().top) <= 18
  }

  /** 工具栏「筛选」：和冻结或排序同一行的那一颗。 */
  function findToolbarFilter () {
    const filters = collect(['筛选', 'Filter'])
    const peers = collect(['冻结', '排序', 'Freeze', 'Sort'])
    for (const el of filters) {
      if (peers.some(p => sameRow(el, p))) {
        return el.closest('.toolbar-icon-container') || el
      }
    }
    return null
  }

  /** 已打开的「采购-姓名」视图菜单，整块锁住。 */
  function findOpenViewMenu () {
    const nodes = document.querySelectorAll('div, ul')
    const limit = Math.min(nodes.length, 8000)
    for (let i = 0; i < limit; i++) {
      const el = nodes[i]
      const t = textOf(el)
      if (!t.includes('新建视图以筛选') && !t.includes('取消筛选')) continue
      if (!/采购-/.test(t)) continue
      const r = el.getBoundingClientRect()
      if (r.width < 40 || r.height < 40 || r.width > 520) continue
      return el
    }
    return null
  }

  /** 已打开的列筛选面板（按值筛选）。 */
  function findValueFilterPopup () {
    const nodes = document.querySelectorAll('div')
    const limit = Math.min(nodes.length, 8000)
    for (let i = 0; i < limit; i++) {
      const el = nodes[i]
      const t = textOf(el)
      if (!t.includes('按值筛选') || !t.includes('按条件筛选')) continue
      const r = el.getBoundingClientRect()
      if (r.width < 80 || r.height < 80 || r.width > 640) continue
      return el
    }
    return null
  }
  function findBuyerHeader () {
    const hits = []
    const nodes = document.querySelectorAll('div, span, td, [role="gridcell"]')
    const limit = Math.min(nodes.length, 20000)
    for (let i = 0; i < limit; i++) {
      const el = nodes[i]
      if (textOf(el) !== '采购') continue
      if (!visible(el)) continue
      const r = el.getBoundingClientRect()
      if (r.top < 80 || r.height > 80) continue
      hits.push(el)
    }
    return hits
  }

  function lock (el) {
    if (!el || el.getAttribute(LOCK) === '1') return
    el.setAttribute(LOCK, '1')
    el.style.setProperty('pointer-events', 'none', 'important')
    el.style.setProperty('opacity', '0.45', 'important')
  }

  function rectOf (el) {
    const r = el.getBoundingClientRect()
    return {
      left: Math.round(r.left),
      top: Math.round(r.top),
      width: Math.round(r.width),
      height: Math.round(r.height)
    }
  }

  function scan () {
    const rects = []
    const btn = findToolbarFilter()
    if (btn) {
      lock(btn)
      rects.push(Object.assign({ key: 'toolbar-filter' }, rectOf(btn)))
    }
    const menu = findOpenViewMenu()
    if (menu) {
      lock(menu)
      rects.push(Object.assign({ key: 'view-menu' }, rectOf(menu)))
    }
    const popup = findValueFilterPopup()
    if (popup) {
      lock(popup)
      rects.push(Object.assign({ key: 'value-filter' }, rectOf(popup)))
    }
    findBuyerHeader().forEach((el, i) => {
      lock(el)
      rects.push(Object.assign({ key: 'buyer-' + i }, rectOf(el)))
    })
    try {
      window.parent.postMessage({ source: SOURCE, rects: rects }, '*')
    } catch (e) { /* ignore */ }
  }

  function schedule () {
    if (timer) return
    timer = window.setTimeout(() => {
      timer = 0
      scan()
    }, 80)
  }

  function boot () {
    if (!document.body) return
    new MutationObserver(schedule).observe(document.body, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['class', 'style']
    })
    window.addEventListener('resize', schedule)
    window.addEventListener('scroll', schedule, true)
    document.addEventListener('mousedown', (e) => {
      const t = e.target && e.target.closest && e.target.closest('[' + LOCK + ']')
      if (t) {
        e.preventDefault()
        e.stopPropagation()
      }
    }, true)
    scan()
    let n = 0
    const id = window.setInterval(() => {
      n += 1
      scan()
      if (n > 30) window.clearInterval(id)
    }, 400)
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot)
  } else {
    boot()
  }
})()
