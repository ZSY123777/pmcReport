import re
import sys
import zipfile
from pathlib import Path


def row_of(addr: str) -> int:
    i = 0
    while i < len(addr) and addr[i].isalpha():
        i += 1
    return int(addr[i:])


src, dst, sn, min_row = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3], int(sys.argv[4])
key = f"xl/worksheets/sheet{sn}.xml"

with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED) as zout:
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.filename == key:
            s = data.decode("utf-8")

            def repl_cell(m):
                cell = m.group(0)
                addr = m.group(1)
                if row_of(addr) >= min_row and "<f" in cell:
                    cell = re.sub(r"<f[^>]*>.*?</f>", "", cell, flags=re.DOTALL)
                return cell

            s = re.sub(r'<c r="([^"]+)"[^>]*>.*?</c>', repl_cell, s, flags=re.DOTALL)
            data = s.encode("utf-8")
        zout.writestr(info, data)
print("wrote", dst, "kept formulas above row", min_row)
