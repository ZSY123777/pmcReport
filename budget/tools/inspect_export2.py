import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check2.xlsx"
z = zipfile.ZipFile(p)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8", errors="replace")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
cells = re.findall(r"<c [^>]*r=\"([A-Z]+\d+)\"[^>]*>(.*?)</c>", m.group(1))
print("row3 cells:", len(cells))
for ref, body in cells[10:30]:
    print("  ", ref, body[:60])
print("---")
# check where week columns start/end
for ref, body in cells:
    v = re.search(r"<v>([^<]*)</v>", body)
    t = re.search(r"<t[^>]*>([^<]*)</t>", body)
    val = v.group(1) if v else (t.group(1) if t else "")
    if val and val not in ("0",):
        col = re.match(r"([A-Z]+)", ref).group(1)
        print("  non-zero:", ref, val[:30])
z.close()
