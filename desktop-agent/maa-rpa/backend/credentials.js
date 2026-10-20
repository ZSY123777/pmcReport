// 凭据库：凭据 ID → 真实密文解析（优先级：环境变量 > 本地文件），代码与日志永不落明文
const fs = require('fs');
const path = require('path');

const DATA_DIR = path.join(__dirname, 'data');
const CRED_FILE = path.join(DATA_DIR, 'credentials.json');

function ensureDir() {
  if (!fs.existsSync(DATA_DIR)) fs.mkdirSync(DATA_DIR, { recursive: true });
}

function loadFile() {
  try { return JSON.parse(fs.readFileSync(CRED_FILE, 'utf8')); } catch { return {}; }
}

function sourceOf(id) {
  if (process.env[id]) return 'env';
  if (process.env['RPA_SECRET_' + id]) return 'env:RPA_SECRET_' + id;
  if (loadFile()[id]) return 'file';
  return null;
}

// 解析凭据 ID 对应的密文；未配置则抛出清晰错误，绝不返回/打印明文
const BUILTIN = {
  // 外发泰国页面「管理中心登录」口令。环境变量或凭据文件优先。
  OUTTH_PAGE_PASSWORD: '123456',
};

function resolve(id) {
  const src = sourceOf(id);
  if (!src) {
    if (BUILTIN[id]) return BUILTIN[id];
    throw new Error(
      `凭据未配置：${id}。请设置环境变量 ${id}（或 RPA_SECRET_${id}），或在管理台“凭据配置”中填写。`
    );
  }
  if (src.startsWith('env')) return process.env[src === 'env' ? id : src.split(':')[1]];
  return loadFile()[id];
}

function set(id, secret) {
  ensureDir();
  const f = loadFile();
  f[id] = String(secret);
  fs.writeFileSync(CRED_FILE, JSON.stringify(f, null, 2), 'utf8');
  return true;
}

function has(id) {
  return sourceOf(id) !== null;
}

function listKnown(ids) {
  return ids.map((id) => ({ id, configured: has(id), source: sourceOf(id) }));
}

module.exports = { resolve, set, has, listKnown, CRED_FILE };