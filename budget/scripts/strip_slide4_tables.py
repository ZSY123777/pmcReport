import re
import zipfile
from pathlib import Path

src = Path(r"D:\new\pmcReport\budget\dist-verify\only-slide4.pptx")
out = Path(r"D:\new\pmcReport\budget\dist-verify\slide4-empty.pptx")
with zipfile.ZipFile(src) as zin:
    files = {i.filename: zin.read(i.filename) for i in zin.infolist()}
xml = files["ppt/slides/slide4.xml"].decode("utf-8")
xml2 = re.sub(r"<p:sp>.*?</p:sp>", "", xml)
xml2 = re.sub(r"<p:graphicFrame>.*?</p:graphicFrame>", "", xml2)
files["ppt/slides/slide4.xml"] = xml2.encode("utf-8")
with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED) as zout:
    for n, d in files.items():
        zout.writestr(n, d)
print("sps left", xml2.count("<p:sp>"), "len", len(xml2))
