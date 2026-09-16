#!/usr/bin/env python3
"""DEPRECATED: openpyxl wb.save() corrupts multi-sheet xlsm+VBA (Excel repair deletes non-yellow cells).

Use POI export styles + zip-level patchListValidationsInZip instead.
Only run when PVA_INVENTORY_STYLE_SCRIPT is explicitly set for experiments.
"""
from __future__ import annotations

import io
import re
import sys
import zipfile
from pathlib import Path

from openpyxl import load_workbook
from openpyxl.styles import Border, Font, PatternFill, Side
from openpyxl.utils import get_column_letter
from openpyxl.worksheet.datavalidation import DataValidation

EDITABLE_HEADERS = frozenset(
    {
        "项目",
        "物料归属",
        "处理建议",
        "公用/专用",
        "备注",
        "消耗规则",
        "消耗原因备注",
    }
)
HEADER_ROW = 3
DATA_START_ROW = 4
HDR_FILL = PatternFill("solid", fgColor="FFD966")
DATA_FILL = PatternFill("solid", fgColor="FFFF99")
THIN = Side(style="thin", color="BFBFBF")
BORDER = Border(left=THIN, right=THIN, top=THIN, bottom=THIN)
HDR_FONT = Font(name="Microsoft YaHei", bold=True, size=10, color="1F2A37")
DATA_FONT = Font(name="Microsoft YaHei", size=10, color="1F2A37")
FOREIGN_FILL = PatternFill("solid", fgColor="FFE8D0")
FOREIGN_EDITABLE_FILL = PatternFill("solid", fgColor="FFD9A8")
SUBMIT_HEADERS = frozenset({"提交人", "LastSubmitUser"})
MC_HEADERS = frozenset({"MC", "Mc"})
SHARED_TYPE_HEADER = "公用/专用"
CONSUME_RULE_HEADER = "消耗规则"
SHARED_TYPE_OPTIONS = "公用,专用"
CONSUME_RULE_OPTIONS = "正常消耗,缓慢消耗,无法消耗"


def _header_map(ws, row_idx: int) -> dict[str, int]:
    out: dict[str, int] = {}
    for cell in ws[row_idx]:
        if cell.value is not None:
            out[str(cell.value).strip()] = cell.column
    return out


def _is_foreign_row(submit_val, mc_val) -> bool:
    submit = ("" if submit_val is None else str(submit_val)).strip()
    mc = ("" if mc_val is None else str(mc_val)).strip()
    if not submit or not mc or mc.upper() == "NA":
        return False
    if submit.lower() == mc.lower():
        return False
    for part in mc.replace("／", "/").replace("，", ",").replace("；", ";").replace("/", ",").replace(",", " ").replace(";", " ").split():
        if submit.lower() == part.strip().lower():
            return False
    return True


def _single_column_anchor(col0: int) -> str:
    return f"{col0}, 20, 0, 3, {col0}, 1004, 0, 45"


def _build_vml(project_col0: int, consume_col0: int) -> str:
    anchor1 = _single_column_anchor(project_col0)
    anchor2 = _single_column_anchor(consume_col0)
    return f"""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<xml xmlns:v="urn:schemas-microsoft-com:vml"
     xmlns:o="urn:schemas-microsoft-com:office:office"
     xmlns:x="urn:schemas-microsoft-com:office:excel">
  <o:shapelayout v:ext="edit">
    <o:idmap v:ext="edit" data="1"/>
  </o:shapelayout>
  <v:shapetype id="_x0000_t201" coordsize="21600,21600" o:spt="201" path="m,l,21600r21600,l21600,xe">
    <v:stroke joinstyle="miter"/>
    <v:path shadowok="f" o:extrusionok="f" strokeok="f" fillok="f" o:connecttype="rect"/>
    <o:lock v:ext="edit" shapetype="t"/>
  </v:shapetype>
  <v:shape id="SubmitBtn" type="#_x0000_t201"
           style="position:absolute;width:72pt;height:22pt;z-index:1"
           fillcolor="#D9E8F7" strokecolor="#2F5597" o:button="t">
    <v:fill color2="black [0]"/>
    <v:stroke color="#2F5597" weight="0.75pt"/>
    <v:shadow on="f"/>
    <v:textbox inset="0.5pt,0.5pt,0.5pt,0.5pt">
      <div style="text-align:center"><font face="Microsoft YaHei" size="240" color="#1F3864">提交改动</font></div>
    </v:textbox>
    <x:ClientData ObjectType="Button">
      <x:Anchor>{anchor1}</x:Anchor>
      <x:AutoFill>False</x:AutoFill>
      <x:FmlaMacro>PvaSubmitInventory</x:FmlaMacro>
      <x:TextHAlign>Center</x:TextHAlign>
      <x:TextVAlign>Center</x:TextVAlign>
    </x:ClientData>
  </v:shape>
  <v:shape id="SubmitAllBtn" type="#_x0000_t201"
           style="position:absolute;width:68pt;height:22pt;z-index:2"
           fillcolor="#E2F0D9" strokecolor="#548235" o:button="t">
    <v:fill color2="black [0]"/>
    <v:stroke color="#548235" weight="0.75pt"/>
    <v:shadow on="f"/>
    <v:textbox inset="0.5pt,0.5pt,0.5pt,0.5pt">
      <div style="text-align:center"><font face="Microsoft YaHei" size="240" color="#375623">全部提交</font></div>
    </v:textbox>
    <x:ClientData ObjectType="Button">
      <x:Anchor>{anchor2}</x:Anchor>
      <x:AutoFill>False</x:AutoFill>
      <x:FmlaMacro>PvaSubmitInventoryAll</x:FmlaMacro>
      <x:TextHAlign>Center</x:TextHAlign>
      <x:TextVAlign>Center</x:TextVAlign>
    </x:ClientData>
  </v:shape>
</xml>
"""


