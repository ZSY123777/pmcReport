from __future__ import annotations

import os
import shutil
import subprocess
import sys
from typing import Any

import psutil

from config.settings import settings
from security.guard import assert_allowed_app

IS_WINDOWS = sys.platform.startswith("win")

APP_ALIASES = {
    "chrome": ["chrome.exe", "chrome", "google-chrome", "google-chrome-stable", "chromium", "chromium-browser"],
    "chromium": ["chromium", "chromium-browser", "chrome", "google-chrome"],
    "msedge": ["msedge.exe", "microsoft-edge", "microsoft edge"],
    "excel": ["excel.exe"],
    "saplogon": ["saplogon.exe", "sap logon"],
    "notepad": ["notepad.exe", "gedit", "nano"],
}


def _chrome_path() -> str | None:
    if IS_WINDOWS:
        candidates = [
            os.path.expandvars(r"%ProgramFiles%\Google\Chrome\Application\chrome.exe"),
            os.path.expandvars(r"%ProgramFiles(x86)%\Google\Chrome\Application\chrome.exe"),
            os.path.expandvars(r"%LocalAppData%\Google\Chrome\Application\chrome.exe"),
        ]
        for path in candidates:
            if os.path.isfile(path):
                return path
        return shutil.which("chrome") or shutil.which("chrome.exe")

    for name in (
        "google-chrome-stable",
        "google-chrome",
        "chromium-browser",
        "chromium",
        "chrome",
    ):
        found = shutil.which(name)
        if found:
            return found
    return None


def start_app(name: str, args: list[str] | None = None) -> dict[str, Any]:
    key = assert_allowed_app(name)

    # Scheme B：chrome/chromium 交给 Playwright，不强制起系统浏览器窗口
    if key in {"chrome", "chromium"} and not IS_WINDOWS:
        from browser import playwright_driver as browser

        launched = browser.connect_or_launch(force=False)
        return {"success": True, "app": key, "mode": "playwright", **launched}

    if key == "chrome":
        exe = _chrome_path()
        if not exe:
            raise FileNotFoundError("chrome not found")
        extra = list(args or [])
        if not any("remote-debugging-port" in a for a in extra):
            extra = [f"--remote-debugging-port={settings.chrome_cdp_port}", *extra]
        cmd = [exe, *extra]
    elif key == "saplogon":
        if not IS_WINDOWS:
            raise FileNotFoundError("saplogon is Windows-only")
        sap = shutil.which("saplogon") or r"C:\Program Files (x86)\SAP\FrontEnd\SAPgui\saplogon.exe"
        if not os.path.isfile(sap):
            raise FileNotFoundError("saplogon.exe not found")
        cmd = [sap, *(args or [])]
    else:
        found = shutil.which(key) or shutil.which(f"{key}.exe")
        if not found:
            raise FileNotFoundError(f"{key} not found")
        cmd = [found, *(args or [])]
    proc = subprocess.Popen(cmd, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    return {"success": True, "app": key, "pid": proc.pid}


def is_running(name: str) -> dict[str, Any]:
    key = assert_allowed_app(name)
    aliases = {a.lower() for a in APP_ALIASES.get(key, [key, f"{key}.exe"])}

    if key in {"chrome", "chromium"}:
        try:
            from browser import playwright_driver as browser

            state = browser.current()
            if state.get("open"):
                return {
                    "success": True,
                    "running": True,
                    "windows": [{"title": state.get("title") or "chromium", "process": "chromium", "pid": 0}],
                }
        except Exception:
            pass

    matched: list[dict[str, Any]] = []
    for proc in psutil.process_iter(["pid", "name"]):
        try:
            pname = (proc.info.get("name") or "").lower()
            if pname in aliases or any(a in pname for a in aliases):
                matched.append({"title": pname, "process": pname, "pid": int(proc.info["pid"])})
        except (psutil.Error, TypeError, ValueError):
            continue

    if IS_WINDOWS:
        try:
            from window.controller import list_windows

            windows = list_windows()
            matched = [
                w
                for w in windows
                if w["process"].lower() in aliases
                or any(a in w["title"].lower() for a in aliases)
            ]
        except Exception:
            pass

    return {"success": True, "running": bool(matched), "windows": matched}
