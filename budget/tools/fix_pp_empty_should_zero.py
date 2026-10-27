# -*- coding: utf-8 -*-
"""
对照前端投产明细(202610W4)与下载的 2026投产需求计划10.22.xlsx:
找出 2026 Total / 月汇总 不一致的行,追溯到「Excel 空 但 DB 有值」的周格,
在 Excel 这些空格里填 0(只填空格,不改已有值),另存为新文件供重新上传。
"""
import json
import re
import sys
import warnings
from pathlib import Path
from decimal import Decimal

warnings.filterwarnings("ignore")

XLSX_IN = Path(r"C:\Users\eva.zhan\Downloads\2026投产需求计划10.22.xlsx")
XLSX_OUT = Path(r"C:\Users\eva.zhan\Downloads\2026投产需求计划10.22_填0.xlsx")
API_JSON = Path(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_detail_202610W4.json")
DETAIL_SHEET_NAME = "投产明细（填写）"  # 含全角括号

try:
    import openpyxl
except ImportError:
    print("pip install openpyxl")
    sys.exit(1)


def num(v):
    """把 API/Excel 的值转成 Decimal,空/None → None"""
    if v is None:
        return None
    if isinstance(v, (int, float, Decimal)):
        if isinstance(v, float) and (v != v):  # nan
            return None
        return Decimal(str(v))
    s = str(v).strip()
    if s == "" or s == "None":
        return None
    try:
        return Decimal(s)
    except Exception:
        return None


def find_detail_sheet(wb):
    for name in wb.sheetnames:
        if "投产明细" in name and "填写" in name:
            return wb[name]
    for name in wb.sheetnames:
        if "投产明细" in name:
            return wb[name]
    return None


def main():
    # 1) 读 API 数据
    api = json.load(open(API_JSON, encoding="utf-8"))["data"]
    period_cols = api["periodColumns"]
    # 建立 key->col 元素
    pcol_by_key = {c["key"]: c for c in period_cols}
    # 周列 key 列表(只 WEEK)
    week_keys = [c["key"] for c in period_cols if c.get("kind") == "WEEK"]
    year_total_keys = [c["key"] for c in period_cols if c.get("kind") == "YEAR_TOTAL"]
    month_keys = [c["key"] for c in period_cols if c.get("kind") == "MONTH"]
    print(f"API: {len(api['rows'])} 行, 周列 {len(week_keys)}, 年Total {len(year_total_keys)}, 月汇总 {len(month_keys)}")

    # 2) 读 Excel
    wb = openpyxl.load_workbook(XLSX_IN, data_only=False)  # 保留公式以便判断
    ws = find_detail_sheet(wb)
    if ws is None:
        print("未找到投产明细（填写）sheet")
        return 1
    print(f"Excel sheet: {ws.title}, max_row={ws.max_row}, max_col={ws.max_column}")

    # 表头在第 3 行(1-indexed),数据从第 4 行起
    header_row = 3
    # 列名 -> 列号(1-indexed),用导入器相同的别名
    def find_col(names, fallback):
        for n in names:
            for c in range(1, ws.max_column + 1):
                v = ws.cell(header_row, c).value
                if v is not None and str(v).strip() == n:
                    return c
        return fallback

    c_pc = find_col(["PC"], 3)
    c_pf = find_col(["产品组", "产品族", "ProductFamily"], 4)
    c_pm = find_col(["PM"], 5)
    c_pn = find_col(["项目名称", "ProjectName"], 6)
    c_code = find_col(["项目代码", "ProjectCode"], 7)
    c_batch = find_col(["批量", "厂区", "厂别", "BatchQty"], 8)
    c_line = find_col(["线别", "组织", "LineType"], 9)
    c_stage = find_col(["制程", "ProcessStage"], 10)
    c_sub = find_col(["制程细分", "制程周期", "ProcessSub"], 11)
    c_item = find_col(["Item"], 13)
    print(f"列号: PC={c_pc} 产品组={c_pf} PM={c_pm} 项目名称={c_pn} 项目代码={c_code} 厂区={c_batch} 线别={c_line} 制程={c_stage} 制程周期={c_sub} Item={c_item}")

    # 周期列映射:API key 'p{N}' 直接对应 Excel 第 N 列(1-indexed)
    api_key_to_excel_col = {}
    for c in period_cols:
        m = re.match(r"^p(\d+)$", c["key"])
        if m:
            api_key_to_excel_col[c["key"]] = int(m.group(1))
    print(f"API 周期列匹配到 Excel 列: {len(api_key_to_excel_col)}/{len(period_cols)}")

    # 3) 建立 Excel 行索引:按 (项目代码, 厂区, 线别, 制程, 制程周期, Item) -> list of row
    #    注意:Excel 里项目代码/厂区/线别/制程是合并单元格,只有每组第一行(Plan Input)有值,
    #    Real Input / Plan Output 行这些列为空 → 需要向下填充
    def row_key(r, carry):
        vals = [str(ws.cell(r, x).value or "").strip() for x in (c_code, c_batch, c_line, c_stage)]
        for i, v in enumerate(vals):
            if v:
                carry[i] = v
            elif carry[i]:
                vals[i] = carry[i]
        sub = str(ws.cell(r, c_sub).value or "").strip()
        item = str(ws.cell(r, c_item).value or "").strip()
        return (vals[0], vals[1], vals[2], vals[3], sub, item)

    excel_rows_by_key = {}
    carry = ["", "", "", ""]
    for r in range(header_row + 1, ws.max_row + 1):
        k = row_key(r, carry)
        if all(x == "" for x in k):
            continue
        excel_rows_by_key.setdefault(k, []).append(r)

    # 4) 遍历 API 行,匹配 Excel 行,找「Excel 空 但 DB 非零」的周格填 0
    #    (这些格 DB 存了公式算出的非 0 值,Excel 是空 → Total/月汇总 不一致的根因)
    fixed_cells = []  # (excel_row, excel_col, label, api_key, api_val)
    matched = 0
    unmatched = 0
    for ar in api["rows"]:
        k = (
            str(ar.get("ProjectCode") or "").strip(),
            str(ar.get("BatchQty") or "").strip(),
            str(ar.get("LineType") or "").strip(),
            str(ar.get("ProcessStage") or "").strip(),
            str(ar.get("ProcessSub") or "").strip(),
            str(ar.get("Item") or "").strip(),
        )
        candidates = excel_rows_by_key.get(k, [])
        if not candidates:
            unmatched += 1
            continue
        er = candidates.pop(0)
        matched += 1

        # 找该行所有「Excel 空 但 DB 非零」的周列
        for pk in week_keys:
            api_v = num(ar.get(pk))
            if api_v is None or api_v == 0:
                # DB 无值或为 0:空格不会造成差异,不动
                continue
            ec = api_key_to_excel_col.get(pk)
            if ec is None:
                continue
            cur = ws.cell(er, ec).value
            if cur is None or (isinstance(cur, str) and cur.strip() == ""):
                # Excel 空 + DB 非零 → 填 0
                ws.cell(er, ec).value = 0
                label = pcol_by_key[pk].get("label")
                fixed_cells.append((er, ec, label, pk, str(api_v)))

    print(f"\n匹配 {matched} 行, 未匹配 {unmatched}")
    print(f"填 0 的空格数(Excel空+DB非零): {len(fixed_cells)}")

    # 5) 保存
    if fixed_cells:
        wb.save(XLSX_OUT)
        print(f"已保存: {XLSX_OUT}")
    else:
        print("无需修改,不另存文件。")

    # 6) 输出明细(前 50 条)
    print("\n填 0 明细(行, 列, 周, API值):")
    for er, ec, lab, pk, av in fixed_cells[:50]:
        print(f"  row {er} col {ec} ({lab}) API={av}")
    if len(fixed_cells) > 50:
        print(f"  ... 共 {len(fixed_cells)} 条")

    # 7) 按行汇总填 0 的分布(前 40 行)
    print("\n按行汇总(前 40 行):")
    from collections import defaultdict
    by_row = defaultdict(list)
    for er, ec, lab, pk, av in fixed_cells:
        by_row[er].append((lab, av))
    for er in sorted(by_row.keys())[:40]:
        cells = by_row[er]
        # 取该行的项目信息
        code = str(ws.cell(er, c_code).value or "")
        batch = str(ws.cell(er, c_batch).value or "")
        line = str(ws.cell(er, c_line).value or "")
        stage = str(ws.cell(er, c_stage).value or "")
        item = str(ws.cell(er, c_item).value or "")
        weeks = ", ".join(f"{lab}(DB={av})" for lab, av in cells[:8])
        more = f" ... +{len(cells)-8}" if len(cells) > 8 else ""
        print(f"  row {er} {code} {batch} {line} {stage} {item}: {len(cells)}格 [{weeks}{more}]")

    return 0


if __name__ == "__main__":
    sys.exit(main())
