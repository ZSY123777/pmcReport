import zipfile, xml.etree.ElementTree as ET, re
p=r"C:\Users\eva.zhan\Downloads\\2026\u6295\u4ea7\u660e\u7ec6\u6c47\u603b_202611W3_1119171917.xlsx"
import os
if not os.path.exists(p):
    import glob
    cands=glob.glob(r"C:\Users\eva.zhan\Downloads\*1119171917.xlsx")
    p=cands[0] if cands else None
print("file:", p)
z=zipfile.ZipFile(p)
for n in z.namelist():
    if n.startswith("xl/worksheets/sheet") and n.endswith(".xml"):
        data=z.read(n)
        try:
            ET.fromstring(data)
        except ET.ParseError as e:
            print("BAD", n, e, "size", len(data))
            line,col=e.position
            txt=data.decode("utf-8","replace").split("\n")
            if line-1<len(txt):
                s=txt[line-1]
                print("  LINE:", s[max(0,col-200):col+200])
z.close()
