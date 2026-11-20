import zipfile, re, glob, os
c=sorted(glob.glob(r"C:\Users\eva.zhan\Downloads\*.xlsx"), key=lambda s: -os.path.getmtime(s))
z=zipfile.ZipFile(c[0])
sst=z.read("xl/sharedStrings.xml").decode("utf8")
si=re.findall(r"<si>(.*?)</si>", sst, re.S)
def txt(i):
    if i<0 or i>=len(si): return "?"
    return "".join(re.findall(r"<t[^>]*>(.*?)</t>", si[i], re.S))
xml=z.read("xl/worksheets/sheet8.xml").decode("utf8")
pat=re.compile(r"<row r=\"(\d+)\"[^>]*>(.*?)</row>", re.S)
for m in pat.finditer(xml):
    r=int(m.group(1))
    if r>10: break
    parts=[]
    for col,attr,body in re.findall(r"<c r=\"([A-Z]+)\d+\"([^>]*)>(.*?)</c>", m.group(2), re.S):
        f=re.search(r"<f[^>]*>(.*?)</f>", body, re.S)
        v=re.search(r"<v>(.*?)</v>", body, re.S)
        if f: parts.append(col+"="+f.group(1)[:60])
        elif v:
            vv=v.group(1)
            if 't="s"' in attr: parts.append(col+"='"+txt(int(vv))+"'")
            else: parts.append(col+"="+vv[:12])
    print("R"+str(r), " | ".join(parts)[:350])
