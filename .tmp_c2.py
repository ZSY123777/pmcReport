import zipfile, xml.etree.ElementTree as ET
p=r"C:\Users\eva.zhan\Downloads\\2026\u6295\u4ea7\u660e\u7ec6\u6c47\u603b_202611W3_1119171917.xlsx"
import glob
c=glob.glob(r"C:\Users\eva.zhan\Downloads\*1119171917.xlsx")
p=c[0]
print("file:", p)
z=zipfile.ZipFile(p)
for n in sorted(z.namelist()):
    if n.startswith("xl/worksheets/sheet") and n.endswith(".xml"):
        d=z.read(n)
        try:
            ET.fromstring(d)
            print("OK  ", n, len(d))
        except ET.ParseError as e:
            print("BAD ", n, e, "size", len(d))
z.close()
