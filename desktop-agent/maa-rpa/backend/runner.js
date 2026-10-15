// 基于 Playwright 的任务执行器。
// 支持通用动作 + 产品级动作：登录检测 / 按文字点击 / 菜单导航(兜底) / 切标签 / 页面断言 / 下载暂存 / 页面准备。
// Playwright 懒加载：直连 API 任务（outthApiLogin/outthApiExport）纯 fetch，不依赖浏览器，Linux 上无需安装 chromium。
const fs = require('fs');
const path = require('path');
const credentials = require('./credentials');
const outth = require('./outthClient');

let browserPromise = null;
let _chromium = null;
let _chromiumErr = null;
function chromium() {
  if (!_chromium && !_chromiumErr) {
    try {
      _chromium = require('playwright').chromium;
    } catch (e) {
      _chromiumErr = e;
    }
  }
  if (!_chromium) {
    throw new Error('Playwright 不可用（' + ((_chromiumErr && _chromiumErr.message) || '未安装') + '）；直连 API 任务不受影响');
  }
  return _chromium;
}

function getBrowser() {
  if (!browserPromise) {
    browserPromise = chromium()
      .launch({ headless: true, args: ['--no-sandbox'] })
      .catch((err) => {
        browserPromise = null;
        throw new Error('启动浏览器失败，请先运行: npx playwright install chromium —— ' + err.message);
      });
  }
  return browserPromise;
}

function resolveVars(text, vars) {
  if (typeof text !== 'string') return text;
  return text.replace(/\{\{\s*([\w一-龥-]+)\s*\}\}/g, (m, name) =>
    vars[name] !== undefined ? vars[name] : m
  );
}

const STEP_LABELS = {
  ensureApp: '打开/激活浏览器',
  openUrl: '打开网页',
  wait: '等待',
  screenshot: '截图',
  click: '点击元素',
  clickText: '按文字点击',
  input: '输入文本',
  press: '按键',
  extract: '提取文本',
  loginIfNeeded: '按需登录',
  navigateMenu: '菜单导航',
  switchTab: '切换标签页',
  verifyScreen: '页面断言',
  downloadAndStage: '下载并暂存',
  prepareIcordHome: '准备 iCoRD 页',
  outthApiLogin: '直连登录(outTH)',
  outthApiExport: '直连导出(outTH)',
};

function stepTitle(step) {
  const c = step.config || {};
  const label = STEP_LABELS[step.type] || step.type;
  switch (step.type) {
    case 'openUrl': return `${label}：${c.url || ''}`;
    case 'wait': return `${label}：${(Number(c.ms) || Math.round((Number(c.seconds) || 0) * 1000))}ms`;
    case 'screenshot': return `${label}：${c.fullPage ? '整页' : '可视区域'}`;
    case 'click': case 'clickText': return `${label}：${c.selector || c.text || ''}`;
    case 'input': return `${label}：${c.selector} ← ${c.text || ''}`;
    case 'press': return `${label}：[${c.selector || 'body'}] ${c.key || ''}`;
    case 'extract': return `${label}：${c.selector} → ${c.saveAs || ''}`;
    case 'loginIfNeeded': return `${label}：${c.username || c.text || ''}（凭据 ${c.credentialId || ''}）`;
    case 'navigateMenu': return `${label}：${c.name || ''} → ${c.text || ''}${c.url ? '（兜底 ' + c.url + '）' : ''}`;
    case 'switchTab': return `${label}：${c.url || ''}`;
    case 'verifyScreen': return `${label}：应含 [${splitCsv(c.containsAny).join('、') || '-'}]`;
    case 'downloadAndStage': return `${label}：${c.text || ''}（${c.pattern || ''}）`;
    case 'prepareIcordHome': return `${label}：缩放 ${Math.round((Number(c.zoom) || 0.5) * 100)}%`;
    case 'ensureApp': return `${label}：${c.name || 'chrome'}`;
    case 'outthApiLogin': return `${label}：${c.username || c.text || ''}`;
    case 'outthApiExport': return `${label}：${c.startMonth || '…'} ~ ${c.endMonth || '…'}`;
    default: return label;
  }
}

function splitCsv(v) {
  if (Array.isArray(v)) return v;
  return String(v || '')
    .split(/[,，\n]/)
    .map((s) => s.trim())
    .filter(Boolean);
}

