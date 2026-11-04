import re
import zipfile
from pathlib import Path

src = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\only-slide4.pptx")
xml = src.read("ppt/slides/slide4.xml").decode("utf-8")
parts = re.split(r"(<p:sp>.*?</p:sp>|<p:graphicFrame>.*?</p:graphicFrame>)", xml)
sps = [p for p in parts if p.startswith("<p:sp>")]
print("shapes", len(sps), "parts", len(parts))
base = {i.filename: src.read(i.filename) for i in src.infolist()}

def write_keep(keep_set, name):
    si = 0
    out = []
    for p in parts:
        if p.startswith("<p:sp>"):
            if si in keep_set:
                out.append(p)
            si += 1
        elif p.startswith("<p:graphicFrame>"):
            continue
        else:
            out.append(p)
    files = dict(base)
    files["ppt/slides/slide4.xml"] = "".join(out).encode("utf-8")
    path = Path(r"D:\new\pmcReport\budget\dist-verify") / name
    with zipfile.ZipFile(path, "w", compression=zipfile.ZIP_DEFLATED) as z:
        for n, d in files.items():
            z.writestr(n, d)

for i in (4, 5, 6):
    write_keep({i}, f"s4-{i}.pptx")
    sp = sps[i]
    kind = "round" if "roundRect" in sp else "rect" if "prst=\"rect\"" in sp else "other"
    text = re.search(r"<a:t>([^<]*)</a:t>", sp)
    print(i, kind, "len", len(sp), "text", text.group(1)[:40] if text else "")
