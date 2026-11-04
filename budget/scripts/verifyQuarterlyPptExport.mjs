/**
 * 冒烟：用 mock 数据生成 6 页 PPT，检查 zip 头与体积。
 * 用法：node scripts/verifyQuarterlyPptExport.mjs
 */
import fs from 'fs'
import path from 'path'
import { fileURLToPath } from 'url'
import {
  buildEditableQuarterlyPpt
} from '../src/pages/quarterlyReport/exportQuarterlyPptStructured.js'
import { repairPptxBuffer } from '../src/pages/quarterlyReport/quarterlyPptRepairShapeIds.js'
import {
  feeSlide,
  valueSlide,
  opoSlide,
  rawSlide,
  fgSlide,
  wipSlide
} from '../src/pages/quarterlyReport/mockData.js'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const outDir = path.join(__dirname, '..', 'dist-verify')
const outFile = path.join(outDir, 'Y26-quarterly-layout-smoke.pptx')

const fmt = (v) => {
  if (v == null || v === '') return ''
  const n = Number(v)
  if (Number.isNaN(n)) return String(v)
  return n.toLocaleString('en-US', { maximumFractionDigits: 0 })
}

const publicBase = path.join(__dirname, '..', 'public')
const baseUrl = `file:///${publicBase.replace(/\\/g, '/')}/`

async function main() {
  const pptx = await buildEditableQuarterlyPpt({
    slides: {
      fee: feeSlide,
      value: valueSlide,
      opo: opoSlide,
      raw: rawSlide,
      fg: fgSlide,
      wip: wipSlide
    },
    fmt,
    baseUrl,
    opoNoteLines: ['说明行 A', '说明行 B'],
    valueNoteLines: ['价值说明 1', '价值说明 2'],
    chartImagesByTab: {}
  })
  fs.mkdirSync(outDir, { recursive: true })
  await pptx.writeFile({ fileName: outFile, compression: true })
  const raw = fs.readFileSync(outFile)
  const buf = await repairPptxBuffer(raw)
  fs.writeFileSync(outFile, buf)
  const pk = buf[0] === 0x50 && buf[1] === 0x4b
  if (!pk || buf.length < 8000) {
    console.error('FAIL: invalid pptx', { pk, size: buf.length })
    process.exit(1)
  }
  console.log('OK:', outFile, 'bytes=', buf.length)
}

main().catch((e) => {
  console.error(e)
  process.exit(1)
})
