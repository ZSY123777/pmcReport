from __future__ import annotations

import ctypes
from typing import Any

import psutil
import win32con
import win32gui
import win32process

user32 = ctypes.windll.user32


def _process_name(pid: int) -> str:
    try:
        return psutil.Process(pid).name()
    except (psutil.Error, ValueError):
        return ""


def list_windows() -> list[dict[str, Any]]:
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


def _match(item: dict[str, Any], title: str | None, process: str | None, hwnd: int | None) -> bool:
    if hwnd is not None and int(item["hwnd"]) == int(hwnd):
        return True
    if process:
        wanted = process.lower()
        if not wanted.endswith(".exe"):
            wanted += ".exe"
        proc = item["process"].lower()
        if proc != wanted and proc != process.lower() and proc != wanted.removesuffix(".exe"):
            return False
    if title and title.lower() not in item["title"].lower():
        return False
    return bool(title or process or hwnd is not None)


def find_window(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    windows = list_windows()
    # 精确标题优先（避免 title=SAP 误匹配到「SAP Logon 740」）
    if title and hwnd is None:
        exact = [w for w in windows if _match(w, None, process, None) and str(w.get("title") or "") == title]
        if exact:
            return exact[0]
        # 再退回子串，但若 process 已限定 saplogon，优先最短标题
        soft = [w for w in windows if _match(w, title, process, None)]
        if soft:
            soft.sort(key=lambda w: len(str(w.get("title") or "")))
            return soft[0]
    for item in windows:
        if _match(item, title, process, hwnd):
            return item
    raise LookupError("window not found")


def _foreground(hwnd: int) -> None:
    """尽量抢前台；多显示器下 SetForegroundWindow 常被拒，辅以 Alt 键技巧。"""
    try:
        user32.AllowSetForegroundWindow(-1)
    except Exception:
        pass
    fg = user32.GetForegroundWindow()
    current = user32.GetWindowThreadProcessId(fg, None)
    target = user32.GetWindowThreadProcessId(hwnd, None)
    user32.AttachThreadInput(current, target, True)
    try:
        win32gui.ShowWindow(hwnd, win32con.SW_RESTORE)
        # Alt 按下可绕过部分前台锁定
        try:
            import win32api

            win32api.keybd_event(win32con.VK_MENU, 0, 0, 0)
            win32gui.SetForegroundWindow(hwnd)
            win32api.keybd_event(win32con.VK_MENU, 0, win32con.KEYEVENTF_KEYUP, 0)
        except Exception:
            win32gui.SetForegroundWindow(hwnd)
        user32.BringWindowToTop(hwnd)
        try:
            win32gui.SetActiveWindow(hwnd)
        except Exception:
            pass
    finally:
        user32.AttachThreadInput(current, target, False)


def activate(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    item = find_window(title=title, process=process, hwnd=hwnd)
    _foreground(int(item["hwnd"]))
    return {"success": True, "window": item}


def minimize(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    item = find_window(title=title, process=process, hwnd=hwnd)
    win32gui.ShowWindow(int(item["hwnd"]), win32con.SW_MINIMIZE)
    return {"success": True, "window": item}


def maximize(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    item = find_window(title=title, process=process, hwnd=hwnd)
    win32gui.ShowWindow(int(item["hwnd"]), win32con.SW_MAXIMIZE)
    _foreground(int(item["hwnd"]))
    return {"success": True, "window": item}


def close(title: str | None = None, process: str | None = None, hwnd: int | None = None) -> dict[str, Any]:
    item = find_window(title=title, process=process, hwnd=hwnd)
    win32gui.PostMessage(int(item["hwnd"]), win32con.WM_CLOSE, 0, 0)
    return {"success": True, "window": item}
