# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")
orig_len = len(text)

if "function splitDiffColumns" not in text:
    text = text.replace(
        "export default {\n  name: 'PvaProdDemandPlanHome',",
        "const DIFF_META_KEYS = new Set(PP_DIFF_META_FIELDS.map((f) => f.key))\n\n"
        "function splitDiffColumns(fixedCols, periodCols) {\n"
        "  const fromFixed = fixedCols || []\n"
        "  const fromPeriod = periodCols || []\n"
        "  if (fromPeriod.length) {\n"
        "    return { fixed: fromFixed, period: fromPeriod }\n"
        "  }\n"
        "  const fixed = []\n"
        "  const period = []\n"
        "  for (const col of fromFixed) {\n"
        "    if (DIFF_META_KEYS.has(col.key)) fixed.push(col)\n"
        "    else period.push(col)\n"
        "  }\n"
        "  return { fixed, period }\n"
        "}\n\n"
        "export default {\n  name: 'PvaProdDemandPlanHome',",
        1,
    )

if "sheetHint:" not in text:
    text = text.replace("sheetLineOffset: 0,\n", "sheetLineOffset: 0,\n      sheetHint: '',\n", 1)

if 'v-if="sheetHint"' not in text:
    text = text.replace(
        '<span class="pp-sheet-title-name">{{ activeSheetName }}</span>\n        <el-input',
        '<span class="pp-sheet-title-name">{{ activeSheetName }}</span>\n'
        '        <span v-if="sheetHint" class="pp-meta-chip">{{ sheetHint }}</span>\n'
        "        <el-input",
        1,
    )

if "pp-grid--diff" not in text:
    text = text.replace(
        '          size="small"\n          height="100%"\n          class="pp-grid"\n',
        '          :size="activeSheetKind === \'diff\' ? \'default\' : \'small\'"\n'
        '          height="100%"\n'
        '          class="pp-grid"\n'
        "          :class=\"{ 'pp-grid--diff': activeSheetKind === 'diff' }\"\n",
        1,
    )

old_fixed = (
    '            :min-width="col.width"\n'
    '            :class-name="col.key === \'ProcessSub\' ? \'pp-cycle-cell\' : \'\'"\n'
    '            fixed="left"\n'
    "            show-overflow-tooltip\n"
    "          />"
)
new_fixed = (
    '            :min-width="activeSheetKind === \'diff\' ? diffFixedColWidth(col) : col.width"\n'
    '            :class-name="col.key === \'ProcessSub\' ? \'pp-cycle-cell\' : \'\'"\n'
    '            :fixed="activeSheetKind === \'diff\' ? false : \'left\'"\n'
    "            show-overflow-tooltip\n"
    "          >\n"
    '            <template v-if="activeSheetKind === \'diff\'" #default="{ row }">\n'
    "              {{ formatDiffMetaCell(row, col) }}\n"
    "            </template>\n"
    "          </el-table-column>"
)
if "formatDiffMetaCell" not in text:
    text = text.replace(old_fixed, new_fixed, 1)

def patch_period_block(text, key_prefix):
    needle = (
        f'            :key="\'{key_prefix}-\' + col.key"\n'
        "            :prop=\"col.key\"\n"
        "            :label=\"col.label\"\n"
        '            :min-width="periodColWidth(col)"\n'
        "            align=\"right\"\n"
        "            show-overflow-tooltip\n"
        "          >\n"
        "            <template #default=\"{ row }\">\n"
        "              <span\n"
        '                class="pp-cell"'
    )
    repl = (
        f'            :key="\'{key_prefix}-\' + col.key"\n'
        "            :prop=\"col.key\"\n"
        "            :label=\"col.label\"\n"
        '            :min-width="activeSheetKind === \'diff\' ? diffColWidth(col) : periodColWidth(col)"\n'
        "            align=\"right\"\n"
        '            :class-name="diffPeriodCellClass(col)"\n'
        "            show-overflow-tooltip\n"
        "          >\n"
        "            <template #default=\"{ row }\">\n"
        "              <span\n"
        '                v-if="activeSheetKind === \'diff\'"\n'
        '                class="pp-diff-num"\n'
        '                :class="diffCellClass(col.key, row[col.key])"\n'
        "              >{{ formatDiffGridCell(row, col) }}</span>\n"
        "              <span\n"
        '                v-else\n'
        '                class="pp-cell"'
    )
    if needle in text:
        text = text.replace(needle, repl, 1)
    return text