// 需要浏览器（Playwright page）的步骤类型；直连 API 步骤无需浏览器。
const BROWSER_STEP_TYPES = new Set([
  'openUrl', 'wait', 'screenshot', 'click', 'clickText', 'input', 'press', 'extract',
  'loginIfNeeded', 'navigateMenu', 'switchTab', 'verifyScreen', 'downloadAndStage', 'prepareIcordHome',
]);

async function takeScreenshot(page, runId, screenshotDir, index, config, log) {
  const filename = `step${String(index).padStart(2, '0')}.png`;
  const runDir = path.join(screenshotDir, runId);
  fs.mkdirSync(runDir, { recursive: true });
  const abs = path.join(runDir, filename);
  await page.screenshot({ path: abs, fullPage: !!config.fullPage });
  const rel = `screenshots/${runId}/${filename}`;
  log('info', `  ✓ 截图 ${rel}`);
  return { abs, rel };
}

// 采集页面「识别到」的信息：URL、标题、正文文本，以及当前打开的弹窗/抽屉（标题+内容）。
// 与截图一并落库，便于人工回看与后续再次执行。
async function captureScreenText(page) {
  try {
    return await page.evaluate(() => {
      const tidy = (s) => (s || '').replace(/\s+/g, ' ').trim();
      const isVisible = (el) => {
        if (!el) return false;
        const r = el.getBoundingClientRect();
        return r.width > 0 && r.height > 0;
      };
      // Element Plus 弹窗通常包在 .el-overlay 内；抽屉用 .el-drawer
      const dialogs = Array.from(
        document.querySelectorAll('.el-dialog, .el-drawer, .el-overlay, .el-message-box, .el-popover')
      )
        .filter(isVisible)
        .map((el) => {
          const titleEl =
            el.querySelector('.el-dialog__title, .el-drawer__title, .el-message-box__title, [role="heading"]');
          return {
            title: tidy(titleEl ? titleEl.innerText : (el.getAttribute('aria-label') || '')),
            text: tidy(el.innerText).slice(0, 600),
          };
        })
        .filter((d) => d.title || d.text)
        .slice(0, 10);
      return {
        url: location.href,
        title: document.title,
        text: tidy(document.body ? document.body.innerText : '').slice(0, 3000),
        dialogs,
      };
    });
  } catch {
    return null;
  }
}