CONTENT_TYPE_DEFAULT = re.compile(r'<Default Extension="([^"]+)"[^>]*/>')
CONTENT_TYPE_OVERRIDE = re.compile(r'<Override PartName="([^"]+)"[^>]*/>')
VBA_BIN_OVERRIDE = (
    '<Override PartName="/xl/vbaProject.bin" '
    'ContentType="application/vnd.ms-office.vbaProject"/>'
)


def _dedupe_content_type_defaults(xml: str) -> str:
    seen: set[str] = set()
    out: list[str] = []
    last = 0
    for match in CONTENT_TYPE_DEFAULT.finditer(xml):
        out.append(xml[last : match.start()])
        ext = match.group(1)
        if ext not in seen:
            seen.add(ext)
            out.append(match.group(0))
        last = match.end()
    out.append(xml[last:])
    return "".join(out)


def _dedupe_content_type_overrides(xml: str) -> str:
    seen: set[str] = set()
    out: list[str] = []
    last = 0
    for match in CONTENT_TYPE_OVERRIDE.finditer(xml):
        out.append(xml[last : match.start()])
        part = match.group(1)
        if part not in seen:
            seen.add(part)
            out.append(match.group(0))
        last = match.end()
    out.append(xml[last:])
    return "".join(out)


def _sanitize_content_types_xml(xml: str) -> str:
    xml = _dedupe_content_type_defaults(xml)
    xml = _dedupe_content_type_overrides(xml)
    if 'Extension="bin"' in xml and 'PartName="/xl/vbaProject.bin"' not in xml:
        xml = xml.replace("</Types>", VBA_BIN_OVERRIDE + "</Types>")
    return _dedupe_content_type_defaults(xml)


def _sanitize_content_types(path: str | Path) -> None:
    src = Path(path)
    buf = io.BytesIO()
    with zipfile.ZipFile(src, "r") as zin:
        with zipfile.ZipFile(buf, "w") as zout:
            for item in zin.infolist():
                data = zin.read(item.filename)
                if item.filename == "[Content_Types].xml":
                    data = _sanitize_content_types_xml(data.decode("utf-8")).encode("utf-8")
                zout.writestr(item, data)
    src.write_bytes(buf.getvalue())


def _apply_list_validations(ws, headers: dict[str, int], max_row: int) -> None:
    if max_row < DATA_START_ROW:
        return
    shared_col = headers.get(SHARED_TYPE_HEADER)
    if shared_col:
        dv = DataValidation(type="list", formula1=f'"{SHARED_TYPE_OPTIONS}"', allow_blank=True)
        dv.showDropDown = False  # Excel: False = 显示下拉箭头
        col_letter = get_column_letter(shared_col)
        dv.add(f"{col_letter}{DATA_START_ROW}:{col_letter}{max_row}")
        ws.add_data_validation(dv)
    consume_col = headers.get(CONSUME_RULE_HEADER)
    if consume_col:
        dv = DataValidation(type="list", formula1=f'"{CONSUME_RULE_OPTIONS}"', allow_blank=True)
        dv.showDropDown = False
        col_letter = get_column_letter(consume_col)
        dv.add(f"{col_letter}{DATA_START_ROW}:{col_letter}{max_row}")
        ws.add_data_validation(dv)


