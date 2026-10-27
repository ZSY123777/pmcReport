# -*- coding: utf-8 -*-
"""Excel COM: 仅 Plan Output 226 空格填 0,另存 _填0.xlsx"""
import json
import sys
from pathlib import Path

CELLS = Path(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_fill_cells_po.json")
DOWN = Path(r"C:\Users\eva.zhan\Downloads")

def pick_src():
    for p in DOWN.glob("*10.22*.xlsx"):
        if "_填0" in p.name or "_填0" in p.stem:
            continue
        if p.name.endswith("_填0.xlsx"):
            continue
        if "_填0" in p.name:
            continue
        # skip already fixed copy
        if "填0" in p.name:
            continue
        return p
    for p in DOWN.glob("*.xlsx"):
        if "10.22" in p.name and "填0" not in p.name:
            return p
    raise FileNotFoundError("未找到 2026投产需求计划10.22.xlsx")

def main():
    cells = json.load(open(CELLS, encoding="utf-8"))
    src = pick_src()
    dst = DOWN / "pp_1022_plan_output_zero.xlsx"
    print(f"源: {src}")
    print(f"目标: {dst}")
    print(f"清单格数: {len(cells)}")

    try:
        import win32com.client as win32
    except ImportError:
        print("pip install pywin32")
        return 1

    excel = win32.Dispatch("Excel.Application")
    try:
        excel.DisplayAlerts = False
    except AttributeError:
        pass
    cnt = 0
    try:
        wb = excel.Workbooks.Open(str(src.resolve()))
        ws = None
        for i in range(1, wb.Sheets.Count + 1):
            name = wb.Sheets(i).Name
            if "投产明细" in name and "填写" in name:
                ws = wb.Sheets(i)
                break
        if ws is None:
            raise RuntimeError("未找到投产明细（填写）sheet")
        print(f"sheet: {ws.Name}")

        skipped = 0
        for r, c in cells:
            try:
                cell = ws.Cells(int(r), int(c))
                v = cell.Value
                if v is None or (isinstance(v, str) and v.strip() == ""):
                    cell.Value = 0
                    cnt += 1
                else:
                    skipped += 1
            except Exception as e:
                print(f"  skip r{r}c{c}: {e}")

        print(f"实际填入 0: {cnt}, 跳过: {skipped}")
        if dst.is_file():
            dst.unlink()
        wb.SaveAs(Filename=str(dst.resolve()), FileFormat=51)
        wb.Close(SaveChanges=False)
        print(f"完成: {dst}")
    finally:
        excel.Quit()
    return 0

if __name__ == "__main__":
    sys.exit(main())
