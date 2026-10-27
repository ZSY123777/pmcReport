# -*- coding: utf-8 -*-
"""Scan 500613-2 / 1000-XJY / Lab / 光学 week cells for 85 vs 212."""
import glob
import warnings
from pathlib import Path

warnings.filterwarnings("ignore")
import openpyxl

DOWNLOADS = Path(r"C:\Users\eva.zhan\Downloads")
TARGETS = ["Plan Input", "Real Input", "Plan Output"]


def files():
    out = []
    for p in DOWNLOADS.glob("*10.22*.xlsx"):
        name = p.name
        if "损坏" in name or "LPO" in name:
            continue
        out.append(p)
    return sorted(out, key=lambda x: x.stat().st_mtime, reverse=True)


def header_dates(ws):
    dates = {}
    for r in (1, 2, 3):
        for c in range(14, 80):
            v = ws.cell(r, c).value
            if v is None:
                continue
            s = str(v)
            if "2026" in s or "10/" in s or "10-" in s or hasattr(v, "year"):
                dates.setdefault(c, s.replace("\n", " ")[:40])
    return dates


def match_row(ws, r):
    vals = [ws.cell(r, c).value for c in range(1, 16)]
    text = ["" if v is None else str(v).strip() for v in vals]
    joined = "|".join(text)
    if "500613-2" not in joined:
        return None
    if "Lab" not in joined:
        return None
    if "光学" not in joined and "Optical" not in joined:
        return None
    item = next((t for t in TARGETS if t in joined), None)
    if item is None:
        return None
    batch = next((t for t in text if "1000" in t), "")
    name = next((t for t in text if "Sian" in t or "G-1" in t), "")
    return {"item": item, "batch": batch, "name": name, "front": text}


def scan(path, data_only):
    print("=" * 80)
    print(f"FILE {path.name} size={path.stat().st_size} data_only={data_only}")
    wb = openpyxl.load_workbook(path, data_only=data_only, read_only=True)
    ws = next(wb[n] for n in wb.sheetnames if "投产明细" in n and "填写" in n)
    dates = {} if data_only else header_dates(ws)
    hits = 0
    for r in range(4, min(ws.max_row + 1, 2500)):
        info = match_row(ws, r)
        if info is None:
            continue
        hits += 1
        print(f"\n-- row {r} item={info['item']} batch={info['batch']!r} name={info['name']!r}")
        print("   front:", info["front"][4:15])
        interesting = []
        for c in range(14, 70):
            cell = ws.cell(r, c)
            v = cell.value
            if v is None:
                continue
            is_f = (not data_only) and isinstance(v, str) and v.startswith("=")
            num = None
            if isinstance(v, (int, float)):
                num = v
            label = dates.get(c, "")
            show = False
            if num in (85, 85.0, 212, 212.0):
                show = True
            if is_f:
                show = True
            if "10/1" in str(label) or "2026-10-01" in str(label) or "2026/10/1" in str(label):
                show = True
            if "9/1" in str(label) or "2026-09-01" in str(label):
                show = True
            if show:
                interesting.append((c, label, v, getattr(cell, "data_type", "")))
        if not interesting:
            # fallback: first 8 nonempty weeks
            n = 0
            for c in range(14, 70):
                v = ws.cell(r, c).value
                if v is None:
                    continue
                interesting.append((c, dates.get(c, ""), v, ""))
                n += 1
                if n >= 8:
                    break
        for c, label, v, dt in interesting:
            print(f"   col{c} {label!r} type={dt} val={v!r}")
    print(f"hits={hits}")
    wb.close()


def main():
    found = files()
    print("files:")
    for p in found:
        print(" ", p.name, p.stat().st_size)
    if not found:
        return
    for p in found:
        scan(p, False)
        scan(p, True)


if __name__ == "__main__":
    main()
