const fs = require('fs');
const path = require('path');
const root = 'D:/deepseek/resources/app.asar/dsh/node_modules/@deepseek-ai';
const names = fs.readdirSync(root).sort();
const filter = process.argv[2] ? new RegExp(process.argv[2], 'i') : null;
for (const n of names) {
  if (filter && !filter.test(n)) continue;
  console.log(n);
}
console.error('\ntotal packages: ' + names.length);