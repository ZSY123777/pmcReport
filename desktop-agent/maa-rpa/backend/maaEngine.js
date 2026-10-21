// MaaFramework 引擎封装：用图像识别（模板匹配 + 可选 OCR）驱动可见 Chrome 窗口。
//
// 关键约束（已实证）：
//   - Chrome 必须 `--disable-gpu`（软渲染）才能被 `Background`(PrintWindow) 正确截屏；GPU 硬加速下页面内容区会被截成纯白
//     （浏览器自身 chrome 能截到、页面内容区全白，实测 blankFraction≈0.93），远程会话/无 GPU 环境必然复现；
//     不要去掉 `--disable-gpu`（历史上有一次误判「GPU+Background 可用」导致整条链路 OCR 全空）。
//   - win32 控制器需要「有头可见」窗口，不能无头；窗口须落在交互式桌面会话（本服务即如此）。
//
// 坐标与输入：`post_screencap()` 返回 PNG（像素 = 窗口客户区坐标），`TemplateMatch` 的 box 与
// `post_click(x,y)` 共用同一套窗口坐标，因此「截图 → 模板定位 → 中心点击」可直接串联。
//
// 安全：本文件不打印任何明文凭据；文本定位用 `expected`/`text`（这些是 UI 文案，非密文）。
const maa = require('@maaxyz/maa-node');
const { spawn } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');
const zlib = require('node:zlib');

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

const CHROME_PATH = process.env.CHROME_PATH || 'C:/Program Files/Google/Chrome/Application/chrome.exe';

const STATUS = { Invalid: 0, Pending: 1000, Running: 2000, Succeeded: 3000, Failed: 4000 };

// 常用虚拟键码（Win32 VK_*），供按键/快捷键使用。
const VK = {
  ENTER: 0x0d, ESC: 0x1b, TAB: 0x09, SPACE: 0x20, BACKSPACE: 0x08,
  CTRL: 0x11, SHIFT: 0x10, ALT: 0x12,
  LEFT: 0x25, UP: 0x26, RIGHT: 0x27, DOWN: 0x28,
  F5: 0x74, F6: 0x75, F12: 0x7b,
  A: 0x41, C: 0x43, L: 0x4c, R: 0x52, V: 0x56, X: 0x58, Z: 0x5a,
};

// ---- 极简 PNG 编解码（仅用于取尺寸 / 裁剪模板 / 判定空白截图） ----
function pngChunks(buf) {
  const chunks = [];
  let pos = 8;
  while (pos < buf.length) {
    const len = buf.readUInt32BE(pos);
    const type = buf.toString('ascii', pos + 4, pos + 8);
    const data = buf.subarray(pos + 8, pos + 8 + len);
    chunks.push({ type, data });
    if (type === 'IEND') break;
    pos += 12 + len;
  }
  return chunks;
}

function pngInfo(buf) {
  const ihdr = pngChunks(buf).find((c) => c.type === 'IHDR');
  if (!ihdr) return null;
  return {
    width: ihdr.data.readUInt32BE(0),
    height: ihdr.data.readUInt32BE(4),
    bitDepth: ihdr.data[8],
    colorType: ihdr.data[9],
  };
}

function decodePng(buf) {
  const info = pngInfo(buf);
  if (!info) return null;
  const idat = pngChunks(buf).filter((c) => c.type === 'IDAT').map((c) => c.data);
  const raw = zlib.inflateSync(Buffer.concat(idat));
  const bpp = (info.colorType === 6 ? 4 : info.colorType === 2 ? 3 : 1) * (info.bitDepth / 8);
  const w = info.width, h = info.height;
  const stride = w * bpp;
  const out = Buffer.alloc(h * stride);
  let rp = 0;
  for (let y = 0; y < h; y++) {
    const filter = raw[rp++];
    const line = raw.subarray(rp, rp + stride); rp += stride;
    const prev = y > 0 ? out.subarray((y - 1) * stride, y * stride) : null;
    for (let x = 0; x < stride; x++) {
      const a = x >= bpp ? line[x - bpp] : 0;
      const b = prev ? prev[x] : 0;
      const c = (x >= bpp && prev) ? prev[x - bpp] : 0;
      let v = line[x];
      if (filter === 1) v += a;
      else if (filter === 2) v += b;
      else if (filter === 3) v += ((a + b) >> 1);
      else if (filter === 4) { const p = a + b - c, pa = Math.abs(p - a), pb = Math.abs(p - b), pc = Math.abs(p - c); v += (pa <= pb && pa <= pc) ? a : (pb <= pc ? b : c); }
      line[x] = v & 0xff;
    }
    line.copy(out, y * stride);
  }
  return { width: w, height: h, bpp, pixels: out };
}

function crc32(buf) {
  let c = ~0;
  for (let i = 0; i < buf.length; i++) { c ^= buf[i]; for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (0xedb88320 & -(c & 1)); }
  return ~c >>> 0;
}

