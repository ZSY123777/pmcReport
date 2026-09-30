import shutil
import zipfile
from pathlib import Path

template = Path(r"D:/new/pmcReport/pva-service/src/main/resources/bottleneck/bn-export-template.xlsx")
export = Path(r"D:/new/pmcReport/pva-service/target/bn-admin-export.xlsx")
out = Path(r"C:/temp/bn-hybrid-sheet1.xlsx")

shutil.copy(template, out)
s1 = zipfile.ZipFile(export).read("xl/worksheets/sheet1.xml")
with zipfile.ZipFile(out, "r") as zin:
    buf = {i.filename: zin.read(i) for i in zin.infolist() if i.filename != "xl/worksheets/sheet1.xml"}
buf["xl/worksheets/sheet1.xml"] = s1
with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED) as zout:
    for k, v in buf.items():
        zout.writestr(k, v)
print("wrote", out)