if text.count("formatDiffGridCell") < 2:
    text = patch_period_block(text, "pre")
    text = patch_period_block(text, "pd")

if "activeSheetKind === 'diff') {" not in text.split("displayPeriodDataColumns()")[1][:300]:
    text = text.replace(
        "    displayPeriodDataColumns() {\n      const cols = []",
        "    displayPeriodDataColumns() {\n"
        "      if (this.activeSheetKind === 'diff') {\n"
        "        return this.periodColumns || []\n"
        "      }\n"
        "      const cols = []",
        1,
    )

if "if (this.activeSheetKind === 'diff') return []" not in text:
    text = text.replace(
        "    periodPrefixColumns() {\n      return this.periodDisplaySplit.prefix\n    },",
        "    periodPrefixColumns() {\n"
        "      if (this.activeSheetKind === 'diff') return []\n"
        "      return this.periodDisplaySplit.prefix\n    },",
        1,
    )

old_apply = (
    "      if (!append) {\n"
    "        this.fixedColumns = data.fixedColumns || []\n"
    "        this.periodColumns = data.periodColumns || []"
)
new_apply = (
    "      if (!append) {\n"
    "        const incomingKind = k || data.sheetKind || ''\n"
    "        if (incomingKind === 'diff') {\n"
    "          const split = splitDiffColumns(data.fixedColumns, data.periodColumns)\n"
    "          this.fixedColumns = split.fixed\n"
    "          this.periodColumns = split.period || []\n"
    "        } else {\n"
    "          this.fixedColumns = data.fixedColumns || []\n"
    "          this.periodColumns = data.periodColumns || []\n"
    "        }"
)
if "splitDiffColumns(data.fixedColumns" not in text:
    text = text.replace(old_apply, new_apply, 1)

if "this.sheetHint = data.sheetHint" not in text:
    text = text.replace(
        "      this.sheetHasMore = !!data.hasMoreRows\n",
        "      this.sheetHasMore = !!data.hasMoreRows\n      this.sheetHint = data.sheetHint || ''\n",
        1,
    )

if "} else if (k === 'diff') {" not in text:
    text = text.replace(
        "      } else if (k === 'yield') {\n"
        "        this.sheetRows = append ? this.sheetRows.concat(raw) : raw\n"
        "        this.mergeSpans = {}\n",
        "      } else if (k === 'diff') {\n"
        "        this.mergeSpans = {}\n"
        "        this.sheetRows = raw\n"
        "      } else if (k === 'yield') {\n"
        "        this.sheetRows = append ? this.sheetRows.concat(raw) : raw\n"
        "        this.mergeSpans = {}\n",
        1,
    )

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

css = """
.pp-page .pp-grid--diff :deep(.el-table__body-wrapper) {
  overflow-x: auto;
}
.pp-page :deep(.pp-grid td.pp-diff-q-cell),
.pp-page :deep(.pp-grid td.pp-diff-d-cell) {
  font-variant-numeric: tabular-nums;
}
.pp-page :deep(.pp-grid td.pp-diff-d-cell) {
  background: #f8fafc;
}
.pp-diff-num {
  display: block;
  width: 100%;
  text-align: right;
}
"""

if ".pp-grid--diff" not in text.split("<style")[1]:
    text = text.replace(".pp-grid-wrap {", css + ".pp-grid-wrap {", 1)

path.write_text(text, encoding="utf-8")
print("ok", orig_len, "->", len(text))
