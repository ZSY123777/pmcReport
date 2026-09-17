# -*- coding: utf-8 -*-
"""从标准瓶颈 Excel 生成内置导出模板（仅保留标题/表头/样式行，去掉大段空数据行）。"""
from __future__ import print_function

import os
import shutil
import sys

try:
    import openpyxl
except ImportError:
    print("pip install openpyxl", file=sys.stderr)
    sys.exit(1)

# 9 张原始表：保留到表头 + 少量样式参考行即可
KEEP_ROWS = {
    "大替代组": 6,
    "投产计划": 12,
    "BOM清单": 8,
    "物料主数据": 5,
    "RD总需求": 6,
    "库存数据": 5,
    "库存禁用": 5,
    "到料计划": 5,
    "库位归属": 5,
}

DEFAULT_SRC = r"C:\Users\eva.zhan\Downloads\20260906 瓶颈表 新~.xlsx"
OUT = os.path.join(
    os.path.dirname(__file__), "..", "src", "main", "resources", "bottleneck", "bn-export-template.xlsx"
)


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else DEFAULT_SRC
    out = os.path.abspath(OUT)
    if not os.path.isfile(src):
        print("source not found:", src, file=sys.stderr)
        sys.exit(1)
    os.makedirs(os.path.dirname(out), exist_ok=True)
    tmp = out + ".building.xlsx"
    shutil.copy2(src, tmp)
    print("loading", src)
    wb = openpyxl.load_workbook(tmp)
    for sheet_name, keep in KEEP_ROWS.items():
        if sheet_name not in wb.sheetnames:
            print("skip missing sheet:", sheet_name)
            continue
        ws = wb[sheet_name]
        max_r = ws.max_row or 0
        if max_r > keep:
            ws.delete_rows(keep + 1, max_r - keep)
            print("trim", sheet_name, max_r, "->", keep)
    wb.save(out)
    wb.close()
    os.remove(tmp)
    print("wrote", out, "size", os.path.getsize(out))


if __name__ == "__main__":
    main()
