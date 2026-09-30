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
            c_open = len(re.findall(r"<c ", s))
            c_close = s.count("</c>")
            f_open = len(re.findall(r"<f", s))
            double_f = len(re.findall(r"<f[^>]*>.*<f", s))
            if c_open != c_close or double_f:
                print(n, "c_open", c_open, "c_close", c_close, "double_f", double_f)


if __name__ == "__main__":
    main()
