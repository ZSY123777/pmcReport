// 冒烟：验证 CDP Input.dispatchMouseEvent 能产生 isTrusted=true 的真实点击并触发 handler。
const { spawn, spawnSync } = require('child_process');
const cdp = require('./cdp');

const html = 'data:text/html,<button id="b" style="position:fixed;left:0;top:0;width:120px;height:48px">btn</button><script>window._r={};document.getElementById("b").addEventListener("click",(e)=>{window._r={clicked:true,trusted:e.isTrusted,detail:e.detail};});</script>';

(async () => {
  const cp = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--headless=new', '--remote-debugging-port=9229',
    '--user-data-dir=D:/rpa/backend/data/_cdp_smoke2', '--no-first-run', html,
  ], { stdio: 'ignore' });
  cp.unref();
  await new Promise((r) => setTimeout(r, 3000));
  try {
    const before = await cdp.evaluate(9229, '({title: document.title, w: window.innerWidth, h: window.innerHeight})');
    console.log('page:', JSON.stringify(before));
    await cdp.dispatchClick(9229, 60, 24);
    await new Promise((r) => setTimeout(r, 500));
    const r = await cdp.evaluate(9229, 'window._r');
    console.log('after dispatchClick:', JSON.stringify(r));
    // 对照：合成 click
    await cdp.evaluate(9229, 'window._r={}; document.getElementById("b").click();');
    await new Promise((r) => setTimeout(r, 300));
    console.log('after synthetic .click():', JSON.stringify(await cdp.evaluate(9229, 'window._r')));
  } catch (e) { console.log('ERR', e.message); }
  try { spawnSync('taskkill', ['/F', '/T', '/PID', String(cp.pid)], { stdio: 'ignore', windowsHide: true }); } catch {}
  process.exit(0);
})();