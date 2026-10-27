import zipfile, re
p = r"d:\new\pmcReport\pva-service\src\main\resources\excel\PP_ProdDemandPlan_template.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
cells = re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1))
print("all row3 headers:")
for ref, body in cells:
    v = re.search(r"<v>(\d+)</v>", body)
    t = re.search(r"<t[^>]*>([^<]*)</t>", body)
    if t:
        print("  ", ref, "inline", repr(t.group(1)))
    elif v:
        idx = int(v.group(1))
        s = strings[idx] if 0 <= idx < len(strings) else "?"
        print("  ", ref, "shared", idx, repr(s))
z.close()