function encodePng(width, height, rgba) {
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(width, 0); ihdr.writeUInt32BE(height, 4);
  ihdr[8] = 8; ihdr[9] = 6; ihdr[10] = 0; ihdr[11] = 0; ihdr[12] = 0;
  const stride = width * 4;
  const raw = Buffer.alloc((stride + 1) * height);
  for (let y = 0; y < height; y++) { raw[y * (stride + 1)] = 0; rgba.copy(raw, y * (stride + 1) + 1, y * stride, y * stride + stride); }
  const chunk = (t, d) => {
    const l = Buffer.alloc(4); l.writeUInt32BE(d.length, 0);
    const tb = Buffer.from(t, 'ascii'); const c = Buffer.alloc(4); c.writeUInt32BE(crc32(Buffer.concat([tb, d])), 0);
    return Buffer.concat([l, tb, d, c]);
  };
  const idat = zlib.deflateSync(raw, { level: 6 });
  return Buffer.concat([sig, chunk('IHDR', ihdr), chunk('IDAT', idat), chunk('IEND', Buffer.alloc(0))]);
}

// 判定截图是否「空白」（接近全白或全黑），用于从多个候选窗口中挑出真正渲染页面内容的那个。
function blankFraction(buf) {
  const img = decodePng(buf);
  if (!img) return 1;
  let blank = 0, total = 0;
  for (let y = 0; y < img.height; y += 4) {
    for (let x = 0; x < img.width; x += 4) {
      const o = (y * img.width + x) * img.bpp;
      const r = img.pixels[o], g = img.pixels[o + 1], b = img.pixels[o + 2];
      total++;
      if ((r > 245 && g > 245 && b > 245) || (r < 10 && g < 10 && b < 10)) blank++;
    }
  }
  return blank / total;
}

function toArrayBuffer(buf) {
  return buf.buffer.slice(buf.byteOffset, buf.byteOffset + buf.byteLength);
}

// 模板文件名sonore：把 UI 文案转成可读的文件名（保留中文/字母/数字，其余替换为下划线）。
function templateNameFor(text) {
  const s = String(text == null ? '' : text).trim();
  if (!s) return 'empty.png';
  const safe = s.replace(/[^\w\u4e00-\u9fff\u3400-\u4dbf.-]/g, '_').replace(/_{2,}/g, '_').slice(0, 80);
  return (safe || 'empty') + '.png';
}

function isWindows() {
  return process.platform === 'win32';
}

function chromeBin() {
  if (process.env.CHROME_PATH && fs.existsSync(process.env.CHROME_PATH)) return process.env.CHROME_PATH;
  const { execFileSync } = require('node:child_process');
  for (const name of ['google-chrome-stable', 'google-chrome', 'chromium-browser', 'chromium', 'chrome']) {
    try {
      const found = execFileSync('which', [name], { encoding: 'utf8' }).trim();
      if (found) return found;
    } catch { /* try next */ }
  }
  throw new Error('Ubuntu 上未找到 Chrome/Chromium，MFA 无法打开浏览器');
}

function whichBin(name) {
  const { execFileSync } = require('node:child_process');
  try {
    return execFileSync('which', [name], { encoding: 'utf8' }).trim();
  } catch {
    return '';
  }
}

function runFile(bin, args, env, extra = {}) {
  const { execFileSync } = require('node:child_process');
  return execFileSync(bin, args, {
    env,
    timeout: extra.timeout || 20000,
    maxBuffer: extra.maxBuffer || 8 * 1024 * 1024,
    stdio: ['pipe', 'pipe', 'pipe'],
    input: extra.input,
    encoding: extra.encoding,
  });
}

// Win32 虚拟键 → xdotool 键名。点击和输入都打到窗口上，不进页面 DOM。
const XDO_KEY = {
  ENTER: 'Return', ESC: 'Escape', TAB: 'Tab', SPACE: 'space', BACKSPACE: 'BackSpace',
  CTRL: 'ctrl', SHIFT: 'shift', ALT: 'alt',
  LEFT: 'Left', UP: 'Up', RIGHT: 'Right', DOWN: 'Down',
  F5: 'F5', F6: 'F6', F12: 'F12',
  A: 'a', C: 'c', L: 'l', R: 'r', V: 'v', X: 'x', Z: 'z',
};

function xdoKey(code) {
  const name = Object.keys(VK).find((k) => VK[k] === Number(code));
  return (name && XDO_KEY[name]) || 'Return';
}

function listChromeWindows(env) {
  const ids = new Set();
  for (const cls of ['chrome', 'Chromium', 'google-chrome']) {
    try {
      const out = runFile('xdotool', ['search', '--onlyvisible', '--class', cls], env, { encoding: 'utf8' });
      for (const id of String(out).trim().split(/\s+/)) if (id) ids.add(id);
    } catch { /* 当前没有这类窗口 */ }
  }
  return [...ids];
}

