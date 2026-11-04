import fs from 'fs'
import path from 'path'
import { execSync } from 'child_process'
import { fileURLToPath } from 'url'

const __dirname = path.dirname(fileURLToPath(import.meta.url))
const pptx = process.argv[2] || path.join(__dirname, '../dist-verify/Y26-quarterly-layout-smoke.pptx')
const tmp = path.join(__dirname, '../dist-verify/_id_check')
fs.rmSync(tmp, { recursive: true, force: true })
fs.mkdirSync(tmp, { recursive: true })
const zipCopy = pptx.replace(/\.pptx$/i, '.zip')
fs.copyFileSync(pptx, zipCopy)
execSync(
  `powershell -NoProfile -Command "Expand-Archive -Path '${zipCopy.replace(/'/g, "''")}' -DestinationPath '${tmp.replace(/'/g, "''")}' -Force"`,
  { stdio: 'inherit' }
)
const slidesDir = path.join(tmp, 'ppt', 'slides')
let bad = false
for (const f of fs.readdirSync(slidesDir).filter((n) => n.endsWith('.xml'))) {
  const s = fs.readFileSync(path.join(slidesDir, f), 'utf8')
  const ids = [...s.matchAll(/cNvPr id="(\d+)"/g)].map((m) => m[1])
  const seen = new Set()
  const dup = new Set()
  for (const id of ids) {
    if (seen.has(id)) dup.add(id)
    seen.add(id)
  }
  if (dup.size) {
    bad = true
    console.log(f, 'duplicate cNvPr id:', [...dup].join(', '))
  }
  if (/<a:t[^>]*>[^<]*<\/a:r>/.test(s) || s.includes('</a:t></a:r>') === false) {
    // rough malformed run check
  }
}
if (!bad) console.log('No duplicate cNvPr ids found.')
process.exit(bad ? 1 : 0)
