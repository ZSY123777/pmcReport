import re
import sys
import zipfile

row = int(sys.argv[3])
s = zipfile.ZipFile(sys.argv[1]).read(f"xl/worksheets/sheet{sys.argv[2]}.xml").decode("utf-8", errors="replace")
for m in re.finditer(r'<c r="([^"]+)"[^>]*>.*?</c>', s, re.DOTALL):
    addr = m.group(1)
    i = 0
    while i < len(addr) and addr[i].isalpha():
        i += 1
    if int(addr[i:]) != row:
        continue
    cell = m.group(0)
    if "<f" not in cell:
        continue
    fm = re.search(r"<f[^>]*>(.*?)</f>", cell, re.DOTALL)
    if not fm:
        continue
    body = fm.group(1).replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
    print(addr, "array" if 't="array"' in cell else "normal", "len", len(body))
    print(body[:1200])
    print("---")