function captureWindowPng(env, wid) {
  if (whichBin('import')) {
    return runFile('import', ['-silent', '-window', wid, 'png:-'], env, { maxBuffer: 32 * 1024 * 1024 });
  }
  if (whichBin('maim')) {
    return runFile('maim', ['-i', wid, '-f', 'png'], env, { maxBuffer: 32 * 1024 * 1024 });
  }
  throw new Error('截取窗口需要 imagemagick（import）或 maim。登录只认截图，不读页面 DOM');
}

function osType(env, wid, text) {
  const s = String(text);
  runFile('xdotool', ['windowactivate', '--sync', wid], env);
  if (/[^\x00-\x7f]/.test(s)) {
    if (whichBin('xclip')) runFile('xclip', ['-selection', 'clipboard', '-d', env.DISPLAY], env, { input: s });
    else if (whichBin('xsel')) runFile('xsel', ['--clipboard', '--input'], env, { input: s });
    else throw new Error('输入中文需要 xclip 或 xsel。不能改用页面 DOM 填表');
    runFile('xdotool', ['key', '--window', wid, '--clearmodifiers', 'ctrl+v'], env);
    return;
  }
  runFile('xdotool', ['type', '--window', wid, '--delay', '20', '--', s], env);
}

async function startXvfb(display, w, h) {
  if (!whichBin('Xvfb')) {
    throw new Error('当前没有图形桌面。截图点击需要 Xvfb，请安装 xvfb xdotool imagemagick xclip');
  }
  const n = String(display).replace(/^:/, '');
  const sock = `/tmp/.X11-unix/X${n}`;
  if (fs.existsSync(sock)) return null;
  const child = spawn('Xvfb', [display, '-screen', '0', `${w}x${h}x24`, '-ac'], { detached: true, stdio: 'ignore' });
  child.unref();
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    if (fs.existsSync(sock)) return child.pid;
    await sleep(200);
  }
  throw new Error(`Xvfb ${display} 没有起来，无法截取浏览器窗口`);
}

async function snapshotWindows() {
  if (!isWindows()) return new Map();
  const devs = await maa.Win32Controller.find();
  const map = new Map();
  if (devs) for (const [h, cls, name] of devs) map.set(String(h), { cls, name: name || '' });
  return map;
}

class MaaEngine {
  // opts: { templatesDir, modelsDir, profileDir, downloadDir, windowSize, log }
  constructor(opts = {}) {
    this.templatesDir = opts.templatesDir || path.join(__dirname, 'templates');
    this.modelsDir = opts.modelsDir || path.join(__dirname, 'models', 'ppocr');
    this.profileDir = opts.profileDir || path.join(__dirname, '..', 'data', 'chrome_profile_maa');
    this.downloadDir = opts.downloadDir || path.join(__dirname, '..', 'data', 'staging');
    this.windowSize = opts.windowSize || [1440, 900];
    this.inputMethod = opts.inputMethod || 'SendMessage';
    this.log = opts.log || (() => {});

    this._ctrl = null;
    this._hwnd = null;
    this._linuxEnv = null;
    this._linuxWid = null;
    this._xvfbPid = null;
    this._resource = null;
    this._tasker = null;
    this._ocrAvailable = false;
    this._clientPid = null;
    this._dlBaseline = null;
  }

  // 写 Chrome 独立 profile 的下载目录偏好（下载不弹窗，落到 staging）。
  _prepareProfile() {
    const prefDir = path.join(this.profileDir, 'Default');
    fs.mkdirSync(prefDir, { recursive: true });
    const prefFile = path.join(prefDir, 'Preferences');
    let prefs = {};
    try { prefs = JSON.parse(fs.readFileSync(prefFile, 'utf8')); } catch {}
    const dl = this.downloadDir.replace(/\\/g, '/');
    prefs.download = Object.assign({}, prefs.download, {
      default_directory: dl, prompt_for_download: false, directory_upgrade: true,
    });
    prefs.savefile = Object.assign({}, prefs.savefile, { default_directory: dl });
    fs.writeFileSync(prefFile, JSON.stringify(prefs, null, 0), 'utf8');

    // 上一轮 taskkill /F 会留下「浏览器未正确关闭/要恢复页面吗？」会话状态；
    // 启动前清除会话恢复标记，避免恢复弹窗抢占画面（best-effort，失败不阻断）。
    const stale = ['Sessions', 'Session Storage', 'Current Session', 'Current Tabs', 'Last Session', 'Last Tabs'];
    for (const name of stale) {
      try { fs.rmSync(path.join(prefDir, name), { recursive: true, force: true }); } catch {}
    }
  }

