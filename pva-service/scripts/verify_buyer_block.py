# -*- coding: utf-8 -*-
"""Check part block: B column merged and every row has same buyer (filter-ready)."""
import sys
from openpyxl import load_workbook

PN = sys.argv[1] if len(sys.argv) > 1 else "100-0364"
PATH = sys.argv[2] if len(sys.argv) > 2 else r"d:\new\pmcReport\pva-service\target\bn-buyer-check.xlsx"
SHEET = sys.argv[3] if len(sys.argv) > 3 else "瓶颈汇总"

wb = load_workbook(PATH, read_only=True, data_only=True)
ws = wb[SHEET]
for r in range(8, ws.max_row + 1):
    d = ws.cell(r, 4).value
    if d and str(d).strip() == PN:
        buyer = ws.cell(r, 2).value
        end = r
        for dr in range(r + 1, min(r + 120, ws.max_row + 1)):
            if ws.cell(dr, 4).value and str(ws.cell(dr, 4).value).strip() != PN:
                if ws.cell(dr, 14).value in (None, "") and ws.cell(dr, 19).value in (
                    "总需求",
                    "到料计划-",
                    None,
                ):
                    pass
            # stop at next block header with new PN on identity row
            if dr > r + 3 and ws.cell(dr, 4).value and str(ws.cell(dr, 4).value) != PN:
                t = ws.cell(dr, 19).value
                if t in ("分配前", "分配后", None) and ws.cell(dr, 2).value == buyer:
                    end = dr - 1
                    break
            end = dr
            if dr - r > 100:
                break
        ok = 0
        miss = 0
        for dr in range(r, end + 1):
            b = ws.cell(dr, 2).value
            if buyer and b and str(b).strip() == str(buyer).strip():
                ok += 1
            elif ws.cell(dr, 14).value or ws.cell(dr, 19).value:
                miss += 1
                print("missing B row", dr, "model", ws.cell(dr, 14).value)
        print("PN", PN, "start", r, "end", end, "buyer", buyer, "rows_ok", ok, "rows_miss", miss)
        break
else:
    print("PN not found", PN)
wb.close()
