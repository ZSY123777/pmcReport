from __future__ import annotations

import ctypes
import os
import subprocess
import tempfile
import time
from typing import Any

import pyautogui
import win32clipboard
import win32con

pyautogui.FAILSAFE = True
pyautogui.PAUSE = 0.02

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


def ensure_english_input() -> dict[str, Any]:
    """关掉前台中文输入法，切到 en-US。"""
    logs: list[str] = []
    user32 = ctypes.windll.user32
    imm32 = ctypes.windll.imm32
    try:
        hwnd = user32.GetForegroundWindow()
        himc = imm32.ImmGetContext(hwnd)
        if himc:
            imm32.ImmSetOpenStatus(himc, 0)
            imm32.ImmReleaseContext(hwnd, himc)
            logs.append("ime_closed")
        else:
            logs.append("ime_no_context")
    except Exception as exc:
        logs.append(f"ime_close_fail:{exc}")
    try:
        hkl = user32.LoadKeyboardLayoutW("00000409", 1)
        if hkl:
            user32.ActivateKeyboardLayout(hkl, 0)
            logs.append("layout_en_us")
    except Exception as exc:
        logs.append(f"layout_fail:{exc}")
    time.sleep(0.05)
    return {"success": True, "logs": logs}


def _clipboard_set_win32(text: str) -> None:
    last_err: Exception | None = None
    for _ in range(6):
        try:
            win32clipboard.OpenClipboard()
            try:
                win32clipboard.EmptyClipboard()
                win32clipboard.SetClipboardData(win32con.CF_UNICODETEXT, text)
            finally:
                win32clipboard.CloseClipboard()
            return
        except Exception as exc:
            last_err = exc
            time.sleep(0.05)
    raise last_err or RuntimeError("OpenClipboard failed")


def _clipboard_set_powershell(text: str) -> None:
    fd, path = tempfile.mkstemp(prefix="agent_clip_", suffix=".txt")
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="") as f:
            f.write(text)
        cmd = (
            f"$t = Get-Content -LiteralPath '{path}' -Raw -Encoding UTF8; "
            f"Set-Clipboard -Value $t"
        )
        proc = subprocess.run(
            ["powershell", "-NoProfile", "-ExecutionPolicy", "Bypass", "-Command", cmd],
            capture_output=True,
            text=True,
            timeout=8,
        )
        if proc.returncode != 0:
            err = (proc.stderr or proc.stdout or "").strip()
            raise RuntimeError(f"Set-Clipboard failed: {err or proc.returncode}")
    finally:
        try:
            os.unlink(path)
        except OSError:
            pass


def set_clipboard_text(text: str) -> dict[str, Any]:
    try:
        _clipboard_set_win32(text)
        return {"success": True, "method": "win32"}
    except Exception as win_exc:
        _clipboard_set_powershell(text)
        return {"success": True, "method": "powershell", "win32Error": str(win_exc)}


def paste_text(text: str) -> dict[str, Any]:
    """
    真人操作等价：剪贴板 + Ctrl+A 全选 + Ctrl+V 粘贴。
    账号口令走粘贴，避免逐字敲键盘被中文输入法污染。
    """
    if text is None:
        raise ValueError("text is required")
    ime = ensure_english_input()
    clip = set_clipboard_text(text)
    time.sleep(0.08)
    pyautogui.hotkey("ctrl", "a")
    time.sleep(0.05)
    pyautogui.hotkey("ctrl", "v")
    time.sleep(0.1)
    return {
        "success": True,
        "method": f"mouse_kb_paste:{clip.get('method')}",
        "length": len(text),
        "clipboard": clip,
        "ime": ime,
    }


def type_text(text: str, interval: float = 0.02, *, bypass_ime: bool = True) -> dict:
    if text is None:
        raise ValueError("text is required")
    if bypass_ime:
        return paste_text(text)
    ensure_english_input()
    ascii_ok = all(ord(ch) < 128 for ch in text) and "\n" not in text
    if ascii_ok:
        pyautogui.write(text, interval=interval)
        return {"success": True, "method": "type", "length": len(text)}
    return paste_text(text)


def press(key: str) -> dict:
    mapped = _normalize_key(key)
    pyautogui.press(mapped)
    return {"success": True, "key": mapped}


def hotkey(keys: list[str]) -> dict:
    if not keys:
        raise ValueError("keys is required")
    mapped = [_normalize_key(k) for k in keys]
    pyautogui.hotkey(*mapped)
    return {"success": True, "keys": mapped}
