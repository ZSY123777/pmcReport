#!/usr/bin/env python3
"""Delete PP template rows 1-2 (instruction + month band) on 投产明细 / 良率 sheets."""
from __future__ import annotations

import sys
from pathlib import Path

from openpyxl import load_workbook

ROOT = Path(__file__).resolve().parents[1]
DEFAULT = ROOT / "src" / "main" / "resources" / "excel" / "PP_ProdDemandPlan_template.xlsx"


def row_has_item(ws, row: int) -> bool:
    for c in range(1, min(ws.max_column or 1, 40) + 1):
        v = ws.cell(row, c).value
        if v is not None and str(v).strip().lower() == "item":
            return True
    return False


def trim_sheet(ws, rows_to_delete: int = 2) -> None:
    if ws.max_row is None or ws.max_row <= rows_to_delete:
        return
  # 已是瘦模版：第 1 行即 Item 表头
    if row_has_item(ws, 1):
        return
  # 旧模版：第 3 行 Item，去掉前两行
    if not row_has_item(ws, 3):
        return
    ws.delete_rows(1, rows_to_delete)


def main() -> int:
    target = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT
    if not target.is_file():
        sys.stderr.write("missing: %s\n" % target)
        return 1
    wb = load_workbook(target)
    for ws in wb.worksheets:
        title = ws.title or ""
        if "投产明细" in title or "良率" in title:
            trim_sheet(ws, 2)
    wb.save(target)
    print("trimmed", target.resolve())
    return 0


if __name__ == "__main__":
    raise SystemExit(main())