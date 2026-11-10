# -*- coding: utf-8 -*-
"""Deep-check data-area month/Total formulas (skip top SUMIF block)."""
from __future__ import annotations

import re
import sys
from collections import Counter, defaultdict

import win32com.client

PATH = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\jinrong.lai\Downloads\产销汇总_11月 (14).xlsx"
MONTH_RE = re.compile(r"^\d{4}-\d{2}$")
ITEMS_PLANT = [
    "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料",
    "瓶颈投产-光学产能", "模块投入", "模块-产能", "模块产出",
]
ITEMS_GROUP = ITEMS_PLANT + ["投产-光学差异", "投产-模块差异"]


def txt(v):
    return "" if v is None else str(v).strip()


def kind(cell):
    if cell.HasFormula:
        f = str(cell.Formula)
        fu = f.upper().replace(" ", "")
        if fu.startswith("=SUMIF"):
            return "sumif", f
        if "SUM(" in fu and "SUMIF" not in fu:
            return "sum", f
        if "-" in fu and "SUM" not in fu:
            return "diff", f
        if fu in ("=0", "=0.0"):
            return "f0", f
        return "fother", f
    v = cell.Value
    if v is None or v == "":
        return "empty", None
    if isinstance(v, (int, float)):
        return "num", v
    if str(v).strip() in ("-", "—"):
        return "dash", v
    return "other", v


def header_info(ws):
    used = ws.UsedRange
    max_r = int(used.Row + used.Rows.Count - 1)
    max_c = int(used.Column + used.Columns.Count - 1)
    hr = None
    for r in range(1, min(30, max_r) + 1):
        for c in range(1, min(80, max_c) + 1):
            t = txt(ws.Cells(r, c).Value)
            if MONTH_RE.match(t) or t.lower() == "total":
                hr = r
                break
        if hr:
            break
    months, totals = [], []
    for c in range(1, max_c + 1):
        t = txt(ws.Cells(hr, c).Value)
        if MONTH_RE.match(t):
            months.append((c, t))
        elif t.lower() == "total":
            totals.append(c)
    cat = 19
    for c in range(1, months[0][0] if months else 20):
        if txt(ws.Cells(hr, c).Value) in ("类别", "业务分类"):
            cat = c
            break
    return hr, months, totals, cat, max_r


def data_start(ws, hr, cat, items):
    for r in range(hr + 1, hr + 60):
        # first block after blank / after top totals: look for item with project info nearby
        if txt(ws.Cells(r, cat).Value) in items:
            # prefer first occurrence that is NOT in top block: top usually has no product key in A
            a = txt(ws.Cells(r, 1).Value)
            # top totals often have 销售预测 at r2 with empty A or 部门汇总
            return r
    return hr + 1


