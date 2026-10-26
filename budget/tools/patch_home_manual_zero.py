# -*- coding: utf-8
"""Plan Output 手填 0 须锁定，不能被公式格覆盖。"""
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

old = """      const n = numOf(row, col)
      if (n == null) continue
      if (formulaRow) {
        if (weekHasNote(row, col) || n !== 0) row._manual[col.key] = true
      } else {
        row._manual[col.key] = true
      }"""

new = """      const n = numOf(row, col)
      if (formulaRow) {
        if (weekHasNote(row, col) || n != null) row._manual[col.key] = true
      } else if (n != null) {
        row._manual[col.key] = true
      }"""

if old in text:
    text = text.replace(old, new, 1)
    print("patched stampManualWeeks for manual zero")
else:
    print("warn: stamp block not found")

path.write_text(text, encoding="utf-8")
