# -*- coding: utf-8 -*-
"""从「机种产销」工作簿「项目」Sheet 抽取长表（与 Java ModelProdSalesProjectSheetLongExtractSupport 同口径）。

固定列：部门…倍数（套首行 A–T）。
销售预测厂区：从首行「销售预测（…）」括号解析。
指标：U 列「业务分类」每行标签（销售预测、瓶颈物料、Optics 投产厂别 (5000) …）。
时间：第 14 行 U 列之后的表头（周日期）。
值：对应单元格。

用法：
  python budget/scripts/extract_mps_project_sheet.py "C:\\path\\机种产销数据新模板-RD-12.5.xlsm" --limit 5
"""
from __future__ import annotations

import argparse
import json
import re
import sys
from pathlib import Path

import openpyxl
from openpyxl.utils import get_column_letter

HEADER_ROW = 14
FIXED_HEADERS = [
    "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
    "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
    "上月未开工单", "WIP(换算成模块产出)",
    "Module 库存", "VIM库存", "未清销售PO", "Total良率", "总生产周期", "PIC版本", "倍数",
]
BIZ_HEADER = "业务分类"


def parse_sales_plant(biz: str) -> str | None:
    if not biz or not str(biz).strip().startswith("销售预测"):
        return None
    m = re.search(r"[（(]([^）)]+)[）)]", str(biz))
    if not m:
        return None
    inside = m.group(1).strip()
    if not inside or "需填写" in inside:
        return None
    return inside


def header_map(ws, row: int) -> dict[str, int]:
    out: dict[str, int] = {}
    for c in range(1, ws.max_column + 1):
        v = ws.cell(row, c).value
        if v is not None and str(v).strip():
            out.setdefault(str(v).strip(), c)
    return out


def suite_length(ws, start_row: int, biz_col: int, last_row: int) -> int:
    for r in range(start_row + 1, min(last_row + 1, start_row + 80)):
        b = ws.cell(r, biz_col).value
        if b and str(b).strip().startswith("销售预测"):
            return max(1, r - start_row)
    end = last_row
    while end > start_row:
        b = ws.cell(end, biz_col).value
        if b is not None and str(b).strip():
            break
        end -= 1
    return max(0, end - start_row + 1)


def extract(path: Path, *, max_suites: int | None = None) -> list[dict]:
    wb = openpyxl.load_workbook(path, data_only=False, read_only=True)
    ws = wb["项目"] if "项目" in wb.sheetnames else wb[wb.sheetnames[0]]
    cols = header_map(ws, HEADER_ROW)
    biz_col = cols.get(BIZ_HEADER) or cols.get("类别")
    if not biz_col:
        wb.close()
        raise SystemExit(f"找不到「{BIZ_HEADER}」列，表头行={HEADER_ROW}")

    time_cols: list[tuple[int, str]] = []
    for c in range(biz_col + 1, ws.max_column + 1):
        lab = ws.cell(HEADER_ROW, c).value
        if lab is not None and str(lab).strip():
            time_cols.append((c, str(lab).strip()))

    rows_out: list[dict] = []
    suites_left = max_suites
    r = HEADER_ROW + 1
    last = ws.max_row
    while r <= last:
        head_biz = ws.cell(r, biz_col).value
        if not (head_biz and str(head_biz).strip().startswith("销售预测")):
            r += 1
            continue
        slen = suite_length(ws, r, biz_col, last)
        if slen <= 0:
            break
        project = {}
        for h in FIXED_HEADERS:
            c = cols.get(h)
            if not c:
                continue
            v = ws.cell(r, c).value
            if v is not None and str(v).strip() != "":
                project[h] = str(v).strip() if not isinstance(v, str) else v.strip()
        plant = parse_sales_plant(str(head_biz))
        if plant:
            project["销售预测厂区"] = plant
        for i in range(slen):
            rr = r + i
            metric = ws.cell(rr, biz_col).value
            if metric is None or not str(metric).strip():
                continue
            metric_s = str(metric).strip()
            for tc, tlabel in time_cols:
                val = ws.cell(rr, tc).value
                rows_out.append(
                    {
                        "excel_row": rr,
                        "project": project,
                        "销售预测厂区": plant or "",
                        "指标": metric_s,
                        "时间": tlabel,
                        "值": "" if val is None else str(val),
                    }
                )
        r += slen
        if suites_left is not None:
            suites_left -= 1
            if suites_left <= 0:
                break
    wb.close()
    return rows_out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("xlsm", nargs="?", default=r"C:\Users\eva.zhan\Downloads\机种产销数据新模板-RD-12.5.xlsm")
    ap.add_argument("--limit", type=int, default=8, help="只打印前 N 条长表行")
    ap.add_argument("--suite-metrics", action="store_true", help="只打印第一套的项目字段与指标名列表")
    args = ap.parse_args()
    path = Path(args.xlsm)
    if not path.is_file():
        print("file not found:", path, file=sys.stderr)
        sys.exit(1)
    data = extract(path, max_suites=1 if args.suite_metrics else None)
    if args.suite_metrics:
        if not data:
            print("no data")
            return
        proj = data[0]["project"]
        metrics = []
        seen = set()
        for row in data:
            if row["project"].get("项目号") != proj.get("项目号"):
                break
            m = row["指标"]
            if m not in seen:
                seen.add(m)
                metrics.append(m)
        print("项目号", proj.get("项目号"))
        print("固定列", json.dumps(proj, ensure_ascii=False, indent=2))
        print("本套指标行（U 列）:")
        for i, m in enumerate(metrics, 1):
            print(f"  {i}. {m}")
        print("时间列数", len({r["时间"] for r in data if r["project"].get("项目号") == proj.get("项目号")}))
        return
    print("long rows", len(data))
    for row in data[: args.limit]:
        print(json.dumps(row, ensure_ascii=False))


if __name__ == "__main__":
    main()