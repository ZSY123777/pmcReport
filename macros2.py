# -*- coding: utf-8 -*-
import os, re
from oletools.olevba import VBA_Parser

root = r'D:\新'
files = [f for f in os.listdir(root) if f.lower().endswith(('.xlsm','.xls','.xlsb'))]
files.sort()

def parse_subs(code):
    subs = []
    for m in re.finditer(r'(?im)^\s*(?:public\s+|private\s+)?(?:sub|function)\s+([A-Za-z0-9_\u4e00-\u9fa5]+)\s*\(', code):
        subs.append(m.group(1))
    return subs

def leading_comments(code):
    # 收集开头连续注释块 + 各 Sub 前一行注释
    out = []
    for ln in code.splitlines():
        s = ln.strip()
        if s.startswith("'"):
            out.append(s[1:].strip())
        elif s == '':
            continue
        else:
            break
    return out

for fn in files:
    path = os.path.join(root, fn)
    try:
        vp = VBA_Parser(path)
    except Exception as e:
        print(f'\n### {fn}\n  ERR {e}'); continue
    print('\n' + '='*72)
    print(fn)
    if not vp.detect_vba_macros():
        print('  (无宏)'); vp.close(); continue
    for (filename, stream_path, vba_filename, vba_code) in vp.extract_macros():
        if vba_code.strip() == '': continue
        subs = parse_subs(vba_code)
        # 跳过 ThisWorkbook / Sheet 类（事件代码，通常空）
        if vba_filename.endswith('.cls') and not subs:
            continue
        if vba_filename == 'ThisWorkbook.cls' and len(vba_code) < 500:
            continue
        print(f'\n  [{vba_filename}]  {len(vba_code)} 字节, {len(subs)} 过程')
        cmt = leading_comments(vba_code)
        if cmt:
            print('  说明:', ' / '.join(cmt[:4])[:300])
        if subs:
            print('  过程:', ', '.join(subs[:25]))
    vp.close()
