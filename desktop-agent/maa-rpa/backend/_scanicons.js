const fs = require('fs');
const { decodePng } = require('./maaEngine');
const img = decodePng(fs.readFileSync(process.argv[2]));
// 扫 row 波段 (下载面板行 y~465..495)，x 从 1060 到 1140，找暗色 icon 像素簇。
let cols = new Array(img.width).fill(0);
const Y0=463, Y1=496, X0=1060, X1=1140;
for (let y=Y0;y<=Y1;y++) for (let x=X0;x<=X1;x++){
  const o=(y*img.width+x)*img.bpp;
  const r=img.pixels[o], g=img.pixels[o+1], b=img.pixels[o+2];
  const lum=(r+g+b)/3;
  if (lum < 150) cols[x]++; // 暗像素（icon 字形 / 文字）
}
// 打印 x 的暗像素柱状图（按簇）
let out='';
for (let x=X0;x<=X1;x++){ out += (cols[x]>0 ? String(cols[x]) : (x%10===0?'|':'.')); }
console.log('column dark-pixel counts (x '+X0+'..'+X1+'):');
console.log(out);
// 找簇
let clusters=[], s=-1;
for (let x=X0;x<=X1;x++){
  if (cols[x]>2 && s<0) s=x;
  if ((cols[x]<=2 || x===X1) && s>=0){ clusters.push([s, x-1]); s=-1; }
}
console.log('clusters (dark >2):', JSON.stringify(clusters));
