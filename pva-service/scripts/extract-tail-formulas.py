import re
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

p = Path(r"d:\new\pmcReport\pva-service\docs\samples\bn-summary-ref-tail.xlsm")
ns = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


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
        if sh.get("name", "").strip() == "8DR8 TRO,Sipho,Ara T,666":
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

    target_row = None
    for row in root.findall(".//m:sheetData/m:row", ns):
        rnum = int(row.get("r"))
        for c in row.findall("m:c", ns):
            ref = c.get("r", "")
            if not ref.startswith("I"):
                continue
            if cell_val(c) == "100-0021":
                target_row = rnum
                break
        if target_row:
            break
    print("PN row", target_row)
    headers = {}
    for row in root.findall(".//m:sheetData/m:row", ns):
        if int(row.get("r")) != 2:
            continue
        for c in row.findall("m:c", ns):
            col = col_num(c.get("r"))
            val = cell_val(c)
            if val:
                headers[col] = val.replace("\n", " ")
        break
    tail_keys = ("缺料", "包装", "起订", "L/T", "补单", "齐套", "下单")
    tail_cols = sorted(c for c, h in headers.items() if any(k in h for k in tail_keys))
    print("headers:")
    for c in tail_cols:
        print(f"  col{c}: {headers[c]}")
    main_row = target_row
    for row in root.findall(".//m:sheetData/m:row", ns):
        if int(row.get("r")) != main_row:
            continue
        for c in row.findall("m:c", ns):
            col = col_num(c.get("r"))
            if col not in tail_cols:
                continue
            f = c.find("m:f", ns)
            val = cell_val(c)
            h = headers.get(col, "?")
            if f is not None and f.text:
                print(f"\n=== {h} (col {col}) ===\n{f.text}")
            elif val is not None:
                print(f"\n=== {h} (col {col}) VALUE ===\n{val}")
        break
