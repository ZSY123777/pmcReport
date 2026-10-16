const fs = require('fs');
const { decodePng } = require('./maaEngine');
const img = decodePng(fs.readFileSync(process.argv[2]));
const Y0=466, Y1=492, X0=1058, X1=1144;
// 打印暗像素 ASCII 图（每像素一格，「#」=暗,「.」=亮）
let lines=[];
for (let y=Y0;y<=Y1;y++){
  let line='';
  for (let x=X0;x<=X1;x++){
    const o=(y*img.width+x)*img.bpp;
    const r=img.pixels[o], g=img.pixels[o+1], b=img.pixels[o+2];
    const lum=(r+g+b)/3;
    line += lum<110?'#':(lum<170?'+':' ');
  }
  lines.push(String(y).padStart(3)+' '+line);
}
console.log('x axis (each char = 1px):');
let axis='    ';
for (let x=X0;x<=X1;x++) axis += (x%5===0 ? (x%10===0?'0':':') : ' ');
// 用列标识
console.log(axis);
for (const l of lines) console.log(l);
console.log('    x: '+X0+' .. '+X1);