  // Ubuntu 与 Windows 同一套：截 Chrome 窗口 → 在图上认字 → 按图上的坐标点击和输入。不读 DOM。
  async _launchLinux(url) {
    if (!whichBin('xdotool')) {
      throw new Error('Ubuntu 截图点击需要 xdotool。请安装 xdotool imagemagick xclip，不能改用页面 DOM');
    }
    this.log('info', '  Ubuntu MFA：打开 Chrome 窗口，只截这个窗口，再按截图坐标点击（不读 DOM）…');
    this._prepareProfile();
    fs.mkdirSync(this.templatesDir, { recursive: true });
    const [w, h] = this.windowSize;
    let display = process.env.MAA_DISPLAY || process.env.DISPLAY || '';
    if (!display) {
      display = ':99';
      this._xvfbPid = await startXvfb(display, w, h);
    }
    const env = { ...process.env, DISPLAY: display };
    this._linuxEnv = env;
    const before = new Set(listChromeWindows(env));
    const args = [
      `--user-data-dir=${this.profileDir}`,
      '--disable-gpu',
      '--force-device-scale-factor=1',
      '--no-first-run', '--no-default-browser-check',
      '--disable-extensions', '--disable-background-networking', '--disable-sync',
      '--disable-component-update', '--metrics-recording-only', '--no-service-autorun',
      '--disable-session-crashed-bubble', '--hide-crash-restore-bubble',
      '--ignore-certificate-errors', '--ignore-ssl-errors', '--test-type',
      '--disable-dev-shm-usage',
      `--window-size=${w},${h}`, '--window-position=0,0', '--new-window', url,
    ];
    try {
      if (typeof process.getuid === 'function' && process.getuid() === 0) args.push('--no-sandbox');
    } catch { /* 非 POSIX */ }
    const child = spawn(chromeBin(), args, { detached: true, stdio: 'ignore', env });
    child.unref();
    this._clientPid = child.pid;

    let wid = '';
    const deadline = Date.now() + 30000;
    while (Date.now() < deadline) {
      const fresh = listChromeWindows(env).filter((id) => !before.has(id));
      if (fresh.length) { wid = fresh[fresh.length - 1]; break; }
      await sleep(400);
    }
    if (!wid) throw new Error('未找到新打开的 Chrome 窗口（30s 超时）');
    this._linuxWid = wid;

    const engine = this;
    const ctrl = new maa.CustomController({
      connect() { return true; },
      screencap() {
        const png = captureWindowPng(engine._linuxEnv, engine._linuxWid);
        return png && png.length ? png : null;
      },
      click(x, y) {
        const id = engine._linuxWid;
        runFile('xdotool', ['windowactivate', '--sync', id], engine._linuxEnv);
        runFile('xdotool', ['mousemove', '--window', id, String(Math.round(x)), String(Math.round(y)), 'click', '1'], engine._linuxEnv);
        return true;
      },
      input_text(text) {
        osType(engine._linuxEnv, engine._linuxWid, text);
        return true;
      },
      click_key(code) {
        runFile('xdotool', ['key', '--window', engine._linuxWid, xdoKey(code)], engine._linuxEnv);
        return true;
      },
      key_down(code) {
        runFile('xdotool', ['keydown', '--window', engine._linuxWid, xdoKey(code)], engine._linuxEnv);
        return true;
      },
      key_up(code) {
        runFile('xdotool', ['keyup', '--window', engine._linuxWid, xdoKey(code)], engine._linuxEnv);
        return true;
      },
      scroll(_dx, dy) {
        const button = Number(dy) < 0 ? '4' : '5';
        const times = Math.max(1, Math.round(Math.abs(Number(dy) || 0) / 120));
        for (let i = 0; i < times; i++) runFile('xdotool', ['click', '--window', engine._linuxWid, button], engine._linuxEnv);
        return true;
      },
    });
    const st = await ctrl.post_connection().wait().status;
    if (st !== STATUS.Succeeded) throw new Error(`Ubuntu 窗口截图控制器连接失败（status=${st}）`);
    this._ctrl = ctrl;
    this._hwnd = wid;
    this._resource = null;
    this._tasker = null;
    await sleep(900);
    this.log('info', `  ✓ 已绑定 Chrome 窗口 id=${wid}，后续只截这张图再点击`);
    return { hwnd: this._hwnd };
  }

