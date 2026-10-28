import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check10.xlsx"
z = zipfile.ZipFile(p)
print("zip ok:", z.testzip() is None)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
st = z.read("xl/styles.xml").decode("utf-8")
xfs = re.findall(r"<xf [^>]*/?>", st)
numFmts = dict(re.findall(r'numFmt numFmtId="(\d+)" formatCode="([^"]+)"', st))
print("=== row3 U3, BK3, BM3, BN3 ===")
for ref in ["U3","BK3","BM3","BN3","BO3"]:
    for cell in re.findall(rf"<c [^>]*r=\"{ref}\"[^>]*>.*?</c>", m.group(1)):
        s = re.search(r"s=\"(\d+)\"", cell)
        vm = re.search(r"<v>([^<]*)</v>", cell)
        xfIdx = int(s.group(1)) if s else -1
        xf = xfs[xfIdx] if 0 <= xfIdx < len(xfs) else "?"
        nfId = re.search(r'numFmtId="(\d+)"', xf)
        nf = numFmts.get(nfId.group(1), "?") if nfId else "?"
        print(f"  {ref}: style={xfIdx} val={vm.group(1) if vm else '?'} numFmt={nfId.group(1) if nfId else '?'}({nf})")
# PO formula check
fs = re.findall(r"<c r=\"([A-Z]+\d+)\"[^>]*><f[^>]*>([^<]{0,200})</f></c>", xml)
po = [(r,f) for r,f in fs if "OFFSET" in f and "MATCH" in f]
print(f"\nPO formulas: {len(po)}")
if po:
    print(f"  {po[0][0]}: {po[0][1][:150]}")
z.close()
