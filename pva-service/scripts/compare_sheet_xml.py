import re
import sys
import zipfile
from pathlib import Path


def stats(name: str, s: str) -> None:
    print(
        name,
        "len",
        len(s),
        "formulas",
        len(re.findall(r"<f\\b", s)),
        "array",
        len(re.findall(r't="array"', s)),
        "merge",
        len(re.findall(r"<mergeCell", s)),
        "outline",
        "outlineLevel" in s,
        "extLst",
        "<extLst" in s,
    )
    m = re.search(r"<dimension[^>]*ref=\"([^\"]+)\"", s)
    print("  dimension", m.group(1) if m else "?")
    for bad in ("<f/>", "t=\"shared\"", "si=\""):
        c = s.count(bad)
        if c:
            print("  BAD", bad, c)


def main() -> None:
    path = Path(sys.argv[1])
    with zipfile.ZipFile(path) as z:
        for n in sys.argv[2:]:
            key = n if n.endswith(".xml") else f"xl/worksheets/sheet{n}.xml"
            stats(key, z.read(key).decode("utf-8", errors="replace"))


if __name__ == "__main__":
    main()
