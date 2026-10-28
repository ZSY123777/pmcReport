# -*- coding: utf-8 -*-
"""Locate 付海飞 / 500320-6 / 光学 Real Input and inspect period cells."""
import openpyxl
from openpyxl.utils import get_column_letter
from datetime import datetime

PATH = r"d:\new\pmcReport\budget\tools\test20261022.xlsx"
BENCHMARK = datetime(2026, 10, 22).date()
TARGET = {
    "code": "500320-6",
    "batch": "1000",
    "line": "lab",
    "stage": "光学",
    "item": "real input",
}

wb = openpyxl.load_workbook(PATH, data_only=False)
ws = wb["投产明细（填写）"]

headers = {}
for c in range(1, 25):
    h = ws.cell(3, c).value
    if h:
        headers[c] = str(h).strip()
print("Row3 headers:", headers)

item_col = next(c for c, h in headers.items() if h.lower() == "item")
weeks = []
for c in range(item_col + 1, 115):
    v = ws.cell(3, c).value
    if isinstance(v, datetime) and v.day in (1, 8, 15, 22):
        weeks.append((c, v.date()))

matches = []
for r in range(4, ws.max_row + 1):
    pc = ws.cell(r, 3).value
    if pc is None or str(pc).strip() == "":
        break
    code = str(ws.cell(r, 7).value or "").strip()
    batch = str(ws.cell(r, 8).value or "").strip()
    line = str(ws.cell(r, 9).value or "").strip().lower()
    stage = str(ws.cell(r, 10).value or "").strip()
    item = str(ws.cell(r, item_col).value or "").strip().lower()
    pname = str(ws.cell(r, 7).value or "")[:40]
    if code != TARGET["code"]:
        continue
    if TARGET["item"] not in item:
        continue
    if TARGET["stage"] not in stage and "opt" not in stage.lower():
        continue
    matches.append(r)
    print(f"\n=== MATCH row {r} ===")
    print(f"  PC={pc!r} project={pname!r} code={code} batch={batch} line={line} stage={stage!r} item={item!r}")
    # 2027-02-01 col
    for c, d in weeks:
        if d.year >= 2027 and d.month == 2 and d.day == 1:
            cell = ws.cell(r, c)
            print(
                f"  {get_column_letter(c)}{r} date={d}: value={cell.value!r} type={cell.data_type} fmt={cell.number_format!r}"
            )
    # count future non-blank
    nf = nz = nn = 0
    for c, d in weeks:
        if d <= BENCHMARK:
            continue
        cell = ws.cell(r, c)
        if cell.data_type == "f":
            nf += 1
        elif cell.value is None or cell.value == "" or cell.value == "-":
            pass
        elif isinstance(cell.value, (int, float)) and cell.value == 0:
            nz += 1
            if nz <= 5:
                print(f"  future ZERO {get_column_letter(c)}{r} {d}")
        elif cell.value is not None:
            nn += 1
            if nn <= 5:
                print(f"  future VAL {get_column_letter(c)}{r} {d} = {cell.value!r}")
    print(f"  future stats: formula={nf} zero={nz} other={nn}")

if not matches:
    print("No match — scan by code only:")
    for r in range(4, min(ws.max_row, 5000)):
        if str(ws.cell(r, 7).value or "").strip() == TARGET["code"]:
            print(r, ws.cell(r, item_col).value, ws.cell(r, 10).value, ws.cell(r, 3).value)

wb.close()
