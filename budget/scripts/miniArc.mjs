import PptxGenJS from 'pptxgenjs'
import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'

const out = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'dist-verify')
const pptx = new (PptxGenJS.default || PptxGenJS)()
pptx.layout = 'LAYOUT_WIDE'
const s = pptx.addSlide()
s.addText('hello', { x: 1, y: 1, w: 3, h: 0.5, fontSize: 18 })
s.addShape(pptx.ShapeType.blockArc, {
  x: 1, y: 2, w: 2, h: 1,
  angleRange: [180, 359],
  arcThicknessRatio: 0.28,
  fill: { color: '216BA5' }
})
await pptx.writeFile({ fileName: path.join(out, 'mini-arc.pptx') })
console.log('wrote mini-arc')
