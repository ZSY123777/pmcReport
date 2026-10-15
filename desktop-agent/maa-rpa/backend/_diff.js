const fs = require('fs');
const { decodePng } = require('./maaEngine');
const a = decodePng(fs.readFileSync(process.argv[2]));
const b = decodePng(fs.readFileSync(process.argv[3]));
let minX=1e9,minY=1e9,maxX=-1,maxY=-1,n=0;
for (let y=0;y<a.height;y++) for (let x=0;x<a.width;x++){
  const o=(y*a.width+x)*a.bpp;
  const dr=Math.abs(a.pixels[o]-b.pixels[o]), dg=Math.abs(a.pixels[o+1]-b.pixels[o+1]), db=Math.abs(a.pixels[o+2]-b.pixels[o+2]);
  if (dr+dg+db > 30){ n++; if(x<minX)minX=x; if(y<minY)minY=y; if(x>maxX)maxX=x; if(y>maxY)maxY=y; }
}
console.log(`diff bbox=(${minX},${minY})-(${maxX},${maxY}) count=${n} (img ${a.width}x${a.height})`);
