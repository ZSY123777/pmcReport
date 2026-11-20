import zipfile, re, glob, os
c=sorted(glob.glob(r"C:\Users\eva.zhan\Downloads\*.xlsx"), key=lambda s: -os.path.getmtime(s))
z=zipfile.ZipFile(c[0])
rels=z.read("xl/_rels/workbook.xml.rels").decode("utf8")
wb=z.read("xl/workbook.xml").decode("utf8")
sheets=re.findall(r"<sheet[^>]*name=\"([^\"]*)\"[^>]*r:id=\"([^\"]*)\"", wb)
rid2t=dict(re.findall(r"Id=\"([^\"]*)\"[^>]*Target=\"([^\"]*)\"", rels))
tgt=None
for nm,rid in sheets:
    if nm=="总结": tgt=rid2t.get(rid)
print("target:", tgt)
