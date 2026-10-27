import openpyxl, sys
p = r"d:\new\pmcReport\budget\tools\export_check4.xlsx"
try:
    wb = openpyxl.load_workbook(p, data_only=False)
    print("OK sheets:", wb.sheetnames[:10])
    for name in wb.sheetnames:
        if "投产明细" in name and "填写" in name:
            ws = wb[name]
            print(f"=== {name} max_row={ws.max_row} max_col={ws.max_col} ===")
            # row3 headers O..U
            for c in range(15, 22):
                cell = ws.cell(row=3, column=c)
                print(f"  col{c}({cell.column_letter}): {cell.value}")
            # find PO row
            for r in range(4, 30):
                item = ws.cell(row=r, column=15).value
                if item and "Plan Output" in str(item):
                    print(f"PO row {r}:")
                    print(f"  B={ws.cell(row=r,column=2).value}")
                    print(f"  K={ws.cell(row=r,column=11).value}")
                    print(f"  M={ws.cell(row=r,column=13).value}")
                    print(f"  S={ws.cell(row=r,column=19).value}")
                    u = ws.cell(row=r, column=21)
                    print(f"  U={u.value}")
                    break
            break
except Exception as e:
    print("ERROR:", e)
    import traceback; traceback.print_exc()
