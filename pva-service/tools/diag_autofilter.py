import re
import zipfile
from pathlib import Path

tpl = Path(__file__).resolve().parents[1] / "src/main/resources/excel/PP_ProdDemandPlan_template.bin"
z = zipfile.ZipFile(tpl)
wb = z.read("xl/workbook.xml").decode("utf-8")
rels = dict(re.findall(r'Id="([^"]+)"[^>]*Target="([^"]+)"', z.read("xl/_rels/workbook.xml.rels").decode()))
for m in re.finditer(r'name="([^"]+)"[^>]*r:id="([^"]+)"', wb):
    name, rid = m.group(1).strip(), m.group(2)
    path = "xl/" + rels.get(rid, "").lstrip("/")
    if not path.endswith(".xml"):
        continue
    try:
        xml = z.read(path).decode("utf-8")
    except KeyError:
        continue
    af = re.search(r'<autoFilter ref="([^"]+)"', xml)
    if af:
        print(name, "->", path, "filter", af.group(1))
