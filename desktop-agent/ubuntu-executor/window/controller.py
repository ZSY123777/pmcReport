from __future__ import annotations

import sys
from typing import Any

import psutil

IS_WINDOWS = sys.platform.startswith("win")


def _process_name(pid: int) -> str:
    try:
        return psutil.Process(pid).name()
    except (psutil.Error, ValueError):
        return ""


def list_windows() -> list[dict[str, Any]]:
    if not IS_WINDOWS:
        # Linux：无 Win32 窗口枚举；返回空列表，业务走 Playwright
        return []

    import ctypes

    import win32gui
    import win32process

    result: list[dict[str, Any]] = []

    def callback(hwnd: int, _: Any) -> bool:
        if not win32gui.IsWindowVisible(hwnd):
            return True
        title = win32gui.GetWindowText(hwnd)
        if not title:
            return True
        _, pid = win32process.GetWindowThreadProcessId(hwnd)
        left, top, right, bottom = win32gui.GetWindowRect(hwnd)
        result.append(
            {
                "hwnd": int(hwnd),
                "title": title,
                "process": _process_name(pid),
                "pid": int(pid),
                "rect": [left, top, right, bottom],
            }
        )
        return True

    win32gui.EnumWindows(callback, None)
    return result


def _find(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    windows = list_windows()
    if hwnd is not None:
        for w in windows:
            if int(w["hwnd"]) == int(hwnd):
                return w
        raise LookupError(f"window hwnd not found: {hwnd}")
    for w in windows:
        if title and title.lower() not in (w.get("title") or "").lower():
            continue
        if process and process.lower() not in (w.get("process") or "").lower():
            continue
        if title or process:
            return w
    raise LookupError(f"window not found: title={title} process={process}")


def activate(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    if not IS_WINDOWS:
        return {"success": True, "skipped": True, "reason": "window activate not available on Linux", "title": title, "process": process}
    import win32con
    import win32gui

    target = _find(title, process, hwnd)
    win32gui.ShowWindow(target["hwnd"], win32con.SW_RESTORE)
    win32gui.SetForegroundWindow(target["hwnd"])
    return {"success": True, **target}


def minimize(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    if not IS_WINDOWS:
        return {"success": True, "skipped": True, "reason": "window minimize not available on Linux"}
    import win32con
    import win32gui

    target = _find(title, process, hwnd)
    win32gui.ShowWindow(target["hwnd"], win32con.SW_MINIMIZE)
    return {"success": True, **target}


def maximize(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    if not IS_WINDOWS:
        return {"success": True, "skipped": True, "reason": "window maximize not available on Linux"}
    import win32con
    import win32gui

    target = _find(title, process, hwnd)
    win32gui.ShowWindow(target["hwnd"], win32con.SW_MAXIMIZE)
    return {"success": True, **target}


def close(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    if not IS_WINDOWS:
        return {"success": True, "skipped": True, "reason": "window close not available on Linux"}
    import win32con
    import win32gui

    target = _find(title, process, hwnd)
    win32gui.PostMessage(target["hwnd"], win32con.WM_CLOSE, 0, 0)
    return {"success": True, **target}


# 对外 API 名称（__init__ / api.app 引用）
find_window = _find
