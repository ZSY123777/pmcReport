#!/usr/bin/env python3
"""Download OPO xlsm and compile VBAProject inside Excel."""
from __future__ import annotations

import tempfile
import time
import urllib.request
import winreg
from pathlib import Path

API = "http://127.0.0.1:8082/pva-api"


def enable_vba_access() -> None:
    for ver in ("16.0", "15.0", "14.0"):
        key_path = rf"Software\Microsoft\Office\{ver}\Excel\Security"
        try:
            key = winreg.CreateKey(winreg.HKEY_CURRENT_USER, key_path)
        except OSError:
            continue
        winreg.SetValueEx(key, "AccessVBOM", 0, winreg.REG_DWORD, 1)
        winreg.CloseKey(key)


def main() -> int:
    enable_vba_access()
    raw = urllib.request.urlopen(
        f"{API}/opo-edit/export?mc=admin&versionNo=202610", timeout=300
    ).read()
    path = Path(tempfile.gettempdir()) / f"opo-compile-{int(time.time())}.xlsm"
    path.write_bytes(raw)
    print("saved", path, len(raw))

    from oletools.olevba import VBA_Parser

    vp = VBA_Parser(str(path))
    code = ""
    for item in vp.extract_macros():
        if "IsUrlSafeAscii" in item[-1]:
            code = item[-1]
            break
    vp.close()
    if "submit-opo-v10" not in code and "submit-opo-v11" not in code:
        print("FAIL missing macro version")
        return 1
    if " _" in code:
        print("FAIL source still has line continuation")
        return 1
    if "i < SUBMIT_YELLOW_IDX_FIRST" not in code:
        print("FAIL identity fields not tied to yellow start")
        return 1
    print("source precheck OK", "v11" if "submit-opo-v11" in code else "v10")

    import win32com.client  # type: ignore

    xl = win32com.client.DispatchEx("Excel.Application")
    xl.Visible = False
    xl.DisplayAlerts = False
    xl.AutomationSecurity = 1
    try:
        wb = xl.Workbooks.Open(str(path), UpdateLinks=0, ReadOnly=False)
        ver = wb.Worksheets("PVA_Opo").Cells(1, 30).Value
        pl = wb.Worksheets("PVA_Opo").Cells(1, 31).Value
        print("AD1 macro version cell", ver, "AE1 projectList", pl)
        compiled = False
        err = None
        try:
            controls = xl.VBE.CommandBars.FindControls(Id=578)
            if controls is None:
                raise RuntimeError("Compile command not found (ID 578)")
            controls.Item(1).Execute()
            compiled = True
        except Exception as ex:
            err = ex
        if not compiled:
            print("COMPILE FAILED", err)
            return 1
        print("COMPILE OK")
        wb.Close(SaveChanges=False)
        return 0
    finally:
        xl.Quit()


if __name__ == "__main__":
    raise SystemExit(main())
