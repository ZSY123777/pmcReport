import re
import sys
import zipfile
from pathlib import Path


def col_row(addr: str):
    m = re.match(r"([A-Z]+)(\d+)", addr)
    if not m:
        return None, None
    return m.group(1), int(m.group(2))


def scan_sheet(name: str, s: str) -> list[str]:
    issues = []
    row_nums = set(int(m.group(1)) for m in re.finditer(r'<row r="(\d+)"', s))
    for m in re.finditer(r'<c r="([^"]+)"', s):
        addr = m.group(1)
        c, r = col_row(addr)
        if r and r not in row_nums:
            issues.append(f"cell {addr} row missing")
            if len(issues) > 20:
                return issues
    for m in re.finditer(r'<mergeCell ref="([^"]+)"', s):
        ref = m.group(1)
        if ":" in ref:
            a, b = ref.split(":", 1)
            _, r1 = col_row(a)
            _, r2 = col_row(b)
            if r1 and r1 not in row_nums:
                issues.append(f"merge {ref} row missing")
    if "<row" in s and "</row>" not in s:
        issues.append("unclosed row")
    return issues


def main() -> None:
    path = Path(sys.argv[1])
    with zipfile.ZipFile(path) as z:
        for n in sorted(z.namelist()):
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            iss = scan_sheet(n, s)
            if iss:
                print(n, iss[:5])


if __name__ == "__main__":
    main()
