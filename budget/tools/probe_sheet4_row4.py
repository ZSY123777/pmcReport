import re
import zipfile

z = zipfile.ZipFile(r"d:\new\pmcReport\budget\tools\test20261022.xlsx")
xml = z.read("xl/worksheets/sheet4.xml").decode("utf-8")
# row 4 = Plan Input, row 6 = PO
for ref in ["BK4", "BO4", "BP4", "BK6", "BO6"]:
    m = re.search(rf'<c r="{ref}"[^>]*(?:/>|>.*?</c>)', xml, re.S)
    print(ref, (m.group(0)[:220].replace("\n", " ") if m else "MISSING"))
z.close()
