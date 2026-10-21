// MaaFramework 步骤执行器（替代 Playwright）：图像识别（模板匹配/OCR）驱动可见 Chrome。
// 步骤类型以 maa 前缀命名，与 runner.js（Playwright 版）并存；server.js 依据 task.engine === 'maa' 路由到此。
const fs = require('fs');
const path = require('path');
const { MaaEngine, VK } = require('./maaEngine');
const credentials = require('./credentials');
const cdp = require('./cdp');

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

function resolveVars(text, vars) {
  if (typeof text !== 'string') return text;
  return text.replace(/\{\{\s*([\w一-龥-]+)\s*\}\}/g, (m, name) =>
    vars[name] !== undefined ? vars[name] : m
  );
}

function safeTraceName(name) {
  const s = String(name || 'shot').trim().replace(/[^\w\u4e00-\u9fff\u3400-\u4dbf.-]+/g, '_').replace(/_+/g, '_').slice(0, 40);
  return s || 'shot';
}

function splitCsv(v) {
  if (Array.isArray(v)) return v;
  return String(v || '').split(/[,，\n]/).map((s) => s.trim()).filter(Boolean);
}

const STEP_LABELS = {
  maaLaunch: '启动可见浏览器',
  maaGoto: '地址栏直达',
  maaOpenUrl: '打开网页',
  maaWait: '等待',
  maaWaitText: '等待文字出现',
  maaWaitCount: '等待计数就绪(总数>0)',
  maaClickText: '按文字点击（识别）',
  maaClickTemplate: '按模板点击',
  maaClickAt: '坐标点击',
  maaClickField: '点击输入框',
  maaClickIfPresent: '按文字点击(可选，未出现则跳过)',
  maaEnsureLogin: '登录（自动重试，密文）',
  maaInputText: '输入文本',
  maaInputSecret: '输入凭据(密文)',
  maaKey: '按键',
  maaScroll: '滚动',
  maaScreenshot: '截图',
  maaCaptureTemplate: '采集模板',
  maaDownload: '下载并暂存',
  maaAssertText: '画面断言',
  maaDismissPwd: '关闭浏览器密码气泡',
  maaCdpClickDownload: 'CDP按DOM点「下载」按钮',
};

function stepTitle(step) {
  const c = step.config || {};
  const label = STEP_LABELS[step.type] || step.type;
  switch (step.type) {
    case 'maaLaunch': case 'maaGoto': case 'maaOpenUrl': return `${label}：${c.url || ''}`;
    case 'maaWait': return `${label}：${(Number(c.ms) || Math.round((Number(c.seconds) || 0) * 1000))}ms`;
    case 'maaWaitText': return `${label}：${c.text || ''}`;
    case 'maaWaitCount': return `${label}：${c.text || '总数'} ≥ ${c.min || 1}`;
    case 'maaDismissPwd': return `${label}`;
    case 'maaClickText': case 'maaClickField': case 'maaClickIfPresent': return `${label}：${c.text || ''}`;
    case 'maaClickTemplate': return `${label}：${c.template || ''}`;
    case 'maaClickAt': return `${label}：(${c.x || 0}, ${c.y || 0})`;
    case 'maaInputSecret': return `${label}：${c.credentialId || ''}`;
    case 'maaEnsureLogin': return `${label}：${c.submitText || '进入系统'}`;
    case 'maaKey': return `${label}：${c.key || ''}`;
    case 'maaScroll': return `${label}：dx=${c.dx || 0} dy=${c.dy || 0}`;
    case 'maaScreenshot': return `${label}：${c.name || '截图'}`;
    case 'maaCaptureTemplate': return `${label}：${c.name || ''}`;
    case 'maaDownload': return `${label}：${c.pattern || ''}`;
    case 'maaAssertText': return `${label}：应含 [${splitCsv(c.containsAny).join('、') || '-'}]`;
    case 'maaCdpClickDownload': return `${label}`;
    default: return label;
  }
}

