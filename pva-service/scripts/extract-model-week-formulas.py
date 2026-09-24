import re
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

p = Path(r"d:\new\pmcReport\pva-service\docs\samples\bn-summary-ref-tail.xlsm")
ns = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
SHEET = "8DR8 TRO,Sipho,Ara T,666"
PN = "100-0021"


def col_num(ref: str) -> int:
    m = re.match(r"([A-Z]+)", ref)
    n = 0
    for c in m.group(1):
        n = n * 26 + ord(c) - 64
    return n


with zipfile.ZipFile(p) as z:
    rels = {
        r.get("Id"): "xl/" + r.get("Target").replace("xl/", "")
        for r in ET.fromstring(z.read("xl/_rels/workbook.xml.rels"))
    }
    wb = ET.fromstring(z.read("xl/workbook.xml"))
    rid = None
    for sh in wb.findall(".//m:sheets/m:sheet", ns):
        if sh.get("name", "").strip() == SHEET:
            rid = sh.get("{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id")
            break
    root = ET.fromstring(z.read(rels[rid]))
    sst = []
    sroot = ET.fromstring(z.read("xl/sharedStrings.xml"))
    for si in sroot.findall(".//m:si", ns):
        parts = [n.text or "" for n in si.findall(".//m:t", ns)]
        sst.append("".join(parts))

    def cell_val(c):
        t = c.get("t")
        v = c.find("m:v", ns)
        if v is None:
            return None
        if t == "s":
            return sst[int(v.text)]
        return v.text

    rows_by_num = {}
    for row in root.findall(".//m:sheetData/m:row", ns):
        rnum = int(row.get("r"))
        rows_by_num[rnum] = row

    main_row = None
    for rnum, row in rows_by_num.items():
        for c in row.findall("m:c", ns):
            if not c.get("r", "").startswith("I"):
                continue
            if cell_val(c) == PN:
                main_row = rnum
                break
        if main_row:
            break
    print("main_row", main_row)
    labels = {}
    for off in range(5):
        r = main_row + off
        row = rows_by_num.get(r)
        if not row:
            continue
        label = None
        for c in row.findall("m:c", ns):
            if c.get("r", "").startswith("Q"):
                label = cell_val(c)
                break
        labels[r] = label
        print(f"row {r} label={label!r}")

    sample_cols = ["S", "T", "U", "V"]
    for r in range(main_row, main_row + 5):
        label = labels.get(r, "?")
        row = rows_by_num.get(r)
        if not row:
            continue
        print(f"\n===== {label} row {r} =====")
        for c in row.findall("m:c", ns):
            ref = c.get("r", "")
            col = re.match(r"([A-Z]+)", ref)
            if not col or col.group(1) not in sample_cols:
                continue
            f = c.find("m:f", ns)
            val = cell_val(c)
            if f is not None and f.text:
                print(f"  {ref}: {f.text}")
            elif val:
                print(f"  {ref}: [val]{val}")
