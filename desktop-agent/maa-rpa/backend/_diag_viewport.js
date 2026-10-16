// 诊断 CSS 视口与 Maa Background 截图的坐标/尺寸映射（DPI 缩放）。
const { spawn, spawnSync } = require('child_process');
const maa = require('@maaxyz/maa-node');
const cdp = require('./cdp');
const { pngInfo } = require('./maaEngine');

(async () => {
  const profileDir = 'D:/rpa/backend/data/chrome_profile_maa';
  const cp = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    `--user-data-dir=${profileDir}`, '--disable-gpu', '--remote-debugging-port=9229',
    '--no-first-run', '--no-default-browser-check', '--disable-extensions', '--disable-sync',
    '--disable-background-networking', '--window-size=1600,900', '--new-window', 'about:blank',
  ], { detached: true, stdio: 'ignore' });
  cp.unref();
  await new Promise((r) => setTimeout(r, 3500));

  try { console.log('CDP viewport:', JSON.stringify(await cdp.evaluate(9229, '({iw: window.innerWidth, ih: window.innerHeight, dpr: window.devicePixelRatio, sw: screen.width, sh: screen.height, outerW: window.outerWidth, outerH: window.outerHeight})'))); }
  catch (e) { console.log('cdp err', e.message); }

  const devs = await maa.Win32Controller.find();
  const wins = (devs || []).filter(([, cls]) => cls && cls.startsWith('Chrome_WidgetWin_1'));
  console.log('chrome windows:', wins.length, (wins||[]).map(([h, cl, n]) => h + ' ' + n).join(' | '));
  for (const [hwnd] of wins) {
    const c = new maa.Win32Controller(String(hwnd), maa.Win32ScreencapMethod.Background, maa.Win32InputMethod.SendMessage, maa.Win32InputMethod.SendMessage);
    try {
      const st = await c.post_connection().wait().status;
      if (st !== 3000) { c.destroy(); continue; }
      await new Promise((r) => setTimeout(r, 700));
      const ab = await c.post_screencap().wait().get();
      const info = pngInfo(Buffer.from(ab));
      console.log(`Maa screencap hwnd=${hwnd}: ${info.width}x${info.height}`);
    } catch (e) { console.log('cap err', hwnd, e.message); }
    c.destroy();
  }
  spawnSync('taskkill', ['/F', '/T', '/PID', String(cp.pid)], { stdio: 'ignore', windowsHide: true });
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });