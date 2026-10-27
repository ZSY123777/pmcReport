# -*- coding: utf-8 -*-
import warnings
from pathlib import Path
warnings.filterwarnings("ignore")
import openpyxl

src = next(p for p in Path(r"C:\Users\eva.zhan\Downloads").glob("*10.22*.xlsx")
                 if p.stat().st_size > 10_000_000 and "填0" not in p.name and "损坏" not in p.name)
for data_only in (True, False):
    wb = openpyxl.load_workbook(src, data_only=data_only, read_only=True)
    ws = next(wb[n] for n in wb.sheetnames if "投产明细" in n and "填写" in n)
    carry = ["", "", "", ""]
    for r in range(4, min(ws.max_row + 1, 700)):
        code = ws.cell(r, 7).value
        batch = ws.cell(r, 8).value
        line = ws.cell(r, 9).value
        stage = ws.cell(r, 10).value
        item = ws.cell(r, 13).value
        if str(code).strip() != "500613-2":
            continue
        if str(line).strip() != "Lab":
            continue
        if not stage or "光学" not in str(stage):
            continue
        if str(item).strip() != "Plan Output":
            continue
        if str(batch).strip() != "1000-XJY":
            continue
        total = ws.cell(r, 14).value
        wsum = 0
        cnt = 0
        for c in range(15, 63):
            v = ws.cell(r, c).value
            if v is None:
                continue
            if isinstance(v, (int, float)):
                wsum += v
                cnt += 1
        print(f"data_only={data_only} row={r} 2026Total={total!r} sum_cols15-62={wsum} weeks={cnt}")
    wb.close()
