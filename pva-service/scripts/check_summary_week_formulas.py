# -*- coding: utf-8 -*-
import zipfile
import re
from openpyxl import load_workbook

PATH = r"d:\new\pmcReport\pva-service\target\verify-export.xlsx"
SHEET = "\u9700\u6c42\u6c47\u603b"

wb = load_workbook(PATH, read_only=True, data_only=False)
ws = wb[SHEET]
# row 8-9 first block alloc before/after, week cols from 20
formulas = 0
values = 0
for row in (8, 9, 10, 11):
    for col in range(20, min(28, ws.max_column + 1)):
        c = ws.cell(row, col)
        if c.value and str(c.value).startswith("="):
            formulas += 1
            if formulas <= 3:
                print("R", row, "C", col, str(c.value)[:80])
        elif c.value not in (None, "", 0):
            values += 1
            print("VAL R", row, "C", col, c.value)
print("formula cells sample", formulas, "nonzero values", values)

wb2 = load_workbook(PATH, read_only=True, data_only=True)
ws2 = wb2[SHEET]
nz = 0
for row in (8, 9):
    for col in range(20, 28):
        v = ws2.cell(row, col).value
        if v not in (None, "", 0):
            nz += 1
print("cached nonzero (data_only) rows 8-9 weeks:", nz)
wb.close()
wb2.close()
