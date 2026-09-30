"""Swap selected parts from export into template shell; test Excel open externally."""
import sys
import zipfile
from pathlib import Path

TEMPLATE = Path(r"D:/new/pmcReport/pva-service/src/main/resources/bottleneck/bn-export-template.xlsx")


def build(out: Path, export: Path, swap: list[str]) -> None:
    with zipfile.ZipFile(TEMPLATE) as zt:
        base = {i.filename: zt.read(i.filename) for i in zt.infolist()}
    with zipfile.ZipFile(export) as ze:
        for name in swap:
            if name in ze.namelist():
                base[name] = ze.read(name)
            else:
                print("warn missing in export", name)
    with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED) as zout:
        for k, v in base.items():
            zout.writestr(k, v)
    print("wrote", out, "swapped", swap)


def main() -> None:
    export = Path(sys.argv[1])
    tag = sys.argv[2]
    swaps = {
        "styles": ["xl/styles.xml"],
        "workbook": ["xl/workbook.xml", "xl/_rels/workbook.xml.rels"],
        "sheets19": [f"xl/worksheets/sheet{i}.xml" for i in range(1, 10)],
        "allsheets": [n for n in zipfile.ZipFile(export).namelist()
                      if n.startswith("xl/worksheets/sheet") and n.endswith(".xml")],
        "strings": ["xl/sharedStrings.xml"],
        "theme": ["xl/theme/theme1.xml"],
        "content": ["[Content_Types].xml"],
    }
    swap = swaps[tag]
    build(Path(f"C:/temp/bn-hybrid-{tag}.xlsx"), export, swap)


if __name__ == "__main__":
    main()
