# -*- coding: utf-8 -*-
"""UTF-8 safe Home.vue patches: diff tab + ppPeriodGrid rollups + version fold meta."""
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")

if "from '../ppPeriodGrid'" not in text:
    text = text.replace(
        "import { PP_DIFF_META_FIELDS } from '../ppDiffMeta'\n",
        "import { PP_DIFF_META_FIELDS } from '../ppDiffMeta'\n"
        "import {\n"
        "  foldCutMsFromGridMeta,\n"
        "  isWeekPeriodCol,\n"
        "  normalizePeriodColumns,\n"
        "  numOf,\n"
        "  parseIsoLocalMs,\n"
        "  parsePeriodColDate,\n"
        "  periodColDateLabel,\n"
        "  refreshDetailRollups\n"
        "} from '../ppPeriodGrid'\n",
        1,
    )

# diff helpers (from patch_home_diff.py)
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

if "periodFoldFrom:" not in text:
    text = text.replace(
        "sheetHint: '',\n",
        "sheetHint: '',\n      periodFoldFrom: '',\n      periodFoldEnabled: true,\n      versionWeekStart: '',\n",
        1,
    )

if 'v-if="sheetHint"' not in text:
    text = text.replace(
        '<span class="pp-sheet-title-name">{{ activeSheetName }}</span>\n        <el-input',
        '<span class="pp-sheet-title-name">{{ activeSheetName }}</span>\n'
        '        <span v-if="sheetHint" class="pp-meta-chip">{{ sheetHint }}</span>\n        <el-input',
        1,
    )

# grid meta + normalize columns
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
    "          this.periodColumns = normalizePeriodColumns(data.periodColumns || [])\n"
    "        }\n"
    "        this.periodFoldFrom = data.periodFoldFrom || ''\n"
    "        this.periodFoldEnabled = data.periodFoldEnabled !== false\n"
    "        this.versionWeekStart = data.versionWeekStart || ''"
)
if "normalizePeriodColumns(data.periodColumns" not in text:
    if old_apply in text:
        text = text.replace(old_apply, new_apply, 1)
    else:
        print("warn: apply block not found")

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

# periodFoldCutMs
old_cut = """    periodFoldCutMs() {
      if (this.isPersonalPage && this.versionEditable
        && (this.activeSheetKind === 'yield' || this.activeSheetKind === 'detail')) {
        return this.weekAnchorMs()
      }
      return this.excelKeepMs
    },"""
new_cut = """    periodFoldCutMs() {
      if (this.activeSheetKind === 'yield' || this.activeSheetKind === 'detail') {
        const fb = foldCutMsFromGridMeta(
          { periodFoldFrom: this.periodFoldFrom, periodFoldEnabled: this.periodFoldEnabled },
          this.excelKeepMs
        )
        if (this.isPersonalPage && this.versionEditable) {
          return this.weekAnchorMs()
        }
        return fb
      }
      return this.excelKeepMs
    },
    detailLinkAnchorMs() {
      const v = parseIsoLocalMs(this.versionWeekStart)
      if (v != null) return v
      if (this.isPersonalPage && this.versionEditable) return this.weekAnchorMs()
      return this.queryAnchorMs
    },"""
if "detailLinkAnchorMs" not in text and old_cut in text:
    text = text.replace(old_cut, new_cut, 1)

# fillMonthYear -> refreshDetailRollups
text = text.replace(
    "linkDetailGrid(this.sheetRows, weeks, this.yieldRates, this.queryAnchorMs)",
    "linkDetailGrid(this.sheetRows, weeks, this.yieldRates, this.detailLinkAnchorMs)",
)
text = text.replace(
    "          if (projectLineKey(row) === lineKey) this.fillMonthYear(row, weeks)\n"
    "        }\n"
    "      } else {\n"
    "        for (const row of this.sheetRows) this.fillMonthYear(row, weeks)\n",
    "          if (projectLineKey(row) === lineKey) refreshDetailRollups(row, this.periodColumns)\n"
    "        }\n"
    "      } else {\n"
    "        for (const row of this.sheetRows) refreshDetailRollups(row, this.periodColumns)\n",
)

if "fillMonthYear(row, weeks)" in text:
    text = text.replace(
        "    fillMonthYear(row, weeks) {\n"
        "      for (const col of this.periodColumns || []) {\n"
        "        const kind = String(col.kind || '').toUpperCase()\n"
        "        const label = String(col.label || '')\n"
        "        if (kind === 'MONTH' || /^\\s*\\d{1,2}\\s*月\\s*$/.test(label)) {\n"
        "          const month = monthNum(col)\n"
        "          if (!month) continue\n"
        "          row[col.key] = sumWeeks(row, weeks, (d) => d.getMonth() + 1 === month)\n"
        "        } else if (kind === 'YEAR_TOTAL' || /total/i.test(label)) {\n"
        "          const year = yearOfLabel(label)\n"
        "          row[col.key] = sumWeeks(row, weeks, (d) => !year || d.getFullYear() === year)\n"
        "        }\n"
        "      }\n"
        "    },\n",
        "",
    )

# defer relink on load
if "requestAnimationFrame(() => this.relinkDetailRows())" not in text:
    text = text.replace(
        "        if (k === 'detail') this.relinkDetailRows()\n",
        "        if (k === 'detail') {\n"
        "          this.$nextTick(() => requestAnimationFrame(() => this.relinkDetailRows()))\n"
        "        }\n",
        1,
    )

# Remove duplicate bottom parsePeriodColDate / isWeekPeriodCol if importing
for marker in [
    "function isWeekPeriodCol(col) {\n  if (!col) return false",
    "function periodColDateLabel(col) {\n  if (!col) return ''",
    "function parsePeriodColDate(col) {\n  if (col.periodDate)",
]:
    idx = text.rfind(marker)
    if idx > text.find("</script>") - 5000:
        pass  # only strip if in script bottom - skip auto strip to avoid breakage

# diff UI patch (abbreviated - same as patch_home_diff.py)
if "formatDiffMetaCell" not in text:
    exec(open(Path(__file__).parent / "patch_home_diff.py", encoding="utf-8").read().split("path =")[0], globals())

path.write_text(text, encoding="utf-8")
print("patched", path)
