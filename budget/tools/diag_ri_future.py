"""Real Input future week cells: formula vs stored value in 测试20261022.xlsx"""
import glob
import openpyxl
from datetime import datetime

BENCHMARK = datetime(2026, 10, 22).date()
path = r"d:\new\pmcReport\budget\tools\test20261022.xlsx"
import os
if not os.path.isfile(path):
    paths = [p for p in glob.glob(r"C:\Users\eva.zhan\Downloads\*20261022*.xlsx") if not os.path.basename(p).startswith("~$")]
    path = paths[0]
print("file", path)

wb = openpyxl.load_workbook(path, data_only=False)
ws = wb["投产明细（填写）"]

item_col = next(c for c in range(1, 40) if str(ws.cell(3, c).value or "").strip().lower() == "item")
weeks = []
for c in range(item_col + 1, 120):
    v = ws.cell(3, c).value
    if isinstance(v, datetime):
        d = v.date()
    else:
        continue
    if d.day in (1, 8, 15, 22):
        weeks.append((c, d))

future_cols = [(c, d) for c, d in weeks if d > BENCHMARK]
print("future week cols", len(future_cols), "sample", future_cols[:4], "...", future_cols[-2:])

ri_count = 0
samples = []
for r in range(4, ws.max_row + 1):
    pc = ws.cell(r, 3).value
    if not pc:
        break
    item = ws.cell(r, item_col).value
    if not item or "real" not in str(item).lower() or "input" not in str(item).lower():
        continue
    ri_count += 1
    stage = ws.cell(r, item_col - 3).value
    for c, d in future_cols:
        cell = ws.cell(r, c)
        if cell.value is None or cell.value == "" or cell.value == "-":
            pass
        is_f = cell.data_type == "f" or (isinstance(cell.value, str) and str(cell.value).startswith("="))
        if cell.value is None and not is_f:
            continue
        samples.append(
            (r, str(pc)[:20], str(stage)[:10], c, d.isoformat(), is_f, cell.data_type, repr(cell.value)[:40])
        )
        if len(samples) >= 40:
            break
    if len(samples) >= 40:
        break

print("Real Input rows scanned (partial):", ri_count)
print("non-empty future cells (first 40):")
for s in samples:
    print(" ", s)

# count future non-empty on first 5 RI rows
for r in range(4, min(ws.max_row, 200)):
    item = ws.cell(r, item_col).value
    if not item or "real" not in str(item).lower():
        continue
    n_formula = n_num_zero = n_num_other = n_blank = n_other = 0
    for c, d in future_cols:
        cell = ws.cell(r, c)
        if cell.data_type == "f":
            n_formula += 1
            continue
        if cell.value is None or cell.value == "" or cell.value == "-":
            n_blank += 1
            continue
        if isinstance(cell.value, (int, float)):
            if cell.value == 0:
                n_num_zero += 1
            else:
                n_num_other += 1
        else:
            n_other += 1
    if n_formula or n_num_zero or n_num_other or n_other:
        print(
            f"row {r} item={item!r} future: formula={n_formula} zero={n_num_zero} "
            f"num={n_num_other} blank={n_blank} other={n_other}"
        )

wb.close()
