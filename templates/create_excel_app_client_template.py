# -*- coding: utf-8 -*-
"""生成 Excel 用户端模板.xlsm：「用户端」第 1 个 Sheet；A 列纵向按钮；数据区 C 列第 5 行起。"""
from __future__ import annotations

import subprocess
import sys
import time
from pathlib import Path

import win32com.client

ROOT = Path(__file__).resolve().parent
OUT = ROOT / "Excel用户端模板.xlsm"
XLSM_RESOLVED = str(OUT.resolve())

XL_OPENXML_MACRO = 52
LIST_HEADER_ROW = 6
LIST_START = 7
LIST_END = 26

# A 列：与线上一致的 API 操作；B 列：仅本工作簿的本地操作
BTN_ROWS_A = (1, 2, 3, 4)
BTN_SPECS_A = [
    ("刷新列表", "ExcelAppBtn_RefreshSheetList_Click", "btnRefresh"),
    ("上传选中", "ExcelAppBtn_UploadSelectedSheets_Click", "btnUpSel"),
    ("下载选中", "ExcelAppBtn_DownloadSelectedSheets_Click", "btnDnSel"),
    ("删除选中", "ExcelAppBtn_DeleteSelectedSheets_Click", "btnDelSel"),
]
BTN_LOCAL_B = ("合并业务表", "ExcelAppBtn_MergeBusinessSheets_Click", "btnMerge")
CHECK_HEADER_ROW = LIST_HEADER_ROW
CHECK_HEADER_COL = 3


def col_width_estimate(*texts: str, minimum: float = 8.0, extra: float = 1.8) -> float:
    """按单元格/按钮文字估算列宽（中文按约 2 单位，英文按 1）。"""
    best = minimum
    for text in texts:
        units = 0.0
        for ch in str(text):
            units += 2.0 if ord(ch) > 127 else 1.0
        best = max(best, units + extra)
    return best


def col_width_for_check_header() -> float:
    """C 列表头并排两个按钮，列宽≈两钮之和（中文按钮留足余量）。"""
    w1 = col_width_estimate("全选", minimum=7.0, extra=3.0)
    w2 = col_width_estimate("全不选", minimum=9.0, extra=3.0)
    return max(19.0, w1 + w2 + 2.0)


def close_excel() -> None:
    try:
        xl = win32com.client.GetObject(Class="Excel.Application")
        for i in range(xl.Workbooks.Count, 0, -1):
            try:
                wb = xl.Workbooks(i)
                p = str(Path(wb.FullName).resolve())
                if p.lower() == XLSM_RESOLVED.lower():
                    wb.Close(SaveChanges=False)
            except Exception:
                pass
        if xl.Workbooks.Count == 0:
            xl.Quit()
    except Exception:
        pass
    subprocess.run(["taskkill", "/F", "/IM", "EXCEL.EXE"], capture_output=True, check=False)
    time.sleep(1.0)


def add_button(
    ws,
    left,
    top,
    width,
    height,
    text,
    macro,
    shape_name: str | None = None,
    font_size: int = 9,
):
    sh = ws.Shapes.AddShape(5, left, top, width, height)
    if shape_name:
        try:
            sh.Name = shape_name
        except Exception:
            pass
    sh.TextFrame2.TextRange.Text = text
    sh.TextFrame2.TextRange.Font.Size = font_size
    sh.OnAction = macro
    print(f"  按钮 [{text}] -> {macro}")


def add_check_header_buttons(ws) -> None:
    """全选 / 全不选：并排放在「勾选」表头单元格 C6 内。"""
    row = CHECK_HEADER_ROW
    col = CHECK_HEADER_COL
    ws.Rows(row).RowHeight = 30
    cell = ws.Cells(row, col)
    cell.ClearContents
    cell.Interior.Color = 49407
    pad = 3
    gap = 3
    inner_w = cell.Width - pad * 2
    half_w = (inner_w - gap) / 2
    h = cell.Height - pad * 2
    top = cell.Top + pad
    left0 = cell.Left + pad
    add_button(
        ws,
        left0,
        top,
        half_w,
        h,
        "全选",
        "ExcelAppBtn_SelectAllSheets_Click",
        "btnSelAllHdr",
        font_size=9,
    )
    add_button(
        ws,
        left0 + half_w + gap,
        top,
        half_w,
        h,
        "全不选",
        "ExcelAppBtn_SelectNoneSheets_Click",
        "btnSelNoneHdr",
        font_size=9,
    )


