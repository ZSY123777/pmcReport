import re
import zipfile
from pathlib import Path

DOWN = Path(r"C:\Users\eva.zhan\Downloads")
for p in DOWN.glob("*10.22*.xlsx"):
    if "填0" not in p.name or "损坏" in p.name:
        continue
    if p.stat().st_size < 9_000_000:
        continue
    with zipfile.ZipFile(p) as z:
        full = z.read("xl/worksheets/sheet4.xml").decode("utf-8")
    print("file", p.name, "size", p.stat().st_size)
    print("head ok", full.startswith("<?xml") and "worksheet" in full[:800])
    m = re.search(r'<c r="CK66"[^>]*>.*?</c>', full)
    print("CK66", m.group(0) if m else "none")
    break
