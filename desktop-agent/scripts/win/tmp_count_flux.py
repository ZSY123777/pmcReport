# -*- coding: utf-8 -*-
import zipfile, io, xml.etree.ElementTree as ET

xlsx = r'D:\report\desktop-agent\scripts\win\tmp_flux_extract\材料库存查询(新-PMC)_PMC).xlsx'
z = zipfile.ZipFile(xlsx)
out = open(r'D:\report\desktop-agent\scripts\win\tmp_flux_inspect3.txt', 'w', encoding='utf-8')
def w(s=''):
    out.write(s + '\n')

NS = '{http://schemas.openxmlformats.org/spreadsheetml/2006/main}'

f = z.open('xl/worksheets/sheet1.xml')
context = ET.iterparse(f, events=('end',))
total_rows = 0
for ev, el in context:
    if el.tag == NS + 'row':
        total_rows += 1
        if total_rows <= 3:
            cells = []
            for c in el.findall(NS + 'c'):
                ref = c.get('r')
                t = c.get('t')
                val = None
                isel = c.find(NS + 'is')
                if isel is not None:
                    tel = isel.find(NS + 't')
                    val = tel.text if tel is not None else None
                else:
                    v = c.find(NS + 'v')
                    val = v.text if v is not None else None
                cells.append((ref, val))
            w('ROW %d %s' % (total_rows, cells))
        # free memory
        el.clear()
        if total_rows % 500000 == 0:
            w('... counted %d rows' % total_rows)
f.close()
w('TOTAL ROWS = %d' % total_rows)
out.close()
print('done')