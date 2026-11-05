/** 从 sqlcmd 导出文件中提取 menu_config JSON → UTF-8 */
const fs = require('fs')
const inPath = process.argv[2]
const outPath = process.argv[3]
if (!inPath || !outPath) {
  console.error('usage: node _export_parse_menu_json.js <sqlcmd-out> <out.json>')
  process.exit(1)
}
const buf = fs.readFileSync(inPath)
let s
if (buf[0] === 0xff && buf[1] === 0xfe) s = buf.toString('utf16le')
else if (buf[0] === 0xef && buf[1] === 0xbb && buf[2] === 0xbf) s = buf.toString('utf8')
else {
  s = buf.toString('utf8')
  if (!s.includes('{')) s = buf.toString('utf16le')
}
const i = s.indexOf('{')
const j = s.lastIndexOf('}')
if (i < 0 || j < 0) {
  console.error('no json found, head=', JSON.stringify(s.slice(0, 120)))
  process.exit(1)
}
const json = s.slice(i, j + 1)
const cfg = JSON.parse(json)
fs.writeFileSync(outPath, JSON.stringify(cfg), 'utf8')
fs.writeFileSync(outPath.replace(/\.json$/, '.pretty.json'), JSON.stringify(cfg, null, 2), 'utf8')
console.log(cfg.groups.map((g) => `${g.id}:${g.title}`).join(' | '))
console.log('has_mp', json.includes('mpBasicData'), 'chars', json.length)
