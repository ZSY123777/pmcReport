#!/usr/bin/env python3
"""Sanity check inventory xlsm export: headers, columns, VBA, content types."""
from __future__ import annotations

import re
import sys
import zipfile
from pathlib import Path

REQUIRED_HEADERS = [
    "工厂", "物料号", "物料描述", "仓库", "数量", "价值", "项目",
    "物料归属", "公用/专用", "消耗规则", "项目号",
]


def read_shared_strings(z: zipfile.ZipFile) -> list[str]:
    if "xl/sharedStrings.xml" not in z.namelist():
        return []
    xml = z.read("xl/sharedStrings.xml").decode("utf-8")
    return re.findall(r"<t[^>]*>([^<]*)</t>", xml)


def cell_text(cell_xml: str, shared: list[str]) -> str:
    m = re.search(r't="s"[^>]*><v>(\d+)</v>', cell_xml)
    if m:
        idx = int(m.group(1))
        return shared[idx] if 0 <= idx < len(shared) else ""
    m = re.search(r't="inlineStr"[^>]*><is><t[^>]*>([^<]*)</t>', cell_xml)
    if m:
        return m.group(1)
    m = re.search(r"><v>([^<]+)</v>", cell_xml)
    return m.group(1) if m else ""


def col_letters(ref: str) -> str:
    return re.match(r"([A-Z]+)", ref).group(1) if ref else ""


def main() -> int:
    path = Path(sys.argv[1] if len(sys.argv) > 1 else "target/test-export.xlsm")
    if not path.exists():
        print("MISSING", path)
        return 1
    print("file", path, "bytes", path.stat().st_size)
    with zipfile.ZipFile(path) as z:
        ct = z.read("[Content_Types].xml").decode("utf-8")
        overrides = re.findall(r'Override PartName="([^"]+)"', ct)
        dups = {p for p in overrides if overrides.count(p) > 1}
        print("bin_defaults", ct.count('Extension="bin"'))
        print("override_dups", sorted(dups))
        print("has_vba", "xl/vbaProject.bin" in z.namelist())
        print("has_vml", "xl/drawings/vmlDrawing1.vml" in z.namelist())
        print("sheets_in_workbook", re.findall(
            r'name="([^"]+)"', z.read("xl/workbook.xml").decode("utf-8")))
        shared = read_shared_strings(z)
        print("shared_strings", len(shared))
        sheet1 = z.read("xl/worksheets/sheet1.xml").decode("utf-8")
        print("sheet1_bytes", len(sheet1))
        print("row_count", len(re.findall(r"<row ", sheet1)))
        print("cell_count", len(re.findall(r"<c ", sheet1)))
        print("dataValidation", "dataValidation" in sheet1)
        dv_idx = sheet1.find("<dataValidations")
        ld_idx = sheet1.find("<legacyDrawing")
        if dv_idx >= 0 and ld_idx >= 0 and dv_idx > ld_idx:
            print("ERROR dataValidations after legacyDrawing (Excel will repair and wipe data)")
            return 2
        # header row is Excel row 3 -> r="3"
        header_cells = re.findall(r'<c r="([A-Z]+\d+)"[^>]*(?:/>|>.*?</c>)', sheet1)
        row3 = [c for c in header_cells if c.endswith("3")]
        print("header_cells_row3", len(row3))
        header_texts = []
        for cell_xml in re.findall(r'<c r="[A-Z]+3"[^>]*(?:/>|>.*?</c>)', sheet1):
            header_texts.append(cell_text(cell_xml, shared))
        header_texts = [t for t in header_texts if t]
        print("header_sample", header_texts[:12])
        missing = [h for h in REQUIRED_HEADERS if h not in shared and h not in sheet1]
        print("missing_required_headers", missing)
        if "xl/sharedStrings.xml" in z.namelist() and "sharedStrings.xml" not in ct:
            print("ERROR sharedStrings.xml not registered in [Content_Types].xml")
            return 2
        sheet_parts = [p for p in z.namelist() if p.startswith("xl/worksheets/sheet") and p.endswith(".xml")]
        for part in sheet_parts:
            override = "/" + part
            if override not in ct:
                print("ERROR worksheet not registered in [Content_Types].xml:", override)
                return 2
        # first data row col A-G
        data_cols = {}
        for cell_xml in re.findall(r'<c r="([A-Z]+)4"[^>]*(?:/>|>.*?</c>)', sheet1):
            ref = re.search(r'r="([A-Z]+)4"', cell_xml)
            if ref:
                data_cols[ref.group(1)] = cell_text(cell_xml, shared)
        print("row4_cols", sorted(data_cols.keys())[:15], "count", len(data_cols))
        if missing:
            return 2
        if len(row3) < 20:
            print("FAIL too few header columns", len(row3))
            return 3
        if len(data_cols) < 5:
            print("WARN no data row (API may return 0 rows without login); headers OK")
        else:
            print("data_row4_cols", len(data_cols))
    print("OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
