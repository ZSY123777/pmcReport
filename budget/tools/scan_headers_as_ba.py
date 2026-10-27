# -*- coding: utf-8 -*-
import re
import zipfile
from pathlib import Path

CELL_RE = re.compile(r'<c r="([A-Z]+)(\d+)"([^>]*)>(.*?)</c>', re.S)
VAL_RE = re.compile(r"<v>([^<]*)</v>")
IS_RE = re.compile(r"<t[^>]*>([^<]*)</t>")
SHEET_NAME_RE = re.compile(r'<sheet\b[^>]*name="([^"]*投产明细[^"]*填写[^"]*)"[^>]*r:id="([^"]+)"')
REL_RE = re.compile(r'<Relationship\b[^>]*Id="([^"]+)"[^>]*Target="([^"]+)"')
COLS = {n: i for i, n in enumerate("AS AT AU AV AW AX AY AZ BA BB BC".split(), start=45)}


def col_index(letters):
    n = 0
    for ch in letters:
        n = n * 26 + (ord(ch) - 64)
    return n


def col_name(n):
    s = ""
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s


src = next(
    p for p in Path(r"C:\Users\eva.zhan\Downloads").glob("*10.22*.xlsx")
    if "填0" in p.name and not p.name.startswith("~$") and "损坏" not in p.name
)
with zipfile.ZipFile(src) as z:
    wb = z.read("xl/workbook.xml").decode("utf-8", "ignore")
    rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8", "ignore")
    rid_to = {m.group(1): m.group(2) for m in REL_RE.finditer(rels)}
    m = SHEET_NAME_RE.search(wb)
    target = rid_to[m.group(2)]
    if not target.startswith("xl/"):
        target = "xl/worksheets/" + target.split("/")[-1]
    xml = z.read(target).decode("utf-8", "ignore")
    shared = [t.group(1) for t in re.finditer(r"<t[^>]*>([^<]*)</t>", z.read("xl/sharedStrings.xml").decode("utf-8", "ignore"))]

print("headers rows 1-3 cols AS-BC")
want = set(range(45, 56))
for m in CELL_RE.finditer(xml):
    letters, row, attrs, body = m.group(1), int(m.group(2)), m.group(3), m.group(4)
    if row > 3:
        break
    c = col_index(letters)
    if c not in want:
        continue
    v = VAL_RE.search(body)
    t = IS_RE.search(body)
    val = v.group(1) if v else (t.group(1) if t else None)
    if val and ("t=\"s\"" in attrs or "t='s'" in attrs):
        try:
            val = shared[int(val)]
        except Exception:
            pass
    print(f"  r{row} {letters}{row} = {val!r}")
