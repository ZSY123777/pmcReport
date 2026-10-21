const express = require('express');
const path = require('path');
const { EventEmitter } = require('events');
const { Collection, genId, DATA_DIR, SCREENSHOT_DIR } = require('./storage');
const { runTask, stepTitle } = require('./runner');
// maaRunner 依赖 Windows-only 原生库（@maaxyz/maa-node → Win32Controller）。
// Linux 上无法加载：改为懒加载，直连 API 业务（out_th_export/direct）在 Linux 可正常启动，
// 只有真正下发 maa 任务时才报「仅支持 Windows」。
let _maaRunner = null;
let _maaRunnerErr = null;
function getMaaRunner() {
  if (!_maaRunner && !_maaRunnerErr) {
    try {
      _maaRunner = require('./maaRunner');
    } catch (e) {
      _maaRunnerErr = e;
    }
  }
  return _maaRunner;
}
function maaStepTitle(s) {
  const m = getMaaRunner();
  if (m) return m.stepTitle(s);
  return s.type || s.id || '';
}
const credentials = require('./credentials');

const PORT = Number(process.env.PORT) || Number(process.env.RPA_MAAS_PORT) || 18082; // 迁移至 report desktop-agent，占 18xxx 执行端口段
const BASE_URL = process.env.BASE_URL || `http://127.0.0.1:${PORT}`;
const FRONTEND_DIR = path.join(__dirname, '..', 'frontend');
const STAGING_DIR = path.join(DATA_DIR, 'staging');

const app = express();
app.use(express.json({ limit: '2mb' }));
app.use(express.static(FRONTEND_DIR));
app.use('/screenshots', express.static(SCREENSHOT_DIR));
app.use('/staging', express.static(STAGING_DIR));
app.get('/demo', (req, res) => res.sendFile(path.join(FRONTEND_DIR, 'demo.html')));

const tasks = new Collection('tasks');
const runs = new Collection('runs');
const bus = new EventEmitter();

// ---- 文件下载（Mock 用）：生成一份真实可打开的 xlsx ----
function crc32(buf) {
  const table = (() => {
    const t = new Uint32Array(256);
    for (let n = 0; n < 256; n++) { let c = n; for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1; t[n] = c; }
    return t;
  })();
  let c = 0xffffffff;
  for (let i = 0; i < buf.length; i++) c = table[(c ^ buf[i]) & 0xff] ^ (c >>> 8);
  return (c ^ 0xffffffff) >>> 0;
}

