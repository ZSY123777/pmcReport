# -*- coding: utf-8 -*-
"""Post-export checks on 瓶颈汇总 (first worksheet in integrate export)."""
import re
import sys
import zipfile
from collections import Counter
from xml.etree import ElementTree as ET

PATH = sys.argv[1] if len(sys.argv) > 1 else r"d:\new\pmcReport\pva-service\target\bn-buyer-check.xlsx"
SHEET_NAME = sys.argv[2] if len(sys.argv) > 2 else "\u9700\u6c42\u6c47\u603b"
NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
REL_NS = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"


def load_sheet_xml(z, sheet_name):
    with z.open("xl/workbook.xml") as f:
        wb = ET.parse(f)
    rid = None
    for sh in wb.findall(".//m:sheet", NS):
        if sh.get("name") == sheet_name:
            rid = sh.get(REL_NS)
            break
    if not rid:
        names = [sh.get("name") for sh in wb.findall(".//m:sheet", NS)]
        raise SystemExit(f"sheet {sheet_name!r} not in {names[:12]}")
    with z.open("xl/_rels/workbook.xml.rels") as f:
        rels = ET.parse(f)
    target = None
    for rel in rels.findall(".//{http://schemas.openxmlformats.org/package/2006/relationships}Relationship"):
        if rel.get("Id") == rid:
            target = "xl/" + rel.get("Target").lstrip("/")
            break
    return z.read(target).decode("utf-8")


def inline_text(cell_xml):
    m = re.search(r"<is><t>([^<]*)</t></is>", cell_xml)
    return m.group(1) if m else ""


def cell_in_row(row_xml, col_letter):
    m = re.search(rf'<c r="{col_letter}(\d+)"[^>]*(?:/>|>.*?</c>)', row_xml, re.S)
    if not m:
        return None
    return m.group(0)


def main():
    with zipfile.ZipFile(PATH) as z:
        xml = load_sheet_xml(z, SHEET_NAME)

    merges = re.findall(r'<mergeCell ref="([^"]+)"', xml)
    keys = Counter(merges)
    dup = [k for k, n in keys.items() if n > 1]
    b_merges = [m for m in merges if m.startswith("B") and ":" in m]
    print("merge regions total", len(merges), "B vertical", len(b_merges), "dup", dup)

    # blocks: row 8+ where A col has PN pattern
    rows = re.findall(r'<row r="(\d+)"[^>]*>(.*?)</row>', xml, re.S)
    row_map = {int(r): body for r, body in rows}

    def col_a(row):
        c = cell_in_row(row_map.get(row, ""), "A")
        return inline_text(c) if c else ""

    def col_b(row):
        c = cell_in_row(row_map.get(row, ""), "B")
        return inline_text(c) if c else ""

    blocks = []
    r = 8
    max_r = max(row_map) if row_map else 8
    while r <= max_r:
        pn = col_a(r)
        if pn and re.match(r"\d{3}-\d+", pn):
            end = r
            for dr in range(r + 1, min(r + 200, max_r + 1)):
                if col_a(dr) and col_a(dr) != pn and dr > r + 2:
                    end = dr - 1
                    break
                end = dr
            buyer = col_b(r)
            blocks.append((r, end, pn, buyer))
            r = end + 1
        else:
            r += 1

    print("material blocks", len(blocks))
    overlap_b = 0
    filter_ok = 0
    filter_bad = 0
    for first, last, pn, buyer in blocks:
        if last <= first:
            continue
        ref = f"B{first}:B{last}"
        if ref not in merges:
            overlap_b += 1
        if not buyer:
            continue
        sub_ok = 0
        sub_miss = 0
        for dr in range(first, last + 1):
            b = col_b(dr)
            if b == buyer:
                sub_ok += 1
            elif b:
                sub_miss += 1
        if sub_miss == 0 and sub_ok == last - first + 1:
            filter_ok += 1
        else:
            filter_bad += 1
            if filter_bad <= 5:
                print("filter issue", pn, first, last, "buyer", buyer, "ok", sub_ok, "other", sub_miss)

    print("blocks missing B merge", overlap_b)
    print("filter-ready blocks", filter_ok, "issues", filter_bad)
    if dup:
        sys.exit(1)
    if filter_bad > 0:
        sys.exit(2)
    print("OK export + filter substrate")


if __name__ == "__main__":
    main()
