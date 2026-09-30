import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    bad_xlpm = 0
    shared = 0
    empty_f = 0
    long_f = 0
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            if "_xlpm.&quot;" in s or '_xlpm."2' in s:
                bad_xlpm += 1
                print("bad xlpm in", n)
            if re.search(r'<f[^>]*\bt="shared"', s):
                shared += 1
            if "<f/>" in s:
                empty_f += 1
            for m in re.finditer(r"<f[^>]*>(.*?)</f>", s, re.DOTALL):
                body = m.group(1).replace("&amp;", "&")
                if len(body) > 8192:
                    long_f += 1
                    print("long formula", n, len(body))
                    break
    print("bad_xlpm_sheets", bad_xlpm, "shared", shared, "empty_f", empty_f, "long_f", long_f)


if __name__ == "__main__":
    main()
