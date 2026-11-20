#!/usr/bin/env python3
import re
import sys
import zipfile
from pathlib import Path

path = Path(sys.argv[1] if len(sys.argv) > 1 else
             Path(__file__).resolve().parents[1] / 'src/main/resources/excel/PP_ProdDemandPlan_template.bin')

with zipfile.ZipFile(path) as z:
    wb = z.read('xl/workbook.xml').decode('utf-8', errors='replace')
    rels = z.read('xl/_rels/workbook.xml.rels').decode('utf-8')
    rid_to = dict(re.findall(r'Id="([^"]+)"[^>]*Target="([^"]+)"', rels))
    for m in re.finditer(r'<sheet[^>]*name="([^"]+)"[^>]*r:id="([^"]+)"', wb):
        name, rid = m.group(1), m.group(2)
        if '投产' not in name and '良率' not in name:
            continue
        target = rid_to.get(rid, '').lstrip('/')
        if target.startswith('worksheets/'):
            target = 'xl/' + target
        elif not target.startswith('xl/'):
            target = 'xl/worksheets/' + target.split('/')[-1]
        xml = z.read(target).decode('utf-8', errors='replace')
        item_rows = []
        for rm in re.finditer(r'<row\b[^>]*\br="(\d+)"[^>]*>(.*?)</row>', xml, re.S):
            if 'Item' in rm.group(2):
                item_rows.append(int(rm.group(1)))
        rows = [int(x) for x in re.findall(r'<row\b[^>]*\br="(\d+)"', xml)]
        print(f"{name}: rows {min(rows) if rows else '?'}-{max(rows) if rows else '?'} Item@ {item_rows[:8]}")