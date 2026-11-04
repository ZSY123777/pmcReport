import fs from 'fs'
import { unzipSync, strFromU8 } from 'fflate'

const buf = fs.readFileSync('D:/new/pmcReport/budget/dist-verify/user-plain.bin')
const e = unzipSync(new Uint8Array(buf))
const bad = []
for (const [k, v] of Object.entries(e)) {
  if (!k.endsWith('.xml') && !k.endsWith('.rels')) continue
  const s = strFromU8(v)
  const checks = [
    [/val=""/g, 'empty val'],
    [/<a:ln><\/a:ln>/g, 'empty ln'],
    [/fmla="val 21600000"/g, 'adj 360 exact'],
    [/&(?!amp;|lt;|gt;|quot;|apos;|#)/g, 'raw amp'],
    [/c:pt idx=""/g, 'empty pt'],
  ]
  for (const [re, name] of checks) {
    const n = (s.match(re) || []).length
    if (n) bad.push(`${k} ${name} ${n}`)
  }
}
console.log(bad.join('\n') || 'no pattern hits')
console.log('charts', Object.keys(e).filter((k) => k.includes('/charts/chart')).length)
