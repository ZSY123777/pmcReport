# -*- coding: utf-8 -*-
import os, glob, sys
from oletools.olevba import VBA_Parser

root = r'D:\新'
files = [f for f in os.listdir(root) if f.lower().endswith(('.xlsm','.xls','.xlsb'))]
files.sort()

out = []
for fn in files:
    path = os.path.join(root, fn)
    try:
        vp = VBA_Parser(path)
        macros = []
        if vp.detect_vba_macros():
            for (filename, stream_path, vba_filename, vba_code) in vp.extract_macros():
                # 提取 Sub/Function 名
                lines = vba_code.splitlines()
                subs = []
                for ln in lines:
                    s = ln.strip()
                    low = s.lower()
                    if low.startswith('sub ') or low.startswith('public sub') or low.startswith('private sub') or low.startswith('function ') or low.startswith('public function') or low.startswith('private function'):
                        # 取名字
                        parts = s.replace('(',' ').split()
                        if len(parts) >= 2:
                            subs.append(parts[1].split('(')[0])
                # 注释里的中文描述（前几行 ' 注释）
                comments = []
                for ln in lines[:40]:
                    s = ln.strip()
                    if s.startswith("'") and len(s) > 2:
                        comments.append(s[1:].strip())
                macros.append((vba_filename, subs[:30], comments[:5], len(vba_code)))
        vp.close()
        out.append((fn, macros))
    except Exception as e:
        out.append((fn, f'ERR: {e}'))

for fn, macros in out:
    print('='*70)
    print(fn)
    if isinstance(macros, str):
        print(' ', macros)
        continue
    if not macros:
        print('  (无宏)')
        continue
    for vba_fn, subs, comments, code_len in macros:
        print(f'  [{vba_fn}]  代码 {code_len} 字节, {len(subs)} 个 Sub/Function')
        if comments:
            print('    注释:', ' / '.join(comments[:3]))
        if subs:
            print('    过程:', ', '.join(subs[:20]))
