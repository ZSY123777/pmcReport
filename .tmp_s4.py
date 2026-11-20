import zipfile, re, glob, os
cands=[f for f in glob.glob(r"C:\Users\eva.zhan\Downloads\*1119175637.xlsx") if not os.path.basename(f).startswith("~")]
p=cands[0]
print("file:", p)
z=zipfile.ZipFile(p)
sst=[]
sx=z.read("xl/sharedStrings.xml").decode("utf-8")
for m in re.finditer(r"<si>(.*?)</si>", sx, re.S):
    sst.append("".join(re.findall(r"<t[^>]*>(.*?)</t>", m.group(1), re.S)))
xml=z.read("xl/worksheets/sheet8.xml").decode("utf-8")
z.close()
print("summary len", len(xml))
for r in (1,2,3,4,5):
    m=re.search(r'<row\b[^>]*r="%d"[^>]*>(.*?)</row>'%r, xml, re.S)
    if not m:
        print(f" r{r}: NONE"); continue
    vals=[]
    for cm in re.finditer(r'<c\b([^>]*?)(?:/>|>(.*?)</c>)', m.group(1), re.S):
        a=cm.group(1); body=cm.group(2) or ""
        ref=re.search(r'r="([A-Z]+)(\d+)"',a)
        if not ref: continue
        f=re.search(r'<f>(.*?)</f>', body, re.S)
        v=re.search(r'<v>([^<]*)</v>', body)
        tt=re.search(r't="([^"]+)"', a)
        val=v.group(1) if v else ""
        if tt and tt.group(1)=="s" and val.isdigit() and int(val)<len(sst):
            val=sst[int(val)]
        s=f"{ref.group(1)}={val.strip()[:12]}"
        if f: s += "{F:"+f.group(1).strip()[:24]+"}"
        if val.strip() or f: vals.append(s)
    print(f" r{r}:", " | ".join(vals[:10]))
