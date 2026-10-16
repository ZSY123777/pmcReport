const fs = require('fs');
const { pngInfo, decodePng, encodePng } = require('./maaEngine');
const [src, out, x, y, w, h, scale] = process.argv.slice(2);
const buf = fs.readFileSync(src);
const img = decodePng(buf);
const X = Math.max(0, +x), Y = Math.max(0, +y), W = +w, H = +h, S = +(scale || 2);
const cw = Math.max(1, Math.min(W, img.width - X)), ch = Math.max(1, Math.min(H, img.height - Y));
const outPix = Buffer.alloc(cw * S * ch * S * 4);
for (let oy = 0; oy < ch * S; oy++) for (let ox = 0; ox < cw * S; ox++) {
  const sx = X + (ox / S | 0), sy = Y + (oy / S | 0);
  const srcO = (sy * img.width + sx) * img.bpp;
  const dstO = (oy * cw * S + ox) * 4;
  outPix[dstO] = img.pixels[srcO]; outPix[dstO+1] = img.pixels[srcO+1]; outPix[dstO+2] = img.pixels[srcO+2]; outPix[dstO+3] = img.bpp >= 4 ? img.pixels[srcO+3] : 255;
}
fs.writeFileSync(out, encodePng(cw * S, ch * S, outPix));
console.log(`cropped ${cw}x${ch} @${X},${Y} x${S} -> ${out}`);
