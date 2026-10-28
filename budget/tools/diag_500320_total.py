# -*- coding: utf-8 -*-
import re
import zipfile
from datetime import datetime

import openpyxl

PATH = r"d:\new\pmcReport\budget\tools\test20261022.xlsx"
BENCHMARK = datetime(2026, 10, 22).date()

wb = openpyxl.load_workbook(PATH, data_only=False)
ws = wb["投产明细（填写）"]
item_col = 13
total_col = 14

weeks = []
for c in range(15, 62):
    h = ws.cell(3, c).value
    if isinstance(h, datetime) and h.year == 2026:
        weeks.append((c, h.date()))

def num(v):
    if v is None or v == "" or v == "-":
        return None
    if isinstance(v, (int, float)):
        return float(v)
    return None

# row 5 RI values by date
ri = {}
for c, d in weeks:
    n = num(ws.cell(5, c).value)
    if n is not None:
        ri[d] = n

cycle = -4  # row 6 K6
po_sum = 0
po_parts = []
for i, (c, d) in enumerate(weeks):
    src_i = i + cycle
    if src_i < 0 or src_i >= len(weeks):
        continue
    src_d = weeks[src_i][1]
    if src_d <= BENCHMARK:
        n = ri.get(src_d)
        if n is not None:
            po_sum += n
            po_parts.append((d, src_d, n))

print("RI by date:", ri, "sum", sum(ri.values()))
print("Page-like PO sum (past RI shifted cycle=-4):", po_sum, po_parts)
for r, name in [(4, "PI"), (5, "RI"), (6, "PO")]:
    print(name, "Total cell", ws.cell(r, total_col).value)

# cached values from xml row 6
z = zipfile.ZipFile(PATH)
xml = z.read("xl/worksheets/sheet4.xml").decode("utf-8")
row6 = re.search(r'<row r="6"[^>]*>(.*?)</row>', xml, re.S)
if row6:
    for m in re.finditer(r'<c r="([A-Z]+)6"[^>]*>(.*?)</c>', row6.group(1), re.S):
        ref = m.group(1)
        body = m.group(2)
        if "<v>" not in body and "<f>" not in body:
            continue
        col = openpyxl.utils.column_index_from_string(re.sub(r"\d+", "", ref))
        if col < 15 or col > 61:
            continue
        h = ws.cell(3, col).value
        vm = re.search(r"<v>([^<]+)</v>", body)
        v = vm.group(1) if vm else "?"
        has_f = "<f" in body
        if vm or has_f:
            print(f"  PO xml {ref} date={h} f={has_f} v={v}")

wb.close()
z.close()
