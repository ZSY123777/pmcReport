const fs = require('fs');
const file = process.argv[2];
const pattern = process.argv[3];
const txt = fs.readFileSync(file, 'utf8');
const re = new RegExp(pattern, 'g');
let m, idx = 0;
while ((m = re.exec(txt)) && idx < 20) {
  const start = Math.max(0, m.index - 400);
  const end = Math.min(txt.length, m.index + 900);
  console.log('\n===== match ' + (++idx) + ' at ' + m.index + ' =====\n' + txt.slice(start, end));
}