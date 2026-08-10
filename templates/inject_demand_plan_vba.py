# -*- coding: utf-8 -*-
"""关闭 Excel 后，将 modDemandPlan.bas 注入 需求计划上传模板.xlsm，各 Sheet 按钮绑定通用宏。"""
from __future__ import annotations

import subprocess
import sys
import time
from pathlib import Path

import win32com.client

ROOT = Path(__file__).resolve().parent
XLSM = ROOT / "需求计划上传模板.xlsm"
BAS = ROOT / "vba" / "modDemandPlan.bas"
MODULE_NAME = "modDemandPlan"
XLSM_RESOLVED = str(XLSM.resolve())
SKIP_SHEETS = {"配置"}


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


def ensure_api_config_row(wb) -> None:
    ws = wb.Worksheets("配置")
    if str(ws.Range("A5").Value or "").strip() != "API地址":
        ws.Range("A5").Value = "API地址"
        ws.Range("B5").Value = "http://localhost:8081/poi-api"
        ws.Range("C5").Value = "poi-service 根路径（数据源=API 时用）"
    if str(ws.Range("A6").Value or "").strip() != "静默提示":
        ws.Range("A6").Value = "静默提示"
        ws.Range("B6").Value = "否"
        ws.Range("C6").Value = "填「是」时成功提示只写状态栏，不弹窗"
    db_rows = [
        ("A7", "数据源", "数据库", "填「数据库」直连 SQL；填「API」走 poi-service"),
        ("A8", "数据库服务器", "10.162.122.141,1433", "与 upload.xlsm 一致，建议带端口"),
        ("A9", "数据库名", "BudgetDB", "测试库（含 ExcelUploadTest）"),
        ("A10", "数据库用户", "SA", "登录名"),
        ("A11", "数据库密码", "Pmcpassword@1", "登录密码"),
    ]
    for a, label, default, hint in db_rows:
        row = int(a[1:])
        # 旧模板第 7~10 行 B 列可能是「说明」文字，必须整行覆盖，不能只改 A 列
        ws.Range(f"A{row}").Value = label
        ws.Range(f"B{row}").Value = default
        ws.Range(f"C{row}").Value = hint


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


def bind_all_sheet_buttons(wb) -> None:
    for ws in wb.Worksheets:
        name = str(ws.Name)
        if name in SKIP_SHEETS:
            continue
        for i in range(1, ws.Shapes.Count + 1):
            sh = ws.Shapes(i)
            nm = str(sh.Name)
            text = shape_text(sh)
            if "下载" in nm or "下载" in text:
                sh.OnAction = "SheetDownload_Click"
                print(f"  [{name}] 下载: {nm!r} -> SheetDownload_Click")
            elif "上传" in nm or "上传" in text:
                sh.OnAction = "SheetUpload_Click"
                print(f"  [{name}] 上传: {nm!r} -> SheetUpload_Click")


def main() -> int:
    if not XLSM.exists():
        print(f"找不到文件: {XLSM}", file=sys.stderr)
        return 1
    if not BAS.exists():
        print(f"找不到模块: {BAS}", file=sys.stderr)
        return 1

    print("1/4 关闭 Excel…")
    close_excel_completely()

    xl = None
    wb = None
    try:
        print("2/4 打开工作簿…")
        xl = win32com.client.DispatchEx("Excel.Application")
        xl.DisplayAlerts = False
        xl.Visible = False
        wb = xl.Workbooks.Open(XLSM_RESOLVED)

        print("3/4 注入宏并绑定各 Sheet 按钮…")
        ensure_api_config_row(wb)
        inject_module(wb.VBProject, read_bas_code())
        bind_all_sheet_buttons(wb)

        print("4/4 保存…")
        wb.Save()
        lines = wb.VBProject.VBComponents(MODULE_NAME).CodeModule.CountOfLines
        print(f"已注入 modDemandPlan（{lines} 行）: {XLSM}")
        return 0
    except Exception as e:
        print(f"注入失败: {e}", file=sys.stderr)
        return 2
    finally:
        if wb is not None:
            try:
                wb.Close(SaveChanges=False)
            except Exception:
                pass
        if xl is not None:
            try:
                xl.Quit()
            except Exception:
                pass
        close_excel_completely()


if __name__ == "__main__":
    raise SystemExit(main())
