# -*- coding: utf-8 -*-
"""Audit 机种产销汇总: sheet set, month/Total formulas vs constants, group weeks."""
from __future__ import annotations

import re
import sys
from collections import Counter, defaultdict
from openpyxl import load_workbook
from openpyxl.utils import get_column_letter

PATH = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\jinrong.lai\Downloads\产销汇总_11月 (14).xlsx"

FORBIDDEN = {"汇总", "PCS_DP_DETAIL", "产销汇总"}
MONTH_RE = re.compile(r"^\d{4}-\d{2}$")
WEEK_RE = re.compile(r"^\d{4}-\d{2}-W\d+$", re.I)
ITEM_PLANT = [
    "销售预测",
    "PMC回复出货",
    "投产计划-DP",
    "瓶颈投产-物料",
    "瓶颈投产-光学产能",
    "模块投入",
    "模块-产能",
    "模块产出",
]
ITEM_GROUP_EXTRA = ["投产-光学差异", "投产-模块差异"]


def cell_text(v):
    if v is None:
        return ""
    return str(v).strip()


def find_header_row(ws, max_scan=25):
    for r in range(1, max_scan + 1):
        vals = [cell_text(c.value) for c in ws[r]]
        if any(MONTH_RE.match(v) for v in vals) or any(v.lower() == "total" for v in vals):
            return r
    return None


def classify_cols(ws, header_row):
    months, weeks, total_cols, cat_cols = [], [], [], []
    for c in range(1, ws.max_column + 1):
        t = cell_text(ws.cell(header_row, c).value)
        if MONTH_RE.match(t):
            months.append(c)
        elif WEEK_RE.match(t) or re.match(r"^\d{4}-\d{2}-W\d+$", t, re.I):
            weeks.append(c)
        elif t.lower() == "total":
            total_cols.append(c)
        elif t in ("类别", "业务分类", "项目") or "类别" in t:
            cat_cols.append(c)
    # fallback category: often last fixed col near months
    if not cat_cols:
        for c in range(1, (months[0] if months else 20)):
            # look at first data-ish rows later
            pass
    return months, weeks, total_cols, cat_cols


def detect_cat_col(ws, header_row, months):
    # Prefer header named 类别 / 业务分类
    for c in range(1, (months[0] if months else min(30, ws.max_column) + 1)):
        t = cell_text(ws.cell(header_row, c).value)
        if t in ("类别", "业务分类"):
            return c
    # Scan a few rows below header for known item labels
    end = months[0] - 1 if months else min(25, ws.max_column)
    for c in range(1, end + 1):
        hits = 0
        for r in range(header_row + 1, min(header_row + 40, ws.max_row + 1)):
            if cell_text(ws.cell(r, c).value) in ITEM_PLANT + ITEM_GROUP_EXTRA:
                hits += 1
        if hits >= 3:
            return c
    return end


def formula_kind(val):
    if val is None:
        return "empty"
    if isinstance(val, str) and val.startswith("="):
        f = val.upper().replace(" ", "")
        if "SUM(" in f:
            return "formula_sum"
        if f in ("=0", "=0.0"):
            return "formula_zero"
        return "formula_other"
    if isinstance(val, (int, float)):
        return "number"
    if isinstance(val, str) and val.strip() in ("", "-", "—"):
        return "dash"
    return "other"


def audit_sheet(ws, is_group=False):
    hr = find_header_row(ws)
    if not hr:
        return {"error": "no header"}
    months, weeks, totals, _ = classify_cols(ws, hr)
    cat = detect_cat_col(ws, hr, months)
    data_start = hr + 1
    # skip top total block if present: look for first item label
    for r in range(hr + 1, min(hr + 30, ws.max_row + 1)):
        if cell_text(ws.cell(r, cat).value) in ITEM_PLANT + ITEM_GROUP_EXTRA:
            data_start = r
            break

    month_stats = Counter()
    total_stats = Counter()
    week_stats = Counter()
    month_const_samples = []
    total_const_samples = []
    items_seen = Counter()
    week_nonempty = 0

    max_r = min(ws.max_row, data_start + 800)
    for r in range(data_start, max_r + 1):
        catv = cell_text(ws.cell(r, cat).value)
        if catv in ITEM_PLANT + ITEM_GROUP_EXTRA:
            items_seen[catv] += 1
        for c in months:
            kind = formula_kind(ws.cell(r, c).value)
            month_stats[kind] += 1
            if kind == "number" and len(month_const_samples) < 12:
                month_const_samples.append(
                    f"{ws.title}!{get_column_letter(c)}{r}={ws.cell(r, c).value} cat={catv}"
                )
            if kind == "formula_other" and len(month_const_samples) < 20:
                month_const_samples.append(
                    f"{ws.title}!{get_column_letter(c)}{r} {ws.cell(r, c).value} cat={catv}"
                )
        for c in totals:
            kind = formula_kind(ws.cell(r, c).value)
            total_stats[kind] += 1
            if kind == "number" and len(total_const_samples) < 8:
                total_const_samples.append(
                    f"{ws.title}!{get_column_letter(c)}{r}={ws.cell(r, c).value} cat={catv}"
                )
        for c in weeks:
            v = ws.cell(r, c).value
            kind = formula_kind(v)
            week_stats[kind] += 1
            if v not in (None, "", "-"):
                week_nonempty += 1

    # sample first data block formulas
    samples = []
    for r in range(data_start, min(data_start + 12, max_r + 1)):
        catv = cell_text(ws.cell(r, cat).value)
        if not catv:
            continue
        row_info = {"row": r, "cat": catv, "months": [], "total": None}
        for c in months[:3]:
            row_info["months"].append(ws.cell(r, c).value)
        if totals:
            row_info["total"] = ws.cell(r, totals[0]).value
        samples.append(row_info)

    return {
        "header_row": hr,
        "cat_col": cat,
        "month_cols": len(months),
        "week_cols": len(weeks),
        "total_cols": len(totals),
        "month_stats": dict(month_stats),
        "total_stats": dict(total_stats),
        "week_stats": dict(week_stats),
        "week_nonempty_cells": week_nonempty,
        "items_seen": dict(items_seen),
        "month_const_samples": month_const_samples,
        "total_const_samples": total_const_samples,
        "samples": samples,
        "hidden_week_cols": sum(1 for c in weeks if ws.column_dimensions[get_column_letter(c)].hidden),
    }


