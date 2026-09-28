# -*- coding: utf-8 -*-
import re
import sys
import zipfile

PATH = sys.argv[1] if len(sys.argv) > 1 else r"d:\new\pmcReport\pva-service\target\bn-buyer-check.xlsx"
PN = sys.argv[2] if len(sys.argv) > 2 else "100-0364"


def sheet_with_pn(z, pn):
    for name in z.namelist():
        if not name.startswith("xl/worksheets/sheet") or not name.endswith(".xml"):
            continue
        xml = z.read(name).decode("utf-8", "replace")
        if pn in xml:
            return name, xml
    return None, None


def cell_xml(xml, ref):
    m = re.search(rf"<c r=\"{ref}\"[^>]*(?:/>|>.*?</c>)", xml, re.S)
    return m.group(0)[:200] if m else None


with zipfile.ZipFile(PATH) as z:
    name, xml = sheet_with_pn(z, PN)
    print("sheet", name, "pn", PN)
    if not xml:
        sys.exit(1)
    # find row with PN in D col - search shared strings heavy; grep row refs near pn in xml
    for m in re.finditer(rf'<row r="(\d+)"[^>]*>.*?{re.escape(PN)}', xml, re.S):
        start = int(m.group(1))
        print("block starts row", start)
        for dr in range(start, start + 25):
            print(dr, "B", cell_xml(xml, f"B{dr}"), "D", cell_xml(xml, f"D{dr}"))
        break
    else:
        print("PN row not found")
