import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check3.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
print("=== row3 headers ===")
for ref, body in re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1)):
    vm = re.search(r"<v>(\d+)</v>", body)
    tm = re.search(r"<t[^>]*>([^<]*)</t>", body)
    text = ""
    if tm: text = tm.group(1)
    elif vm:
        idx = int(vm.group(1))
        text = strings[idx] if 0 <= idx < len(strings) else "?"
    if any(k in text for k in ["制程","Item","PC","厂区","线别","项目","Total","JAN"]):
        print(f"  {ref}: {text}")
# check a PO formula
fs = re.findall(r"<c r=\"([A-Z]+\d+)\"[^>]*><f[^>]*>([^<]{0,400})</f></c>", xml)
po = [(r,f) for r,f in fs if "OFFSET" in f and "MATCH" in f]
print(f"\n=== PO formulas: {len(po)} ===")
for r,f in po[:2]:
    print(f"  {r}: {f[:250]}")
# check K/S column for a PO row
if po:
    rowno = re.search(r"\d+", po[0][0]).group()
    for col in ["K","S","M","Q"]:
        c = re.search(rf"<c r=\"{col}{rowno}\"[^>]*>(.*?)</c>", xml)
        if c: print(f"  {col}{rowno}: {c.group(1)[:60]}")
z.close()
