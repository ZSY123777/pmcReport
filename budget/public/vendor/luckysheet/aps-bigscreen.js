/**
 * 到料计划 · 大屏看板（只读）
 *
 * 打开：/vendor/luckysheet/aps-bigscreen.html?id={存档id}
 * 可选：&sheet=Sheet名 指定打开哪个；&interval=20 轮播秒数
 */
(function () {
  'use strict'

  var API_BASE = (window.__APS_API_BASE__ || '/pva-api').replace(/\/+$/, '')
  var ROWS = 800
  var DEFAULT_INTERVAL = 20

  function $ (id) { return document.getElementById(id) }

  function readQuery () {
    var p = new URLSearchParams(window.location.search)
    return {
      id: (p.get('id') || '').trim(),
      sheet: (p.get('sheet') || '').trim(),
      mc: (p.get('mc') || '').trim(),
      interval: Number(p.get('interval') || DEFAULT_INTERVAL)
    }
  }

  function setMeta (text) {
    var m = $('meta')
    if (m) m.textContent = text || ''
  }

  function showError (msg) {
    var l = $('loading')
    var e = $('error')
    if (l) l.style.display = 'none'
    if (e) e.style.display = 'flex'
    var m = $('errorMsg')
    if (m) m.textContent = msg || '加载失败'
  }

  function authHeaders () {
    var h = {}
    try {
      var t = localStorage.getItem('budget_fv_auth_token') || ''
      if (t) h['X-Budget-Fv-Auth'] = t
    } catch (e) { /* 忽略 */ }
    return h
  }

  function get (path, params) {
    var q = []
    Object.keys(params || {}).forEach(function (k) {
      if (params[k] !== '' && params[k] !== undefined && params[k] !== null) {
        q.push(k + '=' + encodeURIComponent(params[k]))
      }
    })
    var url = API_BASE + path + (q.length ? '?' + q.join('&') : '')
    return fetch(url, { credentials: 'include', headers: authHeaders() })
      .then(function (res) {
        if (res.status === 401) throw new Error('登录已失效，请重新登录')
        if (!res.ok) throw new Error('请求失败（HTTP ' + res.status + '）')
        return res.json()
      })
  }

  var state = { meta: null, archive: null, sheets: [], index: 0, timer: null, auto: false }

  function loadArchive (meta) {
    return get('/arrival-plan-archive/list', { mc: meta.mc })
      .then(function (body) {
        var list = (body && body.data) || []
        if (!list.length) {
          throw new Error('还没有到料计划存档，请先在「TOP7瓶颈明细汇总」页上传一份')
        }
        var pick = meta.id
          ? list.filter(function (a) { return a.id === meta.id })[0]
          : list[0]
        if (!pick) {
          throw new Error('找不到指定的存档 id：' + meta.id)
        }
        return pick
      })
  }

  function loadSheet (meta, sheetName) {
    return get('/arrival-plan-archive/' + encodeURIComponent(meta.id) + '/sheet-json', {
      name: sheetName,
      maxRows: ROWS,
      mc: meta.mc
    })
  }

  function renderTabs () {
    var box = $('sheetTabs')
    if (!box) return
    box.innerHTML = ''
    state.sheets.forEach(function (name, i) {
      var b = document.createElement('button')
      b.type = 'button'
      b.className = 'sheet-tab' + (i === state.index ? ' active' : '')
      b.textContent = name
      b.addEventListener('click', function () {
        state.index = i
        showCurrent()
      })
      box.appendChild(b)
    })
  }

  function buildOptions (sheetObj, title) {
    ;(sheetObj.celldata || []).forEach(function (cell) {
      if (!cell.f) return
      var inner = cell.v && typeof cell.v === 'object' ? cell.v : null
      var hasValue = inner && inner.v !== undefined && inner.v !== null && inner.v !== ''
      if (!hasValue) {
        var shown = String(cell.f).charAt(0) === '=' ? String(cell.f) : '=' + cell.f
        if (inner) {
          inner.v = shown
          inner.m = shown
          inner.ct = inner.ct || { fa: '@', t: 's' }
          delete inner.f
        }
        delete cell.f
      }
    })
    sheetObj.calcChain = []
    sheetObj.status = 1
    return {
      container: 'luckysheet',
      lang: 'zh',
      data: [sheetObj],
      title: title,
      showtoolbar: false,
      showsheetbar: false,
      showstatisticBar: false,
      sheetFormulaBar: false,
      enableAddRow: false,
      allowEdit: false,
      allowCopy: true,
      showinfos: false,
      userInfo: false,
      myFolderUrl: null,
      functionButton: null
    }
  }

  function showCurrent () {
    var l = $('loading')
    if (l) l.style.display = 'flex'
    var name = state.sheets[state.index]
    renderTabs()
    loadSheet(state.meta, name)
      .then(function (sheetObj) {
        setMeta(state.archive.fileName + ' · ' + name
          + '（' + (state.index + 1) + '/' + state.sheets.length + '）')
        var opts = buildOptions(sheetObj, state.archive.fileName || '到料计划')
        if (window.luckysheet) {
          try { window.luckysheet.destroy() } catch (e) { /* 忽略 */ }
        }
        window.luckysheet.create(opts)
        setTimeout(function () {
          if (l) l.style.display = 'none'
        }, 200)
      })
      .catch(function (e) {
        showError(e && e.message ? e.message : String(e))
      })
  }

  /**
   * 窗口尺寸变化后重算表格内部布局。
   *
   * <p>Luckysheet 不会自己监听 window.resize，必须主动调用
   * `luckysheet.resize()`，否则分屏/缩放后点击命中会整体错位。</p>
   */
  function bindResize () {
    var timer = null
    function relayout () {
      try {
        if (window.luckysheet && typeof window.luckysheet.resize === 'function') {
          window.luckysheet.resize({ success: function () {} })
        }
      } catch (e) { /* 忽略 */ }
    }
    function onResize () {
      if (timer) clearTimeout(timer)
      timer = setTimeout(relayout, 180)
    }
    window.addEventListener('resize', onResize)
    window.addEventListener('orientationchange', onResize)
    document.addEventListener('fullscreenchange', onResize)
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', onResize)
    }
    window.addEventListener('wheel', function (e) {
      if (e.ctrlKey || e.metaKey) {
        setTimeout(relayout, 80)
        setTimeout(relayout, 300)
      }
    }, { capture: true, passive: true })
    window.pvaRelayout = relayout
  }
  bindResize()

  function stopAuto () {
    if (state.timer) {
      clearInterval(state.timer)
      state.timer = null
    }
    state.auto = false
    var b = $('btnAuto')
    if (b) b.textContent = '自动轮播：关'
  }

  function startAuto () {
    stopAuto()
    state.auto = true
    var b = $('btnAuto')
    if (b) b.textContent = '自动轮播：开（' + state.meta.interval + 's）'
    state.timer = setInterval(function () {
      state.index = (state.index + 1) % state.sheets.length
      showCurrent()
    }, Math.max(5, state.meta.interval) * 1000)
  }

  function bindButtons () {
    var prev = $('btnPrev')
    var next = $('btnNext')
    var auto = $('btnAuto')
    var full = $('btnFull')
    if (prev) {
      prev.addEventListener('click', function () {
        state.index = (state.index - 1 + state.sheets.length) % state.sheets.length
        showCurrent()
      })
    }
    if (next) {
      next.addEventListener('click', function () {
        state.index = (state.index + 1) % state.sheets.length
        showCurrent()
      })
    }
    if (auto) {
      auto.addEventListener('click', function () {
        if (state.auto) {
          stopAuto()
        } else {
          startAuto()
        }
      })
    }
    if (full) {
      full.addEventListener('click', function () {
        if (!document.fullscreenElement) {
          document.documentElement.requestFullscreen().catch(function () { /* 忽略 */ })
        } else {
          document.exitFullscreen().catch(function () { /* 忽略 */ })
        }
      })
    }
    document.addEventListener('keydown', function (e) {
      if (e.key === 'ArrowLeft' && prev) prev.click()
      if (e.key === 'ArrowRight' && next) next.click()
      if ((e.key === 'f' || e.key === 'F') && full) full.click()
    })
  }

  function init () {
    var meta = readQuery()
    state.meta = meta
    setMeta('正在加载…')

    loadArchive(meta)
      .then(function (archive) {
        state.archive = archive
        meta.id = archive.id
        state.sheets = archive.visibleSheets || []
        if (!state.sheets.length) {
          throw new Error('这份存档没有可查看的 Sheet')
        }
        var want = meta.sheet
        var idx = want ? state.sheets.indexOf(want) : 0
        state.index = idx >= 0 ? idx : 0
        bindButtons()
        showCurrent()
      })
      .catch(function (e) {
        showError(e && e.message ? e.message : String(e))
      })
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init)
  } else {
    init()
  }
})()