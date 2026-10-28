import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check9.xlsx"
z = zipfile.ZipFile(p)
print("zip ok:", z.testzip() is None)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
st = z.read("xl/styles.xml").decode("utf-8")
xfs = re.findall(r"<xf [^>]*/?>", st)
print("=== row3 U3, BK3, BM3 ===")
for ref in ["U3","BK3","BM3","BN3"]:
    for cell in re.findall(rf"<c [^>]*r=\"{ref}\"[^>]*>.*?</c>", m.group(1)):
        s = re.search(r"s=\"(\d+)\"", cell)
        vm = re.search(r"<v>([^<]*)</v>", cell)
        xfIdx = int(s.group(1)) if s else -1
        xf = xfs[xfIdx] if 0 <= xfIdx < len(xfs) else "?"
        print(f"  {ref}: style={xfIdx} val={vm.group(1) if vm else '?'} xf={xf}")
z.close()
