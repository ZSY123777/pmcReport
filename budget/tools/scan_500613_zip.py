# -*- coding: utf-8 -*-
"""Fast OOXML scan: find 500613-2 row and print week cells with formula vs cached v."""
import glob
import re
import zipfile
from pathlib import Path

DOWNLOADS = Path(r"C:\Users\eva.zhan\Downloads")
SHEET_NAME_RE = re.compile(r'<sheet\b[^>]*name="([^"]*投产明细[^"]*填写[^"]*)"[^>]*r:id="([^"]+)"')
REL_RE = re.compile(r'<Relationship\b[^>]*Id="([^"]+)"[^>]*Target="([^"]+)"')
CELL_RE = re.compile(r'<c r="([A-Z]+)(\d+)"([^>]*)>(.*?)</c>', re.S)
VAL_RE = re.compile(r"<v>([^<]*)</v>")
F_RE = re.compile(r"<f\b[^>]*>(.*?)</f>|<f\b[^>]*/>", re.S)
IS_RE = re.compile(r"<t[^>]*>([^<]*)</t>")


def col_index(letters):
    n = 0
    for ch in letters:
        n = n * 26 + (ord(ch) - 64)
    return n


def files():
    out = []
    for p in DOWNLOADS.glob("*10.22*.xlsx"):
        if "损坏" in p.name or "LPO" in p.name:
            continue
        out.append(p)
    return sorted(out, key=lambda x: x.stat().st_mtime, reverse=True)


def sheet_xml(z):
    wb = z.read("xl/workbook.xml").decode("utf-8", "ignore")
    rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8", "ignore")
    rid_to = {m.group(1): m.group(2) for m in REL_RE.finditer(rels)}
    m = SHEET_NAME_RE.search(wb)
    if not m:
        raise SystemExit("no detail sheet")
    target = rid_to[m.group(2)].lstrip("/")
    if not target.startswith("xl/"):
        target = "xl/" + target.split("xl/")[-1] if "worksheets/" in target else "xl/worksheets/" + target.split("/")[-1]
    return z.read(target).decode("utf-8", "ignore")


def cell_text(body, attrs):
    f = F_RE.search(body)
    v = VAL_RE.search(body)
    t = IS_RE.search(body)
    formula = f.group(1) if f and f.lastindex else ("SHARED" if f else None)
    val = v.group(1) if v else (t.group(1) if t else None)
    return formula, val


def parse_shared(z):
    try:
        xml = z.read("xl/sharedStrings.xml").decode("utf-8", "ignore")
    except KeyError:
        return []
    return [m.group(1) for m in re.finditer(r"<t[^>]*>([^<]*)</t>", xml)]


def scan(path):
    print("=" * 80)
    print("FILE", path.name, path.stat().st_size)
    with zipfile.ZipFile(path) as z:
        xml = sheet_xml(z)
        shared = parse_shared(z)
    # header dates from rows 1-3
    dates = {}
    for m in CELL_RE.finditer(xml):
        letters, row, attrs, body = m.group(1), int(m.group(2)), m.group(3), m.group(4)
        if row > 3:
            break
        f, v = cell_text(body, attrs)
        if v and ("t=\"s\"" in attrs or "t='s'" in attrs):
            try:
                v = shared[int(v)]
            except Exception:
                pass
        if v and ("2026" in str(v) or "/" in str(v)):
            dates[col_index(letters)] = str(v)[:40]

    hits = 0
    current_row = None
    row_cells = []
    front = {}

    def flush(row_no, cells):
        nonlocal hits
        texts = []
        for letters, attrs, body in cells:
            f, v = cell_text(body, attrs)
            if v and ("t=\"s\"" in attrs or "t='s'" in attrs):
                try:
                    v = shared[int(v)]
                except Exception:
                    pass
            if v:
                texts.append(str(v))
        joined = "|".join(texts)
        if "500613-2" not in joined or "Lab" not in joined:
            return
        if "光学" not in joined and "Optical" not in joined:
            return
        item = next((t for t in ("Plan Input", "Real Input", "Plan Output") if t in joined), None)
        if not item:
            return
        hits += 1
        batch = next((t for t in texts if "1000" in t), "")
        print(f"\n-- excelRow={row_no} item={item} batch={batch}")
        print("   keys:", [t for t in texts[:16] if t])
        for letters, attrs, body in cells:
            c = col_index(letters)
            if c < 14:
                continue
            f, v = cell_text(body, attrs)
            label = dates.get(c, "")
            interesting = False
            if v in ("85", "85.0", "212", "212.0", "35", "35.0"):
                interesting = True
            if f:
                interesting = True
            if any(x in label for x in ("10/1", "10-01", "2026/10/1", "9/1", "09-01", "2026/9/1")):
                interesting = True
            if interesting:
                print(f"   {letters}{row_no} col={c} date={label!r} formula={bool(f)} v={v!r} f={(f or '')[:80]}")

    for m in CELL_RE.finditer(xml):
        letters, row, attrs, body = m.group(1), int(m.group(2)), m.group(3), m.group(4)
        if row < 4:
            continue
        if current_row is None:
            current_row = row
        if row != current_row:
            flush(current_row, row_cells)
            current_row = row
            row_cells = []
        row_cells.append((letters, attrs, body))
    if current_row is not None:
        flush(current_row, row_cells)
    print("hits=", hits)


if __name__ == "__main__":
    for p in files():
        scan(p)
