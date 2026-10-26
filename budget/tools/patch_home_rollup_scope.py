# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

helper = """
function rowNeedsClientRollup(row) {
  const ik = itemKind(row?.Item)
  const pk = processKind(row?.ProcessStage)
  if (ik === 'PO') return true
  return pk === 'MOD' && (ik === 'PI' || ik === 'RI')
}

"""

if "function rowNeedsClientRollup" not in text:
    text = text.replace("function itemKind(item) {", helper + "function itemKind(item) {", 1)

old = """          if (projectLineKey(row) === lineKey) refreshDetailRollups(row, this.periodColumns)
        }
      } else {
        for (const row of this.sheetRows) refreshDetailRollups(row, this.periodColumns)
      }"""

new = """          if (projectLineKey(row) === lineKey && rowNeedsClientRollup(row)) {
            refreshDetailRollups(row, this.periodColumns)
          }
        }
      } else {
        for (const row of this.sheetRows) {
          if (rowNeedsClientRollup(row)) refreshDetailRollups(row, this.periodColumns)
        }
      }"""

if old in text:
    text = text.replace(old, new, 1)
else:
    print("warn: relink rollup block not found")

path.write_text(text, encoding="utf-8")
print("rollup scope patched")
