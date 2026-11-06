import re
import zipfile
from pathlib import Path

tpl = Path(__file__).resolve().parents[1] / "src/main/resources/excel/PP_ProdDemandPlan_template.bin"
z = zipfile.ZipFile(tpl)
s = z.read("xl/worksheets/sheet9.xml").decode("utf-8")
for r in range(10, 19):
    row = re.search(rf'<row[^>]*\br="{r}"[^>]*>(.*?)</row>', s, re.S)
    if not row:
        continue
    tail = re.findall(rf'\br="([N-Z]+{r})"', row.group(1))
    if tail:
        print("row", r, "cols >= N:", tail[:15])
