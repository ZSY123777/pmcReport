import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    mx = 0
    addr = ""
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            for m in re.finditer(r"<f[^>]*>(.*?)</f>", s, re.DOTALL):
                body = m.group(1)
                if len(body) > mx:
                    mx = len(body)
                    addr = n
    print("max formula xml body len", mx, "in", addr)


if __name__ == "__main__":
    main()
