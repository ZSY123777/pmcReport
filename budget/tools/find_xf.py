import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check4.xlsx"
z = zipfile.ZipFile(p)
st = z.read("xl/styles.xml").decode("utf-8")
# numFmt 185 = yyyy/m/d, 181 = m/d
print("numFmts:")
for m in re.finditer(r"<numFmt numFmtId=\"(\d+)\" formatCode=\"([^\"]+)\"", st):
    if m.group(1) in ("181","185"):
        print(" ", m.group(1), m.group(2))
# find xf with numFmtId 185 and 181
xfs = re.findall(r"<xf [^>]*/>", st)
for i, xf in enumerate(xfs):
    if 'numFmtId="185"' in xf or 'numFmtId="181"' in xf:
        print(f"  xf[{i}]: {xf}")
z.close()
