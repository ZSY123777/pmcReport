import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'
import { unzipSync } from 'fflate'
import {
  buildEditableQuarterlyPpt
} from '../src/pages/quarterlyReport/exportQuarterlyPptStructured.js'
import {
  feeSlide,
  valueSlide,
  opoSlide,
  rawSlide,
  fgSlide,
  wipSlide
} from '../src/pages/quarterlyReport/mockData.js'
import { repairPptxBuffer } from '../src/pages/quarterlyReport/quarterlyPptRepairShapeIds.js'

const outDir = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'dist-verify')
const fmt = (v) => Number(v).toLocaleString('en-US', { maximumFractionDigits: 0 })
const publicBase = path.join(outDir, '..', 'public')
const baseUrl = `file:///${publicBase.replace(/\\/g, '/')}/`

const pptx = await buildEditableQuarterlyPpt({
  slides: { fee: feeSlide, value: valueSlide, opo: opoSlide, raw: rawSlide, fg: fgSlide, wip: wipSlide },
  fmt,
  baseUrl,
  opoNoteLines: ['A'],
  valueNoteLines: ['B']
})
const rawPath = path.join(outDir, '_validate_raw.pptx')
await pptx.writeFile({ fileName: rawPath, compression: true })
const fixed = await repairPptxBuffer(fs.readFileSync(rawPath))
fs.writeFileSync(path.join(outDir, '_validate_fixed.pptx'), fixed)

function audit(label, buf) {
  const e = unzipSync(new Uint8Array(buf))
  let issues = 0
  for (const k of Object.keys(e).filter((x) => x.match(/ppt\/slides\/slide\d+\.xml$/))) {
    const s = new TextDecoder().decode(e[k])
    const dup = [...new Set([...s.matchAll(/cNvPr id="(\d+)"/g)].map((m) => m[1]).filter((id, i, a) => a.indexOf(id) !== i))]
    const emptyLn = (s.match(/<a:ln><\/a:ln>/g) || []).length
    const adj0 = (s.match(/adj2" fmla="val 0"/g) || []).length
    if (dup.length || emptyLn || adj0) {
      console.log(label, k, { dup: dup.join(','), emptyLn, adj2zero: adj0 })
      issues += dup.length + emptyLn + adj0
    }
  }
  if (!issues) console.log(label, 'OK all slides')
  return issues
}

const a = audit('raw', fs.readFileSync(rawPath))
const b = audit('fixed', fixed)
process.exit(a + b > 0 ? 1 : 0)
