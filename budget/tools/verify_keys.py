import zipfile, re
p = r"d:\new\pmcReport\budget\tools\export_check10.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
# yield sheet = sheet6
xml = z.read("xl/worksheets/sheet6.xml").decode("utf-8")
m = re.search(r"<row r=\"4\"[^>]*>(.*?)</row>", xml, re.S)
print("=== yield row4 A,B,C,D ===")
for cell in re.findall(r"<c [^>]*r=\"([A-Z])4\"[^>]*>.*?</c>", m.group(1)):
    ref = cell[0] if isinstance(cell, str) else ""
for ref_letter in ["A","B","C","D"]:
    cm = re.search(rf"<c [^>]*r=\"{ref_letter}4\"[^>]*>(.*?)</c>", m.group(1))
    if cm:
        body = cm.group(1)
        tm = re.search(r"<t[^>]*>([^<]*)</t>", body)
        vm = re.search(r"<v>(\d+)</v>", body)
        text = ""
        if tm: text = tm.group(1)
        elif vm:
            idx = int(vm.group(1))
            text = strings[idx] if 0 <= idx < len(strings) else f"num:{idx}"
        print(f"  {ref_letter}4: {text[:50]}")
# detail sheet7 row4 B
xml7 = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m7 = re.search(r"<row r=\"4\"[^>]*>(.*?)</row>", xml7, re.S)
print("=== detail row4 A,B,C,D ===")
for ref_letter in ["A","B","C","D"]:
    cm = re.search(rf"<c [^>]*r=\"{ref_letter}4\"[^>]*>(.*?)</c>", m7.group(1))
    if cm:
        body = cm.group(1)
        tm = re.search(r"<t[^>]*>([^<]*)</t>", body)
        vm = re.search(r"<v>(\d+)</v>", body)
        text = ""
        if tm: text = tm.group(1)
        elif vm:
            idx = int(vm.group(1))
            text = strings[idx] if 0 <= idx < len(strings) else f"num:{idx}"
        print(f"  {ref_letter}4: {text[:50]}")
z.close()
