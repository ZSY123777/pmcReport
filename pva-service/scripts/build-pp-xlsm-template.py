#!/usr/bin/env python3
"""Build PP_ProdDemandSubmit.zip (xlsm + VBA submit button) without Excel COM."""
from __future__ import annotations

import shutil
import sys
import zipfile
from pathlib import Path

from openpyxl import load_workbook

ROOT = Path(__file__).resolve().parent
SRC_XLSX = ROOT.parent / "src" / "main" / "resources" / "excel" / "PP_ProdDemandPlan_template.xlsx"
OUT = ROOT.parent / "src" / "main" / "resources" / "templates" / "PP_ProdDemandSubmit.zip"
VBA_PATH = ROOT / "PvaSubmitProdDemand.bas"
TMP = ROOT / "_tmp_pp_build.xlsm"


def load_vba_source() -> str:
    text = VBA_PATH.read_text(encoding="utf-8")
    if text.startswith("\ufeff"):
        text = text[1:]
    return text.replace("\r\n", "\n").replace("\n", "\r\n")


def prepare_workbook(xlsm_path: Path) -> None:
    wb = load_workbook(xlsm_path, keep_vba=True)
    for ws in wb.worksheets:
        if "投产明细" in ws.title:
            wb.active = ws
            break
    if "_PVA" not in wb.sheetnames:
        cfg = wb.create_sheet("_PVA")
        cfg.sheet_state = "hidden"
    wb.save(xlsm_path)


def add_submit_button(xlsm_path: Path) -> None:
    with zipfile.ZipFile(xlsm_path, "r") as zin:
        entries = {info.filename: (info, zin.read(info.filename)) for info in zin.infolist()}

    sheet1 = entries.get("xl/worksheets/sheet1.xml")
    if sheet1:
        xml = sheet1[1].decode("utf-8")
        if "legacyDrawing" not in xml:
            xml = xml.replace(
                "</worksheet>",
                '<legacyDrawing r:id="rId1" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"/></worksheet>',
            )
            entries["xl/worksheets/sheet1.xml"] = (sheet1[0], xml.encode("utf-8"))

    rel_path = "xl/worksheets/_rels/sheet1.xml.rels"
    rel_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" '
        'Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/vmlDrawing" '
        'Target="../drawings/vmlDrawing1.vml"/>'
        "</Relationships>"
    )
    entries[rel_path] = (entries.get(rel_path, (None, None))[0], rel_xml.encode("utf-8"))

    vml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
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
           style="position:absolute;width:88pt;height:24pt;z-index:1"
           fillcolor="#D9E8F7" strokecolor="#2F5597" o:button="t">
    <v:fill color2="black [0]"/>
    <v:stroke color="#2F5597" weight="0.75pt"/>
    <v:shadow on="f"/>
    <v:textbox inset="0.5pt,0.5pt,0.5pt,0.5pt">
      <div style="text-align:center"><font face="Microsoft YaHei" size="240" color="#1F3864">提交改动(JSON)</font></div>
    </v:textbox>
    <x:ClientData ObjectType="Button">
      <x:Anchor>8, 15, 0, 2, 8, 980, 0, 42</x:Anchor>
      <x:AutoFill>False</x:AutoFill>
      <x:FmlaMacro>PvaSubmitProdDemand</x:FmlaMacro>
      <x:TextHAlign>Center</x:TextHAlign>
      <x:TextVAlign>Center</x:TextVAlign>
    </x:ClientData>
  </v:shape>
</xml>
"""
    entries["xl/drawings/vmlDrawing1.vml"] = (None, vml.encode("utf-8"))

    ct = entries["[Content_Types].xml"][1].decode("utf-8")
    if "vmlDrawing1.vml" not in ct:
        ct = ct.replace(
            "</Types>",
            '<Default Extension="vml" ContentType="application/vnd.openxmlformats-officedocument.vmlDrawing"/>'
            '<Override PartName="/xl/drawings/vmlDrawing1.vml" '
            'ContentType="application/vnd.openxmlformats-officedocument.vmlDrawing"/>'
            "</Types>",
        )
        entries["[Content_Types].xml"] = (entries["[Content_Types].xml"][0], ct.encode("utf-8"))

    with zipfile.ZipFile(xlsm_path, "w") as zout:
        for name, (info, data) in entries.items():
            zi = zipfile.ZipInfo(name)
            if info is not None:
                zi.compress_type = info.compress_type
                zi.external_attr = info.external_attr
                zi.date_time = info.date_time
            zout.writestr(zi, data)


def main() -> int:
    if not VBA_PATH.exists():
        print(f"Missing {VBA_PATH}", file=sys.stderr)
        return 1
    if not SRC_XLSX.exists():
        print(f"Missing {SRC_XLSX}", file=sys.stderr)
        return 1

    try:
        from pyopenvba import ExcelFile
    except ImportError:
        print("pyopenvba required: pip install pyopenvba", file=sys.stderr)
        return 1

    if TMP.exists():
        TMP.unlink()
    shutil.copyfile(SRC_XLSX, TMP)
    # xlsx -> xlsm shell
    ExcelFile.create_new(TMP)
    with ExcelFile(TMP) as xf:
        names = list(xf.vba_modules().keys())
        target = "Module1" if "Module1" in names else names[0]
        xf.set_module(target, load_vba_source())
        xf.save(TMP)

    prepare_workbook(TMP)
    add_submit_button(TMP)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(TMP, OUT.with_suffix(".xlsm"))
    with zipfile.ZipFile(OUT.with_suffix(".xlsm"), "r") as zin:
        with zipfile.ZipFile(OUT, "w") as zout:
            for info in zin.infolist():
                zout.writestr(info, zin.read(info.filename))
    TMP.unlink(missing_ok=True)
    OUT.with_suffix(".xlsm").unlink(missing_ok=True)

    data = OUT.read_bytes()
    if data[:2] != b"PK":
        print("Invalid template", file=sys.stderr)
        return 1
    with zipfile.ZipFile(OUT) as z:
        if "xl/vbaProject.bin" not in z.namelist():
            print("Missing vbaProject.bin", file=sys.stderr)
            return 1
    print(f"Created {OUT} ({len(data)} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
