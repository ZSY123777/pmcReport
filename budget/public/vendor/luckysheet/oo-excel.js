/* Excel 在线编辑 · ONLYOFFICE。整本工作簿，不走到料计划的按人裁行。 */
(function () {
  'use strict';

  var q = new URLSearchParams(location.search);
  var fileId = (q.get('id') || '').trim();
  var mode = (q.get('mode') || 'edit').trim();
  var elEditor = document.getElementById('editor');
  var elMask = document.getElementById('mask');
  var elMaskText = document.getElementById('maskText');
  var editorInstance = null;
  var savedConfig = null;
  var apiLoaded = false;
  var exportWait = null;

  function notifyParent (msg) {
    try {
      if (window.parent && window.parent !== window) {
        window.parent.postMessage(msg, window.location.origin);
      }
    } catch (e) { /* 忽略 */ }
  }

  function fail (msg) {
    elMask.classList.remove('hidden');
    elMask.innerHTML = '<div class="err">' + msg + '</div>';
  }

  function tip (text) {
    elMask.classList.remove('hidden');
    elMaskText.textContent = text;
  }

  function authHeaders () {
    var h = {};
    try {
      var t = localStorage.getItem('budget-fv-auth-token')
        || localStorage.getItem('budget_fv_auth_token') || '';
      if (t) h['X-Budget-Fv-Auth'] = t;
    } catch (ignore) {}
    return h;
  }

  function api (path) {
    var headers = authHeaders();
    return fetch('/pva-api' + path, { credentials: 'include', headers: headers })
      .then(function (r) {
        if (r.status === 401) throw new Error('未登录或登录已失效，请从系统门户重新进入');
        return r.json();
      })
      .then(function (j) {
        if (!j || j.code !== 200) throw new Error((j && j.message) || '接口返回异常');
        return j.data;
      });
  }

  function loadApi (apiJs) {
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
        reject(new Error('无法加载编辑器脚本：' + apiJs + '\n请确认文档服务器已启动，且浏览器能访问该地址。'));
      };
      document.head.appendChild(s);
      setTimeout(function () {
        if (!apiLoaded) reject(new Error('加载编辑器脚本超时（30 秒）：' + apiJs));
      }, 30000);
    });
  }

  function fitEditorSize () {
    if (!elEditor) return;
    elEditor.style.width = '100%';
    elEditor.style.height = '100%';
    if (editorInstance && typeof editorInstance.resizeEditor === 'function') {
      try { editorInstance.resizeEditor(); } catch (ignore) {}
    }
  }

  function disposeEditor () {
    if (editorInstance && typeof editorInstance.destroyEditor === 'function') {
      try { editorInstance.destroyEditor(); } catch (ignore) {}
    }
    editorInstance = null;
    if (elEditor) elEditor.innerHTML = '';
  }

  function documentKey () {
    return savedConfig && savedConfig.document && savedConfig.document.key
      ? String(savedConfig.document.key) : '';
  }

  function forceSave (silent) {
    if (!silent) notifyParent({ type: 'pva-user-save' });
    if (!editorInstance || typeof editorInstance.serviceCommand !== 'function') return false;
    try {
      editorInstance.serviceCommand('forcesave', '');
      return true;
    } catch (e) {
      return false;
    }
  }

  function withEditorConnector (run, onDone) {
    if (!editorInstance || typeof editorInstance.createConnector !== 'function') {
      if (typeof onDone === 'function') onDone(false);
      return false;
    }
    var handled = false;
    function use (connector) {
      if (handled || !connector || typeof connector.callCommand !== 'function') return false;
      handled = true;
      try { run(connector); } catch (e) { /* 忽略 */ }
      return true;
    }
    try {
      var maybe = editorInstance.createConnector();
      if (maybe && typeof maybe.then === 'function') {
        maybe.then(function (c) {
          if (!use(c) && typeof onDone === 'function') onDone(false);
        }, function () {
          if (typeof onDone === 'function') onDone(false);
        });
        return true;
      }
      if (use(maybe)) return true;
    } catch (e) { /* 再试回调 */ }
    try {
      editorInstance.createConnector(function (c) {
        if (!use(c) && typeof onDone === 'function') onDone(false);
      });
      return true;
    } catch (e2) { /* 忽略 */ }
    if (typeof onDone === 'function') onDone(false);
    return false;
  }

  /** 在当前表里查必填列，少填立刻回报，不先等文档服务器回写。 */
  function checkSuiteRequired (headers) {
    return new Promise(function (resolve) {
      var list = Array.isArray(headers) ? headers.slice() : [];
      if (!list.length) {
        resolve({ ok: true, gap: '', skip: false });
        return;
      }
      var settled = false;
      function finish (result) {
        if (settled) return;
        settled = true;
        resolve(result || { ok: true, gap: '', skip: true });
      }
      setTimeout(function () { finish({ ok: true, gap: '', skip: true }); }, 8000);
      var started = withEditorConnector(function (connector) {
        window.Asc = window.Asc || {};
        Asc.scope = Asc.scope || {};
        Asc.scope.mpsReqHeaders = list;
        Asc.scope.mpsReqGap = '';
        try {
          connector.callCommand(function () {
            var sheet = Api.GetActiveSheet();
            if (!sheet) {
              Asc.scope.mpsReqGap = '打不开当前工作表';
              return;
            }
            function colAddr (col0, row1) {
              var n = col0 + 1;
              var s = '';
              while (n > 0) {
                var m = (n - 1) % 26;
                s = String.fromCharCode(65 + m) + s;
                n = Math.floor((n - 1) / 26);
              }
              return s + row1;
            }
            function cellText (row1, col0) {
              try {
                var rg = sheet.GetRange(colAddr(col0, row1));
                if (!rg) return '';
                var v = rg.GetText ? rg.GetText() : (rg.GetValue ? rg.GetValue() : '');
                if (v == null) return '';
                return String(v).replace(/^\s+|\s+$/g, '');
              } catch (e) {
                return '';
              }
            }
            function sameHeader (a, b) {
              if (!a || !b) return false;
              if (a === b) return true;
              return a.indexOf(b) >= 0 || b.indexOf(a) >= 0;
            }
            var req = Asc.scope.mpsReqHeaders || [];
            var headerRow = -1;
            var r;
            var c;
            var i;
            var text;
            for (r = 1; r <= 20; r++) {
              for (c = 0; c < 40; c++) {
                text = cellText(r, c);
                if (text === '项目号' || sameHeader(text, '项目号')) {
                  headerRow = r;
                  break;
                }
              }
              if (headerRow > 0) break;
            }
            if (headerRow < 0) {
              Asc.scope.mpsReqGap = '找不到项目信息表头';
              return;
            }
            var cols = {};
            for (c = 0; c < 40; c++) {
              text = cellText(headerRow, c);
              if (!text) continue;
              for (i = 0; i < req.length; i++) {
                if (sameHeader(text, req[i])) cols[req[i]] = c;
              }
            }
            var missingHead = [];
            for (i = 0; i < req.length; i++) {
              if (cols[req[i]] == null) missingHead.push(req[i]);
            }
            if (missingHead.length) {
              Asc.scope.mpsReqGap = '表头里没有必填列：' + missingHead.join('、');
              return;
            }
            var gaps = [];
            var any = false;
            for (r = headerRow + 1; r <= headerRow + 40; r++) {
              var touched = false;
              for (c = 0; c < 22; c++) {
                if (cellText(r, c)) {
                  touched = true;
                  break;
                }
              }
              if (!touched) continue;
              any = true;
              var miss = [];
              for (i = 0; i < req.length; i++) {
                if (!cellText(r, cols[req[i]])) miss.push(req[i]);
              }
              if (miss.length) gaps.push('第' + r + '行还没填：' + miss.join('、'));
            }
            if (!any) {
              Asc.scope.mpsReqGap = '必填还没填：' + req.join('、');
            } else {
              Asc.scope.mpsReqGap = gaps.join('；');
            }
          }, function () {
            var gap = (Asc.scope && Asc.scope.mpsReqGap) ? String(Asc.scope.mpsReqGap) : '';
            finish({ ok: !gap, gap: gap, skip: false });
            try { connector.disconnect(); } catch (ignore) {}
          });
        } catch (e) {
          finish({ ok: true, gap: '', skip: true });
          try { connector.disconnect(); } catch (ignore) {}
        }
      }, function (ok) {
        if (!ok) finish({ ok: true, gap: '', skip: true });
      });
      if (!started) finish({ ok: true, gap: '', skip: true });
    });
  }

  function activateSheet (name, onDone) {
    var want = name == null ? '' : String(name).replace(/^\s+|\s+$/g, '');
    if (!want) {
      if (typeof onDone === 'function') onDone({ ok: true, missing: false });
      return;
    }
    var started = withEditorConnector(function (connector) {
      window.Asc = window.Asc || {};
      Asc.scope = Asc.scope || {};
      Asc.scope.drWantSheet = want;
      Asc.scope.drSheetMissing = false;
      try {
        connector.callCommand(function () {
          var target = Asc.scope.drWantSheet || '';
          var found = null;
          try {
            if (Api.GetSheet) found = Api.GetSheet(target);
          } catch (e) { found = null; }
          if (!found) {
            try {
              var sheets = Api.GetSheets ? Api.GetSheets() : [];
              for (var i = 0; i < sheets.length; i++) {
                var sheet = sheets[i];
                var title = '';
                try { title = sheet && sheet.GetName ? String(sheet.GetName() || '') : ''; } catch (e2) { title = ''; }
                if (title === target) {
                  found = sheet;
                  break;
                }
              }
            } catch (e3) { found = null; }
          }
          if (!found) {
            Asc.scope.drSheetMissing = true;
            return;
          }
          try {
            if (found.SetActive) found.SetActive();
          } catch (e4) { /* 忽略 */ }
        }, function () {
          var missing = !!(Asc.scope && Asc.scope.drSheetMissing);
          if (typeof onDone === 'function') onDone({ ok: !missing, missing: missing });
          try { connector.disconnect(); } catch (ignore) {}
        });
      } catch (e) {
        if (typeof onDone === 'function') onDone({ ok: false, missing: false });
        try { connector.disconnect(); } catch (ignore) {}
      }
    }, function () {
      if (typeof onDone === 'function') onDone({ ok: false, missing: false });
    });
    if (!started && typeof onDone === 'function') onDone({ ok: false, missing: false });
  }

  function openEditor (cfg) {
    disposeEditor();
    fitEditorSize();
    delete cfg.width;
    delete cfg.height;
    cfg.events = {
      onDocumentReady: function () {
        elMask.classList.add('hidden');
        notifyParent({ type: 'pva-editor-ready' });
        fitEditorSize();
      },
      onError: function (e) {
        var msg = '编辑器错误';
        try { msg += '：' + (e && e.data ? JSON.stringify(e.data) : '未知'); } catch (ignore) {}
        fail(msg);
      },
      onWarning: function (e) {
        var detail = '';
        try { detail = e && e.data ? JSON.stringify(e.data) : ''; } catch (ignore) { detail = ''; }
        if (detail.indexOf('-4') >= 0 || detail.indexOf('download') >= 0) {
          fail('文档服务器拉取表格失败。\n请确认 19080 隧道已启动，并且本机 8082 上的服务在运行。\n' + detail);
        }
      },
      onRequestSave: function () { forceSave(); },
      onDownloadAs: function (event) {
        var url = '';
        try {
          url = event && event.data
            ? (typeof event.data === 'string' ? event.data : (event.data.url || ''))
            : '';
        } catch (ignore) { url = ''; }
        if (!exportWait) return;
        var wait = exportWait;
        exportWait = null;
        if (!url) {
          wait.reject(new Error('编辑器没有给出下载地址'));
          return;
        }
        // 导出地址在文档服务器上；页面是本机前端时浏览器直连会被跨域拦下。
        // 改走本机 /pva-api 代拉（服务端访问文档服务，没有浏览器跨域限制）。
        var headers = authHeaders();
        headers['Content-Type'] = 'application/json';
        fetch('/pva-api/oo-excel/fetch-export', {
          method: 'POST',
          credentials: 'include',
          headers: headers,
          body: JSON.stringify({ url: url })
        })
          .then(function (r) {
            if (r.status === 401) throw new Error('未登录或登录已失效，请重新进入后再保存');
            if (!r.ok) {
              return r.text().then(function (t) {
                throw new Error((t && t.trim()) || ('代拉当前表失败(' + r.status + ')'));
              });
            }
            return r.blob();
          })
          .then(function (blob) { wait.resolve(blob); })
          .catch(function (err) {
            var msg = (err && err.message) ? String(err.message) : String(err || '导出失败');
            if (/Failed to fetch|NetworkError|Load failed|network/i.test(msg)) {
              msg = '本机 PVA 代拉编辑器文件失败（连不上 /pva-api 或文档服务）。请确认本机 pva-service（8082）在跑，且能访问文档服务地址。';
            }
            wait.reject(new Error(msg));
          });
      }
    };
    editorInstance = new window.DocsAPI.DocEditor('editor', cfg);
    savedConfig = cfg;
    window.pvaEditorInstance = editorInstance;
  }

  /** 直接从编辑器导出当前表，不依赖文档服务器回写本机。 */
  function exportWorkbook () {
    return new Promise(function (resolve, reject) {
      if (!editorInstance || typeof editorInstance.downloadAs !== 'function') {
        reject(new Error('编辑器还不能导出'));
        return;
      }
      if (exportWait) {
        try { exportWait.reject(new Error('上一次导出还没完成')); } catch (ignore) {}
        exportWait = null;
      }
      var done = false;
      var timer = setTimeout(function () {
        if (done) return;
        done = true;
        exportWait = null;
        reject(new Error('导出当前表超时'));
      }, 20000);
      exportWait = {
        resolve: function (blob) {
          if (done) return;
          done = true;
          clearTimeout(timer);
          resolve(blob);
        },
        reject: function (err) {
          if (done) return;
          done = true;
          clearTimeout(timer);
          reject(err || new Error('导出失败'));
        }
      };
      try {
        editorInstance.downloadAs('xlsx');
      } catch (e) {
        exportWait = null;
        clearTimeout(timer);
        reject(e);
      }
    });
  }

  function start () {
    if (!fileId) {
      fail('缺少文件 id。请从「Excel 在线编辑」页面打开。');
      return;
    }
    tip('正在获取编辑器配置…');
    var configUrl = '/oo-excel/' + fileId + '/config?mode=' + encodeURIComponent(mode);
    api(configUrl)
      .then(function (data) {
        tip('正在加载 ONLYOFFICE…');
        return loadApi(data.apiJs).then(function () { return data; });
      })
      .then(function (data) {
        tip('正在打开表格…');
        openEditor(data.config);
      })
      .catch(function (err) {
        fail(err.message || String(err));
      });
  }

  window.addEventListener('keydown', function (e) {
    if ((e.key === 's' || e.key === 'S') && (e.ctrlKey || e.metaKey) && !e.altKey) {
      e.preventDefault();
      forceSave();
    }
  }, true);

  window.pvaForceSave = function () { return forceSave(true); };
  window.pvaDocumentKey = documentKey;
  window.pvaFitEditorSize = fitEditorSize;
  window.pvaCheckSuiteRequired = checkSuiteRequired;
  window.pvaExportWorkbook = exportWorkbook;
  window.pvaActivateSheet = activateSheet;
  window.pvaRecreateEditor = function () {
    if (savedConfig) openEditor(savedConfig);
  };

  start();
})();
