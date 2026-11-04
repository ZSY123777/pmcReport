import fs from 'fs'
import { unzipSync, strFromU8 } from 'fflate'

const buf = fs.readFileSync('D:/new/pmcReport/budget/dist-verify/Y26-quarterly-layout-smoke.pptx')
const e = unzipSync(new Uint8Array(buf))
for (const k of Object.keys(e).filter((x) => /ppt\/slides\/slide\d+\.xml$/.test(x)).sort()) {
  const s = strFromU8(e[k])
  const dup = [...new Set([...s.matchAll(/cNvPr id="(\d+)"/g)].map((m) => m[1]).filter((id, i, a) => a.indexOf(id) !== i))]
  const bad = []
  if (dup.length) bad.push(`dup ${dup.join(',')}`)
  if (s.includes('pie3D')) bad.push('pie3D')
  if (/name="mergedHead"/.test(s)) bad.push('mergedHead')
  console.log(k, bad.join(' | ') || 'ok')
}
// check pie chart xml for valid type
for (const ck of Object.keys(e).filter((x) => x.includes('chart') && x.endsWith('.xml'))) {
  const s = strFromU8(e[ck])
  if (s.includes('pie3DChart') || s.includes('<c:pie3DChart>')) console.log(ck, 'has pie3DChart')
}
