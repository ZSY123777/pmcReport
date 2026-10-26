# -*- coding: utf-8 -*-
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

if "periodFoldFrom:" not in text:
    text = text.replace(
        "sheetHint: '',\n",
        "sheetHint: '',\n      periodFoldFrom: '',\n      periodFoldEnabled: true,\n      versionWeekStart: '',\n",
        1,
    )

old_apply = (
    "        } else {\n"
    "          this.fixedColumns = data.fixedColumns || []\n"
    "          this.periodColumns = data.periodColumns || []\n"
    "        }"
)
new_apply = (
    "        } else {\n"
    "          this.fixedColumns = data.fixedColumns || []\n"
    "          this.periodColumns = normalizePeriodColumns(data.periodColumns || [])\n"
    "        }\n"
    "        this.periodFoldFrom = data.periodFoldFrom || ''\n"
    "        this.periodFoldEnabled = data.periodFoldEnabled !== false\n"
    "        this.versionWeekStart = data.versionWeekStart || ''"
)
if "normalizePeriodColumns(data.periodColumns" not in text and old_apply in text:
    text = text.replace(old_apply, new_apply, 1)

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

text = text.replace(
    "linkDetailGrid(this.sheetRows, weeks, this.yieldRates, this.queryAnchorMs)",
    "linkDetailGrid(this.sheetRows, weeks, this.yieldRates, this.detailLinkAnchorMs)",
)

text = text.replace("this.fillMonthYear(row, weeks)", "refreshDetailRollups(row, this.periodColumns)")

# remove fillMonthYear method block
start = text.find("    fillMonthYear(row, weeks) {")
if start > 0:
    end = text.find("    async submitGridChanges()", start)
    if end > start:
        text = text[:start] + text[end:]

if "requestAnimationFrame(() => this.relinkDetailRows())" not in text:
    text = text.replace(
        "        if (k === 'detail') this.relinkDetailRows()\n",
        "        if (k === 'detail') {\n"
        "          this.$nextTick(() => requestAnimationFrame(() => this.relinkDetailRows()))\n"
        "        }\n",
        1,
    )

# drop duplicate period helpers (use ppPeriodGrid exports)
for fn in ("function isWeekPeriodCol(col)", "function periodColDateLabel(col)", "function parsePeriodColDate(col)"):
    idx = text.rfind(fn)
    if idx <= 0:
        continue
    end = text.find("\nfunction ", idx + 10)
    if end < 0:
        end = text.find("\n</script>", idx)
    if end > idx:
        text = text[:idx] + text[end + 1 :]

path.write_text(text, encoding="utf-8")
print("rollups patched")
