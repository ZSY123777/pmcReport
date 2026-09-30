import zipfile, re

path = r'C:\Users\eva.zhan\Desktop\2026投产需求计划 9.17.xlsx'
z = zipfile.ZipFile(path)
# sheet6 = Beta~Ramp (from earlier check)
content = z.read('xl/worksheets/sheet6.xml').decode('utf-8', errors='replace')

# 找合并区
merges = re.findall(r'<mergeCell ref="([^"]+)"', content)
print(f'Total merges: {len(merges)}')
for m in merges[:15]:
    print(f'  {m}')

# 找隐藏行
hidden = re.findall(r'<row r="(\d+)"[^>]*hidden="1"', content)
print(f'\nHidden rows: {len(hidden)}')
print(f'First 30: {hidden[:30]}')

# 检查隐藏行 2 是否在合并区内
# 合并区如 "E2:E5" 表示 E 列 2-5 行合并
print('\n=== Check if hidden row 2 col E is in a merge ===')
for m in merges:
    if ':' in m:
        start, end = m.split(':')
        import re as re2
        sr, sc = re2.match(r'([A-Z]+)(\d+)', start).groups()
        er, ec = re2.match(r'([A-Z]+)(\d+)', end).groups()
        if int(sr) <= 2 <= int(er) and sc == 'E':
            print(f'  row 2 col E in merge: {m}')
            break

z.close()
