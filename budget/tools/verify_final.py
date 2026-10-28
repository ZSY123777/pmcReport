import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_final.xlsx"
z = zipfile.ZipFile(p)
print("zip ok:", z.testzip() is None)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m3 = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
st = z.read("xl/styles.xml").decode("utf-8")
xfs = re.findall(r"<xf [^>]*/?>", st)
numFmts = dict(re.findall(r'numFmt numFmtId="(\d+)" formatCode="([^"]+)"', st))
print("=== row3 U3, BK3, BM3, BN3 ===")
for ref in ["U3","BK3","BM3","BN3"]:
    cm = re.search(rf"<c [^>]*r=\"{ref}\"[^>]*>(.*?)</c>", m3.group(1))
    if cm:
        s = re.search(r"s=\"(\d+)\"", cm.group(0))
        vm = re.search(r"<v>([^<]*)</v>", cm.group(1))
        xfIdx = int(s.group(1)) if s else -1
        xf = xfs[xfIdx] if 0 <= xfIdx < len(xfs) else "?"
        nfId = re.search(r'numFmtId="(\d+)"', xf)
        nf = numFmts.get(nfId.group(1), "?") if nfId else "?"
        print(f"  {ref}: style={xfIdx} val={vm.group(1) if vm else '?'} numFmt={nfId.group(1) if nfId else '?'}({nf})")
# detail B4 vs yield A4
m4 = re.search(r"<row r=\"4\"[^>]*>(.*?)</row>", xml, re.S)
cm = re.search(r"<c [^>]*r=\"B4\"[^>]*>(.*?)</c>", m4.group(1))
if cm:
    tm = re.search(r"<t[^>]*>([^<]*)</t>", cm.group(1))
    print("detail B4:", tm.group(1)[:60] if tm else "?")
yxml = z.read("xl/worksheets/sheet6.xml").decode("utf-8")
ym4 = re.search(r"<row r=\"4\"[^>]*>(.*?)</row>", yxml, re.S)
ycm = re.search(r"<c [^>]*r=\"A4\"[^>]*>(.*?)</c>", ym4.group(1))
if ycm:
    tm = re.search(r"<t[^>]*>([^<]*)</t>", ycm.group(1))
    print("yield A4:", tm.group(1)[:60] if tm else "?")
# PO formula
fs = re.findall(r"<c r=\"([A-Z]+\d+)\"[^>]*><f[^>]*>([^<]{0,150})</f></c>", xml)
po = [(r,f) for r,f in fs if "OFFSET" in f and "MATCH" in f]
print(f"PO formulas: {len(po)}")
if po:
    print(f"  {po[0][0]}: {po[0][1][:120]}")
z.close()