def add_button_in_row(ws, row: int, text: str, macro: str, shape_name: str, col: str = "A") -> None:
    ws.Rows(row).RowHeight = 26
    anchor = ws.Range(f"{col}{row}")
    pad = 3
    add_button(
        ws,
        anchor.Left + pad,
        anchor.Top + pad,
        anchor.Width - pad * 2,
        anchor.Height - pad * 2,
        text,
        macro,
        shape_name,
    )


def add_local_column_hint(ws) -> None:
    """B 列说明：与 A 列线上操作区分。"""
    ws.Range("B2").Value = "本表本地"
    ws.Range("B2").Font.Size = 9
    ws.Range("B2").Font.Color = 8421504
    ws.Range("B2").HorizontalAlignment = -4108


def _style_config_block(ws) -> None:
    lbl = ws.Range("C1:C4")
    lbl.Font.Bold = True
    lbl.Interior.Color = 15921906
    lbl.HorizontalAlignment = -4152
    ws.Range("D1:D4").Interior.Color = 16777215
    ws.Range("D1:D4").Borders.LineStyle = 1
    ws.Range("F1:F4").Font.Color = 8421504
    ws.Range("F1:F4").Font.Size = 9


def _style_data_table(ws) -> None:
    title = ws.Range(f"C{LIST_HEADER_ROW - 1}:J{LIST_HEADER_ROW - 1}")
    title.Merge()
    title.Value = "Sheet 列表（C 列 Y=勾选；全选/全不选仅作用于有数据的行）"
    title.Font.Bold = True
    title.Font.Size = 10
    title.Interior.Color = 14277081
    title.HorizontalAlignment = -4108

    hdr = ws.Range(
        ws.Cells(LIST_HEADER_ROW, 4),
        ws.Cells(LIST_HEADER_ROW, 10),
    )
    hdr.Value = ("文件表Sheet", "数据库Sheet", "说明", "版本", "最近上传时间", "第一次上传时间", "上传人")
    _style_table_header(hdr)

    body = ws.Range(
        ws.Cells(LIST_START, 3),
        ws.Cells(LIST_END, 10),
    )
    body.Borders.LineStyle = 1
    body.HorizontalAlignment = -4131
    ws.Range(f"C{LIST_START}:C{LIST_END}").HorizontalAlignment = -4108
    ws.Range(f"G{LIST_START}:G{LIST_END}").HorizontalAlignment = -4108
    ws.Range(f"H{LIST_START}:J{LIST_END}").HorizontalAlignment = -4108

    for r in range(LIST_START, LIST_END + 1):
        if (r - LIST_START) % 2 == 1:
            ws.Range(f"C{r}:J{r}").Interior.Color = 16777215
        else:
            ws.Range(f"C{r}:J{r}").Interior.Color = 15921906

    ws.Range(f"C{LIST_START}:J{LIST_END}").RowHeight = 18
    ws.Activate()
    ws.Range(f"C{LIST_START}").Select()
    ws.Application.ActiveWindow.FreezePanes = True


