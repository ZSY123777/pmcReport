# -*- coding: utf-8 -*-
import os, zipfile, re

xlsx = r'D:\report\desktop-agent\scripts\win\tmp_flux_extract\材料库存查询(新-PMC)_PMC).xlsx'
out = open(r'D:\report\desktop-agent\scripts\win\tmp_flux_inspect2.txt', 'w', encoding='utf-8')
def w(s=''):
    out.write(s + '\n')

z = zipfile.ZipFile(xlsx)
names = z.namelist()
w('ZIP ENTRIES (count=%d):' % len(names))
for n in names:
    info = z.getinfo(n)
    w('  %s  (%d bytes)' % (n, info.file_size))

# workbook.xml
wb = z.read('xl/workbook.xml').decode('utf-8', 'replace')
w('---- xl/workbook.xml (first 2000 chars) ----')
w(wb[:2000])

# shared strings: count + first few
if 'xl/sharedStrings.xml' in names:
    ss = z.read('xl/sharedStrings.xml').decode('utf-8', 'replace')
    w('---- sharedStrings.xml size=%d, first 1500 chars ----' % len(ss))
    w(ss[:1500])

# list worksheets
ws_files = [n for n in names if re.match(r'xl/worksheets/sheet\d+\.xml', n)]
w('WS FILES: ' + repr(ws_files))
for n in ws_files:
    data = z.read(n).decode('utf-8', 'replace')
    w('---- %s size=%d first 3000 chars ----' % (n, len(data)))
    w(data[:3000])

z.close()
out.close()
print('done')