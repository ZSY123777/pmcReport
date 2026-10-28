import re
import zipfile

z = zipfile.ZipFile(r"d:\new\pmcReport\budget\tools\test20261022.xlsx")
xml = z.read("xl/worksheets/sheet4.xml").decode("utf-8")
for ref in ["BK5", "BL5", "BM5", "BN5", "BO5", "BP5", "CA5", "CB5", "CC5", "CD5"]:
    m = re.search(rf'<c r="{ref}"[^>]*(?:/>|>.*?</c>)', xml, re.S)
    print(ref, (m.group(0)[:180].replace("\n", " ") if m else "MISSING"))
z.close()