def main():
    excel = win32com.client.DispatchEx("Excel.Application")
    excel.Visible = False
    excel.DisplayAlerts = False
    try:
        wb = excel.Workbooks.Open(PATH, UpdateLinks=0, ReadOnly=True)
        names = [wb.Worksheets(i).Name for i in range(1, wb.Worksheets.Count + 1)]
        print("SHEETS", names)
        for name in names:
            if name not in ["集团汇总"] and not re.fullmatch(r"\d{3,5}", name):
                continue
            ws = wb.Worksheets(name)
            is_group = name == "集团汇总"
            items = set(ITEMS_GROUP if is_group else ITEMS_PLANT)
            hr, months, totals, cat, max_r = header_info(ws)
            # find first DATA block: row where cat=销售预测 AND (A has value OR row after top)
            # Top block: rows hr+1.. until blank row before data
            top_end = hr
            for r in range(hr + 1, hr + 40):
                if txt(ws.Cells(r, cat).Value) in items:
                    top_end = r
                else:
                    # blank category may separate
                    if top_end > hr and not txt(ws.Cells(r, cat).Value):
                        break
            # data = first 销售预测 after top_end
            ds = None
            for r in range(top_end + 1, min(top_end + 30, max_r + 1)):
                if txt(ws.Cells(r, cat).Value) == "销售预测":
                    ds = r
                    break
            if ds is None:
                # fallback: first 销售预测 with nonempty A
                for r in range(hr + 1, max_r + 1):
                    if txt(ws.Cells(r, cat).Value) == "销售预测" and txt(ws.Cells(r, 1).Value):
                        ds = r
                        break
            print(f"\n==== {name} header={hr} cat={cat} months={len(months)} totalCol={totals} dataStart={ds} maxR={max_r}")
            if not ds or not months:
                print("  skip")
                continue

            # sample first 3 month cols + total for one full block
            block_rows = 10 if is_group else 8
            print("  FIRST BLOCK:")
            for i in range(block_rows):
                r = ds + i
                catv = txt(ws.Cells(r, cat).Value)
                parts = []
                for c, label in months[:3]:
                    k, v = kind(ws.Cells(r, c))
                    short = v if k.startswith("f") or k in ("sum", "sumif", "diff", "f0", "fother") else v
                    if isinstance(short, str) and len(short) > 90:
                        short = short[:90] + "…"
                    parts.append(f"{label}:{k}={short}")
                tk, tv = kind(ws.Cells(r, totals[0])) if totals else ("", None)
                if isinstance(tv, str) and len(tv) > 60:
                    tv = tv[:60] + "…"
                print(f"    r{r} {catv}: {parts} | Total:{tk}={tv}")

            # classify ALL data item rows month cells
            stats = Counter()
            by_item = defaultdict(Counter)
            const_samples = []
            plant_sum_ok = 0
            plant_sum_bad = 0
            for r in range(ds, max_r + 1):
                catv = txt(ws.Cells(r, cat).Value)
                if catv not in items:
                    continue
                for c, label in months:
                    k, v = kind(ws.Cells(r, c))
                    stats[k] += 1
                    by_item[catv][k] += 1
                    if k == "num" and len(const_samples) < 15:
                        const_samples.append(f"r{r} {catv} {label}={v}")
                    if is_group and catv in ITEMS_PLANT:
                        if k == "sum" and isinstance(v, str) and any(p in v for p in ("1000", "2000", "5000", "6000", "5001")):
                            plant_sum_ok += 1
                        elif k not in ("empty",):
                            plant_sum_bad += 1
                            if plant_sum_bad <= 8:
                                print(f"    GROUP_MONTH_UNEXPECTED r{r} {catv} {label}: {k}={str(v)[:100]}")
                    if is_group and catv in ("投产-光学差异", "投产-模块差异"):
                        if k not in ("diff", "fother", "sum") and k != "empty":
                            if len(const_samples) < 20:
                                print(f"    GROUP_DIFF_UNEXPECTED r{r} {catv} {label}: {k}={str(v)[:100]}")
                if totals:
                    k, v = kind(ws.Cells(r, totals[0]))
                    by_item[catv + "#Total"][k] += 1
                    if k == "num" and len(const_samples) < 20:
                        const_samples.append(f"r{r} {catv} Total={v}")

            print(f"  DATA month_types: {dict(stats)}")
            if is_group:
                print(f"  GROUP plant-SUM months ok≈{plant_sum_ok} unexpected≈{plant_sum_bad}")
            print("  by item (month kinds):")
            for it in (ITEMS_GROUP if is_group else ITEMS_PLANT):
                if it in by_item:
                    print(f"    {it}: {dict(by_item[it])} Total:{dict(by_item.get(it+'#Total', {}))}")
            # legacy labels?
            for it, ctr in by_item.items():
                if it.endswith("#Total"):
                    continue
                if it not in items:
                    print(f"    EXTRA_ITEM {it}: {dict(ctr)}")
            if const_samples:
                print("  CONSTANTS:")
                for s in const_samples:
                    print("   ", s)

        wb.Close(False)
    finally:
        excel.Quit()


if __name__ == "__main__":
    main()