def _reapply_list_validations(path: str | Path) -> None:
    wb = load_workbook(path, keep_vba=True)
    ws = wb["PVA_Inventory"]
    headers = _header_map(ws, HEADER_ROW)
    max_row = ws.max_row or DATA_START_ROW
    ws.data_validations.dataValidation = []
    _apply_list_validations(ws, headers, max_row)
    wb.save(path)
    _sanitize_content_types(path)


def _patch_submit_buttons(path: str | Path, project_col1: int, consume_col1: int) -> None:
    project_col0 = max(0, int(project_col1) - 1)
    consume_col0 = max(0, int(consume_col1) - 1)
    vml = _build_vml(project_col0, consume_col0).encode("utf-8")
    src = Path(path)
    buf = io.BytesIO()
    with zipfile.ZipFile(src, "r") as zin:
        with zipfile.ZipFile(buf, "w") as zout:
            for item in zin.infolist():
                data = zin.read(item.filename)
                if item.filename == "xl/drawings/vmlDrawing1.vml":
                    data = vml
                zout.writestr(item, data)
    src.write_bytes(buf.getvalue())


def apply(src: str | Path, dst: str | Path, project_col1: int = 30, consume_col1: int = 36) -> None:
    import os
    if os.environ.get("PVA_INVENTORY_STYLE_SCRIPT_FORCE", "").strip().lower() not in ("1", "true", "yes"):
        raise RuntimeError(
            "apply-inventory-export-styles.py disabled: openpyxl save corrupts xlsm. "
            "Set PVA_INVENTORY_STYLE_SCRIPT_FORCE=1 to override."
        )
    wb = load_workbook(src, keep_vba=True)
    ws = wb["PVA_Inventory"]
    headers = _header_map(ws, HEADER_ROW)
    editable_cols: list[int] = []
    submit_col = next((headers[h] for h in SUBMIT_HEADERS if h in headers), None)
    mc_col = next((headers[h] for h in MC_HEADERS if h in headers), None)
    for cell in ws[HEADER_ROW]:
        if cell.value in EDITABLE_HEADERS:
            editable_cols.append(cell.column)
            cell.fill = HDR_FILL
            cell.font = HDR_FONT
            cell.border = BORDER

    if not editable_cols:
        raise RuntimeError("no editable headers found on row 2")

    max_row = ws.max_row or DATA_START_ROW
    max_col = ws.max_column or 1
    for row_idx in range(DATA_START_ROW, max_row + 1):
        submit_val = ws.cell(row_idx, submit_col).value if submit_col else None
        mc_val = ws.cell(row_idx, mc_col).value if mc_col else None
        foreign = bool(submit_col and mc_col and _is_foreign_row(submit_val, mc_val))
        row_fill = FOREIGN_FILL if foreign else None
        editable_fill = FOREIGN_EDITABLE_FILL if foreign else DATA_FILL
        for col_idx in range(1, max_col + 1):
            cell = ws.cell(row_idx, col_idx)
            if col_idx in editable_cols:
                if cell.value is None and cell.data_type == "n":
                    continue
                cell.fill = editable_fill
                if cell.font is None or cell.font.name is None:
                    cell.font = DATA_FONT
                cell.border = BORDER
            elif foreign and row_fill is not None:
                cell.fill = row_fill
                if cell.font is None or cell.font.name is None:
                    cell.font = DATA_FONT
                cell.border = BORDER

    _apply_list_validations(ws, headers, max_row)

    wb.save(dst)
    _sanitize_content_types(dst)
    headers = _header_map(ws, HEADER_ROW)
    project_col = headers.get("项目", project_col1)
    consume_col = headers.get("消耗原因备注", consume_col1)
    _patch_submit_buttons(dst, project_col, consume_col)
    _sanitize_content_types(dst)
    _reapply_list_validations(dst)


def main() -> int:
    if len(sys.argv) < 3:
        print("usage: apply-inventory-export-styles.py <in.xlsm> <out.xlsm> [projectCol] [consumeCol]", file=sys.stderr)
        return 2
    project_col = int(sys.argv[3]) if len(sys.argv) > 3 else 30
    consume_col = int(sys.argv[4]) if len(sys.argv) > 4 else 36
    apply(sys.argv[1], sys.argv[2], project_col, consume_col)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
