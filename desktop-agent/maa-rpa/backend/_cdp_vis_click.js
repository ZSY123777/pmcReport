// 可见 Chrome（--disable-gpu）验证 Input.dispatchMouseEvent 可信点击 + 校准 CSS→Maa 映射。
const { spawn, spawnSync } = require('child_process');
const cdp = require('./cdp');
const { pngInfo, decodePng } = require('./maaEngine');

(async () => {
  const cp = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', [
    '--user-data-dir=D:/rpa/backend/data/_cdp_vis2', '--disable-gpu', '--remote-debugging-port=9229',
    '--no-first-run', '--no-default-browser-check', '--disable-extensions', '--disable-sync',
    '--window-size=1600,900', '--new-window', 'about:blank',
  ], { detached: true, stdio: 'ignore' });
  cp.unref();
  await new Promise((r) => setTimeout(r, 4000));

  try {
    await cdp.evaluate(9229, `document.body.innerHTML='<div id="b" style="position:fixed;left:200px;top:200px;width:200px;height:60px;background:#ff0000">BTN</div>';window._r={};document.getElementById("b").addEventListener("click",(e)=>{window._r={clicked:true,trusted:e.isTrusted};});`);
    const info = await cdp.evaluate(9229, '(()=>{const r=document.getElementById("b").getBoundingClientRect();return {x:Math.round(r.left),y:Math.round(r.top),w:Math.round(r.width),h:Math.round(r.height),iw:innerWidth,ih:innerHeight,oh:outerHeight};})()');
    console.log('btn rect(CSS):', JSON.stringify(info));
    const cx = info.x + Math.round(info.w / 2), cy = info.y + Math.round(info.h / 2);
    console.log('dispatch click at CSS', cx, cy);
    await cdp.dispatchClick(9229, cx, cy);
    await new Promise((r) => setTimeout(r, 600));
    console.log('after Input.dispatchMouseEvent:', JSON.stringify(await cdp.evaluate(9229, 'window._r')));
  } catch (e) { console.log('CDP ERR', e.message); }

  const maa = require('@maaxyz/maa-node');
  const devs = await maa.Win32Controller.find();
  const win = (devs || []).find(([, cls, n]) => cls && cls.startsWith('Chrome_WidgetWin_1') && n && !n.includes('要恢复'));
  if (win) {
    const c = new maa.Win32Controller(String(win[0]), maa.Win32ScreencapMethod.Background, maa.Win32InputMethod.SendMessage, maa.Win32InputMethod.SendMessage);
    try {
      if ((await c.post_connection().wait()).status === 3000) {
        await new Promise((r) => setTimeout(r, 700));
        const ab = await c.post_screencap().wait().get();
        const buf = Buffer.from(ab);
        const pi = pngInfo(buf);
        console.log('maa screencap:', pi.width + 'x' + pi.height);
        const dec = decodePng(buf);
        let minX = 1e9, minY = 1e9, maxX = -1, maxY = -1, n = 0;
        for (let y = 0; y < dec.height; y++) for (let x = 0; x < dec.width; x++) {
          const o = (y * dec.width + x) * dec.bpp;
          const r = dec.pixels[o], g = dec.pixels[o + 1], b = dec.pixels[o + 2];
          if (r > 180 && g < 90 && b < 90) { n++; if (x < minX) minX = x; if (y < minY) minY = y; if (x > maxX) maxX = x; if (y > maxY) maxY = y; }
        }
        console.log(`red block: maa=(${minX},${minY})-(${maxX},${maxY}) center=(${(minX + maxX) / 2},${(minY + maxY) / 2}) n=${n}`);
      }
    } catch (e) { console.log('maa err', e.message); }
    c.destroy();
  } else { console.log('no maa window'); }
  try { spawnSync('taskkill', ['/F', '/T', '/PID', String(cp.pid)], { stdio: 'ignore', windowsHide: true }); } catch {}
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });