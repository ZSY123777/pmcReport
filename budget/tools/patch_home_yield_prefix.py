# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

new_prefix = """function yieldPrefixes(row) {
  const out = []
  const projectName = String(row?.ProjectName || '').trim()
  const joinB = String(row?.JoinColB || '').trim()
  if (projectName) out.push(`B:${projectName}|`)
  if (joinB && joinB !== projectName) out.push(`B:${joinB}|`)
  const factory = String(row?.BatchQty ?? '').trim()
  out.push(`F:${row?.ProjectName}|${row?.ProjectCode}|${factory}|`)
  out.push(`L:${row?.ProjectName}|${row?.ProjectCode}|${row?.ProcessStage}|`)
  return out
}"""

start = text.find("function yieldPrefixes(row)")
if start >= 0:
    end = text.find("\nfunction yieldAtRow", start)
    if end > start:
        text = text[:start] + new_prefix + "\n\n" + text[end + 1 :]
        print("patched yieldPrefixes")
else:
    print("warn: yieldPrefixes not found")

old_yield_at = """    yieldAt(row, date) {
      const key = [row.ProjectName, row.ProjectCode, row.ProcessStage, isoDate(date)].join('|')
      const raw = this.yieldRates ? this.yieldRates[key] : null
      if (raw == null || raw === '') return null
      const n = Number(raw)
      if (!Number.isFinite(n)) return null
      if (Math.abs(n) > 1 && Math.abs(n) <= 100) return n / 100
      return n
    },"""

new_yield_at = """    yieldAt(row, date) {
      return yieldAtRow(row, date, this.yieldRates)
    },"""

if old_yield_at in text:
    text = text.replace(old_yield_at, new_yield_at, 1)
    print("patched yieldAt")

old_stamp = """      if (numOf(row, col) == null) continue
      if (formulaRow) {
        if (weekHasNote(row, col)) row._manual[col.key] = true
      } else {
        row._manual[col.key] = true
      }"""

new_stamp = """      const n = numOf(row, col)
      if (n == null) continue
      if (formulaRow) {
        if (weekHasNote(row, col) || n !== 0) row._manual[col.key] = true
      } else {
        row._manual[col.key] = true
      }"""

if old_stamp in text:
    text = text.replace(old_stamp, new_stamp, 1)
    print("patched stampManualWeeks")

path.write_text(text, encoding="utf-8")
print("saved", path)
