/* 到料计划 · ONLYOFFICE 在线编辑页面 */
(function () {
  'use strict';

  var q = new URLSearchParams(location.search);
  var archiveId = (q.get('id') || '').trim();
  var mode = (q.get('mode') || 'edit').trim();

  var elEditor = document.getElementById('editor');
  var elMask = document.getElementById('mask');
  var elMaskText = document.getElementById('maskText');
  var elScope = document.getElementById('scopeTag');
  var btnReload = document.getElementById('btnReload');
  var btnFull = document.getElementById('btnFull');

  var editorInstance = null;
  var apiLoaded = false;
  /** 已拿到的编辑器配置，DPR 变化重建时复用（不重新请求，避免换 document.key 丢未保存内容） */
  var savedConfig = null;
  /** 管理员打开全表时无需滚到 A1（connector 会干扰大纲 +/- 点击） */
  var openSeeAll = false;
  /**
   * 用户是否刚刚按了保存（Ctrl+S / 顶栏保存）。
   * 只有它为 true 时，{@code onDocumentStateChange(false)} 才算「用户保存完成」，
   * 否则那是 fast 协同的自动同步，绝不能回写总表。
   */
  var userSavePending = false;
  /**
   * 「保存观察」是否已武装。
   *
   * <p>ONLYOFFICE 10 的表格编辑器<b>不触发 onRequestSave</b>，而按键在跨域
   * iframe 里我们也监听不到。所以改成：只要出现未提交改动（data=true）就武装，
   * 等 DS 落盘（data=false）立刻通知父页面开始转圈 + 轮询。</p>
   *
   * <p>这样即使用户是点工具栏保存 / 按 Ctrl+S / 鼠标点别处触发同步，
   * 前端都能第一时间给出「保存中」的反馈。</p>
   */
  var saveWatchArmed = false;

  function armSaveWatch () {
    saveWatchArmed = true;
  }
  /** 当前渲染所用的设备像素比。跨屏拖动时它会变，变了就必须重建编辑器。 */
  var currentDpr = window.devicePixelRatio || 1;
  function notifyParent (msg) {
    try {
      if (window.parent && window.parent !== window) {
        window.parent.postMessage(msg, window.location.origin);
      }
    } catch (e) { /* 忽略 */ }
  }

  function stage (message) {
    if (message) {
      tip(message);
      notifyParent({ type: 'pva-loading-stage', message: message });
    }
  }


  function fail(msg) {
    elMask.classList.remove('hidden');
    elMask.innerHTML = '<div class="err">' + msg + '</div>';
    // 文档服务器会把「下载失败」记在当前 document.key 上，同一把钥匙再打开不会重新下载。
    // 告诉父页面换一把钥匙再开一次。
    notifyParent({ type: 'pva-oo-download-failed', message: msg || '' });
  }

  function tip(text) {
    elMask.classList.remove('hidden');
    elMaskText.textContent = text;
  }

  /**
   * 加载超时保底：如果 onDocumentReady 迟迟不来，不能让用户一直看转圈。
   *
   * <p>踩过的坑：ONLYOFFICE 有时会话其实已经建好（CommandService 能查到用户），
   * 但 onDocumentReady 没回调；遮罩就一直挂在「正在打开表格…」。
   * 这里给一个硬超时：到点就撤遮罩，并提示可以刷新；同时把真实状态告诉用户，
   * 不再假装还在加载。</p>
   */
  var loadGuardTimer = null;
  var loadGuardFired = false;

  function armLoadGuard () {
    if (loadGuardTimer) {
      clearTimeout(loadGuardTimer);
    }
    loadGuardFired = false;
    loadGuardTimer = setTimeout(function () {
      if (loadGuardFired) {
        return;
      }
      loadGuardFired = true;
      // 已经 ready 过就不动
      if (elMask.classList.contains('hidden')) {
        return;
      }
      console.warn('[aps-oo] 加载超时：onDocumentReady 未触发，自动撤掉遮罩');
      elMask.classList.add('hidden');
      notifyParent({ type: 'pva-loading-stage', message: '' });
      notifyParent({ type: 'pva-editor-timeout' });
    }, 25000);
  }

  function clearLoadGuard () {
    loadGuardFired = true;
    if (loadGuardTimer) {
      clearTimeout(loadGuardTimer);
      loadGuardTimer = null;
    }
  }

  function authHeaders() {
    var h = {};
    try {
      var t = localStorage.getItem('budget-fv-auth-token')
        || localStorage.getItem('budget_fv_auth_token') || '';
      if (t) {
        h['X-Budget-Fv-Auth'] = t;
      }
    } catch (ignore) {}
    return h;
  }

  /** 统一的 API 请求（带上文件库登录态） */
  function api(path, opts) {
    var o = opts || {};
    o.credentials = 'include';
    o.headers = o.headers || {};
    var ah = authHeaders();
    Object.keys(ah).forEach(function (k) {
      o.headers[k] = ah[k];
    });
    return fetch('/pva-api' + path, o).then(function (r) {
      if (r.status === 401) {
        throw new Error('未登录或登录已失效，请从系统门户重新进入');
      }
      return r.json();
    }).then(function (j) {
      if (!j || j.code !== 200) {
        throw new Error((j && j.message) || '接口返回异常');
      }
      return j.data;
    });
  }

  /** 动态加载 ONLYOFFICE 的 api.js（只需一次） */
  function loadApi(apiJs) {
    if (apiLoaded || window.DocsAPI) {
      apiLoaded = true;
      return Promise.resolve();
    }
    return new Promise(function (resolve, reject) {
      var s = document.createElement('script');
      s.src = apiJs;
      s.async = true;
      s.onload = function () { apiLoaded = true; resolve(); };
      s.onerror = function () {
        reject(new Error('无法加载编辑器脚本：' + apiJs +
          '\n请确认文档服务器已启动、且浏览器能访问该地址。'));
      };
      document.head.appendChild(s);
      setTimeout(function () {
        if (!apiLoaded) {
          reject(new Error('加载编辑器脚本超时（30 秒）：' + apiJs));
        }
      }, 30000);
    });
  }

  /**
     * 编辑器铺满视口，起点固定在 (0,0)。
     *
     * <p>这里刻意<b>不做任何像素取整</b>。之前为了消除 48px×110%=52.8 的小数，
     * 用 devicePixelRatio 把 top 取整后回写，结果把编辑区整体下推了半行，
     * 表现就是「点一个格子选中上面那个」——偏移反而更明显。</p>
     *
     * <p>正确做法：编辑区从视口原点开始，宽度高度都用 100%，
     * CSS 由 #main { position:fixed; top:0; left:0; width:100vw; height:100vh } 保证，
     * 完全不参与任何会引入小数的计算。缩放/全屏只需通知编辑器重新布局。</p>
     */
    function fitEditorSize() {
      if (!elEditor) {
        return;
      }
      elEditor.style.width = '100%';
      elEditor.style.height = '100%';
      if (editorInstance && typeof editorInstance.resizeEditor === 'function') {
        try {
          editorInstance.resizeEditor();
        } catch (ignore) {}
      }
    }

    /**
     * 强制保存（等价于编辑器里按 Ctrl+S）。
     *
     * <p>为什么统一成一个函数：页面顶栏的「提交」按钮和键盘 Ctrl+S 必须
     * 完全等价 —— 两处各写一套迟早会不一致（一个 forcesave、一个只提交变更）。
     * 这里都走 {@code serviceCommand('forcesave')}，让文档服务器立刻回传文件，
     * 后端才有机会做「禁止新增行」等业务校验。</p>
     *
     * @return true=已发出保存请求；false=编辑器还没就绪
     */
    /**
     * 递归收集所有可访问的 document，返回最深层那一个。
     *
     * <p>ONLYOFFICE 的编辑器不是直接铺在 aps-oo.html 上，而是 DocsAPI 在
     * #editor 里又插了一层 iframe（甚至多层）。Ctrl+S 的监听在**最深那层**
     * 文档里，所以必须递归找到它，往中间层派发是没用的。</p>
     */
    function deepestDocument() {
      var best = null
      var bestDepth = -1
      function walk(win, depth) {
        if (!win || depth > 5) {
          return
        }
        var doc = null
        try {
          doc = win.document
        } catch (e) {
          return   // 跨域，放弃这一支
        }
        if (!doc) {
          return
        }
        if (depth > bestDepth) {
          bestDepth = depth
          best = doc
        }
        var frames = []
        try {
          frames = doc.querySelectorAll('iframe')
        } catch (e) {
          return
        }
        for (var i = 0; i < frames.length; i++) {
          try {
            walk(frames[i].contentWindow, depth + 1)
          } catch (e) {
            // 该层跨域，跳过
          }
        }
      }
      walk(window, 0)
      return best
    }

    function makeCtrlSKeyEvent (doc, win) {
      try {
        return new KeyboardEvent('keydown', {
          key: 's', code: 'KeyS', keyCode: 83, which: 83,
          ctrlKey: true, bubbles: true, cancelable: true
        })
      } catch (e) {
        var ev = doc.createEvent('KeyboardEvent')
        ev.initKeyboardEvent('keydown', true, true, win || window, 's', 0, '', false, false)
        return ev
      }
    }

    /**
     * 向编辑器内部 iframe 派发 Ctrl+S（与用户在表里按快捷键同一路径）。
     */
    function dispatchCtrlSToEditor () {
      var fired = false
      var editorEl = document.getElementById('editor')
      if (editorEl) {
        var queue = [editorEl]
        while (queue.length > 0) {
          var node = queue.shift()
          var list = node.querySelectorAll ? node.querySelectorAll('iframe') : []
          for (var i = 0; i < list.length; i++) {
            var fr = list[i]
            queue.push(fr)
            try {
              if (typeof fr.focus === 'function') {
                fr.focus()
              }
              var w = fr.contentWindow
              var doc = w.document
              var target = doc.activeElement || doc.body || doc
              var ev = makeCtrlSKeyEvent(doc, w)
              target.dispatchEvent(ev)
              doc.dispatchEvent(ev)
              if (typeof w.dispatchEvent === 'function') {
                w.dispatchEvent(ev)
              }
              fired = true
            } catch (e) {
              // 跨域：该层无法注入按键
            }
          }
        }
      }
      var deep = deepestDocument()
      if (deep && deep !== document) {
        try {
          var ev2 = makeCtrlSKeyEvent(deep, deep.defaultView)
          var t = deep.activeElement || deep.body || deep
          t.dispatchEvent(ev2)
          deep.dispatchEvent(ev2)
          fired = true
        } catch (e2) { /* 忽略 */ }
      }
      return fired
    }

    /**
     * 10.0 起 {@code serviceCommand} 已被移除（7.5 的 saves 走它）。
     * 现在正确入口是 {@code connector.executeMethod('ForceSave')}，
     * 但它需要异步拿 connector，所以这里把「发起保存」统一改为 Promise 风格。
     *
     * @return Promise&lt;boolean&gt; true=已下发
     */
    function forceSaveViaConnector () {
      return new Promise(function (resolve) {
        var sent = false
        var viaOk = withEditorConnector(function (connector) {
          // 10.0 的表格 API：ForceSave 立刻让 DS 回传文件（等价 7.5 的 forcesave）
          var methods = ['ForceSave', 'Save']
          var k
          for (k = 0; k < methods.length; k++) {
            try {
              connector.executeMethod(methods[k])
              console.info('[aps-oo] connector.' + methods[k] + ' 已发出')
              sent = true
              break
            } catch (e) {
              /* 试下一个 */
            }
          }
          setTimeout(function () {
            try { connector.disconnect() } catch (ignore) {}
          }, 1200)
        }, function () {
          resolve(sent)
        })
        if (!viaOk) {
          resolve(false)
        }
      })
    }

    /**
     * 7.5 的兼容入口：存在 serviceCommand 时直接调用。
     * 10.0 上它不存在，返回 false 交给 connector 路径。
     */
    function forceSaveViaServiceCommand () {
      if (!editorInstance || typeof editorInstance.serviceCommand !== 'function') {
        return false
      }
      var pairs = [
        ['save', ''],
        ['forcesave', ''],
        ['forceSave', ''],
        ['ForceSave', '']
      ]
      var j
      for (j = 0; j < pairs.length; j++) {
        try {
          editorInstance.serviceCommand(pairs[j][0], pairs[j][1])
          console.info('[aps-oo] serviceCommand(' + pairs[j][0] + ') 已发出')
          return true
        } catch (e) {
          /* 试下一组 */
        }
      }
      var oneArg = ['save', 'forcesave', 'forceSave', 'ForceSave']
      for (j = 0; j < oneArg.length; j++) {
        try {
          editorInstance.serviceCommand(oneArg[j])
          console.info('[aps-oo] serviceCommand("' + oneArg[j] + '") 已发出')
          return true
        } catch (e2) {
          /* 试下一个 */
        }
      }
      return false
    }

    /**
     * 顶栏保存：把「保存」丢进已经打开的表格，走和 Ctrl+S 相同的那一下。
     * 不再每次 createConnector（那一步要等编辑器握手，按钮就会一直转）。
     */
    function postNativeSave () {
      var host = document.getElementById('editor')
      if (!host) {
        return false
      }
      var frames = host.getElementsByTagName('iframe')
      var posted = false
      var i
      for (i = 0; i < frames.length; i++) {
        try {
          if (frames[i].contentWindow) {
            frames[i].contentWindow.postMessage({ type: 'pva-native-save' }, '*')
            posted = true
          }
        } catch (e) { /* 忽略 */ }
      }
      return posted
    }

    var lastForceAt = 0
    function forceSave () {
      var nowForce = Date.now()
      if (nowForce - lastForceAt < 800) {
        return true
      }
      lastForceAt = nowForce
      if (!editorInstance) {
        console.warn('[aps-oo] forceSave: 编辑器还没就绪')
        return false
      }
      userSavePending = true
      var posted = postNativeSave()
      notifyParent({ type: 'pva-save-start' })
      if (!posted) {
        notifyParent({ type: 'pva-user-save' })
      }
      console.info('[aps-oo] 顶栏保存已交给表格（与 Ctrl+S 同一条）')
      return true
    }

    /**
     * 打开后滚到 A1，避免个人视图默认落在最下面一行。
     *
     * <p><b>只在必要时调用，且只调一次</b>：{@code connector.callCommand} 会抢走
     * 编辑器的命令通道，10.0 的 fast 协同模式下如果反复调用，用户点行/列分组的
     * {@code +/−} 就没反应（表现为「折叠按钮点了动不了」）。
     * 正常情况下个人视图在生成时已用 POI {@code pinSheetViewToTop} 把视口固定在 A1，
     * 这里只是兜底。</p>
     */
    function scrollEditorToTop () {
      withEditorConnector(function (connector) {
        try {
          connector.callCommand(function () {
            try {
              var sheet = Api.GetActiveSheet();
              if (sheet && sheet.GetRange) {
                var rng = sheet.GetRange('A1');
                if (rng && rng.Select) {
                  rng.Select();
                }
              }
            } catch (e1) { /* 忽略 */ }
          }, function () {
            try { connector.disconnect(); } catch (ignore) {}
          });
        } catch (e2) {
          try { connector.disconnect(); } catch (ignore) {}
        }
      });
    }

    function scheduleScrollTop () {
      // 单次、且延后到编辑器完全空闲：多档 + connector 抢通道会让分组按钮失灵
      setTimeout(scrollEditorToTop, 1500);
    }

    /** 从文档中移除 ONLYOFFICE 注入的结构，便于重建 */
    function disposeEditor() {
      if (editorInstance && typeof editorInstance.destroyEditor === 'function') {
        try {
          editorInstance.destroyEditor();
        } catch (ignore) {}
      }
      editorInstance = null;
      if (elEditor) {
        elEditor.innerHTML = '';
      }
    }

    /**
     * 用已缓存的配置重建编辑器。
     *
     * <p><b>为什么必须重建、不能只 resize：</b>
     * ONLYOFFICE 在初始化时读一次 {@code window.devicePixelRatio}，之后把它
     * 缓存在内部（用于 canvas 渲染和点击坐标反算）。笔记本屏和外接屏的显示
     * 缩放通常不同（比如 150% vs 100%），DPR 就不同。把浏览器窗口从一块屏
     * 拖到另一块屏时 DPR 变了，但编辑器还在用旧值算坐标 ——
     * 于是「在哪块屏上打开就哪块正常，拖到另一块就偏移」。
     * resizeEditor() 只重算布局，不会重读 DPR，所以必须 destroy 后重建。</p>
     *
     * <p>复用 {@code savedConfig} 而不是重新请求接口：document.key 不变，
     * 已保存的内容不会丢，重建后仍是同一份文档。</p>
     */
    function recreateEditor(reason) {
      if (!savedConfig || !window.DocsAPI) {
        return;
      }
      try {
        disposeEditor();
        fitEditorSize();
        var cfg = savedConfig;
        cfg.events = cfg.events || {};
        editorInstance = new window.DocsAPI.DocEditor('editor', cfg);
        console.info('[aps-oo] 编辑器已重建：' + reason
          + '（DPR ' + currentDpr + '）');
      } catch (e) {
        console.warn('[aps-oo] 重建编辑器失败：', e);
      }
    }

    /**
     * 检测设备像素比是否变化。
     *
     * <p>浏览器没有 DPR 变化事件，只能用 matchMedia 监听「当前 DPR 对应分辨率」
     * 的切换 —— 这是社区通用的做法：构造一条 {@code (resolution: Xdppx)} 查询，
     * 它一旦失效就说明 DPR 不是 X 了，此时读新的 devicePixelRatio 并重新挂监听。</p>
     */
    var dprMediaQuery = null;
    function watchDprChange() {
      if (dprMediaQuery && typeof dprMediaQuery.removeEventListener === 'function') {
        dprMediaQuery.removeEventListener('change', onDprChange);
      }
      var dpr = window.devicePixelRatio || 1;
      try {
        dprMediaQuery = window.matchMedia('(resolution: ' + dpr + 'dppx)');
      } catch (ignore) {
        dprMediaQuery = null;
        return;
      }
      if (typeof dprMediaQuery.addEventListener === 'function') {
        dprMediaQuery.addEventListener('change', onDprChange);
      } else if (typeof dprMediaQuery.addListener === 'function') {
        // Safari 老版本
        dprMediaQuery.addListener(onDprChange);
      }
    }

    function onDprChange() {
      var dpr = window.devicePixelRatio || 1;
      if (Math.abs(dpr - currentDpr) < 0.01) {
        // 只是重建查询（同一 DPR 下分辨率微调），不需要重建编辑器
        watchDprChange();
        return;
      }
      console.info('[aps-oo] DPR 变化 ' + currentDpr + ' → ' + dpr
        + '，重建编辑器以校正点击坐标');
      currentDpr = dpr;
      watchDprChange();
      // 给浏览器一点时间完成新屏的布局，再重建
      setTimeout(function () { recreateEditor('跨屏 DPR 变化'); }, 260);
    }

    /**
     * 拿到编辑器 connector，兼容 7.5 与 10.x。
     *
     * <ul>
     *   <li>7.5：{@code createConnector()} 同步返回 connector（旧写法把 function 当参数传会拿不到）；</li>
     *   <li>10.0：{@code createConnector()} 返回 <b>Promise</b>，必须 await / then。</li>
     * </ul>
     *
     * <p>两种都试，谁先给出可用 connector 用谁 —— 升级 DS 时不用改业务代码。</p>
     *
     * @param run     拿到 connector 后执行的逻辑
     * @param onDone  全部路径结束后回调（可选，用于释放 UI 状态）
     * @return true=已发起（异步结果通过 run 回调体现）
     */
    function withEditorConnector(run, onDone) {
      if (!editorInstance || typeof editorInstance.createConnector !== 'function') {
        if (typeof onDone === 'function') {
          onDone(false);
        }
        return false;
      }
      var handled = false;
      function use(connector) {
        if (handled || !connector || typeof connector.callCommand !== 'function'
            && typeof connector.executeMethod !== 'function') {
          return false;
        }
        handled = true;
        try {
          run(connector);
        } catch (e) {
          console.warn('[aps-oo] connector 执行失败', e);
        }
        return true;
      }
      // ① 10.x：返回 Promise
      try {
        var maybe = editorInstance.createConnector();
        if (maybe && typeof maybe.then === 'function') {
          maybe.then(function (c) {
            if (!use(c)) {
              if (typeof onDone === 'function') {
                onDone(false);
              }
            }
          }, function (err) {
            console.warn('[aps-oo] createConnector(Promise) 失败', err);
            if (typeof onDone === 'function') {
              onDone(false);
            }
          });
          return true;
        }
        // ② 7.5：同步返回
        if (use(maybe)) {
          return true;
        }
      } catch (e) {
        console.warn('[aps-oo] createConnector() 抛错', e);
      }
      // ③ 极老版本：回调式
      try {
        editorInstance.createConnector(function (c) {
          if (!use(c) && typeof onDone === 'function') {
            onDone(false);
          }
        });
        return true;
      } catch (e2) {
        console.warn('[aps-oo] createConnector 回调式失败', e2);
      }
      if (typeof onDone === 'function') {
        onDone(false);
      }
      return false;
    }

    function scheduleOutlineRelayout() {
      // 只在首次布局完成后做一次。10.0 反复 resizeEditor 会让分组的 +/- 点击失效
      // （编辑器正在重排时点击被丢弃）。
      setTimeout(fitEditorSize, 300);
    }

    function start() {
    if (!archiveId) {
      fail('缺少存档 id。请从「TOP7瓶颈明细汇总」页面点「在线编辑」进入。');
      return;
    }
    stage('① 正在获取编辑器配置…');

    var personalQ = (q.get('personal') || '').trim();
    var mcQ = (q.get('mc') || '').trim();
    // 注意：这里的 v 会参与后端 documentKey 的计算，进而决定 DS 是否复用
    // 已解析的文档。**不能用 Date.now()** —— 那样每次打开 key 都变，
    // DS 会把同一份文件当成新文档重新下载+解析（打开慢的主因之一）。
    // 只在前端显式要求刷新（q.t 存在）时才带 bust。
    var configUrl = '/onlyoffice/' + archiveId + '/config?mode=' + encodeURIComponent(mode);
    var bustQ = (q.get('t') || '').trim();
    if (bustQ) {
      configUrl += '&v=' + encodeURIComponent(bustQ);
    }
    if (personalQ === '1' || personalQ.toLowerCase() === 'true') {
      configUrl += '&personal=1';
    }
    // MC 填写页：进入「基表共享 + 本人增量」模式。只认显式 1/true，
    // 不能把普通 API 里的 mc=登录名 透传过来，否则所有页面都会误进 MC 模式。
    if (mcQ === '1' || mcQ.toLowerCase() === 'true') {
      configUrl += '&mc=1';
    }
    api(configUrl)
      .then(function (data) {
        openSeeAll = !!(data && data.seeAll);
        if (elScope) {
          elScope.textContent = data.rowScope || '';
          if (data.seeAll) {
            elScope.className = 'tag warn';
          }
        }
        stage('② 正在加载文档组件（ONLYOFFICE）…');
        return loadApi(data.apiJs).then(function () {
          return data;
        });
      })
      .then(function (data) {
        openSeeAll = !!(data && data.seeAll);
        stage('③ 正在打开表格…');
        var cfg = data.config;
        disposeEditor();
        fitEditorSize();
        // 不传宽度/高度，让编辑器按占位 div 的尺寸自适应。
        // 之前传 '100%' 会让 ONLYOFFICE 反复测量父容器，
        // 在父容器尺寸刚变过的那一帧测到中间值 → 内部坐标缓存偏一行。
        delete cfg.width;
        delete cfg.height;
        var editorWasDirty = false;
        function parentSaveStart () {
          notifyParent({ type: 'pva-save-start' });
        }
        function parentSavePoll () {
          notifyParent({ type: 'pva-save-check' });
        }
        cfg.events = {
          onDocumentReady: function () {
            console.info('[aps-oo] event: onDocumentReady');
            editorWasDirty = false;
            userSavePending = false;
            // 清掉加载超时保底：文档已就绪
            clearLoadGuard();
            // 先撤遮罩：任何后续副作用（挂快捷键、滚到 A1）都不能把
            // 「正在打开表格…」永远留在屏幕上。之前 installSaveShortcut 放在
            // 撤遮罩之前，一旦它抛错，用户就永远卡在转圈。
            elMask.classList.add('hidden');
            notifyParent({ type: 'pva-loading-stage', message: '' });
            try {
              installSaveShortcut();
            } catch (e1) {
              console.warn('[aps-oo] installSaveShortcut 失败（不影响打开）', e1);
            }
            // 打开时不要再 call connector 去滚到 A1 / 重排大纲。
            // 个人视图生成时已经钉在 A1；这里再连一次会把表格卡住好几秒。
            notifyParent({ type: 'pva-editor-ready' });
          },
          onError: function (e) {
            var msg = '编辑器错误';
            try {
              msg += '：' + (e && e.data ? JSON.stringify(e.data) : '未知');
            } catch (ignore) {}
            console.warn('[aps-oo] event: onError', msg);
            fail(msg);
          },
          /** DS 报「信息」类提示（含下载失败等）：记日志 + 展示，别让用户干等。 */
          onInfo: function (e) {
            try {
              console.info('[aps-oo] event: onInfo', e && e.data ? JSON.stringify(e.data) : '');
            } catch (ignore) { /* 忽略 */ }
          },
          /** DS 报「警告」（最常见是文件下载失败 errorCode -4）。 */
          onWarning: function (e) {
            var detail = '';
            try {
              detail = e && e.data ? JSON.stringify(e.data) : '';
            } catch (ignore) { detail = ''; }
            console.warn('[aps-oo] event: onWarning', detail);
            // 下载失败时 DS 不会触发 onDocumentReady，遮罩会一直转 —— 必须显式报错
            if (detail.indexOf('-4') >= 0 || detail.indexOf('download') >= 0
                || detail.indexOf('下载') >= 0) {
              fail('文档服务器拉取表格失败（errorCode -4）。\n\n'
                  + '请点「刷新」重试；若持续失败，说明 pva-api 下载接口对文档服务器不可达。\n'
                  + detail);
            }
          },
          /** DS 提示文件在本端已过期（别人改过）：直接刷新配置重新拉。 */
          onRequestRefreshFile: function () {
            // 不能在这里 location.reload()。
            // 每次重新拉 config 都会换下载令牌，document.key 却不变，
            // DS 立刻再发一次 onRequestRefreshFile，页面就 1 秒一圈地
            // 「获取编辑器配置 / 打开表格」。
            console.info('[aps-oo] onRequestRefreshFile：保持当前文档，不重新打开');
          },
          onRequestClose: function () {
            window.close();
          },
          /**
           * ONLYOFFICE 10 的表格编辑器<b>不触发</b> {@code onRequestSave}
           * （该事件只有文本文档支持），所以 Ctrl+S 只能靠这里兜底。
           *
           * <p><b>怎么区分「用户保存」和「自动同步」</b>：</p>
           * <ul>
           *   <li>{@code data=true} —— 有未提交改动，仅记录 dirty，<b>不保存</b>；</li>
           *   <li>{@code data=false} —— 文档已落盘到 DS。在 fast 协同模式下这个会在
           *       自动同步后也触发，但如果<b>用户在 2 秒内按过 Ctrl+S</b>
           *       （{@code userSavePending}），那就认定是他保存的。</li>
           * </ul>
           *
           * <p>这样「插一行不动」不会触发保存（不按 Ctrl+S 就没有 userSavePending），
           * 而「按 Ctrl+S」一定会走保存。</p>
           */
          /**
           * ⚠️ 这个事件**只用来记录 dirty，绝不触发任何保存/转圈**。
           *
           * <p>踩过的坑：ONLYOFFICE 会把「放大缩小、调列宽、折叠行列、切 Sheet」
           * 也当作文档状态变化（data=true/false 都发）。之前在这里
           * {@code armSaveWatch()} + {@code parentSaveStart()}，
           * 结果用户只是缩放了一下，页面就弹「已保存」。</p>
           *
           * <p>现在唯一的保存入口是：<b>点保存按钮 / 按 Ctrl+S</b>
           * （{@code forceSave} 与 {@code installSaveShortcut}）。</p>
           */
          onDocumentStateChange: function (event) {
            editorWasDirty = !!(event && event.data);
            // 什么都不做 —— 见上面的说明
          },
          /** 表格编辑器多数版本不发这个事件；发了就和按钮走同一条保存。 */
          onRequestSave: function () {
            console.info('[aps-oo] onRequestSave')
            forceSave()
          }
        };
        // 加载超时保底：25 秒内 onDocumentReady 没来就撤遮罩（见 armLoadGuard）
        armLoadGuard();
        editorInstance = new window.DocsAPI.DocEditor('editor', cfg);
        // 存下配置：跨屏 DPR 变化时用它重建，避免重新请求换掉 document.key
        savedConfig = cfg;
      })
      .catch(function (err) {
        fail(err.message || String(err));
      });
  }

  /**
   * 捕获用户按 Ctrl+S。
   *
   * <p>ONLYOFFICE 10 的表格编辑器<b>不触发 onRequestSave</b>，按键又发生在
   * 跨域 iframe 里，父窗口默认收不到。所以必须：</p>
   * <ol>
   *   <li>在本页面 window 上挂 capture 监听（焦点在编辑区外时有效）；</li>
   *   <li>用 {@code MutationObserver} 持续观察：DS 的 iframe 是动态插入的，
   *       只在 onDocumentReady 时找一次经常找不到；每次新 iframe 出现都挂一份。</li>
   * </ol>
   */
  function installSaveShortcut () {
    var lastFire = 0

    function onKey (e) {
      var saveKey = (e.key === 's' || e.key === 'S' || e.keyCode === 83)
      if (!saveKey) {
        return
      }
      if (!(e.ctrlKey || e.metaKey) || e.altKey) {
        return
      }
      // 父页面与各个 iframe 各挂一份，一次按键可能来多次
      var now = Date.now()
      if (now - lastFire < 500) {
        return
      }
      lastFire = now

      try {
        e.preventDefault()
        e.stopPropagation()
      } catch (ignore) { /* 忽略 */ }

      // 焦点在本页（不在表格里）时，和顶栏按钮一样交给表格自己保存。
      console.info('[aps-oo] Ctrl+S')
      forceSave()
    }

    /**
     * 把 Ctrl+S 挂进 ONLYOFFICE 表格文档。
     * 表格是跨域 iframe，外层 keydown 进不去，所以要在编辑器自己的 document 上听。
     */
    function installEditorCtrlS () {
      withEditorConnector(function (connector) {
        try {
          connector.callCommand(function () {
            if (window.__pvaCtrlSInstalled) {
              return
            }
            window.__pvaCtrlSInstalled = true
            function pvaInvokeEditorSave () {
              var list = []
              try { if (window.Asc && window.Asc.editor) list.push(window.Asc.editor) } catch (e) {}
              try { if (window.editor) list.push(window.editor) } catch (e2) {}
              var i
              var names = ['asc_Save', 'asc_SaveDocument']
              for (i = 0; i < list.length; i++) {
                var n
                for (n = 0; n < names.length; n++) {
                  if (list[i] && typeof list[i][names[n]] === 'function') {
                    list[i][names[n]]()
                    return true
                  }
                }
              }
              try {
                if (typeof Api !== 'undefined' && typeof Api.Save === 'function') {
                  Api.Save()
                  return true
                }
              } catch (e3) { /* 忽略 */ }
              return false
            }
            window.addEventListener('message', function (ev) {
              var data = ev.data
              if (!data || data.type !== 'pva-native-save') {
                return
              }
              var ok = false
              try { ok = pvaInvokeEditorSave() } catch (err) { ok = false }
              if (!ok) {
                try {
                  window.parent.postMessage({ type: 'pva-native-save-miss' }, '*')
                } catch (err2) { /* 忽略 */ }
              }
            })
            document.addEventListener('keydown', function (e) {
              var k = e.key || ''
              if (!(e.ctrlKey || e.metaKey) || e.altKey) {
                return
              }
              if (k !== 's' && k !== 'S' && e.keyCode !== 83) {
                return
              }
              // 不拦截：表格自己的 Ctrl+S 继续马上提交。这里只通知页面开始等结果。
              try {
                window.parent.postMessage({ type: 'pva-oo-ctrl-s' }, '*')
              } catch (err) { /* 忽略 */ }
            }, true)
          }, function () {
            try { connector.disconnect() } catch (ignore) {}
          })
        } catch (e) {
          try { connector.disconnect() } catch (ignore) {}
        }
      })
    }

    window.addEventListener('keydown', onKey, true)

    // 给某个 window 挂监听（幂等）
    function attach(win) {
      if (!win) {
        return
      }
      try {
        if (win.__pvaSaveHooked) {
          return
        }
        win.addEventListener('keydown', onKey, true)
        win.__pvaSaveHooked = true
      } catch (e) {
        /* 跨域：静默忽略 */
      }
    }

    // 扫描当前全部 iframe（递归一层嵌套即可，DS 通常只有一层）
    function scanFrames () {
      try {
        var frames = document.querySelectorAll('iframe')
        for (var i = 0; i < frames.length; i++) {
          try {
            attach(frames[i].contentWindow)
            // DS 内部可能再嵌一层
            var inner = frames[i].contentWindow.document.querySelectorAll('iframe')
            for (var j = 0; j < inner.length; j++) {
              attach(inner[j].contentWindow)
            }
          } catch (e) { /* 跨域 */ }
        }
      } catch (ignore) { /* 忽略 */ }
    }

    scanFrames()
    ;[300, 800, 1500, 3000, 6000, 10000].forEach(function (ms) {
      setTimeout(scanFrames, ms)
    })
    // iframe 是动态插入的，用 MutationObserver 持续补挂
    try {
      var mo = new MutationObserver(function () {
        scanFrames()
      })
      mo.observe(document.body, { childList: true, subtree: true })
    } catch (ignore3) { /* 老浏览器 */ }
    // 遮罩已经撤了再挂。Ctrl+S 发生在跨域表格里，不挂上父页面收不到，保存弹窗就不会出现。
    setTimeout(installEditorCtrlS, 600)
  }

  // 按钮可能被父页面隐藏（CSS display:none）甚至移除，这里判空避免抛错
  // —— 之前无保护直接 addEventListener，DOM 一变就整页崩。
  if (btnReload) {
    btnReload.addEventListener('click', function () {
      location.reload();
    });
  }

  if (btnFull) {
    btnFull.addEventListener('click', function () {
      if (!document.fullscreenElement) {
        document.documentElement.requestFullscreen().catch(function () {});
      } else {
        document.exitFullscreen().catch(function () {});
      }
    });
  }

  // 窗口尺寸变化（含全屏切换）：重新对齐，防止坐标错位
  var resizeTimer = null;
  function onResize() {
    if (resizeTimer) {
      clearTimeout(resizeTimer);
    }
    resizeTimer = setTimeout(function () {
      fitEditorSize();
    }, 180);
  }
  window.addEventListener('resize', onResize);
  window.addEventListener('orientationchange', onResize);
  document.addEventListener('fullscreenchange', onResize);

  // Ctrl+滚轮缩放不会触发 window.resize，必须单独监听。
  // 用 capture 阶段拦截，保证在浏览器改完缩放比例后再校正。
  window.addEventListener('wheel', function (e) {
    if (e.ctrlKey || e.metaKey) {
      setTimeout(fitEditorSize, 60);
      setTimeout(fitEditorSize, 260);
    }
  }, { capture: true, passive: true });
  window.addEventListener('keydown', function (e) {
    // Ctrl + '+' / '-' / '0' 缩放
    if ((e.ctrlKey || e.metaKey)
        && (e.key === '+' || e.key === '-' || e.key === '=' || e.key === '0')) {
      setTimeout(fitEditorSize, 60);
      setTimeout(fitEditorSize, 260);
    }
  }, { capture: true });

  // 视觉视口变化（移动端/缩放）也一并处理
  if (window.visualViewport) {
    window.visualViewport.addEventListener('resize', onResize);
  }

  // 跨屏拖动：DPR 变化 → 必须重建编辑器（见 recreateEditor 注释）
  currentDpr = window.devicePixelRatio || 1;
  watchDprChange();

  // resize 里也补一次 DPR 兜底：某些浏览器（尤其 Windows Chrome）
  // matchMedia 的 resolution 变化不一定及时触发，但 resize 一定会触发。
  var dprCheckTimer = null;
  window.addEventListener('resize', function () {
    if (dprCheckTimer) {
      clearTimeout(dprCheckTimer);
    }
    dprCheckTimer = setTimeout(function () {
      var dpr = window.devicePixelRatio || 1;
      if (Math.abs(dpr - currentDpr) >= 0.01) {
        onDprChange();
      }
    }, 320);
  });

  /*
    第三道保险：定时轮询 DPR。

    为什么必须有这一道：汇总页是用 window.open 打开「固定尺寸」弹窗
    （width=1200,height=760）。固定尺寸窗口拖到另一块屏时，CSS 像素尺寸
    完全没变 —— 所以 window.resize 不触发；而部分浏览器（Chrome/Edge 在
    Windows 上尤为明显）的 matchMedia resolution 查询跨屏时也不会派发
    change 事件。结果就是：个人页（iframe，尺寸随窗口变）能修好，
    汇总页弹窗却依然偏移 —— 这正是「只有汇总页还偏」的原因。

    轮询是唯一能覆盖「尺寸不变但 DPR 变」的手段。1 秒一次，只在
    devicePixelRatio 真的变了才重建编辑器，开销可忽略。
  */
  setInterval(function () {
    var dpr = window.devicePixelRatio || 1;
    if (Math.abs(dpr - currentDpr) >= 0.01) {
      onDprChange();
    }
  }, 1000);

  // 页面重新获得焦点时立刻检查一次（切回窗口时最常见）
  window.addEventListener('message', function (e) {
    var early = e.data
    if (early && early.type === 'pva-oo-ctrl-s') {
      notifyParent({ type: 'pva-save-start' })
      return
    }
    if (early && early.type === 'pva-native-save-miss') {
      notifyParent({ type: 'pva-user-save' })
      return
    }
    if (e.origin !== window.location.origin) {
      return;
    }
    var d = e.data;
    if (!d || typeof d !== 'object') {
      return;
    }
    if (d.type === 'pva-request-save') {
      forceSave();
    }
  });

  window.addEventListener('focus', function () {
    var dpr = window.devicePixelRatio || 1;
    if (Math.abs(dpr - currentDpr) >= 0.01) {
      onDprChange();
    }
  });
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState !== 'visible') {
      return;
    }
    var dpr = window.devicePixelRatio || 1;
    if (Math.abs(dpr - currentDpr) >= 0.01) {
      onDprChange();
    }
  });

  // 暴露给父页面/调试：出现坐标错位时执行 pvaFitEditorSize() 可立即校正。
  // 同时把 fitEditorSize 挂到 window，供 Mine.vue 在 iframe onload 后主动调用
  // —— ONLYOFFICE 首次渲染时容器尺寸可能还没稳定，容易留下几像素的偏移。
  window.pvaFitEditorSize = fitEditorSize;
  // 手动校正入口：跨屏/缩放后若仍感觉偏移，控制台执行 pvaRecreateEditor() 立即校正。
  window.pvaRecreateEditor = function () {
    currentDpr = window.devicePixelRatio || 1;
    recreateEditor('手动触发');
  };
  // 强制保存入口：父页面顶栏「提交」按钮调它，行为与 Ctrl+S 完全一致。
  window.pvaForceSave = forceSave;
  window.pvaLastSaveError = '';
  window.pvaForceSaveVerbose = function () {
    var ok = forceSave();
    window.pvaLastSaveError = ok ? ''
      : 'serviceCommand / connector / Ctrl+S 全部失败（多为编辑器跨域）';
    return ok;
  };

  /**
   * 自检：把编辑器实例上「能不能主动保存」的真实能力打到控制台。
   *
   * <p>为什么需要它：不同 ONLYOFFICE 版本暴露的方法名不一样，猜是猜不准的。
   * 出问题时在控制台看这一行就知道该走哪条路；也方便父页面/远程排障。</p>
   */
  window.pvaProbeSave = function () {
    var info = {
      hasInstance: !!editorInstance,
      serviceCommand: false,
      createConnector: false,
      methods: [],
      docDepth: -1
    };
    if (editorInstance) {
      try {
        info.serviceCommand = typeof editorInstance.serviceCommand === 'function';
        info.createConnector = typeof editorInstance.createConnector === 'function';
        var names = [];
        for (var k in editorInstance) {
          if (typeof editorInstance[k] === 'function') {
            names.push(k);
          }
        }
        info.methods = names;
      } catch (e) {
        info.error = e.message;
      }
    }
    // 探一下能深入到第几层文档（跨域会在某层断掉）
    try {
      var d = deepestDocument();
      info.docDepth = d ? 1 : 0;
      info.crossOrigin = !d;
    } catch (e) {
      info.crossOrigin = true;
    }
    console.info('[aps-oo] 保存能力自检：', info);
    return info;
  };

  // 当前 ONLYOFFICE 会话的 document.key（顶栏保存走 DS forcesave 必须用这把 key）
  window.pvaDocumentKey = function () {
    try {
      if (savedConfig && savedConfig.document && savedConfig.document.key) {
        return String(savedConfig.document.key)
      }
    } catch (e) { /* 忽略 */ }
    return ''
  }
  // 暴露实例，让父页面能调 resizeEditor()
  try {
    Object.defineProperty(window, 'pvaEditorInstance', {
      get: function () { return editorInstance; }
    });
  } catch (e) { /* 忽略 */ }

  start();
})();