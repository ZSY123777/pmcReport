import re
import sys
import zipfile
from pathlib import Path

sn = sys.argv[2] if len(sys.argv) > 2 else "12"
s = zipfile.ZipFile(sys.argv[1]).read(f"xl/worksheets/sheet{sn}.xml").decode("utf-8", errors="replace")
for m in re.finditer(r'<c r="([^"]+)"[^>]*>.*?</c>', s, re.DOTALL):
    cell = m.group(0)
    if 't="array"' not in cell:
        continue
    print("CELL", m.group(1))
    print(cell[:800])
    print("---")
    if m.start() > 500000:
        break