def check_group_vs_plants(wb, group_name="集团汇总"):
    """Spot-check: group month formula should SUM plant sheets for same month col."""
    if group_name not in wb.sheetnames:
        return {"ok": False, "reason": "no group sheet"}
    gs = wb[group_name]
    plants = [n for n in wb.sheetnames if re.fullmatch(r"\d{4}", n) or n.startswith("产销")]
    plants = [n for n in plants if n not in ("产销数据", "产销汇总") and "汇总" not in n]
    # numeric plant codes
    plants = [n for n in wb.sheetnames if re.fullmatch(r"\d{3,5}", n)]
    hr = find_header_row(gs)
    months, _, totals, _ = classify_cols(gs, hr)
    cat = detect_cat_col(gs, hr, months)
    # find first 销售预测 data row
    row = None
    for r in range(hr + 1, min(hr + 80, gs.max_row + 1)):
        if cell_text(gs.cell(r, cat).value) == "销售预测":
            row = r
            break
    if row is None or not months:
        return {"ok": False, "reason": "no sales row", "plants": plants}
    c = months[0]
    f = gs.cell(row, c).value
    return {
        "ok": isinstance(f, str) and f.startswith("=") and "SUM" in f.upper(),
        "plants": plants,
        "sample_cell": f"{get_column_letter(c)}{row}",
        "formula": f,
        "total": gs.cell(row, totals[0]).value if totals else None,
        "refs_plants": [p for p in plants if isinstance(f, str) and p in f],
    }


def main():
    print("FILE:", PATH)
    wb = load_workbook(PATH, data_only=False, read_only=False)
    print("SHEETS:", wb.sheetnames)
    bad = [s for s in wb.sheetnames if s in FORBIDDEN]
    print("FORBIDDEN_PRESENT:", bad if bad else "none")
    plants = [n for n in wb.sheetnames if re.fullmatch(r"\d{3,5}", n)]
    print("PLANT_SHEETS:", plants)
    print("HAS_GROUP:", "集团汇总" in wb.sheetnames)
    print("HAS_PROJECT:", "项目" in wb.sheetnames)

    summary = []
    for name in wb.sheetnames:
        if name in ("项目",) or name in FORBIDDEN:
            if name in FORBIDDEN:
                summary.append((name, {"error": "should not exist"}))
            continue
        is_group = name == "集团汇总"
        is_plant = bool(re.fullmatch(r"\d{3,5}", name))
        if not (is_group or is_plant):
            continue
        info = audit_sheet(wb[name], is_group=is_group)
        summary.append((name, info))

    print("\n===== PER SHEET =====")
    for name, info in summary:
        print(f"\n## {name}")
        if "error" in info:
            print(" ", info)
            continue
        print(
            f"  header={info['header_row']} catCol={info['cat_col']} "
            f"months={info['month_cols']} weeks={info['week_cols']} totals={info['total_cols']}"
        )
        print(f"  month_cell_types: {info['month_stats']}")
        print(f"  total_cell_types: {info['total_stats']}")
        if info["week_cols"]:
            print(
                f"  week_cell_types: {info['week_stats']} "
                f"nonempty={info['week_nonempty_cells']} hiddenCols={info['hidden_week_cols']}"
            )
        print(f"  items: {info['items_seen']}")
        if info["month_const_samples"]:
            print("  MONTH_CONST_SAMPLES:")
            for s in info["month_const_samples"][:8]:
                print("   ", s)
        if info["total_const_samples"]:
            print("  TOTAL_CONST_SAMPLES:")
            for s in info["total_const_samples"][:5]:
                print("   ", s)
        print("  sample rows:")
        for s in info["samples"][:8]:
            print(f"    r{s['row']} {s['cat']}: months={s['months'][:2]} total={s['total']}")

    print("\n===== GROUP vs PLANTS =====")
    print(check_group_vs_plants(wb))

    # Aggregate constant risk
    print("\n===== CONSTANT RISK =====")
    for name, info in summary:
        if "error" in info:
            continue
        mnum = info["month_stats"].get("number", 0)
        tnum = info["total_stats"].get("number", 0)
        msum = info["month_stats"].get("formula_sum", 0)
        tsum = info["total_stats"].get("formula_sum", 0)
        flag = []
        if mnum:
            flag.append(f"month_numbers={mnum}")
        if tnum:
            flag.append(f"total_numbers={tnum}")
        if name == "集团汇总" and info["week_nonempty_cells"]:
            flag.append(f"group_week_nonempty={info['week_nonempty_cells']}")
        status = "OK" if not flag and msum and tsum else ("WARN " + ",".join(flag) if flag else "CHECK")
        print(f"  {name}: SUM_month={msum} SUM_total={tsum} -> {status}")


if __name__ == "__main__":
    main()
