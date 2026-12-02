import openpyxl
wb = openpyxl.load_workbook(r"d:\report\tmp-rollup.xlsm", read_only=False, data_only=False)
proj = wb["项目"]
for r in range(1, 20):
    vals = [proj.cell(r, c).value for c in range(1, 6)]
    if any(v is not None for v in vals):
        print(f"项目 R{r}", vals)
print("--- header hunt ---")
for r in range(1, 40):
    for c in range(1, 25):
        v = proj.cell(r, c).value
        if v == "部门" or v == "项目号" or v == "业务分类":
            print("header", r, c, v)
ws = wb["集团汇总"]
print("group A41", ws["A41"].value)
print("group D41", ws["D41"].value)
print("group H41", ws["H41"].value)
p = wb["1000"]
print("plant1000 A41", p["A41"].value, "D41", p["D41"].value, "T41", p["T41"].value)
print("plant1000 AI41", p["AI41"].value)
wb.close()
