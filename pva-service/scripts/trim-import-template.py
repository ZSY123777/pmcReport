# -*- coding: utf-8 -*-
"""从「生成瓶颈并导出 / RD需求汇总导出」剪裁为上传模板：保留样式，每 Sheet 表头 + 5 行数据。
瓶颈：只保留 9 张源表（含 RD总需求示例），去掉需求汇总/瓶颈汇总及全部分机种 Sheet、Sheet1。
"""
from __future__ import print_function

import os
import re
import shutil
import sys
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

try:
    import openpyxl
except ImportError:
    print("pip install openpyxl", file=sys.stderr)
    sys.exit(1)

# header_row -> keep through header_row + 5 data rows
HEADER_ROWS = {
    "大替代组": 1,
    "投产计划": 4,
    "BOM清单": 4,
    "物料主数据": 1,
    "RD总需求": 2,
    "库存数据": 1,
    "库存禁用": 1,
    "到料计划": 1,
    "库位归属": 1,
    "需求汇总": 2,
    "需求汇总-上传": 2,
    "RD需求汇总": 2,
    "瓶颈汇总": 2,
}

# 瓶颈上传只认这 9 张源表（与 BnSheetNames.rawSheets 一致）
BN_SOURCE_SHEETS = {
    "大替代组",
    "投产计划",
    "BOM清单",
    "物料主数据",
    "RD总需求",
    "库存数据",
    "库存禁用",
    "到料计划",
    "库位归属",
}
RAW_AND_OUT = set(HEADER_ROWS.keys()) | {"Sheet1"}
BN_DROP_ALWAYS = {"需求汇总", "瓶颈汇总", "需求汇总-上传", "RD需求汇总", "Sheet1"}

KEEP_DATA_ROWS = 5


NS_MAIN = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
RID = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"
REL_WORKSHEET = (
    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet"
)


def prune_bn_sheets_zip(src, out):
    """只删 workbook 级 sheet 条目与对应 part，不重写 worksheet（避免 openpyxl 存盘损坏 xlsx）。"""
    src = Path(src)
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = out.with_suffix(".building.xlsx")
    if tmp.exists():
        tmp.unlink()

    with zipfile.ZipFile(src, "r") as zin:
        wb_bytes = zin.read("xl/workbook.xml")
        rels_bytes = zin.read("xl/_rels/workbook.xml.rels")
        wb_root = ET.fromstring(wb_bytes)
        rels_root = ET.fromstring(rels_bytes)

        drop_rids = set()
        sheets_el = wb_root.find(NS_MAIN + "sheets")
        if sheets_el is None:
            raise SystemExit("invalid workbook.xml: no sheets")
        kept = []
        for sheet_el in list(sheets_el):
            name = sheet_el.get("name")
            rid = sheet_el.get(RID)
            if name in BN_SOURCE_SHEETS:
                kept.append((name, sheet_el))
            else:
                print("drop sheet", name)
                drop_rids.add(rid)
                sheets_el.remove(sheet_el)

        drop_part_paths = set()
        for rel in list(rels_root):
            if rel.get("Type") != REL_WORKSHEET:
                continue
            rid = rel.get("Id")
            if rid in drop_rids:
                target = rel.get("Target", "")
                part = "xl/" + target.lstrip("/")
                drop_part_paths.add(part.replace("\\", "/"))
                rels_root.remove(rel)

        missing = [n for n in sorted(BN_SOURCE_SHEETS) if n not in {x[0] for x in kept}]
        if missing:
            print("WARN missing source sheets:", missing)

        new_wb = ET.tostring(wb_root, encoding="utf-8", xml_declaration=True)
        new_rels = ET.tostring(rels_root, encoding="utf-8", xml_declaration=True)

        with zipfile.ZipFile(tmp, "w") as zout:
            for info in zin.infolist():
                name = info.filename.replace("\\", "/")
                if name in drop_part_paths:
                    continue
                if name == "xl/workbook.xml":
                    zout.writestr(info, new_wb)
                    continue
                if name == "xl/_rels/workbook.xml.rels":
                    zout.writestr(info, new_rels)
                    continue
                zout.writestr(info, zin.read(info.filename))

    if out.exists():
        out.unlink()
    os.replace(str(tmp), str(out))
    print("wrote", out, "size", out.stat().st_size)


