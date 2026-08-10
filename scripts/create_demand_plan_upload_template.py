# -*- coding: utf-8 -*-
"""生成需求计划 Excel 上传模板（方案 A：项目信息含新增/变更）。"""
from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.datavalidation import DataValidation

OUTPUT = Path(__file__).resolve().parents[1] / "templates" / "需求计划上传模板.xlsx"

HEADER_FONT = Font(bold=True, color="FFFFFF", size=11)
HEADER_FILL = PatternFill("solid", fgColor="4472C4")
HEADER_ALIGN = Alignment(horizontal="center", vertical="center", wrap_text=True)
EXAMPLE_FILL = PatternFill("solid", fgColor="FFF2CC")
NOTE_FONT = Font(italic=True, color="666666", size=10)


def build_week_labels(start_year: int, start_month: int, end_year: int, end_month: int):
    labels = []
    y, m = start_year, start_month
    while y < end_year or (y == end_year and m <= end_month):
        labels.extend([f"{y}/{m}/1", f"{y}/{m}/8", f"{y}/{m}/15", f"{y}/{m}/22"])
        m += 1
        if m > 12:
            m = 1
            y += 1
    return labels


def style_header_row(ws, col_count: int, row: int = 1):
    for c in range(1, col_count + 1):
        cell = ws.cell(row=row, column=c)
        cell.font = HEADER_FONT
        cell.fill = HEADER_FILL
        cell.alignment = HEADER_ALIGN


def set_col_widths(ws, widths: dict):
    for col_idx, width in widths.items():
        ws.column_dimensions[get_column_letter(col_idx)].width = width


def create_config_sheet(wb: Workbook):
    ws = wb.active
    ws.title = "配置"
    rows = [
        ("配置项", "值", "说明"),
        ("年份", 2026, "对应接口 year"),
        ("起始月", "2026/1", "格式：年/月"),
        ("结束月", "2026/12", "与页面查询月份范围一致；用于生成周列表头"),
        ("API地址", "http://localhost:8081/poi-api", "仅数据源=API 时使用"),
        ("静默提示", "否", "填「是」时成功只写状态栏"),
        ("数据源", "数据库", "数据库=直连 SQL；API=走 poi-service"),
        ("数据库服务器", "10.162.122.141", "SQL Server 主机"),
        ("数据库名", "BudgetDB", ""),
        ("数据库用户", "SA", ""),
        ("数据库密码", "", "与 poi-service application-dev.yml 一致"),
        ("", "", ""),
        ("说明", "", ""),
        ("项目信息", "操作类型=新增：宏展开为 Plan Input/Real Input/Plan Output 三条", ""),
        ("项目信息", "操作类型=变更：不展开 Item；原_* 列映射为 API 的 __old_*", ""),
        ("变更数据", "周列键必须为 2026/1/1 完整格式（勿用 26/1/1 上传）", ""),
        ("良率", "Item 与变更数据一致；匹配键为项目名称+项目代码+厂区+线别+制程", ""),
    ]
    for r, row in enumerate(rows, start=1):
        for c, val in enumerate(row, start=1):
            ws.cell(row=r, column=c, value=val)
    style_header_row(ws, 3)
    ws.freeze_panes = "A2"
    set_col_widths(ws, {1: 14, 2: 18, 3: 52})


def create_project_sheet(wb: Workbook):
    ws = wb.create_sheet("项目信息")
    headers = [
        "操作类型",
        "PC",
        "产品组",
        "PM",
        "项目名称",
        "项目代码",
        "厂区",
        "线别",
        "制程",
        "制程周期",
        "原_PC",
        "原_产品组",
        "原_PM",
        "原_项目名称",
        "原_项目代码",
        "原_厂区",
        "原_线别",
        "原_制程",
        "原_制程周期",
    ]
    for c, h in enumerate(headers, start=1):
        ws.cell(row=1, column=c, value=h)
    style_header_row(ws, len(headers))

    # 示例：新增
    ws.append(
        [
            "新增",
            "PC-A",
            "组1",
            "张三",
            "示例项目-新增",
            "PRJ-NEW-001",
            "1000",
            "Lab",
            "光学",
            "4",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
            "",
        ]
    )
    # 示例：变更
    ws.append(
        [
            "变更",
            "PC-A",
            "组1",
            "张三",
            "示例项目-更名后",
            "PRJ-NEW-001",
            "1000",
            "Lab",
            "光学",
            "6",
            "PC-A",
            "组1",
            "张三",
            "示例项目-新增",
            "PRJ-NEW-001",
            "1000",
            "Lab",
            "光学",
            "4",
        ]
    )
    for r in (2, 3):
        for c in range(1, len(headers) + 1):
            ws.cell(row=r, column=c).fill = EXAMPLE_FILL

    dv = DataValidation(type="list", formula1='"新增,变更"', allow_blank=False)
    dv.error = "请选择：新增 或 变更"
    ws.add_data_validation(dv)
    dv.add(f"A2:A5000")

    ws.freeze_panes = "A2"
    widths = {1: 10, 2: 10, 3: 10, 4: 10, 5: 22, 6: 14, 7: 8, 8: 8, 9: 10, 10: 10}
    for i in range(11, 20):
        widths[i] = 12
    set_col_widths(ws, widths)

    note_row = 5
    ws.cell(row=note_row, column=1, value="提示：示例行上传前请删除或清空。变更新增时原_* 可留空由宏从快照补全。").font = NOTE_FONT


