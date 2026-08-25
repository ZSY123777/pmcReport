from __future__ import annotations

import sys

IS_WINDOWS = sys.platform.startswith("win")

BUTTONS = {"left", "right", "middle"}


def _gui():
    import pyautogui

    pyautogui.FAILSAFE = True
    pyautogui.PAUSE = 0.05
    return pyautogui


def _require_desktop(action: str) -> None:
    if not IS_WINDOWS:
        raise RuntimeError(
            f"desktop mouse {action} is Windows-only; use browser click/selector on Linux Scheme B"
        )


def move(x: int, y: int, duration: float = 0.15) -> dict:
    _require_desktop("move")
    gui = _gui()
    gui.moveTo(int(x), int(y), duration=duration)
    pos = gui.position()
    return {"success": True, "x": pos.x, "y": pos.y}


def click(x: int, y: int, button: str = "left", clicks: int = 1) -> dict:
    _require_desktop("click")
    btn = (button or "left").lower()
    if btn not in BUTTONS:
        raise ValueError(f"unsupported button: {button}")
    _gui().click(int(x), int(y), clicks=clicks, button=btn)
    return {"success": True, "x": int(x), "y": int(y), "button": btn, "clicks": clicks}


def double_click(x: int, y: int) -> dict:
    _require_desktop("double_click")
    _gui().doubleClick(int(x), int(y))
    return {"success": True, "x": int(x), "y": int(y)}


def scroll(amount: int, x: int | None = None, y: int | None = None) -> dict:
    try:
        from browser import playwright_driver as browser

        page = browser._require_page()
        page.mouse.wheel(0, int(amount) * 100)
        return {"success": True, "amount": int(amount), "method": "browser"}
    except Exception:
        pass
    _require_desktop("scroll")
    gui = _gui()
    if x is not None and y is not None:
        gui.scroll(int(amount), x=int(x), y=int(y))
    else:
        gui.scroll(int(amount))
    return {"success": True, "amount": int(amount)}


def drag(x1: int, y1: int, x2: int, y2: int, duration: float = 0.35) -> dict:
    _require_desktop("drag")
    gui = _gui()
    gui.moveTo(int(x1), int(y1))
    gui.dragTo(int(x2), int(y2), duration=duration, button="left")
    return {"success": True, "x1": int(x1), "y1": int(y1), "x2": int(x2), "y2": int(y2)}
