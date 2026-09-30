import glob
import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(glob.glob(str(Path.home() / "Downloads/*20260929150207*.xlsx"))[0])
    print("FILE", path)
    with zipfile.ZipFile(path) as z:
        for n in sorted(z.namelist()):
            if not n.startswith("xl/worksheets/sheet") or not n.endswith(".xml"):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            m = re.search(r'<dimension[^>]*ref="([^"]+)"', s)
            print(n, "dim", m.group(1) if m else "?")

        bad = []
        for n in z.namelist():
            if not (n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
                continue
            s = z.read(n).decode("utf-8", errors="replace")
            for fm in re.finditer(r"<f[^>]*>(.*?)</f>", s, re.DOTALL):
                body = fm.group(1)
                if "<" in body.replace("&lt;", ""):
                    bad.append((n, body[:120]))
                    if len(bad) >= 8:
                        break
            if len(bad) >= 8:
                break
        print("unescaped < in formula bodies:", len(bad))
        for b in bad[:5]:
            print(" ", b)

        # compare raw zip integrity
        badzip = z.testzip()
        print("zip testzip:", badzip)


if __name__ == "__main__":
    main()
