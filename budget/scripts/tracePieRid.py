import re
import zipfile

z = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\Y26-quarterly-layout-smoke.pptx")
s = z.read("ppt/slides/slide3.xml").decode("utf-8")
i = s.find("opo3d")
seg = s[i : i + 1500]
m = re.search(r'r:id="(rId\d+)"', seg)
print("rid", m.group(1) if m else None)
if m:
    r = z.read("ppt/slides/_rels/slide3.xml.rels").decode("utf-8")
    t = re.search(rf'Id="{m.group(1)}"[^>]*Target="([^"]+)"', r)
    print("target", t.group(1) if t else None)