  // 启动一个独立 profile 的可见 Chrome（--disable-gpu），并连上它的主窗口。
  async launch(url) {
    if (!isWindows()) return this._launchLinux(url);
    this.log('info', `  启动可见 Chrome（--disable-gpu 软渲染 + ${this.inputMethod} 输入）…`);
    this._prepareProfile();
    fs.mkdirSync(this.templatesDir, { recursive: true });
    const before = await snapshotWindows();
    const [w, h] = this.windowSize;
    const args = [
      `--user-data-dir=${this.profileDir}`,
      '--disable-gpu',
      '--remote-debugging-port=9229',
      '--no-first-run', '--no-default-browser-check',
      '--disable-extensions', '--disable-background-networking', '--disable-sync',
      '--disable-component-update', '--metrics-recording-only', '--no-service-autorun',
      '--disable-session-crashed-bubble', '--hide-crash-restore-bubble',
      '--ignore-certificate-errors', '--ignore-ssl-errors', '--test-type',
      `--window-size=${w},${h}`, '--new-window', url,
    ];
    const child = spawn(CHROME_PATH, args, { detached: true, stdio: 'ignore' });
    child.unref();
    this._clientPid = child.pid;

    // 等待新增的 Chrome 顶层窗口；多个候选时挑「非空白」的那个（真正渲染内容的窗口）。
    let candidates = [];
    const deadline = Date.now() + 30000;
    while (Date.now() < deadline) {
      const cur = await snapshotWindows();
      const fresh = [];
      for (const [h, { cls }] of cur) {
        if (!before.has(h) && cls.startsWith('Chrome_WidgetWin_1')) fresh.push(h);
      }
      if (fresh.length) { candidates = fresh; break; }
      await sleep(400);
    }
    if (!candidates.length) throw new Error('未找到新启动的 Chrome 窗口（30s 超时）');

    let picked = null;
    for (const hwnd of candidates) {
      const c = this._connectCtl(hwnd);
      if (!c) continue;
      try {
        const st = await c.post_connection().wait().status;
        if (st !== STATUS.Succeeded) { c.destroy(); continue; }
      } catch { c.destroy(); continue; }
      await sleep(900);
      const img = await this._screencapCtl(c);
      if (!img) { c.destroy(); continue; }
      const blank = blankFraction(img);
      this.log('info', `  候选窗口 hwnd=${hwnd} 空白比例=${blank.toFixed(3)}`);
      if (blank < 0.85) { picked = { hwnd, ctrl: c }; break; }
      c.destroy();
    }
    if (!picked) {
      // 全部空白也取第一个（可能页面本就是纯白背景），但记一条告警。
      const hwnd = candidates[0];
      const c = this._connectCtl(hwnd);
      try { await c.post_connection().wait(); } catch {}
      picked = { hwnd, ctrl: c };
      this.log('warn', `  所有候选窗口均接近空白，仍选用第一个 hwnd=${hwnd}（请确认 --disable-gpu 已启用）`);
    }
    this._hwnd = picked.hwnd;
    this._ctrl = picked.ctrl;
    this._resource = null; // 有连接后再按需构建 Resource/Tasker
    this._tasker = null;
    await sleep(1200);
    this.log('info', `  ✓ 已连接到 Chrome 窗口 hwnd=${this._hwnd}`);
    return { hwnd: this._hwnd };
  }

  // 连接到已存在的窗口（不启动 Chrome）。hwnd 显式指定，或按标题/类名从现有窗口里找。
  async attach({ hwnd, title } = {}) {
    if (!isWindows()) {
      if (!this._ctrl || !this._linuxWid) throw new Error('Ubuntu MFA 还没有绑定 Chrome 窗口，不能改去截整块桌面或读 DOM');
      return { hwnd: this._hwnd };
    }
    if (hwnd == null) {
      const devs = (await maa.Win32Controller.find()) || [];
      const match = title
        ? devs.find(([, cls, name]) => cls.startsWith('Chrome_WidgetWin_1') && name && String(name).includes(title))
        : devs.find(([, cls]) => cls.startsWith('Chrome_WidgetWin_1'));
      if (!match) throw new Error('未找到可连接的 Chrome 窗口');
      hwnd = match[0];
    }
    const c = this._connectCtl(hwnd);
    const st = await c.post_connection().wait().status;
    if (st !== STATUS.Succeeded) { try { c.destroy(); } catch {} throw new Error(`窗口连接失败（status=${st}）`); }
    this._ctrl = c;
    this._hwnd = String(hwnd);
    this._resource = null;
    this._tasker = null;
    this.log('info', `  ✓ 已 attach 到既有窗口 hwnd=${this._hwnd}`);
    return { hwnd: this._hwnd };
  }

  _connectCtl(hwnd) {
    try {
      const c = new maa.Win32Controller(String(hwnd), maa.Win32ScreencapMethod.Background, maa.Win32InputMethod[this.inputMethod], maa.Win32InputMethod[this.inputMethod]);
      return c;
    } catch (e) {
      this.log('warn', `  连接窗口 ${hwnd} 失败：${e.message}`);
      return null;
    }
  }

  async _connect() {
    const c = this._connectCtl(this._hwnd);
    const st = await c.post_connection().wait().status;
    if (st !== STATUS.Succeeded) throw new Error(`窗口连接失败（status=${st}）`);
    this._ctrl = c;
    return c;
  }

  async _screencapCtl(c) {
    try {
      const ab = await c.post_screencap().wait().get();
      return ab ? Buffer.from(ab) : null;
    } catch { return null; }
  }

  // Windows 与 Ubuntu 都只截当前绑定的 Chrome 窗口。
  async _capturePng() {
    return this._screencapCtl(this._ctrl);
  }

