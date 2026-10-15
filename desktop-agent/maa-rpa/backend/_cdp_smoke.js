// CDP 冒烟测试：起一个 --headless 的 Chrome 验证 fetch /json + WebSocket + Runtime.evaluate 链路。
const { spawn, spawnSync } = require('child_process');
const cdp = require('./cdp');
const cp = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
  '--headless=new', '--remote-debugging-port=9229',
  '--user-data-dir=D:/rpa/backend/data/_cdp_smoke', '--no-first-run', 'about:blank',
], { stdio: 'ignore' });
setTimeout(async () => {
  try {
    const v = await cdp.evaluate(9229, 'document.title + "|" + (40 + 2)');
    console.log('CDP RESULT:', JSON.stringify(v));
  } catch (e) { console.log('CDP ERR:', e.message); }
  try { spawnSync('taskkill', ['/F', '/T', '/PID', String(cp.pid)], { stdio: 'ignore', windowsHide: true }); } catch {}
  process.exit(0);
}, 2500);