import fs from 'fs'
import path from 'path'

const dir = process.argv[2] || 'D:/new/pmcReport/budget/dist-verify/_id_check/ppt/slides'
let bad = false
for (const f of fs.readdirSync(dir).filter((n) => n.endsWith('.xml'))) {
  const s = fs.readFileSync(path.join(dir, f), 'utf8')
  const re = /cNvPr id="(\d+)"/g
  const ids = []
  let m
  while ((m = re.exec(s))) ids.push(m[1])
  const dup = [...new Set(ids.filter((id, i) => ids.indexOf(id) !== i))]
  if (dup.length) {
    bad = true
    console.log(f, 'duplicate cNvPr id:', dup.join(', '))
  }
}
if (!bad) console.log('No duplicate cNvPr ids.')
process.exit(bad ? 1 : 0)
