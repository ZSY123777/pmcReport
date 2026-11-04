import re
import zipfile
from pathlib import Path

src = Path(r"D:\new\pmcReport\budget\dist-verify\Y26-quarterly-layout-smoke.pptx")
out_dir = Path(r"D:\new\pmcReport\budget\dist-verify")

with zipfile.ZipFile(src) as zin:
    files = {i.filename: zin.read(i.filename) for i in zin.infolist()}

pres = files["ppt/presentation.xml"].decode("utf-8")
ids = re.findall(r"<p:sldId [^/]*/>", pres)
print("slides", len(ids))
for n, tag in enumerate(ids, 1):
    new_pres = re.sub(r"<p:sldIdLst>.*?</p:sldIdLst>", f"<p:sldIdLst>{tag}</p:sldIdLst>", pres, count=1)
    files2 = dict(files)
    files2["ppt/presentation.xml"] = new_pres.encode("utf-8")
    dst = out_dir / f"only-slide{n}.pptx"
    with zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED) as zout:
        for name, data in files2.items():
            zout.writestr(name, data)
    print("wrote", dst.name)