function escXml(s) { return String(s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;'); }

function makeXlsx(rows) {
  const sheetRows = rows.map((r) => '<row>' + r.map((c) => `<c t="inlineStr"><is><t>${escXml(c)}</t></is></c>`).join('') + '</row>').join('');
  const parts = {
    '[Content_Types].xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>',
    '_rels/.rels': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>',
    'xl/workbook.xml': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="外发泰国台账" sheetId="1" r:id="rId1"/></sheets></workbook>',
    'xl/_rels/workbook.xml.rels': '<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>',
    'xl/worksheets/sheet1.xml': `<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>${sheetRows}</sheetData></worksheet>`,
  };
  return zipStored(parts);
}

function zipStored(entriesObj) {
  const entries = Object.entries(entriesObj).map(([name, data]) => ({ name, data: Buffer.from(data, 'utf8') }));
  const chunks = [];
  const central = [];
  let offset = 0;
  for (const e of entries) {
    const nameBuf = Buffer.from(e.name, 'utf8');
    const crc = crc32(e.data);
    const lh = Buffer.alloc(30);
    lh.writeUInt32LE(0x04034b50, 0);
    lh.writeUInt16LE(20, 4); lh.writeUInt16LE(0x0800, 6); lh.writeUInt16LE(0, 8);
    lh.writeUInt16LE(0, 10); lh.writeUInt16LE(0x21, 12);
    lh.writeUInt32LE(crc, 14); lh.writeUInt32LE(e.data.length, 18); lh.writeUInt32LE(e.data.length, 22);
    lh.writeUInt16LE(nameBuf.length, 26); lh.writeUInt16LE(0, 28);
    chunks.push(lh, nameBuf, e.data);
    const ch = Buffer.alloc(46);
    ch.writeUInt32LE(0x02014b50, 0); ch.writeUInt16LE(20, 4); ch.writeUInt16LE(20, 6);
    ch.writeUInt16LE(0x0800, 8); ch.writeUInt16LE(0, 10); ch.writeUInt16LE(0, 12); ch.writeUInt16LE(0x21, 14);
    ch.writeUInt32LE(crc, 16); ch.writeUInt32LE(e.data.length, 20); ch.writeUInt32LE(e.data.length, 24);
    ch.writeUInt16LE(nameBuf.length, 28); ch.writeUInt16LE(0, 30); ch.writeUInt16LE(0, 32); ch.writeUInt16LE(0, 34);
    ch.writeUInt32LE(0, 36); ch.writeUInt32LE(offset, 42);
    central.push({ ch, nameBuf });
    offset += lh.length + nameBuf.length + e.data.length;
  }
  const centralSize = central.reduce((s, c) => s + c.ch.length + c.nameBuf.length, 0);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0); eocd.writeUInt16LE(0, 4); eocd.writeUInt16LE(0, 6);
  eocd.writeUInt16LE(entries.length, 8); eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(centralSize, 12); eocd.writeUInt32LE(offset, 16); eocd.writeUInt16LE(0, 20);
  for (const c of central) chunks.push(c.ch, c.nameBuf);
  chunks.push(eocd);
  return Buffer.concat(chunks);
}

// ---- 种子：通用示例任务 + 「外发泰国导出」生产任务 ----
if (!tasks.list().some((t) => t.id === 'demo')) {
  tasks.add({
    id: 'demo',
    name: '示例：打开本地站并搜索',
    description: '演示任务：打开内置示例页面 → 输入 → 点击 → 提取 → 截图',
    enabled: true, createdAt: new Date().toISOString(), updatedAt: new Date().toISOString(),
    steps: [
      { id: 'd1', type: 'openUrl', config: { url: '/demo' } },
      { id: 'd2', type: 'input', config: { selector: '#q', text: '你好 RPA' } },
      { id: 'd3', type: 'click', config: { selector: '#btn' } },
      { id: 'd4', type: 'wait', config: { ms: 500 } },
      { id: 'd5', type: 'extract', config: { selector: '#result', saveAs: 'result' } },
      { id: 'd6', type: 'screenshot', config: { name: '搜索结果' } },
    ],
  });
}

const OUT_TH_PORTAL_URL = 'https://portal.innolight.com:50001/';
const OUT_TH_DIRECT_URL = 'http://10.162.122.141/outTH/';
// outTH「管理中心登录」= file-vault 认证(POST /poi-api/file-vault/auth/login)。账号必须带「导出」权限(canExport=true)
// 侧边栏才会出现「扩展 → 导出」。file-vault 的「姓名」是中文名（注册名），不是 jinrong.lai 这种域账号；
// 实测 usernames 列表里注册的是「赖金荣」。需确保该姓名已被授予导出权限。
const OUT_TH_USERNAME = '赖金荣';
// 直连导出接口（不经浏览器）：POST /poi-api/out-th/export-all，header X-Budget-Fv-Auth 带登录 token。
// 抓包确认导出的工作表 key 集合（与前端「扩展→导出」弹窗默认勾选一致）。
const OUT_TH_EXPORT_SHEETS = ['form', 'formClosed', 'material', 'materialClosed', 'blocked', 'customs', 'warehouse'];

// FLUX WMS（材料库存查询，新-PMC）。登录需 用户编号/用户密码 → 进入系统 →（强制登录）→ 选择仓库确认；PMC 路由 C0104_ASN_INVPMC。
const FLUX_URL = 'https://wms.apps.innolight.com:18888/?culture=zh&ssoclient=WMS';
const FLUX_PMC_URL = 'https://wms.apps.innolight.com:18888/wms_workplace#/C0104_ASN_INVPMC';
const FLUX_USERNAME = 'E265P4';
const FLUX_PLANT_CODES = ['1000', '2000', '5000', '5001'];

// ---- 种子：MaaFramework 任务（图像识别版）----
// 说明：以下 maa* 步骤的「文字定位」依赖 backend/templates/ 下的模板（或 OCR 模型）。
// bring-up 阶段先用 maaCaptureTemplate 从真实画面采集模板，之后即可按 text 稳定点击。
const OUT_TH_MAA_STEPS = [
  { id: 'b1', type: 'maaLaunch', config: { url: OUT_TH_PORTAL_URL } },
  { id: 'b2', type: 'maaWait', config: { seconds: 6 } },
  { id: 'b3', type: 'maaScreenshot', config: { name: '门户首页' } },
  { id: 'b4', type: 'maaWaitText', config: { text: 'iCoRD', timeout: 20000 } },
  { id: 'b5', type: 'maaClickText', config: { text: 'iCoRD' } },
  { id: 'b6', type: 'maaWait', config: { seconds: 1 } },
  { id: 'b7', type: 'maaGoto', config: { url: OUT_TH_DIRECT_URL } },
  { id: 'b8', type: 'maaWait', config: { seconds: 2 } },
  { id: 'b9', type: 'maaScreenshot', config: { name: '外发泰国台账页' } },
  { id: 'b10', type: 'maaClickField', config: { text: '姓名' } },
  { id: 'b11', type: 'maaInputText', config: { text: OUT_TH_USERNAME } },
  { id: 'b12', type: 'maaClickField', config: { text: '请输入密码' } },
  { id: 'b13', type: 'maaInputSecret', config: { credentialId: 'OUTTH_PAGE_PASSWORD' } },
  { id: 'b14', type: 'maaClickText', config: { text: '登录' } },
  { id: 'b15', type: 'maaWait', config: { seconds: 1 } },
  { id: 'b16', type: 'maaScreenshot', config: { name: '登录后现场' } },
  { id: 'b18', type: 'maaClickText', config: { text: '导出' } },
  { id: 'b19', type: 'maaWait', config: { seconds: 1 } },
  { id: 'b20', type: 'maaScreenshot', config: { name: '导出弹窗' } },
  { id: 'b21', type: 'maaClickText', config: { text: '开始导出' } },
  { id: 'b22', type: 'maaDownload', config: { pattern: '*.xlsx', timeout: 200000 } },
  { id: 'b23', type: 'maaScreenshot', config: { name: '导出完成记录' } },
];

// FLUX 材料库存导出（MaaFramework 版）。坐标均为窗口客户区 1278×720 实测校准值
// （Chrome --window-size=1600,900 启动；见 memory flux-wms-nav-bringup）。
// 进入方式用「菜单导航」而非直开路由 #/C0104_ASN_INVPMC（用户要求删除直开兜底；直开会停在 FLUX 欢迎页）。
const FLUX_MAA_STEPS = [
  // —— 登录 ——
  { id: 'f1', type: 'maaLaunch', config: { url: FLUX_URL } },
  { id: 'f2', type: 'maaWait', config: { seconds: 6 } },
  { id: 'f3', type: 'maaScreenshot', config: { name: 'FLUX登录页' } },
  { id: 'f4', type: 'maaEnsureLogin', config: { username: FLUX_USERNAME, credentialId: 'WMS_FLUX_PASSWORD', usernameField: '用户编号', passwordField: '用户密码', submitText: '进入系统', attempts: 3 } },
  { id: 'f9', type: 'maaWait', config: { seconds: 2 } },
  { id: 'f10', type: 'maaScreenshot', config: { name: '登录后' } },
  { id: 'f11', type: 'maaClickIfPresent', config: { text: '强制登录' } },
  { id: 'f12', type: 'maaWait', config: { seconds: 3 } },
  { id: 'f13', type: 'maaClickIfPresent', config: { text: '确认' } }, // 选择仓库
  { id: 'f14', type: 'maaWait', config: { seconds: 3 } },
  { id: 'f14a', type: 'maaDismissPwd' }, // 登录后右上角会出现「要保存密码吗？」气泡，关掉
  // —— 菜单导航进入「材料库存查询(新-PMC)」——
  { id: 'f15', type: 'maaClickAt', config: { x: 166, y: 88 }, name: '折叠图标展开菜单' },
  { id: 'f16', type: 'maaWait', config: { seconds: 2 } },
  { id: 'f17', type: 'maaClickText', config: { text: 'PMC操作' } },
  { id: 'f18', type: 'maaWait', config: { seconds: 2 } },
  { id: 'f19', type: 'maaClickText', config: { text: '材料库存查询' } },
  { id: 'f20', type: 'maaWait', config: { seconds: 3 } },
  { id: 'f21', type: 'maaClickIfPresent', config: { text: '取消' } }, // 关闭「当前模块」弹窗（若出现）
  { id: 'f22', type: 'maaWait', config: { seconds: 2 } },
  { id: 'f22a', type: 'maaDismissPwd' }, // 进入查询页后再清一次密码气泡，保证截图干净
  { id: 'f23', type: 'maaScreenshot', config: { name: '材料库存查询页' } },
  // —— 查询条件：当前厂区多选（默认已选 1000，只需补选 2000/5000/5001）——
  { id: 'f24', type: 'maaClickAt', config: { x: 16, y: 157 } }, // 当前厂区字段（默认值1000），点开下拉
  { id: 'f25', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f26', type: 'maaClickAt', config: { x: 40, y: 204 } }, // 勾选 2000
  { id: 'f27', type: 'maaClickAt', config: { x: 40, y: 262 } }, // 勾选 5000
  { id: 'f28', type: 'maaClickAt', config: { x: 40, y: 277 } }, // 勾选 5001
  { id: 'f29', type: 'maaClickAt', config: { x: 116, y: 595 } }, // 查询按钮（OCR读成Q查询，用坐标，避开「查询条件」等文案）
  { id: 'f30', type: 'maaWaitCount', config: { text: '总数', min: 1, timeout: 900000 } }, // 等底栏「总数N>0」，多厂区查询 20s 轮询 / 最长 15 分钟
  { id: 'f31', type: 'maaScreenshot', config: { name: '查询结果' } },
  { id: 'f31a', type: 'maaDismissPwd' }, // 查询完成后若右上角有 Google 密码气泡，关掉再导出
  // —— 导出链路（表头全选 → 导出 → 导出所选数据 → 确认所有页 → 导出配置导出 → 下载 → 文件下载）——
  { id: 'f32', type: 'maaClickAt', config: { x: 163, y: 138 } }, // 表头全选（蓝勾选框；268,118 是删除按钮，禁用）
  { id: 'f33', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f34', type: 'maaClickAt', config: { x: 322, y: 118 } }, // 工具栏导出（固定坐标，OCR会误命中表格假阳性）
  { id: 'f35', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f36', type: 'maaClickText', config: { text: '导出所选数据', exact: true } },
  { id: 'f37', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f38', type: 'maaClickText', config: { text: '确认', exact: true } }, // 精确匹配按钮「确认」，避免误命标题「确认对所有页…」
  { id: 'f39', type: 'maaWait', config: { seconds: 2 } },
  { id: 'f40', type: 'maaClickAt', config: { x: 918, y: 592 } }, // 导出配置弹窗右下角「导出」
  { id: 'f41', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f42', type: 'maaClickText', config: { text: '下载', exact: true } }, // 「导出数据量较大，转为后台下载」确认框的「下载」
  { id: 'f43', type: 'maaWaitText', config: { text: '传输完成', timeout: 240000 } }, // 等右上角后台下载列表里文件状态变「(传输完成)」100%
  { id: 'f44', type: 'maaWait', config: { seconds: 1 } }, // 传输完成后再等 1s，让下载图标（↓）稳定渲染
  { id: 'f45', type: 'maaCdpClickDownload', config: { fallbackX: 1107, fallbackY: 481 } }, // 后台下载列表里点「下载」：合成 el.click() 主触发（同 flux_wms.py），兜底按像素热图校准的下载图标中心
  { id: 'f46', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f46a', type: 'maaClickIfPresent', config: { text: '是', exact: true } }, // 「文件已存在，要替换吗？」→ 是（若出现）
  { id: 'f46b', type: 'maaWait', config: { seconds: 1 } },
  { id: 'f47', type: 'maaDownload', config: { pattern: '*.xlsx,*.zip', timeout: 200000 } },
  { id: 'f48', type: 'maaScreenshot', config: { name: '导出完成' } },
];

const PRESETS = [
  {
    id: 'preset_out_th_export', businessType: 'out_th_export_ui', engine: 'maa',
    name: '外发泰国导出（Agent·图像识别）',
    description: 'MaaFramework（图像识别）驱动可见 Chrome：iPortal → iCoRD → 外发泰国 → 文件库登录 → 导出暂存',
    inputMethod: 'Seize', screenshotEveryStep: true, steps: OUT_TH_MAA_STEPS,
  },
  {
    id: 'preset_wms_flux_material_stock', businessType: 'wms_flux_material_stock', engine: 'maa',
    name: 'FLUX WMS 材料库存导出（Agent）',
    description: 'MaaFramework 驱动可见 Chrome：FLUX 登录 → 菜单进入材料库存查询(新-PMC) → 选厂区查询 → 导出所选 → 下载暂存',
    inputMethod: 'Seize', windowSize: [1600, 900], screenshotEveryStep: true, steps: FLUX_MAA_STEPS,
  },
];

// 幂等：新数据直接 add；老数据（如旧的 Playwright 版 outTH 预设）覆盖为最新预设
for (const p of PRESETS) {
  const now = new Date().toISOString();
  if (!tasks.get(p.id)) {
    tasks.add({ enabled: true, createdAt: now, updatedAt: now, ...p });
  } else {
    tasks.update(p.id, { ...p, updatedAt: now });
  }
}

// 直连导出任务（不经浏览器 UI）：登录接口拿 token → 保存 → token+参数直接调导出接口拉 xlsx。
if (!tasks.list().some((t) => t.id === 'preset_out_th_export_direct')) {
  tasks.add({
    id: 'preset_out_th_export_direct',
    businessType: 'out_th_export_direct',
    name: '外发泰国导出（直连 API）',
    description: '直连调用 file-vault 登录接口换取 token → 用 token + 导出参数调 out-th/export-all 拉取 xlsx（跳过浏览器与 UI 点击）',
    enabled: true, createdAt: new Date().toISOString(), updatedAt: new Date().toISOString(),
    steps: [
      { id: 'c1', type: 'outthApiLogin', config: { username: OUT_TH_USERNAME, credentialId: 'FILEVAULT_PASSWORD' } },
      { id: 'c2', type: 'outthApiExport', config: { username: OUT_TH_USERNAME, credentialId: 'FILEVAULT_PASSWORD', startMonth: '2026-07-01', endMonth: '2027-01-31', sheets: OUT_TH_EXPORT_SHEETS } },
    ],
  });
}

const BUSINESS_TYPES = {
  // 主业务走 MFA 图像识别（与迁移过来的 RPA 预设一致），不用直连 API、也不用 Playwright 脚本
  out_th_export: { title: '外发泰国导出', taskId: 'preset_out_th_export', feishuTitle: '【Agent 外发泰国导出】' },
  out_th_export_direct: { title: '外发泰国导出（直连）', taskId: 'preset_out_th_export_direct', feishuTitle: '【Agent 外发泰国导出·直连】' },
  // UI 图像识别版（保留，供人工在 Windows 交互式会话下校准/演示）
  out_th_export_ui: { title: '外发泰国导出（UI·Maa）', taskId: 'preset_out_th_export', feishuTitle: '【Agent 外发泰国导出·UI】' },
  wms_flux_material_stock: { title: 'FLUX WMS 材料库存导出', taskId: 'preset_wms_flux_material_stock', feishuTitle: '【Agent FLUX 材料库存导出】' },
  // 旧 businessType（server21 版已退役）：重定向到 Maa(MFA) 版 FLUX 材料库存导出
  wms_material_stock: { title: 'WMS 材料库存导出（旧→Maa）', taskId: 'preset_wms_flux_material_stock', feishuTitle: '【Agent WMS 材料库存导出】' },
};

function normalizeSteps(steps) {
  return (steps || []).map((s) => ({ id: s.id || genId('step'), type: s.type || 'wait', name: s.name || '', config: s.config || {} }));
}

// ---- 健康检查 ----
app.get('/api/health', (req, res) => res.json({ ok: true, time: new Date().toISOString() }));

// ---- 任务 CRUD ----
app.get('/api/tasks', (req, res) => res.json(tasks.list()));
app.post('/api/tasks', (req, res) => {
  const body = req.body || {};
  if (!body.name || !body.name.trim()) return res.status(400).json({ error: '任务名称不能为空' });
  const now = new Date().toISOString();
  const task = {
    id: genId('task'), name: body.name.trim(), description: body.description || '',
    enabled: body.enabled !== false, businessType: body.businessType || undefined,
    screenshotEveryStep: !!body.screenshotEveryStep,
    steps: normalizeSteps(body.steps), createdAt: now, updatedAt: now,
  };
  tasks.add(task);
  res.json(task);
});
app.get('/api/tasks/:id', (req, res) => { const t = tasks.get(req.params.id); if (!t) return res.status(404).json({ error: '任务不存在' }); res.json(t); });
app.put('/api/tasks/:id', (req, res) => {
  const t = tasks.get(req.params.id);
  if (!t) return res.status(404).json({ error: '任务不存在' });
  const body = req.body || {};
  const patch = {
    name: body.name ?? t.name, description: body.description ?? t.description,
    enabled: body.enabled ?? t.enabled, businessType: body.businessType ?? t.businessType,
    screenshotEveryStep: body.screenshotEveryStep !== undefined ? !!body.screenshotEveryStep : t.screenshotEveryStep,
    steps: body.steps ? normalizeSteps(body.steps) : t.steps, updatedAt: new Date().toISOString(),
  };
  res.json(tasks.update(req.params.id, patch));
});
app.delete('/api/tasks/:id', (req, res) => { if (!tasks.remove(req.params.id)) return res.status(404).json({ error: '任务不存在' }); res.json({ ok: true }); });

// ---- 执行任务 ----
function startRun(task, meta = {}) {
  const run = {
    id: genId('run'), taskId: task.id, taskName: task.name,
    commandId: meta.commandId || null, businessType: meta.businessType || task.businessType || null,
    status: 'running', startedAt: new Date().toISOString(), finishedAt: null,
    logs: [], screenshots: [], staged: [], error: null, vars: {},
    steps: (task.steps || []).map((s, i) => ({ index: i + 1, id: s.id, type: s.type, title: (task.engine === 'maa' ? maaStepTitle(s) : stepTitle(s)), config: s.config })),
  };
  runs.add(run);
  const persist = () => runs.save();
  const onLog = (entry) => { run.logs.push(entry); bus.emit('log:' + run.id, entry); persist(); };
  const onShot = (shots, traceDir) => {
    run.screenshots = shots || [];
    if (traceDir) run.traceDir = traceDir;
    persist();
  };

  let runner = runTask;
  if (task.engine === 'maa') {
    const m = getMaaRunner();
    if (!m) {
      const reason = (_maaRunnerErr && _maaRunnerErr.message) || 'MaaFramework 未加载';
      return Promise.resolve().then(() => {
        run.status = 'failed';
        run.error = 'MFA 引擎未加载：' + reason;
        run.finishedAt = new Date().toISOString();
        persist(); bus.emit('done:' + run.id, run);
        return run;
      });
    }
    runner = m.runTask;
  }
  runner(task, run.id, onLog, { dataDir: DATA_DIR, baseUrl: BASE_URL, commandId: run.commandId, onShot })
    .then((result) => {
      run.status = result.ok ? 'success' : 'failed';
      run.error = result.error || null;
      run.vars = result.vars || {};
      run.screenshots = result.screenshots || [];
      run.traceDir = result.traceDir || run.traceDir || null;
      run.staged = result.staged || [];
      run.finishedAt = new Date().toISOString();
      persist(); bus.emit('done:' + run.id, run);
    })
    .catch((err) => {
      run.status = 'failed'; run.error = err.message; run.finishedAt = new Date().toISOString();
      persist(); bus.emit('done:' + run.id, run);
    });
  return run;
}
app.post('/api/tasks/:id/run', (req, res) => {
  const t = tasks.get(req.params.id);
  if (!t) return res.status(404).json({ error: '任务不存在' });
  if (!t.steps || t.steps.length === 0) return res.status(400).json({ error: '任务没有步骤' });
  const meta = { commandId: (req.body && (req.body.commandId || req.query.commandId)) || null, businessType: (req.body && req.body.businessType) || null };
  res.json(startRun(t, meta));
});

// ---- 运行记录 ----
app.get('/api/runs', (req, res) => { const limit = Number(req.query.limit) || 50; res.json(runs.list().slice(0, limit)); });
app.get('/api/runs/:id', (req, res) => { const r = runs.get(req.params.id); if (!r) return res.status(404).json({ error: '执行记录不存在' }); res.json(r); });
app.get('/api/runs/:id/stream', (req, res) => {
  const { id } = req.params;
  const run = runs.get(id);
  if (!run) return res.status(404).end();
  res.writeHead(200, { 'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache', Connection: 'keep-alive' });
  const send = (event, data) => res.write(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`);
  if (run.status !== 'running') { send('done', run); return res.end(); }
  const onLog = (entry) => send('log', entry);
  const onDone = (r) => { send('done', r); cleanup(); res.end(); };
  const cleanup = () => { bus.off('log:' + id, onLog); bus.off('done:' + id, onDone); };
  bus.on('log:' + id, onLog); bus.on('done:' + id, onDone);
  req.on('close', cleanup);
});

// ---- 指令下发（模拟 poi-service 契约）/ 查询 ----
function dispatchCommand(businessType, commandId) {
  const bt = BUSINESS_TYPES[businessType];
  if (!bt) throw new Error('未知业务类型：' + businessType);
  const task = tasks.get(bt.taskId);
  if (!task) throw new Error('未找到业务对应任务：' + bt.taskId);
  const existing = runs.list().find((r) => r.commandId === commandId && r.status === 'success');
  if (existing) return { ...existing, reused: true };
  return startRun(task, { commandId, businessType });
}
const dispatch = (req, res) => {
  try {
    const businessType = req.query.businessType || (req.body && req.body.businessType);
    const commandId = req.query.commandId || (req.body && req.body.commandId) || genId('cmd');
    res.json(dispatchCommand(businessType, commandId));
  } catch (e) { res.status(400).json({ error: e.message }); }
};
app.get('/api/agent/commands/dispatch', dispatch);
app.post('/api/agent/commands/dispatch', dispatch);
app.get('/api/agent/commands/:commandId', (req, res) => {
  const rs = runs.list().filter((r) => r.commandId === req.params.commandId);
  if (!rs.length) return res.status(404).json({ error: '无该指令记录' });
  res.json(rs[0]);
});

// ---- 凭据 ----
app.get('/api/credentials', (req, res) => {
  const used = new Set(['IPORTAL_PASSWORD', 'FILEVAULT_PASSWORD', 'WMS_FLUX_PASSWORD']);
  tasks.list().forEach((t) => (t.steps || []).forEach((s) => {
    if (s.config && s.config.credentialId && ['loginIfNeeded', 'outthApiLogin', 'outthApiExport', 'maaInputSecret'].includes(s.type)) used.add(s.config.credentialId);
  }));
  res.json({ ids: credentials.listKnown([...used]) });
});
app.put('/api/credentials/:id', (req, res) => {
  const secret = (req.body || {}).secret;
  if (!secret) return res.status(400).json({ error: 'secret 不能为空' });
  credentials.set(req.params.id, secret);
  res.json({ ok: true, id: req.params.id, configured: true });
});

// ---- 暂存文件列表 ----
app.get('/api/staging', (req, res) => {
  const fs = require('fs');
  let files = [];
  try {
    files = fs.readdirSync(STAGING_DIR).map((name) => {
      const st = fs.statSync(path.join(STAGING_DIR, name));
      return { name, path: 'staging/' + name, size: st.size, mtime: st.mtime.toISOString() };
    });
  } catch {}
  res.json(files.sort((a, b) => (a.mtime < b.mtime ? 1 : -1)));
});

// ---- 统计 ----
app.get('/api/stats', (req, res) => {
  const all = runs.list();
  const success = all.filter((r) => r.status === 'success').length;
  const failed = all.filter((r) => r.status === 'failed').length;
  const running = all.filter((r) => r.status === 'running').length;
  res.json({ tasks: tasks.list().length, runs: all.length, success, failed, running, businessTypes: Object.keys(BUSINESS_TYPES), successRate: all.length ? Math.round((success / all.length) * 100) : 0 });
});

// ---- Mock：导出 xlsx ----
app.get('/mock-outth/export.xlsx', (req, res) => {
  const buf = makeXlsx([
    ['行号', '物料编码', '物料名称', '数量', '目的工厂'],
    ['1', 'MAT-001', '光模块', '1000', '泰国'],
    ['2', 'MAT-002', '连接器', '2500', '泰国'],
  ]);
  res.setHeader('Content-Type', 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet');
  res.setHeader('Content-Disposition', "attachment; filename*=UTF-8''" + encodeURIComponent('外发泰国台账导出.xlsx'));
  res.send(buf);
});

app.listen(PORT, () => {
  console.log('╭──────────────────────────────────────────────────╮');
  console.log('│  ⚡ RPA Studio 已启动（产品级）                   │');
  console.log(`│  🌐 管理台    http://localhost:${PORT}             │`);
  console.log(`│  🧪 Mock 站点  http://localhost:${PORT}/mock-outth/  │`);
  console.log(`│  🧾 指令下发  /api/agent/commands/dispatch         │`);
  console.log(`│  📁 数据目录  ${DATA_DIR}                          │`);
  console.log('╰──────────────────────────────────────────────────╯');
});