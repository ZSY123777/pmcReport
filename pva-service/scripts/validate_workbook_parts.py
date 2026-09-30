import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    with zipfile.ZipFile(path) as z:
        names = set(z.namelist())
        ct = z.read("[Content_Types].xml").decode("utf-8")
        overrides = re.findall(r'PartName="([^"]+)"', ct)
        missing_ct = []
        for part in overrides:
            p = part.lstrip("/")
            if p not in names:
                missing_ct.append(p)
        print("Content_Types overrides missing files:", missing_ct)

        wb = z.read("xl/workbook.xml").decode("utf-8")
        rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8")
        rel_map = {}
        for m in re.finditer(r'Id="(rId\d+)"[^>]*Target="([^"]+)"', rels):
            rel_map[m.group(1)] = m.group(2)
        for m in re.finditer(r'<sheet[^>]+name="([^"]+)"[^>]+r:id="(rId\d+)"', wb):
            name, rid = m.group(1), m.group(2)
            tgt = rel_map.get(rid)
            if not tgt:
                print("sheet missing rel", name, rid)
                continue
            resolved = "xl/" + tgt if not tgt.startswith("/") else tgt.lstrip("/")
            if resolved not in names:
                print("sheet target missing", name, resolved)

        for n in sorted(names):
            if n.endswith(".xml") and not n.startswith("_"):
                raw = z.read(n)
                if raw.startswith(b"\xef\xbb\xbf"):
                    print("BOM in", n)
                if b"\x00" in raw:
                    print("NUL in", n)


if __name__ == "__main__":
    main()
