import glob
import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path("target/bn-admin-export.xlsx")
    with zipfile.ZipFile(path) as z:
        names = set(z.namelist())
        for rel in sorted(n for n in names if n.endswith(".rels")):
            xml = z.read(rel).decode("utf-8", errors="replace")
            for m in re.finditer(r'<Relationship[^>]+Target="([^"]+)"', xml):
                t = m.group(1)
                if t.startswith("http"):
                    continue
                base = rel.rsplit("/", 1)[0] + "/"
                if t.startswith("/"):
                    resolved = t.lstrip("/")
                elif t.startswith("../"):
                    parts = base.rstrip("/").split("/")
                    up = t.count("../")
                    rest = t.replace("../", "")
                    resolved = "/".join(parts[: max(0, len(parts) - up)] + [rest])
                else:
                    resolved = base + t
                resolved = resolved.replace("//", "/")
                if resolved not in names:
                    print("MISSING", resolved, "from", rel, "target", t)


if __name__ == "__main__":
    main()
