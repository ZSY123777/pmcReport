# -*- coding: utf-8 -*-
"""按用户截图格式生成「制程参数」Excel：每个机种+项目名称+项目代码一组。

- 日期列：直接取计划输入 mrp_mps_plan_period 的全部周次（今天之后）
- 良率：各制程不同，整数百分比（90% / 92% / 93% / 80% 等）
- 列序：机种 / 项目名称 / 项目代码 / 上阶制程 / 大制程 / 制程端-PCBA料号 / 制程周期 / 各周
"""
import os
import random
import sys

from openpyxl import Workbook
from openpyxl.styles import Alignment, Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter

sys.path.insert(0, r"d:\new\pmcReport\pva-service\mrp_engine")

from mrp.config import DbConfig  # noqa: E402
from mrp.db import Database  # noqa: E402

OUT = r"d:\new\pmcReport\budget\scripts\out\制程参数-生成.xlsx"

# (大制程, 下阶制程, 制程端, 周期)
# 链：COC 与 PCBA 同层 → CB → BOSA → Module
def pcba_part_for(bom504, project_code, model):
    key = ((project_code or "").strip().upper(), (model or "").strip())
    part = bom504.get(key)
    if part:
        return part
    return "504-xxxx"


CHAIN_TEMPLATE = [
    ("COC", "CB", "COC", 4),
    ("PCBA", "CB", "__PCBA504__", 2),
    ("CB", "BOSA", "CB", 6),
    ("CB", "BOSA", "Preform (CB下级)-分配", -1),
    ("BOSA", "Module", "OB", 6),
    ("BOSA", "Module", "OE", 6),
    ("BOSA", "Module", "Preform (OB下级)-分配", -4),
    ("Module", "", "Module", 1),
]

# 每个制程的良率区间（整数百分比）
YIELD_RANGE = {
    "COC": (88, 95),
    "CB": (90, 96),
    "Preform (CB下级)-分配": (91, 97),
    "OB": (88, 94),
    "OE": (90, 96),
    "Preform (OB下级)-分配": (91, 97),
    "504-xxxx": (90, 95),
    "Module": (78, 86),
}


def main():
    db = Database(DbConfig.from_env())
    db.connect()

    fid = db.scalar("SELECT TOP 1 FileId FROM dbo.mrp_production_plan ORDER BY UploadTime DESC")
    periods = db.query(
        "SELECT col_ord, time_label FROM dbo.mrp_mps_plan_period"
        " WHERE file_id = ? ORDER BY col_ord",
        [fid],
    )
    labels = [p["time_label"] for p in periods]

    rows = db.query("""
        SELECT ProjectCode, ModelDpMrp, MajorModel, COUNT(1) AS c
        FROM dbo.mrp_production_plan
        WHERE ProjectCode IS NOT NULL AND ModelDpMrp IS NOT NULL
        GROUP BY ProjectCode, ModelDpMrp, MajorModel
        ORDER BY ProjectCode, ModelDpMrp
    """)
    bom_rows = db.query("""
        SELECT LTRIM(RTRIM(ProjectCode)) AS project_code,
               LTRIM(RTRIM(ModelName)) AS machine_model,
               LTRIM(RTRIM(ProcessOrPcba)) AS process_end_part,
               LTRIM(RTRIM(MaterialType)) AS material_type
        FROM dbo.BN_BomMaintain
        WHERE LTRIM(RTRIM(ISNULL(ProcessOrPcba, N''))) LIKE N'504-%'
          AND UPPER(LTRIM(RTRIM(ProcessOrPcba))) NOT IN (N'504-XXXX')
    """)
    db.close()

    bom504 = {}
    for br in bom_rows:
        part = (br.get("process_end_part") or "").strip()
        if not part:
            continue
        key = ((br.get("project_code") or "").strip().upper(), (br.get("machine_model") or "").strip())
        mt = (br.get("material_type") or "").upper()
        rank = 0 if "PCBA" in mt or "EVB" in mt else 1
        prev = bom504.get(key)
        if prev is None or rank < prev[0]:
            bom504[key] = (rank, part)
    bom504 = {k: v[1] for k, v in bom504.items()}

    seen = set()
    combos = []
    for r in rows:
        code = r["ProjectCode"]
        if code in seen:
            continue
        seen.add(code)
        combos.append((r["ModelDpMrp"], r["MajorModel"], code))

    wb = Workbook()
    ws = wb.active
    ws.title = "制程参数"

    headers = ["机种", "项目名称", "项目代码", "大制程", "下阶制程",
               "制程端/PCBA料号", "厂别", "制程周期"] + labels

    head_fill = PatternFill("solid", fgColor="A8C8E8")
    head_font = Font(bold=True, color="12304F", size=11)
    thin = Side(style="thin", color="B4B4B4")
    border = Border(left=thin, right=thin, top=thin, bottom=thin)
    center = Alignment(horizontal="center", vertical="center", wrap_text=True)

    for c, h in enumerate(headers, start=1):
        cell = ws.cell(row=1, column=c, value=h)
        cell.fill = head_fill
        cell.font = head_font
        cell.alignment = center
        cell.border = border

    r = 2
    random.seed(20261218)
    for model, major, code in combos:
        chain = []
        for main_p, next_p, part, cycle in CHAIN_TEMPLATE:
            if part == "__PCBA504__":
                part = pcba_part_for(bom504, code, model)
            chain.append((main_p, next_p, part, cycle))
        for main_p, next_p, part, cycle in chain:
            lo, hi = YIELD_RANGE.get(part, YIELD_RANGE.get("504-xxxx", (90, 95)))
            yield_pct = random.randint(lo, hi)
            ws.cell(row=r, column=1, value=model)
            ws.cell(row=r, column=2, value=major)
            ws.cell(row=r, column=3, value=code)
            ws.cell(row=r, column=4, value=main_p)
            ws.cell(row=r, column=5, value=next_p)
            ws.cell(row=r, column=6, value=part)
            plant_pool = ["1000", "2000", "5000", "6000", "淮安", "越南"]
            plant = "" if main_p in ("CB", "Module") else random.choice(plant_pool)
            ws.cell(row=r, column=7, value=plant)
            ws.cell(row=r, column=8, value=cycle)
            for i in range(len(labels)):
                cell = ws.cell(row=r, column=9 + i, value=yield_pct / 100.0)
                cell.number_format = "0%"
            for c in range(1, len(headers) + 1):
                cell = ws.cell(row=r, column=c)
                cell.border = border
                cell.alignment = center
            r += 1

    widths = [26, 34, 12, 10, 10, 26, 8, 9] + [10] * len(labels)
    for i, w in enumerate(widths, start=1):
        ws.column_dimensions[get_column_letter(i)].width = w
    ws.freeze_panes = "I2"

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    wb.save(OUT)
    print("WROTE", OUT)
    print("COMBOS", len(combos), "ROWS", r - 2, "PERIODS", len(labels))
    print("FIRST", labels[0], "LAST", labels[-1])


if __name__ == "__main__":
    main()
