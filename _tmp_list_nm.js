const fs = require('fs');
const root = 'D:/deepseek/resources/app.asar/dsh/node_modules';
const names = fs.readdirSync(root).sort();
const re = process.argv[2] ? new RegExp(process.argv[2], 'i') : null;
const m = [];
for (const n of names) if (!re || re.test(n)) m.push(n);
console.log(m.join('\n'));
console.error('matched: ' + m.length + ' of ' + names.length);