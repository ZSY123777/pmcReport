# -*- coding: utf-8 -*-
"""Audit 产销汇总 via Excel COM (DLP-encrypted Downloads)."""
from __future__ import annotations

import re
import sys
from collections import Counter

import win32com.client

PATH = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\jinrong.lai\Downloads\产销汇总_11月 (14).xlsx"
FORBIDDEN = {"汇总", "PCS_DP_DETAIL", "产销汇总"}
MONTH_RE = re.compile(r"^\d{4}-\d{2}$")
WEEK_RE = re.compile(r"^\d{4}-\d{2}-W\d+$", re.I)
ITEMS = {
    "销售预测",
    "PMC回复出货",
    "投产计划-DP",
    "瓶颈投产-物料",
    "瓶颈投产-光学产能",
    "模块投入",
    "模块-产能",
    "模块产出",
    "投产-光学差异",
    "投产-模块差异",
}


def txt(v):
    if v is None:
        return ""
    return str(v).strip()


def formula_kind(cell):
    try:
        has_f = bool(cell.HasFormula)
    except Exception:
        has_f = False
    if has_f:
        f = str(cell.Formula or "")
        fu = f.upper().replace(" ", "")
        if "SUM(" in fu:
            return "formula_sum", f
        if fu in ("=0", "=0.0"):
            return "formula_zero", f
        return "formula_other", f
    v = cell.Value
    if v is None or v == "":
        return "empty", v
    if isinstance(v, (int, float)):
        return "number", v
    s = str(v).strip()
    if s in ("-", "—"):
        return "dash", s
    return "other", v


def find_header(ws):
    used = ws.UsedRange
    if used is None:
        return None
    rows = min(int(used.Rows.Count), 30)
    cols = int(used.Columns.Count)
    for r in range(1, rows + 1):
        for c in range(1, cols + 1):
            t = txt(ws.Cells(r, c).Value)
            if MONTH_RE.match(t) or t.lower() == "total":
                return r, cols
    return None


def classify(ws, hr, ncols):
    months, weeks, totals = [], [], []
    for c in range(1, ncols + 1):
        t = txt(ws.Cells(hr, c).Value)
        if MONTH_RE.match(t):
            months.append(c)
        elif WEEK_RE.match(t):
            weeks.append(c)
        elif t.lower() == "total":
            totals.append(c)
    return months, weeks, totals


def find_cat(ws, hr, months, max_row):
    end = (months[0] - 1) if months else min(25, int(ws.UsedRange.Columns.Count))
    for c in range(1, end + 1):
        t = txt(ws.Cells(hr, c).Value)
        if t in ("类别", "业务分类"):
            return c
    best, best_hits = end, 0
    for c in range(1, end + 1):
        hits = 0
        for r in range(hr + 1, min(hr + 50, max_row + 1)):
            if txt(ws.Cells(r, c).Value) in ITEMS:
                hits += 1
        if hits > best_hits:
            best, best_hits = c, hits
    return best


def audit_sheet(ws, name, is_group=False):
    hdr = find_header(ws)
    if not hdr:
        return {"error": "no header"}
    hr, ncols = hdr
    used = ws.UsedRange
    max_row = int(used.Row + used.Rows.Count - 1)
    months, weeks, totals = classify(ws, hr, ncols)
    cat = find_cat(ws, hr, months, max_row)
    data_start = hr + 1
    for r in range(hr + 1, min(hr + 40, max_row + 1)):
        if txt(ws.Cells(r, cat).Value) in ITEMS:
            data_start = r
            break

    # limit scan for speed
    scan_end = min(max_row, data_start + 499)
    month_stats = Counter()
    total_stats = Counter()
    week_stats = Counter()
    items = Counter()
    month_bad = []
    total_bad = []
    week_nonempty = 0
    samples = []

    for r in range(data_start, scan_end + 1):
        catv = txt(ws.Cells(r, cat).Value)
        if catv in ITEMS:
            items[catv] += 1
        for c in months:
            kind, val = formula_kind(ws.Cells(r, c))
            month_stats[kind] += 1
            if kind in ("number", "formula_other", "formula_zero") and len(month_bad) < 10:
                month_bad.append(f"{name}!R{r}C{c} {kind}={val!r} cat={catv}")
        for c in totals:
            kind, val = formula_kind(ws.Cells(r, c))
            total_stats[kind] += 1
            if kind in ("number", "formula_other", "formula_zero") and len(total_bad) < 8:
                total_bad.append(f"{name}!R{r}C{c} {kind}={val!r} cat={catv}")
        for c in weeks:
            kind, val = formula_kind(ws.Cells(r, c))
            week_stats[kind] += 1
            if kind not in ("empty", "dash"):
                week_nonempty += 1

    for r in range(data_start, min(data_start + 12, scan_end + 1)):
        catv = txt(ws.Cells(r, cat).Value)
        if not catv:
            continue
        mvals = []
        for c in months[:2]:
            k, v = formula_kind(ws.Cells(r, c))
            mvals.append((k, v if k.startswith("formula") else v))
        t = None
        if totals:
            t = formula_kind(ws.Cells(r, totals[0]))
        samples.append((r, catv, mvals, t))

    # hidden week columns?
    hidden_weeks = 0
    for c in weeks:
        try:
            if ws.Columns(c).Hidden:
                hidden_weeks += 1
        except Exception:
            pass

    return {
        "header": hr,
        "cat": cat,
        "months": len(months),
        "weeks": len(weeks),
        "totals": len(totals),
        "scan_rows": scan_end - data_start + 1,
        "month_stats": dict(month_stats),
        "total_stats": dict(total_stats),
        "week_stats": dict(week_stats),
        "week_nonempty": week_nonempty,
        "hidden_weeks": hidden_weeks,
        "items": dict(items),
        "month_bad": month_bad,
        "total_bad": total_bad,
        "samples": samples,
        "first_month_col": months[0] if months else None,
        "data_start": data_start,
    }


