import zipfile, re, glob
p=glob.glob(r"C:\Users\eva.zhan\Downloads\*1119171917.xlsx")[0]
z=zipfile.ZipFile(p)
d=z.read("xl/worksheets/sheet7.xml").decode("utf-8")
z.close()
print("len", len(d))
# 打印所有顶层子标签顺序
for m in re.finditer(r'<(/?)([a-zA-Z:]+)[\s>/]', d[:400000]):
    pass
tags=re.findall(r'<([a-zA-Z:]+)[\s>/]', d)
seen=[]
for t in tags:
    if t in ('row','c','v','f','is','t','col','mergeCell'): continue
    if not seen or seen[-1]!=t: seen.append(t)
print("tag order:", seen[:40])
