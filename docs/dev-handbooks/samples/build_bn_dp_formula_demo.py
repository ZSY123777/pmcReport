# -*- coding: utf-8 -*-
"""生成 BN≤DP 公式层限制效果样例 Excel。"""
from pathlib import Path

from openpyxl import Workbook
from openpyxl.formatting.rule import FormulaRule
from openpyxl.styles import Font, PatternFill, Alignment

OUT = Path(__file__).resolve().parent / "bn-dp-formula-demo.xlsx"

WEEKS = ["26/9/1", "26/9/8", "26/9/15", "26/9/22"]
VALS = [(100, 80), (100, 150), (None, 80), (None, None)]
NOTES = ["正常 BN≤DP", "超限 BN>DP", "DP空→0 仍超限", "双空 0=0 不超限"]

HEADER_FILL = PatternFill("solid", fgColor="1F4E79")
HEADER_FONT = Font(bold=True, color="FFFFFF")
INPUT_FILL = PatternFill("solid", fgColor="FFF2CC")
RED_FILL = PatternFill("solid", fgColor="FFC7CE")
MUTED = Font(color="666666", italic=True)


def n_expr(cell_ref: str) -> str:
    return f'IF(OR({cell_ref}="",{cell_ref}="-"),0,N({cell_ref}))'


def write_week_headers(ws, start_row: int) -> None:
    cell = ws.cell(start_row, 1, "项 / 周")
    cell.fill = HEADER_FILL
    cell.font = HEADER_FONT
    for i, w in enumerate(WEEKS):
        c = ws.cell(start_row, 2 + i, w)
        c.fill = HEADER_FILL
        c.font = HEADER_FONT
        c.alignment = Alignment(horizontal="center")


def autosize(ws, widths=None) -> None:
    widths = widths or {"A": 26, "B": 14, "C": 14, "D": 14, "E": 16}
    for col, w in widths.items():
        ws.column_dimensions[col].width = w