  // 截取当前窗口，返回 PNG Buffer（可用于落盘或喂给识别）。
  async screencap() {
    const img = await this._capturePng();
    if (!img) throw new Error('屏幕截图失败');
    return img;
  }

  // 构建（或重建）Resource + Tasker：加载 OCR 模型（若存在）与 templates 目录下所有模板。
  async _ensureResource() {
    if (this._resource && this._tasker) return;
    const res = new maa.Resource();
    res.inference_device = 'CPU';
    this._ocrAvailable = false;

    const hasOcr = ['det.onnx', 'rec.onnx'].every((f) => fs.existsSync(path.join(this.modelsDir, f)));
    if (hasOcr) {
      try {
        await res.post_ocr_model(this.modelsDir).wait();
        this._ocrAvailable = true;
      } catch (e) {
        this.log('warn', `  OCR 模型加载失败：${e.message}，回退到模板匹配`);
      }
    }
    if (fs.existsSync(this.templatesDir) && fs.readdirSync(this.templatesDir).some((f) => f.endsWith('.png'))) {
      try { await res.post_image(this.templatesDir).wait(); } catch (e) { this.log('warn', `  模板目录加载失败：${e.message}`); }
    }

    const tskr = new maa.Tasker();
    tskr.resource = res;
    if (this._ctrl) tskr.controller = this._ctrl;
    this._resource = res;
    this._tasker = tskr;
  }

  _reloadResource() {
    this._resource = null;
    this._tasker = null;
  }

  // 底层识别：type + param → 命中的 box 列表（all）/ 最优（best）。返回 { box, score, text? }[]。
  async _recognize(type, param, { timeout = 15000 } = {}) {
    await this._ensureResource();
    const img = await this._capturePng();
    if (!img) throw new Error('屏幕截图失败');
    const job = this._tasker.post_recognition(type, param, toArrayBuffer(img));
    await job.wait();
    const td = this._tasker.task_detail(job.id);
    const node = td && td.nodes && td.nodes[0];
    const nd = this._tasker.node_detail(node);
    if (!nd || !nd.reco || !nd.reco.detail) return { hits: [], best: null, image: img };
    const det = nd.reco.detail;
    const mapEntry = (e) => ({ box: Array.isArray(e.box) ? e.box : [0, 0, 0, 0], score: e.score, text: e.text });
    const all = (det.all || []).map(mapEntry);
    const filtered = (det.filtered || []).map(mapEntry);
    const best = det.best ? mapEntry(det.best) : null;
    return { all, filtered, best, hit: !!nd.reco.hit, image: img };
  }

  async findTemplate(templateName, { threshold = 0.7, timeout = 15000 } = {}) {
    const r = await this._recognize('TemplateMatch', { template: [templateName], threshold: [threshold], method: 5 }, { timeout });
    return r.filtered[0] || r.best || (r.all[0] ? r.all[0] : null);
  }

  // 返回模板匹配的所有命中（按 score 降序）。findTemplate 返回 filtered[0] 受 order_by(默认 Horizontal) 影响，
  // 不一定是分数最高的；本方法聚合 all/filtered/best 后按分数取最优，适合定位小图标这类需「最高分」的场景。
  async matchTemplateAll(templateName, { threshold = 0.5, timeout = 15000 } = {}) {
    const name = String(templateName).endsWith('.png') ? templateName : templateName + '.png';
    const r = await this._recognize('TemplateMatch', { template: [name], threshold: [threshold], method: 5 }, { timeout });
    const seen = new Map();
    for (const h of [...(r.all || []), ...(r.filtered || []), ...(r.best ? [r.best] : [])]) {
      if (!h || !Array.isArray(h.box)) continue;
      const key = h.box.join(',');
      const s = Number(h.score) || 0;
      if (!seen.has(key) || seen.get(key).score < s) seen.set(key, { box: h.box, score: s });
    }
    return Array.from(seen.values()).sort((a, b) => b.score - a.score);
  }

  async findText(text, { threshold = 0.7, timeout = 15000, exact = false } = {}) {
    await this._ensureResource();
    if (this._ocrAvailable) {
      const r = await this._recognize('OCR', { threshold: 0.3 }, { timeout });
      const hay = r.all || [];
      const needle = String(text).toLowerCase();
      const hit = hay.find((h) => {
        if (!h || !h.text) return false;
        const t = String(h.text).trim().toLowerCase();
        return exact ? t === needle : t.includes(needle);
      });
      if (hit) return { ...hit, via: 'ocr' };
      return null; // OCR 可用但当前画面未发现该文字（交由调用方重试/报“未定位到”）
    }
    // 回退到模板：模板名由文案推导（或调用方显式传入 template）。
    const name = templateNameFor(text);
    const tplPath = path.join(this.templatesDir, name);
    if (!fs.existsSync(tplPath)) {
      throw new Error(`未配置 OCR 模型，也未找到模板 ${name}。请先用 maaCaptureTemplate 生成该模板，或在 backend/models/ppocr 放置 det.onnx/rec.onnx/keys.txt`);
    }
    const hit = await this.findTemplate(name, { threshold, timeout });
    return hit ? { ...hit, via: 'template' } : null;
  }

