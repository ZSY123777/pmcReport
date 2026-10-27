# -*- coding: utf-8 -*-
import re
import zipfile

p = r"d:\new\pmcReport\pva-service\src\main\resources\excel\PP_ProdDemandPlan_template.xlsx"
z = zipfile.ZipFile(p)
for label, path in [("yield", "xl/worksheets/sheet6.xml"), ("detail", "xl/worksheets/sheet7.xml")]:
    xml = z.read(path).decode("utf-8", errors="replace")
    fs = re.findall(r"<f[^>]*>([^<]{0,400})</f>", xml)
    print(label, "formula count", len(fs), "xml_mb", round(len(xml) / 1e6, 2))
    interesting = [f for f in fs if any(k in f for k in ("INDEX", "MATCH", "&amp;", "TODAY", "OFFSET", "良率"))]
    print(label, "interesting", len(interesting))
    seen = set()
    n = 0
    for f in interesting:
        key = re.sub(r"\$?[A-Z]+\$?\d+", "X", f)
        if key in seen:
            continue
        seen.add(key)
        print(label, f[:320])
        n += 1
        if n >= 30:
            break
    print("--- first 8 raw ---")
    for f in fs[:8]:
        print(label, "ex", f[:220])
    print()
