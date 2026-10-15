# -*- coding: utf-8 -*-
import os, zipfile, shutil
import openpyxl

staging = r'D:\report\desktop-agent\data\staging'
zipname = 'WMS-FLUX-MATERIAL-STOCK-mv93aqbdynus_材料库存查询(新-PMC)_PMC).zip'
zpath = os.path.join(staging, zipname)
tmpdir = r'D:\report\desktop-agent\scripts\win\tmp_flux_extract'
os.makedirs(tmpdir, exist_ok=True)

out = open(r'D:\report\desktop-agent\scripts\win\tmp_flux_inspect.txt', 'w', encoding='utf-8')
def w(s=''):
    out.write(s + '\n')

w('ZIP: ' + zipname)
with zipfile.ZipFile(zpath) as z:
    names = z.namelist()
    w('entries: ' + repr(names))
    for n in names:
        z.extract(n, tmpdir)
    xlsx_path = os.path.join(tmpdir, names[0])
    w('extracted xlsx size = %d' % os.path.getsize(xlsx_path))
    wb = openpyxl.load_workbook(xlsx_path, read_only=True, data_only=True)
    w('SHEETS: ' + repr(wb.sheetnames))
    for sn in wb.sheetnames:
        ws = wb[sn]
        w('  sheet %r dims = %s rows x %s cols' % (sn, ws.max_row, ws.max_column))
    # first sheet: header + sample
    for si, sn in enumerate(wb.sheetnames):
        ws = wb[sn]
        w('---- sheet[%d] %r first 6 rows ----' % (si, sn))
        rows = ws.iter_rows(values_only=True)
        for i, row in enumerate(rows):
            if i >= 6:
                break
            cells = [(str(c)[:40] if c is not None else None) for c in row]
            w('ROW %d %s' % (i, cells))
    wb.close()
w('DONE')
out.close()
print('done')