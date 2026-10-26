const fs = require('fs');
const txt = fs.readFileSync('D:/deepseek/resources/app.asar/dsh/node_modules/@deepseek-ai/dsh-client-connection/lib/index.js', 'utf8');
const start = txt.indexOf('function decodeCookie');
console.log(txt.slice(start - 500, start + 5200));