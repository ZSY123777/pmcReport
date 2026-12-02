/**
 * 到料计划 · 在线表格（Luckysheet，可编辑）
 *
 * 和 Excel 一样能点选、编辑、用公式栏。
 * 首屏只渲染 400 行保证秒开，滚动到底部自动加载更多（每批 400 行，最多 2000 行）。
 */
(function () {
  'use strict'

  var API_BASE = (window.__APS_API_BASE__ || '/pva-api').replace(/\/+$/, '')
  var FIRST_BATCH = 400
  var NEXT_BATCH = 400
  var MAX_ROWS = 2000

  function $ (id) { return document.getElementById(id) }

  function readQuery () {
    var p = new URLSearchParams(window.location.search)
    return {
      id: (p.get('id') || '').trim(),
      sheet: (p.get('sheet') || '').trim(),
      mc: (p.get('mc') || '').trim(),
      filename: (p.get('filename') || '').trim()
    }
  }

  function progress (pct, text) {
    var p = $('loadingPct')
    var t = $('loadingText')
    if (p) p.textContent = pct ? pct + '%' : ''
    if (t && text) t.textContent = text
  }

  function showError (msg) {
    var l = $('loading')
    var e = $('error')
    if (l) l.style.display = 'none'
    if (e) e.style.display = 'flex'
    var m = $('errorMsg')
    if (m) m.textContent = msg || '加载失败'
  }

  function setHint (text) {
    var h = $('hintText')
    if (h) h.textContent = text || ''
  }

  function authHeaders () {
    var h = {}
    try {
      var t = localStorage.getItem('budget_fv_auth_token') || ''
      if (t) h['X-Budget-Fv-Auth'] = t
    } catch (e) { /* 忽略 */ }
    return h
  }

  /** 拉取前 maxRows 行（后端只解析这个范围，快很多）。 */
  function fetchSheet (meta, maxRows) {
    var url = API_BASE + '/arrival-plan-archive/' + encodeURIComponent(meta.id)
      + '/sheet-json?name=' + encodeURIComponent(meta.sheet)
      + '&maxRows=' + maxRows
      + (meta.mc ? '&mc=' + encodeURIComponent(meta.mc) : '')
    return fetch(url, { credentials: 'include', headers: authHeaders() })
      .then(function (res) {
        if (res.status === 401) throw new Error('登录已失效，请重新登录后再打开')
        if (res.status === 403) throw new Error('这个 Sheet 没有释放给你，请联系上传人')
        if (res.status === 404) throw new Error('存档或 Sheet 不存在')
        if (!res.ok) throw new Error('读取失败（HTTP ' + res.status + '）')
        return res.json()
      })
  }

  /** Luckysheet 算不了的公式降级成文本。 */
  function sanitize (sheetObj) {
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
    return sheetObj
  }

  function buildOptions (sheetObj, meta) {
    var data = sanitize(sheetObj)
    data.status = 1
    data.defaultRowHeight = data.defaultRowHeight || 20
    return {
      container: 'luckysheet',
      lang: 'zh',
      data: [data],
      title: meta.filename || '到料计划',
      // ==== 可编辑在线表格 ====
      showtoolbar: true,
      showsheetbar: false,
      showstatisticBar: true,
      sheetFormulaBar: true,
      enableAddRow: true,
      enableAddBackTop: false,
      allowEdit: true,
      allowCopy: true,
      showinfos: false,
      userInfo: false,
      myFolderUrl: null,
      functionButton: null,
      sheetRightClickConfig: {
        delete: false,
        copy: false,
        rename: false,
        color: false,
        hide: false,
        move: false
      }
    }
  }

  var state = { meta: null, loadedRows: 0, loadingMore: false, edits: {}, rowMap: null }

  /** 记录编辑：key = "row:col"。 */
  function markDirty (row, col, value) {
    var k = row + ':' + col
    if (value === null || value === undefined || String(value).trim() === '') {
      state.edits[k] = ''
    } else {
      state.edits[k] = String(value)
    }
    updateSaveBtn()
  }

  function updateSaveBtn () {
    var btn = $('btnSave')
    if (!btn) return
    var n = Object.keys(state.edits).length
    btn.disabled = n === 0
    btn.textContent = n > 0 ? ('保存到 Excel (' + n + ')') : '保存到 Excel'
    if (n > 0) {
      btn.classList.add('dirty')
    } else {
      btn.classList.remove('dirty')
    }
  }

  /** 绑定单元格编辑追踪：每 800ms 对比快照，收集用户改过的格子。 */
  function bindEditTracking () {
    var api = window.luckysheet
    if (!api) return
    var snapshot = takeSnapshot()
    setInterval(function () {
      var now = takeSnapshot()
      var changed = false
      Object.keys(now).forEach(function (k) {
        if (snapshot[k] !== now[k]) {
          var parts = k.split(':')
          markDirty(Number(parts[0]), Number(parts[1]), now[k])
          changed = true
        }
      })
      if (changed) {
        snapshot = now
      }
    }, 800)
  }

  /** 取当前所有单元格的值快照（key=row:col）。 */
  function takeSnapshot () {
    var out = {}
    try {
      var sheet = window.luckysheet.getSheet()
      if (!sheet) return out
      var data = sheet.data || []
      for (var r = 0; r < data.length; r++) {
        var row = data[r]
        if (!row) continue
        for (var c = 0; c < row.length; c++) {
          var cell = row[c]
          if (!cell) continue
          out[r + ':' + c] = cell.m === undefined || cell.m === null
            ? (cell.v === undefined || cell.v === null ? '' : String(cell.v))
            : String(cell.m)
        }
      }
    } catch (e) { /* 忽略 */ }
    return out
  }

  /** 提交保存。 */
  function doSave () {
    var keys = Object.keys(state.edits)
    if (!keys.length) return
    var btn = $('btnSave')
    btn.disabled = true
    btn.textContent = '正在保存…'
    var edits = keys.map(function (k) {
      var p = k.split(':')
      return { row: Number(p[0]), col: Number(p[1]), value: state.edits[k] }
    })
    var payload = {
      sheet: state.meta.sheet,
      edits: edits
    }
    if (state.rowMap && state.rowMap.length) {
      payload.rowMap = state.rowMap
    }
    fetch(API_BASE + '/arrival-plan-archive/' + encodeURIComponent(state.meta.id) + '/save'
      + (state.meta.mc ? '?mc=' + encodeURIComponent(state.meta.mc) : ''), {
      method: 'POST',
      credentials: 'include',
      headers: Object.assign({ 'Content-Type': 'application/json' }, authHeaders()),
      body: JSON.stringify(payload)
    })
      .then(function (res) { return res.json() })
      .then(function (body) {
        if (!body || body.code !== 200) {
          throw new Error((body && body.message) || '保存失败')
        }
        state.edits = {}
        updateSaveBtn()
        setHint('已保存 ' + body.data.written + ' 个单元格到 Excel 文件')
        // 提示跳过的行（如果有）
        if (body.data.skipped && body.data.skipped.length) {
          setHint('已保存 ' + body.data.written + ' 格；跳过：'
            + body.data.skipped.slice(0, 3).join('；'))
        }
      })
      .catch(function (e) {
        setHint('保存失败：' + (e && e.message ? e.message : e))
        updateSaveBtn()
      })
  }

  /** 增量追加：把后续批次的单元格写进当前表。 */
  function appendBatch (batchObj) {
    var api = window.luckysheet
    if (!api || !batchObj) return
    var stop = false
    ;(batchObj.celldata || []).forEach(function (cell) {
      if (stop) return
      try {
        var v = cell.v || {}
        api.setCellValue(cell.r, cell.c, { v: v.v, m: v.m, ct: v.ct }, { isRefresh: false })
      } catch (e) {
        stop = true // 出错就停止追加，避免刷爆控制台
      }
    })
    try { api.refresh() } catch (e) { /* 忽略 */ }
  }

  /** 滚动到底部自动加载下一批。 */
  function bindScrollLoad () {
    var host = $('luckysheet')
    if (!host) return
    var target = host.querySelector('.luckysheet-scrollbar-y') || host
    target.addEventListener('scroll', function () {
      if (state.loadingMore || state.loadedRows >= MAX_ROWS) return
      var nearBottom = target.scrollTop + target.clientHeight >= target.scrollHeight - 240
      if (!nearBottom) return
      state.loadingMore = true
      var next = Math.min(state.loadedRows + NEXT_BATCH, MAX_ROWS)
      setHint('正在加载更多行…（当前 ' + state.loadedRows + ' 行）')
      fetchSheet(state.meta, next)
        .then(function (obj) {
          appendBatch(obj)
          state.loadedRows = next
          setHint('已加载 ' + state.loadedRows + ' 行（可编辑；滚动可继续加载，最多 '
            + MAX_ROWS + ' 行）')
        })
        .catch(function (e) {
          setHint('加载更多失败：' + (e && e.message ? e.message : e))
        })
        .then(function () { state.loadingMore = false })
    })
  }

  /** 拉取 Sheet 列表，渲染页签。 */
  function loadSheetTabs (meta, activeName) {
    var box = $('sheetTabs')
    if (!box) return
    var url = API_BASE + '/arrival-plan-archive/' + encodeURIComponent(meta.id) + '/sheets'
      + (meta.mc ? '?mc=' + encodeURIComponent(meta.mc) : '')
    fetch(url, { credentials: 'include', headers: authHeaders() })
      .then(function (r) { return r.json() })
      .then(function (body) {
        var data = (body && body.data) || {}
        var names = []
        ;(data.sheets || []).forEach(function (s) { names.push(s.name) })
        if (!names.length) return
        box.innerHTML = ''
        names.forEach(function (name) {
          var b = document.createElement('button')
          b.type = 'button'
          b.className = 'sheet-tab' + (name === activeName ? ' active' : '')
          b.textContent = name
          b.addEventListener('click', function () {
            if (name === activeName) return
            // 切 Sheet：改 URL 并重新加载
            var q = new URLSearchParams(window.location.search)
            q.set('sheet', name)
            window.location.search = q.toString()
          })
          box.appendChild(b)
        })
      })
      .catch(function () { /* 页签失败不影响主流程 */ })
  }

  /**
   * 窗口尺寸变化后重算表格内部布局。
   *
   * <p>Luckysheet 只在你**主动调用** `luckysheet.resize()` 时才重算容器宽度、
   * 工具栏/公式栏高度和 grid 的 top。它自己没有绑 window.resize（分屏拖动、
   * 缩放、全屏都不触发）。不重算就会出现「点一个格子选中上面那个」——
   * 因为它拿到的鼠标 pageY 已经对应新布局，而内部行高起点还是旧的。</p>
   *
   * <p><b>跨屏拖动还要额外处理设备像素比（DPR）：</b>
   * 笔记本屏和外接屏的显示缩放通常不同（如 150% vs 100%），把窗口从一块屏
   * 拖到另一块时 DPR 会变。Canvas 渲染的表格依赖 DPR 换算物理像素，
   * 不重新 resize 就会出现「在哪块屏打开就哪块正常、拖到另一块就偏移」。
   * 浏览器没有 DPR 变化事件，只能用 matchMedia 监听当前 DPR 的分辨率查询，
   * 并在 resize 里兜底比对一次（Windows Chrome 的 matchMedia 有时不及时）。</p>
   */
  function bindResize () {
    var timer = null
    var currentDpr = window.devicePixelRatio || 1
    var dprQuery = null

    function relayout () {
      try {
        if (window.luckysheet && typeof window.luckysheet.resize === 'function') {
          window.luckysheet.resize({ success: function () {} })
        }
      } catch (e) { /* 忽略：不影响主流程 */ }
    }

    /** DPR 变了：多调几次 resize，让 Canvas 按新比例重绘并重算坐标 */
    function relayoutForDpr (oldDpr, newDpr) {
      console.info('[aps-viewer] DPR 变化 ' + oldDpr + ' → ' + newDpr + '，重算表格布局')
      relayout()
      setTimeout(relayout, 120)
      setTimeout(relayout, 400)
    }

    function onDprChange () {
      var dpr = window.devicePixelRatio || 1
      if (Math.abs(dpr - currentDpr) >= 0.01) {
        var old = currentDpr
        currentDpr = dpr
        watchDpr()
        relayoutForDpr(old, dpr)
      } else {
        // 同一 DPR 下分辨率微调，只需重挂监听
        watchDpr()
      }
    }

    function watchDpr () {
      if (dprQuery) {
        try {
          if (typeof dprQuery.removeEventListener === 'function') {
            dprQuery.removeEventListener('change', onDprChange)
          } else if (typeof dprQuery.removeListener === 'function') {
            dprQuery.removeListener(onDprChange)
          }
        } catch (ignore) { /* 忽略 */ }
      }
      var dpr = window.devicePixelRatio || 1
      try {
        dprQuery = window.matchMedia('(resolution: ' + dpr + 'dppx)')
      } catch (ignore) {
        dprQuery = null
        return
      }
      if (typeof dprQuery.addEventListener === 'function') {
        dprQuery.addEventListener('change', onDprChange)
      } else if (typeof dprQuery.addListener === 'function') {
        dprQuery.addListener(onDprChange)   // Safari 老版本
      }
    }

    function onResize () {
      if (timer) clearTimeout(timer)
      // 拖分屏时 resize 会高频触发，等布局稳定后再算，避免抖动
      timer = setTimeout(function () {
        // resize 里兜底检查 DPR：matchMedia 在某些浏览器不保证及时触发
        var dpr = window.devicePixelRatio || 1
        if (Math.abs(dpr - currentDpr) >= 0.01) {
          var old = currentDpr
          currentDpr = dpr
          watchDpr()
          relayoutForDpr(old, dpr)
        } else {
          relayout()
        }
      }, 180)
    }

    watchDpr()
    window.addEventListener('resize', onResize)
    window.addEventListener('orientationchange', onResize)
    document.addEventListener('fullscreenchange', onResize)
    if (window.visualViewport) {
      window.visualViewport.addEventListener('resize', onResize)
    }

    /*
      第三道保险：轮询 DPR。

      「查看」是在 el-dialog 里的 iframe，弹窗本身不会随浏览器窗口变尺寸；
      若用户把整个浏览器拖到另一块屏（DPR 不同的显示器），iframe 的 CSS
      尺寸可能完全不变 → resize 不触发；部分浏览器的 matchMedia resolution
      查询跨屏时也不派发 change。轮询才能覆盖这种「尺寸不变但 DPR 变」。
      1 秒一次，只有真的变了才 relayout，开销可忽略。
    */
    setInterval(function () {
      var dpr = window.devicePixelRatio || 1
      if (Math.abs(dpr - currentDpr) >= 0.01) {
        var old = currentDpr
        currentDpr = dpr
        watchDpr()
        relayoutForDpr(old, dpr)
      }
    }, 1000)

    window.addEventListener('focus', function () {
      var dpr = window.devicePixelRatio || 1
      if (Math.abs(dpr - currentDpr) >= 0.01) {
        var old = currentDpr
        currentDpr = dpr
        watchDpr()
        relayoutForDpr(old, dpr)
      }
    })
    // Ctrl+滚轮缩放不会触发 window.resize
    window.addEventListener('wheel', function (e) {
      if (e.ctrlKey || e.metaKey) {
        setTimeout(relayout, 80)
        setTimeout(relayout, 300)
      }
    }, { capture: true, passive: true })
    // 页签条出现/消失（异步渲染）也会改变 #stage 高度
    var host = $('sheetTabs')
    if (host && window.ResizeObserver) {
      try {
        new ResizeObserver(onResize).observe($('stage'))
      } catch (e) { /* 忽略 */ }
    }
    window.pvaRelayout = relayout
  }

  function init () {
    var meta = readQuery()
    state.meta = meta
    var chip = $('scopeChip')
    var title = $('fileTitle')

    if (meta.filename) {
      title.textContent = meta.filename
      document.title = meta.filename + ' · 到料计划'
    }
    if (meta.mc) chip.textContent = meta.mc

    if (!meta.id) {
      showError('缺少存档 id，无法打开')
      return
    }
    if (!meta.sheet) {
      showError('缺少 Sheet 名，请从列表里点具体 Sheet')
      return
    }

    progress(20, '正在读取数据…')
    setHint('在线表格（可编辑）· 首屏 ' + FIRST_BATCH + ' 行')
    loadSheetTabs(meta, meta.sheet)

    fetchSheet(meta, FIRST_BATCH)
      .then(function (sheetObj) {
        progress(70, '正在渲染表格…')
        state.loadedRows = Math.min(FIRST_BATCH, MAX_ROWS)
        // 保存行号映射：过滤视图必须靠它把「界面行」还原成「Excel 行」
        if (sheetObj.rowMap && sheetObj.rowMap.length) {
          state.rowMap = sheetObj.rowMap
        }
        var opts = buildOptions(sheetObj, meta)
        setTimeout(function () {
          try {
            window.luckysheet.create(opts)
            progress(100, '完成')
            setTimeout(function () {
              var l = $('loading')
              if (l) l.style.display = 'none'
              setHint('已加载 ' + state.loadedRows + ' 行（可编辑；改完点右上角「保存到 Excel」）')
              bindScrollLoad()
              bindEditTracking()
              bindResize()
              var btn = $('btnSave')
              if (btn) {
                btn.addEventListener('click', doSave)
              }
            }, 200)
          } catch (e) {
            console.error('Luckysheet 渲染失败:', e)
            showError('表格渲染失败：' + (e && e.message ? e.message : e))
          }
        }, 30)
      })
      .catch(function (e) {
        console.error('加载失败:', e)
        showError(e && e.message ? e.message : String(e))
      })
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init)
  } else {
    init()
  }
})()