def keep_until(sheet_name, model_header_guess=6):
    if sheet_name in HEADER_ROWS:
        return HEADER_ROWS[sheet_name] + KEEP_DATA_ROWS
    # 分机种：表头区约前若干行 + 5 行数据
    return model_header_guess + KEEP_DATA_ROWS


def trim_workbook(src, out, mode):
    src = Path(src)
    out = Path(out)
    out.parent.mkdir(parents=True, exist_ok=True)
    print("loading", src, "size", src.stat().st_size)
    if mode == "bn":
        prune_bn_sheets_zip(src, out)
        return

    tmp = out.with_suffix(".building.xlsx")
    shutil.copy2(src, tmp)
    wb = openpyxl.load_workbook(tmp)

    if mode == "rd":
        # 只留 RD需求汇总 / 需求汇总
        prefer = None
        for cand in ("RD需求汇总", "需求汇总"):
            if cand in wb.sheetnames:
                prefer = cand
                break
        if prefer is None:
            prefer = wb.sheetnames[0]
        for name in list(wb.sheetnames):
            if name != prefer:
                print("drop sheet", name)
                del wb[name]
        if prefer != "RD需求汇总" and prefer in wb.sheetnames:
            wb[prefer].title = "RD需求汇总"
            prefer = "RD需求汇总"
            print("rename -> RD需求汇总")
        ws = wb[prefer]
        until = keep_until("RD需求汇总")
        max_r = ws.max_row or 0
        # max_row 对导出文件可能不准：按非空行估
        last_used = 0
        for r in range(1, min(max_r, 5000) + 1):
            row = ws[r]
            if any(c.value is not None and str(c.value).strip() != "" for c in row[:80]):
                last_used = r
        scan = max(last_used, until)
        if max_r > until:
            ws.delete_rows(until + 1, max_r - until)
            print("trim", prefer, max_r, "->", until, "(last_used~%s)" % last_used)
        else:
            print("keep", prefer, "rows", max_r, "last_used", last_used)
    else:
        raise SystemExit("mode must be bn|rd")

    wb.save(tmp)
    wb.close()
    if out.exists():
        out.unlink()
    os.replace(str(tmp), str(out))
    print("wrote", out, "size", out.stat().st_size)


def find_latest(downloads, predicate):
    cands = [p for p in Path(downloads).glob("*.xlsx") if predicate(p)]
    if not cands:
        return None
    cands.sort(key=lambda p: p.stat().st_mtime, reverse=True)
    return cands[0]


def main():
    downloads = Path.home() / "Downloads"
    root = Path(__file__).resolve().parents[1]
    res = root / "src" / "main" / "resources" / "bottleneck"

    if len(sys.argv) >= 3:
        mode = sys.argv[1]
        src = sys.argv[2]
        out = Path(sys.argv[3]) if len(sys.argv) >= 4 else res / (
            "bn-import-template.xlsx" if mode == "bn" else "rd-demand-import-template.xlsx"
        )
        trim_workbook(src, out, mode)
        return

    bn_src = find_latest(
        downloads,
        lambda p: "20261105134456" in p.name
        or (p.stat().st_size > 10_000_000 and re.search(r"瓶颈汇总\d{14}", p.name)),
    )
    if bn_src is None:
        bn_src = find_latest(
            downloads,
            lambda p: "瓶颈汇总" in p.name and p.stat().st_size > 5_000_000,
        )
    if bn_src is None:
        print("no bn export found in Downloads", file=sys.stderr)
        sys.exit(1)
    trim_workbook(bn_src, res / "bn-import-template.xlsx", "bn")

    rd_src = find_latest(
        downloads,
        lambda p: "RD需求汇总导出" in p.name and not p.name.startswith("~$"),
    )
    if rd_src is None:
        print("WARN: no RD export; skip rd template", file=sys.stderr)
    else:
        trim_workbook(rd_src, res / "rd-demand-import-template.xlsx", "rd")


if __name__ == "__main__":
    main()
