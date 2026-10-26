# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

methods = """
    diffFixedColWidth(col) {
      const w = Number(col?.width)
      if (Number.isFinite(w) && w > 0) return w
      const key = String(col?.key || '')
      if (key === 'ProjectName') return 112
      if (key === 'ProjectCode') return 72
      return 56
    },
    diffColWidth(col) {
      const key = String(col?.key || '')
      if (key === 'netDiff') return 64
      if (key.startsWith('d_')) return 58
      return 76
    },
    diffPeriodCellClass(col) {
      if (this.activeSheetKind !== 'diff') return ''
      const key = String(col?.key || '')
      if (key === 'netDiff' || key.startsWith('d_')) return 'pp-diff-d-cell'
      return 'pp-diff-q-cell'
    },
    diffCellClass(colKey, val) {
      if (!String(colKey || '').startsWith('d_') && colKey !== 'netDiff') return ''
      if (val == null || val === '') return ''
      const n = Number(val)
      if (!Number.isFinite(n) || n === 0) return ''
      return n > 0 ? 'diff-up' : 'diff-down'
    },
    formatDiffMetaCell(row, col) {
      const key = col?.key
      if (!key) return ''
      const mf = this.ppMetaFields.find((f) => f.key === key)
      return this.formatMetaVal(row[key], mf?.numeric)
    },
    formatDiffGridCell(row, col) {
      return this.formatNum(row[col?.key])
    },
"""

if "    diffFixedColWidth(col) {" not in text:
    text = text.replace("    formatNum(val) {", methods + "    formatNum(val) {", 1)
    print("added diff methods")
else:
    print("diff methods already present")

text = text.replace("if (k === 'beta' || k === 'detail') {", "if (k === 'detail') {")

path.write_text(text, encoding="utf-8")
print("saved", path)
