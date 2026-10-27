# -*- coding: utf-8 -*-
import re
import zipfile
from pathlib import Path

DOWNLOADS = Path(r"C:\Users\eva.zhan\Downloads")
CELL_RE = re.compile(r'<c r="([A-Z]+)(\d+)"([^>]*)>(.*?)</c>', re.S)
VAL_RE = re.compile(r"<v>([^<]*)</v>")
F_RE = re.compile(r"<f\b[^>]*>(.*?)</f>|<f\b[^>]*/>", re.S)
IS_RE = re.compile(r"<t[^>]*>([^<]*)</t>")
SHEET_NAME_RE = re.compile(r'<sheet\b[^>]*name="([^"]*投产明细[^"]*填写[^"]*)"[^>]*r:id="([^"]+)"')
REL_RE = re.compile(r'<Relationship\b[^>]*Id="([^"]+)"[^>]*Target="([^"]+)"')


def col_index(letters):
    n = 0
    for ch in letters:
        n = n * 26 + (ord(ch) - 64)
    return n


def pick_files():
    out = []
    for p in DOWNLOADS.glob("*10.22*.xlsx"):
        if p.name.startswith("~$") or "损坏" in p.name or "LPO" in p.name:
            continue
        out.append(p)
    return sorted(out, key=lambda x: (0 if "填0" in x.name else 1, x.name))


def sheet_xml(z):
    wb = z.read("xl/workbook.xml").decode("utf-8", "ignore")
    rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8", "ignore")
    rid_to = {m.group(1): m.group(2) for m in REL_RE.finditer(rels)}
    m = SHEET_NAME_RE.search(wb)
    target = rid_to[m.group(2)]
    if not target.startswith("xl/"):
        target = "xl/worksheets/" + target.split("/")[-1]
    return z.read(target).decode("utf-8", "ignore")


def shared_strings(z):
    try:
        xml = z.read("xl/sharedStrings.xml").decode("utf-8", "ignore")
    except KeyError:
        return []
    return [m.group(1) for m in re.finditer(r"<t[^>]*>([^<]*)</t>", xml)]


def cell_val(body, attrs, shared):
    f = F_RE.search(body)
    v = VAL_RE.search(body)
    t = IS_RE.search(body)
    formula = None
    if f:
        formula = f.group(1) if f.lastindex else "SHARED"
    val = v.group(1) if v else (t.group(1) if t else None)
    if val and ("t=\"s\"" in attrs or "t='s'" in attrs):
        try:
            val = shared[int(val)]
        except Exception:
            pass
    return formula, val


def scan(path):
    print("=" * 80)
    print("FILE", path.name)
    with zipfile.ZipFile(path) as z:
        xml = sheet_xml(z)
        shared = shared_strings(z)
    dates = {}
    rows = {}
    for m in CELL_RE.finditer(xml):
        letters, row, attrs, body = m.group(1), int(m.group(2)), m.group(3), m.group(4)
        f, v = cell_val(body, attrs, shared)
        if row <= 3:
            if v:
                dates[col_index(letters)] = str(v).replace("\n", " ")[:32]
            continue
        rows.setdefault(row, []).append((letters, col_index(letters), f, v))

    for row, cells in rows.items():
        texts = [str(v) for _, _, _, v in cells if v]
        joined = "|".join(texts)
        if "500613-2" not in joined:
            continue
        if "1000-XJY" not in joined:
            continue
        if "Lab" not in joined:
            continue
        if "Sian G-1" not in joined and "Sian1" not in joined and "G-1" not in joined:
            continue
        item = next((t for t in ("Plan Input", "Real Input", "Plan Output") if t in joined), None)
        if not item:
            continue
        print(f"\nexcelRow={row} {item}")
        print("  meta:", [t for t in texts[:14]])
        for letters, c, f, v in cells:
            if c < 14 or c > 62:
                continue
            flag = "NUM" if not f else "FML"
            mark = ""
            if str(v) in ("85", "85.0", "212", "212.0", "211.5", "35", "35.0"):
                mark = " <==="
            print(f"  {letters}{row} {dates.get(c,''):16} {flag} v={v!r} f={(f or '')[:70]}{mark}")


if __name__ == "__main__":
    for p in pick_files():
        scan(p)
