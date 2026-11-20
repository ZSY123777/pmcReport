import zipfile, re, glob, os
c=sorted(glob.glob(r"C:\Users\eva.zhan\Downloads\*.xlsx"), key=lambda s: -os.path.getmtime(s))
z=zipfile.ZipFile(c[0])
xml=z.read("xl/worksheets/sheet8.xml").decode("utf8")
pat=re.compile(r"<row r=\"(\d+)\"[^>]*>(.*?)</row>", re.S)
for m in pat.finditer(xml):
    r=int(m.group(1))
    if r>12: break
    cells=re.findall(r"<c r=\"([A-Z]+)\d+\"([^>]*)>(.*?)</c>", m.group(2), re.S)
    out=[]
    for col,attr,body in cells:
        f=re.search(r"<f[^>]*>(.*?)</f>", body, re.S)
        v=re.search(r"<v>(.*?)</v>", body, re.S)
        t=re.search(r"<t[^>]*>(.*?)</t>", body, re.S)
        s=col+"="
        if f: s+="F["+f.group(1)[:120]+"]"
        if v: s+="v["+v.group(1)[:40]+"]"
        if t: s+="t["+t.group(1)[:40]+"]"
        out.append(s)
    if out: print("R"+str(r), " | ".join(out)[:400])
