import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check2.xlsx"
z = zipfile.ZipFile(p)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8", errors="replace")
# find a Plan Output formula
fs = re.findall(r"<c r=\"([A-Z]+\d+)\"[^>]*><f[^>]*>([^<]{0,400})</f></c>", xml)
po = [(r,f) for r,f in fs if "OFFSET" in f and "MATCH" in f]
print("PO formulas:", len(po))
for r,f in po[:3]:
    print(" ", r, f[:300])
# check K column (processSub) for a PO row
print("---K values---")
for r,f in po[:3]:
    rowno = re.search(r"\d+", r).group()
    kcell = re.search(r"<c r=\"K" + rowno + "\"[^>]*>(.*?)</c>", xml)
    if kcell:
        print("  K"+rowno, kcell.group(1)[:60])
# check styles.xml validity
s = z.read("xl/styles.xml").decode("utf-8", errors="replace")
print("styles size:", len(s))
print("numFmts count:", len(re.findall(r"<numFmt ", s)))
print("cellXfs count:", len(re.findall(r"<xf ", s)))
# check sharedStrings
ss = z.read("xl/sharedStrings.xml").decode("utf-8", errors="replace")
print("sharedStrings size:", len(ss))
z.close()
