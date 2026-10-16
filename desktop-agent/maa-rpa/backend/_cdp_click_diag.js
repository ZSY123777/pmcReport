// 诊断 Input.dispatchMouseEvent：打印原始响应，尝试 mouseMoved+mousePressed+mouseReleased。
const { spawn, spawnSync } = require('child_process');
const DEFAULT_PORT = 9229;

async function pageWsUrl(port) {
  const targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
  const p = targets.find((t) => t.type === 'page');
  return p.webSocketDebuggerUrl;
}

function rawCmd(port, commands) {
  return new Promise((resolve, reject) => {
    pageWsUrl(port).then((url) => {
      const ws = new WebSocket(url);
      const seen = [];
      ws.onopen = () => { for (const c of commands) ws.send(JSON.stringify(c)); };
      ws.onerror = (e) => reject(new Error('ws error'));
      ws.onmessage = (ev) => {
        const m = JSON.parse(ev.data);
        if (m.id != null) { seen.push({ id: m.id, error: m.error || null, method: commands.find((c) => c.id === m.id)?.method }); if (seen.length >= commands.length) { ws.close(); resolve(seen); } }
      };
    }).catch(reject);
  });
}

const html = 'data:text/html,<button id="b" style="position:fixed;left:0;top:0;width:160px;height:60px">btn</button><script>window._r={};document.getElementById("b").addEventListener("click",(e)=>{window._r={clicked:true,trusted:e.isTrusted};});document.getElementById("b").addEventListener("mousedown",(e)=>{window._r.md=true;});</script>';

(async () => {
  const cp = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--headless=new', '--remote-debugging-port=9229', '--user-data-dir=D:/rpa/backend/data/_cdp_smoke3', '--no-first-run', html,
  ], { stdio: 'ignore' });
  cp.unref();
  await new Promise((r) => setTimeout(r, 3000));
  try {
    const seq = [
      { id: 1, method: 'Input.dispatchMouseEvent', params: { type: 'mouseMoved', x: 60, y: 30, button: 'none' } },
      { id: 2, method: 'Input.dispatchMouseEvent', params: { type: 'mousePressed', x: 60, y: 30, button: 'left', buttons: 1, clickCount: 1 } },
      { id: 3, method: 'Input.dispatchMouseEvent', params: { type: 'mouseReleased', x: 60, y: 30, button: 'left', buttons: 0, clickCount: 1 } },
    ];
    const seen = await rawCmd(9229, seq);
    console.log('raw responses:', JSON.stringify(seen));
    await new Promise((r) => setTimeout(r, 500));
    console.log('window._r =', JSON.stringify(await (async () => {
      const url = await pageWsUrl(9229);
      return new Promise((res, rej) => {
        const ws = new WebSocket(url);
        ws.onopen = () => ws.send(JSON.stringify({ id: 99, method: 'Runtime.evaluate', params: { expression: 'window._r', returnByValue: true } }));
        ws.onmessage = (ev) => { const m = JSON.parse(ev.data); if (m.id === 99) { ws.close(); res(m.result.result.value); } };
      });
    })()));
  } catch (e) { console.log('ERR', e.message); }
  try { spawnSync('taskkill', ['/F', '/T', '/PID', String(cp.pid)], { stdio: 'ignore', windowsHide: true }); } catch {}
  process.exit(0);
})();