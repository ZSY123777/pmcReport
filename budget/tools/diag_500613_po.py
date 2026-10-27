# -*- coding: utf-8 -*-
import json
from decimal import Decimal

d = json.load(open(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_detail.json", encoding="utf-8"))["data"]
cols = d["periodColumns"]
weeks = [c for c in cols if c.get("kind") == "WEEK"]
yt = [c for c in cols if c.get("kind") == "YEAR_TOTAL"]

hits = []
for row in d["rows"]:
    if row.get("ProjectCode") != "500613-2":
        continue
    if str(row.get("LineType", "")).strip() != "Lab":
        continue
    if "光学" not in str(row.get("ProcessStage", "")):
        continue
    if row.get("Item") != "Plan Output":
        continue
    hits.append(row)
print("matching PO rows:", len(hits))
for row in hits:
    print("rowNo", row.get("rowNo"), "PC", row.get("PC"), "PM", row.get("PM"))
    for c in yt:
        print("API Total", c["label"], "=", row.get(c["key"]))
    s = Decimal(0)
    nz = []
    for c in weeks:
        lab = c.get("label") or ""
        pd = c.get("periodDate") or ""
        if pd and not pd.startswith("2026"):
            if not lab.strip().startswith("2026"):
                continue
        v = row.get(c["key"])
        if v is None or str(v).strip() == "":
            continue
        if isinstance(v, dict):
            continue
        try:
            n = Decimal(str(v).replace(",", ""))
        except Exception:
            continue
        s += n
        if n != 0:
            nz.append((c["key"], lab.strip(), str(v)))
    print("sum 2026 weeks", s, "nonzero", len(nz))
    for x in nz:
        print(" ", x)
    print("---")
if not hits:
    print("not found")
