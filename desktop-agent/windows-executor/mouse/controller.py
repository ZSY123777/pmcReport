from __future__ import annotations

import pyautogui

pyautogui.FAILSAFE = True
pyautogui.PAUSE = 0.05

BUTTONS = {"left", "right", "middle"}


def move(x: int, y: int, duration: float = 0.15) -> dict:
    pyautogui.moveTo(int(x), int(y), duration=duration)
    pos = pyautogui.position()
    return {"success": True, "x": pos.x, "y": pos.y}


def click(x: int, y: int, button: str = "left", clicks: int = 1) -> dict:
    btn = (button or "left").lower()
    if btn not in BUTTONS:
        raise ValueError(f"unsupported button: {button}")
    pyautogui.click(int(x), int(y), clicks=clicks, button=btn)
    return {"success": True, "x": int(x), "y": int(y), "button": btn, "clicks": clicks}


def double_click(x: int, y: int) -> dict:
    pyautogui.doubleClick(int(x), int(y))
    return {"success": True, "x": int(x), "y": int(y)}


def scroll(amount: int, x: int | None = None, y: int | None = None) -> dict:
    if x is not None and y is not None:
        pyautogui.scroll(int(amount), x=int(x), y=int(y))
    else:
        pyautogui.scroll(int(amount))
    return {"success": True, "amount": int(amount)}


def drag(x1: int, y1: int, x2: int, y2: int, duration: float = 0.35) -> dict:
    pyautogui.moveTo(int(x1), int(y1))
    pyautogui.dragTo(int(x2), int(y2), duration=duration, button="left")
    return {"success": True, "x1": int(x1), "y1": int(y1), "x2": int(x2), "y2": int(y2)}
