import zipfile, re, sys

path = r'C:\Users\eva.zhan\Desktop\2026投产需求计划 9.17.xlsx'
z = zipfile.ZipFile(path)
wb = z.read('xl/workbook.xml').decode('utf-8')
sheets = re.findall(r'<sheet name="([^"]+)"', wb)
print('Sheets:', sheets)

for name in z.namelist():
    if name.startswith('xl/worksheets/sheet') and name.endswith('.xml'):
        content = z.read(name).decode('utf-8', errors='replace')
        hidden = re.findall(r'<row r="(\d+)"[^>]*hidden="1"', content)
        has_filter = '<autoFilter' in content
        rows = len(re.findall(r'<row ', content))
        if rows > 50 or has_filter or hidden:
            print(f'{name}: rows={rows}, autoFilter={has_filter}, hidden={len(hidden)} rows')
            if hidden:
                print(f'  hidden: {hidden[:30]}')
z.close()
