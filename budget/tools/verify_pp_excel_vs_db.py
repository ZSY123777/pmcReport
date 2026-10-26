# -*- coding: utf-8 -*-
"""对照上传 Excel 与库内 PP_ProdDetail（需本机 SQL Server / 与 pva-service 相同连接）。"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
XLSX = ROOT / "pva-service/data/pp-upload/admin/202610W4.xlsx"

try:
    import openpyxl
except ImportError:
    print("pip install openpyxl")
    sys.exit(1)


def find_detail_sheet(wb):
    for name in wb.sheetnames:
        if "投产明细" in name or "填写" in name:
            return wb[name]
    return None


def header_map(sheet, header_row=3):
    row = sheet[header_row]
    m = {}
    for c in row:
        if c.value is None:
            continue
        t = str(c.value).strip()
        if t:
            m[t] = c.column
    return m


def week_cols(sheet, header_row=3, date_row=1):
    weeks = {}
    for col in range(1, sheet.max_column + 1):
        h = sheet.cell(header_row, col).value
        d1 = sheet.cell(date_row, col).value if date_row else None
        label = str(h).strip() if h is not None else ""
        if re.match(r"^\d{4}/", label) or (d1 and hasattr(d1, "year")):
            if hasattr(d1, "year"):
                key = d1.strftime("%Y-%m-%d")
            else:
                key = label.split()[0]
            weeks[col] = key
    return weeks


def scan_pi_rows(sheet, project_code="500699-1"):
    headers = header_map(sheet)
    item_col = headers.get("Item") or headers.get("item")
    code_col = headers.get("项目代码") or headers.get("ProjectCode")
    pc_col = headers.get("PC")
    weeks = week_cols(sheet)
    hits = []
    for r in range(4, sheet.max_row + 1):
        code = sheet.cell(r, code_col).value if code_col else None
        if str(code or "").strip() != project_code:
            continue
        item = str(sheet.cell(r, item_col).value or "").lower()
        if "plan" not in item or "input" not in item:
            continue
        pc = sheet.cell(r, pc_col).value if pc_col else ""
        row_vals = {}
        for col, wk in weeks.items():
            v = sheet.cell(r, col).value
            if v is not None and v != "":
                row_vals[wk] = v
        hits.append({"row": r, "pc": pc, "item": sheet.cell(r, item_col).value, "weeks": row_vals})
    return hits


def main():
    if not XLSX.is_file():
        print("missing", XLSX)
        return 1
    wb = openpyxl.load_workbook(XLSX, data_only=True)
    sheet = find_detail_sheet(wb)
    if not sheet:
        print("no detail sheet")
        return 1
    hits = scan_pi_rows(sheet)
    print("Excel", XLSX.name, "Plan Input rows for 500699-1:", len(hits))
    for h in hits:
        print(json.dumps(h, ensure_ascii=False, default=str))
    return 0


if __name__ == "__main__":
    sys.exit(main())
