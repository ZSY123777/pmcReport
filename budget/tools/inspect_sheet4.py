import json
import re
import zipfile
from pathlib import Path

DOWN = Path(r"C:\Users\eva.zhan\Downloads")
src = next(p for p in DOWN.glob("*10.22*.xlsx") if p.stat().st_size > 10_000_000 and "填0" not in p.name)
cells = json.load(open(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_fill_cells_po.json", encoding="utf-8"))

def col_letter(n):
    s = ""
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s

refs = [f"{col_letter(c)}{r}" for r, c in cells[:5]]
with zipfile.ZipFile(src) as z:
    xml = z.read("xl/worksheets/sheet4.xml").decode("utf-8")
missing = []
for r, c in cells:
    ref = f"{col_letter(c)}{r}"
    pat = rf'<c r="{re.escape(ref)}"[^>]*?(?:/>|>.*?</c>)'
    m = re.search(pat, xml)
    if not m:
        missing.append(ref)
print("found", len(cells) - len(missing), "missing", len(missing))
if missing[:10]:
    print("missing sample", missing[:10])
ref = f"{col_letter(cells[0][1])}{cells[0][0]}"
m = re.search(rf'<c r="{re.escape(ref)}"[^>]*?(?:/>|>.*?</c>)', xml)
print("sample", ref, m.group(0)[:200] if m else "none")
