import zipfile, re
p = r"d:\new\pmcReport\pva-service\src\main\resources\excel\PP_ProdDemandPlan_template.xlsx"
z = zipfile.ZipFile(p)
# find detail sheet
wb = z.read("xl/workbook.xml").decode("utf-8")
print("sheets:", re.findall(r"<sheet name=\"([^\"]+)\"", wb))
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
# sheet7 is detail
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
cells = re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1))
print("detail row3 headers:")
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
