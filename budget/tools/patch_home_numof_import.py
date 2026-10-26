# -*- coding: utf-8 -*-
from pathlib import Path

path = Path(__file__).resolve().parents[1] / "src/pages/pvaProdDemandPlan/views/Home.vue"
text = path.read_text(encoding="utf-8")
if "from '../ppPeriodGrid'" in text and " numOf," not in text and "\n  numOf,\n" not in text:
    text = text.replace(
        "  normalizePeriodColumns,\n",
        "  normalizePeriodColumns,\n  numOf,\n",
        1,
    )
    path.write_text(text, encoding="utf-8")
    print("added numOf import")
else:
    print("numOf import ok or no ppPeriodGrid import")
