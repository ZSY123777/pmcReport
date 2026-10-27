# -*- coding: utf-8 -*-
"""诊断:看未匹配的 API 行和 Excel 行的 key 分布"""
import json, re, warnings
from pathlib import Path
warnings.filterwarnings("ignore")
import openpyxl

XLSX = Path(r"C:\Users\eva.zhan\Downloads\2026投产需求计划10.22.xlsx")
API = json.load(open(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_detail_202610W4.json", encoding="utf-8"))["data"]

wb = openpyxl.load_workbook(XLSX, data_only=False)
ws = None
for n in wb.sheetnames:
    if "投产明细" in n and "填写" in n:
        ws = wb[n]; break

def find_col(names, fb):
    for n in names:
        for c in range(1, ws.max_column+1):
            v = ws.cell(3, c).value
            if v is not None and str(v).strip() == n:
                return c
    return fb

c_code = find_col(["项目代码"], 7)
c_batch = find_col(["厂区","批量"], 8)
c_line = find_col(["线别"], 9)
c_stage = find_col(["制程"], 10)
c_sub = find_col(["制程周期","制程细分"], 11)
c_item = find_col(["Item"], 13)

def rkey(r):
    return tuple(str(ws.cell(r,x).value or "").strip() for x in (c_code,c_batch,c_line,c_stage,c_sub,c_item))

excel_keys = {}
for r in range(4, ws.max_row+1):
    k = rkey(r)
    if all(x=="" for x in k): continue
    excel_keys.setdefault(k, []).append(r)

api_keys = {}
for ar in API["rows"]:
    k = tuple(str(ar.get(x) or "").strip() for x in ("ProjectCode","BatchQty","LineType","ProcessStage","ProcessSub","Item"))
    api_keys.setdefault(k, []).append(ar)

# 统计 Item 分布
from collections import Counter
api_items = Counter(str(ar.get("Item") or "") for ar in API["rows"])
ex_items = Counter(str(ws.cell(r,c_item).value or "") for r in range(4, ws.max_row+1) if str(ws.cell(r,c_item).value or "").strip())
print("API Item 分布:", dict(api_items))
print("Excel Item 分布:", dict(ex_items))

# 看 API 里前几个未匹配的
print("\n未匹配 API 行示例(前 10):")
cnt=0
for k, ars in api_keys.items():
    if k not in excel_keys:
        for ar in ars[:1]:
            print(f"  API key={k}")
            cnt+=1
        if cnt>=10: break

# 看 Excel 里前几个未匹配的
print("\n未匹配 Excel 行示例(前 10):")
cnt=0
for k, rs in excel_keys.items():
    if k not in api_keys:
        print(f"  Excel key={k} rows={rs[:2]}")
        cnt+=1
        if cnt>=10: break

print(f"\nAPI keys: {len(api_keys)}, Excel keys: {len(excel_keys)}, 交集: {len(set(api_keys)&set(excel_keys))}")
