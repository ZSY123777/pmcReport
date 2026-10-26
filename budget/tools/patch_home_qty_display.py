# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

if "from '../ppQtyFormat'" not in text:
    text = text.replace(
        "import { PP_DIFF_META_FIELDS } from '../ppDiffMeta'\n",
        "import { PP_DIFF_META_FIELDS } from '../ppDiffMeta'\n"
        "import { qtyDisplay, qtyExact, qtyTitle } from '../ppQtyFormat'\n",
        1,
    )

old_fmt = """    formatPeriodCell(row, col) {
      const v = row[col.key]
      if (v == null || v === '') return ''
      return formatDisplayNumber(v)
    },"""

new_fmt = """    formatPeriodCell(row, col) {
      const v = row[col.key]
      if (v == null || v === '') return ''
      if (this.activeSheetKind === 'detail') return qtyDisplay(v)
      return formatDisplayNumber(v)
    },"""

if old_fmt in text:
    text = text.replace(old_fmt, new_fmt, 1)
    print("formatPeriodCell")

old_draft = """      if (pending && !pending.formula) return pending.value
      return this.formatPeriodCell(row, col)
    },"""

new_draft = """      if (pending && !pending.formula) return pending.value
      if (this.activeSheetKind === 'detail') {
        const raw = row[col.key]
        return raw == null || raw === '' ? '' : qtyExact(raw)
      }
      return this.formatPeriodCell(row, col)
    },"""

if old_draft in text:
    text = text.replace(old_draft, new_draft, 1)
    print("periodCellDraft")

old_cell = """    cellTitle(row, col) {
      const weekTip = isWeekPeriodCol(col) ? periodColDateLabel(col) : ''
      if (weekTip) return weekTip

      const note = this.cellNote(row, col)
      if (note) return note"""

new_cell = """    cellTitle(row, col) {
      if (this.activeSheetKind === 'detail' && col?.key) {
        const exact = qtyTitle(row[col.key])
        const weekTip = isWeekPeriodCol(col) ? periodColDateLabel(col) : ''
        if (exact && weekTip) return `${exact} · ${weekTip}`
        if (exact) return exact
        if (weekTip) return weekTip
      } else {
        const weekTip = isWeekPeriodCol(col) ? periodColDateLabel(col) : ''
        if (weekTip) return weekTip
      }

      const note = this.cellNote(row, col)
      if (note) return note"""

if "qtyTitle(row[col.key])" not in text and old_cell in text:
    text = text.replace(old_cell, new_cell, 1)
    print("cellTitle")

path.write_text(text, encoding="utf-8")
print("saved", path)
