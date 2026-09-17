#!/usr/bin/env python3
"""Validate inventory xlsm sheet1.xml like Excel strict parser."""
from __future__ import annotations

import re
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def main() -> int:
    path = Path(sys.argv[1] if len(sys.argv) > 1 else "target/verify-export.xlsm")
    print("file", path, "bytes", path.stat().st_size if path.exists() else 0)
    if not path.exists():
        return 1
    errors: list[str] = []
    with zipfile.ZipFile(path) as z:
        ct = z.read("[Content_Types].xml").decode("utf-8")
        for part in z.namelist():
            if part.startswith("xl/worksheets/sheet") and part.endswith(".xml"):
                override = "/" + part
                if override not in ct:
                    errors.append(f"missing content type override: {override}")
        if "xl/sharedStrings.xml" in z.namelist() and "/xl/sharedStrings.xml" not in ct:
            errors.append("missing sharedStrings content type")

        sheet1 = z.read("xl/worksheets/sheet1.xml").decode("utf-8")
        dv = sheet1.find("<dataValidations")
        ld = sheet1.find("<legacyDrawing")
        sd = sheet1.find("</sheetData>")
        pm = sheet1.find("<pageMargins")
        af = sheet1.find("<autoFilter")
        if dv >= 0 and ld >= 0 and dv > ld:
            errors.append("dataValidations after legacyDrawing")
        if dv >= 0 and sd >= 0 and dv < sd:
            errors.append("dataValidations before sheetData end")
        if dv >= 0 and pm >= 0 and dv > pm:
            errors.append("dataValidations after pageMargins")
        if af >= 0 and dv >= 0 and af > dv:
            errors.append("autoFilter after dataValidations (invalid OOXML order)")

        try:
            ET.fromstring(sheet1)
            print("sheet1.xml: well-formed XML")
        except ET.ParseError as ex:
            errors.append(f"sheet1.xml parse error: {ex}")

        rows = re.findall(r'<row r="(\d+)"([^>]*)>(.*?)</row>', sheet1, re.S)
        print("rows", len(rows))
        for rnum, attrs, body in rows[:5]:
            print(f"  row {rnum} attrs={attrs.strip()[:80]} cells={body.count('<c ')}")
        row2 = [r for r in rows if r[0] == "2"]
        if row2:
            print("row2 body sample:", row2[0][2][:300])

        # OOXML child order snippet
        tail = sheet1[sheet1.find("</sheetData>") : sheet1.find("</worksheet>") + 12]
        print("after sheetData:", tail[:500])

    if errors:
        print("ERRORS:")
        for e in errors:
            print(" -", e)
        return 2
    print("OK")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
