# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

new_yield = """
function yieldPrefixes(row) {
  const out = []
  const joinB = String(row?.JoinColB || '').trim()
  if (joinB) out.push(`B:${joinB}|`)
  const factory = String(row?.BatchQty ?? '').trim()
  out.push(`F:${row?.ProjectName}|${row?.ProjectCode}|${factory}|`)
  out.push(`L:${row?.ProjectName}|${row?.ProjectCode}|${row?.ProcessStage}|`)
  return out
}

function yieldAtRow(row, date, yieldRates) {
  if (!yieldRates || !date) return null
  const day = isoDate(date)
  for (const prefix of yieldPrefixes(row)) {
    const exact = parseYieldNumber(yieldRates[prefix + day])
    if (exact != null) return exact
    let bestDay = ''
    let best = null
    for (const key of Object.keys(yieldRates)) {
      if (!key.startsWith(prefix)) continue
      const d = key.slice(prefix.length)
      if (d && d <= day && d > bestDay) {
        bestDay = d
        best = yieldRates[key]
      }
    }
    const parsed = parseYieldNumber(best)
    if (parsed != null) return parsed
  }
  return null
}
"""

start = text.find("function yieldAtRow(row, date, yieldRates)")
if start >= 0:
    end = text.find("\nfunction isoDate", start)
    if end > start:
        text = text[:start] + new_yield.strip() + "\n\n" + text[end + 1 :]
        print("patched yieldAtRow")
else:
    print("warn: yieldAtRow not found")

old_relink = """          if (projectLineKey(row) === lineKey && rowNeedsClientRollup(row)) {
            refreshDetailRollups(row, this.periodColumns)
          }
        }
      } else {
        for (const row of this.sheetRows) {
          if (rowNeedsClientRollup(row)) refreshDetailRollups(row, this.periodColumns)
        }
      }"""

new_relink = """          if (projectLineKey(row) === lineKey) refreshDetailRollups(row, this.periodColumns)
        }
      } else {
        for (const row of this.sheetRows) refreshDetailRollups(row, this.periodColumns)
      }"""

if old_relink in text:
    text = text.replace(old_relink, new_relink, 1)
    print("patched relink rollups")

if "periodHeaderTitle(col)" not in text:
    text = text.replace(
        "    cellTitle(row, col) {",
        "    periodHeaderTitle(col) {\n"
        "      if (!col) return ''\n"
        "      return col.labelFull || col.label || ''\n"
        "    },\n"
        "    cellTitle(row, col) {\n"
        "      const weekTip = isWeekPeriodCol(col) ? periodColDateLabel(col) : ''\n"
        "      if (weekTip) return weekTip\n",
        1,
    )
    text = text.replace(
        '            :label="col.label"\n'
        '            :min-width="activeSheetKind === \'diff\' ? diffColWidth(col) : periodColWidth(col)"\n'
        "            align=\"right\"\n"
        '            :class-name="diffPeriodCellClass(col)"\n'
        "            show-overflow-tooltip\n"
        "          >\n"
        "            <template #default=\"{ row }\">\n"
        "              <span\n"
        '                v-if="activeSheetKind === \'diff\'"',
        '            :label="col.label"\n'
        '            :min-width="activeSheetKind === \'diff\' ? diffColWidth(col) : periodColWidth(col)"\n'
        "            align=\"right\"\n"
        '            :class-name="diffPeriodCellClass(col)"\n'
        "            show-overflow-tooltip\n"
        "          >\n"
        '            <template #header>\n'
        '              <span :title="periodHeaderTitle(col)">{{ col.label }}</span>\n'
        "            </template>\n"
        "            <template #default=\"{ row }\">\n"
        "              <span\n"
        '                v-if="activeSheetKind === \'diff\'"',
        2,
    )
    print("patched period column headers")

path.write_text(text, encoding="utf-8")
print("saved", path)
