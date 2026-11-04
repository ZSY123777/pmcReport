import fs from 'fs'
import { unzipSync } from 'fflate'

const buf = fs.readFileSync('D:/new/pmcReport/budget/dist-verify/_validate_raw.pptx')
const e = unzipSync(new Uint8Array(buf))
for (const k of Object.keys(e).filter((x) => x.match(/ppt\/slides\/slide\d+\.xml$/))) {
  const s = new TextDecoder().decode(e[k])
  const ids = [...s.matchAll(/cNvPr id="(\d+)"/g)].map((m) => m[1])
  const dup = [...new Set(ids.filter((id, i) => ids.indexOf(id) !== i))]
  if (dup.length) console.log(k, 'DUP', dup.join(','))
  const emptyLn = (s.match(/<a:ln><\/a:ln>/g) || []).length
  const blockArc0 = (s.match(/adj2" fmla="val 0"/g) || []).length
  if (emptyLn || blockArc0) console.log(k, 'emptyLn', emptyLn, 'blockArc adj2=0', blockArc0)
}
