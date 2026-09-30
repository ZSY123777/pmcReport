import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    sheet = sys.argv[2] if len(sys.argv) > 2 else "xl/worksheets/sheet10.xml"
    s = zipfile.ZipFile(path).read(sheet).decode("utf-8", errors="replace")
    n = 0
    for m in re.finditer("@", s):
        if n >= 8:
            break
        i = m.start()
        print(s[max(0, i - 40) : i + 40].replace("\n", " "))
        n += 1
    print("total @", s.count("@"))


if __name__ == "__main__":
    main()