def spot_group(ws, plants):
    hdr = find_header(ws)
    if not hdr:
        return {}
    hr, ncols = hdr
    months, _, totals = classify(ws, hr, ncols)
    cat = find_cat(ws, hr, months, hr + 80)
    row = None
    for r in range(hr + 1, hr + 80):
        if txt(ws.Cells(r, cat).Value) == "销售预测":
            row = r
            break
    if not row or not months:
        return {"err": "no row"}
    c = months[0]
    k, f = formula_kind(ws.Cells(r if False else row, c))
    tk, tf = formula_kind(ws.Cells(row, totals[0])) if totals else ("", None)
    refs = [p for p in plants if isinstance(f, str) and p in str(f)]
    # optical / module diff rows in first block
    diffs = {}
    for r in range(row, row + 12):
        catv = txt(ws.Cells(r, cat).Value)
        if catv in ("投产-光学差异", "投产-模块差异"):
            diffs[catv] = formula_kind(ws.Cells(r, c))
    return {
        "cell": f"R{row}C{c}",
        "month_kind": k,
        "month_formula": f,
        "total_kind": tk,
        "total_formula": tf,
        "refs_plants": refs,
        "diffs": diffs,
    }


def main():
    print("FILE:", PATH)
    excel = win32com.client.DispatchEx("Excel.Application")
    excel.Visible = False
    excel.DisplayAlerts = False
    excel.AskToUpdateLinks = False
    try:
        wb = excel.Workbooks.Open(PATH, UpdateLinks=0, ReadOnly=True)
        names = [wb.Worksheets(i).Name for i in range(1, wb.Worksheets.Count + 1)]
        print("SHEETS:", names)
        print("FORBIDDEN:", [n for n in names if n in FORBIDDEN] or "none")
        plants = [n for n in names if re.fullmatch(r"\d{3,5}", n)]
        print("PLANTS:", plants)

        for name in names:
            if name != "集团汇总" and name not in plants:
                continue
            ws = wb.Worksheets(name)
            info = audit_sheet(ws, name, is_group=(name == "集团汇总"))
            print(f"\n## {name}")
            if "error" in info:
                print(info)
                continue
            print(
                f"  header={info['header']} cat={info['cat']} months={info['months']} "
                f"weeks={info['weeks']} totals={info['totals']} scanRows={info['scan_rows']}"
            )
            print(f"  month_types: {info['month_stats']}")
            print(f"  total_types: {info['total_stats']}")
            if info["weeks"]:
                print(
                    f"  week_types: {info['week_stats']} nonempty={info['week_nonempty']} "
                    f"hiddenCols={info['hidden_weeks']}"
                )
            print(f"  items: {info['items']}")
            if info["month_bad"]:
                print("  MONTH_NOT_SUM:")
                for s in info["month_bad"]:
                    print("   ", s)
            if info["total_bad"]:
                print("  TOTAL_NOT_SUM:")
                for s in info["total_bad"]:
                    print("   ", s)
            print("  samples:")
            for r, catv, mvals, t in info["samples"][:8]:
                print(f"    r{r} {catv}: {mvals} total={t}")

            msum = info["month_stats"].get("formula_sum", 0)
            tsum = info["total_stats"].get("formula_sum", 0)
            mnum = info["month_stats"].get("number", 0)
            tnum = info["total_stats"].get("number", 0)
            flags = []
            if mnum:
                flags.append(f"month_const={mnum}")
            if tnum:
                flags.append(f"total_const={tnum}")
            if name == "集团汇总" and info["week_nonempty"]:
                flags.append(f"week_cells={info['week_nonempty']}")
            if name == "集团汇总" and info["weeks"] and info["hidden_weeks"] < info["weeks"]:
                flags.append(f"week_not_all_hidden={info['weeks']-info['hidden_weeks']}")
            missing = [x for x in (
                ["销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-光学产能",
                 "模块投入", "模块-产能", "模块产出"]
                + (["投产-光学差异", "投产-模块差异"] if name == "集团汇总" else [])
            ) if info["items"].get(x, 0) == 0]
            if missing:
                flags.append("missing_items=" + ",".join(missing))
            print("  VERDICT:", "OK" if not flags and msum and tsum else ("WARN " + "; ".join(flags) if flags else "CHECK no SUM?"))

        if "集团汇总" in names:
            print("\n===== GROUP SPOT =====")
            print(spot_group(wb.Worksheets("集团汇总"), plants))

        wb.Close(False)
    finally:
        excel.Quit()


if __name__ == "__main__":
    main()
