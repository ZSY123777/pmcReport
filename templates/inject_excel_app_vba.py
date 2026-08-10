# -*- coding: utf-8 -*-
"""将 modExcelAppClient.bas 注入 Excel用户端模板.xlsm，仅绑定「用户端」按钮。"""
from __future__ import annotations

import subprocess
import sys
import time
from pathlib import Path

import win32com.client

ROOT = Path(__file__).resolve().parent
XLSM = ROOT / "Excel用户端模板.xlsm"
BAS = ROOT / "vba" / "modExcelAppClient.bas"
MODULE_NAME = "modExcelAppClient"
XLSM_RESOLVED = str(XLSM.resolve())
USER_SHEET = "用户端"

BTN_MAP = {
    "刷新": "ExcelAppBtn_RefreshSheetList_Click",
    "全选": "ExcelAppBtn_SelectAllSheets_Click",
    "全不选": "ExcelAppBtn_SelectNoneSheets_Click",
    "上传选中": "ExcelAppBtn_UploadSelectedSheets_Click",
    "下载选中": "ExcelAppBtn_DownloadSelectedSheets_Click",
    "删除选中": "ExcelAppBtn_DeleteSelectedSheets_Click",
    "合并业务": "ExcelAppBtn_MergeBusinessSheets_Click",
    "合并业务表": "ExcelAppBtn_MergeBusinessSheets_Click",
    # 兼容旧模板
    "新增": "ExcelAppBtn_Create_Click",
    "修改": "ExcelAppBtn_Update_Click",
    "查询": "ExcelAppBtn_Query_Click",
    "删除": "ExcelAppBtn_Delete_Click",
}

BTN_SPECS_A = [
    (1, "刷新列表", "ExcelAppBtn_RefreshSheetList_Click", "btnRefresh"),
    (2, "上传选中", "ExcelAppBtn_UploadSelectedSheets_Click", "btnUpSel"),
    (3, "下载选中", "ExcelAppBtn_DownloadSelectedSheets_Click", "btnDnSel"),
    (4, "删除选中", "ExcelAppBtn_DeleteSelectedSheets_Click", "btnDelSel"),
]
BTN_LOCAL_B = (1, "B", "合并业务表", "ExcelAppBtn_MergeBusinessSheets_Click", "btnMerge")


def close_excel_completely() -> None:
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
            try:
                xl.Quit()
            except Exception:
                pass
    except Exception:
        pass
    subprocess.run(["taskkill", "/F", "/IM", "EXCEL.EXE"], capture_output=True, check=False)
    time.sleep(1.5)


def read_bas_code() -> str:
    text = BAS.read_text(encoding="utf-8")
    lines = []
    for line in text.splitlines():
        if line.startswith("Attribute VB_Name"):
            continue
        lines.append(line)
    return "\n".join(lines)


def ensure_config(ws) -> None:
    labels = {
        "C1": "API根地址",
        "C2": "文档键 docKey",
        "C3": "操作人",
        "C4": "备注",
    }
    for cell, val in labels.items():
        if not str(ws.Range(cell).Value or "").strip():
            ws.Range(cell).Value = val
    hdr_titles = (
        "文件表Sheet",
        "数据库Sheet",
        "说明",
        "版本",
        "最近上传时间",
        "第一次上传时间",
        "上传人",
    )
    for col, title in enumerate(hdr_titles, start=4):
        ws.Cells(6, col).Value = title
    title = ws.Range("C5:J5")
    title.Merge()
    title.Value = "Sheet 列表（C 列 Y=勾选；全选/全不选仅作用于有数据的行）"
    title.Font.Bold = True
    title.Interior.Color = 14277081
    title.HorizontalAlignment = -4108
    hdr = ws.Range(ws.Cells(6, 4), ws.Cells(6, 10))
    hdr.Font.Bold = True
    hdr.Interior.Color = 49407
    hdr.HorizontalAlignment = -4108
    ws.Columns("H:H").ColumnWidth = 20
    ws.Columns("I:I").ColumnWidth = 20
    ws.Columns("J:J").ColumnWidth = 12
    if not str(ws.Range("D1").Value or "").strip():
        ws.Range("D1").Value = "http://localhost:8081/poi-api"
    if not str(ws.Range("D2").Value or "").strip():
        ws.Range("D2").Value = "demo_workbook"
    if not str(ws.Range("B2").Value or "").strip():
        ws.Range("B2").Value = "本表本地"
        ws.Range("B2").Font.Size = 9
        ws.Range("B2").Font.Color = 8421504


def remove_module(vbproj, name: str) -> None:
    try:
        vbproj.VBComponents.Remove(vbproj.VBComponents(name))
    except Exception:
        pass


def inject_module(vbproj, code: str) -> None:
    remove_module(vbproj, MODULE_NAME)
    comp = vbproj.VBComponents.Add(1)
    comp.Name = MODULE_NAME
    comp.CodeModule.AddFromString(code)
    line_count = comp.CodeModule.CountOfLines
    print(f"  模块 {MODULE_NAME} 已写入 {line_count} 行")