def create_change_data_sheet(wb: Workbook, week_labels: list):
    ws = wb.create_sheet("变更数据")
    fixed = [
        "PC",
        "产品组",
        "PM",
        "项目名称",
        "项目代码",
        "厂区",
        "线别",
        "制程",
        "制程周期",
        "Item",
    ]
    headers = fixed + week_labels
    for c, h in enumerate(headers, start=1):
        ws.cell(row=1, column=c, value=h)
    style_header_row(ws, len(headers))

    example = [
        "PC-A",
        "组1",
        "张三",
        "示例项目-新增",
        "PRJ-NEW-001",
        "1000",
        "Lab",
        "光学",
        "4",
        "Plan Input",
    ] + [""] * len(week_labels)
    ws.append(example)
    example2 = example.copy()
    example2[9] = "Real Input"
    ws.append(example2)
    example3 = example.copy()
    example3[9] = "Plan Output"
    ws.append(example3)
    for r in (2, 3, 4):
        for c in range(1, len(headers) + 1):
            ws.cell(row=r, column=c).fill = EXAMPLE_FILL

    item_dv = DataValidation(
        type="list",
        formula1='"Plan Input,Real Input,Plan Output"',
        allow_blank=True,
    )
    ws.add_data_validation(item_dv)
    item_dv.add("J2:J5000")

    ws.freeze_panes = "K2"
    widths = {i: 10 for i in range(1, 11)}
    widths[5] = 22
    widths[10] = 14
    for i, _ in enumerate(week_labels, start=11):
        widths[i] = 11
    set_col_widths(ws, widths)


def create_yield_sheet(wb: Workbook, week_labels: list):
    ws = wb.create_sheet("良率")
    fixed = [
        "PC",
        "产品组",
        "PM",
        "项目名称",
        "项目代码",
        "厂区",
        "线别",
        "制程",
        "制程周期",
        "Item",
        "AVG",
    ]
    headers = fixed + week_labels
    for c, h in enumerate(headers, start=1):
        ws.cell(row=1, column=c, value=h)
    style_header_row(ws, len(headers))

    example = [
        "PC-A",
        "组1",
        "张三",
        "示例项目-新增",
        "PRJ-NEW-001",
        "1000",
        "Lab",
        "光学",
        "4",
        "Plan Output",
        "0.95",
    ] + [""] * len(week_labels)
    ws.append(example)
    for c in range(1, len(headers) + 1):
        ws.cell(row=2, column=c).fill = EXAMPLE_FILL

    item_dv = DataValidation(
        type="list",
        formula1='"Plan Input,Real Input,Plan Output"',
        allow_blank=True,
    )
    ws.add_data_validation(item_dv)
    item_dv.add("J2:J5000")

    ws.freeze_panes = "L2"
    widths = {i: 10 for i in range(1, 12)}
    widths[5] = 22
    widths[11] = 8
    for i, _ in enumerate(week_labels, start=12):
        widths[i] = 11
    set_col_widths(ws, widths)


def main():
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    week_labels = build_week_labels(2026, 1, 2026, 12)

    wb = Workbook()
    create_config_sheet(wb)
    create_project_sheet(wb)
    create_change_data_sheet(wb, week_labels)
    create_yield_sheet(wb, week_labels)

    wb.save(OUTPUT)
    print(f"已生成: {OUTPUT}")
    print(f"周列数量: {len(week_labels)}（2026/1 ~ 2026/12）")


if __name__ == "__main__":
    main()
