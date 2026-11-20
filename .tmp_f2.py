import zipfile, re, glob, os
c=[f for f in glob.glob(r"C:\Users\eva.zhan\Downloads\*投产明细汇总*.xlsx") if not os.path.basename(f).startswith("~")]
c.sort(key=lambda p: os.path.getmtime(p), reverse=True)
print("latest:", os.path.basename(c[0]) if c else None)
if c:
    z=zipfile.ZipFile(c[0])
    xml=z.read("xl/worksheets/sheet8.xml").decode("utf-8")
    z.close()
    fs=re.findall(r'<c r="([A-Z]+\d+)"[^>]*>\s*<f>(.*?)</f>', xml, re.S)
    print("formulas:", len(fs))
    for ref,f in fs[:2]:
        print("---", ref)
        print(f[:400])
