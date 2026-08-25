from __future__ import annotations

import os
import shutil
import subprocess
from typing import Any

from config.settings import settings
from security.guard import assert_allowed_app
from window.controller import list_windows


APP_ALIASES = {
    "chrome": ["chrome.exe", "google chrome"],
    "msedge": ["msedge.exe", "microsoft edge"],
    "excel": ["excel.exe"],
    "saplogon": ["saplogon.exe", "sap logon"],
    "notepad": ["notepad.exe"],
}


def _chrome_path() -> str | None:
    candidates = [
        os.path.expandvars(r"%ProgramFiles%\Google\Chrome\Application\chrome.exe"),
        os.path.expandvars(r"%ProgramFiles(x86)%\Google\Chrome\Application\chrome.exe"),
        os.path.expandvars(r"%LocalAppData%\Google\Chrome\Application\chrome.exe"),
    ]
    for path in candidates:
        if os.path.isfile(path):
            return path
    return shutil.which("chrome") or shutil.which("chrome.exe")


def start_app(name: str, args: list[str] | None = None) -> dict[str, Any]:
    key = assert_allowed_app(name)
    if key == "chrome":
        exe = _chrome_path()
        if not exe:
            raise FileNotFoundError("chrome.exe not found")
        extra = list(args or [])
        if not any("remote-debugging-port" in a for a in extra):
            extra = [f"--remote-debugging-port={settings.chrome_cdp_port}", *extra]
        cmd = [exe, *extra]
    elif key == "saplogon":
        sap = shutil.which("saplogon") or r"C:\Program Files (x86)\SAP\FrontEnd\SAPgui\saplogon.exe"
        if not os.path.isfile(sap):
            raise FileNotFoundError("saplogon.exe not found")
        cmd = [sap, *(args or [])]
    else:
        found = shutil.which(key) or shutil.which(f"{key}.exe")
        if not found:
            raise FileNotFoundError(f"{key}.exe not found")
        cmd = [found, *(args or [])]
    proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return {"success": True, "app": key, "pid": proc.pid}


def is_running(name: str) -> dict[str, Any]:
    key = assert_allowed_app(name)
    aliases = APP_ALIASES.get(key, [f"{key}.exe"])
    windows = list_windows()
    matched = [
        w
        for w in windows
        if w["process"].lower() in {a.lower() for a in aliases if a.endswith(".exe")}
        or any(a.lower() in w["title"].lower() for a in aliases if not a.endswith(".exe"))
    ]
    return {"success": True, "running": bool(matched), "windows": matched}
