# -*- coding: utf-8 -*-
"""Verify summary sheet: no duplicate B merges; buyer filter would keep full blocks."""
import sys
from collections import Counter, defaultdict
from openpyxl import load_workbook

PATH = sys.argv[1] if len(sys.argv) > 1 else r"d:\new\pmcReport\pva-service\target\bn-buyer-check.xlsx"
SHEET = sys.argv[2] if len(sys.argv) > 2 else "瓶颈汇总"
BUYER_COL = 2
PN_COL = 4
TYPE_COL = 19  # 分配前/总需求等


def merge_key(m):
    return (m.min_row, m.max_row, m.min_col, m.max_col)


def main():
    wb = load_workbook(PATH, read_only=False, data_only=True)
    if SHEET not in wb.sheetnames:
        print("missing sheet", SHEET, "have", wb.sheetnames[:5])
        sys.exit(1)
    ws = wb[SHEET]
    merges = list(ws.merged_cells.ranges)
    keys = [merge_key(m) for m in merges]
    dup = [k for k, n in Counter(keys).items() if n > 1]
    if dup:
        print("FAIL duplicate merge keys:", dup[:10])
        sys.exit(1)

    b_merges = [m for m in merges if m.min_col == BUYER_COL and m.max_col == BUYER_COL]
    print("sheet", SHEET, "rows", ws.max_row, "B vertical merges", len(b_merges))

    # Walk blocks by first row with PN on identity row (col D) and type 分配前 on col S
    blocks = []
    r = 8
    while r <= ws.max_row:
        pn = ws.cell(r, PN_COL).value
        typ = ws.cell(r, TYPE_COL).value
        if pn and str(pn).strip() and typ in (None, "分配前", "总需求"):
            buyer = ws.cell(r, BUYER_COL).value
            end = r
            for dr in range(r + 1, min(r + 200, ws.max_row + 1)):
                end = dr
                nxt_pn = ws.cell(dr, PN_COL).value
                nxt_typ = ws.cell(dr, TYPE_COL).value
                if nxt_pn and str(nxt_pn).strip() != str(pn).strip():
                    if nxt_typ in ("分配前", "总需求", None):
                        end = dr - 1
                        break
                if dr - r > 150:
                    break
            blocks.append((r, end, str(pn).strip(), buyer))
            r = end + 1
        else:
            r += 1

    print("blocks found", len(blocks))
    bad_merge = 0
    bad_buyer = 0
    for first, last, pn, buyer in blocks[:200]:
        if not buyer:
            continue
        has_b_merge = any(
            m.min_row == first and m.max_row == last and m.min_col == BUYER_COL
            for m in b_merges
        )
        if last > first and not has_b_merge:
            bad_merge += 1
            if bad_merge <= 5:
                print("WARN no B merge", pn, first, last)
        miss = []
        for dr in range(first, last + 1):
            b = ws.cell(dr, BUYER_COL).value
            if b is None or str(b).strip() == "":
                if ws.cell(dr, 14).value or ws.cell(dr, TYPE_COL).value:
                    miss.append(dr)
            elif str(b).strip() != str(buyer).strip():
                miss.append(dr)
        if miss:
            bad_buyer += 1
            if bad_buyer <= 5:
                print("FAIL buyer rows", pn, first, last, "miss", miss[:8])

    # Simulate filter: buyer 张奇 (or first buyer with large block)
    buyers = defaultdict(list)
    for first, last, pn, buyer in blocks:
        if buyer:
            buyers[str(buyer).strip()].append((first, last, pn))
    target = sys.argv[3] if len(sys.argv) > 3 else None
    if not target:
        for b, bl in sorted(buyers.items(), key=lambda x: -max(x[1][0][1] - x[1][0][0] for x in [x])):
            if len(bl) >= 1 and bl[0][1] - bl[0][0] > 20:
                target = b
                break
    if target and target in buyers:
        bl = buyers[target]
        print("filter buyer", target, "blocks", len(bl))
        for first, last, pn in bl[:3]:
            visible = 0
            for dr in range(first, last + 1):
                b = ws.cell(dr, BUYER_COL).value
                if b and str(b).strip() == target:
                    visible += 1
            print(" ", pn, "rows", first, "-", last, "would_show", visible, "of", last - first + 1)
    elif target:
        print("buyer not found", target)

    print("bad_b_merge", bad_merge, "bad_buyer_blocks", bad_buyer)
    if bad_buyer:
        sys.exit(2)
    print("OK")


if __name__ == "__main__":
    main()
