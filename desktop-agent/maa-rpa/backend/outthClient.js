// outTH 直连调用客户端（不经过浏览器 UI）。
//
// 从网络抓包确认的接口契约：
//   登录  POST  /poi-api/file-vault/auth/login
//         body  {"username":"<中文注册名>","password":"<密码>"}
//         resp  {"code":200,"data":{"token":"...","username":"...","isManager":false,...}}
//   导出  POST  /poi-api/out-th/export-all
//         header X-Budget-Fv-Auth: <token>   +  Content-Type: application/json
//         body  {"startMonth":"YYYY-MM-DD","endMonth":"YYYY-MM-DD","sheets":[...],"formNos":[...]}
//         resp  xlsx 二进制（content-disposition 带文件名）
//   token 每次登录返回，并以 X-Budget-Fv-Auth 请求头携带；前端落在 localStorage 的
//         budget-fv-auth-token 键，这里等价地落到本地文件，供后续复用。
//
// 安全：任何函数都不打印明文密码或 token；token 只写本地文件、不返回给调用方。
const fs = require('fs');
const path = require('path');
const { DATA_DIR } = require('./storage');

const OUT_TH_BASE = 'http://10.162.122.141';
const LOGIN_URL = `${OUT_TH_BASE}/poi-api/file-vault/auth/login`;
const EXPORT_URL = `${OUT_TH_BASE}/poi-api/out-th/export-all`;
const TOKEN_FILE = path.join(DATA_DIR, 'out_th_token.json');

const AUTH_HEADER = 'X-Budget-Fv-Auth';

// 与前端导出弹窗默认勾选的工作表保持一致（key → 中文标签）。
const DEFAULT_SHEETS = ['form', 'formClosed', 'material', 'materialClosed', 'blocked', 'customs', 'warehouse'];

function readToken() {
  try {
    const t = JSON.parse(fs.readFileSync(TOKEN_FILE, 'utf8'));
    return t && t.token ? t : null;
  } catch {
    return null;
  }
}

function writeToken(rec) {
  fs.mkdirSync(path.dirname(TOKEN_FILE), { recursive: true });
  const tmp = TOKEN_FILE + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify(rec, null, 2), 'utf8');
  fs.renameSync(tmp, TOKEN_FILE);
}

// 登录：直接传登录参数换取 token，并落盘保存（后续复用）。
// 返回 { username, token, isManager } —— 但调用方不应打印 token。
async function login({ username, password }) {
  const res = await fetch(LOGIN_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  let json = null;
  try { json = await res.json(); } catch {}
  if (!res.ok || !json || json.code !== 200 || !json.data || !json.data.token) {
    const msg = (json && (json.message || json.msg)) || `HTTP ${res.status}`;
    throw new Error('登录失败：' + msg);
  }
  writeToken({
    token: json.data.token,
    username: json.data.username,
    isManager: !!json.data.isManager,
    savedAt: new Date().toISOString(),
  });
  return { username: json.data.username, token: json.data.token, isManager: !!json.data.isManager };
}

function parseFilename(contentDisposition, fallback) {
  if (!contentDisposition) return fallback;
  const m =
    contentDisposition.match(/filename\*?=(?:UTF-8'')?["']?([^"';]+)["']?/i) ||
    contentDisposition.match(/filename=["']?([^"';]+)["']?/i);
  if (m && m[1]) {
    try { return decodeURIComponent(String(m[1]).trim()) || fallback; } catch { return fallback; }
  }
  return fallback;
}

// 用 token + 导出参数直接调用导出接口，返回 xlsx 二进制与文件名。
// 401 时抛出带 status 的错误，由调用方决定重新登录后重试。
async function exportXlsx({ token, startMonth, endMonth, sheets, formNos }) {
  const body = {
    startMonth: startMonth || '2026-07-01',
    endMonth: endMonth || '2027-01-31',
    sheets: Array.isArray(sheets) && sheets.length ? sheets : DEFAULT_SHEETS,
    formNos: Array.isArray(formNos) ? formNos : [],
  };
  const res = await fetch(EXPORT_URL, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', [AUTH_HEADER]: token },
    body: JSON.stringify(body),
  });
  if (res.status === 401 || res.status === 403) {
    const err = new Error('导出未授权（token 失效/无导出权限），HTTP ' + res.status);
    err.status = res.status;
    throw err;
  }
  if (!res.ok) {
    let msg = 'HTTP ' + res.status;
    try {
      const j = await res.clone().json();
      msg = j.message || j.msg || msg;
    } catch {}
    throw new Error('导出接口失败：' + msg);
  }
  const buffer = Buffer.from(await res.arrayBuffer());
  const filename = parseFilename(res.headers.get('content-disposition'), `OutTH_export_${Date.now()}.xlsx`);
  return { buffer, filename };
}

module.exports = { login, exportXlsx, readToken, writeToken, DEFAULT_SHEETS, OUT_TH_BASE };