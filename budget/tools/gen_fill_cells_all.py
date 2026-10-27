# -*- coding: utf-8 -*-
"""全量: 所有 Item, Excel 空 + DB 非零 → 单元格清单(不保存 Excel)"""
import json, re, warnings, time
from pathlib import Path
from decimal import Decimal
warnings.filterwarnings("ignore")
import openpyxl

t0 = time.time()
XLSX_IN = next(p for p in Path(r"C:\Users\eva.zhan\Downloads").glob("*10.22*.xlsx")
                 if p.stat().st_size > 10_000_000 and "填0" not in p.name and "损坏" not in p.name)
OUT = Path(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_fill_cells_all.json")
API = json.load(open(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_detail_202610W4.json", encoding="utf-8"))["data"]

wb = openpyxl.load_workbook(XLSX_IN, data_only=False)
ws = next(wb[n] for n in wb.sheetnames if "投产明细" in n and "填写" in n)

def find_col(names, fb):
    for n in names:
        for c in range(1, ws.max_column + 1):
            v = ws.cell(3, c).value
            if v is not None and str(v).strip() == n:
                return c
    return fb

c_code = find_col(["项目代码"], 7)
c_batch = find_col(["厂区", "批量"], 8)
c_line = find_col(["线别"], 9)
c_stage = find_col(["制程"], 10)
c_sub = find_col(["制程周期", "制程细分"], 11)
c_item = find_col(["Item"], 13)
week_keys = [c["key"] for c in API["periodColumns"] if c.get("kind") == "WEEK"]

def col_of(pk):
    m = re.match(r"^p(\d+)$", pk)
    return int(m.group(1)) if m else None

def num(v):
    if v is None:
        return None
    if isinstance(v, (int, float, Decimal)):
        return Decimal(str(v))
    s = str(v).strip()
    if not s:
        return None
    try:
        return Decimal(s)
    except Exception:
        return None

carry = ["", "", "", ""]

def rkey(r):
    global carry
    vals = [str(ws.cell(r, x).value or "").strip() for x in (c_code, c_batch, c_line, c_stage)]
    for i, v in enumerate(vals):
        if v:
            carry[i] = v
        elif carry[i]:
            vals[i] = carry[i]
    return (vals[0], vals[1], vals[2], vals[3],
            str(ws.cell(r, c_sub).value or "").strip(),
            str(ws.cell(r, c_item).value or "").strip())

ex_by_key = {}
carry = ["", "", "", ""]
for r in range(4, ws.max_row + 1):
    k = rkey(r)
    if all(x == "" for x in k):
        continue
    ex_by_key.setdefault(k, []).append(r)

cells = []
by_item = {}
for ar in API["rows"]:
    k = tuple(str(ar.get(x) or "").strip() for x in
              ("ProjectCode", "BatchQty", "LineType", "ProcessStage", "ProcessSub", "Item"))
    cands = ex_by_key.get(k, [])
    if not cands:
        continue
    er = cands.pop(0)
    item = str(ar.get("Item") or "")
    for pk in week_keys:
        av = num(ar.get(pk))
        if av is None or av == 0:
            continue
        ec = col_of(pk)
        if ec is None:
            continue
        cur = ws.cell(er, ec).value
        if cur is None or (isinstance(cur, str) and cur.strip() == ""):
            cells.append([er, ec])
            by_item[item] = by_item.get(item, 0) + 1

json.dump(cells, open(OUT, "w", encoding="utf-8"))
print(f"[{time.time()-t0:.1f}s] 全量格数: {len(cells)}")
print("按 Item:", by_item)
print("清单:", OUT)
