const fs = require('fs');
const files = process.argv.slice(2);
// files: absolute or asar-internal paths
for (const f of files) {
  let p = f;
  if (!p.startsWith('D:/') && !p.startsWith('D:\\')) p = 'D:/deepseek/resources/app.asar/dsh/' + f;
  console.log('===== ' + f + ' =====');
  try {
    const txt = fs.readFileSync(p, 'utf8');
    console.log(txt.slice(0, 30000));
  } catch (e) {
    console.log('ERROR: ' + e.message);
  }
}