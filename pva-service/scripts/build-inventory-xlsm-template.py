#!/usr/bin/env python3
"""Build PVA_InventorySubmit.zip without Excel COM (works with E-SafeNet DLP)."""
from __future__ import annotations

import shutil
import sys
import zipfile
from pathlib import Path

from openpyxl import load_workbook
from pyopenvba import ExcelFile

ROOT = Path(__file__).resolve().parent
OUT = ROOT.parent / "src" / "main" / "resources" / "templates" / "PVA_InventorySubmit.zip"
VBA_PATH = ROOT / "PvaSubmitInventory.bas"
TMP = ROOT / "_tmp_build.xlsm"


def load_vba_source() -> str:
    text = VBA_PATH.read_text(encoding="utf-8")
    if text.startswith("\ufeff"):
        text = text[1:]
    return text.replace("\r\n", "\n").replace("\n", "\r\n")


def prepare_workbook(xlsm_path: Path) -> None:
    wb = load_workbook(xlsm_path, keep_vba=True)
    wb.active.title = "PVA_Inventory"
    cfg = wb.create_sheet("_PVA")
    cfg.sheet_state = "hidden"
    cfg["A1"] = "ApiBase"
    cfg["B1"] = "http://127.0.0.1:8082/pva-api"
    cfg["A2"] = "Mc"
    cfg["A3"] = "VersionNo"
    cfg["A4"] = "CanEdit"
    cfg["B4"] = "Y"
    cfg["A5"] = "MacroVersion"
    cfg["B5"] = "submit-v83"
    cfg["A7"] = "ProjectListSheet"
    cfg["B7"] = "项目清单"
    cfg["A19"] = "MsgNewRow"
    cfg["B19"] = "禁止新增行"
    cfg["A20"] = "MsgSourceEdit"
    cfg["B20"] = "禁止对源数据进行改动"
    wb.save(xlsm_path)


def add_submit_button(xlsm_path: Path) -> None:
    with zipfile.ZipFile(xlsm_path, "r") as zin:
        entries = {info.filename: (info, zin.read(info.filename)) for info in zin.infolist()}

    sheet1 = entries["xl/worksheets/sheet1.xml"][1].decode("utf-8")
    if "legacyDrawing" not in sheet1:
        sheet1 = sheet1.replace(
            "</worksheet>",
            '<legacyDrawing r:id="rId1" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"/></worksheet>',
        )
        entries["xl/worksheets/sheet1.xml"] = (entries["xl/worksheets/sheet1.xml"][0], sheet1.encode("utf-8"))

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
           style="position:absolute;width:72pt;height:22pt;z-index:1"
           fillcolor="#D9E8F7" strokecolor="#2F5597" o:button="t">
    <v:fill color2="black [0]"/>
    <v:stroke color="#2F5597" weight="0.75pt"/>
    <v:shadow on="f"/>
    <v:textbox inset="0.5pt,0.5pt,0.5pt,0.5pt">
      <div style="text-align:center"><font face="Microsoft YaHei" size="240" color="#1F3864">提交改动</font></div>
    </v:textbox>
    <x:ClientData ObjectType="Button">
      <x:Anchor>6, 20, 0, 3, 6, 1004, 0, 45</x:Anchor>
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
      <x:Anchor>12, 20, 0, 3, 12, 1004, 0, 45</x:Anchor>
      <x:AutoFill>False</x:AutoFill>
      <x:FmlaMacro>PvaSubmitInventoryAll</x:FmlaMacro>
      <x:TextHAlign>Center</x:TextHAlign>
      <x:TextVAlign>Center</x:TextVAlign>
    </x:ClientData>
  </v:shape>
</xml>
"""
    entries["xl/drawings/vmlDrawing1.vml"] = (None, vml.encode("utf-8"))

    ct_xml = entries["[Content_Types].xml"][1].decode("utf-8")
    if "vmlDrawing1.vml" not in ct_xml:
        ct_xml = ct_xml.replace(
            "</Types>",
            '<Default Extension="vml" ContentType="application/vnd.openxmlformats-officedocument.vmlDrawing"/>'
            '<Override PartName="/xl/drawings/vmlDrawing1.vml" '
            'ContentType="application/vnd.openxmlformats-officedocument.vmlDrawing"/>'
            "</Types>",
        )
        entries["[Content_Types].xml"] = (entries["[Content_Types].xml"][0], ct_xml.encode("utf-8"))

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

    if TMP.exists():
        TMP.unlink()
    ExcelFile.create_new(TMP)

    with ExcelFile(TMP) as xf:
        names = list(xf.vba_modules().keys())
        target = "Module1" if "Module1" in names else names[0]
        xf.set_module(target, load_vba_source())
        xf.save(TMP)

    prepare_workbook(TMP)
    add_submit_button(TMP)

    OUT.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(TMP, OUT)
    TMP.unlink(missing_ok=True)

    data = OUT.read_bytes()
    if data[:2] != b"PK":
        print("Invalid template (not zip)", file=sys.stderr)
        return 1
    with zipfile.ZipFile(OUT) as z:
        if "xl/vbaProject.bin" not in z.namelist():
            print("Missing vbaProject.bin", file=sys.stderr)
            return 1
    print(f"Created {OUT} ({len(data)} bytes)")
    return 0


if __name__ == "__main__":
    code = main()
    if code == 0 and sys.platform == "win32":
        import subprocess

        smoke = ROOT / "test_macro_http_wininet.py"
        if smoke.is_file():
            print("Running WinINet smoke test (same API as Excel macro)...")
            r = subprocess.run([sys.executable, str(smoke)], cwd=str(ROOT))
            if r.returncode != 0:
                print("WinINet smoke test FAILED — fix before shipping macro template", file=sys.stderr)
                raise SystemExit(r.returncode)
    raise SystemExit(code)
