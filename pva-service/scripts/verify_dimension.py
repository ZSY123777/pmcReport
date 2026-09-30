import re
import sys
import zipfile
from pathlib import Path


def col_idx(letters: str) -> int:
    n = 0
    for ch in letters:
        n = n * 26 + (ord(ch) - ord("A") + 1)
    return n


def col_letters(n: int) -> str:
    s = ""
    while n > 0:
        n, r = divmod(n - 1, 26)
        s = chr(r + ord("A")) + s
    return s


def main() -> None:
    path = Path(sys.argv[1])
    with zipfile.ZipFile(path) as z:
        for n in sorted(z.namelist()):
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            dm = re.search(r'<dimension[^>]*ref="([^"]+)"', s)
            if not dm:
                continue
            ref = dm.group(1)
            max_c = max_r = 0
            for m in re.finditer(r'<c r="([A-Z]+)(\d+)"', s):
                c = col_idx(m.group(1))
                r = int(m.group(2))
                max_c = max(max_c, c)
                max_r = max(max_r, r)
            if not max_c:
                continue
            expect = f"A1:{col_letters(max_c)}{max_r}"
            if ref != expect and ref.split(":")[-1] != f"{col_letters(max_c)}{max_r}":
                print(n, "dim", ref, "expected end", f"{col_letters(max_c)}{max_r}")


if __name__ == "__main__":
    main()
