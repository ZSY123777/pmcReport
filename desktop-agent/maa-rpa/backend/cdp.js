// 最小化 CDP 客户端：通过 Chrome `--remote-debugging-port` 用 Node 全局 fetch + WebSocket。
// 两个能力：
//   - evaluate(port, expr)：在 page target 里执行 JS，返回其值（returnByValue 序列化）。
//   - dispatchClick(port, x, y)：在 CSS 视口坐标处派发「真实」鼠标按下/抬起（走浏览器输入管线，
//     isTrusted=true）。FLUX 后台下载的「下载」按钮（<i class="fa fa-download" title="下载">）用
//     element.click()（合成、isTrusted=false）不触发下载，必须真实鼠标事件。
const DEFAULT_PORT = 9229;

async function listTargets(port = DEFAULT_PORT) {
  try {
    const r = await fetch(`http://127.0.0.1:${port}/json`, { signal: AbortSignal.timeout(3000) });
    if (!r.ok) return [];
    return await r.json();
  } catch { return []; }
}

async function pageWsUrl(port) {
  const targets = await listTargets(port);
  const page = targets.find((t) => t && t.type === 'page' && t.webSocketDebuggerUrl);
  if (!page) throw new Error(`CDP：未找到 page target（port=${port}）`);
  return page.webSocketDebuggerUrl;
}

// 浏览器级 WebSocket（Browser.* 域需要连 /json/version 返回的 webSocketDebuggerUrl，而非某个 page target）。
async function browserWsUrl(port = DEFAULT_PORT) {
  const r = await fetch(`http://127.0.0.1:${port}/json/version`, { signal: AbortSignal.timeout(3000) });
  if (!r.ok) throw new Error('CDP：/json/version 不可达');
  const j = await r.json();
  if (!j.webSocketDebuggerUrl) throw new Error('CDP：无浏览器级 webSocketDebuggerUrl');
  return j.webSocketDebuggerUrl;
}

// 设置下载行为：解除 Chrome「自动下载/多次下载」保护（等价 Playwright acceptDownloads），可指定下载目录、
// 打开下载事件（Browser.downloadWillBegin/downloadProgress）。这是 FLUX blob:<a download> 能落地的关键。
async function setDownloadBehavior(port = DEFAULT_PORT, { behavior = 'allow', downloadPath = null, eventsEnabled = true } = {}) {
  const url = await browserWsUrl(port);
  const id = Math.floor(Math.random() * 1e9);
  return new Promise((resolve, reject) => {
    const ws = new WebSocket(url);
    let settled = false;
    const timer = setTimeout(() => { if (!settled) { settled = true; try { ws.close(); } catch {} reject(new Error('CDP setDownloadBehavior 超时')); } }, 6000);
    ws.onopen = () => {
      const params = { behavior, eventsEnabled };
      if (downloadPath) params.downloadPath = downloadPath;
      ws.send(JSON.stringify({ id, method: 'Browser.setDownloadBehavior', params }));
    };
    ws.onerror = () => { if (!settled) { settled = true; clearTimeout(timer); reject(new Error('CDP browser WS 连接失败')); } };
    ws.onmessage = (ev) => {
      let m; try { m = JSON.parse(ev.data); } catch { return; }
      if (m.id === id) {
        settled = true; clearTimeout(timer);
        try { ws.close(); } catch {}
        if (m.error) reject(new Error(`CDP：${m.error.message}`)); else resolve(true);
      }
    };
  });
}

// 建立到 page target 的 WebSocket 并发送若干命令，返回按 id 收集的结果。
function wsCall(port, commands, { timeout = 15000 } = {}) {
  return new Promise((resolve, reject) => {
    (async () => {
      let url;
      try { url = await pageWsUrl(port); } catch (e) { return reject(e); }
      const ws = new WebSocket(url);
      let settled = false;
      const timer = setTimeout(() => { if (!settled) { settled = true; try { ws.close(); } catch {} reject(new Error('CDP 超时')); } }, timeout);
      const out = new Map();
      const expectIds = new Set(commands.map((c) => c.id));
      ws.onopen = () => { for (const c of commands) ws.send(JSON.stringify(c)); };
      ws.onerror = () => { if (!settled) { settled = true; clearTimeout(timer); reject(new Error('CDP WebSocket 连接失败')); } };
      ws.onmessage = (ev) => {
        let msg; try { msg = JSON.parse(ev.data); } catch { return; }
        if (msg.id != null && expectIds.has(msg.id)) {
          out.set(msg.id, msg);
          if (out.size >= expectIds.size) {
            settled = true; clearTimeout(timer);
            try { ws.close(); } catch {}
            resolve(out);
          }
        }
      };
    })();
  });
}

async function evaluate(port, expression, { timeout = 15000 } = {}) {
  const id = Math.floor(Math.random() * 1e9);
  const out = await wsCall(port, [{
    id, method: 'Runtime.evaluate',
    params: { expression, returnByValue: true, awaitPromise: true },
  }], { timeout });
  const msg = out.get(id);
  if (!msg) throw new Error('CDP evaluate 无响应');
  if (msg.error) throw new Error(`CDP：${msg.error.message}`);
  const res = msg.result;
  if (res && res.exceptionDetails) throw new Error(`CDP 页面异常：${JSON.stringify(res.exceptionDetails.exception || res.exceptionDetails).slice(0, 200)}`);
  return res && res.result ? res.result.value : undefined;
}

// 在 CSS 视口坐标 (x,y) 派发真实鼠标点击（左键按下 + 抬起）。
async function dispatchClick(port, x, y, { timeout = 15000 } = {}) {
  const X = Math.round(Number(x)), Y = Math.round(Number(y));
  const mk = (method, type) => ({
    id: Math.floor(Math.random() * 1e9), method,
    params: { type, x: X, y: Y, button: 'left', buttons: type === 'mousePressed' ? 1 : 0, clickCount: 1 },
  });
  await wsCall(port, [mk('Input.dispatchMouseEvent', 'mousePressed'), mk('Input.dispatchMouseEvent', 'mouseReleased')], { timeout });
  return { x: X, y: Y };
}

module.exports = { evaluate, dispatchClick, listTargets, setDownloadBehavior, DEFAULT_PORT };