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
            at_in_f = 0
            samples = []
            for m in re.finditer(r"<f[^>]*>(.*?)</f>", s, re.DOTALL):
                body = m.group(1).replace("&amp;", "&").replace("&lt;", "<")
                if "@" in body:
                    at_in_f += body.count("@")
                    if len(samples) < 3:
                        samples.append(body[:160])
            if at_in_f:
                print(n, "at in formula bodies", at_in_f)
                for x in samples:
                    print("  ", x[:120])


if __name__ == "__main__":
    main()
