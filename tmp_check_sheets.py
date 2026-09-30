import zipfile, re
z = zipfile.ZipFile('d:/new/pmcReport/tmp_export_diff.xlsx')
wb = z.read('xl/workbook.xml').decode('utf-8')
sheets = re.findall(r'<sheet name="([^"]+)"', wb)
print('All sheets:', sheets)
for name in z.namelist():
    if name.startswith('xl/worksheets/sheet') and name.endswith('.xml'):
        content = z.read(name).decode('utf-8', errors='replace')
        rows = len(re.findall(r'<row ', content))
        if rows > 0:
            has_diff = '净差异' in content or '变动' in content
            print(f'{name}: {rows} rows, diff={has_diff}')
z.close()
