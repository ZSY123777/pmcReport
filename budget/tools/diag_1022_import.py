"""Compare 测试20261022 detail sheet: Real Input / Plan Input week cells vs import rules."""
import openpyxl
from datetime import datetime

PATH = r"d:\new\pmcReport\budget\tools\test20261022.xlsx"
BENCHMARK = datetime(2026, 10, 22).date()


def is_plan_week(d):
    return d and d.day in (1, 8, 15, 22)


def parse_row3_weeks(ws, item_col_1based=16):
    weeks = []
    for c in range(item_col_1based + 1, 120):
        v = ws.cell(3, c).value
        if v is None:
            continue
        if isinstance(v, datetime):
            d = v.date()
        elif isinstance(v, str):
            t = v.strip()
            if not t or "total" in t.lower() or t.endswith("月"):
                continue
            try:
                d = datetime.strptime(t.replace(".", "/"), "%Y/%m/%d").date()
            except ValueError:
                continue
        else:
            continue
        if is_plan_week(d):
            weeks.append((c, d))
    return weeks


wb = openpyxl.load_workbook(PATH, data_only=False)
ws = wb["投产明细（填写）"]
# find Item col
item_col = None
for c in range(1, 30):
    if str(ws.cell(3, c).value or "").strip().lower() == "item":
        item_col = c
        break
print("item_col", item_col)
weeks = parse_row3_weeks(ws, item_col)
print("week cols", len(weeks), "first", weeks[:3], "last", weeks[-3:])

# scan Real Input rows
ri_rows = []
for r in range(4, min(ws.max_row + 1, 8000)):
    pc = ws.cell(r, 3).value  # often col C
    item = ws.cell(r, item_col).value
    if not pc:
        break
    if item and "real" in str(item).lower() and "input" in str(item).lower():
        stage = ws.cell(r, item_col - 3).value if item_col > 3 else ""
        ri_rows.append((r, str(pc).strip(), str(item).strip(), str(stage or "")))

print("Real Input rows:", len(ri_rows))

future_zeros = 0
future_vals = 0
past_formula_zeros = 0
issues = []
for r, pc, item, stage in ri_rows[:200]:
    for c, d in weeks:
        cell = ws.cell(r, c)
        is_formula = cell.data_type == "f" or (isinstance(cell.value, str) and str(cell.value).startswith("="))
        past = d <= BENCHMARK
        if past:
            if is_formula:
                continue
        else:
            # future manual only for optical PI/RI module RI
            opt = "光学" in stage or "opt" in stage.lower()
            mod = "模块" in stage or "mod" in stage.lower()
            if not ((opt and True) or (mod and True)):
                continue
        v = cell.value
        if v is None or v == "" or v == "-":
            continue
        if is_formula:
            if past:
                past_formula_zeros += 1
            continue
        if isinstance(v, (int, float)) and v == 0:
            if not past:
                future_zeros += 1
                if future_zeros <= 15:
                    issues.append(f"FUTURE0 r={r} pc={pc} col={c} date={d} stage={stage}")
        elif not past:
            future_vals += 1

print("future non-formula zeros on RI:", future_zeros)
print("future non-formula non-zero on RI:", future_vals)
for line in issues:
    print(line)

# check col 63 header
for c in [15, 16, 17, 19, 63, 67, 71]:
    print(f"header col{c}:", ws.cell(3, c).value, ws.cell(1, c).value if c < 80 else "")

wb.close()