def setup_user_sheet(ws):
    col_a = col_width_estimate("刷新列表", "上传选中", "下载选中", "删除选中", minimum=11.0)
    col_b = col_width_estimate("合并业务表", "本表本地", minimum=12.0)
    col_c = col_width_for_check_header()
    col_d = col_width_estimate("文件表Sheet", "业务数据A", "业务数据B", minimum=14.0)
    col_e = col_width_estimate("数据库Sheet", minimum=12.0)
    col_f = col_width_estimate("说明", "已同步，可下载", "刷新列表后显示", minimum=22.0)
    col_g = col_width_estimate("版本", "999", minimum=7.0)
    col_h = col_width_estimate("最近上传时间", "2026-05-22 14:30", minimum=18.0)
    col_i = col_width_estimate("第一次上传时间", minimum=18.0)
    col_j = col_width_estimate("上传人", minimum=10.0)

    ws.Columns("A:A").ColumnWidth = col_a
    ws.Columns("B:B").ColumnWidth = col_b
    ws.Columns("C:C").ColumnWidth = col_c
    ws.Columns("D:D").ColumnWidth = col_d
    ws.Columns("E:E").ColumnWidth = col_e
    ws.Columns("F:F").ColumnWidth = col_f
    ws.Columns("G:G").ColumnWidth = col_g
    ws.Columns("H:H").ColumnWidth = col_h
    ws.Columns("I:I").ColumnWidth = col_i
    ws.Columns("J:J").ColumnWidth = col_j

    rows = [
        ("C1", "API根地址", "D1", "http://localhost:8081/poi-api", "poi-service 根路径"),
        ("C2", "文档键 docKey", "D2", "demo_workbook", "各 Sheet 存为 D2__Sheet名"),
        ("C3", "操作人", "D3", "", "可选"),
        ("C4", "备注", "D4", "", "上传时可选"),
    ]
    for c_lbl, lbl, c_val, val, hint in rows:
        ws.Range(c_lbl).Value = lbl
        ws.Range(c_val).Value = val
        ws.Range(f"F{int(c_lbl[1:])}").Value = hint
    _style_config_block(ws)

    for i, sn in enumerate(["业务数据A", "业务数据B"]):
        r = LIST_START + i
        ws.Cells(r, 3).Value = ""
        ws.Cells(r, 4).Value = sn
        ws.Cells(r, 5).Value = "—"
        ws.Cells(r, 6).Value = "刷新列表后显示"
        ws.Cells(r, 7).Value = ""
        ws.Cells(r, 8).Value = ""
        ws.Cells(r, 9).Value = ""
        ws.Cells(r, 10).Value = ""

    _style_data_table(ws)
    add_check_header_buttons(ws)

    for row, (text, macro, name) in zip(BTN_ROWS_A, BTN_SPECS_A):
        add_button_in_row(ws, row, text, macro, name, "A")
    add_button_in_row(ws, 1, BTN_LOCAL_B[0], BTN_LOCAL_B[1], BTN_LOCAL_B[2], "B")
    add_local_column_hint(ws)


def _style_table_header(rng) -> None:
    rng.Font.Bold = True
    rng.Interior.Color = 49407
    rng.Borders.LineStyle = 1
    rng.HorizontalAlignment = -4108


def fill_sheet_a(ws) -> None:
    """测试数据 A：公式、合并、底色、边框。"""
    ws.Range("A1:H1").Merge()
    ws.Range("A1").Value = "业务数据A — 上传测试（改单元格后上传，再下载对比是否一致）"
    ws.Range("A1").Font.Bold = True
    ws.Range("A1").Font.Size = 11
    ws.Range("A1").Interior.Color = 12632256
    ws.Range("A1").HorizontalAlignment = -4108

    ws.Range("A3:H3").Value = ("项目编号", "项目名称", "负责人", "1月", "2月", "3月", "合计", "备注")
    _style_table_header(ws.Range("A3:H3"))

    rows = [
        ("P-001", "华东产能扩建", "张三", 120, 135, 150, "在研"),
        ("P-002", "西南仓储物流", "李四", 80, 92, 88, "在研"),
        ("P-003", "华北设备更新", "王五", 200, 180, 210, "已批"),
        ("P-004", "华南研发中心", "赵六", 95, 110, 105, ""),
        ("P-005", "海外代工线", "钱七", 60, 75, 90, "暂停"),
        ("P-006", "模具国产化", "孙八", 45, 50, 55, "在研"),
    ]
    for i, row in enumerate(rows):
        r = 4 + i
        ws.Cells(r, 1).Value = row[0]
        ws.Cells(r, 2).Value = row[1]
        ws.Cells(r, 3).Value = row[2]
        ws.Cells(r, 4).Value = row[3]
        ws.Cells(r, 5).Value = row[4]
        ws.Cells(r, 6).Value = row[5]
        ws.Cells(r, 7).Formula = f"=SUM(D{r}:F{r})"
        ws.Cells(r, 8).Value = row[6]
        if i % 2 == 0:
            ws.Range(f"A{r}:H{r}").Interior.Color = 16777215
        else:
            ws.Range(f"D{r}:F{r}").Interior.Color = 65535

    last = 4 + len(rows) - 1
    ws.Cells(last + 2, 6).Value = "季度合计"
    ws.Cells(last + 2, 6).Font.Bold = True
    ws.Cells(last + 2, 7).Formula = f"=SUM(G4:G{last})"
    ws.Range(f"A3:H{last}").Borders.LineStyle = 1
    ws.Columns("A:H").AutoFit()