  // 返回当前画面 OCR 打出的全部文本条目（{text, box, score}），供按正则/计数等待使用。
  async ocrAll({ threshold = 0.3, timeout = 15000 } = {}) {
    await this._ensureResource();
    if (!this._ocrAvailable) return [];
    const r = await this._recognize('OCR', { threshold }, { timeout });
    return (r.all || []).map((e) => ({ text: String(e.text || '').trim(), box: e.box, score: e.score }));
  }

  async click(x, y) {
    const px = Math.round(x);
    const py = Math.round(y);
    const st = await this._ctrl.post_click(px, py).wait().status;
    if (st !== STATUS.Succeeded) throw new Error(`点击 (${x},${y}) 失败（status=${st}）`);
    return true;
  }

  centerOf(box) {
    return [box[0] + box[2] / 2, box[1] + box[3] / 2];
  }

  async clickBox(box) {
    const [cx, cy] = this.centerOf(box);
    await this.click(cx, cy);
    return [cx, cy];
  }

  async clickText(text, opts = {}) {
    const hit = await this.findText(text, opts);
    if (!hit) throw new Error(`未定位到「${text}」`);
    const [cx, cy] = await this.clickBox(hit.box);
    return { box: hit.box, center: [cx, cy], via: hit.via };
  }

  async input(text) {
    const st = await this._ctrl.post_input_text(String(text)).wait().status;
    if (st !== STATUS.Succeeded) throw new Error('文本输入失败');
    return true;
  }

  async clickKey(vk) {
    const code = typeof vk === 'string' && VK[vk.toUpperCase()] != null ? VK[vk.toUpperCase()] : Number(vk);
    const st = await this._ctrl.post_click_key(code).wait().status;
    if (st !== STATUS.Succeeded) throw new Error('按键失败');
    return true;
  }

  async keyDown(vk) { return this._ctrl.post_key_down(typeof vk === 'string' ? VK[vk.toUpperCase()] : Number(vk)).wait(); }
  async keyUp(vk) { return this._ctrl.post_key_up(typeof vk === 'string' ? VK[vk.toUpperCase()] : Number(vk)).wait(); }

  async scroll(dx, dy) {
    const st = await this._ctrl.post_scroll(dx, dy).wait().status;
    return st === STATUS.Succeeded;
  }

  // 地址栏直达：Ctrl+L → 输入 URL → 回车。按窗口按键，不调用页面跳转接口。
  async goto(url) {
    await this.keyDown('CTRL'); await sleep(60);
    await this.clickKey('L'); await sleep(60);
    await this.keyUp('CTRL'); await sleep(200);
    await this.input(String(url)); await sleep(150);
    await this.clickKey('ENTER');
    await sleep(600);
    return true;
  }

  // 把当前屏幕的某块区域裁剪保存为模板（bring-up 阶段用，之后 findText 即可命中）。
  async captureTemplate(box, name) {
    const img = await this._capturePng();
    if (!img) throw new Error('屏幕截图失败');
    const dec = decodePng(img);
    if (!dec) throw new Error('截图解码失败');
    const [x, y, w, h] = box.map((v) => Math.round(v));
    const cx = Math.max(0, Math.min(x, dec.width)), cy = Math.max(0, Math.min(y, dec.height));
    const cw = Math.max(1, Math.min(w, dec.width - cx)), ch = Math.max(1, Math.min(h, dec.height - cy));
    const out = Buffer.alloc(cw * ch * 4);
    for (let r = 0; r < ch; r++) {
      for (let c = 0; c < cw; c++) {
        const so = ((cy + r) * dec.width + (cx + c)) * dec.bpp;
        const doo = (r * cw + c) * 4;
        out[doo] = dec.pixels[so]; out[doo + 1] = dec.pixels[so + 1]; out[doo + 2] = dec.pixels[so + 2]; out[doo + 3] = 255;
      }
    }
    const fileName = templateNameFor(name);
    const dest = path.join(this.templatesDir, fileName);
    fs.mkdirSync(this.templatesDir, { recursive: true });
    fs.writeFileSync(dest, encodePng(cw, ch, out));
    this._reloadResource();
    this.log('info', `  ✓ 模板已保存 ${fileName}（${cw}×${ch}）`);
    return { fileName, path: dest, size: [cw, ch] };
  }

