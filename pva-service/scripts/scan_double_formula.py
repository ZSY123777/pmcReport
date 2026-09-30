import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    with zipfile.ZipFile(path) as z:
        for n in sorted(z.namelist()):
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            bad = []
            for m in re.finditer(r"<c r=\"([^\"]+)\"[^>]*>.*?</c>", s, re.DOTALL):
                cell = m.group(0)
                if len(re.findall(r"<f\\b", cell)) > 1:
                    bad.append(m.group(1))
                    if len(bad) >= 5:
                        break
            if bad:
                print(n, "multi-f cells", bad)


if __name__ == "__main__":
    main()
