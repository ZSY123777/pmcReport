from __future__ import annotations

import sys
import time

IS_WINDOWS = sys.platform.startswith("win")

KEY_MAP = {
    "ENTER": "enter",
    "ESC": "esc",
    "ESCAPE": "esc",
    "TAB": "tab",
    "SPACE": "space",
    "BACKSPACE": "backspace",
    "DELETE": "delete",
    "UP": "up",
    "DOWN": "down",
    "LEFT": "left",
    "RIGHT": "right",
    "HOME": "home",
    "END": "end",
    "PAGEUP": "pageup",
    "PAGEDOWN": "pagedown",
    "CTRL": "ctrl",
    "ALT": "alt",
    "SHIFT": "shift",
    "WIN": "win",
    "CMD": "win",
}


def _normalize_key(key: str) -> str:
    raw = (key or "").strip()
    return KEY_MAP.get(raw.upper(), raw.lower())


def _browser_press(key: str) -> dict | None:
    try:
        from browser import playwright_driver as browser

        return browser.press(key)
    except Exception:
        return None


def _pyautogui():
    import pyautogui

    pyautogui.FAILSAFE = True
    return pyautogui


def _set_clipboard(text: str) -> str:
    if not IS_WINDOWS:
        return ""
    import win32clipboard
    import win32con

    previous = ""
    win32clipboard.OpenClipboard()
    try:
        if win32clipboard.IsClipboardFormatAvailable(win32con.CF_UNICODETEXT):
            previous = win32clipboard.GetClipboardData(win32con.CF_UNICODETEXT) or ""
        win32clipboard.EmptyClipboard()
        win32clipboard.SetClipboardData(win32con.CF_UNICODETEXT, text)
    finally:
        win32clipboard.CloseClipboard()
    return previous


def _restore_clipboard(text: str) -> None:
    if not IS_WINDOWS:
        return
    import win32clipboard
    import win32con

    try:
        win32clipboard.OpenClipboard()
        win32clipboard.EmptyClipboard()
        if text:
            win32clipboard.SetClipboardData(win32con.CF_UNICODETEXT, text)
    finally:
        try:
            win32clipboard.CloseClipboard()
        except Exception:
            pass


def type_text(text: str, interval: float = 0.02) -> dict:
    if text is None:
        raise ValueError("text is required")
    # Linux / 无头：优先走 Playwright 键盘
    try:
        from browser import playwright_driver as browser

        page = browser._require_page()
        page.keyboard.type(text, delay=max(int(interval * 1000), 0))
        return {"success": True, "method": "browser", "length": len(text)}
    except Exception:
        pass

    if not IS_WINDOWS:
        raise RuntimeError("keyboard type requires active Playwright page on Linux")

    gui = _pyautogui()
    ascii_ok = all(ord(ch) < 128 for ch in text) and "\n" not in text
    if ascii_ok:
        gui.write(text, interval=interval)
        return {"success": True, "method": "type", "length": len(text)}
    previous = _set_clipboard(text)
    try:
        gui.hotkey("ctrl", "v")
        time.sleep(0.05)
    finally:
        _restore_clipboard(previous)
    return {"success": True, "method": "paste", "length": len(text)}


def press(key: str) -> dict:
    mapped = _normalize_key(key)
    via_browser = _browser_press(mapped)
    if via_browser is not None:
        return via_browser
    if not IS_WINDOWS:
        raise RuntimeError("keyboard press requires active Playwright page on Linux")
    _pyautogui().press(mapped)
    return {"success": True, "key": mapped}


def hotkey(keys: list[str]) -> dict:
    if not keys:
        raise ValueError("keys is required")
    mapped = [_normalize_key(k) for k in keys]
    try:
        from browser import playwright_driver as browser

        page = browser._require_page()
        page.keyboard.press("+".join(mapped))
        return {"success": True, "keys": mapped, "method": "browser"}
    except Exception:
        pass
    if not IS_WINDOWS:
        raise RuntimeError("hotkey requires active Playwright page on Linux")
    _pyautogui().hotkey(*mapped)
    return {"success": True, "keys": mapped}
