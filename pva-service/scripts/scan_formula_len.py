import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    mx = 0
    addr = ""
    sn = ""
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            for m in re.finditer(r'<c r="([^"]+)"[^>]*>.*?<f[^>]*>(.*?)</f>', s, re.DOTALL):
                body = m.group(2)
                logical = body.replace("&amp;", "&").replace("&lt;", "<")
                if len(logical) > mx:
                    mx = len(logical)
                    addr = m.group(1)
                    sn = n
    print("max formula len", mx, "at", sn, addr)


if __name__ == "__main__":
    main()
