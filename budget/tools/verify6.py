import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check6.xlsx"
z = zipfile.ZipFile(p)
print("zip ok:", z.testzip() is None)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
print("=== row3 O..Z ===")
for cell in re.findall(r"<c [^>]*r=\"[A-Z]+3\"[^>]*>.*?</c>", m.group(1)):
    ref = re.search(r"r=\"([A-Z]+)3\"", cell).group(1)
    col0 = 0
    for ch in ref:
        if ch<'A' or ch>'Z': break
        col0 = col0*26 + (ord(ch)-ord('A')+1)
    col0 -= 1
    if col0 < 14 or col0 > 26: continue
    s = re.search(r"s=\"(\d+)\"", cell)
    vm = re.search(r"<v>(\d+)</v>", cell)
    tm = re.search(r"<t[^>]*>([^<]*)</t>", cell)
    text = ""
    if tm: text = tm.group(1)
    elif vm:
        idx = int(vm.group(1))
        text = strings[idx] if 0 <= idx < len(strings) else f"num:{idx}"
    print(f"  {ref}(col1={col0+1}) style={s.group(1) if s else '-'}: {text[:25]}")
# check 2027 columns (col ~63+ = BK)
print("=== row3 BK..C (2027) ===")
for cell in re.findall(r"<c [^>]*r=\"[A-Z]+3\"[^>]*>.*?</c>", m.group(1)):
    ref = re.search(r"r=\"([A-Z]+)3\"", cell).group(1)
    col0 = 0
    for ch in ref:
        if ch<'A' or ch>'Z': break
        col0 = col0*26 + (ord(ch)-ord('A')+1)
    col0 -= 1
    if col0 < 62 or col0 > 68: continue
    s = re.search(r"s=\"(\d+)\"", cell)
    vm = re.search(r"<v>(\d+)</v>", cell)
    text = f"num:{vm.group(1)}" if vm else "?"
    print(f"  {ref}(col1={col0+1}) style={s.group(1) if s else '-'}: {text}")
# styles check
st = z.read("xl/styles.xml").decode("utf-8")
xfs = re.findall(r"<xf [^>]*/?>", st)
print(f"total xf: {len(xfs)}")
# find xf 851 and 852
for i, xf in enumerate(xfs):
    if i in (851, 852):
        print(f"  xf[{i}]: {xf}")
z.close()