async function runTask(task, runId, onLog, opts) {
  const { dataDir, baseUrl } = opts;
  const commandId = opts.commandId || runId;
  const screenshotDir = path.join(dataDir, 'screenshots');
  const stagingDir = path.join(dataDir, 'staging');
  fs.mkdirSync(stagingDir, { recursive: true });

  const vars = {};
  const screenshots = [];
  const staged = [];
  // step 为 0 表示全局（如「执行完成/执行失败」汇总）；否则归属到当前步骤。
  const log = (level, message, step) => onLog({ time: new Date().toISOString(), level, message, step: step !== undefined ? step : stepNo });

  let context;
  let page;
  let stepNo = 0;

  const toFullUrl = (u) => {
    let url = resolveVars(u, vars);
    if (typeof url === 'string' && url.startsWith('/')) url = baseUrl.replace(/\/$/, '') + url;
    return url;
  };

  const clickText = async (text) => {
    const loc = page.getByText(text, { exact: false }).first();
    await loc.waitFor({ state: 'visible', timeout: 10000 });
    await loc.click();
  };

  const loginIfNeeded = async (config) => {
    const username = config.username ?? config.text;
    const credId = config.credentialId ?? config.credential_id;
    const marker = config.loggedInMarker;
    // 1) 先等待 SSO/已登录态标记（iPortal 走 NTLM 自动登录，无需密码；页面加载完成即视为已登录）
    if (marker) {
      try {
        await page.getByText(marker, { exact: false }).first().waitFor({ state: 'visible', timeout: Number(config.loggedInTimeout) || 15000 });
        log('info', `  已检测到登录态（${marker}），跳过登录`);
        return;
      } catch {
        log('info', `  未检测到登录态（${marker}），回落到凭据登录`);
      }
    }
    const password = credentials.resolve(credId);
    const userLoc = config.usernameSelector
      ? page.locator(config.usernameSelector)
      : page.locator('input[type="text"], input:not([type])').first();
    const passLoc = config.passwordSelector
      ? page.locator(config.passwordSelector)
      : page.locator('input[type="password"]').first();
    try {
      await passLoc.waitFor({ state: 'visible', timeout: 8000 });
    } catch {
      throw new Error(`未找到密码输入框（登录标记 ${marker || '(无)'} 也未出现）：页面可能为 SSO 单点登录且自动登录未完成`);
    }
    await userLoc.waitFor({ state: 'visible', timeout: 10000 });
    await userLoc.fill(String(username));
    await passLoc.fill(password);
    if (config.submitSelector) {
      await page.locator(config.submitSelector).click();
    } else {
      const btn = page.locator('button').filter({ hasText: /登录|提交|登入|确定/ }).first();
      if (await btn.count()) await btn.click();
      else await passLoc.press('Enter');
    }
    log('info', `  已填写登录账号：${username}（密码来自凭据 ${credId}，已脱敏）`);
  };

  const navigateMenu = async (config) => {
    const parent = config.name ?? config.parent;
    const child = config.text ?? config.child;
    const fallback = config.url;
    // iCoRD 为老 Vue2 应用（rdcs.innolight.com），侧栏是自定义 z-menu（非 Element Plus）；「外发泰国」
    // 藏在「物料」这个可折叠父菜单里，必须先把父菜单点开，子项才会出现在 DOM 中，否则 getByText 找不到。
    // 因此父级给了更长等待（覆盖 SSO 跳转 + 冷加载），并在子菜单未出现时重试一次父菜单点击。
    const clickMenu = async (text, timeout = 10000) => {
      let loc = page.getByText(text, { exact: true }).first();
      if ((await loc.count()) === 0) {
        loc = page.getByText(text, { exact: false }).first();
      }
      await loc.waitFor({ state: 'visible', timeout });
      try {
        await loc.click({ timeout: 5000 });
      } catch {
        // 兜底：点菜单项的可点击祖先（Element Plus el-menu / 自定义 z-menu / 原生 li 均覆盖）
        await loc.evaluate((el) => {
          const item =
            el.closest('li, .el-menu-item, .el-sub-menu__title, .z-menu-item, [class*="menu-text"], [class*="sub-menu"]') || el;
          item.click();
        });
      }
    };
    try {
      if (parent) {
        await clickMenu(parent, 25000); // 父级：等待更久，覆盖 iCoRD 冷加载 / 门户 SSO 跳转
        if (child) {
          let childClicked = false;
          for (let attempt = 0; attempt < 2 && !childClicked; attempt++) {
            try {
              await clickMenu(child, 10000);
              childClicked = true;
            } catch (e) {
              if (attempt === 0) {
                // 首次点父菜单可能被遮挡/未真正展开，等子菜单出现前重试一次
                log('info', `  子菜单「${child}」暂未出现，重试点击父菜单「${parent}」`);
                await page.waitForTimeout(600);
                await clickMenu(parent, 10000);
                await page.waitForTimeout(1000);
              } else {
                throw e;
              }
            }
          }
        }
      } else if (child) {
        await clickMenu(child);
      }
      log('info', `  ✓ 菜单导航：${parent ? parent + ' → ' : ''}${child || ''}`);
    } catch (err) {
      // 诊断：把真实失败原因和页面/iframe 结构记录下来，避免「菜单未命中」只有一句兜底、看不到根因。
      log('info', `  ⚠ 菜单点击失败：${String((err && err.message) || err).split('\n')[0]}`);
      try {
        const txt = (s) => String(s || '');
        const url = page.url();
        const title = await page.title().catch(() => '');
        const bodyText = await page.evaluate(() => (document.body ? document.body.innerText : '')).catch(() => '');
        const framesHit = [];
        for (const f of page.frames()) {
          let n = 0, t = 0;
          try { n = parent ? await f.getByText(parent, { exact: false }).count() : 0; } catch {}
          try { t = child ? await f.getByText(child, { exact: false }).count() : 0; } catch {}
          if (n || t) framesHit.push({ url: txt(f.url()).slice(0, 140), n, t });
        }
        log('info', `  诊断：当前页 ${txt(url)}（标题「${title}」），共 ${page.frames().length} 个 frame`);
        log('info', `  正文含「${parent || ''}」: ${bodyText.includes(parent || '')} | 含「${child || ''}」: ${bodyText.includes(child || '')}`);
        if (framesHit.length) {
          log('info', `  命中文本的 frame：`);
          for (const f of framesHit) log('info', `   - ${f.url}  | 「${parent}」×${f.n} 「${child}」×${f.t}`);
        } else {
          log('info', `  （没有任何 frame 含「${parent || ''}」或「${child || ''}」文本）`);
        }
      } catch (diagErr) {
        log('info', `  (诊断失败：${String(diagErr.message).split('\n')[0]})`);
      }
      if (fallback) {
        const full = toFullUrl(fallback);
        await page.goto(full, { waitUntil: 'domcontentloaded', timeout: 30000 });
        log('info', `  菜单未命中，改用直开 URL：${full}`);
      } else {
        throw err;
      }
    }
  };

  const switchTab = async (config) => {
    const frag = config.url;
    const timeout = Number(config.timeout) || 15000;
    const deadline = Date.now() + timeout;
    let target = null;
    while (Date.now() < deadline) {
      for (const p of context.pages()) {
        if (p.url().includes(frag)) { target = p; break; }
      }
      if (target) break;
      await new Promise((r) => setTimeout(r, 300));
    }
    if (!target) throw new Error(`未找到 URL 含 "${frag}" 的标签页`);
    await target.bringToFront();
    log('info', `  ✓ 切换到标签页：${target.url()}`);
    return target;
  };

  const verifyScreen = async (config) => {
    const v = config.verify || {};
    const containsAny = v.contains_any || splitCsv(config.containsAny);
    const notContainsAny = v.not_contains_any || splitCsv(config.notContainsAny);
    const bodyText = await page.evaluate(() => (document.body ? document.body.innerText : ''));
    const url = page.url();
    const hit = containsAny.filter((t) => bodyText.includes(t) || url.includes(t));
    const bad = notContainsAny.filter((t) => bodyText.includes(t));
    if (containsAny.length === 0 && notContainsAny.length === 0) { log('info', '  断言为空，跳过'); return; }
    if (hit.length === 0) throw new Error(`页面断言失败：未出现任何关键词 [${containsAny.join('、')}]（URL: ${url}）`);
    if (bad.length > 0) throw new Error(`页面断言失败：仍出现 [${bad.join('、')}]（可能未离开登录遮罩）`);
    log('info', `  ✓ 断言通过：命中 [${hit.join('、')}]`);
  };

  const prepareIcordHome = async (config) => {
    const zoom = Number(config.zoom ?? 0.5);
    await page.evaluate((z) => { document.body.style.zoom = String(z); }, zoom);
    const collapseSelectors = ['[class*="collapse"]', '[class*="fold"]', '[title*="折叠"]', '.menu-toggle', '#collapse'];
    for (const sel of collapseSelectors) {
      const el = page.locator(sel).first();
      if (await el.count()) { try { await el.click({ timeout: 1200 }); } catch {} }
    }
    log('info', `  ✓ 缩放至 ${Math.round(zoom * 100)}%，并尝试折叠菜单`);
  };

  const downloadAndStage = async (config) => {
    const ext = String(config.pattern || '').replace('*', '').replace('.', '') || null;
    // 幂等：同一 commandId 已暂存则复用，避免重复点导出
    if (config.reuse !== false) {
      const existing = fs.readdirSync(stagingDir).filter((f) => f.startsWith(commandId + '_'));
      const reuse = existing.find((f) => !ext || f.toLowerCase().endsWith('.' + ext.toLowerCase()));
      if (reuse) {
        log('info', `  已存在暂存文件，复用：${reuse}`);
        return { filePath: path.join(stagingDir, reuse), stagedPath: `staging/${reuse}`, fileName: reuse.slice((commandId + '_').length), reused: true };
      }
    }
    const label = config.text || '';
    const btn = page.getByText(label, { exact: false }).first();
    await btn.waitFor({ state: 'visible', timeout: 10000 });
    const downloadPromise = page.waitForEvent('download', { timeout: Number(config.timeout) || 180000 }).catch(() => null);
    await btn.click().catch(() => {});
    const download = await downloadPromise;
    if (!download) throw new Error(`未捕获到下载事件：请确认「${label}」确实触发浏览器文件下载`);
    const suggested = download.suggestedFilename();
    const finalName = `${commandId}_${suggested}`;
    const dest = path.join(stagingDir, finalName);
    await download.saveAs(dest);
    log('info', `  ✓ 已下载并暂存：${finalName}`);
    return { filePath: dest, stagedPath: `staging/${finalName}`, fileName: suggested };
  };

  // ---- 直连调用（不经浏览器 UI）：登录接口 → 保存 token；导出接口 → token + 参数直接拉取 xlsx ----
  const outthApiLogin = async (config) => {
    const username = (config.username ?? config.text) || '赖金荣';
    const credId = config.credentialId ?? config.credential_id ?? 'FILEVAULT_PASSWORD';
    const password = credentials.resolve(credId);
    const d = await outth.login({ username, password });
    log('info', `  ✓ 直连登录成功：${d.username}（token 已保存到本地，不落日志）`);
    return d;
  };

  const outthApiExport = async (config) => {
    const username = (config.username ?? config.text) || '赖金荣';
    const credId = config.credentialId ?? config.credential_id ?? 'FILEVAULT_PASSWORD';
    const startMonth = config.startMonth || '2026-07-01';
    const endMonth = config.endMonth || '2027-01-31';
    const sheets = (Array.isArray(config.sheets) ? config.sheets : splitCsv(config.sheets || '')).filter(Boolean);
    const formNos = splitCsv(config.formNos ?? config.formNosText ?? '').filter(Boolean);

    const ensureToken = async () => {
      const rec = outth.readToken();
      if (rec && rec.token) return rec.token;
      log('info', '  无可用 token，先直连登录…');
      await outthApiLogin({ username, credId });
      return outth.readToken().token;
    };

    // 幂等：同一 commandId 已暂存则复用，避免重复调导出接口
    if (config.reuse !== false) {
      const existing = fs.readdirSync(stagingDir).filter((f) => f.startsWith(commandId + '_') && f.toLowerCase().endsWith('.xlsx'));
      if (existing.length) {
        const reuse = existing[0];
        log('info', `  已存在直连导出暂存文件，复用：${reuse}`);
        return { filePath: path.join(stagingDir, reuse), stagedPath: `staging/${reuse}`, fileName: reuse.slice((commandId + '_').length), reused: true };
      }
    }

    let token = await ensureToken();
    let result;
    try {
      result = await outth.exportXlsx({ token, startMonth, endMonth, sheets, formNos });
    } catch (e) {
      if (e.status === 401 || e.status === 403) {
        log('info', '  token 已失效/无权限，重新登录后重试一次…');
        await outthApiLogin({ username, credId });
        token = await ensureToken();
        result = await outth.exportXlsx({ token, startMonth, endMonth, sheets, formNos });
      } else {
        throw e;
      }
    }

    const finalName = `${commandId}_${result.filename}`;
    const dest = path.join(stagingDir, finalName);
    fs.writeFileSync(dest, result.buffer);
    log('info', `  ✓ 直连导出完成：${result.filename}（${result.buffer.length} 字节，含 ${sheets.length ? sheets.join('、') : '全部默认'} 工作表）`);
    return { filePath: dest, stagedPath: `staging/${finalName}`, fileName: result.filename };
  };

  try {
    // 直连（API）任务不需要浏览器；只有包含浏览器类步骤时才启动无头 Chromium。
    const needsBrowser = (task.steps || []).some((s) => BROWSER_STEP_TYPES.has(s.type));
    if (needsBrowser) {
      const browser = await getBrowser();
      context = await browser.newContext({ viewport: { width: 1280, height: 800 }, acceptDownloads: true });
      page = await context.newPage();

      // 点击打开新标签时，自动切换到新标签并作为后续操作对象
      context.on('page', async (np) => {
        try { await np.waitForLoadState('domcontentloaded', { timeout: 5000 }); } catch {}
        await np.bringToFront().catch(() => {});
        page = np;
      });
    } else {
      log('info', '  直连任务：跳过浏览器启动（纯 API 调用）', 0);
    }

    for (const step of task.steps || []) {
      stepNo += 1;
      const config = step.config || {};
      log('info', `[${stepNo}/${(task.steps || []).length}] ${stepTitle(step)}`);

      switch (step.type) {
        case 'ensureApp':
          log('info', `  ✓ 浏览器已就绪（${config.name || 'chrome'}）`);
          break;
        case 'openUrl': {
          const url = toFullUrl(config.url);
          await page.goto(url, { waitUntil: 'domcontentloaded', timeout: 30000 });
          log('info', `  ✓ 已打开 ${url}`);
          break;
        }
        case 'click':
          await page.click(config.selector, { timeout: 10000 });
          log('info', `  ✓ 点击 ${config.selector}`);
          break;
        case 'clickText':
          await clickText(config.text);
          log('info', `  ✓ 点击文字「${config.text}」`);
          break;
        case 'input': {
          const text = resolveVars(config.text, vars);
          await page.fill(config.selector, text);
          log('info', `  ✓ 输入 ${config.selector} ← "${text}"`);
          break;
        }
        case 'press': {
          const sel = config.selector || 'body';
          await page.press(sel, config.key);
          log('info', `  ✓ 按下 ${config.key}`);
          break;
        }
        case 'wait': {
          const ms = config.ms != null ? Number(config.ms) : Math.round((Number(config.seconds) || 0) * 1000);
          await page.waitForTimeout(ms || 1000);
          log('info', `  ✓ 等待 ${ms || 1000}ms`);
          break;
        }
        case 'screenshot': {
          const shot = await takeScreenshot(page, runId, screenshotDir, stepNo, config, log);
          const recognized = await captureScreenText(page);
          screenshots.push({ stepIndex: stepNo, name: config.name || '截图', path: shot.rel, recognized });
          log('info', `  ✓ 已采集页面文本/弹窗识别信息`);
          break;
        }
        case 'extract': {
          const text = (await page.textContent(config.selector)) || '';
          const value = text.trim();
          vars[config.saveAs] = value;
          log('info', `  ✓ 提取 ${config.saveAs} = "${value}"`);
          break;
        }
        case 'loginIfNeeded':
          await loginIfNeeded(config);
          break;
        case 'navigateMenu':
          await navigateMenu(config);
          break;
        case 'switchTab':
          page = await switchTab(config);
          break;
        case 'verifyScreen':
          await verifyScreen(config);
          break;
        case 'prepareIcordHome':
          await prepareIcordHome(config);
          break;
        case 'downloadAndStage': {
          const res = await downloadAndStage(config);
          staged.push({ stepIndex: stepNo, name: res.fileName, path: res.stagedPath, absPath: res.filePath, reused: !!res.reused });
          break;
        }
        case 'outthApiLogin':
          await outthApiLogin(config);
          break;
        case 'outthApiExport': {
          const res = await outthApiExport(config);
          staged.push({ stepIndex: stepNo, name: res.fileName, path: res.stagedPath, absPath: res.filePath, reused: !!res.reused });
          break;
        }
        default:
          log('error', `  ✗ 未知步骤类型：${step.type}`);
      }

      // 每步自动截图：非「截图」类步骤执行完后也截一张，便于逐步骤回看与再次执行
      if (task.screenshotEveryStep && step.type !== 'screenshot') {
        try {
          const label = `自动 · ${stepTitle(step)}`;
          const auto = await takeScreenshot(page, runId, screenshotDir, stepNo, { name: label }, log);
          const rec = await captureScreenText(page);
          screenshots.push({ stepIndex: stepNo, name: label, path: auto.rel, recognized: rec });
        } catch (e) {
          log('info', `  (自动截图跳过：${e.message})`);
        }
      }
    }

    log('info', `执行完成，共 ${stepNo} 个步骤`, 0);
    return { ok: true, vars, screenshots, staged };
  } catch (err) {
    log('error', `✗ 执行失败：${err.message}`, 0);
    try {
      const shot = await takeScreenshot(page, runId, screenshotDir, stepNo, { name: '失败现场' }, log);
      const recognized = await captureScreenText(page);
      screenshots.push({ stepIndex: stepNo, name: '失败现场', path: shot.rel, recognized });
    } catch (_) {}
    return { ok: false, error: err.message, screenshots, staged };
  } finally {
    if (context) await context.close().catch(() => {});
  }
}

module.exports = { runTask, stepTitle };