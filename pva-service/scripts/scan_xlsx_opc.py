"""Quick OPC sanity scan for bottleneck xlsx exports."""
import glob
import re
import sys
import zipfile
from collections import Counter
from pathlib import Path


def scan(path: Path) -> int:
    issues = []
    print("FILE", path, "size", path.stat().st_size)
    with zipfile.ZipFile(path) as z:
        names = set(z.namelist())
        print("entries", len(names))
        for key in (
            "[Content_Types].xml",
            "xl/_rels/workbook.xml.rels",
            "xl/workbook.xml",
            "xl/calcChain.xml",
            "xl/theme/theme1.xml",
        ):
            print(f"  {key}: {'YES' if key in names else 'NO'}")

        ct = z.read("[Content_Types].xml").decode("utf-8", errors="replace")
        rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8", errors="replace")
        wb = z.read("xl/workbook.xml").decode("utf-8", errors="replace")

        has_calc_file = "xl/calcChain.xml" in names
        has_calc_ct = "calcChain" in ct
        has_calc_rel = bool(re.search(r"calcChain", rels))
        if has_calc_file != has_calc_ct or has_calc_file != has_calc_rel:
            issues.append(
                f"calcChain mismatch file={has_calc_file} ct={has_calc_ct} rel={has_calc_rel}"
            )

        has_theme_file = "xl/theme/theme1.xml" in names
        has_theme_ct = "theme1.xml" in ct
        has_theme_rel = "theme/theme1.xml" in rels
        if has_theme_file != has_theme_ct or has_theme_file != has_theme_rel:
            issues.append(
                f"theme mismatch file={has_theme_file} ct={has_theme_ct} rel={has_theme_rel}"
            )

        rel_ids = re.findall(r'Id="(rId\d+)"', rels)
        dups = [k for k, v in Counter(rel_ids).items() if v > 1]
        if dups:
            issues.append("duplicate rel Ids: " + ",".join(dups))

        sheet_rids = re.findall(r'r:id="(rId\d+)"', wb)
        rel_id_set = set(rel_ids)
        missing = [i for i in sheet_rids if i not in rel_id_set]
        if missing:
            issues.append(f"workbook sheet rIds missing in rels: {missing[:8]}")

        # worksheet rels vs workbook sheets
        for sn in sorted(n for n in names if re.match(r"xl/worksheets/sheet\d+\.xml", n)):
            m = re.match(r"xl/worksheets/sheet(\d+)\.xml", sn)
            rel_name = f"xl/worksheets/_rels/sheet{m.group(1)}.xml.rels"
            if rel_name not in names:
                continue
            srels = z.read(rel_name).decode("utf-8", errors="replace")
            for target in re.findall(r'Target="([^"]+)"', srels):
                resolved = f"xl/worksheets/{target.replace('../', '')}"
                if ".." in target:
                    resolved = "xl/" + target.replace("../", "")
                if resolved not in names and not target.startswith("http"):
                    issues.append(f"missing part {resolved} from {rel_name}")

        stale_a1 = 0
        formula_cached_v = 0
        bad_xml = 0
        for sn in sorted(n for n in names if n.startswith("xl/worksheets/sheet") and n.endswith(".xml")):
            raw = z.read(sn)
            if b"\x00" in raw:
                issues.append(f"NUL byte in {sn}")
            s = raw.decode("utf-8", errors="replace")
            if "<dimension ref=\"A1\"" in s and re.search(r'<c r="(?!A1")', s):
                stale_a1 += 1
            # formula with cached value (should be stripped on formula sheets)
            for m in re.finditer(r"<c r=\"([^\"]+)\"[^>]*>.*?</c>", s, re.DOTALL):
                cell = m.group(0)
                if "<f" in cell and "<v>" in cell:
                    formula_cached_v += 1
            try:
                import xml.etree.ElementTree as ET

                ET.fromstring(raw)
            except Exception as ex:
                bad_xml += 1
                if bad_xml <= 3:
                    issues.append(f"XML parse fail {sn}: {ex}")

        if stale_a1:
            issues.append(f"stale A1 dimension on {stale_a1} sheets")
        if formula_cached_v:
            print(f"  note: {formula_cached_v} cells with both <f> and <v> (may be OK on value-only sheets)")

    if issues:
        print("ISSUES:")
        for i in issues:
            print(" ", i)
        return 1
    print("OPC scan: OK (no structural issues found)")
    return 0


def main() -> None:
    if len(sys.argv) > 1:
        paths = [Path(p) for p in sys.argv[1:]]
    else:
        paths = [Path("target/bn-admin-export.xlsx")]
    code = 0
    for p in paths:
        if not p.is_file():
            hits = glob.glob(str(p))
            if not hits:
                print("missing", p)
                code = 2
                continue
            p = Path(hits[0])
        code = max(code, scan(p))
        print()
    sys.exit(code)


if __name__ == "__main__":
    main()
