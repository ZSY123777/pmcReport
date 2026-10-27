import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check3.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
print("=== ALL row3 cells O..Z ===")
for ref, body in re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1)):
    col0 = 0
    for ch in ref:
        if ch<'A' or ch>'Z': break
        col0 = col0*26 + (ord(ch)-ord('A')+1)
    col0 -= 1
    if col0 < 14 or col0 > 25: continue
    vm = re.search(r"<v>(\d+)</v>", body)
    tm = re.search(r"<t[^>]*>([^<]*)</t>", body)
    text = ""
    if tm: text = tm.group(1)
    elif vm:
        idx = int(vm.group(1))
        text = strings[idx] if 0 <= idx < len(strings) else "?"
    print(f"  {ref} (col0={col0}, col1={col0+1}): {text[:40]}")
z.close()
