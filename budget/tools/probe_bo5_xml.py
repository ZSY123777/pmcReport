import zipfile
import re

z = zipfile.ZipFile(r"d:\new\pmcReport\budget\tools\test20261022.xlsx")
# detail sheet is often sheet4
for name in z.namelist():
    if name.startswith("xl/worksheets/sheet") and name.endswith(".xml"):
        xml = z.read(name).decode("utf-8", errors="replace")
        if "BO5" in xml or "BO4" in xml:
            print("===", name, "===")
            for ref in ["BO4", "BO5", "BO6", "BK5", "BL5"]:
                m = re.search(rf'<c r="{ref}"[^>]*(?:/>|>.*?</c>)', xml)
                if m:
                    print(ref, m.group(0)[:200])
z.close()
