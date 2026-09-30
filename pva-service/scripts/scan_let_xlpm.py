import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    let = 0
    bad = 0
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            for m in re.finditer(r"<f[^>]*>(.*?)</f>", s, re.DOTALL):
                body = m.group(1).replace("&amp;", "&").replace("&lt;", "<")
                if "LET(" in body.upper() or "_XLFN.LET(" in body.upper():
                    let += 1
                    if "_xlpm." not in body:
                        bad += 1
                        if bad <= 3:
                            print("missing _xlpm in", n, body[:100])
    print("LET formulas", let, "missing _xlpm", bad)


if __name__ == "__main__":
    main()
