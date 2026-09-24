import re
import sys

import openpyxl

path = sys.argv[1] if len(sys.argv) > 1 else r"C:\Users\eva.zhan\Desktop\test.xlsx"
wb = openpyxl.load_workbook(path, read_only=True, data_only=True)
skip_kw = ("投产", "BOM", "物料", "RD", "库存", "到料", "库位", "汇总", "明细", "主料", "替代", "瓶颈")
for name in wb.sheetnames:
    if any(k in name for k in skip_kw):
        continue
    sh = wb[name]
    print("=== SHEET:", name, "maxrow", sh.max_row, "===")
    for r in range(1, 8):
        cells = []
        for c in range(1, 22):
            v = sh.cell(r, c).value
            if v is not None and str(v).strip():
                s = str(v).replace("\n", "|")[:25]
                cells.append("C%d=%s" % (c, s))
        if cells:
            print("R%d %s" % (r, "; ".join(cells)))
    remark_col = pn_col = None
    for c in range(1, 25):
        v = sh.cell(2, c).value
        if not v:
            continue
        t = str(v)
        if "备注" in t:
            remark_col = c
        if "BOM" in t or "料号" in t:
            pn_col = c
    print("remark_col", remark_col, "pn_col", pn_col)
    pc = pn_col or 9
    blocks = []
    for r in range(3, min(150, sh.max_row + 1)):
        v = sh.cell(r, pc).value
        if v and re.match(r"^\d{3}-", str(v).strip()):
            rem = sh.cell(r, remark_col or 2).value
            item = sh.cell(r, 17).value
            blocks.append((r, str(v).strip()[:12], str(rem)[:20] if rem else "", str(item)[:15] if item else ""))
    print("pn rows count", len(blocks), "first 15:", blocks[:15])
    for r in range(28, 50):
        cells = []
        for c in (1, 2, 9, 17, 18):
            v = sh.cell(r, c).value
            if v is not None and str(v).strip():
                cells.append("C%d=%s" % (c, str(v)[:18]))
        if cells:
            print("R%d %s" % (r, "; ".join(cells)))
    print()
wb.close()
