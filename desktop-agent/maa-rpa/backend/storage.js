// 本地 JSON 文件存储，替代数据库
const fs = require('fs');
const path = require('path');

const DATA_DIR = path.join(__dirname, 'data');
const SCREENSHOT_DIR = path.join(DATA_DIR, 'screenshots');

function ensureDir(dir) {
  if (!fs.existsSync(dir)) fs.mkdirSync(dir, { recursive: true });
}

function readJson(file, fallback = []) {
  try {
    return JSON.parse(fs.readFileSync(file, 'utf8'));
  } catch (e) {
    return fallback;
  }
}

// 原子写入，避免写一半数据损坏
function writeJson(file, data) {
  ensureDir(path.dirname(file));
  const tmp = file + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify(data, null, 2), 'utf8');
  fs.renameSync(tmp, file);
}

let seq = 0;
function genId(prefix = 'id') {
  seq += 1;
  return `${prefix}_${Date.now().toString(36)}_${seq}_${Math.random().toString(36).slice(2, 6)}`;
}

class Collection {
  constructor(name) {
    this.file = path.join(DATA_DIR, name + '.json');
    ensureDir(DATA_DIR);
    this.items = readJson(this.file, []);
  }

  save() {
    writeJson(this.file, this.items);
  }

  list() {
    return this.items;
  }

  get(id) {
    return this.items.find((x) => x.id === id) || null;
  }

  add(item) {
    this.items.unshift(item);
    this.save();
    return item;
  }

  update(id, patch) {
    const item = this.get(id);
    if (!item) return null;
    Object.assign(item, patch);
    this.save();
    return item;
  }

  remove(id) {
    const i = this.items.findIndex((x) => x.id === id);
    if (i < 0) return false;
    this.items.splice(i, 1);
    this.save();
    return true;
  }
}

module.exports = { Collection, genId, DATA_DIR, SCREENSHOT_DIR, ensureDir };