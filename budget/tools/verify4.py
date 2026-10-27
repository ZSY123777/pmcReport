import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check4.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
print("=== row3 O..U ===")
for ref, body in re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1)):
    col0 = 0
    for ch in ref:
        if ch<'A' or ch>'Z': break
        col0 = col0*26 + (ord(ch)-ord('A')+1)
    col0 -= 1
    if col0 < 14 or col0 > 21: continue
    vm = re.search(r"<v>(\d+)</v>", body)
    tm = re.search(r"<t[^>]*>([^<]*)</t>", body)
    text = ""
    if tm: text = tm.group(1)
    elif vm:
        idx = int(vm.group(1))
        text = strings[idx] if 0 <= idx < len(strings) else "?"
    print(f"  {ref}(col1={col0+1}): {text[:40]}")
# PO formula
fs = re.findall(r"<c r=\"([A-Z]+\d+)\"[^>]*><f[^>]*>([^<]{0,300})</f></c>", xml)
po = [(r,f) for r,f in fs if "OFFSET" in f and "MATCH" in f]
print(f"\nPO formulas: {len(po)}")
if po:
    print(f"  {po[0][0]}: {po[0][1][:200]}")
    rowno = re.search(r"\d+", po[0][0]).group()
    for col in ["B","K","M","S"]:
        c = re.search(rf"<c r=\"{col}{rowno}\"[^>]*>(.*?)</c>", xml)
        if c: print(f"  {col}{rowno}: {c.group(1)[:50]}")
z.close()
