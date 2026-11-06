import re
import zipfile
from pathlib import Path

tpl = Path(__file__).resolve().parents[1] / "src/main/resources/excel/PP_ProdDemandPlan_template.bin"
z = zipfile.ZipFile(tpl)
wb = z.read("xl/workbook.xml").decode("utf-8")
rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8")
rid_target = dict(re.findall(r'Id="([^"]+)"[^>]+Target="([^"]+)"', rels))
for m in re.finditer(r'<sheet[^>]+name="([^"]+)"[^>]+r:id="([^"]+)"', wb):
    name, rid = m.group(1), m.group(2)
    target = rid_target.get(rid, "?")
    print(name.strip(), "->", target)

pt = z.read("xl/pivotTables/_rels/pivotTable2.xml.rels").decode("utf-8")
print("pivotTable2 rels:", pt)
