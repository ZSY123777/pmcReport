# -*- coding: utf-8 -*-
"""复制原 xlsx 后只改 sheet XML 中 226 个空格为 0,不经过 openpyxl 整本保存"""
import json
import re
import shutil
import zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}
ET.register_namespace("", NS["m"].split("/")[-2] + "//" + "schemas.openxmlformats.org/spreadsheetml/2006/main")

CELLS = Path(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_fill_cells_po.json")
DOWN = Path(r"C:\Users\eva.zhan\Downloads")


def col_letter(n):
    s = ""
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s


def cell_ref(row, col):
    return f"{col_letter(col)}{row}"


def pick_src():
    for p in sorted(DOWN.glob("*.xlsx"), key=lambda x: -x.stat().st_mtime):
        if "10.22" not in p.name:
            continue
        if "填0" in p.name:
            continue
        return p
    raise FileNotFoundError("未找到 10.22 原文件")


def find_detail_sheet_path(zf):
    wb = ET.fromstring(zf.read("xl/workbook.xml"))
    rels = ET.fromstring(zf.read("xl/_rels/workbook.xml.rels"))
    rid_to_target = {}
    for rel in rels:
        if rel.tag.endswith("Relationship"):
            rid_to_target[rel.get("Id")] = rel.get("Target")
    sheets = wb.find(".//{http://schemas.openxmlformats.org/spreadsheetml/2006/main}sheets")
    for sh in sheets:
        name = sh.get("name") or ""
        if "投产明细" in name and "填写" in name:
            rid = sh.get("{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id")
            target = rid_to_target.get(rid, "")
            if target.startswith("/"):
                target = target[1:]
            if not target.startswith("xl/"):
                target = "xl/" + target.lstrip("/")
            return target
    raise RuntimeError("未找到投产明细 sheet")


def set_cell_zero(root, ref):
    m_ns = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
    sheet_data = root.find(f"{m_ns}sheetData")
    if sheet_data is None:
        raise RuntimeError("sheetData missing")
    m = re.match(r"^([A-Z]+)(\d+)$", ref)
    if not m:
        raise ValueError(ref)
    row_num = int(m.group(2))
    row_el = None
    for row in sheet_data.findall(f"{m_ns}row"):
        if row.get("r") == str(row_num):
            row_el = row
            break
    if row_el is None:
        row_el = ET.SubElement(sheet_data, f"{m_ns}row", {"r": str(row_num)})
    for c in list(row_el.findall(f"{m_ns}c")):
        if c.get("r") == ref:
            row_el.remove(c)
    c_el = ET.SubElement(row_el, f"{m_ns}c", {"r": ref, "t": "n"})
    v_el = ET.SubElement(c_el, f"{m_ns}v")
    v_el.text = "0"


def main():
    cells = json.load(open(CELLS, encoding="utf-8"))
    src = pick_src()
    dst = src.with_name(src.stem + "_填0.xlsx")
    print(f"源: {src.name}")
    print(f"目标: {dst.name}")
    print(f"格数: {len(cells)}")

    shutil.copy2(src, dst)

    with zipfile.ZipFile(dst, "r") as zin:
        names = zin.namelist()
        sheet_path = find_detail_sheet_path(zin)
        sheet_xml = zin.read(sheet_path)

    root = ET.fromstring(sheet_xml)
    refs = [cell_ref(r, c) for r, c in cells]
    for ref in refs:
        set_cell_zero(root, ref)
    new_sheet = ET.tostring(root, encoding="utf-8", xml_declaration=True)

    tmp = dst.with_suffix(".tmp.zip")
    with zipfile.ZipFile(dst, "r") as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
        for item in zin.infolist():
            data = zin.read(item.filename)
            if item.filename == sheet_path:
                data = new_sheet
            zout.writestr(item, data)
    tmp.replace(dst)
    print(f"完成, 大小 {dst.stat().st_size} bytes (原 {src.stat().st_size})")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
