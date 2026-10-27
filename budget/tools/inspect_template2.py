import zipfile, re
p = r"d:\new\pmcReport\pva-service\src\main\resources\excel\PP_ProdDemandPlan_template.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
cells = re.findall(r"<c [^>]*r=\"([A-Z]+)3\"([^>]*)>(.*?)</c>", m.group(1))
print("detail row3 headers (with style):")
for ref, attrs, body in cells[:20]:
    v = re.search(r"<v>(\d+)</v>", body)
    s = re.search(r" s=\"(\d+)\"", attrs)
    si = int(v.group(1)) if v else -1
    label = strings[si] if 0 <= si < len(strings) else ("num:"+str(si) if v else "?")
    print("  ", ref, "style=", s.group(1) if s else "-", repr(label))
# styles
st = z.read("xl/styles.xml").decode("utf-8")
numFmts = re.findall(r"<numFmt numFmtId=\"(\d+)\" formatCode=\"([^\"]+)\"", st)
print("numFmts:", numFmts[:20])
xfs = re.findall(r"<xf [^>]*/>", st)
print("first 5 xf:", xfs[:5])
z.close()