def fill_sheet_b(ws) -> None:
    """测试数据 B：良率/产量示例。"""
    ws.Range("A1:F1").Merge()
    ws.Range("A1").Value = "业务数据B — 良率与产量测试"
    ws.Range("A1").Font.Bold = True
    ws.Range("A1").Interior.Color = 10092543
    ws.Range("A1").HorizontalAlignment = -4108

    ws.Range("A3:F3").Value = ("产线", "产品", "计划产量", "实际产量", "良率", "差额")
    _style_table_header(ws.Range("A3:F3"))

    lines = [
        ("L1", "模组-A", 10000, 9850, 0.985),
        ("L1", "模组-B", 8000, 7720, 0.965),
        ("L2", "整机-X", 5000, 4950, 0.99),
        ("L2", "整机-Y", 3200, 3008, 0.94),
        ("L3", "配件-01", 15000, 14920, 0.9947),
    ]
    for i, row in enumerate(lines):
        r = 4 + i
        ws.Cells(r, 1).Value = row[0]
        ws.Cells(r, 2).Value = row[1]
        ws.Cells(r, 3).Value = row[2]
        ws.Cells(r, 4).Value = row[3]
        ws.Cells(r, 5).Value = row[4]
        ws.Cells(r, 5).NumberFormat = "0.00%"
        ws.Cells(r, 6).Formula = f"=D{r}-C{r}"
        if row[4] < 0.97:
            ws.Range(f"A{r}:F{r}").Interior.Color = 255

    ws.Range("A9:F9").Merge()
    ws.Range("A9").Value = "说明：黄色=产量月份；红色行=良率低于97%"
    ws.Range("A9").Font.Italic = True
    ws.Columns("A:F").AutoFit()


def main() -> int:

    if OUT.exists():
        print(f"已存在，将覆盖: {OUT}")
    close_excel()

    xl = win32com.client.DispatchEx("Excel.Application")
    xl.Visible = False
    xl.DisplayAlerts = False
    try:
        wb = xl.Workbooks.Add()
        while wb.Worksheets.Count > 1:
            wb.Worksheets(wb.Worksheets.Count).Delete()
        ws_user = wb.Worksheets(1)
        ws_user.Name = "用户端"
        setup_user_sheet(ws_user)

        ws1 = wb.Worksheets.Add(After=ws_user)
        ws1.Name = "业务数据A"
        fill_sheet_a(ws1)

        ws2 = wb.Worksheets.Add(After=ws1)
        ws2.Name = "业务数据B"
        fill_sheet_b(ws2)

        ws_user.Move(Before=wb.Worksheets(1))

        if OUT.exists():
            OUT.unlink()
        wb.SaveAs(str(OUT), FileFormat=XL_OPENXML_MACRO)
        print(f"已生成: {OUT}")
        wb.Close(SaveChanges=False)
    finally:
        xl.Quit()

    print("正在注入 VBA 并绑定按钮宏...")
    import inject_excel_app_vba

    return inject_excel_app_vba.main()


if __name__ == "__main__":
    sys.exit(main())
