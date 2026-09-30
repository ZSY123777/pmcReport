import openpyxl

path = r'C:\Users\eva.zhan\Desktop\2026投产需求计划 9.17.xlsx'
wb = openpyxl.load_workbook(path, data_only=True)
ws = None
for sn in wb.sheetnames:
    if 'Beta' in sn and 'Ramp' in sn:
        ws = wb[sn]
        break

# 检查隐藏行 2-10 的内容
print('=== Hidden rows content ===')
for r in [2, 3, 4, 5, 26, 27, 28, 29, 30]:
    row_vals = []
    for c in range(5, 15):  # E-N
        cell = ws.cell(r, c)
        v = cell.value
        row_vals.append(str(v)[:10] if v else 'None')
    print(f'row {r} (hidden={ws.row_dimensions[r].hidden}): {row_vals}')

# 检查合并区域
print('\n=== Merged ranges (first 10) ===')
for mr in list(ws.merged_cells.ranges)[:10]:
    print(f'  {mr}')

# 检查隐藏行是否在合并区内
print('\n=== Hidden rows in merge? ===')
merged_ranges = list(ws.merged_cells.ranges)
for r in [2, 3, 26, 27, 28]:
    in_merge = False
    for mr in merged_ranges:
        if mr.min_row <= r <= mr.max_row and mr.min_col <= 5 <= mr.max_col:
            in_merge = True
            print(f'row {r} col E in merge {mr}')
            break
    if not in_merge:
        print(f'row {r} col E NOT in any merge')

wb.close()