def shape_text(sh) -> str:
    try:
        if sh.TextFrame2.HasText:
            return str(sh.TextFrame2.TextRange.Text)
    except Exception:
        pass
    try:
        return str(sh.TextFrame.Characters().Text)
    except Exception:
        return ""


def qualified_macro(wb, macro: str) -> str:
    """带工作簿名的宏引用，避免中文文件名/多簿时找不到过程。"""
    name = str(wb.Name).replace("'", "''")
    return f"'{name}'!{macro}"


def _shape_on_column(sh, col_index: int) -> bool:
    try:
        return int(sh.TopLeftCell.Column) == col_index
    except Exception:
        return False


def relocate_merge_button_to_b(wb, ws) -> None:
    """旧版在 A 列的「合并业务表」移到 B1。"""
    to_delete = []
    has_on_b = False
    for i in range(1, ws.Shapes.Count + 1):
        sh = ws.Shapes(i)
        text = shape_text(sh).strip()
        if "合并" not in text:
            continue
        if _shape_on_column(sh, 2):
            has_on_b = True
        elif _shape_on_column(sh, 1):
            to_delete.append(sh.Name)
    for name in to_delete:
        try:
            ws.Shapes(name).Delete()
            print(f"  已移除 A 列旧按钮: {name}")
        except Exception:
            pass
    if not has_on_b:
        row, col, text, macro, shape_name = BTN_LOCAL_B
        ws.Rows(row).RowHeight = 26
        anchor = ws.Range(f"{col}{row}")
        pad = 3
        sh = ws.Shapes.AddShape(5, anchor.Left + pad, anchor.Top + pad, anchor.Width - pad * 2, anchor.Height - pad * 2)
        try:
            sh.Name = shape_name
        except Exception:
            pass
        sh.TextFrame2.TextRange.Text = text
        sh.TextFrame2.TextRange.Font.Size = 9
        sh.OnAction = qualified_macro(wb, macro)
        print(f"  新增 B 列按钮 [{text}] -> {macro}")


def ensure_side_buttons(wb, ws) -> None:
    """A 列：线上 API 操作按钮。"""
    existing = set()
    for i in range(1, ws.Shapes.Count + 1):
        existing.add(shape_text(ws.Shapes(i)).strip())
    for row, text, macro, name in BTN_SPECS_A:
        if any(text in t or t in text for t in existing):
            continue
        ws.Rows(row).RowHeight = 26
        anchor = ws.Range(f"A{row}")
        pad = 3
        sh = ws.Shapes.AddShape(5, anchor.Left + pad, anchor.Top + pad, anchor.Width - pad * 2, anchor.Height - pad * 2)
        try:
            sh.Name = name
        except Exception:
            pass
        sh.TextFrame2.TextRange.Text = text
        sh.TextFrame2.TextRange.Font.Size = 9
        sh.OnAction = qualified_macro(wb, macro)
        print(f"  新增 A 列按钮 [{text}] -> {macro}")


def bind_user_sheet_buttons(wb, ws) -> None:
    for i in range(1, ws.Shapes.Count + 1):
        sh = ws.Shapes(i)
        text = shape_text(sh).strip()
        for key, macro in BTN_MAP.items():
            if key in text:
                action = qualified_macro(wb, macro)
                sh.OnAction = action
                print(f"  绑定: {text!r} -> {action}")
                break


def clear_other_sheet_buttons(wb) -> None:
    for ws in wb.Worksheets:
        if str(ws.Name) == USER_SHEET:
            continue
        for i in range(ws.Shapes.Count, 0, -1):
            sh = ws.Shapes(i)
            txt = shape_text(sh)
            if any(k in txt for k in ("上传", "下载", "新增", "修改", "查询", "删除")):
                try:
                    sh.Delete()
                    print(f"  移除 [{ws.Name}] 按钮: {txt!r}")
                except Exception:
                    pass


def main() -> int:
    if not XLSM.exists():
        print(f"未找到 {XLSM}，请先运行 create_excel_app_client_template.py")
        return 1
    if not BAS.exists():
        print(f"未找到 {BAS}")
        return 1

    close_excel_completely()
    code = read_bas_code()

    xl = win32com.client.DispatchEx("Excel.Application")
    xl.Visible = False
    xl.DisplayAlerts = False
    try:
        wb = xl.Workbooks.Open(str(XLSM.resolve()))
        ws = wb.Worksheets(USER_SHEET)
        ensure_config(ws)
        relocate_merge_button_to_b(wb, ws)
        ensure_side_buttons(wb, ws)
        clear_other_sheet_buttons(wb)
        inject_module(wb.VBProject, code)
        bind_user_sheet_buttons(wb, ws)
        wb.Save()
        print(f"注入完成: {XLSM}")
        wb.Close(SaveChanges=True)
    finally:
        xl.Quit()
    return 0


if __name__ == "__main__":
    sys.exit(main())
