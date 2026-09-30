import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1] if len(sys.argv) > 1 else "target/bn-admin-export.xlsx")
    s = zipfile.ZipFile(path).read("xl/styles.xml").decode("utf-8")
    print("has cellStyles", "cellStyles" in s)
    m = re.search(r'<cellStyleXfs count="(\d+)"', s)
    print("cellStyleXfs count", m.group(1) if m else "NONE")
    m = re.search(r'<cellXfs count="(\d+)"', s)
    print("cellXfs count", m.group(1) if m else "NONE")
    idx = s.find("cellStyleXfs")
    if idx >= 0:
        print(s[idx : idx + 500])
    idx = s.rfind("</cellXfs>")
    if idx >= 0:
        print("after cellXfs", s[idx : idx + 200])


if __name__ == "__main__":
    main()
