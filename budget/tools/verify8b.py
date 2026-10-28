import zipfile, re
# compare: before POI (sheet7 from xml-fill) vs after POI
# we only have final. check U3 raw
p = r"d:\new\pmcReport\budget\tools\export_check8.xlsx"
z = zipfile.ZipFile(p)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
# find U3 cell
for cell in re.findall(r"<c [^>]*r=\"[A-Z]+3\"[^>]*>.*?</c>", m.group(1)):
    if 'r="U3"' in cell:
        print("U3:", cell[:120])
    if 'r="Q3"' in cell:
        print("Q3:", cell[:120])
    if 'r="BM3"' in cell:
        print("BM3:", cell[:120])
z.close()