async function runTask(task, runId, onLog, opts) {
  const { dataDir, baseUrl } = opts;
  const commandId = opts.commandId || runId;
  const screenshotDir = path.join(dataDir, 'screenshots');
  const stagingDir = path.join(dataDir, 'staging');
  const templatesDir = path.join(__dirname, 'templates');
  const modelsDir = path.join(__dirname, 'models', 'ppocr');
  const profileDir = path.join(dataDir, 'chrome_profile_maa');
  fs.mkdirSync(stagingDir, { recursive: true });

  const vars = {};
  const screenshots = [];
  const staged = [];
  let stepNo = 0;
  const log = (level, message, step) =>
    onLog({ time: new Date().toISOString(), level, message, step: step !== undefined ? step : stepNo });

  // 每步截图和画面文字落到 desktop-agent/data/maa-trace/<runId>，方便事后打开图片和 trace.md 继续改脚本。
  const traceDir = path.resolve(dataDir, '..', '..', '..', 'data', 'maa-trace', runId);
  const traceFile = path.join(traceDir, 'trace.md');
  const traceJson = path.join(traceDir, 'trace.jsonl');
  fs.mkdirSync(traceDir, { recursive: true });
  const publish = () => { if (opts.onShot) opts.onShot(screenshots.slice(), traceDir); };
  const appendTrace = (block) => {
    fs.appendFileSync(traceFile, block, 'utf8');
    const latest = path.resolve(traceDir, '..', 'LATEST.md');
    fs.writeFileSync(latest, `# 最近一次 MFA 痕迹\n\n- run: ${runId}\n- 目录: ${traceDir}\n- 说明: ${path.join(traceDir, 'trace.md')}\n- 截图: stepNN.png\n`, 'utf8');
  };
  appendTrace(`# MFA 痕迹 ${runId}\n\n目录：\`${traceDir}\`\n\n`);
  publish();
  log('info', `痕迹目录（截图 + trace.md）：${traceDir}`, 0);

  const engine = new MaaEngine({
    templatesDir, modelsDir, profileDir, downloadDir: stagingDir,
    inputMethod: task.inputMethod || 'SendMessage',
    windowSize: task.windowSize || [1440, 900],
    log,
  });
  let launched = false;

  const ensureEngine = async () => { if (!launched) throw new Error('尚未启动浏览器（缺少 maaLaunch 步骤）'); };

  const toFullUrl = (u) => {
    let url = resolveVars(u, vars);
    if (typeof url === 'string' && url.startsWith('/')) url = baseUrl.replace(/\/$/, '') + url;
    return url;
  };

  const takeShot = async (name, index) => {
    const runDir = path.join(screenshotDir, runId);
    fs.mkdirSync(runDir, { recursive: true });
    const filename = `step${String(index).padStart(2, '0')}_${safeTraceName(name)}.png`;
    const abs = path.join(runDir, filename);
    const png = await engine.screencap();
    fs.writeFileSync(abs, png);
    fs.copyFileSync(abs, path.join(traceDir, filename));
    const rel = `screenshots/${runId}/${filename}`;
    return { abs, rel, filename };
  };

  const noteScene = async (index, title, filename) => {
    let texts = [];
    try {
      const items = await engine.ocrAll({ timeout: 8000 });
      const seenText = new Set();
      for (const item of items || []) {
        const t = String(item && item.text || '').trim();
        if (!t || seenText.has(t)) continue;
        seenText.add(t);
        texts.push(t);
        if (texts.length >= 40) break;
      }
    } catch (e) {
      log('info', `  (画面文字读取失败：${e.message})`);
    }
    const line = texts.join(' | ').slice(0, 500);
    if (line) log('info', `  画面文字：${line}`);
    const row = { time: new Date().toISOString(), step: index, title, file: filename || '', ocr: texts };
    fs.appendFileSync(traceJson, JSON.stringify(row) + '\n', 'utf8');
    appendTrace(`## 步骤 ${index} ${title}\n\n截图：${filename || '-'}\n\n画面文字：${line || '（未识别到文字）'}\n\n`);
  };

  const keepShot = async (name, index) => {
    const shot = await takeShot(name, index);
    screenshots.push({ stepIndex: index, name, path: shot.rel, file: shot.filename });
    publish();
    try { await noteScene(index, name, shot.filename); } catch (e) { log('info', `  (画面记录失败：${e.message})`); }
    return shot;
  };

  const waitForText = async (text, { timeout = 15000, threshold, inverse = false } = {}) => {
    const deadline = Date.now() + timeout;
    while (Date.now() < deadline) {
      let found = null;
      try { found = await engine.findText(text, { threshold }); } catch {}
      if (!inverse && found) return found;
      if (inverse && !found) return null;
      await sleep(500);
    }
    if (inverse) return null;
    throw new Error(`等待「${text}」超时（${timeout}ms）`);
  };

  // 等待底栏计数从「总数0」变为「总数 N>0」。多厂区查询很慢（20s 轮询 / 最长 15 分钟），
  // 不能只看「总数」这个字面（空态/加载态也是「总数0」，会误判就绪）。
  const waitForCount = async (text, { min = 1, timeout = 900000, threshold } = {}) => {
    const deadline = Date.now() + timeout;
    const re = new RegExp(`${text}\\s*[:：]?\\s*(\\d[\\d,]*)`);
    let last = '';
    while (Date.now() < deadline) {
      let items = [];
      try { items = await engine.ocrAll({ threshold }); } catch {}
      const joined = items.map((e) => e.text).join(' ');
      if (joined !== last) { last = joined; log('info', `  …（等待就绪）${joined.slice(0, 80)}`); }
      const m = joined.match(re);
      if (m) {
        const n = parseInt(String(m[1]).replace(/[,，]/g, ''), 10);
        if (n >= min) return n;
      }
      await sleep(3000);
    }
    throw new Error(`等待「${text} ≥ ${min}」超时（${timeout}ms）`);
  };

  // 关闭 Chrome「要保存密码吗？」(Google 密码管理工具) 气泡：点「一律不」(或「不用了」)，
  // 若按钮都找不到则点气泡右上角 X。未出现则静默返回。
  const dismissPwd = async () => {
    const popup = await engine.findText('保存密码', { timeout: 3000 }).catch(() => null)
      || await engine.findText('要保存密码', { timeout: 2000 }).catch(() => null);
    if (!popup) return false;
    for (const t of ['一律不', '不用了']) {
      const btn = await engine.findText(t, { timeout: 2000 }).catch(() => null);
      if (btn) { await engine.clickBox(btn.box); log('info', `  ✓ 已点「${t}」关闭密码气泡`); return true; }
    }
    await engine.click(Math.round(popup.box[0] + popup.box[2] - 8), Math.round(popup.box[1] + 6));
    log('info', '  ✓ 已点右上角关闭密码气泡');
    return true;
  };

  try {
    for (const step of task.steps || []) {
      stepNo += 1;
      const config = step.config || {};
      log('info', `[${stepNo}/${(task.steps || []).length}] ${stepTitle(step)}`);

      switch (step.type) {
        case 'maaLaunch': {
          await engine.launch(toFullUrl(config.url));
          launched = true;
          // 用户要求：截图/操作前固定窗口到最前，保证 Click/Seize 输入落在正确窗口上。
          try { await engine.pin(); log('info', '  ✓ 已固定窗口到最前'); } catch (e) { log('info', `  (固定窗口跳过：${e.message})`); }
          break;
        }
        case 'maaOpenUrl': case 'maaGoto': {
          await ensureEngine();
          await engine.goto(toFullUrl(config.url));
          log('info', `  ✓ 地址栏直达 ${config.url}`);
          break;
        }
        case 'maaWait': {
          const ms = config.ms != null ? Number(config.ms) : Math.round((Number(config.seconds) || 0) * 1000);
          await sleep(ms || 1000);
          log('info', `  ✓ 等待 ${ms || 1000}ms`);
          break;
        }
        case 'maaWaitText': {
          await ensureEngine();
          const text = resolveVars(config.text, vars);
          const target = resolveVars(config.untilText, vars) || text;
          await waitForText(target, { timeout: Number(config.timeout) || 15000, threshold: config.threshold, inverse: !!config.inverse });
          log('info', config.inverse ? `  ✓ 「${target}」已消失/未出现` : `  ✓ 已出现「${target}」`);
          break;
        }
        case 'maaWaitCount': {
          await ensureEngine();
          const n = await waitForCount(config.text || '总数', { min: Number(config.min) || 1, timeout: Number(config.timeout) || 900000, threshold: config.threshold });
          log('info', `  ✓ ${config.text || '总数'} 已达 ${n}（≥ ${config.min || 1}）`);
          break;
        }
        case 'maaDismissPwd': {
          await ensureEngine();
          const did = await dismissPwd();
          log('info', did ? '  ✓ 已处理密码气泡' : '  – 未发现密码气泡，跳过');
          break;
        }
        case 'maaClickText': {
          await ensureEngine();
          const text = resolveVars(config.text, vars);
          const hit = await engine.clickText(text, { timeout: Number(config.timeout) || 15000, threshold: config.threshold, exact: !!config.exact });
          log('info', `  ✓ 点击文字「${text}」@(${Math.round(hit.center[0])},${Math.round(hit.center[1])})[${hit.via}]${config.exact ? '[精确]' : ''}`);
          break;
        }
        case 'maaClickTemplate': {
          await ensureEngine();
          const tpl = config.template;
          const hit = await engine.findTemplate(tpl, { threshold: config.threshold });
          if (!hit) throw new Error(`未定位到模板 ${tpl}`);
          await engine.clickBox(hit.box);
          log('info', `  ✓ 点击模板 ${tpl}`);
          break;
        }
        case 'maaClickAt': {
          await ensureEngine();
          await engine.click(Number(config.x), Number(config.y));
          log('info', `  ✓ 点击 (${config.x}, ${config.y})`);
          break;
        }
        case 'maaClickField': {
          await ensureEngine();
          const text = resolveVars(config.text, vars);
          const hit = await engine.clickText(text, { timeout: Number(config.timeout) || 15000, threshold: config.threshold, exact: !!config.exact });
          log('info', `  ✓ 点击输入框「${text}」@(${Math.round(hit.center[0])},${Math.round(hit.center[1])})[${hit.via}]${config.exact ? '[精确]' : ''}`);
          break;
        }
        case 'maaClickIfPresent': {
          await ensureEngine();
          const text = resolveVars(config.text, vars);
          const hit = await engine.findText(text, { timeout: Number(config.timeout) || 8000, threshold: config.threshold, exact: !!config.exact }).catch(() => null);
          if (hit) {
            const [cx, cy] = await engine.clickBox(hit.box);
            log('info', `  ✓ 点击「${text}」@(${Math.round(cx)},${Math.round(cy)})[${hit.via}]${config.exact ? '[精确]' : ''}`);
          } else {
            log('info', `  – 「${text}」未出现，跳过（可选）`);
          }
          break;
        }
        case 'maaEnsureLogin': {
          await ensureEngine();
          const username = String(resolveVars(config.username, vars) ?? '');
          const password = String(credentials.resolve(config.credentialId));
          const usernameField = config.usernameField || '用户编号';
          const passwordField = config.passwordField || '用户密码';
          const submitText = config.submitText || '进入系统';
          const attempts = Math.max(1, Number(config.attempts) || 3);
          // 选中并清空当前焦点输入框（Ctrl+A），避免重试时把旧文本追加成「E265P4E265P4」。
          const selectAll = async () => {
            await engine.keyDown('CTRL'); await sleep(60);
            await engine.clickKey('A'); await sleep(60);
            await engine.keyUp('CTRL'); await sleep(150);
          };
          let loggedIn = false;
          for (let i = 1; i <= attempts; i++) {
            try { await engine.pin(); } catch {}
            log('info', `  登录尝试 ${i}/${attempts}`);
            try { await engine.clickText(usernameField, { threshold: config.threshold }); await sleep(600); } catch (e) { log('info', `  (未定位「${usernameField}」：${e.message})`); }
            try { await selectAll(); } catch {}
            await engine.input(username); await sleep(400);
            try { await engine.clickText(passwordField, { threshold: config.threshold }); await sleep(600); } catch (e) { log('info', `  (未定位「${passwordField}」：${e.message})`); }
            try { await selectAll(); } catch {}
            await engine.input(password); await sleep(400);
            try { await engine.clickText(submitText, { threshold: config.threshold }); } catch (e) { log('info', `  (未定位「${submitText}」：${e.message})`); }
            await sleep(4000);
            const stillLogin = await engine.findText(submitText, { timeout: 3000, threshold: config.threshold }).catch(() => null)
              || await engine.findText(passwordField, { timeout: 2000, threshold: config.threshold }).catch(() => null);
            if (!stillLogin) { loggedIn = true; log('info', '  ✓ 已离开登录页'); break; }
            log('info', `  ✗ 第 ${i} 次后仍在登录页，重试…`);
          }
          if (!loggedIn) throw new Error(`登录失败：${attempts} 次尝试后仍停留在登录页`);
          log('info', '  ✓ 登录成功（密文已脱敏）');
          break;
        }
        case 'maaInputText': {
          await ensureEngine();
          const text = resolveVars(config.text, vars);
          await engine.input(String(text));
          log('info', '  ✓ 输入文本（内容不落日志）');
          break;
        }
        case 'maaInputSecret': {
          await ensureEngine();
          const credId = config.credentialId || config.credential_id;
          await engine.input(String(credentials.resolve(credId)));
          log('info', `  ✓ 输入凭据 ${credId}（密文，已脱敏）`);
          break;
        }
        case 'maaKey': {
          await ensureEngine();
          await engine.clickKey(config.key);
          log('info', `  ✓ 按下 ${config.key}`);
          break;
        }
        case 'maaScroll': {
          await ensureEngine();
          await engine.scroll(Number(config.dx) || 0, Number(config.dy) || 0);
          log('info', `  ✓ 滚动 (${config.dx || 0}, ${config.dy || 0})`);
          break;
        }
        case 'maaScreenshot': {
          await ensureEngine();
          await keepShot(config.name || '截图', stepNo);
          log('info', '  ✓ 截取当前画面');
          break;
        }
        case 'maaCaptureTemplate': {
          await ensureEngine();
          const box = Array.isArray(config.box) ? config.box : [config.x, config.y, config.w, config.h];
          await engine.captureTemplate(box, config.name || `tpl_${stepNo}`);
          break;
        }
        case 'maaDownload': {
          await ensureEngine();
          const res = await engine.watchDownload(config.pattern || '*.xlsx', { timeout: Number(config.timeout) || 180000 });
          const finalName = `${commandId}_${res.fileName}`;
          const dest = path.join(stagingDir, finalName);
          fs.renameSync(res.filePath, dest);
          staged.push({ stepIndex: stepNo, name: res.fileName, path: `staging/${finalName}`, absPath: dest });
          log('info', `  ✓ 下载并暂存 ${finalName}`);
          break;
        }
        case 'maaAssertText': {
          await ensureEngine();
          const texts = splitCsv(config.containsAny);
          for (const t of texts) {
            const hit = await engine.findText(t, { threshold: config.threshold });
            if (!hit) throw new Error(`断言失败：未出现「${t}」`);
          }
          log('info', `  ✓ 断言通过：[${texts.join('、')}]`);
          break;
        }
        case 'maaCdpClickDownload': {
          await ensureEngine();
          // 关键前置：Browser.setDownloadBehavior(allow) 解除 Chrome「自动下载/多次下载」保护。
          // 裸 spawn 的 Chrome 默认带该保护，会静默拦掉程序化触发的 blob:<a download>（Playwright 的
          // acceptDownloads 底层就是调它；这是之前三连跑都下载不落地的根因）。同时显式把下载目录指向 staging。
          try {
            const dlSlash = stagingDir.replace(/\\/g, '/');
            await cdp.setDownloadBehavior(cdp.DEFAULT_PORT, { behavior: 'allow', downloadPath: dlSlash, eventsEnabled: true });
            log('info', `  ✓ 已放开浏览器下载保护（downloadPath=${dlSlash}）`);
          } catch (e) { log('warn', `  setDownloadBehavior 失败：${e.message}`); }
          // 关键：在触发下载动作【之前】记录下载基线，watchDownload 据此识别「本次真正新落地」的文件。
          // 否则 FLUX 在点击后 <1s 内（内网）就把 zip 下完，等 watch 启动时文件已在目录里，会被当作旧文件跳过。
          try {
            const baselineN = engine.snapshotDownloadBaseline();
            log('info', `  ✓ 已记录下载基线（${baselineN} 个已有文件）`);
          } catch (e) { log('warn', `  记录下载基线失败：${e.message}`); }
          // 主路径：合成 .click()（与一方 flux_wms.py `_flux_wait_bg_download_and_click_file` 同路径——
          // 直接 el.click()/isTrusted=false），随后再用 Maa 真实点击精确命中图标授予用户激活。
          const clickExpression = fs.readFileSync(path.join(__dirname, 'flux_download_click.js'), 'utf8');
          let res = null;
          try {
            res = await cdp.evaluate(cdp.DEFAULT_PORT, clickExpression, { timeout: 15000 });
          } catch (e) {
            log('warn', `  CDP 定位/点击下载按钮失败：${e.message}`);
          }
          try {
            fs.writeFileSync(path.join(dataDir, 'cdp_debug.json'), JSON.stringify(res || { error: 'no result' }, null, 2), 'utf8');
          } catch {}

          if (res) {
            log('info', `  下载面板行数=${res.rowCount} rowId=${res.rowId || '-'}`);
            if (res.rowText) log('info', `    行文本：${res.rowText}`);
            if (res.target) log('info', `    目标 <${res.target.tag}> href=${res.target.href || '-'} download=${res.target.download || '-'} target=${res.target.target || '-'} title=${res.target.title || '-'} elementFromPoint=${JSON.stringify(res.elementFromPoint)}`);
            log('info', res.clicked ? '  ✓ 已合成点击下载图标（el.click()）' : `  ✗ 未定位到下载图标（rowCount=${res.rowCount}）`);
            if (Array.isArray(res.clk) && res.clk.length) log('info', `  点击探针：${res.clk.map((c) => `<${c.tag}> href=${c.href || '-'} download=${c.download || '-'} tgt=${c.target || '-'} trusted=${c.trusted}`).join(' | ')}`);
            if (Array.isArray(res.openLog) && res.openLog.length) log('info', `  window.open 调用：${JSON.stringify(res.openLog)}`);
            if (Array.isArray(res.anchors) && res.anchors.length) log('info', `  疑似下载链接：${res.anchors.map((a) => `${a.tag} href=${a.href} download=${a.download} target=${a.target}`).join(' | ')}`);
            if (res.locationNow) log('info', `  location=${res.locationNow}`);
          }

          await new Promise((r) => setTimeout(r, 1200));
          try {
            const targets = await cdp.listTargets(cdp.DEFAULT_PORT);
            log('info', `  CDP targets（点击后）：${targets.map((t) => `${t.type}:${(t.url || '').slice(0, 60)}`).join(' | ')}`);
          } catch {}

          // 关键修复：FLUX 下载是 blob:<a download>（本 run 探针已证实 href=blob:… 且 download=…zip），
          // 合成 el.click()（trusted=false）会让 DHTMLX 创建并点击下载 <a>，但浏览器不为该 blob 下载授予
          // 「下载」，文件不落地。故必须用 Maa 真实 OS 级点击（Seize→SendInput）精确命中「下载」图标，
          // 让 DHTMLX 在真实用户手势内创建并点击下载 <a>，从而授予激活、真正落地文件。
          // 坐标用「最高分模板匹配」定位（Maa findTemplate 返回 filtered[0] 受 order_by 影响，未必是最高分）。
          try {
            const hits = await engine.matchTemplateAll('flux_download_icon', { threshold: 0.5, timeout: 15000 });
            const best = (hits || [])
              .filter((h) => h.box[0] > 1000 && h.box[0] < 1240 && h.box[1] > 350 && h.box[1] < 650)
              .sort((a, b) => b.score - a.score)[0];
            if (best) {
              const [bx, by, bw, bh] = best.box;
              const cx2 = bx + bw / 2, cy2 = by + bh / 2;
              log('info', `  Maa 真实点击（模板最高分=${best.score.toFixed(3)}）box=[${best.box.join(',')}] → 点 (${Math.round(cx2)},${Math.round(cy2)})`);
              await engine.click(cx2, cy2);
            } else {
              log('warn', `  模板匹配未命中下载图标，改用坐标兜底`);
              const fx = Number(config.fallbackX), fy = Number(config.fallbackY);
              if (Number.isFinite(fx) && Number.isFinite(fy)) { await engine.click(fx, fy); log('info', `  ✓ 坐标兜底点击 (${fx},${fy})`); }
            }
          } catch (e) { log('warn', `  Maa 真实点击（模板）失败：${e.message}`); }
          break;
        }
        default:
          log('error', `  ✗ 未知步骤类型：${step.type}`);
      }

      if (task.screenshotEveryStep !== false && step.type !== 'maaScreenshot') {
        try {
          await ensureEngine();
          const name = `自动 · ${stepTitle(step)}`;
          await keepShot(name, stepNo);
        } catch (e) { log('info', `  (自动截图跳过：${e.message})`); }
      }
    }

    log('info', `执行完成，共 ${stepNo} 个步骤`, 0);
    appendTrace(`\n结束：成功。目录 \`${traceDir}\`\n`);
    return { ok: true, vars, screenshots, staged, traceDir };
  } catch (err) {
    log('error', `✗ 执行失败：${err.message}`, 0);
    appendTrace(`\n结束：失败。${err.message}\n目录 \`${traceDir}\`\n`);
    try {
      await ensureEngine();
      await keepShot('失败现场', stepNo);
    } catch (_) {}
    return { ok: false, error: err.message, screenshots, staged, traceDir };
  } finally {
    try { await engine.unpin(); } catch {}
    engine.killClient();
    engine.destroy();
  }
}

module.exports = { runTask, stepTitle };