def main() -> None:
    wb = Workbook()

    ws0 = wb.active
    ws0.title = "说明"
    ws0["A1"] = "机种产销 · BN≤DP 公式层限制 · 效果样例"
    ws0["A1"].font = Font(bold=True, size=14)
    ws0["A3"] = "目的：对比几种「公式上限制」写法，方便拍板；不是正式产销表。"
    ws0["A5"] = "约定（与现规则一致）：空 / 「-」按 0 对比；看周列。黄格可改，改完看公式结果。"
    ws0["A7"] = "工作表"
    ws0["B7"] = "内容"
    ws0["A7"].font = Font(bold=True)
    ws0["B7"].font = Font(bold=True)
    for i, (a, b) in enumerate(
        [
            ("1_现状_仅数值对比", "BN、DP 各自独立；旁列公式标是否超限（模拟现后端校验，不改数）"),
            ("2_方案A_MIN截断", "瓶颈展示 = MIN(原瓶颈, DP)；超限时展示数被压住"),
            ("3_方案B_告警公式", "数不变；告警文字 + 条件格式标红（打开 Excel 即见）"),
            ("4_并排对照", "同一组输入下三种写法并排"),
        ],
        start=8,
    ):
        ws0[f"A{i}"] = a
        ws0[f"B{i}"] = b
    autosize(ws0, {"A": 22, "B": 78})

    ws1 = wb.create_sheet("1_现状_仅数值对比")
    ws1["A1"] = "现状类比：BN/DP 各自算；旁列公式判断是否超限（不改原数）"
    ws1["A1"].font = Font(bold=True, size=12)
    ws1["A2"] = "黄格可改。超限判定：N(BN)>N(DP)，空/- 按 0。"
    ws1["A2"].font = MUTED
    write_week_headers(ws1, 4)
    ws1["A5"] = "投产计划-DP"
    ws1["A6"] = "瓶颈投产-物料"
    ws1["A7"] = "是否超限（公式）"
    ws1["A8"] = "场景说明"
    for i, ((dp, bn), note) in enumerate(zip(VALS, NOTES)):
        col = 2 + i
        c_dp = ws1.cell(5, col, dp)
        c_bn = ws1.cell(6, col, bn)
        c_dp.fill = INPUT_FILL
        c_bn.fill = INPUT_FILL
        ws1.cell(
            7,
            col,
            f'=IF({n_expr(c_bn.coordinate)}>{n_expr(c_dp.coordinate)},"超限","OK")',
        )
        ws1.cell(8, col, note).font = MUTED
    autosize(ws1)
    ws1["A10"] = "说明：现在后端是求值后标红；这里用旁列公式模拟「检出」，主数不变。"
    ws1["A10"].font = MUTED

    ws2 = wb.create_sheet("2_方案A_MIN截断")
    ws2["A1"] = "方案 A：瓶颈展示 = MIN(原瓶颈, DP)；真值另行列出"
    ws2["A1"].font = Font(bold=True, size=12)
    ws2["A2"] = "注意：展示数被压住后，下游若引用「瓶颈展示」会跟着变小。"
    ws2["A2"].font = Font(color="C00000")
    write_week_headers(ws2, 4)
    ws2["A5"] = "投产计划-DP（输入）"
    ws2["A6"] = "瓶颈原值（输入）"
    ws2["A7"] = "瓶颈展示 MIN(原,DP)"
    ws2["A8"] = "是否改过数"
    ws2["A9"] = "场景说明"
    for i, ((dp, bn), note) in enumerate(zip(VALS, NOTES)):
        col = 2 + i
        c_dp = ws2.cell(5, col, dp)
        c_bn = ws2.cell(6, col, bn)
        c_dp.fill = INPUT_FILL
        c_bn.fill = INPUT_FILL
        ws2.cell(7, col, f"=MIN({n_expr(c_bn.coordinate)},{n_expr(c_dp.coordinate)})")
        ws2.cell(
            8,
            col,
            f'=IF({n_expr(c_bn.coordinate)}>{n_expr(c_dp.coordinate)},"已截断","未改")',
        )
        ws2.cell(9, col, note).font = MUTED
    autosize(ws2, {"A": 24, "B": 14, "C": 14, "D": 14, "E": 14})
    ws2["A11"] = "对比第2列：原瓶颈150、DP100 → 展示变100，并标「已截断」。"
    ws2["A11"].font = MUTED
    ws2["A12"] = "若选 A2：正式表可保留「瓶颈原值」+「瓶颈(受限)」两行。"
    ws2["A12"].font = MUTED

    ws3 = wb.create_sheet("3_方案B_告警公式")
    ws3["A1"] = "方案 B：数不变；告警公式 + 条件格式标红"
    ws3["A1"].font = Font(bold=True, size=12)
    ws3["A2"] = "打开后：超限列的 DP/BN 会被条件格式标成浅红（改黄格可即时变）。"
    ws3["A2"].font = MUTED
    write_week_headers(ws3, 4)
    ws3["A5"] = "投产计划-DP（输入）"
    ws3["A6"] = "瓶颈投产-物料（输入）"
    ws3["A7"] = "告警公式"
    ws3["A8"] = "场景说明"
    for i, ((dp, bn), note) in enumerate(zip(VALS, NOTES)):
        col = 2 + i
        c_dp = ws3.cell(5, col, dp)
        c_bn = ws3.cell(6, col, bn)
        c_dp.fill = INPUT_FILL
        c_bn.fill = INPUT_FILL
        letter = c_dp.column_letter
        ws3.cell(
            7,
            col,
            f'=IF({n_expr(c_bn.coordinate)}>{n_expr(c_dp.coordinate)},"瓶颈>DP","")',
        )
        ws3.cell(8, col, note).font = MUTED
        formula = (
            f'IF(OR({letter}6="",{letter}6="-"),0,N({letter}6))'
            f'>IF(OR({letter}5="",{letter}5="-"),0,N({letter}5))'
        )
        ws3.conditional_formatting.add(
            f"{letter}5:{letter}6",
            FormulaRule(formula=[formula], fill=RED_FILL),
        )
    autosize(ws3, {"A": 24, "B": 16, "C": 16, "D": 16, "E": 16})
    ws3["A10"] = "正式落地时：可对产销表周列批量写同类条件格式，主公式仍是原 BN/DP。"
    ws3["A10"].font = MUTED

    ws4 = wb.create_sheet("4_并排对照")
    ws4["A1"] = "同一输入下三种结果并排（默认 BN=150 > DP=100）"
    ws4["A1"].font = Font(bold=True, size=12)
    ws4["A3"] = "输入 DP"
    ws4["B3"] = 100
    ws4["C3"] = "输入 BN 原值"
    ws4["D3"] = 150
    ws4["B3"].fill = INPUT_FILL
    ws4["D3"].fill = INPUT_FILL
    ws4["A5"] = "写法"
    ws4["B5"] = "瓶颈单元格结果"
    ws4["C5"] = "说明"
    for c in ("A", "B", "C"):
        ws4[f"{c}5"].fill = HEADER_FILL
        ws4[f"{c}5"].font = HEADER_FONT
    ws4["A6"] = "现状 / 方案B（数不变）"
    ws4["B6"] = "=D3"
    ws4["C6"] = "仍显示 150；靠标红/告警提示"
    ws4["A7"] = "方案A MIN 截断"
    ws4["B7"] = f"=MIN({n_expr('D3')},{n_expr('B3')})"
    ws4["C7"] = "显示 100；真缺口被藏进「截断」"
    ws4["A8"] = "告警（B）"
    ws4["B8"] = f'=IF({n_expr("D3")}>{n_expr("B3")},"超限：请核对瓶颈与DP","OK")'
    ws4["C8"] = "不改数，只出字"
    autosize(ws4, {"A": 26, "B": 36, "C": 40, "D": 12})
    ws4["A10"] = "请改 B3/D3 黄格，观察 B6/B7/B8 变化。"
    ws4["A10"].font = MUTED

    OUT.parent.mkdir(parents=True, exist_ok=True)
    wb.save(OUT)
    print(OUT)


if __name__ == "__main__":
    main()
