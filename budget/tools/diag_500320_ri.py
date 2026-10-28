import openpyxl
from datetime import datetime

PATH = r"d:\new\pmcReport\budget\tools\test20261022.xlsx"
TARGET_CODE = "500320-6"
TARGET_DATE = datetime(2027, 2, 1).date()

wb = openpyxl.load_workbook(PATH, data_only=False)
ws = wb["投产明细（填写）"]

item_col = next(c for c in range(1, 40) if str(ws.cell(3, c).value or "").strip().lower() == "item")
code_col = None
for c in range(1, item_col):
    h = str(ws.cell(3, c).value or "").strip().lower()
    if "project" in h and "code" in h:
        code_col = c
        break
print("item_col", item_col, "code_col", code_col)

date_col = None
for c in range(item_col + 1, 120):
    v = ws.cell(3, c).value
    if isinstance(v, datetime) and v.date() == TARGET_DATE:
        date_col = c
        break
print("2027-02-01 col", date_col, openpyxl.utils.get_column_letter(date_col) if date_col else "?")

for r in range(4, ws.max_row + 1):
    pc = ws.cell(r, 3).value
    if not pc:
        break
    code = str(ws.cell(r, code_col).value or "").strip() if code_col else ""
    item = str(ws.cell(r, item_col).value or "").strip()
    if code != TARGET_CODE or "real" not in item.lower():
        continue
    cell = ws.cell(r, date_col) if date_col else None
    print(f"row {r} PC={pc!r} code={code} item={item!r}")
    if cell:
        print(
            "  cell:",
            "coord",
            cell.coordinate,
            "value",
            repr(cell.value),
            "data_type",
            cell.data_type,
            "number_format",
            cell.number_format,
        )
    # neighbors same col
    for dr, label in [(-2, "PI?"), (-1, "RI?"), (0, "self"), (1, "PO?")]:
        rr = r + dr
        it = ws.cell(rr, item_col).value
        cc = ws.cell(rr, date_col)
        print(f"  {label} row{rr} item={it!r} val={repr(cc.value)} type={cc.data_type}")

wb.close()