  // 等下载目录出现新的匹配文件，返回其路径。
  // 与一方 flux_wms.py `_download_snapshot`/`_pick_new_download` 一致：同时监听 staging 与用户 Downloads，
  // 并排除 .crdownload/.tmp/.partial、要求 size>0，避免漏掉落到默认下载目录的文件。
  _downloadDirs() {
    const dirs = [this.downloadDir];
    const home = process.env.USERPROFILE || process.env.HOME;
    const homeDL = home ? path.join(home, 'Downloads') : null;
    if (homeDL) dirs.push(homeDL);
    dirs.push(path.join(this.profileDir, 'Default', 'Downloads'));
    return dirs;
  }

  // 记录「下载基线」：在触发下载动作【之前】快照这些目录里已有的文件。
  // watchDownload 用它判断「哪些是本次新落地」，避免「文件在 watch 启动前就已下载完成」导致被误跳过。
  snapshotDownloadBaseline() {
    const dirs = this._downloadDirs();
    for (const d of dirs) { try { fs.mkdirSync(d, { recursive: true }); } catch {} }
    const existing = new Set();
    for (const d of dirs) {
      try { for (const f of fs.readdirSync(d)) existing.add(path.join(d, f)); } catch {}
    }
    this._dlBaseline = existing;
    return existing.size;
  }

  async watchDownload(pattern = '*.xlsx', { timeout = 180000 } = {}) {
    const exts = String(pattern).split(',').map((s) => s.replace('*', '').replace(/^\./, '').toLowerCase()).filter(Boolean);
    const dirs = this._downloadDirs();
    for (const d of dirs) { try { fs.mkdirSync(d, { recursive: true }); } catch {} }
    let existing = this._dlBaseline;
    this._dlBaseline = null; // 基线一次性：即便用不上也要清掉，避免污染下一次
    if (!existing) {
      existing = new Set();
      for (const d of dirs) {
        try { for (const f of fs.readdirSync(d)) existing.add(path.join(d, f)); } catch {}
      }
    }
    const deadline = Date.now() + timeout;
    this.log('info', `  监听下载目录 [${dirs.join(' | ')}]（${pattern}）…`);
    while (Date.now() < deadline) {
      for (const d of dirs) {
        let cur;
        try { cur = fs.readdirSync(d); } catch { continue; }
        for (const f of cur) {
          const full = path.join(d, f);
          if (existing.has(full)) continue;
          if (f.endsWith('.crdownload') || f.endsWith('.tmp') || f.endsWith('.partial')) continue;
          if (exts.length && !exts.some((e) => f.toLowerCase().endsWith('.' + e))) continue;
          await sleep(700);
          try { if (fs.existsSync(full) && fs.statSync(full).size > 0) return { filePath: full, fileName: f }; } catch {}
        }
      }
      await sleep(500);
    }
    throw new Error(`下载超时：${timeout}ms 内未在 [${dirs.join(' | ')}] 出现 ${pattern}`);
  }

  // 窗口置顶/前置（用户要求：每次截图/操作前先把页面固定到最前，操作完再取消置顶，
  // 避免用户切屏/其他窗口遮挡导致截图或点击失准）。走 user32 SetForegroundWindow + SetWindowPos。
  _win32Pin(topmost) {
    const { execFileSync } = require('node:child_process');
    const script = path.join(__dirname, 'win32pin.ps1');
    try {
      execFileSync(
        'powershell',
        ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', script, '-hwnd', String(this._hwnd), '-topmost', topmost ? 'true' : 'false'],
        { windowsHide: true, stdio: 'ignore', timeout: 6000 }
      );
      return true;
    } catch { return false; }
  }

  async pin() {
    if (!isWindows()) return true;
    this._win32Pin(true); await sleep(250); return true;
  }

  async unpin() {
    if (!isWindows()) return true;
    this._win32Pin(false); return true;
  }

  destroy() {
    try { if (this._ctrl) this._ctrl.destroy(); } catch {}
    try { if (this._tasker) this._tasker.destroy(); } catch {}
    try { if (this._resource) this._resource.destroy(); } catch {}
    this._ctrl = null; this._linuxEnv = null; this._linuxWid = null;
    this._resource = null; this._tasker = null; this._hwnd = null;
  }

  // 结束本引擎启动的 Chrome 进程（按进程树），避免残留进程占用 profile 目录。
  killClient() {
    if (!this._clientPid) return;
    const { spawnSync } = require('node:child_process');
    try {
      if (isWindows()) spawnSync('taskkill', ['/F', '/T', '/PID', String(this._clientPid)], { stdio: 'ignore', windowsHide: true });
      else {
        try { process.kill(-this._clientPid, 'SIGTERM'); } catch { try { process.kill(this._clientPid, 'SIGTERM'); } catch {} }
        if (this._xvfbPid) {
          try { process.kill(this._xvfbPid, 'SIGTERM'); } catch {}
          this._xvfbPid = null;
        }
      }
    } catch {}
    this._clientPid = null;
  }
}

module.exports = { MaaEngine, VK, templateNameFor, pngInfo, decodePng, encodePng, blankFraction };