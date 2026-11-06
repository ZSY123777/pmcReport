import re
import zipfile
from pathlib import Path

tpl = Path(__file__).resolve().parents[1] / "src/main/resources/excel/PP_ProdDemandPlan_template.bin"
z = zipfile.ZipFile(tpl)
s = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
for col in ["M10", "N10", "O10", "P10", "Q10"]:
    m = re.search(rf'<c r="{col}"([^>]*)>(.*?)</c>', s, re.S)
    if m:
        print(col, "attrs", m.group(1)[:80], "inner", m.group(2)[:120])
    else:
        print(col, "missing")
