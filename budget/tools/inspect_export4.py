import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check2.xlsx"
z = zipfile.ZipFile(p)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8", errors="replace")
# row3 header names via sharedStrings
ss = z.read("xl/sharedStrings.xml").decode("utf-8", errors="replace")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
cells = re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1))
print("headers:")
for ref, body in cells[:20]:
    v = re.search(r"<v>(\d+)</v>", body)
    t = re.search(r"<t[^>]*>([^<]*)</t>", body)
    if t:
        idx = int(v.group(1)) if v else 0
        s = strings[idx] if idx < len(strings) else ""
        print("  ", ref, repr(s))
    elif v:
        print("  ", ref, "num", v.group(1))
z.close()
