const fs = require('fs');
const path = require('path');
const root = process.argv[2] || 'D:/deepseek/resources/app.asar/dsh';
const depth = parseInt(process.argv[3] || '1', 10);
const maxEntries = 500;

function walk(dir, d, out) {
  if (d > depth || out.count >= maxEntries) return;
  let entries;
  try {
    entries = fs.readdirSync(dir, { withFileTypes: true });
  } catch (e) {
    return;
  }
  for (const en of entries) {
    if (out.count >= maxEntries) break;
    const full = path.join(dir, en.name).replace(/\\/g, '/');
    out.count++;
    if (en.isDirectory()) {
      out.lines.push('D ' + full);
      walk(full, d + 1, out);
    } else {
      out.lines.push('F ' + full);
    }
  }
}

const out = { lines: [], count: 0 };
walk(root, 0, out);
console.log('root=' + root);
console.log(out.lines.slice(0, 400).join('\n'));
if (out.count > 400) console.log('...(truncated, total listed ' + out.count + ')');