import zipfile, re, glob, os
c=[f for f in glob.glob(r"C:\Users\eva.zhan\Downloads\*1120091456.xlsx") if not os.path.basename(f).startswith("~")]
print("files:", len(c))
if c:
    z=zipfile.ZipFile(c[0])
    xml=z.read("xl/worksheets/sheet8.xml").decode("utf-8")
    z.close()
    # 找前 3 个公式
    fs=re.findall(r'<c r="([A-Z]+\d+)"[^>]*>\s*<f>(.*?)</f>', xml, re.S)
    print("formula count:", len(fs))
    for ref,f in fs[:3]:
        print(ref, "=", f[:300])
