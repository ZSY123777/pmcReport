const { spawn, spawnSync } = require('child_process');
const cdp = require('./cdp');
(async () => {
  const cp = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--user-data-dir=D:/rpa/backend/data/_cdp_ua', '--disable-gpu', '--remote-debugging-port=9229',
    '--no-first-run', '--no-default-browser-check', '--disable-extensions',
    '--window-size=1600,900', '--new-window', 'about:blank',
  ], { detached: true, stdio: 'ignore' });
  cp.unref();
  await new Promise(r => setTimeout(r, 4000));
  try {
    await cdp.evaluate(9229, `document.body.innerHTML='<button id="b" style="position:fixed;left:100px;top:100px;width:160px;height:50px">open</button>';window._r={};document.getElementById("b").addEventListener("click",()=>{let w={};try{w.open=window.open("https://example.com","_blank");window._r={openRet:!!w.open, navigatorUserActivation:navigator.userActivation&&{active:navigator.userActivation.isActive,ever:navigator.userActivation.hasBeenActive}};}catch(e){window._r={err:e.message};}});`);
    const rect = await cdp.evaluate(9229, '(()=>{const r=document.getElementById("b").getBoundingClientRect();return {cx:Math.round(r.left+r.width/2),cy:Math.round(r.top+r.height/2)}})()');
    console.log('dispatch click at', JSON.stringify(rect));
    await cdp.dispatchClick(9229, rect.cx, rect.cy);
    await new Promise(r => setTimeout(r, 1200));
    console.log('after Input.dispatchMouseEvent:', JSON.stringify(await cdp.evaluate(9229, 'window._r')));

    // 对照：Runtime.evaluate userGesture:true 合成 click
    await cdp.evaluate(9229, 'window._r={};');
    const id = 987654321;
    const { target } = await (async () => {
      const targets = await cdp.listTargets(9229);
      return { target: targets.find(t => t.type === 'page') };
    })();
    const ws = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
    ws.send(JSON.stringify({ id, method: 'Runtime.evaluate', params: { expression: 'document.getElementById("b").click()', userGesture: true, awaitPromise: true, returnByValue: true } }));
    await new Promise(res => setTimeout(res, 1200));
    console.log('after userGesture:true .click():', JSON.stringify(await cdp.evaluate(9229, 'window._r')));
    ws.close();
  } catch (e) { console.log('ERR', e.message); }
  try { spawnSync('taskkill', ['/F','/T','/PID', String(cp.pid)], { stdio: 'ignore', windowsHide: true }); } catch {}
  process.exit(0);
})().catch(e => { console.error(e); process.exit(1); });
